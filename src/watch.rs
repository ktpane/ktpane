//! Watched development sessions. Serve an immutable generation in memory so
//! Windows file locks, compilation failures and asset swaps never break reads.
use crate::{assets, web_command};
use anyhow::{Context, Result, anyhow, bail, ensure};
use base64::{Engine as _, engine::general_purpose::STANDARD};
use percent_encoding::percent_decode_str;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::{
    collections::HashMap,
    fs,
    io::{BufReader, Cursor, Seek},
    path::{Path, PathBuf},
    process::{Child, Command, Stdio},
    sync::{
        Arc, RwLock,
        atomic::{AtomicBool, Ordering},
    },
    thread,
    time::{Duration, Instant, SystemTime},
};
use tiny_http::{Header, Method, Request, Response, Server, StatusCode};

const POLL: Duration = Duration::from_millis(160);

// Load as an external script, before the app, even when the app fails to start.
// A reload during text composition can commit unfinished text on WebKit.
const CLIENT: &str = r#"(() => {
  window.ktpaneDev = true;
  const version = new URL(document.currentScript.src).searchParams.get("v");
  const started = performance.now();
  const ready = setInterval(() => {
    if (window.ktpaneReady === true) {
      clearInterval(ready);
      fetch("/__ktpane/ready/" + version, {cache: "no-store"}).catch(() => {});
    } else if (performance.now() - started > 120000) clearInterval(ready);
  }, 40);
  let composing = false;
  addEventListener("compositionstart", () => composing = true, true);
  addEventListener("compositionend", () => composing = false, true);
  addEventListener("blur", () => composing = false);
  async function poll() {
    try {
      const res = await fetch("/__ktpane/revision", {cache: "no-store"});
      if (res.ok && await res.text() !== version && !composing) {
        const before = new Event("ktpane:before-reload", {cancelable: true});
        if (dispatchEvent(before)) {
          location.reload();
          return;
        }
        setTimeout(poll, 400);
        return;
      }
    } catch {}
    setTimeout(poll, 250);
  }
  setTimeout(poll, 250);
})();"#;

type Files = HashMap<String, Arc<[u8]>>;

struct Page {
    files: Files,
    policy: Option<Header>,
    revision: u64,
    mode: &'static str,
    triggered: Instant,
    reported: AtomicBool,
}

// devUrl is an HTTP origin, so Tauri's asset protocol does not inject CSP.
// Mirror the project's policy, including Tauri's hashing of bundled scripts.
fn policy(root: &Path, html: &str) -> Result<Option<Header>> {
    let path = root.join("src-tauri/tauri.conf.json");
    if !path.try_exists()? {
        return Ok(None); // A browser-only project has no host configuration.
    }
    let config = fs::read(&path)?;
    if config.iter().all(u8::is_ascii_whitespace) {
        return Ok(None);
    }
    let config: Value = serde_json::from_slice(&config).context("invalid tauri.conf.json")?;
    let security = &config["app"]["security"];
    let csp = if security["devCsp"].is_null() {
        &security["csp"]
    } else {
        &security["devCsp"]
    };
    let mut directives = match csp {
        Value::Null => return Ok(None),
        Value::String(s) => s
            .split(';')
            .map(str::trim)
            .map(str::to_owned)
            .collect::<Vec<_>>(),
        Value::Object(map) => map
            .iter()
            .map(|(name, value)| {
                let sources = match value {
                    Value::String(s) => s.clone(),
                    Value::Array(list) => list
                        .iter()
                        .map(|item| item.as_str().context("invalid CSP source"))
                        .collect::<Result<Vec<_>>>()?
                        .join(" "),
                    _ => bail!("invalid CSP sources for {name}"),
                };
                Ok(format!("{name} {sources}"))
            })
            .collect::<Result<Vec<_>>>()?,
        _ => bail!("invalid CSP in tauri.conf.json"),
    };
    let disabled = &security["dangerousDisableAssetCspModification"];
    let hashes = html
        .split("<script")
        .skip(1)
        .filter_map(|script| {
            let (_, body) = script.split_once('>')?;
            let (body, _) = body.split_once("</script>")?;
            if body.trim().is_empty() {
                return None;
            }
            let digest = Sha256::digest(body.replace("\r\n", "\n").replace('\r', "\n"));
            Some(format!(" 'sha256-{}'", STANDARD.encode(digest)))
        })
        .collect::<String>();
    for directive in &mut directives {
        let Some(name) = directive.split_ascii_whitespace().next() else {
            continue;
        };
        if matches!(name, "script-src" | "script-src-elem")
            && disabled != true
            && !disabled
                .as_array()
                .is_some_and(|v| v.iter().any(|x| x == name))
            && !directive.contains("'unsafe-inline'")
            && !directive.contains("'none'")
        {
            directive.push_str(&hashes);
        }
    }
    let policy = directives.join("; ");
    ensure!(
        !policy.contains(char::is_control),
        "invalid control character in CSP"
    );
    let header = Header::from_bytes("Content-Security-Policy", policy)
        .map_err(|_| anyhow!("non-ASCII CSP in tauri.conf.json"))?;
    Ok(Some(header))
}

