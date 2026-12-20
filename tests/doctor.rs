//! Verify diagnostics without real downloads or reliance on the caller's PATH.
#![cfg(unix)]

use std::{
    fs,
    os::unix::fs::PermissionsExt,
    path::Path,
    process::{Command, Output},
};
use tempfile::TempDir;

fn script(path: &Path, contents: &str) {
    fs::write(path, format!("#!/bin/sh\nset -eu\n{contents}\n")).unwrap();
    fs::set_permissions(path, fs::Permissions::from_mode(0o755)).unwrap();
}

struct Fixture(TempDir);

impl Fixture {
    fn new() -> Self {
        let temp = tempfile::tempdir().unwrap();
        let bin = temp.path().join("tools");
        fs::create_dir(&bin).unwrap();
        script(
            &bin.join("rustc"),
            r#"test "$RUSTUP_AUTO_INSTALL" = 0
echo "rustc ${RUSTC_VERSION:-1.99.0}""#,
        );
        script(
            &bin.join("cargo"),
            r#"test "$CARGO_NET_OFFLINE" = true
if [ "$1" = --version ]; then echo 'cargo 1.99.0'; exit; fi
test "$*" = "tauri --version"
echo 'tauri-cli 2.13.1'"#,
        );
        script(&bin.join("cc"), "exit 0");
        script(&bin.join("pkg-config"), "exit 0");
        Self(temp)
    }

    fn cli(&self) -> Command {
        let mut command = Command::new(env!("CARGO_BIN_EXE_ktpane"));
        command
            .current_dir(self.0.path())
            .env("PATH", self.0.path().join("tools"))
            .env_remove("KTPANE_TAURI_CLI")
            .env_remove("RUSTC_VERSION")
            .env(
                "WRAPPER_SENTINEL",
                self.0.path().join("sample/wrapper-was-run"),
            );
        command
    }

    fn app(&self) -> std::path::PathBuf {
        let output = self.cli().args(["new", "sample"]).output().unwrap();
        assert!(output.status.success(), "{output:?}");
        let path = self.0.path().join("sample");
        script(
            &path.join("kotlin"),
            r#"kotlin_cli_version=0.15.0
echo ran > "$WRAPPER_SENTINEL"
exit 41"#,
        );
        path
    }

    fn doctor(&self) -> Command {
        let mut command = self.cli();
        command.args(["doctor", "--project", "sample"]);
        command
    }
}

fn report(output: Output, ok: bool) -> String {
    let text = format!(
        "{}\n{}",
        String::from_utf8_lossy(&output.stdout),
        String::from_utf8_lossy(&output.stderr)
    );
    assert_eq!(output.status.success(), ok, "{text}");
    text
}

#[test]
fn projectless_checks_are_read_only_and_accept_a_v2_override() {
    let f = Fixture::new();
    let path = f.0.path().join("cli tool");
    script(
        &path,
        r#"test "$1" = --version
echo "tauri-cli 2.14.0""#,
    );
    let output = f
        .cli()
        .arg("doctor")
        .env("KTPANE_TAURI_CLI", "cli tool")
        .output()
        .unwrap();
    let text = report(output, true);
    assert!(text.contains("No project selected"));
    assert!(text.contains("2.14.0 (KTPANE_TAURI_CLI)"));
    assert!(!f.0.path().join("build").exists());
    script(&path, "echo 'tauri-cli 1.9.9'");
    let output = f
        .cli()
        .arg("doctor")
        .env("KTPANE_TAURI_CLI", &path)
        .output()
        .unwrap();
    assert!(report(output, false).contains("Tauri CLI 2 required"));
}

