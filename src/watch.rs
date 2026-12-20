//! Watched development sessions. Serve an immutable generation in memory so
//! Windows file locks, compilation failures and asset swaps never break reads.
use crate::{
    assets::{self, Files, snapshot},
    fast::Fast,
    web_command,
};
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
        Arc, Condvar, Mutex,
        atomic::{AtomicBool, AtomicUsize, Ordering},
    },
    thread,
    time::{Duration, Instant, SystemTime},
};
use tiny_http::{Header, Method, Request, Response, Server, StatusCode};

const POLL: Duration = Duration::from_millis(80);
const SETTLE: Duration = Duration::from_millis(40);
// Leave same-origin HTTP/1.1 connections free for scripts, Wasm and fonts
// even when several preview tabs subscribe in one browser.
const MAX_SUBSCRIBERS: usize = 4;
const SUBSCRIPTION_TIMEOUT: Duration = Duration::from_secs(10);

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
  // Older runtimes may have no shared IME state.
  let composing = null;
  addEventListener("compositionstart", e => { composing = e.composedPath()[0]; }, true);
  const clear = e => {
    if (e.target === window || e.composedPath()[0] === composing) composing = null;
  };
  addEventListener("compositionend", clear, true);
  addEventListener("blur", clear, true);
  async function check(subscribe = true) {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), subscribe ? 15000 : 3000);
    try {
      const path = subscribe ? "/__ktpane/changes/" + version : "/__ktpane/revision";
      const res = await fetch(path, {cache: "no-store", signal: controller.signal});
      const current = res.ok && await res.text();
      if (current && /^\d+$/.test(current)) {
        if (current === version) {
          // Idle timeout or a successful fallback check. Reconnect with no gap.
          void check();
          return;
        }
        if (window.ktpaneInput?.composing ?? composing) {
          setTimeout(() => check(false), 250);
          return;
        }
        const before = new Event("ktpane:before-reload", {cancelable: true});
        if (dispatchEvent(before)) location.reload();
        else setTimeout(() => check(false), 400);
        return;
      }
    } catch {} finally { clearTimeout(timeout); }
    // A dropped or refused subscription must not disable automatic refresh.
    setTimeout(() => check(false), 250);
  }
  void check();
})();"#;

struct Page {
    files: Files,
    skiko_url: Option<String>,
    policy: Option<Header>,
    revision: u64,
    mode: &'static str,
    triggered: Instant,
    reported: bool,
}

struct Frontend {
    page: Mutex<Page>,
    published: Condvar,
    subscribers: AtomicUsize,
}

impl Frontend {
    // Long polls never occupy an asset worker. Check the revision under the
    // same lock as publication so even a save during reconnect is observed.
    fn subscribe(self: &Arc<Self>, request: Request, revision: u64) -> std::io::Result<()> {
        if self.subscribers.fetch_add(1, Ordering::Relaxed) >= MAX_SUBSCRIBERS {
            self.subscribers.fetch_sub(1, Ordering::Relaxed);
            return request
                .respond(Response::empty(503).with_header(header("Cache-Control", "no-store")));
        }
        let files = self.clone();
        thread::Builder::new()
            .spawn(move || {
                let (page, _) = files
                    .published
                    .wait_timeout_while(files.page.lock().unwrap(), SUBSCRIPTION_TIMEOUT, |page| {
                        page.revision == revision
                    })
                    .unwrap();
                let current = page.revision;
                drop(page);
                let _ = request.respond(
                    Response::from_string(current.to_string())
                        .with_header(header("Cache-Control", "no-store"))
                        .with_header(header("Cross-Origin-Resource-Policy", "same-origin"))
                        .with_header(header("X-Content-Type-Options", "nosniff")),
                );
                files.subscribers.fetch_sub(1, Ordering::Relaxed);
            })
            .inspect_err(|_| {
                self.subscribers.fetch_sub(1, Ordering::Relaxed);
            })?;
        Ok(())
    }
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
    let config = crate::project::tauri_config(root)?;
    crate::project::check_host_frontend(root, &config)?;
    let security = &config["app"]["security"];
    ensure!(
        security.get("devCsp").is_none() || security.get("dev-csp").is_none(),
        "ambiguous devCsp and dev-csp in Tauri security configuration"
    );
    let csp = security
        .get("devCsp")
        .or_else(|| security.get("dev-csp"))
        .filter(|v| !v.is_null())
        .unwrap_or(&security["csp"]);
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
    let alias = "dangerous-disable-asset-csp-modification";
    let canonical = "dangerousDisableAssetCspModification";
    ensure!(
        security.get(canonical).is_none() || security.get(alias).is_none(),
        "ambiguous {alias} and {canonical} in Tauri security configuration"
    );
    let disabled = security.get(alias).unwrap_or(&security[canonical]);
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

// Give only the exact Skiko binary a durable URL in the in-memory dev
// generation. Leave custom loaders, application code and disk outputs alone.
fn cache_skiko(files: &mut Files) -> Option<String> {
    const REF: &str = r#"new URL("skiko.wasm",import.meta.url)"#;
    let loader = files.get("/skiko.mjs")?;
    if format!("{:x}", Sha256::digest(loader))
        != "b8962ce158037b2930e0a976133c38ae3cd836cbf2c0426cec19fb6c95a76512"
    {
        return None;
    }
    let digest = Sha256::digest(files.get("/skiko.wasm")?);
    let url = format!("skiko.wasm?sha256={digest:x}");
    let updated = std::str::from_utf8(loader).ok()?.replacen(
        REF,
        &format!(r#"new URL("{url}",import.meta.url)"#),
        1,
    );
    files.insert("/skiko.mjs".into(), updated.into_bytes().into());
    Some(format!("/{url}"))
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
        skiko_url: cache_skiko(&mut files),
        files,
        policy,
        revision,
        mode,
        triggered,
        reported: false,
    })
}

