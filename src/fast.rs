//! An opt-in, project-local compiler. Amper stays authoritative: it resolves the
//! graph and builds complete generations. Only edits to known app inputs may
//! bypass it. The worker owns private KLIBs, linker cache and generated files.
mod plan;

// Pinned adapter. A different Toolchain may still run through the regular wrapper.
pub const TOOLCHAIN: &str = "0.15.0";
pub const COMPILER: &str = "2.5.0";
pub const JDK: &str = "25";

use crate::{
    assets::{Files, snapshot},
    watch::Job,
};
use anyhow::{Context, Result, bail, ensure};
use plan::{Capture, Plan};
use std::{
    collections::HashMap,
    env, fs,
    io::{BufRead, BufReader, Write},
    path::{Path, PathBuf},
    process::Command,
    sync::mpsc::{self, Receiver, RecvTimeoutError, TryRecvError},
    thread,
    time::{Duration, Instant, SystemTime},
};
use tempfile::TempDir;

const TIMEOUT: Duration = Duration::from_secs(90);
// Notes' first private link can exhaust a 768 MiB heap before its IC exists.
const DEFAULT_HEAP_MB: u64 = 1024;
const WORKER_SOURCE: &str = include_str!("fast/FastCompiler.java");

#[derive(Clone, Copy)]
struct Limits {
    heap_mb: u64,
    idle: Duration,
}

fn setting(key: &str, default: u64, range: std::ops::RangeInclusive<u64>) -> Result<u64> {
    let Some(raw) = env::var_os(key) else {
        return Ok(default);
    };
    raw.to_str()
        .and_then(|s| s.parse().ok())
        .filter(|v| range.contains(v))
        .with_context(|| format!("{key} must be in {range:?}"))
}

pub(crate) struct Fast {
    limits: Limits,
    ready: Option<Prepared>,
    failures: usize,
}

impl Fast {
    pub fn new() -> Result<Self> {
        let heap_mb = setting("KTPANE_FAST_HEAP_MB", DEFAULT_HEAP_MB, 384..=4096)?;
        let idle = setting("KTPANE_FAST_IDLE_SECS", 180, 1..=3600)?;
        println!("Fast compiler enabled (max heap {heap_mb} MiB, idle timeout {idle}s)");
        println!(
            "Fast adapter  Kotlin Toolchain {TOOLCHAIN}, Kotlin {COMPILER}, JDK {JDK}. Other configurations use the standard build."
        );
        Ok(Self {
            limits: Limits {
                heap_mb,
                idle: Duration::from_secs(idle),
            },
            ready: None,
            failures: 0,
        })
    }

    pub fn start_build(&mut self, root: &Path) -> Result<Build> {
        // Even a failed full build can invalidate all the old paths.
        self.ready = None;
        Ok(Build {
            capture: Capture::begin(root)?,
            limits: self.limits,
            next_poll: Instant::now(),
            early: None,
        })
    }

    pub fn finish_build(&mut self, build: Build, root: &Path, module: &str) -> Result<()> {
        let plan = build.capture.finish(root, module)?;
        let early = build.early.filter(|early| early.matches(&plan));
        self.ready = Some(Prepared::new(plan, root, module, &self.limits, early)?);
        println!("Fast compiler configured for edits in {module}/src");
        Ok(())
    }

    pub fn accepts(&self, path: &Path) -> bool {
        self.ready
            .as_ref()
            .is_some_and(|r| r.sources.iter().any(|source| source == path))
    }

    pub fn maintain(&mut self) -> Result<()> {
        let Some(r) = self.ready.as_mut() else {
            return Ok(());
        };
        let Some(worker) = r.worker.as_mut() else {
            return Ok(());
        };
        if worker.warmed()? && worker.last_used.elapsed() >= self.limits.idle {
            r.worker = None;
            println!("Fast compiler stopped (idle)");
        }
        Ok(())
    }

    // A regular Kotlin diagnostic is final. An infrastructure failure instead
    // retries this very save through the wrapper before publishing anything.
    pub fn compile(&mut self, cancelled: impl FnMut() -> Result<bool>) -> Result<Option<Files>> {
        let ready = self.ready.as_mut().context("no current compiler plan")?;
        let result = ready.compile(&self.limits, cancelled)?;
        self.failures = 0;
        Ok(result)
    }

