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
            .env_remove("KTPANE_TAURI_CLI")
            .env_remove("TAURI_CONFIG")
            .env_remove("CARGO_BUILD_TARGET")
            .env(
                "PATH",
                format!("{}:/bin:/usr/bin", self.app.join("tools").display()),
            );
        cli
    }

    fn platform(&self, patch: &str) {
        let path = format!("src-tauri/tauri.{}.conf.json", std::env::consts::OS);
        fs::write(self.app.join(path), patch).unwrap();
    }

    fn read(&self, path: &str) -> String {
        fs::read_to_string(self.app.join(path))
            .unwrap()
            .trim_end()
            .to_owned()
    }
}

fn failure(output: Output, expected: &str) {
    assert!(!output.status.success(), "unexpected success: {output:?}");
    assert!(
        String::from_utf8_lossy(&output.stderr).contains(expected),
        "{output:?}"
    );
}

fn success(output: Output) -> String {
    assert!(output.status.success(), "unexpected failure: {output:?}");
    String::from_utf8(output.stdout).unwrap()
}

#[test]
fn fast_only_applies_to_watched_desktop_sessions() {
    let f = Fixture::new();
    let help = success(f.cli().args(["dev", "--help"]).output().unwrap());
    assert!(help.contains("--fast"));
    for args in [
        &["dev", "--no-watch", "--fast"][..],
        &["preview", "--fast"],
        &["build", "--fast"],
        &["web", "--fast"],
    ] {
        let output = f.cli().args(args).output().unwrap();
        assert!(!output.status.success());
        assert!(String::from_utf8_lossy(&output.stderr).contains("--fast"));
    }
    for (key, value) in [
        ("KTPANE_FAST_HEAP_MB", "0"),
        ("KTPANE_FAST_HEAP_MB", "1024m"),
        ("KTPANE_FAST_IDLE_SECS", "3601"),
    ] {
        let output = f
            .cli()
            .args(["dev", "--fast"])
            .env(key, value)
            .output()
            .unwrap();
        assert!(!output.status.success());
        assert!(String::from_utf8_lossy(&output.stderr).contains(key));
    }
    assert!(!f.app.join("kotlin.args").exists());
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
fn preflight_requires_a_working_v2_bundler_before_either_compiler_runs() {
    let f = Fixture::new();
    f.platform(r#"{"bundle":{"active":true}}"#);
    let tool = f.app.join("tools/tauri");
    let check = |expected| {
        for args in [&["doctor", "--build"][..], &["build"]] {
            failure(
                f.cli()
                    .args(args)
                    .env("KTPANE_TAURI_CLI", &tool)
                    .output()
                    .unwrap(),
                expected,
            );
            assert!(!f.app.join("kotlin.args").exists());
            assert!(!f.app.join("cargo.args").exists());
        }
    };
    check("Tauri CLI 2 required");
    script(&tool, "echo tauri-cli 1.9.9");
    check("1.9.9");
    script(
        &tool,
        r#"
test "$CARGO_NET_OFFLINE" = true
test "$RUSTUP_AUTO_INSTALL" = 0
test ! -e project.yaml
case "$*" in
  --version) echo tauri-cli 2.0.0 ;;
  "bundle --help") echo "--ci --no-sign --no-binary-patching-old --features --bundles --target" ;;
  *) exit 3 ;;
esac"#,
    );
    check("missing --no-binary-patching");
    // The normal diagnostic only asks for the version.
    let report = success(
        f.cli()
            .arg("doctor")
            .env("KTPANE_TAURI_CLI", &tool)
            .output()
            .unwrap(),
    );
    assert!(report.contains("2.0.0 (KTPANE_TAURI_CLI)"));
    let output = f
        .cli()
        .args(["build", "--no-bundle"])
        .env("KTPANE_TAURI_CLI", f.app.join("kotlin"))
        .output()
        .unwrap();
    assert!(success(output).contains("(no installer)"));
}

#[test]
fn native_platform_decides_packaging_and_respects_explicit_targets() {
    let f = Fixture::new();
    fs::write(
        f.app.join("src-tauri/tauri.conf.json"),
        r#"{"bundle":{"active":true}}"#,
    )
    .unwrap();
    f.platform(r#"{"bundle":{"active":false}}"#);
    for args in [&["doctor", "--build"][..], &["build"]] {
        let output = f
            .cli()
            .args(args)
            .env("KTPANE_TAURI_CLI", "not installed")
            .output()
            .unwrap();
        assert!(!success(output).contains("Tauri CLI"));
    }

    let cli = f.app.join("tools/local tauri");
    script(
        &cli,
        r#"
case "$*" in
  --version) echo tauri-cli 2.13.1 ;;
  "bundle --help") echo "--ci --no-sign --no-binary-patching --features --bundles --target" ;;
  bundle*)
    printf '%s' "$*" > bundle.args
    case "$*" in *--bundles*) exit 3 ;; esac
    dir="$CARGO_TARGET_DIR/release/bundle/$FORMAT"
    mkdir -p "$dir"
    echo current > "$dir/sample.$FORMAT"
    ;;
  *) exit 1 ;;
