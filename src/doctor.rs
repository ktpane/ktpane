//! Local diagnostics. Don't invoke project code, build scripts or a network resolver.
use crate::{WRAPPER, capabilities, project};
use anyhow::{Context, Result, bail, ensure};
use semver::Version;
use serde_json::Value;
use serde_yaml_ng::Value as Yaml;
use std::{env, fs, path::Path, process::Command};

#[derive(Default)]
struct Report {
    errors: usize,
    warnings: usize,
}

impl Report {
    fn issue(&mut self, required: bool, message: impl std::fmt::Display) {
        if required {
            self.errors += 1;
            eprintln!("[error] {message}");
        } else {
            self.warnings += 1;
            println!("[warn] {message}");
        }
    }
}

// Run version probes outside the project to avoid Cargo aliases, directory
// toolchain overrides and automatic installation triggered by rust-toolchain.
fn probe(work: &Path, program: &Path, args: &[&str]) -> Result<String> {
    let output = Command::new(program)
        .args(args)
        .current_dir(work)
        .env("CARGO_NET_OFFLINE", "true")
        .env("RUSTUP_AUTO_INSTALL", "0")
        .output()?;
    ensure!(output.status.success(), "exited with {}", output.status);
    Ok(String::from_utf8_lossy(&output.stdout).trim().to_owned())
}

fn version(text: &str) -> Option<Version> {
    text.split_ascii_whitespace()
        .find_map(|part| Version::parse(part.trim_start_matches('v')).ok())
}

fn tools(work: &Path, report: &mut Report, minimum: Option<&Version>) {
    for tool in ["rustc", "cargo"] {
        match probe(work, Path::new(tool), &["--version"]) {
            Ok(text) => match version(&text) {
                Some(v) => {
                    println!("{tool}  {v}");
                    // Cargo ignores pre-release identifiers for rust-version.
                    if let Some(min) = minimum
                        && (v.major, v.minor, v.patch) < (min.major, min.minor, min.patch)
                    {
                        report.issue(
                            true,
                            format_args!("{tool} {v} is too old. Select Rust {min} or later."),
                        );
                    }
                }
                None => report.issue(
                    false,
                    format_args!("{tool} runs but its version could not be verified"),
                ),
            },
            Err(e) => report.issue(
                true,
                format_args!("cannot run {tool} ({e}). Check your Rust toolchain and PATH."),
            ),
        }
    }
}

#[cfg(target_os = "macos")]
fn platform(work: &Path, report: &mut Report, required: bool) {
    let tools = probe(work, Path::new("/usr/bin/xcode-select"), &["-p"]);
    if tools.is_ok_and(|dir| {
        [
            "usr/bin/clang",
            "Toolchains/XcodeDefault.xctoolchain/usr/bin/clang",
        ]
        .iter()
        .any(|path| Path::new(&dir).join(path).is_file())
    }) {
        println!("Apple developer tools  selected, clang present");
    } else {
        report.issue(
            required,
            "select Xcode or Command Line Tools with xcode-select and verify clang",
        );
    }
    if !Path::new("/usr/bin/codesign").is_file() {
        report.issue(false, "codesign missing. App bundling needs codesign.");
    }
}

#[cfg(target_os = "linux")]
fn platform(work: &Path, report: &mut Report, required: bool) {
    for (tool, args, hint) in [
        ("cc", &["--version"][..], "a native C compiler"),
        (
            "pkg-config",
            &["--modversion", "gtk+-3.0"],
            "pkg-config and GTK 3 development files",
        ),
        (
            "pkg-config",
            &["--modversion", "webkit2gtk-4.1"],
            "pkg-config and WebKitGTK 4.1 development files",
        ),
    ] {
        if probe(work, Path::new(tool), args).is_ok() {
            println!("Detected {hint}");
        } else {
            report.issue(
                required,
                format_args!(
                    "cannot verify {hint}. Check your distribution's Tauri prerequisites."
                ),
            );
        }
    }
}

