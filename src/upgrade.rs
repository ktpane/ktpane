//! An upgrade is a three-way comparison: last generated version, local tree,
//! and the framework embedded in this CLI. Never infer ownership from a path.
use crate::{
    changes::Changes,
    fonts, project,
    scaffold::{App, Template},
};
use anyhow::{Context, Result, bail, ensure};
use semver::Version;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{collections::BTreeMap, path::Path};

const LOCK: &str = "ktpane.lock";
const VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
struct Lock {
    #[serde(default)]
    format: Option<u32>,
    #[serde(default)]
    snapshot: Option<String>,
    version: String,
    package: String,
    files: BTreeMap<String, String>,
}

pub(crate) fn fingerprint(data: &[u8]) -> String {
    let normalized;
    let data = if let Ok(text) = std::str::from_utf8(data) {
        normalized = text.replace("\r\n", "\n");
        normalized.as_bytes()
    } else {
        data
    };
    format!("{:x}", Sha256::digest(data))
}

// Only these managed files are parameterized by the package/module.
const RENDERED: [(&str, &str); 3] = [
    (
        "src-tauri/Cargo.toml",
        include_str!("../templates/base/src-tauri/Cargo.toml.in"),
    ),
    (
        "src-tauri/Cargo.lock",
        include_str!("../templates/base/src-tauri/Cargo.lock"),
    ),
    (
        "web-static/boot.mjs",
        include_str!("../templates/base/web-static/boot.mjs"),
    ),
];

// All releases through 1.2.0-alpha.2 used these inputs. Never reinterpret a
// previous manifest with the current host dependencies or boot loader.
const LEGACY_RENDERED: [(&str, &str); 3] = [
    (
        "src-tauri/Cargo.toml",
        include_str!("upgrade/legacy/Cargo.toml.in"),
    ),
    (
        "src-tauri/Cargo.lock",
        include_str!("upgrade/legacy/Cargo.lock.in"),
    ),
    (
        "web-static/boot.mjs",
        include_str!("upgrade/legacy/boot.mjs"),
    ),
];

const LEGACY: [(&str, &str); 10] = [
    ("0.1.0", include_str!("upgrade/ktpane-0.1.0.json")),
    (
        "1.0.0-original",
        include_str!("upgrade/ktpane-1.0.0-original.json"),
    ),
    (
        "1.0.0-expanded",
        include_str!("upgrade/ktpane-1.0.0-expanded.json"),
    ),
    (
        "1.1.0-alpha.1",
        include_str!("upgrade/ktpane-1.1.0-alpha.1.json"),
    ),
    (
        "1.1.0-beta.3",
        include_str!("upgrade/ktpane-1.1.0-beta.3.json"),
    ),
    ("1.1.0-rc.1", include_str!("upgrade/ktpane-1.1.0-rc.1.json")),
    (
        "1.2.0-alpha.1",
        include_str!("upgrade/ktpane-1.2.0-alpha.1.json"),
    ),
    (
        "1.2.0-alpha.2",
        include_str!("upgrade/ktpane-1.2.0-alpha.2.json"),
    ),
    (
        "1.2.0-alpha.3",
        include_str!("upgrade/ktpane-1.2.0-alpha.3.json"),
    ),
    (
        "1.2.0-alpha.4",
        include_str!("upgrade/ktpane-1.2.0-alpha.4.json"),
    ),
];

// Frozen manifests use webApp. Only font assets are module-relative.
fn resource_path(path: &str, from: &str, to: &str) -> String {
    match fonts::resource(path, from) {
        Some(file) => format!("{to}/composeResources/files/{file}"),
        None => path.to_owned(),
    }
}

fn render(text: &str, name: &str, module: &str) -> String {
    fingerprint(
        text.replace("__KTPANE_NAME__", name)
            .replace("__KTPANE_MODULE__", module)
            .as_bytes(),
    )
}

