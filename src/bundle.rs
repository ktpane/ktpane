//! Package the exact binary reported by Cargo, in an empty target directory.
//! A cached .app or installer can never make this invocation appear successful.
use crate::project;
use anyhow::{Context, Result, ensure};
use std::{
    env, fs,
    path::{Path, PathBuf},
    process::Command,
};

fn default_target(config: &serde_json::Value, os: &str) -> Option<&'static str> {
    if !config["bundle"]["targets"].is_null() {
        return None;
    }
    match os {
        "macos" => Some("app"),
        "linux" => Some("deb"),
        "windows" => Some("nsis"),
        _ => None,
    }
}

fn tool() -> Result<Command> {
    Ok(match env::var_os("KTPANE_TAURI_CLI") {
        Some(path) => {
            ensure!(!path.is_empty(), "KTPANE_TAURI_CLI cannot be empty");
            let path = std::path::absolute(path)?;
            let target = path
                .canonicalize()
                .with_context(|| format!("cannot open {}", path.display()))?;
            ensure!(
                !target
                    .file_name()
                    .is_some_and(|name| name.eq_ignore_ascii_case("kotlin")
                        || name.eq_ignore_ascii_case("kotlin.bat")),
                "KTPANE_TAURI_CLI must not point to a Kotlin wrapper"
            );
            Command::new(path)
        }
        None => {
            let mut cargo = Command::new("cargo");
            cargo.arg("tauri");
            cargo
        }
    })
}

pub fn probe(check_flags: bool) -> Result<String> {
    let source = if env::var_os("KTPANE_TAURI_CLI").is_some() {
        "KTPANE_TAURI_CLI"
    } else {
        "cargo tauri"
    };
    let work = tempfile::tempdir()?;
    let run = |args: &[&str]| -> Result<String> {
        let output = tool()?
            .args(args)
            .current_dir(work.path())
            .env("CARGO_NET_OFFLINE", "true")
            .env("RUSTUP_AUTO_INSTALL", "0")
            .env("NO_COLOR", "1")
            .output()?;
        ensure!(
            output.status.success(),
            "{source} {} failed ({}): {}",
            args.join(" "),
            output.status,
            String::from_utf8_lossy(&output.stderr).trim()
        );
        Ok(String::from_utf8(output.stdout)?)
    };
    let required = format!(
        "Tauri CLI 2 required ({source}). Install cargo tauri, set KTPANE_TAURI_CLI or use build --no-bundle"
    );
    let text = run(&["--version"]).context(required.clone())?;
    let version = text
        .split_whitespace()
        .find_map(|word| semver::Version::parse(word.trim_start_matches('v')).ok())
        .with_context(|| format!("{required}. Got {}", text.trim()))?;
    ensure!(version.major == 2, "{required}. Got {version}");
    if check_flags {
        let help = run(&["bundle", "--help"]).context(required)?;
        for flag in [
            "--ci",
            "--no-sign",
            "--no-binary-patching",
            "--features",
            "--bundles",
            "--target",
        ] {
            ensure!(
                help.split_whitespace().any(|word| word == flag),
                "{source} {version} bundle is missing {flag}. Update Tauri CLI 2 or use build --no-bundle"
            );
        }
    }
    Ok(format!("{version} ({source})"))
}

// A target triple may also come from .cargo/config.toml. Check the actual
// Cargo output even for binary-only builds before reporting success.
pub fn target_triple(executable: &Path) -> Result<Option<&str>> {
    let triple = executable
        .parent()
        .and_then(Path::parent)
        .and_then(Path::file_name)
        .and_then(|s| s.to_str())
        .filter(|triple| project::desktop_os(triple).is_some());
    if let Some(triple) = triple {
        project::check_target(triple)?;
    }
    Ok(triple)
}

