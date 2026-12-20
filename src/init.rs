//! Add a desktop host to a toolchain project. Only edit simple top-level YAML
//! sequences, then re-parse to verify that no other setting changed.
use crate::{
    changes::Changes,
    project,
    scaffold::{App, Template},
};
use anyhow::{Context, Result, bail, ensure};
use serde_yaml_ng::Value;
use std::path::Path;

fn append(yaml: &[u8], key: &str, values: &[&str]) -> Result<Vec<u8>> {
    let text = std::str::from_utf8(yaml)?;
    let mut expected: Value = serde_yaml_ng::from_slice(yaml)?;
    let map = expected
        .as_mapping_mut()
        .context("expected a top-level YAML mapping")?;
    let exists = map.contains_key(key);
    if !exists {
        map.insert(Value::from(key), Value::Sequence(Vec::new()));
    }
    let list = map
        .get_mut(key)
        .unwrap()
        .as_sequence_mut()
        .with_context(|| format!("{key} must be a YAML list"))?;
    let mut extras = Vec::new();
    for &s in values {
        let value = Value::from(s);
        if !list.contains(&value) {
            list.push(value);
            extras.push(s);
        }
    }
    if extras.is_empty() {
        return Ok(yaml.to_owned());
    }
    let nl = if text.contains("\r\n") { "\r\n" } else { "\n" };
    let mut after = String::new();
    let start = format!("{key}:");
    if !exists {
        after.push_str(text);
        if !after.ends_with('\n') {
            after.push_str(nl);
        }
        after.push_str(&start);
        after.push_str(nl);
        for value in extras {
            after.push_str(&format!("  - {value}{nl}"));
        }
    } else {
        let lines: Vec<_> = text.split_inclusive('\n').collect();
        let i = lines
            .iter()
            .position(|line| line.starts_with(&start))
            .with_context(|| {
                format!("cannot safely edit {key}. Add {extras:?} to the list manually")
            })?;
        after.push_str(&lines[..i].concat());
        let tail = lines[i][start.len()..].trim_start();
        if tail.starts_with('[')
            && let Some(pos) = lines[i].rfind(']')
        {
            let sep = if tail[1..].trim_start().starts_with(']') {
                ""
            } else {
                ", "
            };
            after.push_str(&lines[i][..pos]);
            after.push_str(sep);
            after.push_str(&extras.join(", "));
            after.push_str(&lines[i][pos..]);
        } else {
            ensure!(
                tail.is_empty() || tail.starts_with('#'),
                "unsupported {key} syntax, add {extras:?} manually"
            );
            let indent = lines[i + 1..]
                .iter()
                .find(|line| !line.trim().is_empty() && !line.trim_start().starts_with('#'))
                .map(|line| line.len() - line.trim_start().len())
                .unwrap_or(2);
            let end = lines[i + 1..]
                .iter()
                .position(|line| {
                    !line.trim().is_empty() && !line.starts_with([' ', '\t', '#', '-'])
                })
                .map(|pos| i + 1 + pos)
                .unwrap_or(lines.len());
            after.push_str(&lines[i..end].concat());
            if !after.ends_with('\n') {
                after.push_str(nl);
            }
            for value in &extras {
                after.push_str(&format!("{}- {value}{nl}", " ".repeat(indent)));
            }
            after.push_str(&lines[end..].concat());
        }
        if tail.starts_with('[') {
            after.push_str(&lines[i + 1..].concat());
        }
    }
    ensure!(
        serde_yaml_ng::from_str::<Value>(&after)? == expected,
        "could not safely edit {key}; check YAML structure"
    );
    Ok(after.into_bytes())
}

