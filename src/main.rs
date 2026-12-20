mod assets;
mod bundle;
mod capabilities;
mod changes;
mod doctor;
mod examples;
mod fast;
mod fonts;
mod init;
mod project;
mod scaffold;
mod upgrade;
mod watch;

use clap::{Parser, Subcommand};

use anyhow::{Context, Result, ensure};
use std::{
    env,
    path::{Path, PathBuf},
    process::{Command, ExitCode},
    time::Instant,
};

const WRAPPER: &str = if cfg!(windows) {
    "kotlin.bat"
} else {
    "kotlin"
};

#[derive(Parser)]
#[command(
    version,
    about = "Create and run Compose Web/Wasm desktop apps on Tauri"
)]
struct Cli {
    /// Directory containing project.yaml (defaults to the current project).
    #[arg(long, global = true, value_name = "PATH")]
    project: Option<PathBuf>,
    #[command(subcommand)]
    action: Action,
}

#[derive(Subcommand)]
enum Action {
    /// Create a self-contained app without running build scripts or accessing the network.
    New {
        path: PathBuf,
        #[arg(long, value_enum, default_value = "minimal")]
        template: scaffold::Template,
        /// Application identifier, e.g. dev.example.notes.
        #[arg(long)]
        id: Option<String>,
    },
    /// Add a Tauri host without replacing your Kotlin entry point.
    Init {
        /// Select a top-level wasm-js/app module.
        #[arg(long)]
        module: Option<String>,
        #[arg(long)]
        name: Option<String>,
        #[arg(long)]
        id: Option<String>,
        #[arg(long)]
        dry_run: bool,
    },
    /// Grant access to a supported desktop capability for the local main window.
    Add {
        #[arg(value_enum)]
        capability: scaffold::Capability,
        #[arg(long)]
        dry_run: bool,
    },
    /// Update framework sources from this CLI, preserving application code and permissions.
    Upgrade {
        #[arg(long)]
        dry_run: bool,
    },
    /// Remove staged KtPane assets, keeping sources, Rust output and Kotlin caches.
    Clean {
        #[arg(long)]
        dry_run: bool,
    },
    /// Check project structure and tools without running the Kotlin wrapper.
    Doctor {
        /// Require compatible Tauri bundling tools when packaging is enabled.
        #[arg(long)]
        build: bool,
    },
    /// Compile and stage the debug frontend in build/ktpane/web.
    Web,
    /// Serve the app in a browser with automatic refresh and no desktop capabilities.
    Preview,
    /// Launch and watch the app. Frontend refresh resets in-memory state.
    Dev {
        /// Reuse a bounded Kotlin/Wasm compiler for app edits, with standard build fallback.
        #[arg(long, conflicts_with = "no_watch")]
        fast: bool,
        /// Build once. Restart manually after edits.
        #[arg(long)]
        no_watch: bool,
    },
    /// Compile release assets and the desktop host. Package when enabled in tauri.conf.json.
    Build {
        /// Skip Tauri CLI and emit just the standalone executable.
        #[arg(long)]
        no_bundle: bool,
    },
}

fn main() -> ExitCode {
    match run() {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("ktpane: {e:#}");
            ExitCode::FAILURE
        }
    }
}

fn run() -> Result<()> {
    let Cli {
        project: path,
        action,
    } = Cli::parse();
    if let Action::New {
        path: target,
        template,
        id,
    } = action
    {
        ensure!(
            path.is_none(),
            "provide a destination directly, e.g. ktpane new my-app"
        );
        return scaffold::create(&target, template, id);
    }
    let explicit = path.is_some();
    let root = path.unwrap_or_else(|| {
        let lab = Path::new("examples/ime-lab");
        if !Path::new("project.yaml").exists() && lab.join("project.yaml").is_file() {
            lab.to_owned()
        } else {
            PathBuf::from(".")
        }
    });
    let root = root
        .canonicalize()
        .with_context(|| format!("cannot open {}", root.display()))?;
    if let Action::Doctor { build } = action {
        let in_project = explicit
            || [
                "project.yaml",
                "ktpane.toml",
                "src-tauri",
                "webApp/module.yaml",
            ]
            .iter()
            .any(|name| root.join(name).exists());
        if in_project {
            println!("Project  {}", root.display());
        }
        return doctor::run(in_project.then_some(&root), build);
    }
    println!("Project  {}", root.display());
    if let Action::Init {
        module,
        name,
        id,
        dry_run,
    } = action
    {
        return init::attach(&root, module, name, id, dry_run);
    }
    if let Action::Add {
        dry_run,
        capability,
    } = action
    {
        return scaffold::enable(&root, capability, dry_run);
    }
    if let Action::Upgrade { dry_run } = action {
        return upgrade::run(&root, dry_run);
    }
    if let Action::Clean { dry_run } = action {
        ensure!(
            root.join("project.yaml").is_file(),
            "clean requires a Kotlin project"
        );
        return assets::clean(&root, dry_run);
    }
    check_project(&root, &action)?;

    let _lock = assets::lock(&root)?;
    match action {
        Action::Preview => watch::preview(&root),
        Action::Web => {
            compile_web(&root, false)?;
            assets::publish(&root, || Ok(()))
        }
        Action::Dev { no_watch, fast } => {
            let config = project::tauri_config(&root)?;
            project::check_host_frontend(&root, &config)?;
            if !no_watch {
                return watch::run(&root, fast);
            }
            compile_web(&root, false)?;
            assets::publish(&root, || {
                project::verify_config(&root, &config)?;
                println!("Launching once. Quit and run ktpane dev again after edits.");
                let result = cargo(&root, "run")
                    .status()
                    .context("cannot start cargo run")?;
                ensure!(result.success(), "desktop host exited with {result}");
                Ok(())
            })
        }
        Action::Build { no_bundle } => {
            let config = project::tauri_config(&root)?;
            project::check_host_frontend(&root, &config)?;
            let package = !no_bundle && project::bundle_active(&config)?;
            if package {
                println!("Tauri CLI  {}", bundle::probe(true)?);
            }
            compile_web(&root, true)?;
            assets::publish_release(&root, |verify| build_host(&root, &config, package, verify))
        }
        Action::Init { .. }
        | Action::Clean { .. }
        | Action::Upgrade { .. }
        | Action::Add { .. }
        | Action::Doctor { .. }
        | Action::New { .. } => unreachable!(),
    }
}

