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
    // Freeze the named release once a migration target exists. A new
    // framework snapshot needs a new version and an upgrade fixture.
    let actual: serde_json::Value =
        serde_json::from_slice(&fs::read(root.join("ktpane.lock")).unwrap()).unwrap();
    let expected: serde_json::Value =
        serde_json::from_str(include_str!("fixtures/ktpane-1.2.0-alpha.5.json")).unwrap();
    assert_eq!(actual, expected, "review the version and migration path");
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
fn init_rejects_entry_collisions_before_writing_and_ignores_unrelated_libraries() {
    for name in ["KtPane", "boot", "Compose-IME", "skiko"] {
        let dir = tempdir().unwrap();
        let root = dir.path();
        let yaml = format!("modules: [./{name}]\n");
        fs::write(root.join("project.yaml"), &yaml).unwrap();
        fs::create_dir(root.join(name)).unwrap();
        let module = root.join(name).join("module.yaml");
        fs::write(&module, "product: wasm-js/app\n").unwrap();
        for args in [&["init"][..], &["init", "--module", name, "--dry-run"]] {
            let result = cli(root, args);
            assert!(!result.status.success());
            assert!(
                String::from_utf8_lossy(&result.stderr).contains("reserved Web module"),
                "{result:?}"
            );
        }
        assert_eq!(fs::read_to_string(root.join("project.yaml")).unwrap(), yaml);
        assert_eq!(
            fs::read_to_string(&module).unwrap(),
            "product: wasm-js/app\n"
        );
        assert_eq!(fs::read_dir(root).unwrap().count(), 2);
        fs::write(
            root.join("ktpane.toml"),
            format!("web_module = \"{name}\"\n"),
        )
        .unwrap();
        let result = cli(root, &["build", "--no-bundle"]);
        assert!(
            String::from_utf8_lossy(&result.stderr).contains("reserved Web module"),
            "{result:?}"
        );
    }
    let dir = tempdir().unwrap();
    let root = dir.path();
    fs::write(root.join("project.yaml"), "modules: [boot, client]\n").unwrap();
    for (name, product) in [("boot", "lib"), ("client", "wasm-js/app")] {
        fs::create_dir(root.join(name)).unwrap();
        fs::write(
            root.join(name).join("module.yaml"),
            format!("product: {product}\n"),
        )
        .unwrap();
    }
    success(cli(root, &["init", "--name", "demo", "--dry-run"]));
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
    assert_eq!(examples.len(), 169);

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
    let declared = fs::read(&spec).unwrap();
    fs::write(&spec, "fn main() {}").unwrap();
    assert!(!cli(&root, &["add", "clipboard"]).status.success());
    assert_eq!(fs::read(&cap).unwrap(), old);
    fs::write(&spec, declared).unwrap();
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
    success(cli(dir.path(), &["new", "my-app"]));
    let app = dir.path().join("my-app");
    let lock = app.join("ktpane.lock");
    let src = app.join("webApp/src/App.kt");
    let lib = app.join("web-static/ktpane.mjs");
    let old = fs::read(&lib).unwrap();
    fs::write(&src, "custom Kotlin").unwrap();
    let info: serde_json::Value = serde_json::from_slice(&fs::read(&lock).unwrap()).unwrap();
    assert!(info["files"].get("webApp/src/App.kt").is_none());
    assert!(
        info["files"]
            .get("src-tauri/capabilities/main.json")
            .is_none()
    );
    fs::write(&lock, include_bytes!("../src/upgrade/ktpane-0.1.0.json")).unwrap();
    fs::write(&lib, "my customized runtime").unwrap();
    assert!(!cli(&app, &["upgrade"]).status.success());
    assert_eq!(fs::read(&lib).unwrap(), b"my customized runtime");
    fs::write(&lib, &old).unwrap();
    assert!(success(cli(&app, &["upgrade", "--dry-run"])).contains("ktpane.lock"));
    assert!(fs::read_to_string(&lock).unwrap().contains("0.1.0"));
    success(cli(&app, &["upgrade"]));
    assert_eq!(fs::read_to_string(&src).unwrap(), "custom Kotlin");
    assert!(success(cli(&app, &["upgrade"])).contains("No changes"));
}

#[test]
fn preview_migrations_require_the_frozen_manifest_and_preserve_local_changes() {
    for version in [
        "1.1.0-alpha.1",
        "1.1.0-beta.1",
        "1.1.0-beta.2",
        "1.1.0-beta.3",
        "1.1.0-rc.1",
        "1.2.0-alpha.1",
        "1.2.0-alpha.2",
        "1.2.0-alpha.3",
        "1.2.0-alpha.4",
    ] {
        check_preview_migration(version);
    }
}