    pub fn failed(&mut self, error: &anyhow::Error) -> bool {
        self.ready = None;
        self.failures += 1;
        let disable = self.failures >= 2;
        let suffix = if disable {
            " for the rest of this session"
        } else {
            ""
        };
        eprintln!("Fast compiler fallback to standard build{suffix}: {error:#}");
        disable
    }
}

type Stamp = (SystemTime, u64);

fn stamp(path: &Path) -> Result<Stamp> {
    let info = path.symlink_metadata()?;
    ensure!(info.is_file(), "missing compiler input {}", path.display());
    Ok((info.modified()?, info.len()))
}

pub(crate) struct Build {
    capture: Capture,
    limits: Limits,
    next_poll: Instant,
    early: Option<Early>,
}

impl Build {
    pub(crate) fn preheat(&mut self, root: &Path, module: &str) {
        if self.early.is_some() || Instant::now() < self.next_poll {
            return;
        }
        self.next_poll = Instant::now() + Duration::from_millis(250);
        if let Ok(plan) = self.capture.preview(module) {
            self.early = Early::start(root, plan, &self.limits).ok();
        }
    }
}

fn scratch(root: &Path) -> Result<TempDir> {
    let dir = tempfile::Builder::new()
        .prefix("fast-")
        .tempdir_in(root.join("build/ktpane"))?;
    fs::write(dir.path().join("FastCompiler.java"), WORKER_SOURCE)?;
    Ok(dir)
}

// A speculative worker can only compile to a disposable scratch directory.
// It has no link arguments, private IC or publication channel until the
// completed KTC build independently authenticates both tasks.
struct Early {
    worker: Worker,
    dir: TempDir,
    plan: Plan,
    toolchain: HashMap<PathBuf, Stamp>,
}

impl Early {
    fn start(root: &Path, plan: Plan, limits: &Limits) -> Result<Self> {
        let dir = scratch(root)?;
        let mut args = plan.compile.clone();
        let output = dir.path().join("warmup");
        fs::create_dir(&output)?;
        *value(&mut args, "-ir-output-dir")? = utf8(&output)?.into();
        fs::write(dir.path().join("warmup.txt"), args.join("\n"))?;
        let mut toolchain = HashMap::new();
        for path in env::split_paths(&plan.classpath).chain([
            plan.java.clone(),
            PathBuf::from(prefixed(&mut args, "-Xplugin=")?.trim_start_matches("-Xplugin=")),
        ]) {
            toolchain.insert(path.clone(), stamp(&path)?);
        }
        let worker = Worker::launch(root, &plan, dir.path(), limits, Launch::Early)?;
        Ok(Self {
            worker,
            dir,
            plan,
            toolchain,
        })
    }

    fn matches(&self, plan: &Plan) -> bool {
        self.plan.java == plan.java
            && self.plan.classpath == plan.classpath
            && self.plan.compile == plan.compile
            && self
                .toolchain
                .iter()
                .all(|(path, old)| stamp(path).ok() == Some(*old))
    }
}

struct Prepared {
    // Kill the JVM before the temporary directory is removed, also on Windows.
    worker: Option<Worker>,
    dir: TempDir,
    root: PathBuf,
    module: String,
    plan: Plan,
    sources: Vec<PathBuf>,
    inputs: HashMap<PathBuf, Stamp>,
    klib: PathBuf,
}