esac"#,
    );
    f.platform(r#"{"bundle":{"targets":["dmg","deb"]}}"#);
    let format = if cfg!(target_os = "macos") {
        "dmg"
    } else {
        "deb"
    };
    let run = |args: &[&str]| {
        f.cli()
            .args(args)
            .env("KTPANE_TAURI_CLI", &cli)
            .env("FORMAT", format)
            .output()
            .unwrap()
    };
    assert!(success(run(&["doctor", "--build"])).contains("2.13.1"));
    assert!(!f.app.join("bundle.args").exists());
    let text = success(run(&["build"]));
    assert!(text.contains(&format!("sample.{format}")));
    assert_eq!(
        f.read(&format!("bundle/{format}/sample.{format}")),
        "current"
    );
    assert_eq!(
        f.read("bundle.args"),
        "bundle --ci --no-sign --no-binary-patching --features custom-protocol"
    );
    f.platform(r#"{"bundle":{"targets":null}}"#);
    failure(run(&["build"]), "Tauri bundle failed");
    let default = if cfg!(target_os = "macos") {
        "app"
    } else {
        "deb"
    };
    assert!(
        f.read("bundle.args")
            .ends_with(&format!("--bundles {default}"))
    );
    assert_eq!(
        f.read(&format!("bundle/{format}/sample.{format}")),
        "current"
    );
}

#[test]
fn incompatible_platform_settings_do_not_run_build_scripts() {
    let f = Fixture::new();
    for (data, error) in [
        ("{", "invalid src-tauri/tauri."),
        (r#"{"bundle":{"active":"false"}}"#, "bundle.active"),
        (
            r#"{"bundle":{"active":true,"targets":[]}}"#,
            "bundle.targets",
        ),
        (
            r#"{"bundle":{"active":true,"targets":"unknown"}}"#,
            "bundle.targets",
        ),
        (r#"{"build":{"frontendDist":"../old"}}"#, "frontendDist"),
        (
            r#"{"build":{"frontend-dist":["index.html"]}}"#,
            "frontendDist",
        ),
    ] {
        f.platform(data);
        failure(f.cli().arg("build").output().unwrap(), error);
    }
    for args in [
        &["build", "--no-bundle"][..],
        &["dev", "--no-watch"],
        &["dev"],
    ] {
        failure(f.cli().args(args).output().unwrap(), "frontendDist");
    }
    fs::write(
        f.app.join("src-tauri/tauri.conf.json"),
        r#"{"build":{"frontendDist":"../build/ktpane/web"}}"#,
    )
    .unwrap();
    f.platform(r#"{"build":{"frontendDist":null}}"#);
    failure(f.cli().arg("build").output().unwrap(), "frontendDist");
    f.platform("{}");
    failure(
        f.cli()
            .arg("build")
            .env("TAURI_CONFIG", "{}")
            .output()
            .unwrap(),
        "unset TAURI_CONFIG",
    );
    failure(
        f.cli()
            .arg("build")
            .env("CARGO_BUILD_TARGET", "x86_64-pc-windows-msvc")
            .output()
            .unwrap(),
        "CARGO_BUILD_TARGET",
    );
    assert!(!f.app.join("kotlin.args").exists());
    assert!(!f.app.join("cargo.args").exists());
}

#[test]
fn changing_host_settings_during_compilation_restores_prior_web_output() {
    let f = Fixture::new();
    success(f.cli().arg("web").output().unwrap());
    let path = f.app.join("kotlin");
    let original = fs::read_to_string(&path).unwrap();
    fs::write(
        path,
        format!(
            "{original}\necho '{{\"bundle\":{{\"active\":true}}}}' >src-tauri/tauri.conf.json\n"
        ),
    )
    .unwrap();
    failure(
        f.cli().arg("build").output().unwrap(),
        "configuration changed",
    );
    assert!(!f.app.join("cargo.args").exists());
    assert_eq!(f.read("build/ktpane/web/webApp.mjs"), "Debug");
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