#[test]
fn doctor_identifies_upgrade_conflicts_and_repairs_without_writing() {
    let temp = tempdir().unwrap();
    success(cli(temp.path(), &["new", "my-app"]));
    let app = temp.path().join("my-app");
    let lock = app.join("ktpane.lock");
    let current = fs::read(&lock).unwrap();
    let beta = include_bytes!("fixtures/ktpane-1.1.0-beta.3.json");
    let report = |ok| {
        let out = cli(&app, &["doctor"]);
        assert_eq!(out.status.success(), ok, "{out:?}");
        format!(
            "{}{}",
            String::from_utf8_lossy(&out.stdout),
            String::from_utf8_lossy(&out.stderr)
        )
    };
    assert!(report(true).contains("Framework  current"));
    fs::remove_file(&lock).unwrap();
    assert!(report(false).contains("missing ktpane.lock"));
    assert!(!lock.exists());
    fs::write(&lock, beta).unwrap();
    // This verified historical snapshot predates the Devanagari pair.
    // Doctor must distinguish a planned addition from a damaged install.
    let files = app.join("webApp/composeResources/files");
    let devanagari = files.join("noto-devanagari.woff2");
    let notice = files.join("OFL-devanagari.txt");
    let original = fs::read(&devanagari).unwrap();
    let license = fs::read(&notice).unwrap();
    fs::remove_file(&devanagari).unwrap();
    fs::remove_file(&notice).unwrap();
    let pending = report(true);
    assert!(pending.contains("Framework  upgrade available"));
    assert!(
        pending.contains("upgrade adds font webApp/composeResources/files/noto-devanagari.woff2")
    );
    assert!(!devanagari.exists() && !notice.exists());
    fs::write(&devanagari, original).unwrap();
    // A supplied font without its required notice must still fail.
    assert!(
        report(false)
            .contains("missing font license webApp/composeResources/files/OFL-devanagari.txt")
    );
    fs::write(&notice, license).unwrap();
    assert_eq!(fs::read(&lock).unwrap(), beta);
    let conflicts = [
        "ktpane-sdk/src/dev/ktpane/sdk/Interactions.kt",
        "ktpane-sdk/tests/bridge.mjs",
    ];
    for path in conflicts {
        fs::write(app.join(path), "// local edit").unwrap();
    }
    for diagnostic in [report(false), {
        let out = cli(&app, &["upgrade", "--dry-run"]);
        assert!(!out.status.success());
        String::from_utf8(out.stderr).unwrap()
    }] {
        assert!(diagnostic.contains("upgrade conflict"));
        for path in conflicts {
            assert!(diagnostic.contains(path));
            assert_eq!(fs::read(app.join(path)).unwrap(), b"// local edit");
        }
        assert_eq!(fs::read(&lock).unwrap(), beta);
    }
    fs::write(&lock, current).unwrap();
    fs::remove_file(&devanagari).unwrap();
    fs::remove_file(&notice).unwrap();
    let font = app.join("webApp/composeResources/files/noto-emoji.woff2");
    fs::remove_file(&font).unwrap();
    let missing = report(false);
    assert!(missing.contains("Framework  repair available"));
    assert!(missing.contains("missing font webApp/composeResources/files/noto-devanagari.woff2"));
    assert!(
        missing.contains("missing font license webApp/composeResources/files/OFL-devanagari.txt")
    );
    assert!(missing.contains("2 local changes kept"));
    assert!(!font.exists());
}