// The linker keys its incremental cache by absolute KLIB paths. A random
// path there would invalidate the entire graph on every session or fallback.
// Keep only compiler data here. Java source and arguments stay ephemeral.
fn cache_dir(root: &Path) -> Result<PathBuf> {
    let base = root.join("build/ktpane/compiler-v1");
    fn verify(path: &Path) -> Result<()> {
        for entry in fs::read_dir(path)? {
            let entry = entry?;
            let kind = entry.file_type()?;
            if kind.is_dir() {
                verify(&entry.path())?;
            } else {
                ensure!(kind.is_file(), "unexpected file in compiler cache");
            }
        }
        Ok(())
    }
    if base.try_exists()? {
        ensure!(base.symlink_metadata()?.is_dir(), "invalid compiler cache");
        verify(&base)?;
        for name in ["klib", "ic"] {
            let path = base.join(name);
            ensure!(
                !path.try_exists()? || path.is_dir(),
                "invalid private cache at {}. Move build/ktpane/compiler-v1 aside and retry",
                path.display()
            );
        }
    } else {
        fs::create_dir(&base)?;
    }
    Ok(base)
}

impl Prepared {
    fn new(
        mut plan: Plan,
        root: &Path,
        module: &str,
        limits: &Limits,
        early: Option<Early>,
    ) -> Result<Self> {
        let (dir, worker) = match early {
            Some(early) => (early.dir, Some(early.worker)),
            None => (scratch(root)?, None),
        };
        let app = root.join(module).join("src");
        let mut sources = Vec::new();
        let mut inputs = HashMap::new();
        let mut track = |path: &Path| -> Result<()> {
            inputs.insert(path.to_owned(), stamp(path)?);
            Ok(())
        };
        track(&plan.java)?;
        for jar in env::split_paths(&plan.classpath) {
            track(&jar)?;
        }
        for arg in &plan.compile {
            if let Some(jar) = arg.strip_prefix("-Xplugin=") {
                track(Path::new(jar))?;
            } else if Path::new(arg).is_absolute() && arg.ends_with(".kt") {
                if Path::new(arg).starts_with(&app) {
                    sources.push(PathBuf::from(arg));
                } else {
                    track(Path::new(arg))?;
                }
            }
        }
        ensure!(!sources.is_empty(), "no editable app sources");
        for lib in env::split_paths(value(&mut plan.compile, "-libraries")?) {
            track(&lib)?;
        }

        // Never have the fast compiler update a directory tracked by Amper.
        // In particular the app KLIB is referenced twice by the linker.
        let base = cache_dir(root)?;
        // The worker only uses this validated command to derive the exact
        // KTC cache key. Never execute a link with the original output paths.
        fs::write(dir.path().join("standard.txt"), plan.link.join("\n"))?;
        let task = base.join("klib");
        fs::create_dir_all(&task)?;
        let klib = task.join(format!("{module}.klib"));
        let original = PathBuf::from(&*value(&mut plan.compile, "-ir-output-dir")?)
            .join(format!("{module}.klib"));
        *value(&mut plan.compile, "-ir-output-dir")? = utf8(&task)?.into();
        let libraries = value(&mut plan.link, "-libraries")?;
        let mut paths = env::split_paths(libraries).collect::<Vec<_>>();
        for lib in &mut paths {
            if *lib == original {
                *lib = klib.clone();
            } else {
                track(lib)?;
            }
        }
        *libraries = env::join_paths(paths)?
            .into_string()
            .map_err(|_| anyhow::anyhow!("invalid library path"))?;
        *prefixed(&mut plan.link, "-Xinclude=")? = format!("-Xinclude={}", utf8(&klib)?);
        *value(&mut plan.link, "-ir-output-dir")? = utf8(&dir.path().join("out"))?.into();
        let cache = prefixed(&mut plan.link, "-Xcache-directory=")?;
        let private = base.join("ic");
        *cache = format!("-Xcache-directory={}", utf8(&private)?);
        for (file, args) in [("compile.txt", &plan.compile), ("link.txt", &plan.link)] {
            fs::write(dir.path().join(file), args.join("\n"))?;
        }
        // Overlap the JVM start and a throwaway link with native startup,
        // including on a second session where disk IC exists but the JVM is cold.
        let mut seed = tempfile::NamedTempFile::new_in(&task)?;
        std::io::copy(&mut fs::File::open(original)?, &mut seed)?;
        seed.persist(&klib)?;
        fs::create_dir(dir.path().join("out"))?;
        let mut worker = worker;
        if let Some(early) = &mut worker
            && early.job.0.try_wait()?.is_none()
            && early.send(b"warm\n").is_ok()
        {
            // Time spent waiting for KTC is outside the private link timeout.
            early.last_used = Instant::now();
            println!("Continuing early JVM preheat with validated link arguments");
        } else {
            drop(worker);
            worker = Some(Worker::launch(
                root,
                &plan,
                dir.path(),
                limits,
                Launch::Warm,
            )?);
        }
        Ok(Self {
            worker,
            dir,
            root: root.into(),
            module: module.into(),
            plan,
            sources,
            inputs,
            klib,
        })
    }

