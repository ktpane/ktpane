//! Exercising all routes against actual generated applications. No build scripts execute.
use serde_json::{Value, json};
use std::{
    fs,
    path::{Path, PathBuf},
    process::{Command, Output},
};
use tempfile::TempDir;

fn cli(root: &Path, args: &[&str]) -> Output {
    Command::new(env!("CARGO_BIN_EXE_ktpane"))
        .current_dir(root)
        .env_remove("TAURI_CONFIG")
        .env_remove("KTPANE_TAURI_CLI")
        .env_remove("CARGO_BUILD_TARGET")
        .args(args)
        .output()
        .unwrap()
}

#[test]
fn doctor_uses_the_effective_frontend_and_warns_about_custom_close_grants() {
    let (_dir, root) = project();
    // If preflight regresses, fail locally without running the real wrapper.
    if cfg!(windows) {
        fs::write(root.join("kotlin.bat"), "@exit /b 5\n").unwrap();
    } else {
        fs::write(
            root.join("kotlin"),
            "#!/bin/sh\nkotlin_cli_version=0.15.0\nexit 5\n",
        )
        .unwrap();
    }
    let overlay = root.join(format!(
        "src-tauri/tauri.{}.conf.json",
        std::env::consts::OS
    ));
    fs::write(&overlay, r#"{"build":{"frontendDist":null}}"#).unwrap();
    for args in [&["doctor"][..], &["build", "--no-bundle"]] {
        let output = cli(&root, args);
        assert!(!output.status.success(), "{output:?}");
        assert!(
            String::from_utf8_lossy(&output.stderr).contains("frontendDist"),
            "{output:?}"
        );
    }
    fs::write(overlay, r#"{"bundle":{"active":false}}"#).unwrap();
    edit(&root, POLICY, |cap| {
        cap["permissions"] = json!([
            "core:event:allow-listen",
            {"identifier":"core:event:deny-listen"},
            {"identifier":"core:event:allow-unlisten"},
            "core:default"
        ])
    });
    let before = fs::read(root.join(POLICY)).unwrap();
    let output = cli(&root, &["doctor", "--build"]);
    let report = String::from_utf8_lossy(&output.stdout);
    assert!(report.contains("Packaging disabled"), "{output:?}");
    assert!(
        report.contains("explicit core:event:deny-listen"),
        "{output:?}"
    );
    assert!(
        report.contains("core:window:allow-destroy not explicit"),
        "{output:?}"
    );
    assert!(
        !report.contains("core:event:allow-unlisten not explicit"),
        "{output:?}"
    );
    assert!(
        cli(&root, &["add", "clipboard", "--dry-run"])
            .status
            .success()
    );
    assert_eq!(fs::read(root.join(POLICY)).unwrap(), before);
}

fn project() -> (TempDir, PathBuf) {
    let dir = tempfile::tempdir().unwrap();
    let output = cli(dir.path(), &["new", "sample"]);
    assert!(output.status.success(), "{output:?}");
    let path = dir.path().join("sample");
    (dir, path)
}

const POLICY: &str = "src-tauri/capabilities/main.json";
const CONFIG: &str = "src-tauri/tauri.conf.json";

fn edit(root: &Path, name: &str, change: impl FnOnce(&mut Value)) {
    let path = root.join(name);
    let mut json = serde_json::from_slice(&fs::read(&path).unwrap()).unwrap();
    change(&mut json);
    fs::write(path, serde_json::to_vec(&json).unwrap()).unwrap();
}

fn blocked(root: &Path, expected: &str) {
    let snapshot = || {
        [
            POLICY,
            CONFIG,
            "ktpane.lock",
            "project.yaml",
            "webApp/module.yaml",
        ]
        .map(|name| fs::read(root.join(name)).ok())
    };
    let before = snapshot();
    for args in [
        &["add", "clipboard", "--dry-run"][..],
        &["add", "clipboard"],
        &["init", "--dry-run"],
        &["init"],
        &["doctor"],
    ] {
        let output = cli(root, args);
        assert!(
            !output.status.success(),
            "expected {args:?} to reject {expected}"
        );
        assert!(
            String::from_utf8_lossy(&output.stderr).contains(expected),
            "{args:?}: {output:?}"
        );
        assert_eq!(snapshot(), before, "{args:?} wrote files");
    }
}

#[test]
fn enabled_main_must_resolve_to_the_file_being_edited() {
    let (_dir, root) = project();
    for selection in [
        json!(["secondary"]),
        json!(["main", {"identifier":"main","windows":["main"], "permissions":[]}]),
        json!("main"),
    ] {
        edit(&root, CONFIG, |host| {
            host["app"]["security"]["capabilities"] = selection
        });
        blocked(&root, "app.security.capabilities");
    }
    edit(&root, CONFIG, |host| {
        host["app"]["security"]["capabilities"] = json!(["main"])
    });
    fs::remove_file(root.join(POLICY)).unwrap();
    blocked(&root, "main.json");
}

#[test]
fn invalid_window_or_capability_scope_stays_read_only() {
    let (_dir, root) = project();
    let original = fs::read(root.join(CONFIG)).unwrap();
    for windows in [
        json!([]),
        json!([{"label":"other"}]),
        json!([{"label":"main"},{"label":"second"}]),
        json!([{"label":"main","url":"https://example.invalid"}]),
        json!([{"create":false}]),
    ] {
        edit(&root, CONFIG, |host| host["app"]["windows"] = windows);
        blocked(&root, "local main window");
    }
    fs::write(root.join(CONFIG), original).unwrap();
    let original = fs::read(root.join(POLICY)).unwrap();
    for patch in [
        json!({"windows":["main","second"]}),
        json!({"webviews":["*"]}),
        json!({"local":false}),
        json!({"remote":{"urls":["https://example.invalid"]}}),
    ] {
        edit(&root, POLICY, |cap| {
            cap.as_object_mut()
                .unwrap()
                .extend(patch.as_object().unwrap().clone())
        });
        blocked(&root, "local main window");
        fs::write(root.join(POLICY), &original).unwrap();
    }
}

#[test]
fn active_deny_or_explicit_scopes_are_never_widened() {
    let (_dir, root) = project();
    for entry in [
        json!("deny-ktpane-read-text"),
        json!({"identifier":"deny-ktpane-read-text"}),
        json!({"identifier":"allow-ktpane-read-text","allow":[]}),
    ] {
        edit(&root, POLICY, |cap| {
            cap["permissions"] = json!(["allow-ktpane-read-text", entry])
        });
        blocked(&root, "ktpane-read-text");
    }
}

#[test]
fn an_empty_selection_loads_all_capabilities_but_main_only_ignores_inactive_denials() {
    let (_dir, root) = project();
    let extra = root.join("src-tauri/capabilities/extra.json");
    fs::write(
        &extra,
        json!({"identifier":"extra","windows":["main"],"permissions":["deny-ktpane-read-text"]})
            .to_string(),
    )
    .unwrap();
    let dry = ["add", "clipboard", "--dry-run"];
    assert!(cli(&root, &dry).status.success());
    edit(&root, CONFIG, |host| {
        host["app"]["security"]
            .as_object_mut()
            .unwrap()
            .remove("capabilities")
            .unwrap();
    });
    blocked(&root, "extra");
    edit(&root, CONFIG, |host| {
        host["app"]["security"]["capabilities"] = json!([])
    });
    blocked(&root, "extra");
    fs::remove_file(extra).unwrap();
    assert!(cli(&root, &dry).status.success());
}

#[test]
fn comments_strings_and_unconnected_rust_code_cannot_enable_a_command() {
    let (_dir, root) = project();
    for (file, name) in [
        ("src-tauri/src/main.rs", "clipboard::ktpane_read_text,"),
        ("src-tauri/build.rs", "\"ktpane_read_text\","),
    ] {
        let path = root.join(file);
        let original = fs::read_to_string(&path).unwrap();
        let after = original.replace(name, &format!("// {name}"));
        assert_ne!(original, after);
        fs::write(&path, format!("{after}\nconst TEXT: &str = r#\"{name}\"#;\nfn unused() {{ tauri::generate_handler![clipboard::ktpane_read_text]; }}\n")).unwrap();
        blocked(&root, "ktpane_read_text");
        fs::write(path, original).unwrap();
    }
}

#[test]
fn a_standalone_denial_is_valid_but_cannot_be_turned_into_an_allow() {
    let (_dir, root) = project();
    edit(&root, POLICY, |cap| {
        cap["permissions"]
            .as_array_mut()
            .unwrap()
            .push(json!("deny-ktpane-write-text"));
    });
    let path = root.join(POLICY);
    let before = fs::read(&path).unwrap();
    for args in [
        &["add", "clipboard", "--dry-run"][..],
        &["add", "clipboard"],
    ] {
        let result = cli(&root, args);
        assert!(!result.status.success());
        assert!(String::from_utf8_lossy(&result.stderr).contains("deny-ktpane-write-text"));
        assert_eq!(fs::read(&path).unwrap(), before);
    }
    assert!(cli(&root, &["add", "documents"]).status.success());
    let after = fs::read_to_string(path).unwrap();
    assert!(after.contains("deny-ktpane-write-text"));
    assert!(!after.contains("allow-ktpane-read-text"));
}

#[test]
fn desktop_overrides_and_selected_named_lists_are_checked() {
    let (_dir, root) = project();
    let overlay = root.join("src-tauri/tauri.windows.conf.json");
    fs::write(
        &overlay,
        json!({"app":{"security":{"capabilities":["secondary"]}}}).to_string(),
    )
    .unwrap();
    blocked(&root, "tauri.windows.conf.json");
    fs::write(&overlay, json!({"bundle":{"active":false}}).to_string()).unwrap();
    let extra = root.join("src-tauri/capabilities/other.toml");
    fs::write(
        extra,
        r#"
[[capabilities]]
identifier = "restrict"
windows = ["main"]
permissions = ["deny-ktpane-write-text"]
"#,
    )
    .unwrap();
    let dry = ["add", "clipboard", "--dry-run"];
    let result = cli(&root, &dry);
    assert!(result.status.success(), "{result:?}");
    edit(&root, CONFIG, |host| {
        host["app"]["security"]["capabilities"] = json!(["main", "restrict"]);
    });
    blocked(&root, "restrict");
}