fn check_preview_migration(version: &str) {
    let temp = tempdir().unwrap();
    success(cli(temp.path(), &["new", "my-app"]));
    let app = temp.path().join("my-app");
    let lock = app.join("ktpane.lock");
    let current = fs::read(&lock).unwrap();
    let fixture = match version {
        "1.2.0-alpha.2" => include_str!("fixtures/ktpane-1.2.0-alpha.2.json"),
        "1.2.0-alpha.3" => include_str!("fixtures/ktpane-1.2.0-alpha.3.json"),
        "1.2.0-alpha.4" => include_str!("fixtures/ktpane-1.2.0-alpha.4.json"),
        "1.2.0-alpha.1" => include_str!("fixtures/ktpane-1.2.0-alpha.1.json"),
        "1.1.0-rc.1" => include_str!("fixtures/ktpane-1.1.0-rc.1.json"),
        "1.1.0-beta.3" => include_str!("fixtures/ktpane-1.1.0-beta.3.json"),
        _ => include_str!("../src/upgrade/ktpane-1.1.0-alpha.1.json"),
    };
    let mut original: serde_json::Value = serde_json::from_str(fixture).unwrap();
    original["version"] = version.into();
    let previous = serde_json::to_vec(&original).unwrap();
    let runtime = app.join(if version == "1.2.0-alpha.3" {
        "ktpane-ui/src/dev/ktpane/ui/Precision.kt"
    } else if version == "1.2.0-alpha.4" {
        "ktpane-ui/src/dev/ktpane/ui/Theme.kt"
    } else {
        "ktpane-sdk/src/dev/ktpane/sdk/Streams.kt"
    });
    let original_runtime = fs::read(&runtime).unwrap();
    fs::write(&runtime, "// user's local change").unwrap();
    // Even a manifest with exactly the right files needs a known release,
    // the expected format and the frozen snapshot.
    for (key, value) in [
        ("snapshot", serde_json::json!("unknown")),
        ("format", serde_json::Value::Null),
        ("version", serde_json::json!("1.1.0-alpha.2")),
        ("version", serde_json::json!("1.1.0-beta.0")),
        ("files", serde_json::json!({})),
    ] {
        let mut edited = original.clone();
        edited[key] = value;
        let bytes = serde_json::to_vec(&edited).unwrap();
        fs::write(&lock, &bytes).unwrap();
        for args in [&["upgrade", "--dry-run"][..], &["upgrade"]] {
            assert!(!cli(&app, args).status.success(), "{key} passed {args:?}");
            assert_eq!(fs::read(&lock).unwrap(), bytes);
            assert_eq!(fs::read(&runtime).unwrap(), b"// user's local change");
        }
    }
    fs::write(&lock, &previous).unwrap();
    // The stream API changes a managed UI file. Local conflicts must stop the migration.
    assert!(!cli(&app, &["upgrade"]).status.success());
    assert_eq!(fs::read(&lock).unwrap(), previous);
    assert_eq!(fs::read(&runtime).unwrap(), b"// user's local change");
    fs::write(&runtime, &original_runtime).unwrap();
    let preview = success(cli(&app, &["upgrade", "--dry-run"]));
    assert!(preview.contains(&format!("Recognized framework  {version} ")));
    assert_eq!(
        preview
            .lines()
            .filter(|line| line.starts_with("+ ") || line.starts_with("~ "))
            .collect::<Vec<_>>(),
        ["~ ktpane.lock"]
    );
    assert_eq!(fs::read(&lock).unwrap(), previous);
    success(cli(&app, &["upgrade"]));
    assert_eq!(fs::read(&lock).unwrap(), current);
    assert_eq!(fs::read(&runtime).unwrap(), original_runtime);
    assert!(success(cli(&app, &["upgrade"])).contains("No changes"));
}

#[test]
fn shared_snapshot_migration_validates_the_rendered_package_and_module_paths() {
    let temp = tempdir().unwrap();
    let app = temp.path();
    fs::create_dir_all(app.join("webClient/src")).unwrap();
    fs::write(app.join("project.yaml"), "modules: [webClient]\n").unwrap();
    fs::write(app.join("webClient/module.yaml"), "product: wasm-js/app\n").unwrap();
    let entry = app.join("webClient/src/Main.kt");
    fs::write(&entry, "fun main() {}").unwrap();
    success(cli(app, &["init", "--name", "notes-sample"]));
    let lock = app.join("ktpane.lock");
    let current = fs::read(&lock).unwrap();
    // This alias includes build metadata, which SemVer excludes from precedence.
    let mut previous: serde_json::Value =
        serde_json::from_str(include_str!("fixtures/ktpane-1.1.0-beta.2.json")).unwrap();
    previous["package"] = "notes-sample".into();
    previous["version"] = "1.1.0-beta.2+local".into();
    // Reconstruct the complete lock using only the beta inputs. Today's
    // dependency versions and boot loader must never change this fixture.
    let files = previous["files"].as_object_mut().unwrap();
    for (path, digest) in std::mem::take(files) {
        files.insert(path.replace("webApp/", "webClient/"), digest);
    }
    for (path, text) in [
        (
            "src-tauri/Cargo.toml",
            include_str!("../src/upgrade/legacy/Cargo.toml.in"),
        ),
        (
            "src-tauri/Cargo.lock",
            include_str!("../src/upgrade/legacy/Cargo.lock.in"),
        ),
        (
            "web-static/boot.mjs",
            include_str!("../src/upgrade/legacy/boot.mjs"),
        ),
    ] {
        use sha2::{Digest, Sha256};
        let content = text
            .replace("__KTPANE_NAME__", "notes-sample")
            .replace("__KTPANE_MODULE__", "webClient")
            .replace("\r\n", "\n");
        files.insert(path.into(), format!("{:x}", Sha256::digest(content)).into());
    }
    let mut mixed = previous.clone();
    let files = mixed["files"].as_object_mut().unwrap();
    let path = "webClient/composeResources/files/noto-sc.woff2";
    let hash = files.remove(path).unwrap();
    files.insert(path.replace("webClient", "webApp"), hash);
    let bytes = serde_json::to_vec(&mixed).unwrap();
    fs::write(&lock, &bytes).unwrap();
    assert!(!cli(app, &["upgrade"]).status.success());
    assert_eq!(fs::read(&lock).unwrap(), bytes);
    fs::write(&lock, serde_json::to_vec(&previous).unwrap()).unwrap();
    success(cli(app, &["upgrade"]));
    assert_eq!(fs::read(&lock).unwrap(), current);
    assert_eq!(fs::read(&entry).unwrap(), b"fun main() {}");
    assert!(!app.join("webApp").exists());
}