fn select_module(plan: &Changes<'_>, yaml: &[u8], requested: Option<&str>) -> Result<String> {
    let project: Value = serde_yaml_ng::from_slice(yaml)?;
    let modules = project["modules"]
        .as_sequence()
        .context("project.yaml needs a modules list")?;
    let mut candidates = Vec::new();
    for entry in modules {
        let raw = entry
            .as_str()
            .context("expected a module path in project.yaml")?;
        let name = raw.strip_prefix("./").unwrap_or(raw);
        if requested.is_some_and(|s| s != name) {
            continue;
        }
        project::validate_module_path(name)?;
        let path = format!("{name}/module.yaml");
        let source = plan
            .read(&path)?
            .with_context(|| format!("missing {path}"))?;
        let module: Value = serde_yaml_ng::from_slice(&source)?;
        if module["product"].as_str() == Some("wasm-js/app") {
            candidates.push(name.to_owned());
        }
    }
    match candidates.len() {
        0 => bail!("no matching wasm-js/app module in project.yaml"),
        1 => Ok(candidates.pop().unwrap()),
        _ => bail!(
            "select one wasm-js/app with --module NAME: {}",
            candidates.join(", ")
        ),
    }
}

pub fn attach(
    root: &Path,
    module: Option<String>,
    name: Option<String>,
    id: Option<String>,
    dry_run: bool,
) -> Result<()> {
    let mut plan = Changes::new(root);
    let project = plan
        .read("project.yaml")?
        .context("missing project.yaml, use ktpane new for a new app")?;
    let managed = plan.read("ktpane.toml")?.is_some();
    let previous = if managed {
        Some(project::web_module(root)?)
    } else {
        None
    };
    let module = select_module(&plan, &project, module.as_deref().or(previous.as_deref()))?;
    project::validate_module(&module)?;
    let file = format!("{module}/module.yaml");
    let config = plan.read(&file)?.context("missing Web module")?;
    println!("Web module  {module} (wasm-js/app)");
    if let Some(previous) = previous {
        ensure!(
            previous == module,
            "already configured for {previous}, refusing to switch to {module}"
        );
        project::check_modules(
            &serde_yaml_ng::from_slice(&project)?,
            &serde_yaml_ng::from_slice(&config)?,
            &module,
        )?;
        for path in [
            "src-tauri/src/main.rs",
            "src-tauri/Cargo.toml",
            "ktpane-sdk/module.yaml",
            "ktpane-ui/module.yaml",
            "web-static/boot.mjs",
        ] {
            ensure!(
                plan.read(path)?.is_some(),
                "incomplete project: missing {path}"
            );
        }
        let host = crate::capabilities::Host::read(root)?.config;
        ensure!(
            id.is_none_or(|v| v == host["identifier"])
                && name.is_none_or(|v| v == host["productName"]),
            "name or application ID conflicts with existing Tauri config"
        );
        return plan.apply(dry_run);
    }
    for dir in ["ktpane-sdk", "ktpane-ui", "src-tauri"] {
        ensure!(
            root.join(dir).symlink_metadata().is_err(),
            "refusing to overwrite existing {dir}/"
        );
    }
    let default = root
        .file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .to_ascii_lowercase()
        .replace(['_', ' '], "-");
    let app = App::new(
        name.as_deref().unwrap_or(&default),
        &module,
        Template::Minimal,
        id,
    )
    .context("choose a valid app name with --name my-app")?;
    let new_project = append(&project, "modules", &["ktpane-sdk", "ktpane-ui"])?;
    let new_config = append(&config, "dependencies", &["../ktpane-sdk", "../ktpane-ui"])?;
    plan.plan("project.yaml", Some(project), new_project);
    plan.plan(&file, Some(config), new_config);
    crate::fonts::plan_entry(&mut plan, &module, crate::fonts::EntrySource::User)?;
    for (path, bytes) in app.files()? {
        if crate::fonts::resource(&path, &module).is_some() {
            if let Some(local) = plan.read(&path)? {
                ensure!(
                    crate::upgrade::fingerprint(&local) == crate::upgrade::fingerprint(&bytes),
                    "font resource conflict in {path}. Preserve and relocate your custom file before init"
                );
            } else {
                plan.plan(&path, None, bytes);
            }
            continue;
        }
        if path.starts_with("webApp/")
            || matches!(
                path.as_str(),
                "project.yaml"
                    | ".gitignore"
                    | ".gitattributes"
                    | "web-static/index.html"
                    | "web-static/ktpane.css"
            )
        {
            continue;
        }
        if matches!(path.as_str(), "kotlin" | "kotlin.bat") && plan.read(&path)?.is_some() {
            continue;
        }
        plan.plan(&path, None, bytes);
    }
    plan.apply(dry_run)
}