fn header(name: &str, value: &str) -> Header {
    Header::from_bytes(name, value).expect("static header with ASCII value")
}

fn respond(request: Request, host: &str, files: &Arc<Frontend>) -> std::io::Result<()> {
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
    if let Some(version) = path.strip_prefix("/__ktpane/changes/") {
        if request.method() != &Method::Get {
            return request.respond(Response::empty(405));
        }
        let Ok(revision) = version.parse::<u64>() else {
            return request.respond(Response::empty(400));
        };
        return files.subscribe(request, revision);
    }
    if let Some(version) = path.strip_prefix("/__ktpane/ready/") {
        let status = {
            let mut page = files.page.lock().unwrap();
            if version.parse::<u64>().ok() == Some(page.revision)
                && request.method() == &Method::Get
            {
                if !page.reported {
                    page.reported = true;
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
    let (bytes, policy, immutable) = {
        let page = files.page.lock().unwrap();
        (
            page.files.get(path.as_ref()).cloned(),
            page.policy.clone(),
            page.skiko_url.as_deref() == Some(request.url()),
        )
    };
    if !immutable && request.url().starts_with("/skiko.wasm?sha256=") {
        // An old loader racing a new generation must not consume a new
        // binary under its previous digest.
        return request
            .respond(Response::empty(409).with_header(header("Cache-Control", "no-store")));
    }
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
        header(
            "Cache-Control",
            if immutable {
                "private, max-age=31536000, immutable"
            } else {
                "no-store"
            },
        ),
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

fn serve(files: Arc<Frontend>, stop: Arc<AtomicBool>) -> Result<String> {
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
    fn edit(&self, previous: &Self, root: &Path, fast: Option<&Fast>) -> Edit {
        if self.only_static_edits(previous, root) {
            return Edit::Static;
        }
        if let Some(fast) = fast
            && self.native == previous.native
            && self.web.len() == previous.web.len()
            && self.web.iter().all(|(path, stamp)| {
                previous
                    .web
                    .get(path)
                    .is_some_and(|old| old == stamp || fast.accepts(path))
            })
        {
            return Edit::App;
        }
        Edit::Full
    }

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
pub(crate) struct Job(pub(crate) Child);

impl Job {
    fn spawn(mut cmd: Command) -> Result<Self> {
        cmd.stdin(Stdio::null());
        Self::start(cmd)
    }

    pub(crate) fn piped(mut cmd: Command) -> Result<Self> {
        cmd.stdin(Stdio::piped()).stdout(Stdio::piped());
        Self::start(cmd)
    }

    fn start(mut cmd: Command) -> Result<Self> {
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

enum Edit {
    Static,
    App,
    Full,
}

struct Session {
    stop: Arc<AtomicBool>,
    host: Option<Job>,
    linked: Option<Files>,
    fast_files: Files,
    static_reuse: bool,
    fast: Option<Fast>,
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

    fn build(&mut self, command: Command, stage: &str, mut tick: impl FnMut()) -> Result<()> {
        let mut job = Job::spawn(command)?;
        loop {
            if self.done()? {
                bail!("session ended during {stage}");
            }
            if let Some(status) = job.0.try_wait()? {
                ensure!(status.success(), "{stage} failed ({status})");
                return Ok(());
            }
            tick();
            thread::sleep(Duration::from_millis(60));
        }
    }

    fn build_web(&mut self, root: &Path, module: &str) -> Result<()> {
        let mut capture = self.fast.as_mut().map(|fast| fast.start_build(root));
        self.build(web_command(root, false)?, "Kotlin build", || {
            if let Some(Ok(build)) = &mut capture {
                build.preheat(root, module);
            }
        })?;
        if let (Some(fast), Some(capture)) = (&mut self.fast, capture)
            && let Err(e) = capture.and_then(|record| fast.finish_build(record, root, module))
        {
            // A cache hit can legitimately have no compiler invocation. Capture
            // the next standard build, never reuse a log from another session.
            eprintln!("Fast compiler waiting for a compatible standard build: {e:#}");
        }
        Ok(())
    }

    fn fast_edit(&mut self) -> Result<bool> {
        let Some(mut fast) = self.fast.take() else {
            return Ok(false);
        };
        let result = fast.compile(|| self.done());
        if let Err(error) = &result {
            ensure!(!self.done()?, "session ended during compilation");
            if !fast.failed(error) {
                self.fast = Some(fast);
            }
            return Ok(false);
        }
        self.fast = Some(fast);
        self.fast_files =
            result?.context("Kotlin compilation failed (fix the source and save again)")?;
        Ok(true)
    }

    fn frontend(
        &mut self,
        root: &Path,
        revision: u64,
        triggered: Instant,
        edit: Edit,
        publish_if: impl FnOnce() -> Result<()>,
    ) -> Result<Page> {
        // A failed save must never let a later CSS-only change publish stale
        // Kotlin. Keep the last trusted baseline for fixing a source error.
        let allow_static = std::mem::take(&mut self.static_reuse);
        let module = crate::project::web_module(root)?;
        let debug = root.join(format!("build/tasks/_{module}_buildWasmJsAppWasmJsDebug"));
        let reusable = !matches!(edit, Edit::Full)
            && self
                .linked
                .as_ref()
                .is_some_and(|old| snapshot(&debug, Some(old)).is_ok_and(|now| &now == old));
        let mode = if matches!(edit, Edit::Static) && reusable && allow_static {
            println!("Refreshing static assets for revision {revision} (Kotlin skipped)…");
            "static"
        } else {
            println!("Building frontend revision {revision} ({module})…");
            if matches!(edit, Edit::App) && reusable && self.fast_edit()? {
                "fast"
            } else {
                self.linked = None;
                self.fast_files.clear();
                self.build_web(root, &module)?;
                self.linked = Some(snapshot(&debug, None)?);
                "Kotlin"
            }
        };
        let linked = self.linked.take().context("missing debug baseline")?;
        let mut page = None;
        // Keep ownership with the successful revision, independently of the
        // worker lifetime. Arc clones share the Wasm buffer with the page.
        let mut compiled = linked.clone();
        compiled.extend(self.fast_files.clone());
        let result = assets::publish_debug(root, &compiled, || {
            page = Some(generation(root, &compiled, revision, mode, triggered)?);
            ensure!(!self.done()?, "session ended during staging");
            publish_if()
        });
        self.linked = Some(linked);
        result?;
        let page = page.context("failed to prepare frontend")?;
        self.static_reuse = true;
        Ok(page)
    }

    // The application is the only authority on unsaved data. Closing it normally
    // runs its existing close guards (also for custom or legacy hosts). A cancelled
    // close leaves both the process and the served generation untouched.
    fn wait_for_close(&mut self) -> Result<()> {
        println!(
            "Native changes pending. Save your work and close the app normally to rebuild. Cancel close to keep working. Ctrl+C terminates the session."
        );
        while !self.stop.load(Ordering::Relaxed) {
            let Some(host) = self.host.as_mut() else {
                break;
            };
            if let Some(status) = host.0.try_wait()? {
                self.host.take();
                ensure!(status.success(), "desktop host exited with {status}");
                break;
            }
            self.maintain_worker();
            thread::sleep(POLL);
        }
        Ok(())
    }

    fn maintain_worker(&mut self) {
        if let Some(fast) = &mut self.fast
            && let Err(e) = fast.maintain()
            && fast.failed(&e)
        {
            self.fast = None;
        }
    }

    fn desktop(&mut self, root: &Path, origin: &str, files: &Frontend) -> Result<()> {
        // A config edit can change devCsp without a frontend rebuild.
        // Publish the new header only if Cargo produces a usable executable.
        let expected = crate::project::tauri_config(root)?;
        let index = files.page.lock().unwrap().files["/index.html"].clone();
        let policy = policy(root, std::str::from_utf8(&index)?)?;
        ensure!(
            self.host.is_none(),
            "close the application before rebuilding the host"
        );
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
        self.build(cargo, "desktop build", || {})?;
        messages.rewind()?;
        let exe = crate::desktop_binary(BufReader::new(messages))?;
        crate::bundle::target_triple(&exe)?;
        crate::project::verify_config(root, &expected)?;
        let mut command = Command::new(exe);
        command.current_dir(root).env("KTPANE_DEV_SERVER", origin);
        files.page.lock().unwrap().policy = policy;
        println!("Launching desktop host…");
        self.host = Some(Job::spawn(command)?);
        Ok(())
    }
}

fn watch(root: &Path, desktop: bool, fast: bool) -> Result<()> {
    let stop = Arc::new(AtomicBool::new(false));
    let interrupted = stop.clone();
    ctrlc::set_handler(move || interrupted.store(true, Ordering::Relaxed))?;
    let mut session = Session {
        stop: stop.clone(),
        host: None,
        linked: None,
        fast_files: Files::new(),
        static_reuse: false,
        fast: fast.then(Fast::new).transpose()?,
    };
    let mut active = Sources::scan(root, desktop)?;
    let mut revision = 1;
    println!("First build may download Kotlin and project dependencies.");
    let files = Arc::new(Frontend {
        page: Mutex::new(session.frontend(
            root,
            revision,
            Instant::now(),
            Edit::Full,
            || Ok(()),
        )?),
        published: Condvar::new(),
        subscribers: AtomicUsize::new(0),
    });
    let origin = serve(files.clone(), stop)?;
    println!("Preview  {origin}");
    println!("Watching sources. Only opted-in state survives page reloads. Press Ctrl+C to quit.");
    if desktop {
        session.desktop(root, &origin, &files)?;
        active.refresh_lockfile(root)?;
    }
    let mut pending = None;
    let mut unpublished = false;
    let mut restart = false;
    let mut frontend_failed = false;
    while !session.done()? {
        session.maintain_worker();
        // Require two equal scans after the last write. The shorter interval
        // applies only while an editor save is in progress.
        thread::sleep(if pending.is_some() { SETTLE } else { POLL });
        let latest = match Sources::scan(root, desktop) {
            Ok(sources) => sources,
            Err(e) => {
                // Editors may briefly remove or rename files while saving.
                eprintln!("watch: {e:#}");
                continue;
            }
        };
        if latest == active && !unpublished && (!restart || frontend_failed) {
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
        if latest.native != active.native && session.host.is_some() {
            session.wait_for_close()?;
            // Pick up any additional edits made while the window stayed open,
            // even if the initial native edit was subsequently reverted.
            restart = true;
            continue;
        }
        let previous = std::mem::replace(&mut active, latest);
        // Never pair a newly compiled host with a failed or superseded UI.
        // If the build fails, sleep until another edit, including a config fix.
        restart |= previous.native != active.native;
        if previous.web != active.web || unpublished || frontend_failed {
            // If an editor created and then removed a temporary input during
            // the previous build, retry even though the stamps match again.
            let edit = if previous.web == active.web {
                Edit::Full
            } else {
                active.edit(&previous, root, session.fast.as_ref())
            };
            unpublished = false;
            // A native edit can arrive during a Kotlin build. Check before
            // committing either the staged tree or the page served to the app.
            let publish_if_current = || {
                unpublished = !Sources::scan(root, desktop).is_ok_and(|now| now == active);
                ensure!(!unpublished, "inputs changed during frontend build");
                Ok(())
            };
            match session.frontend(root, revision + 1, since, edit, publish_if_current) {
                Err(_) if unpublished => {
                    println!("Newer edit detected, skipping superseded revision");
                    continue;
                }
                Ok(next) => {
                    frontend_failed = false;
                    revision += 1;
                    let mode = next.mode;
                    *files.page.lock().unwrap() = next;
                    println!(
                        "Frontend {revision} ready ({mode}) after {} ms",
                        since.elapsed().as_millis()
                    );
                    files.published.notify_all();
                }
                Err(_) if session.done()? => return Ok(()),
                Err(e) => {
                    frontend_failed = true;
                    eprintln!("Keeping frontend {revision}: {e:#}");
                    continue;
                }
            }
        }
        if restart {
            restart = false;
            println!("Native inputs changed, rebuilding desktop host…");
            if let Err(e) = session.desktop(root, &origin, &files) {
                eprintln!("{e:#}. Edit native sources to retry.");
            }
            active.refresh_lockfile(root)?;
        }
    }
    Ok(())
}

pub fn run(root: &Path, fast: bool) -> Result<()> {
    watch(root, true, fast)
}

pub fn preview(root: &Path) -> Result<()> {
    watch(root, false, false)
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