pub fn bundle(
    root: &Path,
    executable: &Path,
    config: &serde_json::Value,
    triple: Option<&str>,
    verify: &dyn Fn() -> Result<()>,
) -> Result<()> {
    let mut command = tool()?;
    let release = executable
        .parent()
        .context("missing Cargo output directory")?;
    let workspace = tempfile::Builder::new()
        .prefix(".ktpane-bundle-")
        .tempdir_in(release)?;
    let mut staged = workspace.path().to_path_buf();
    command.arg("bundle");
    if let Some(triple) = triple {
        staged.push(triple);
        command.args(["--target", triple]);
    }
    staged.push("release");
    fs::create_dir_all(&staged)?;
    let name = executable
        .file_name()
        .context("missing Cargo binary name")?;
    fs::copy(executable, staged.join(name)).context("cannot stage desktop binary for bundling")?;
    command
        .current_dir(root)
        .env("CARGO_TARGET_DIR", workspace.path())
        .args([
            "--ci",
            "--no-sign",
            "--no-binary-patching",
            "--features",
            "custom-protocol",
        ]);
    // Avoid downloading additional installer toolchains for unused formats.
    if let Some(target) = default_target(config, env::consts::OS) {
        command.args(["--bundles", target]);
    }
    println!("Packaging desktop app with Tauri CLI…");
    let result = command.output().context(
        "cannot start Tauri CLI (install cargo tauri or set KTPANE_TAURI_CLI to its executable)",
    )?;
    ensure!(
        result.status.success(),
        "Tauri bundle failed ({}). Check the Tauri CLI version or use build --no-bundle\n{}{}",
        result.status,
        String::from_utf8_lossy(&result.stdout),
        String::from_utf8_lossy(&result.stderr),
    );
    project::verify_config(root, config)?;
    verify()?;
    let source = staged.join("bundle");
    let outputs = artifacts(&source)?;
    #[cfg(target_os = "macos")]
    for relative in &outputs {
        if relative.extension().is_some_and(|ext| ext == "app") {
            sign_local(&source.join(relative), name)?;
        }
    }
    let destination_dir = release.join("bundle");
    fs::create_dir_all(&destination_dir)?;
    ensure!(
        destination_dir.symlink_metadata()?.is_dir(),
        "unexpected bundle destination {}",
        destination_dir.display()
    );
    for relative in &outputs {
        let destination = destination_dir.join(relative);
        publish(&source.join(relative), &destination)?;
    }
    for relative in &outputs {
        let destination = destination_dir.join(relative);
        let signing =
            if cfg!(target_os = "macos") && relative.extension().is_some_and(|ext| ext == "app") {
                "ad hoc signature verified, not notarized"
            } else {
                "signing skipped"
            };
        println!("Bundle  {} ({signing})", destination.display());
    }
    Ok(())
}

// Only final Tauri output locations count. Work directories may contain
// helper binaries, unpacked payloads and intermediate packaging files.
fn artifacts(dir: &Path) -> Result<Vec<PathBuf>> {
    ensure!(
        dir.try_exists()? && dir.symlink_metadata()?.is_dir(),
        "Tauri CLI produced no new bundle directory"
    );
    let mut result = Vec::new();
    for (kind, suffix) in [
        ("macos", ".app"),
        ("dmg", ".dmg"),
        ("nsis", ".exe"),
        ("msi", ".msi"),
        ("deb", ".deb"),
        ("rpm", ".rpm"),
        ("appimage", ".AppImage"),
        ("pacman", ".pkg.tar.zst"),
    ] {
        let path = dir.join(kind);
        if !path.try_exists()? {
            continue;
        }
        ensure!(
            path.symlink_metadata()?.is_dir(),
            "expected bundle directory {}",
            path.display()
        );
        for entry in fs::read_dir(path)? {
            let entry = entry?;
            if !entry.file_name().to_string_lossy().ends_with(suffix) {
                continue;
            }
            let ty = entry.file_type()?;
            let valid = if kind == "macos" {
                ty.is_dir() && entry.path().join("Contents/Info.plist").is_file()
            } else {
                ty.is_file() && entry.metadata()?.len() > 0
            };
            ensure!(valid, "invalid bundle {}", entry.path().display());
            result.push(Path::new(kind).join(entry.file_name()));
        }
    }
    ensure!(
        !result.is_empty(),
        "Tauri CLI produced no new app or installer"
    );
    result.sort();
    Ok(result)
}