#[cfg(target_os = "windows")]
fn platform(work: &Path, report: &mut Report, _required: bool) {
    let tools = env::var_os("ProgramFiles(x86)")
        .map(|p| std::path::PathBuf::from(p).join(r"Microsoft Visual Studio\Installer\vswhere.exe"))
        .and_then(|exe| {
            probe(
                work,
                &exe,
                &[
                    "-latest",
                    "-products",
                    "*",
                    "-requires",
                    "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
                    "-property",
                    "installationVersion",
                ],
            )
            .ok()
        });
    if tools.is_some_and(|s| !s.is_empty()) {
        println!("Visual C++ Build Tools  detected");
    } else {
        report.issue(false, "MSVC not verified. Check Visual Studio Desktop development with C++ and the Windows SDK.");
    }
    // Microsoft documents both per-user and per-machine Evergreen installs.
    let installed = [
        r"HKLM\SOFTWARE\WOW6432Node",
        r"HKLM\SOFTWARE",
        r"HKCU\SOFTWARE",
    ]
    .iter()
    .any(|prefix| {
        let key = format!(
            r"{prefix}\Microsoft\EdgeUpdate\Clients\{{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}}"
        );
        probe(work, Path::new("reg.exe"), &["query", &key, "/v", "pv"]).is_ok_and(|s| {
            s.split_ascii_whitespace().last().is_some_and(|value| {
                value
                    .split('.')
                    .next()
                    .and_then(|n| n.parse::<u32>().ok())
                    .is_some_and(|major| major > 0)
            })
        })
    });
    if installed {
        println!("WebView2  Evergreen runtime detected");
    } else {
        report.issue(false,"WebView2 Evergreen not detected. Check the WebView2 runtime or your fixed-version configuration.");
    }
}

#[cfg(not(any(target_os = "linux", target_os = "macos", target_os = "windows")))]
fn platform(_: &Path, report: &mut Report, _: bool) {
    report.issue(true, "unsupported desktop platform");
}

fn minimum_rust(manifest: &str) -> Result<Option<Version>> {
    let cargo = manifest
        .parse::<toml::Table>()
        .context("invalid src-tauri/Cargo.toml")?;
    let Some(value) = cargo
        .get("package")
        .and_then(|package| package.get("rust-version"))
    else {
        return Ok(None);
    };
    if value.get("workspace").and_then(toml::Value::as_bool) == Some(true) {
        return Ok(None);
    }
    let raw = value.as_str().context("invalid package.rust-version")?;
    let full = match raw.matches('.').count() {
        0 => format!("{raw}.0.0"),
        1 => format!("{raw}.0"),
        _ => raw.to_owned(),
    };
    Ok(Some(
        Version::parse(&full).context("invalid package.rust-version")?,
    ))
}

fn wrapper_version(text: &str) -> Option<&str> {
    text.lines().find_map(|line| {
        let line = line.trim();
        let line = line.strip_prefix("set ").unwrap_or(line);
        let version = line
            .strip_prefix("kotlin_cli_version=")?
            .trim_matches(['"', '\'']);
        Version::parse(version).ok().map(|_| version)
    })
}

fn file(root: &Path, name: &str) -> Result<String> {
    fs::read_to_string(root.join(name)).with_context(|| format!("cannot read {name}"))
}

