//! On-disk contract between a generated project, Kotlin Toolchain and the host.
use crate::changes::Changes;
use anyhow::{Context, Result, ensure};
use serde::Deserialize;
use serde_json::{Value, json};
use serde_yaml_ng::Value as Yaml;
use std::{fs, path::Path};

#[derive(Deserialize)]
struct Project {
    web_module: String,
}

pub fn web_module(root: &Path) -> Result<String> {
    let path = root.join("ktpane.toml");
    if !path.try_exists()? {
        return Ok("webApp".to_owned());
    }
    let settings: Project = toml::from_str(&fs::read_to_string(path)?)
        .context("invalid ktpane.toml (expected web_module = \"webApp\")")?;
    validate_module(&settings.web_module)?;
    Ok(settings.web_module)
}

pub fn validate_module_path(name: &str) -> Result<()> {
    ensure!(
        name.starts_with(|c: char| c.is_ascii_alphabetic())
            && name
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-')),
        "unsupported module {name:?}, expected one top-level module name"
    );
    Ok(())
}

pub fn validate_module(name: &str) -> Result<()> {
    validate_module_path(name)?;
    // Kotlin names its entry point after the module. The runtime, bootstrap
    // script and Skiko share that same directory on case-insensitive volumes.
    let entry = format!("{name}.mjs");
    ensure!(
        !["boot.mjs", "skiko.mjs"]
            .iter()
            .any(|file| entry.eq_ignore_ascii_case(file))
            && !crate::scaffold::runtime().any(|(file, _)| entry.eq_ignore_ascii_case(file)),
        "reserved Web module name {name:?}. Rename the module to avoid an asset collision at {entry}"
    );
    Ok(())
}

pub fn lists_module(project: &Yaml, name: &str) -> bool {
    project["modules"].as_sequence().is_some_and(|list| {
        list.iter()
            .filter_map(Yaml::as_str)
            .any(|s| s.strip_prefix("./").unwrap_or(s) == name)
    })
}

pub fn check_modules(project: &Yaml, config: &Yaml, module: &str) -> Result<()> {
    for package in ["ktpane-ui", "ktpane-sdk"] {
        let dep = format!("../{package}");
        ensure!(
            lists_module(project, package),
            "missing {package} in project.yaml"
        );
        ensure!(
            config["dependencies"].as_sequence().is_some_and(|list| list
                .iter()
                .any(|x| x.as_str() == Some(&dep) || x.get(dep.as_str()).is_some())),
            "missing {dep} in {module}/module.yaml dependencies"
        );
    }
    Ok(())
}

pub const TAURI_CONFIG: &str = "src-tauri/tauri.conf.json";

pub fn desktop_os(triple: &str) -> Option<&'static str> {
    if triple.ends_with("-apple-darwin") {
        Some("macos")
    } else if triple.contains("-windows-") {
        Some("windows")
    } else if triple.contains("-linux-") && !triple.contains("android") {
        Some("linux")
    } else {
        None
    }
}

pub fn check_target(triple: &str) -> Result<()> {
    let os = std::env::consts::OS;
    ensure!(
        desktop_os(triple) == Some(os),
        "KtPane needs a native {os} desktop target, got {triple:?}. Check CARGO_BUILD_TARGET and .cargo/config.toml"
    );
    Ok(())
}

pub fn base_config(bytes: &[u8]) -> Result<Value> {
    let config: Value =
        serde_json::from_slice(bytes).context("invalid src-tauri/tauri.conf.json")?;
    ensure!(config.is_object(), "expected an object in {TAURI_CONFIG}");
    Ok(config)
}

// RFC 7396 replaces arrays as a unit and deletes keys whose patch is null.
fn merge(target: &mut Value, patch: Value) {
    let Value::Object(entries) = patch else {
        *target = patch;
        return;
    };
    if !target.is_object() {
        *target = json!({});
    }
    let target = target.as_object_mut().unwrap();
    for (key, value) in entries {
        if value.is_null() {
            target.remove(&key);
        } else {
            merge(target.entry(key).or_insert(Value::Null), value);
        }
    }
}

pub fn check_environment() -> Result<()> {
    // Cargo consumes this patch directly but the standalone bundler does not.
    ensure!(
        std::env::var_os("TAURI_CONFIG").is_none(),
        "unset TAURI_CONFIG and use src-tauri/tauri.{}.conf.json for consistent desktop settings",
        std::env::consts::OS
    );
    if let Some(triple) = std::env::var_os("CARGO_BUILD_TARGET") {
        check_target(&triple.to_string_lossy())?;
    }
    Ok(())
}

pub fn platform_config(plan: &Changes<'_>, base: &Value, os: &str) -> Result<Option<Value>> {
    let path = format!("src-tauri/tauri.{os}.conf.json");
    let Some(bytes) = plan.read(&path)? else {
        // Tauri CLI supports additional formats that the generated Rust host
        // does not enable. Never inspect defaults while it bundles a different app.
        for other in [format!("{path}5"), format!("src-tauri/Tauri.{os}.toml")] {
            ensure!(
                plan.read(&other)?.is_none(),
                "unsupported {other}. Put platform settings in {path}"
            );
        }
        return Ok(None);
    };
    let patch: Value = serde_json::from_slice(&bytes).with_context(|| format!("invalid {path}"))?;
    ensure!(patch.is_object(), "expected an object in {path}");
    let mut config = base.clone();
    merge(&mut config, patch);
    Ok(Some(config))
}

fn read_base(plan: &Changes<'_>) -> Result<Value> {
    base_config(
        &plan
            .read(TAURI_CONFIG)?
            .context("missing src-tauri/tauri.conf.json")?,
    )
}

