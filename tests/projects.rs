use std::{
    collections::BTreeMap,
    fs,
    path::Path,
    process::{Command, Output},
};
use tempfile::tempdir;

fn cli(dir: &Path, args: &[&str]) -> Output {
    Command::new(env!("CARGO_BIN_EXE_ktpane"))
        .current_dir(dir)
        .args(args)
        .output()
        .unwrap()
}

fn success(output: Output) -> String {
    assert!(output.status.success(), "{output:?}");
    String::from_utf8(output.stdout).unwrap()
}

#[test]
fn creates_a_standalone_kotlin_app_without_acquiring_file_access() {
    let temp = tempdir().unwrap();
    success(cli(
        temp.path(),
        &["new", "my-app", "--id", "dev.example.myapp"],
    ));
    let root = temp.path().join("my-app");
    for file in [
        "project.yaml",
        "kotlin",
        "kotlin.bat",
        "ktpane.toml",
        "licenses/ktpane/LICENSE",
        "licenses/ktpane/NOTICE",
        "web-static/ktpane.css",
        "webApp/module.yaml",
        "webApp/src/App.kt",
        "webApp/src/Main.kt",
        "ktpane-sdk/module.yaml",
        "ktpane-ui/module.yaml",
        "web-static/boot.mjs",
        "web-static/compose-ime.mjs",
        "src-tauri/Cargo.toml",
        "src-tauri/Cargo.lock",
        "src-tauri/src/main.rs",
    ] {
        assert!(root.join(file).is_file(), "missing {file}");
    }
    assert!(!root.join("build").exists());
    let host = fs::read_to_string(root.join("src-tauri/tauri.conf.json")).unwrap();
    let config: serde_json::Value = serde_json::from_str(&host).unwrap();
    assert_eq!(config["identifier"], "dev.example.myapp");
    assert!(
        !fs::read_to_string(root.join("src-tauri/capabilities/main.json"))
            .unwrap()
            .contains("allow-ktpane-open-text")
    );
    assert!(success(cli(&root, &["doctor"])).contains("0.15.0"));
}

#[test]
fn documents_are_opt_in_previewable_and_restricted_to_main() {
    let temp = tempdir().unwrap();
    success(cli(temp.path(), &["new", "editor-test"]));
    let app = temp.path().join("editor-test");
    let cap = app.join("src-tauri/capabilities/main.json");
    let before = fs::read(&cap).unwrap();
    let preview = success(cli(&app, &["add", "documents", "--dry-run"]));
    assert!(preview.contains("allow-ktpane-save-text-as"));
    assert_eq!(fs::read(&cap).unwrap(), before);
    success(cli(&app, &["add", "documents"]));
    let after = fs::read_to_string(&cap).unwrap();
    for p in [
        "allow-ktpane-open-text",
        "allow-ktpane-save-text-as",
        "allow-ktpane-set-title",
    ] {
        assert_eq!(after.matches(p).count(), 1);
    }
    success(cli(&app, &["add", "documents"]));
    assert_eq!(fs::read_to_string(&cap).unwrap(), after);
    let unsafe_config =
        serde_json::json!({"identifier":"main","windows":["main","*"],"permissions":[]});
    fs::write(&cap, unsafe_config.to_string()).unwrap();
    assert!(!cli(&app, &["add", "documents"]).status.success());
    assert_eq!(fs::read_to_string(&cap).unwrap(), unsafe_config.to_string());
}

#[test]
fn init_chooses_a_module_preserves_sources_and_comments_and_repeats_cleanly() {
    let dir = tempdir().unwrap();
    let root = dir.path();
    let yaml = "product: wasm-js/app\n\n# Existing settings\nsettings:\n  compose: enabled\n";
    for name in ["webClient", "other"] {
        fs::create_dir_all(root.join(name).join("src")).unwrap();
        fs::write(root.join(name).join("module.yaml"), yaml).unwrap();
        fs::write(root.join(name).join("src/Main.kt"), "fun main() {}").unwrap();
    }
    let project = "modules:\n  - webClient # keep me\n  - other\n";
    fs::write(root.join("project.yaml"), project).unwrap();
    assert!(!cli(root, &["init"]).status.success());
    let command = ["init", "--name", "attached", "--module", "webClient"];
    let preview = success(cli(root, &[&command[..], &["--dry-run"]].concat()));
    assert!(preview.contains("src-tauri") && preview.contains("webClient/module.yaml"));
    assert_eq!(
        fs::read_to_string(root.join("project.yaml")).unwrap(),
        project
    );
    assert_eq!(fs::read_dir(root).unwrap().count(), 3);
    success(cli(root, &command));
    assert!(
        fs::read_to_string(root.join("project.yaml"))
            .unwrap()
            .contains("# keep me")
    );
    assert!(
        fs::read_to_string(root.join("webClient/module.yaml"))
            .unwrap()
            .contains("../ktpane-sdk")
    );
    assert_eq!(
        fs::read_to_string(root.join("other/module.yaml")).unwrap(),
        yaml
    );
    assert_eq!(
        fs::read_to_string(root.join("webClient/src/Main.kt")).unwrap(),
        "fun main() {}"
    );
    assert!(!root.join("webApp").exists());
    assert!(success(cli(root, &command)).contains("No changes"));
    assert!(!cli(root, &["init", "--module", "other"]).status.success());
}