fn project_files(root: &Path, managed: bool, report: &mut Report) -> Result<Value> {
    let wrapper = file(root, WRAPPER)?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        ensure!(
            root.join(WRAPPER).metadata()?.permissions().mode() & 0o111 != 0,
            "kotlin is not executable. Restore executable permissions on the wrapper."
        );
    }
    println!(
        "Optional dev --fast adapter  Kotlin Toolchain {}, Kotlin {}, JDK {} (actual compiler arguments checked during dev)",
        crate::fast::TOOLCHAIN,
        crate::fast::COMPILER,
        crate::fast::JDK
    );
    let expected = wrapper_version(include_str!("../examples/ime-lab/kotlin"));
    match wrapper_version(&wrapper) {
        Some(v) => {
            println!("Kotlin Toolchain  {v} (wrapper declaration only)");
            if let Some(supported) = expected
                && v != supported
            {
                report.issue(false, format_args!("runtime adapters have been tested with Kotlin Toolchain {supported}, verify compatibility with {v}"));
            }
        }
        None => report.issue(
            false,
            format_args!("could not determine Kotlin Toolchain version from {WRAPPER}"),
        ),
    }
    let module = project::web_module(root)?;
    let project: Yaml =
        serde_yaml_ng::from_str(&file(root, "project.yaml")?).context("invalid project.yaml")?;
    let module_file = format!("{module}/module.yaml");
    let config: Yaml = serde_yaml_ng::from_str(&file(root, &module_file)?)
        .with_context(|| format!("invalid {module_file}"))?;
    if project::lists_module(&project, &module) && config["product"].as_str() == Some("wasm-js/app")
    {
        println!("Web module  {module} (wasm-js/app)");
    } else {
        report.issue(
            managed || !config.is_null(),
            format_args!(
                "check project.yaml modules and {module_file} product (expected wasm-js/app)"
            ),
        );
    }
    if managed {
        let new_fonts = crate::upgrade::inspect(root).unwrap_or_else(|e| {
            report.issue(true, format_args!("Framework  {e:#}"));
            Vec::new()
        });
        project::check_modules(&project, &config, &module)?;
        for package in ["ktpane-ui", "ktpane-sdk"] {
            ensure!(
                root.join(package).join("module.yaml").is_file(),
                "missing {package}/module.yaml"
            );
        }
        for name in [
            "src-tauri/src/main.rs",
            "src-tauri/build.rs",
            "web-static/boot.mjs",
        ] {
            ensure!(
                root.join(name).is_file(),
                "missing {name}, check the generated template"
            );
        }
        println!("Local modules  ktpane-ui + ktpane-sdk");
        crate::fonts::inspect(root, &module, &new_fonts, |required, msg| {
            report.issue(required, msg)
        })?;
    } else {
        report.issue(
            false,
            "no ktpane.toml. Checking legacy project without managed SDK requirements.",
        );
    }
    let host: Value = if managed {
        let host = capabilities::Host::read(root)?;
        println!(
            "Main capability  local, {} declared KtPane grants",
            host.grant_count()
        );
        for warning in host.close_warnings() {
            report.issue(false, warning);
        }
        host.config
    } else {
        project::tauri_config(root)?
    };
    if let Err(error) = project::check_frontend(&host) {
        report.issue(project::check_host_frontend(root, &host).is_err(), error);
    }
    let web = root.join("build/ktpane/web");
    if web.exists() {
        if web.join("index.html").is_file() && web.join(format!("{module}.wasm")).is_file() {
            println!("Staged web files  present (freshness not checked)");
        } else {
            report.issue(false, "incomplete web output. Rebuild with ktpane web.");
        }
    } else {
        println!("Staged web files  not built yet");
    }
    Ok(host)
}

pub fn run(root: Option<&Path>, build: bool) -> Result<()> {
    let mut report = Report::default();
    println!("Platform  {} / {}", env::consts::OS, env::consts::ARCH);
    let managed = root.is_some_and(|p| p.join("ktpane.toml").is_file());
    let manifest = match root {
        Some(path) => file(path, "src-tauri/Cargo.toml")?,
        None => include_str!("../templates/base/src-tauri/Cargo.toml.in").to_owned(),
    };
    let minimum = minimum_rust(&manifest)?;
    if let Some(v) = &minimum {
        let source = if root.is_some() {
            "src-tauri/Cargo.toml"
        } else {
            "new app template"
        };
        println!("Rust minimum  {v} ({source})");
    } else {
        report.issue(false, "no explicit rust-version in the host manifest. Dependency requirements are unverified.");
    }
    let work =
        tempfile::tempdir().context("cannot create an isolated directory for tool checks")?;
    tools(work.path(), &mut report, minimum.as_ref());
    platform(work.path(), &mut report, managed || root.is_none());
    let package = if let Some(path) = root {
        let config = project_files(path, managed, &mut report)?;
        project::bundle_active(&config)?
    } else {
        println!("No project selected. Run ktpane new my-app to get started.");
        true
    };
    if build && !package {
        println!("Packaging disabled by target configuration (executable only)");
    } else {
        match crate::bundle::probe(build) {
            Ok(version) => println!("Tauri CLI  {version}"),
            Err(error) => report.issue(
                build || env::var_os("KTPANE_TAURI_CLI").is_some(),
                format_args!("{error:#}"),
            ),
        }
    }
    println!(
        "{} errors, {} warnings. WebView runtime and native compilation still require a real build.",
        report.errors, report.warnings
    );
    if report.errors > 0 {
        bail!("doctor found {} required checks to fix", report.errors);
    }
    Ok(())
}