    fn compile(
        &mut self,
        limits: &Limits,
        mut cancelled: impl FnMut() -> Result<bool>,
    ) -> Result<Option<Files>> {
        for (path, previous) in &self.inputs {
            ensure!(
                stamp(path)? == *previous,
                "compiler input changed: {}",
                path.display()
            );
        }
        for path in &self.sources {
            stamp(path)?;
        }
        let dir = self.dir.path();
        let output = dir.join("out");
        if let Some(worker) = &mut self.worker {
            let wait = Instant::now();
            while !worker.warmed()? {
                ensure!(!cancelled()?, "cancelled");
                thread::sleep(Duration::from_millis(60));
            }
            if wait.elapsed() >= Duration::from_millis(50) {
                println!(
                    "Fast compiler: waited {} ms for cache preparation",
                    wait.elapsed().as_millis()
                );
            }
        }
        // Require a completely new output set, even if the compiler returns OK.
        if output.try_exists()? {
            fs::remove_dir_all(&output)?;
        }
        fs::create_dir(&output)?;
        ensure!(
            self.klib
                .parent()
                .is_some_and(|p| p.canonicalize().is_ok_and(|c| c == p)),
            "invalid KLIB directory"
        );
        if self.klib.try_exists()? {
            fs::remove_file(&self.klib)?;
        }
        if self.worker.is_none() {
            self.worker = Some(Worker::launch(
                &self.root,
                &self.plan,
                dir,
                limits,
                Launch::Edit,
            )?);
        }
        let worker = self.worker.as_mut().unwrap();
        if !worker.build(cancelled)? {
            return Ok(None);
        }
        check_output(&output, &self.module).map(Some)
    }
}

fn utf8(path: &Path) -> Result<&str> {
    path.to_str().context("non-UTF-8 compiler path")
}

fn value<'a>(args: &'a mut [String], flag: &str) -> Result<&'a mut String> {
    let index = args
        .iter()
        .position(|s| s == flag)
        .context("missing compiler flag")?;
    args.get_mut(index + 1).context("missing compiler option")
}

fn prefixed<'a>(args: &'a mut [String], prefix: &str) -> Result<&'a mut String> {
    args.iter_mut()
        .find(|s| s.starts_with(prefix))
        .context("missing compiler option")
}

fn check_output(output: &Path, module: &str) -> Result<Files> {
    let suffixes = [".wasm", ".mjs", ".import-object.mjs", ".js-builtins.mjs"];
    let files = snapshot(output, None)?;
    ensure!(files.len() == suffixes.len(), "unexpected linker output");
    for suffix in suffixes {
        let data = files
            .get(&format!("/{module}{suffix}"))
            .context("missing linker output")?;
        ensure!(!data.is_empty(), "empty linker output");
        if suffix == ".wasm" {
            ensure!(data.starts_with(b"\0asm\x01\0\0\0"), "invalid Wasm output");
        }
    }
    Ok(files)
}

#[derive(Clone, Copy)]
enum Launch {
    Early,
    Warm,
    Edit,
}

struct Worker {
    job: Job,
    responses: Receiver<String>,
    launched: Instant,
    last_used: Instant,
    warming: bool,
}

fn unexpected_reply(line: &str) -> anyhow::Error {
    // HotSpot writes this message to stdout when ExitOnOutOfMemoryError
    // terminates the JVM. Don't echo arbitrary worker output into the log.
    if line.contains("java.lang.OutOfMemoryError: Java heap space") {
        anyhow::anyhow!("compiler heap exhausted (adjust KTPANE_FAST_HEAP_MB)")
    } else if line.contains("java.lang.OutOfMemoryError") {
        anyhow::anyhow!("compiler ran out of memory")
    } else {
        anyhow::anyhow!("unexpected worker reply")
    }
}