fn check_project(root: &Path, action: &Action) -> Result<()> {
    let module = format!("{}/module.yaml", project::web_module(root)?);
    let mut files = vec!["project.yaml", WRAPPER, &module];
    if !matches!(action, Action::Web | Action::Preview) {
        files.extend(["src-tauri/Cargo.toml", project::TAURI_CONFIG]);
    }
    let missing: Vec<_> = files
        .into_iter()
        .filter(|name| !root.join(name).is_file())
        .collect();
    ensure!(
        missing.is_empty(),
        "missing project files: {} (check --project)",
        missing.join(", ")
    );
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        ensure!(
            root.join(WRAPPER).metadata()?.permissions().mode() & 0o111 != 0,
            "{} is not executable",
            root.join(WRAPPER).display()
        );
    }
    Ok(())
}

fn web_command(root: &Path, release: bool) -> Result<Command> {
    let mut command = Command::new(root.join(WRAPPER));
    if let Some(cache) = env::var_os("KTPANE_KOTLIN_CACHE_DIR") {
        ensure!(!cache.is_empty(), "KTPANE_KOTLIN_CACHE_DIR cannot be empty");
        let mut arg = std::ffi::OsString::from("--shared-cache-dir=");
        arg.push(std::path::absolute(cache)?);
        command.arg(arg);
    }
    command
        .current_dir(root)
        .args(["build", "-m", &project::web_module(root)?]);
    if release {
        command.args(["--variant", "release"]);
    }
    Ok(command)
}

fn compile_web(root: &Path, release: bool) -> Result<()> {
    let mut command = web_command(root, release)?;
    println!(
        "Building {}. First build may download Kotlin and project dependencies.",
        project::web_module(root)?
    );
    let start = Instant::now();
    let status = command
        .status()
        .with_context(|| format!("cannot run {WRAPPER}"))?;
    ensure!(status.success(), "Kotlin build failed ({status})");
    println!(
        "Web build finished in {:.2}s",
        start.elapsed().as_secs_f64()
    );
    Ok(())
}

fn cargo(root: &Path, subcommand: &str) -> Command {
    let mut cargo = Command::new("cargo");
    cargo.current_dir(root).args([
        subcommand,
        "--manifest-path",
        "src-tauri/Cargo.toml",
        "--features",
        "custom-protocol",
    ]);
    cargo
}

// A Cargo workspace can produce helper binaries too. Keep dev and release
// consistent and never bundle whichever executable happens to finish first.
fn desktop_binary(messages: impl std::io::BufRead) -> Result<PathBuf> {
    let mut executable = None;
    for line in messages.lines() {
        let Ok(event) = serde_json::from_str::<serde_json::Value>(&line?) else {
            continue;
        };
        if event["reason"] == "compiler-artifact"
            && event["target"]["kind"][0] == "bin"
            && let Some(exe) = event["executable"].as_str()
        {
            ensure!(
                executable.is_none(),
                "multiple desktop binaries in src-tauri"
            );
            executable = Some(PathBuf::from(exe));
        }
    }
    let path = executable.context("Cargo did not report a desktop binary")?;
    ensure!(path.is_file(), "missing Cargo output {}", path.display());
    Ok(path)
}

fn build_host(
    root: &Path,
    config: &serde_json::Value,
    package: bool,
    verify: &dyn Fn() -> Result<()>,
) -> Result<()> {
    project::verify_config(root, config)?;
    // Use Cargo's artifact path even when the user has customized target-dir or the target triple.
    let output = cargo(root, "build")
        .args(["--release", "--message-format=json-render-diagnostics"])
        .stderr(std::process::Stdio::inherit())
        .output()
        .context("cannot start cargo build")?;
    ensure!(
        output.status.success(),
        "desktop build failed ({})",
        output.status
    );
    let executable = desktop_binary(output.stdout.as_slice())?;
    project::verify_config(root, config)?;
    let triple = bundle::target_triple(&executable)?;
    if package {
        bundle::bundle(root, &executable, config, triple, verify)?;
        println!("Release binary  {}", executable.display());
    } else {
        verify()?;
        println!("Release binary  {} (no installer)", executable.display());
    }
    Ok(())
}