// The served page and the last successful linker output share identical
// content, including the large Wasm binaries. Compare bytes only on rebuild,
// never while polling. This also catches same-size external replacements.
fn snapshot(path: &Path, previous: Option<&Files>) -> Result<Files> {
    fn read(dir: &Path, prefix: &str, files: &mut Files, previous: Option<&Files>) -> Result<()> {
        ensure!(
            dir.symlink_metadata()?.is_dir(),
            "expected web asset directory"
        );
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let kind = entry.file_type()?;
            let name = entry.file_name();
            let key = format!("{prefix}/{}", name.to_str().context("non-UTF-8 web asset")?);
            if kind.is_dir() {
                read(&entry.path(), &key, files, previous)?;
            } else {
                ensure!(kind.is_file(), "unexpected dev asset {key}");
                let data = fs::read(entry.path())?;
                let content = previous
                    .and_then(|files| files.get(&key))
                    .filter(|old| old.as_ref() == data.as_slice())
                    .cloned()
                    .unwrap_or_else(|| data.into());
                files.insert(key, content);
            }
        }
        Ok(())
    }

    let mut files = Files::new();
    read(path, "", &mut files, previous)?;
    Ok(files)
}

fn generation(
    root: &Path,
    linked: &Files,
    revision: u64,
    mode: &'static str,
    triggered: Instant,
) -> Result<Page> {
    let mut files = snapshot(&root.join("build/ktpane/web"), Some(linked))?;
    let mut html =
        std::str::from_utf8(files.get("/index.html").context("missing index.html")?)?.to_owned();
    let script = format!(r#"<script src="/__ktpane/reload.js?v={revision}"></script>"#);
    let policy = policy(root, &html)?;
    html.insert_str(html.find("</head>").unwrap_or(html.len()), &script);
    let index: Arc<[u8]> = html.into_bytes().into();
    files.insert("/".into(), index.clone());
    files.insert("/index.html".into(), index);
    files.insert("/__ktpane/reload.js".into(), CLIENT.as_bytes().into());
    files.insert(
        "/__ktpane/revision".into(),
        revision.to_string().into_bytes().into(),
    );
    Ok(Page {
        files,
        policy,
        revision,
        mode,
        triggered,
        reported: AtomicBool::new(false),
    })
}

fn header(name: &str, value: &str) -> Header {
    Header::from_bytes(name, value).expect("static header with ASCII value")
}

fn respond(request: Request, host: &str, page: &RwLock<Page>) -> std::io::Result<()> {
    // No filesystem lookups on the request path. Reject DNS rebinding, remote
    // origins and cross-site requests even if a browser can reach loopback.
    let headers = request.headers();
    let mut hosts = headers.iter().filter(|h| h.field.equiv("Host"));
    let valid = hosts.next().is_some_and(|h| h.value.as_str() == host)
        && hosts.next().is_none()
        && !headers.iter().any(|h| {
            (h.field.equiv("Origin") && h.value.as_str().strip_prefix("http://") != Some(host))
                || (h.field.equiv("Sec-Fetch-Site")
                    && !matches!(h.value.as_str(), "same-origin" | "none"))
        });
    if !valid {
        return request.respond(Response::empty(403));
    }
    if !matches!(request.method(), Method::Get | Method::Head) {
        return request.respond(Response::empty(405));
    }
    let url = request.url().split('?').next().unwrap_or_default();
    let Ok(path) = percent_decode_str(url).decode_utf8() else {
        return request.respond(Response::empty(400));
    };
    if let Some(version) = path.strip_prefix("/__ktpane/ready/") {
        let status = {
            let page = page.read().unwrap();
            if version.parse::<u64>().ok() == Some(page.revision)
                && request.method() == &Method::Get
            {
                if !page.reported.swap(true, Ordering::Relaxed) {
                    println!(
                        "App ready  revision {} ({}) in {} ms",
                        page.revision,
                        page.mode,
                        page.triggered.elapsed().as_millis()
                    );
                }
                204
            } else {
                409
            }
        };
        return request
            .respond(Response::empty(status).with_header(header("Cache-Control", "no-store")));
    }
    let (bytes, policy) = {
        let page = page.read().unwrap();
        (page.files.get(path.as_ref()).cloned(), page.policy.clone())
    };
    let Some(bytes) = bytes else {
        return request.respond(Response::empty(404));
    };
    let mime = match path.as_ref() {
        "/" | "/index.html" => "text/html; charset=utf-8",
        "/__ktpane/revision" => "text/plain",
        p if p.ends_with(".wasm") => "application/wasm",
        p if p.ends_with(".mjs") || p.ends_with(".js") => "text/javascript",
        p => mime_guess::from_path(p)
            .first_raw()
            .unwrap_or("application/octet-stream"),
    };
    let mut headers = vec![
        header("Content-Type", mime),
        header("Cache-Control", "no-store"),
        header("Cross-Origin-Resource-Policy", "same-origin"),
        header("X-Content-Type-Options", "nosniff"),
        header("X-Frame-Options", "DENY"),
        header("Referrer-Policy", "no-referrer"),
    ];
    if matches!(path.as_ref(), "/" | "/index.html") {
        headers.extend(policy);
    }
    let len = bytes.len();
    request.respond(Response::new(
        StatusCode(200),
        headers,
        Cursor::new(bytes),
        Some(len),
        None,
    ))
}

fn serve(files: Arc<RwLock<Page>>, stop: Arc<AtomicBool>) -> Result<String> {
    let server = Arc::new(Server::http(("127.0.0.1", 0)).map_err(|e| anyhow!("dev server: {e}"))?);
    let host = server.server_addr().to_string();
    // Only this process serves the randomly allocated port. No fixed-port race.
    for _ in 0..4 {
        let (files, server, stop, host) =
            (files.clone(), server.clone(), stop.clone(), host.clone());
        thread::spawn(move || {
            while !stop.load(Ordering::Relaxed) {
                match server.recv_timeout(POLL) {
                    Ok(Some(req)) => {
                        let _ = respond(req, &host, &files);
                    }
                    Ok(None) => {}
                    Err(e) => {
                        eprintln!("dev server stopped: {e}");
                        stop.store(true, Ordering::Relaxed);
                    }
                }
            }
        });
    }
    Ok(format!("http://{host}"))
}

type Stamps = HashMap<PathBuf, (SystemTime, u64)>;

#[derive(Default, PartialEq)]
struct Sources {
    web: Stamps,
    native: Stamps,
}

impl Sources {
    fn only_static_edits(&self, previous: &Self, root: &Path) -> bool {
        let overlay = root.join("web-static");
        self.native == previous.native
            && self.web.keys().chain(previous.web.keys()).all(|path| {
                self.web.get(path) == previous.web.get(path)
                    || (path.starts_with(&overlay)
                        && !matches!(
                            path.extension().and_then(|ext| ext.to_str()),
                            Some("kt" | "kts" | "yaml" | "yml")
                        ))
            })
    }

    fn scan(root: &Path, desktop: bool) -> Result<Self> {
        fn walk(
            path: &Path,
            sources: &mut Sources,
            native: bool,
            assets: bool,
            desktop: bool,
        ) -> Result<()> {
            for entry in fs::read_dir(path)? {
                let entry = entry?;
                let name = entry.file_name();
                let name = name.to_string_lossy();
                let kind = entry.file_type()?;
                let path = entry.path();
                if name.starts_with('.') || name.ends_with('~') {
                    continue;
                }
                if kind.is_dir() {
                    if matches!(&*name, "build" | "target" | "node_modules")
                        || (native && name == "gen")
                        || (native && path.ends_with("permissions/autogenerated"))
                        || (!desktop && name == "src-tauri")
                    {
                        continue;
                    }
                    let native = native || name == "src-tauri";
                    let assets = assets
                        || name == "web-static"
                        || name.starts_with("composeResources")
                        || name.starts_with("resources");
                    walk(&path, sources, native, assets, desktop)?;
                } else if kind.is_file()
                    && (native
                        || assets
                        || matches!(&*name, "kotlin" | "kotlin.bat" | "ktpane.toml")
                        || matches!(
                            path.extension().and_then(|e| e.to_str()),
                            Some("kt" | "kts" | "yaml" | "yml" | "toml")
                        ))
                {
                    let table = if native {
                        &mut sources.native
                    } else {
                        &mut sources.web
                    };
                    let meta = entry.metadata()?;
                    table.insert(path, (meta.modified()?, meta.len()));
                }
            }
            Ok(())
        }
        let mut sources = Self::default();
        walk(root, &mut sources, false, false, desktop)?;
        Ok(sources)
    }

    fn refresh_lockfile(&mut self, root: &Path) -> Result<()> {
        // Cargo can update the lock while resolving new dependencies.
        // Record that write without swallowing source edits made during build.
        let path = root.join("src-tauri/Cargo.lock");
        if path.is_file() {
            let info = path.metadata()?;
            self.native.insert(path, (info.modified()?, info.len()));
        }
        Ok(())
    }
}

// Give each tool its own process group. A terminal interrupt belongs to
// ktpane; cancellation must also reap a wrapper's compiler grandchildren.
struct Job(Child);

impl Job {
    fn spawn(mut cmd: Command) -> Result<Self> {
        cmd.stdin(Stdio::null());
        #[cfg(unix)]
        {
            use std::os::unix::process::CommandExt;
            cmd.process_group(0);
        }
        Ok(Self(cmd.spawn().with_context(|| {
            format!("cannot start {:?}", cmd.get_program())
        })?))
    }
}

impl Drop for Job {
    fn drop(&mut self) {
        if let Ok(Some(_)) = self.0.try_wait() {
            return;
        }
        #[cfg(unix)]
        // SAFETY: The child is still unreaped and its own group leader. The
        // negative PID addresses this job only, never the invoking terminal.
        unsafe {
            libc::kill(-(self.0.id() as libc::pid_t), libc::SIGKILL);
        }
        #[cfg(windows)]
        let _ = Command::new("taskkill")
            .args(["/F", "/T", "/PID", &self.0.id().to_string()])
            .status();
        let _ = self.0.kill();
        let _ = self.0.wait();
    }
}

struct Session {
    stop: Arc<AtomicBool>,
    host: Option<Job>,
    linked: Option<Files>,
}

impl Drop for Session {
    fn drop(&mut self) {
        // Covers initial host errors as well as normal exit and Ctrl+C.
        self.stop.store(true, Ordering::Relaxed);
    }
}

impl Session {
    fn done(&mut self) -> Result<bool> {
        if self.stop.load(Ordering::Relaxed) {
            return Ok(true);
        }
        if let Some(host) = &mut self.host
            && let Some(status) = host.0.try_wait()?
        {
            ensure!(status.success(), "desktop host exited with {status}");
            self.stop.store(true, Ordering::Relaxed);
            return Ok(true);
        }
        Ok(false)
    }

    fn build(&mut self, command: Command, stage: &str) -> Result<()> {
        let mut job = Job::spawn(command)?;
        loop {
            if self.done()? {
                bail!("session ended during {stage}");
            }
            if let Some(status) = job.0.try_wait()? {
                ensure!(status.success(), "{stage} failed ({status})");
                return Ok(());
            }
            thread::sleep(Duration::from_millis(60));
        }
    }

    fn frontend(
        &mut self,
        root: &Path,
        revision: u64,
        triggered: Instant,
        static_only: bool,
    ) -> Result<Page> {
        // Taking the cache first invalidates it on *any* error, including a
        // failed compiler that left an apparently complete directory behind.
        let previous = self.linked.take();
        let module = crate::project::web_module(root)?;
        let debug = root.join(format!("build/tasks/_{module}_buildWasmJsAppWasmJsDebug"));
        let reusable = previous
            .filter(|old| static_only && snapshot(&debug, Some(old)).is_ok_and(|now| &now == old));
        let (linked, mode) = if let Some(files) = reusable {
            println!("Refreshing static assets for revision {revision} (Kotlin skipped)…");
            (files, "static")
        } else {
            println!("Building frontend revision {revision} ({module})…");
            self.build(web_command(root, false)?, "Kotlin build")?;
            (snapshot(&debug, None)?, "Kotlin")
        };
        let mut page = None;
        assets::publish(root, false, || {
            page = Some(generation(root, &linked, revision, mode, triggered)?);
            ensure!(!self.done()?, "session ended during staging");
            Ok(())
        })?;
        let page = page.context("failed to prepare frontend")?;
        self.linked = Some(linked);
        Ok(page)
    }

    fn desktop(&mut self, root: &Path, origin: &str, page: &RwLock<Page>) -> Result<()> {
        // A config edit can change devCsp without a frontend rebuild.
        // Publish the new header only if Cargo produces a usable executable.
        let policy = {
            let page = page.read().unwrap();
            policy(root, std::str::from_utf8(&page.files["/index.html"])?)
        }?;
        // Windows locks running binaries. On Unix we can leave the old
        // window open until Cargo has successfully linked its replacement.
        #[cfg(windows)]
        drop(self.host.take());

        let mut messages = tempfile::tempfile()?;
        let mut cargo = Command::new("cargo");
        cargo
            .current_dir(root)
            .args([
                "build",
                "--manifest-path",
                "src-tauri/Cargo.toml",
                "--message-format=json-render-diagnostics",
            ])
            .env("KTPANE_DEV_SERVER", origin)
            .env(
                "TAURI_CONFIG",
                serde_json::json!({"build":{"devUrl":origin}}).to_string(),
            )
            .stdout(Stdio::from(messages.try_clone()?));
        self.build(cargo, "desktop build")?;
        messages.rewind()?;
        let exe = crate::desktop_binary(BufReader::new(messages))?;
        let mut command = Command::new(exe);
        command.current_dir(root).env("KTPANE_DEV_SERVER", origin);
        drop(self.host.take());
        page.write().unwrap().policy = policy;
        println!("Launching desktop host…");
        self.host = Some(Job::spawn(command)?);
        Ok(())
    }
}

fn watch(root: &Path, desktop: bool) -> Result<()> {
    let stop = Arc::new(AtomicBool::new(false));
    let interrupted = stop.clone();
    ctrlc::set_handler(move || interrupted.store(true, Ordering::Relaxed))?;
    let mut session = Session {
        stop: stop.clone(),
        host: None,
        linked: None,
    };
    let mut active = Sources::scan(root, desktop)?;
    let mut revision = 1;
    println!("First build may download Kotlin and project dependencies.");
    let files = Arc::new(RwLock::new(session.frontend(
        root,
        revision,
        Instant::now(),
        false,
    )?));
    let origin = serve(files.clone(), stop)?;
    println!("Preview  {origin}");
    println!("Watching sources. Only opted-in state survives page reloads. Press Ctrl+C to quit.");
    if desktop {
        session.desktop(root, &origin, &files)?;
        active.refresh_lockfile(root)?;
    }
    let mut pending = None;
    while !session.done()? {
        thread::sleep(POLL);
        let latest = match Sources::scan(root, desktop) {
            Ok(sources) => sources,
            Err(e) => {
                // Editors may briefly remove or rename files while saving.
                eprintln!("watch: {e:#}");
                continue;
            }
        };
        if latest == active {
            pending = None;
            continue;
        }
        // Debounce editor saves; also keep edits made during an in-flight build.
        let Some((last, since)) = pending.take() else {
            pending = Some((latest, Instant::now()));
            continue;
        };
        if last != latest {
            pending = Some((latest, since));
            continue;
        }
        let previous = std::mem::replace(&mut active, latest);
        if previous.web != active.web {
            let static_only = active.only_static_edits(&previous, root);
            match session.frontend(root, revision + 1, since, static_only) {
                Ok(next) => {
                    revision += 1;
                    let mode = next.mode;
                    *files.write().unwrap() = next;
                    println!(
                        "Frontend {revision} ready ({mode}) after {} ms",
                        since.elapsed().as_millis()
                    );
                }
                Err(_) if session.done()? => return Ok(()),
                Err(e) => eprintln!("Keeping frontend {revision}: {e:#}"),
            }
        }
        if previous.native != active.native {
            println!("Native inputs changed, rebuilding desktop host…");
            if let Err(e) = session.desktop(root, &origin, &files) {
                eprintln!("{e:#}. Edit native sources to retry.");
            }
            active.refresh_lockfile(root)?;
        }
    }
    Ok(())
}

pub fn run(root: &Path) -> Result<()> {
    watch(root, true)
}

pub fn preview(root: &Path) -> Result<()> {
    watch(root, false)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn project_files_are_separated_from_generated_outputs() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        for path in [
            "ui/src@wasmJs/Editor.kt",
            "ui/composeResources/files/font.woff2",
            "web-static/boot.mjs",
            "project.yaml",
            "src-tauri/src/main.rs",
            "src-tauri/permissions/main.toml",
            "src-tauri/permissions/autogenerated/window.toml",
            "src-tauri/target/debug/lock",
            "src-tauri/gen/schemas/schema.json",
            "build/tasks/module.yaml",
            ".kotlin/cache.kt",
            "node_modules/dep/unused.kt",
        ] {
            let path = root.join(path);
            fs::create_dir_all(path.parent().unwrap())?;
            fs::write(path, "")?;
        }
        let sources = Sources::scan(root, true)?;
        assert_eq!(sources.web.len(), 4);
        assert_eq!(sources.native.len(), 2);
        let preview = Sources::scan(root, false)?;
        assert_eq!(preview.web, sources.web);
        assert!(preview.native.is_empty());
        Ok(())
    }

    #[test]
    fn csp_respects_explicit_hash_opt_out() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        fs::create_dir(root.join("src-tauri"))?;
        fs::write(
            root.join("src-tauri/tauri.conf.json"),
            r#"{"app":{"security":{"devCsp":"script-src 'self'", "dangerousDisableAssetCspModification":["script-src"]}}}"#,
        )?;
        let header = policy(root, "<script>alert()</script>")?.unwrap();
        assert_eq!(header.value.as_str(), "script-src 'self'");
        Ok(())
    }
}