fn identify(
    previous: &Lock,
    next: &Lock,
    module: &str,
    mut version: Version,
) -> Result<Option<fonts::EntrySource>> {
    let current = Version::parse(VERSION)?;
    match version.cmp_precedence(&current) {
        std::cmp::Ordering::Greater => bail!("refusing a downgrade from {version} to {VERSION}"),
        std::cmp::Ordering::Equal => {
            ensure!(
                previous.format == next.format
                    && previous.snapshot == next.snapshot
                    && previous.files == next.files,
                "unknown same-version snapshot or lock format for {version}. No files written. Compare ktpane.lock with a fresh project from the original CLI and restore your backup"
            );
            return Ok(None);
        }
        std::cmp::Ordering::Less => (),
    }
    // CLI-only releases can share an exact frozen template. List each one
    // explicitly. An equal snapshot alone never authorizes another version.
    version.build = semver::BuildMetadata::EMPTY;
    let release = version.to_string();
    let baseline = match release.as_str() {
        "1.1.0-beta.1" | "1.1.0-beta.2" => "1.1.0-alpha.1",
        other => other,
    };
    for (label, fixture) in LEGACY {
        let mut known: Lock = serde_json::from_str(fixture)?;
        if baseline != known.version
            || previous.format != known.format
            || previous.snapshot != known.snapshot
        {
            continue;
        }
        for (path, text) in LEGACY_RENDERED {
            ensure!(
                known.files[path] == render(text, &known.package, "webApp"),
                "legacy template changed for {path}"
            );
            known
                .files
                .insert(path.into(), render(text, &previous.package, module));
        }
        if module != "webApp" {
            known.files = known
                .files
                .into_iter()
                .map(|(path, digest)| (resource_path(&path, "webApp", module), digest))
                .collect();
        }
        if previous.files == known.files {
            let label = if release == baseline { label } else { &release };
            println!(
                "Recognized framework  {label} ({} managed files)",
                known.files.len()
            );
            // The entry point belongs to the application. Only exact
            // templates from releases that used the old preload can migrate.
            return Ok(Some(match baseline {
                "1.1.0-alpha.1" => fonts::EntrySource::Serial,
                "1.1.0-beta.3" | "1.1.0-rc.1" | "1.2.0-alpha.1" => fonts::EntrySource::Parallel,
                "1.2.0-alpha.2" | "1.2.0-alpha.3" => fonts::EntrySource::User,
                "1.2.0-alpha.4" => fonts::EntrySource::Alpha4,
                _ => fonts::EntrySource::Legacy,
            }));
        }
    }
    bail!(
        "unknown framework snapshot for {version}. No files written. Compare ktpane.lock with a project from the original CLI or restore a known backup"
    )
}

pub fn record(files: &mut BTreeMap<String, Vec<u8>>, name: &str, module: &str) -> Result<()> {
    let mut tracked = BTreeMap::new();
    for (path, bytes) in files.iter() {
        if fonts::resource(path, module).is_some()
            || path.starts_with("licenses/ktpane/")
            || path.starts_with("ktpane-ui/")
            || path.starts_with("ktpane-sdk/")
            || path.starts_with("src-tauri/src/")
            || path.starts_with("src-tauri/tests/")
            || path.starts_with("web-static/fonts/")
            || matches!(
                path.as_str(),
                "src-tauri/build.rs"
                    | "src-tauri/Cargo.toml"
                    | "src-tauri/Cargo.lock"
                    | "web-static/ktpane.mjs"
                    | "web-static/compose-ime.mjs"
                    | "web-static/media.mjs"
                    | "web-static/boot.mjs"
            )
        {
            tracked.insert(path.clone(), fingerprint(bytes));
        }
    }
    // Hash the canonical template separately from each rendered project.
    // Only the actual managed paths are eligible for replacement.
    let mut canonical = BTreeMap::new();
    for (path, digest) in &tracked {
        let key = resource_path(path, module, "webApp");
        canonical.insert(key, digest.clone());
    }
    for (path, text) in RENDERED {
        canonical.insert(path.into(), fingerprint(text.as_bytes()));
    }
    canonical.insert(
        "webApp/src/Main.kt".into(),
        fingerprint(&files["webApp/src/Main.kt"]),
    );
    let state = Lock {
        format: Some(2),
        snapshot: Some(fingerprint(&serde_json::to_vec(&canonical)?)),
        version: VERSION.into(),
        package: name.into(),
        files: tracked,
    };
    let bytes = format!("{}\n", serde_json::to_string_pretty(&state)?).into_bytes();
    files.insert(LOCK.to_owned(), bytes);
    Ok(())
}

pub fn run(root: &Path, dry_run: bool) -> Result<()> {
    let (plan, _) = prepare(root)?;
    plan.apply(dry_run)
}

/// Doctor evaluates the same identities, rendered paths and local conflicts
/// as upgrade. Only the upgrade command can commit the resulting file plan.
/// Missing assets newly introduced by the upgrade are not broken installs.
pub fn inspect(root: &Path) -> Result<Vec<String>> {
    prepare(root).map(|(_, new_fonts)| new_fonts)
}