#[test]
fn new_refuses_collisions_and_invalid_ids_without_writing_files() {
    let dir = tempdir().unwrap();
    let root = dir.path();
    fs::create_dir(root.join("hello")).unwrap();
    fs::write(root.join("hello/keep.txt"), "preserve").unwrap();
    for args in [
        &["new", "hello"][..],
        &["new", "bad name"],
        &["new", "bad-id", "--id", "x..y"],
    ] {
        assert!(!cli(root, args).status.success());
    }
    assert_eq!(fs::read_dir(root).unwrap().count(), 1);
    assert_eq!(
        fs::read_to_string(root.join("hello/keep.txt")).unwrap(),
        "preserve"
    );
}

#[test]
fn default_identifiers_distinguish_hyphens_and_work_at_the_name_limit() {
    let temp = tempdir().unwrap();
    let id = |name: &str| {
        success(cli(temp.path(), &["new", name]));
        let root = temp.path().join(name);
        let data = fs::read(root.join("src-tauri/tauri.conf.json")).unwrap();
        let config: serde_json::Value = serde_json::from_slice(&data).unwrap();
        success(cli(&root, &["upgrade", "--dry-run"]));
        config["identifier"].as_str().unwrap().to_owned()
    };
    assert_ne!(id("my-app"), id("myapp"));
    assert!(id(&"a".repeat(64)).split('.').all(|part| part.len() <= 63));
}

#[test]
fn repeat_init_reports_missing_dependencies_without_modifying_the_app() {
    let temp = tempdir().unwrap();
    success(cli(temp.path(), &["new", "studio"]));
    let root = temp.path().join("studio");
    let path = root.join("webApp/module.yaml");
    let config = "product: wasm-js/app\n";
    fs::write(&path, config).unwrap();
    let result = cli(&root, &["init"]);
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stderr).contains("dependencies"));
    assert_eq!(fs::read_to_string(path).unwrap(), config);
}

#[test]
fn init_preflight_collision_skips_every_other_write() {
    let dir = tempdir().unwrap();
    let root = dir.path();
    fs::create_dir(root.join("app")).unwrap();
    fs::create_dir(root.join("web-static")).unwrap();
    fs::write(root.join("web-static/boot.mjs"), "user code").unwrap();
    fs::write(root.join("project.yaml"), "modules: [app]\n").unwrap();
    fs::write(root.join("app/module.yaml"), "product: wasm-js/app\n").unwrap();
    let result = cli(root, &["init", "--name", "hello"]);
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stderr).contains("boot.mjs"));
    assert_eq!(fs::read_dir(root).unwrap().count(), 3);
    assert_eq!(
        fs::read_to_string(root.join("project.yaml")).unwrap(),
        "modules: [app]\n"
    );
    assert_eq!(
        fs::read_to_string(root.join("web-static/boot.mjs")).unwrap(),
        "user code"
    );
}

#[test]
fn editor_comes_with_document_access_and_desktop_is_restricted() {
    let dir = tempdir().unwrap();
    for template in ["desktop", "editor", "showcase"] {
        success(cli(dir.path(), &["new", template, "--template", template]));
        let app = dir.path().join(template);
        let json = fs::read_to_string(app.join("src-tauri/capabilities/main.json")).unwrap();
        assert_eq!(
            json.contains("allow-ktpane-open-text"),
            template == "editor"
        );
        assert_eq!(
            json.contains("allow-ktpane-save-text-as"),
            template == "editor"
        );
        let entry = fs::read_to_string(app.join("webApp/src/App.kt")).unwrap();
        assert!(!entry.contains("__KTPANE_"));
    }
}