impl Worker {
    fn launch(
        root: &Path,
        plan: &Plan,
        dir: &Path,
        limits: &Limits,
        launch: Launch,
    ) -> Result<Self> {
        let mut cmd = Command::new(&plan.java);
        cmd.current_dir(root)
            .args([
                "-Xms32m",
                "-XX:+ExitOnOutOfMemoryError",
                "-XX:MaxMetaspaceSize=256m",
                "-XX:ReservedCodeCacheSize=128m",
                "-XX:MaxDirectMemorySize=128m",
                "-XX:G1PeriodicGCInterval=15000",
                "--enable-native-access=ALL-UNNAMED",
            ])
            .arg(format!("-Xmx{}m", limits.heap_mb))
            .arg("-cp")
            .arg(&plan.classpath)
            .arg(dir.join("FastCompiler.java"))
            .arg(dir.join("compile.txt"))
            .arg(dir.join("link.txt"));
        let warming = !matches!(launch, Launch::Edit);
        if matches!(launch, Launch::Early) {
            println!("Preheating Kotlin compiler during standard build");
            cmd.arg(dir.join("standard.txt"))
                .arg(dir.join("warmup.txt"));
        } else if warming {
            cmd.arg(dir.join("standard.txt"));
            println!("Preparing private Wasm cache in the background");
        }
        let mut job = Job::piped(cmd)?;
        let out = job.0.stdout.take().context("missing worker stdout")?;
        let (send, responses) = mpsc::sync_channel(1);
        thread::Builder::new()
            .name("ktpane-compiler".into())
            .spawn(move || {
                for line in BufReader::new(out).lines().map_while(Result::ok) {
                    if send.send(line).is_err() {
                        break;
                    }
                }
            })?;
        println!("Fast compiler started (pid {})", job.0.id());
        Ok(Self {
            job,
            responses,
            launched: Instant::now(),
            last_used: Instant::now(),
            warming,
        })
    }

    fn warmed(&mut self) -> Result<bool> {
        if self.warming {
            match self.responses.try_recv() {
                Ok(line) if line == "WARM" || line == "SEEDED" => {
                    self.warming = false;
                    if line == "SEEDED" {
                        println!("Reused Kotlin Toolchain dependency cache (private copy)");
                    }
                    println!(
                        "Private Wasm cache ready in {} ms",
                        self.launched.elapsed().as_millis()
                    );
                    self.last_used = Instant::now();
                }
                Err(TryRecvError::Empty) => {
                    ensure!(
                        self.last_used.elapsed() < TIMEOUT,
                        "background link timed out"
                    );
                    return Ok(false);
                }
                Ok(line) => return Err(unexpected_reply(&line)).context("background link failed"),
                Err(TryRecvError::Disconnected) => bail!("background worker disconnected"),
            }
        }
        Ok(true)
    }

    fn send(&mut self, command: &[u8]) -> Result<()> {
        self.job
            .0
            .stdin
            .as_mut()
            .context("missing worker stdin")?
            .write_all(command)?;
        Ok(())
    }