fn prepare(root: &Path) -> Result<(Changes<'_>, Vec<String>)> {
    let mut plan = Changes::new(root);
    let before = plan.read(LOCK)?.context(
        "missing ktpane.lock, cannot establish which framework files are safe to replace",
    )?;
    let mut previous: Lock = serde_json::from_slice(&before).context("invalid ktpane.lock")?;
    let module = project::web_module(root)?;
    let app = App::new(&previous.package, &module, Template::Minimal, None)?;
    let mut files = app.files()?;
    let after = files
        .remove(LOCK)
        .context("missing embedded framework manifest")?;
    let next: Lock = serde_json::from_slice(&after)?;
    let version = Version::parse(&previous.version).context("invalid version in ktpane.lock")?;
    println!("KtPane {version} → {VERSION}");
    let snapshot = match previous.snapshot.as_deref() {
        Some(value) if value.len() == 64 && value.bytes().all(|c| c.is_ascii_hexdigit()) => value,
        Some(_) => "invalid",
        None => "missing",
    };
    let target = next
        .snapshot
        .as_deref()
        .context("missing embedded framework snapshot")?;
    if snapshot == target {
        println!("Framework snapshot  {snapshot}");
    } else {
        println!("Framework snapshot  {snapshot} → {target}");
    }
    let migration = identify(&previous, &next, &module, version)?;
    let upgrading = migration.is_some();
    // Pre-alpha locks did not record any paths inside the application module.
    // Check the destination before adding resources to a named directory.
    let config = plan
        .read(&format!("{module}/module.yaml"))?
        .context("missing Web module")?;
    let yaml = plan.read("project.yaml")?.context("missing project.yaml")?;
    ensure!(
        project::lists_module(&serde_yaml_ng::from_slice(&yaml)?, &module)
            && serde_yaml_ng::from_slice::<serde_yaml_ng::Value>(&config)?["product"].as_str()
                == Some("wasm-js/app"),
        "expected a wasm-js/app module in {module} before migrating resources"
    );

    // 0.1 installed the same notice as the original 1.0, but did not
    // track it. Only adopt that exact, unmodified file as a merge base.
    let notice = "licenses/ktpane/NOTICE";
    if previous.format.is_none()
        && !previous.files.contains_key(notice)
        && plan.read(notice)?.is_some()
    {
        let first: Lock = serde_json::from_str(include_str!("upgrade/ktpane-1.0.0-original.json"))?;
        previous
            .files
            .insert(notice.into(), first.files[notice].clone());
    }
    fonts::plan_entry(
        &mut plan,
        &module,
        migration.unwrap_or(fonts::EntrySource::User),
    )?;
    // The template name isn't tracked. Suggest the opt-in API only where we
    // can see the old listener, without requiring a readable, stock App.kt.
    let entry = format!("{module}/src/App.kt");
    if upgrading && let Ok(Some(bytes)) = plan.read(&entry) {
        let text = String::from_utf8_lossy(&bytes);
        if text.contains("KtPane.window.onCloseRequested")
            && !text.contains("KtPane.window.watchCloseRequests")
        {
            println!(
                "Close protection  preserving {entry}. To warn when the close listener fails, compare KtPane.window.watchCloseRequests(onStatus = ...) in 'ktpane new editor-example --template editor' and keep your unsaved document handler."
            );
        }
    }
    let mut conflicts = Vec::new();
    let mut kept = 0;
    let mut new_fonts = Vec::new();
    let mut pending = 0;
    // Final local content of customized host files (absent means stock target).
    // main.json may only receive font grants when build.rs declares them.
    let stock_build_text = files
        .get("src-tauri/build.rs")
        .and_then(|b| std::str::from_utf8(b).ok())
        .unwrap_or("")
        .to_owned();
    let stock_main_text = files
        .get("src-tauri/src/main.rs")
        .and_then(|b| std::str::from_utf8(b).ok())
        .unwrap_or("")
        .to_owned();
    let mut final_host: BTreeMap<&str, Vec<u8>> = BTreeMap::new();
    for (path, target) in &next.files {
        let base = previous.files.get(path);
        let bytes = plan.read(path)?;
        let local = bytes.as_deref().map(fingerprint);
        let is_host_main = path.as_str() == "src-tauri/src/main.rs";
        let is_host_build = path.as_str() == "src-tauri/build.rs";
        if local.as_ref() == Some(target) {
            continue;
        }
        if base == Some(target) && local.is_some() {
            if is_host_main {
                final_host.insert("src-tauri/src/main.rs", bytes.clone().unwrap_or_default());
            } else if is_host_build {
                final_host.insert("src-tauri/build.rs", bytes.clone().unwrap_or_default());
            }
            println!("= {path} (kept local changes)");
            kept += 1;
            continue;
        }
        // Customized host entry/build scripts receive only the additive font
        // bridge registration so custom commands and local edits survive upgrade.
        if (is_host_main || is_host_build) && base != local.as_ref() && local.is_some() {
            let local_bytes = bytes.clone().unwrap_or_default();
            if let Ok(text) = std::str::from_utf8(&local_bytes) {
                let registered = if is_host_main {
                    fonts::host_main_rs_registered(text)
                } else {
                    fonts::host_build_rs_declared(text)
                };
                if registered {
                    println!("= {path} (font host registration already present)");
                    final_host.insert(
                        if is_host_main {
                            "src-tauri/src/main.rs"
                        } else {
                            "src-tauri/build.rs"
                        },
                        local_bytes,
                    );
                    continue;
                }
                let merged = if is_host_main {
                    fonts::merge_main_rs(text)
                } else {
                    fonts::merge_build_rs(text)
                };
                if let Some(merged) = merged {
                    println!("Fonts  merge font bridge registration into customized {path}");
                    let after = merged.into_bytes();
                    final_host.insert(
                        if is_host_main {
                            "src-tauri/src/main.rs"
                        } else {
                            "src-tauri/build.rs"
                        },
                        after.clone(),
                    );
                    plan.plan(path, Some(local_bytes), after);
                    pending += 1;
                    continue;
                }
                println!(
                    "Fonts  preserving custom {path} without matching registration anchors; bundled fonts remain active"
                );
                final_host.insert(
                    if is_host_main {
                        "src-tauri/src/main.rs"
                    } else {
                        "src-tauri/build.rs"
                    },
                    local_bytes,
                );
                continue;
            }
        }
        if base != local.as_ref()
            && !(local.is_none()
                && (fonts::resource(path, &module).is_some()
                    || path.starts_with("web-static/fonts/")))
        {
            conflicts.push(path.as_str());
            continue;
        }
        if base.is_none()
            && (fonts::resource(path, &module).is_some()
                || path.starts_with("web-static/fonts/"))
        {
            new_fonts.push(path.clone());
        }
        pending += 1;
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
    ensure!(
        conflicts.is_empty(),
        "upgrade conflict in {}. No files written. Keep copies of your edits and reconcile all listed paths before retrying",
        conflicts.join(", ")
    );
    // The main capability is application-owned and untracked. Only merge the two
    // font bridge grants additively when build.rs and main.rs both carry the bridge.
    let mut acl_pending = false;
    let effective = |key: &'static str, stock: &str| -> Option<String> {
        match final_host.get(key) {
            Some(bytes) => std::str::from_utf8(bytes).ok().map(str::to_owned),
            None => Some(stock.to_owned()),
        }
    };
    let build_ok = effective("src-tauri/build.rs", &stock_build_text)
        .is_some_and(|t| fonts::host_build_rs_declared(&t));
    let main_ok = effective("src-tauri/src/main.rs", &stock_main_text)
        .is_some_and(|t| fonts::host_main_rs_registered(&t));
    if let Some(before_acl) = plan.read("src-tauri/capabilities/main.json")? {
        match crate::capabilities::merge_font_permissions(&before_acl) {
            Ok(Some(after_acl)) if build_ok && main_ok => {
                plan.plan(
                    "src-tauri/capabilities/main.json",
                    Some(before_acl),
                    after_acl,
                );
                acl_pending = true;
            }
            Ok(Some(_)) => println!(
                "Fonts  keeping src-tauri/capabilities/main.json unchanged until font bridge handlers are registered in main.rs and build.rs"
            ),
            Ok(None) => {}
            Err(err) => println!(
                "Fonts  keeping custom src-tauri/capabilities/main.json ({err:#}); add font bridge permissions manually for system fonts"
            ),
        }
    }
    let status = if upgrading {
        "upgrade available"
    } else if pending > 0 || acl_pending {
        "repair available"
    } else {
        "current"
    };
    println!(
        "Framework  {status} ({} managed files in target, {pending} pending, {kept} local changes kept)",
        next.files.len()
    );
    // Keep the old lock until every other edit succeeds. A retry accepts
    // already-migrated files and resumes from this original baseline.
    if upgrading {
        plan.plan(LOCK, Some(before), after);
    }
    Ok((plan, new_fonts))
}