#[test]
fn showcase_pairs_each_preview_with_its_compiled_kotlin_source() {
    let dir = tempdir().unwrap();
    success(cli(
        dir.path(),
        &["new", "gallery", "--template", "showcase"],
    ));
    let web = dir.path().join("gallery/webApp");
    assert!(web.join("src/ExamplePage.kt").is_file());
    let mut examples = BTreeMap::new();
    for entry in fs::read_dir(web.join("src")).unwrap() {
        let file = entry.unwrap().file_name().into_string().unwrap();
        let Some(group) = file.strip_suffix("Examples.kt") else {
            continue;
        };
        let source = fs::read_to_string(web.join("src").join(&file)).unwrap();
        let resource = fs::read(web.join(format!("composeResources/files/{file}.txt"))).unwrap();
        assert_eq!(resource, source.as_bytes(), "wrong resource for {file}");
        for line in source.lines() {
            if let Some((name, _)) = line
                .strip_prefix("fun ")
                .and_then(|s| s.split_once("Example("))
            {
                assert!(
                    examples.insert(name.to_owned(), group.to_owned()).is_none(),
                    "duplicate example for {name}"
                );
            }
        }
    }
    assert_eq!(examples.len(), 159);

    let catalog = fs::read_to_string(web.join("src/App.kt")).unwrap();
    for entry in catalog.split("Control(\"").skip(1) {
        let mut fields = entry.split('"');
        let name = fields.next().unwrap();
        let group = fields.nth(1).unwrap();
        assert_eq!(
            examples.remove(name).as_deref(),
            Some(group),
            "wrong source for {name}"
        );
        assert!(
            entry.contains(&format!("{name}Example(it)")),
            "wrong preview for {name}"
        );
    }
    assert!(examples.is_empty(), "uncatalogued examples: {examples:?}");
}

#[test]
fn add_checks_the_host_and_grants_only_the_requested_commands() {
    let dir = tempdir().unwrap();
    success(cli(dir.path(), &["new", "secure"]));
    let root = dir.path().join("secure");
    let cap = root.join("src-tauri/capabilities/main.json");
    let spec = root.join("src-tauri/build.rs");
    let old = fs::read(&cap).unwrap();
    fs::write(&spec, "fn main() {}").unwrap();
    assert!(!cli(&root, &["add", "clipboard"]).status.success());
    assert_eq!(fs::read(&cap).unwrap(), old);
    fs::write(
        &spec,
        r#"commands(&["ktpane_read_text","ktpane_write_text","ktpane_confirm","ktpane_message"])"#,
    )
    .unwrap();
    success(cli(&root, &["add", "clipboard"]));
    let granted = fs::read_to_string(&cap).unwrap();
    assert!(granted.contains("allow-ktpane-read-text"));
    assert!(!granted.contains("allow-ktpane-confirm"));
    success(cli(&root, &["add", "dialog"]));
    let granted = fs::read_to_string(&cap).unwrap();
    assert!(granted.contains("allow-ktpane-confirm"));
    assert!(granted.contains("allow-ktpane-read-text"));
    assert!(!granted.contains("allow-ktpane-open-text"));
}

#[test]
fn upgrade_checks_fingerprints_before_writing_and_never_replaces_app_code() {
    let dir = tempdir().unwrap();
    success(cli(dir.path(), &["new", "migrate"]));
    let app = dir.path().join("migrate");
    let lock = app.join("ktpane.lock");
    let src = app.join("webApp/src/App.kt");
    let lib = app.join("web-static/ktpane.mjs");
    let old = fs::read(&lib).unwrap();
    fs::write(&src, "custom Kotlin").unwrap();
    let mut info: serde_json::Value = serde_json::from_slice(&fs::read(&lock).unwrap()).unwrap();
    assert!(info["files"].get("webApp/src/App.kt").is_none());
    assert!(
        info["files"]
            .get("src-tauri/capabilities/main.json")
            .is_none()
    );
    info["version"] = "0.0.1".into();
    info["files"]["web-static/ktpane.mjs"] = "0".repeat(64).into();
    fs::write(&lock, serde_json::to_vec(&info).unwrap()).unwrap();
    fs::write(&lib, "my customized runtime").unwrap();
    assert!(!cli(&app, &["upgrade"]).status.success());
    assert_eq!(fs::read(&lib).unwrap(), b"my customized runtime");
    fs::write(&lib, &old).unwrap();
    assert!(success(cli(&app, &["upgrade", "--dry-run"])).contains("ktpane.lock"));
    assert!(fs::read_to_string(&lock).unwrap().contains("0.0.1"));
    success(cli(&app, &["upgrade"]));
    assert_eq!(fs::read_to_string(&src).unwrap(), "custom Kotlin");
    assert!(success(cli(&app, &["upgrade"])).contains("No changes"));
}
