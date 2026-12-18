//! Exercise the complete CLI against local tool doubles without Kotlin, GUI or network.
#![cfg(unix)]

use std::{
    fs,
    os::unix::fs::PermissionsExt,
    path::{Path, PathBuf},
    process::{Command, Output},
};
use tempfile::{TempDir, tempdir};

struct Fixture {
    // Keep the entire fixture alive for the lifetime of the test.
    base: TempDir,
    app: PathBuf,
}

fn script(path: &Path, source: &str) {
    fs::write(path, format!("#!/bin/sh\nset -eu\n{source}\n")).unwrap();
    fs::set_permissions(path, fs::Permissions::from_mode(0o755)).unwrap();
}

impl Fixture {
    fn new() -> Self {
        let base = tempdir().unwrap();
        let app = base.path().join("examples/ime-lab");
        for dir in ["webApp", "web-static", "src-tauri", "tools"] {
            fs::create_dir_all(app.join(dir)).unwrap();
        }
        for file in [
            "project.yaml",
            "webApp/module.yaml",
            "src-tauri/Cargo.toml",
            "src-tauri/tauri.conf.json",
        ] {
            fs::write(
                app.join(file),
                if file.ends_with(".json") { "{}" } else { "" },
            )
            .unwrap();
        }
        fs::write(app.join("web-static/index.html"), "lab").unwrap();
        script(
            &app.join("kotlin"),
            r#"
kotlin_cli_version=0.15.0
printf '%s\n' "$@" > kotlin.args
if [ "${FAIL:-}" = kotlin ]; then exit 2; fi
case "$*" in *'--variant release') variant=Release ;; *) variant=Debug ;; esac
dir="build/tasks/_webApp_buildWasmJsAppWasmJs$variant"
mkdir -p "$dir/vendors/lib"
for f in index.html import-map-loader.js webApp.mjs webApp.import-object.mjs webApp.js-builtins.mjs skiko.mjs vendors/lib/dist.js; do
    echo "$variant" > "$dir/$f"
done
for f in webApp.wasm skiko.wasm; do printf '\000asm\001\000\000\000' > "$dir/$f"; done
"#,
        );
        script(&app.join("tools/rustc"), "echo rustc");
        script(
            &app.join("tools/cargo"),
            r#"
if [ "$1" = --version ]; then echo cargo; exit; fi
printf '%s\n' "$*" > cargo.args
if [ "${FAIL:-}" = cargo ]; then exit 3; fi
if [ "$1" = build ]; then
    if [ "${FAIL:-}" != missing ]; then touch "custom binary"; fi
    printf '{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"%s/custom binary"}\n' "$PWD"
    if [ "${FAIL:-}" = ambiguous ]; then
        printf '{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"%s/other"}\n' "$PWD"
    fi
fi
"#,
        );
        Self { base, app }
    }

    fn cli(&self) -> Command {
        let mut cli = Command::new(env!("CARGO_BIN_EXE_ktpane"));
        cli.current_dir(self.base.path())
            .env_remove("FAIL")
            .env_remove("KTPANE_KOTLIN_CACHE_DIR")
            .env(
                "PATH",
                format!("{}:/bin:/usr/bin", self.app.join("tools").display()),
            );
        cli
    }

    fn read(&self, path: &str) -> String {
        fs::read_to_string(self.app.join(path))
            .unwrap()
            .trim_end()
            .to_owned()
    }
}

fn success(output: Output) -> String {
    assert!(output.status.success(), "unexpected failure: {output:?}");
    String::from_utf8(output.stdout).unwrap()
}

#[test]
fn doctor_inspects_the_wrapper_without_executing_it() {
    let f = Fixture::new();
    let text = success(f.cli().arg("doctor").output().unwrap());
    assert!(text.contains("0.15.0"));
    assert!(!f.app.join("kotlin.args").exists());
    assert!(!f.app.join("build").exists());
}

#[test]
fn web_and_dev_stage_a_clean_debug_tree_from_the_current_project_or_root() {
    let f = Fixture::new();
    success(
        f.cli()
            .args(["web", "--project", "examples/ime-lab"])
            .env("KTPANE_KOTLIN_CACHE_DIR", "shared cache")
            .output()
            .unwrap(),
    );
    let cache = f.base.path().canonicalize().unwrap().join("shared cache");
    assert_eq!(
        f.read("kotlin.args"),
        format!("--shared-cache-dir={}\nbuild\n-m\nwebApp", cache.display())
    );
    assert!(!f.app.join("cargo.args").exists());
    assert_eq!(f.read("build/ktpane/web/index.html"), "lab");
    assert_eq!(f.read("build/ktpane/web/import-map-loader.js"), "Debug");
    assert_eq!(f.read("build/ktpane/web/vendors/lib/dist.js"), "Debug");
    fs::write(f.app.join("build/ktpane/web/old"), "").unwrap();
    success(
        f.cli()
            .current_dir(&f.app)
            .args(["dev", "--no-watch"])
            .output()
            .unwrap(),
    );
    assert!(!f.app.join("build/ktpane/web/old").exists());
    assert_eq!(
        f.read("cargo.args"),
        "run --manifest-path src-tauri/Cargo.toml --features custom-protocol"
    );
}

#[test]
fn build_only_reports_a_real_release_artifact() {
    let f = Fixture::new();
    let text = success(f.cli().arg("build").output().unwrap());
    assert!(text.contains("custom binary (no installer)"));
    assert_eq!(
        f.read("kotlin.args"),
        "build\n-m\nwebApp\n--variant\nrelease"
    );
    assert!(f.read("cargo.args").contains("--release"));
    assert_eq!(f.read("build/ktpane/web/webApp.mjs"), "Release");
}

#[test]
fn failed_builds_preserve_the_last_good_generation() {
    let f = Fixture::new();
    success(f.cli().arg("web").output().unwrap());
    for failure in ["kotlin", "cargo", "missing", "ambiguous"] {
        let result = f.cli().arg("build").env("FAIL", failure).output().unwrap();
        assert!(!result.status.success());
        assert!(!String::from_utf8_lossy(&result.stdout).contains("Release binary"));
        assert_eq!(f.read("build/ktpane/web/webApp.mjs"), "Debug");
    }
}

#[test]
fn invalid_invocations_never_execute_a_build() {
    let f = Fixture::new();
    for args in [
        &["build", "--no-watch"][..],
        &["bad"],
        &["web", "--project"],
        &["dev", "build"],
    ] {
        assert!(!f.cli().args(args).output().unwrap().status.success());
    }
    assert!(!f.app.join("kotlin.args").exists());
}

#[test]
fn clean_only_removes_ktpane_staging_after_preview() {
    let f = Fixture::new();
    success(f.cli().arg("web").output().unwrap());
    let other = f.app.join("build/ktpane/drafts");
    fs::write(&other, "mine").unwrap();
    let staged = f.app.join("build/ktpane/web/index.html");
    assert!(
        success(f.cli().args(["clean", "--dry-run"]).output().unwrap())
            .contains("build/ktpane/web")
    );
    assert!(staged.exists());
    success(f.cli().arg("clean").output().unwrap());
    assert!(!staged.exists());
    assert_eq!(fs::read_to_string(other).unwrap(), "mine");
    assert!(f.app.join("build/tasks").is_dir());
    assert!(f.app.join("src-tauri/Cargo.toml").exists());
}