#[test]
fn rust_minimum_follows_the_app_manifest_and_the_wrapper_never_runs() {
    let f = Fixture::new();
    let app = f.app();
    let text = report(f.doctor().output().unwrap(), true);
    assert!(text.contains("2.13.1 (cargo tauri)"));
    assert!(text.contains("ktpane-ui + ktpane-sdk"));
    assert!(text.contains("Kotlin Toolchain  0.15.0"));
    let output = f
        .doctor()
        .env("KTPANE_TAURI_CLI", app.join("kotlin"))
        .output()
        .unwrap();
    assert!(report(output, false).contains("KTPANE_TAURI_CLI"));
    let path = app.join("src-tauri/Cargo.toml");
    let cargo = fs::read_to_string(&path).unwrap();
    let mut manifest = cargo.parse::<toml::Table>().unwrap();
    manifest["package"]["rust-version"] = toml::Value::String("1.97".into());
    fs::write(&path, toml::to_string(&manifest).unwrap()).unwrap();
    let output = f.doctor().env("RUSTC_VERSION", "1.96.9").output().unwrap();
    assert!(report(output, false).contains("rustc 1.96.9 is too old"));
    assert!(!app.join("build").exists());
    assert!(!app.join("wrapper-was-run").exists());
}

#[test]
fn missing_tool_broken_sdk_and_invalid_permission_scope_fail_with_guidance() {
    let f = Fixture::new();
    let app = f.app();
    let output = f.doctor().env("PATH", app.as_os_str()).output().unwrap();
    assert!(report(output, false).contains("cannot run rustc"));
    let cap = app.join("src-tauri/capabilities/main.json");
    let original = fs::read(&cap).unwrap();
    fs::write(
        &cap,
        r#"{"identifier":"main","windows":["*"],"permissions":[]}"#,
    )
    .unwrap();
    assert!(report(f.doctor().output().unwrap(), false).contains("local main window"));
    fs::write(cap, original).unwrap();
    fs::remove_file(app.join("ktpane-sdk/module.yaml")).unwrap();
    assert!(report(f.doctor().output().unwrap(), false).contains("missing ktpane-sdk"));
}

#[test]
fn fonts_distinguish_missing_files_licenses_and_a_custom_resolver() {
    let f = Fixture::new();
    let app = f.app();
    let files = app.join("webApp/composeResources/files");
    let font = files.join("noto-emoji.woff2");
    let license = files.join("OFL-symbols.txt");
    let entry = app.join("webApp/src/Main.kt");
    let original = fs::read(&font).unwrap();
    fs::remove_file(&font).unwrap();
    fs::remove_file(&license).unwrap();
    let text = report(f.doctor().output().unwrap(), false);
    assert!(text.contains("missing font webApp/composeResources/files/noto-emoji.woff2"));
    assert!(text.contains("missing font license webApp/composeResources/files/OFL-symbols.txt"));
    for preview in [true, false] {
        let mut cmd = f.cli();
        cmd.args(["upgrade", "--project", "sample"]);
        if preview {
            cmd.arg("--dry-run");
        }
        report(cmd.output().unwrap(), true);
        assert_eq!(font.exists(), !preview);
        assert_eq!(license.exists(), !preview);
    }
    assert_eq!(fs::read(&font).unwrap(), original);
    assert!(report(f.doctor().output().unwrap(), true).contains("offline template preload"));
    fs::write(&entry, "fun main() = App()").unwrap();
    assert!(report(f.doctor().output().unwrap(), true).contains("no template font preload"));
    fs::write(&entry, "fun main() = start(customFontFamily)").unwrap();
    assert!(report(f.doctor().output().unwrap(), true).contains("custom font setup"));
    assert!(!app.join("wrapper-was-run").exists());
}

#[test]
fn close_guard_advisories_distinguish_missing_grants_and_denials() {
    let f = Fixture::new();
    let app = f.app();
    let path = app.join("src-tauri/capabilities/main.json");
    let mut json: serde_json::Value = serde_json::from_slice(&fs::read(&path).unwrap()).unwrap();
    let list = json["permissions"].as_array_mut().unwrap();
    list.retain(|v| v != "core:event:allow-listen" && v != "core:window:allow-destroy");
    list.push("core:event:deny-unlisten".into());
    fs::write(&path, json.to_string()).unwrap();
    let text = report(f.doctor().output().unwrap(), true);
    for expected in [
        "core:event:allow-listen",
        "core:window:allow-destroy",
        "explicit core:event:deny-unlisten",
    ] {
        assert!(text.contains(expected), "{text}");
    }
    assert_eq!(text.matches("Close protection:").count(), 3);
    assert_eq!(fs::read_to_string(path).unwrap(), json.to_string());
}