    fn build(&mut self, mut cancelled: impl FnMut() -> Result<bool>) -> Result<bool> {
        ensure!(self.job.0.try_wait()?.is_none(), "worker exited");
        self.send(b"build\n")?;
        let start = Instant::now();
        loop {
            ensure!(!cancelled()?, "cancelled");
            ensure!(start.elapsed() < TIMEOUT, "worker timed out");
            let line = match self.responses.recv_timeout(Duration::from_millis(60)) {
                Ok(line) => line,
                Err(RecvTimeoutError::Timeout) => continue,
                Err(RecvTimeoutError::Disconnected) => bail!("worker disconnected"),
            };
            self.last_used = Instant::now();
            if line == "SOURCE_ERROR" {
                return Ok(false);
            }
            let mut parts = line.split_whitespace();
            if parts.next() != Some("OK") {
                return Err(unexpected_reply(&line));
            }
            let compile: u64 = parts.next().context("missing compile duration")?.parse()?;
            let link: u64 = parts.next().context("missing link duration")?.parse()?;
            ensure!(parts.next().is_none(), "malformed worker reply");
            println!("Fast compiler: compile {compile} ms, link {link} ms");
            return Ok(true);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reject_partial_outputs_and_extra_files() -> Result<()> {
        let dir = tempfile::tempdir()?;
        for ext in ["mjs", "import-object.mjs", "js-builtins.mjs"] {
            fs::write(dir.path().join(format!("demo.{ext}")), b"export {}")?;
        }
        assert!(check_output(dir.path(), "demo").is_err());
        let wasm = dir.path().join("demo.wasm");
        fs::write(&wasm, "not-wasm")?;
        assert!(check_output(dir.path(), "demo").is_err());
        fs::write(wasm, b"\0asm\x01\0\0\0")?;
        let files = check_output(dir.path(), "demo")?;
        fs::write(dir.path().join("demo.mjs"), b"poisoned!")?;
        assert_eq!(files["/demo.mjs"].as_ref(), b"export {}");
        fs::write(dir.path().join("index.html"), "unexpected")?;
        assert!(check_output(dir.path(), "demo").is_err());
        Ok(())
    }

    #[test]
    fn repeated_worker_failures_stop_retries() {
        let mut fast = Fast {
            limits: Limits {
                heap_mb: DEFAULT_HEAP_MB,
                idle: Duration::from_secs(180),
            },
            ready: None,
            failures: 0,
        };
        let failure = anyhow::anyhow!("worker disconnected");
        assert!(!fast.failed(&failure));
        assert!(fast.failed(&failure));
    }

    #[test]
    fn distinguish_heap_pressure_from_other_worker_failures() {
        let line = "Terminating due to java.lang.OutOfMemoryError: Java heap space";
        assert!(
            unexpected_reply(line)
                .to_string()
                .contains("KTPANE_FAST_HEAP_MB")
        );
        let meta = "Terminating due to java.lang.OutOfMemoryError: Metaspace";
        assert!(
            !unexpected_reply(meta)
                .to_string()
                .contains("KTPANE_FAST_HEAP_MB")
        );
        assert!(
            !unexpected_reply("private data")
                .to_string()
                .contains("private data")
        );
    }

    #[cfg(unix)]
    #[test]
    fn never_write_through_linked_cache_entries() -> Result<()> {
        let tmp = tempfile::tempdir()?;
        let path = tmp.path().join("build/ktpane");
        fs::create_dir_all(&path)?;
        let cache = cache_dir(tmp.path())?;
        std::os::unix::fs::symlink(tmp.path(), cache.join("ic"))?;
        assert!(cache_dir(tmp.path()).is_err());
        Ok(())
    }

    #[cfg(unix)]
    #[test]
    fn worker_protocol_separates_diagnostics_from_crashes() -> Result<()> {
        use std::os::unix::fs::PermissionsExt;
        let tmp = tempfile::tempdir()?;
        let executable = tmp.path().join("fake-java");
        fs::write(
            &executable,
            r#"#!/bin/sh
set -eu
case " $* " in *" -Xmx512m "*) ;; *) exit 1;; esac
echo WARM
read -r op
echo SOURCE_ERROR
read -r op
echo 'OK 1 2'
read -r op
exit 137
"#,
        )?;
        fs::set_permissions(&executable, fs::Permissions::from_mode(0o700))?;
        let plan = Plan {
            java: executable,
            classpath: String::new(),
            compile: vec![],
            link: vec![],
        };
        let limits = Limits {
            heap_mb: 512,
            idle: Duration::from_secs(1),
        };
        let mut w = Worker::launch(tmp.path(), &plan, tmp.path(), &limits, Launch::Warm)?;
        while !w.warmed()? {
            thread::sleep(Duration::from_millis(10));
        }
        assert!(!w.build(|| Ok(false))?);
        assert!(w.build(|| Ok(false))?);
        assert!(w.build(|| Ok(false)).is_err());
        Ok(())
    }
}
