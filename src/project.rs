//! On-disk contract between a generated project, Kotlin Toolchain and the host.
use anyhow::{Context, Result, ensure};
use serde::Deserialize;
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
