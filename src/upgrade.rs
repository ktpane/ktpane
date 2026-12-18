//! An upgrade is a three-way comparison: last generated version, local tree,
//! and the framework embedded in this CLI. Never infer ownership from a path.
use crate::{
    changes::Changes,
    project,
    scaffold::{App, Template},
};
use anyhow::{Context, Result, ensure};
use semver::Version;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{collections::BTreeMap, path::Path};

const LOCK: &str = "ktpane.lock";
const VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Serialize, Deserialize)]
struct Lock {
    version: String,
    package: String,
    files: BTreeMap<String, String>,
}

fn fingerprint(data: &[u8]) -> String {
    let normalized;
    let data = if let Ok(text) = std::str::from_utf8(data) {
        normalized = text.replace("\r\n", "\n");
        normalized.as_bytes()
    } else {
        data
    };
    format!("{:x}", Sha256::digest(data))
}

pub fn record(files: &mut BTreeMap<String, Vec<u8>>, name: &str) -> Result<()> {
    let mut tracked = BTreeMap::new();
    for (path, bytes) in files.iter() {
        if path.starts_with("licenses/ktpane/")
            || path.starts_with("ktpane-ui/")
            || path.starts_with("ktpane-sdk/")
            || path.starts_with("src-tauri/src/")
            || path.starts_with("src-tauri/tests/")
            || matches!(
                path.as_str(),
                "src-tauri/build.rs"
                    | "src-tauri/Cargo.toml"
                    | "src-tauri/Cargo.lock"
                    | "web-static/ktpane.mjs"
                    | "web-static/compose-ime.mjs"
                    | "web-static/boot.mjs"
            )
        {
            tracked.insert(path.clone(), fingerprint(bytes));
        }
    }
    let state = Lock {
        version: VERSION.into(),
        package: name.into(),
        files: tracked,
    };
    let bytes = format!("{}\n", serde_json::to_string_pretty(&state)?).into_bytes();
    files.insert(LOCK.to_owned(), bytes);
    Ok(())
}

pub fn run(root: &Path, dry_run: bool) -> Result<()> {
    let mut plan = Changes::new(root);
    let before = plan.read(LOCK)?.context(
        "missing ktpane.lock, cannot establish which framework files are safe to replace",
    )?;
    let previous: Lock = serde_json::from_slice(&before).context("invalid ktpane.lock")?;
    ensure!(
        Version::parse(&previous.version)? <= Version::parse(VERSION)?,
        "refusing a downgrade from {} to {VERSION}",
        previous.version
    );
    let module = project::web_module(root)?;
    let app = App::new(&previous.package, &module, Template::Minimal, None)?;
    let mut files = app.files()?;
    let after = files
        .remove(LOCK)
        .context("missing embedded framework manifest")?;
    let next: Lock = serde_json::from_slice(&after)?;
    println!("KtPane {} → {VERSION}", previous.version);
    for (path, target) in &next.files {
        let base = previous.files.get(path);
        let bytes = plan.read(path)?;
        let local = bytes.as_deref().map(fingerprint);
        if local.as_ref() == Some(target) {
            continue;
        }
        if base == Some(target) && local.is_some() {
            println!("= {path} (kept local changes)");
            continue;
        }
        ensure!(
            base == local.as_ref(),
            "upgrade conflict in {path}. Keep a copy of your edits and reconcile this file before retrying"
        );
        plan.plan(
            path,
            bytes,
            files.remove(path).context("missing upgrade asset")?,
        );
    }
    for path in previous
        .files
        .keys()
        .filter(|name| !next.files.contains_key(*name))
    {
        println!("= {path} (no longer managed, review manually)");
    }
    plan.plan(LOCK, Some(before), after);
    plan.apply(dry_run)
}