#[test]
fn unknown_snapshot_or_format_is_read_only_even_with_semver_metadata() {
    let temp = tempdir().unwrap();
    success(cli(temp.path(), &["new", "sample"]));
    let root = temp.path().join("sample");
    let lock = root.join("ktpane.lock");
    let info: serde_json::Value = serde_json::from_slice(&fs::read(&lock).unwrap()).unwrap();
    for field in [
        "snapshot",
        "files",
        "format",
        "missing",
        "metadata",
        "downgrade",
        "old",
    ] {
        let mut edited = info.clone();
        match field {
            "snapshot" => edited["snapshot"] = "f".repeat(64).into(),
            "files" => edited["files"]["web-static/ktpane.mjs"] = "f".repeat(64).into(),
            "format" => edited["format"] = 12.into(),
            "missing" => {
                edited.as_object_mut().unwrap().remove("snapshot");
            }
            "metadata" => {
                edited["version"] = format!("{}+other", env!("CARGO_PKG_VERSION")).into();
                edited["snapshot"] = "e".repeat(64).into();
            }
            "downgrade" => edited["version"] = "1.2.0".into(),
            _ => {
                edited =
                    serde_json::from_str(include_str!("../src/upgrade/ktpane-1.0.0-original.json"))
                        .unwrap();
                edited["files"]["ktpane-ui/module.yaml"] = "0".repeat(64).into();
            }
        }
        let raw = serde_json::to_vec(&edited).unwrap();
        fs::write(&lock, &raw).unwrap();
        for args in [&["upgrade", "--dry-run"][..], &["upgrade"], &["doctor"]] {
            let output = cli(&root, args);
            assert!(!output.status.success(), "{field} passed {args:?}");
            if args == ["doctor"] {
                let text = String::from_utf8(output.stderr).unwrap();
                let expected = match field {
                    "downgrade" => "refusing a downgrade",
                    "old" => "unknown framework snapshot",
                    _ => "unknown same-version snapshot",
                };
                assert!(text.contains(expected), "{text}");
            }
            assert_eq!(fs::read(&lock).unwrap(), raw);
        }
    }
}

#[test]
fn snapshot_is_template_based_but_files_identify_the_rendered_app() {
    let temp = tempdir().unwrap();
    let lock = |name: &str| {
        success(cli(temp.path(), &["new", name]));
        let bytes = fs::read(temp.path().join(name).join("ktpane.lock")).unwrap();
        serde_json::from_slice::<serde_json::Value>(&bytes).unwrap()
    };
    let (a, b) = (lock("alpha"), lock("bravo"));
    assert_eq!(a["format"], 2);
    assert_eq!(a["snapshot"].as_str().unwrap().len(), 64);
    assert_eq!(a["snapshot"], b["snapshot"]);
    assert_ne!(
        a["files"]["src-tauri/Cargo.lock"],
        b["files"]["src-tauri/Cargo.lock"]
    );
    assert!(a["files"].get("webApp/src/Main.kt").is_none());
    assert!(
        a["files"]
            .get("webApp/composeResources/files/OFL-emoji.txt")
            .is_some()
    );
}
