//! On-disk contract between a generated project, Kotlin Toolchain and the host.
use anyhow::{Context, Result, ensure};
use serde::Deserialize;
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

pub fn validate_module(name: &str) -> Result<()> {
    ensure!(
        name.starts_with(|c: char| c.is_ascii_alphabetic())
            && name
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-')),
        "unsupported module {name:?}, expected one top-level module name"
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