pub fn tauri_config(root: &Path) -> Result<Value> {
    check_environment()?;
    let plan = Changes::new(root);
    let base = read_base(&plan)?;
    Ok(platform_config(&plan, &base, std::env::consts::OS)?.unwrap_or(base))
}

pub fn verify_config(root: &Path, expected: &Value) -> Result<()> {
    ensure!(
        tauri_config(root)? == *expected,
        "Tauri configuration changed during build. Run ktpane build again."
    );
    Ok(())
}

pub fn check_frontend(config: &Value) -> Result<()> {
    let build = &config["build"];
    ensure!(
        build.get("frontendDist").is_none() || build.get("frontend-dist").is_none(),
        "ambiguous frontendDist and frontend-dist in Tauri build configuration"
    );
    let dir = build
        .get("frontendDist")
        .or_else(|| build.get("frontend-dist"))
        .and_then(Value::as_str);
    ensure!(
        dir.map(Path::new).is_some_and(|p| {
            p.strip_prefix(".").unwrap_or(p) == Path::new("../build/ktpane/web")
        }),
        "set build.frontendDist to ../build/ktpane/web in {TAURI_CONFIG} and check tauri.{}.conf.json",
        std::env::consts::OS
    );
    Ok(())
}

pub fn check_host_frontend(root: &Path, config: &Value) -> Result<()> {
    ensure!(
        config.get("build").is_none_or(Value::is_object),
        "expected a Tauri build configuration object"
    );
    let declared = |cfg: &Value| {
        cfg["build"].get("frontendDist").is_some() || cfg["build"].get("frontend-dist").is_some()
    };
    // A legacy app may not have a managed frontend. Removing an existing
    // frontendDist via a null platform patch must still fail before packaging.
    if root.join("ktpane.toml").is_file()
        || declared(config)
        || declared(&read_base(&Changes::new(root))?)
    {
        check_frontend(config)?;
    }
    Ok(())
}

pub fn bundle_active(config: &Value) -> Result<bool> {
    let Some(bundle) = config.get("bundle") else {
        return Ok(false);
    };
    ensure!(
        bundle.is_object(),
        "expected a Tauri bundle configuration object"
    );
    let Some(active) = bundle.get("active") else {
        return Ok(false);
    };
    let active = active
        .as_bool()
        .context("expected a boolean for bundle.active")?;
    if active && let Some(targets) = bundle.get("targets") {
        check_targets(targets, std::env::consts::OS)?;
    }
    Ok(active)
}

fn check_targets(targets: &Value, os: &str) -> Result<()> {
    if targets
        .as_str()
        .is_some_and(|t| t.eq_ignore_ascii_case("all"))
    {
        return Ok(());
    }
    let list = targets
        .as_array()
        .map(Vec::as_slice)
        .unwrap_or_else(|| std::slice::from_ref(targets));
    let mut native = false;
    for item in list {
        let format = item
            .as_str()
            .context("expected a string or a list of strings in bundle.targets")?;
        let platform = match format.to_ascii_lowercase().as_str() {
            "app" | "dmg" => "macos",
            "nsis" | "msi" => "windows",
            "deb" | "rpm" | "appimage" | "pacman" => "linux",
            _ => anyhow::bail!("unknown format {format:?} in bundle.targets"),
        };
        native |= platform == os;
    }
    ensure!(
        native,
        "bundle.targets has no installer for {os}. Set a native target or use build --no-bundle"
    );
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn target_overlays_merge_objects_replace_lists_and_remove_null_keys() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        fs::create_dir(root.join("src-tauri"))?;
        let plan = Changes::new(root);
        let base = json!({
            "app": {"security": {"csp": "default-src 'self'", "devCsp":"old"}},
            "bundle": {"active":true, "targets":["app","dmg"]}
        });
        for (os, target) in [("macos", "app"), ("linux", "rpm"), ("windows", "msi")] {
            let patch = json!({
                "app": {"security": {"devCsp":null}},
                "bundle": {"targets":[target]}
            });
            fs::write(
                root.join(format!("src-tauri/tauri.{os}.conf.json")),
                patch.to_string(),
            )?;
            let cfg = platform_config(&plan, &base, os)?.unwrap();
            assert_eq!(cfg["app"]["security"], json!({"csp":"default-src 'self'"}));
            assert_eq!(cfg["bundle"], json!({"active":true,"targets":[target]}));
            check_targets(&cfg["bundle"]["targets"], os)?;
            check_targets(&json!(["App", "DEB", "msi"]), os)?;
        }
        assert!(check_targets(&json!("nsis"), "linux").is_err());
        assert!(check_targets(&json!(["deb", 5]), "linux").is_err());
        assert_eq!(base["bundle"]["targets"], json!(["app", "dmg"]));
        Ok(())
    }

    #[test]
    fn a_platform_file_in_an_unsupported_format_cannot_silently_override_defaults() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        fs::create_dir(root.join("src-tauri"))?;
        let plan = Changes::new(root);
        for file in ["tauri.linux.conf.json5", "Tauri.linux.toml"] {
            let path = root.join("src-tauri").join(file);
            fs::write(&path, "")?;
            let err = platform_config(&plan, &json!({}), "linux").unwrap_err();
            assert!(err.to_string().contains(file));
            fs::remove_file(path)?;
        }
        Ok(())
    }

    #[test]
    fn frontend_accepts_equivalent_directory_spellings_but_not_duplicate_keys() {
        for build in [
            json!({"frontendDist":"../build/ktpane/web"}),
            json!({"frontend-dist":"./../build/ktpane/web/"}),
        ] {
            check_frontend(&json!({"build":build})).unwrap();
        }
        let invalid =
            json!({"build":{"frontendDist":"../build/ktpane/web","frontend-dist":"../old"}});
        assert!(check_frontend(&invalid).is_err());
    }
}