#[cfg(target_os = "macos")]
fn sign_local(app: &Path, binary: &std::ffi::OsStr) -> Result<()> {
    let embedded = app.join("Contents/MacOS").join(binary);
    ensure!(
        embedded.symlink_metadata()?.is_file(),
        "missing app binary {}",
        embedded.display()
    );
    for args in [
        &["--force", "--sign", "-", "--timestamp=none"][..],
        &["--verify", "--deep", "--strict"][..],
    ] {
        let result = Command::new("/usr/bin/codesign")
            .args(args)
            .arg(app)
            .output()?;
        ensure!(
            result.status.success(),
            "local codesign failed for {}\n{}",
            app.display(),
            String::from_utf8_lossy(&result.stderr)
        );
    }
    Ok(())
}

fn publish(from: &Path, to: &Path) -> Result<()> {
    let parent = to.parent().context("missing package destination")?;
    fs::create_dir_all(parent)?;
    ensure!(
        parent.symlink_metadata()?.is_dir(),
        "invalid package destination {}",
        parent.display()
    );
    if !to.try_exists()? {
        fs::rename(from, to)?;
        return Ok(());
    }
    // Keep sibling apps and earlier installers. Replace only the same output.
    let previous = to.symlink_metadata()?;
    ensure!(
        (previous.is_file() && from.is_file())
            || (previous.is_dir() && from.is_dir() && to.join("Contents/Info.plist").is_file()),
        "refusing to replace unrelated output {}",
        to.display()
    );
    let backup = tempfile::tempdir_in(parent)?;
    let old = backup.path().join("previous");
    fs::rename(to, &old)?;
    if let Err(error) = fs::rename(from, to) {
        if fs::rename(&old, to).is_err() {
            let saved = backup.keep();
            anyhow::bail!(
                "cannot publish {} ({error}). Previous output saved in {}",
                to.display(),
                saved.display()
            );
        }
        return Err(error.into());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_same_os_target_triples_are_forwarded() {
        let plain = Path::new("target/release/app");
        assert_eq!(target_triple(plain).unwrap(), None);
        for (os, triple) in [
            ("macos", "aarch64-apple-darwin"),
            ("macos", "x86_64-apple-darwin"),
            ("linux", "x86_64-unknown-linux-gnu"),
            ("windows", "x86_64-pc-windows-msvc"),
        ] {
            let exe = Path::new("target").join(triple).join("release/app");
            let result = target_triple(&exe);
            if env::consts::OS == os {
                assert_eq!(result.unwrap(), Some(triple));
            } else {
                assert!(result.is_err());
            }
        }
    }

    #[test]
    fn platform_defaults_defer_to_the_app_bundle_targets() {
        use serde_json::json;
        for (os, target) in [("macos", "app"), ("linux", "deb"), ("windows", "nsis")] {
            assert_eq!(default_target(&json!({}), os), Some(target));
            for targets in [json!("all"), json!(["rpm"]), json!("msi")] {
                let config = json!({"bundle":{"targets":targets}});
                assert_eq!(default_target(&config, os), None);
            }
        }
    }

    #[test]
    fn only_new_nonempty_installers_count() {
        let root = tempfile::tempdir().unwrap();
        let staged = root.path().join("stage");
        fs::create_dir_all(root.path().join("deb")).unwrap();
        fs::write(root.path().join("deb/stale.deb"), b"old").unwrap();
        assert!(artifacts(&staged).is_err());
        fs::create_dir_all(staged.join("deb")).unwrap();
        fs::write(staged.join("deb/new.deb"), b"").unwrap();
        assert!(artifacts(&staged).is_err());
        fs::write(staged.join("deb/new.deb"), b"new").unwrap();
        assert_eq!(artifacts(&staged).unwrap(), [PathBuf::from("deb/new.deb")]);
    }

    #[test]
    fn failed_publication_keeps_existing_installer() {
        let root = tempfile::tempdir().unwrap();
        let old = root.path().join("app.msi");
        let new = root.path().join("new.msi");
        fs::write(&old, b"old").unwrap();
        assert!(publish(&new, &old).is_err());
        assert_eq!(fs::read(&old).unwrap(), b"old");
        fs::write(&new, b"new").unwrap();
        publish(&new, &old).unwrap();
        assert_eq!(fs::read(&old).unwrap(), b"new");
    }
}
