//! Read the generated Tauri host as data. The CLI only edits a single local
//! main capability with direct, unscoped grants. Never run app code to infer it.
use crate::{changes::Changes, project};
use anyhow::{Context, Result, bail, ensure};
use serde_json::{Value, json};
use std::{
    collections::{BTreeMap, BTreeSet},
    fs,
    path::Path,
};
use syn::{Expr, Item, Pat, Stmt, Token, punctuated::Punctuated};

const MAIN: &str = "src-tauri/capabilities/main.json";
const SELECTION: &str = "app.security.capabilities";

#[derive(Clone, Copy, clap::ValueEnum)]
pub enum Capability {
    Documents,
    Clipboard,
    Dialog,
}

impl Capability {
    fn commands(self) -> [&'static str; 2] {
        match self {
            Self::Documents => ["ktpane_open_text", "ktpane_save_text_as"],
            Self::Clipboard => ["ktpane_read_text", "ktpane_write_text"],
            Self::Dialog => ["ktpane_message", "ktpane_confirm"],
        }
    }

    fn grants(self) -> [String; 2] {
        self.commands()
            .map(|c| format!("allow-{}", c.replace('_', "-")))
    }
}

fn commands() -> impl Iterator<Item = &'static str> {
    use Capability::*;
    std::iter::once("ktpane_set_title").chain(
        [Documents, Clipboard, Dialog]
            .into_iter()
            .flat_map(Capability::commands),
    )
}

fn permission(entry: &Value) -> Result<&str> {
    entry
        .as_str()
        .or_else(|| entry["identifier"].as_str())
        .context("expected a permission name or object with an identifier")
}

fn list(cap: &Value) -> Result<&[Value]> {
    cap["permissions"]
        .as_array()
        .map(Vec::as_slice)
        .context("expected capability permissions array")
}

fn check_main(cap: &Value) -> Result<()> {
    ensure!(
        cap["identifier"] == "main"
            && cap["windows"] == json!(["main"])
            && cap.get("remote").is_none()
            && cap.get("webviews").is_none()
            && cap.get("local").is_none_or(|v| v == true)
            && cap.get("platforms").is_none(),
        "KtPane requires an exclusively local main window capability on all desktop platforms"
    );
    let entries = list(cap)?;
    for entry in entries {
        let id = permission(entry)?;
        if let Some(name) = id.strip_prefix("allow-ktpane-") {
            ensure!(entry.is_string(), "conflicting scope for {id}");
            let deny = format!("deny-ktpane-{name}");
            ensure!(
                !entries.iter().any(|v| permission(v).ok() == Some(&deny)),
                "conflicting permission {deny}"
            );
        }
    }
    Ok(())
}

fn check_other(cap: &Value) -> Result<()> {
    let id = &cap["identifier"];
    ensure!(
        id.is_string() && id != "main",
        "{SELECTION} must reference main.json exactly once, found {id}"
    );
    for entry in list(cap)? {
        let perm = permission(entry)?;
        ensure!(
            !perm.starts_with("allow-ktpane-") && !perm.starts_with("deny-ktpane-"),
            "additional capability {id} declares {perm}. Review KtPane permissions manually"
        );
    }
    Ok(())
}

fn check_config(config: &Value, others: &BTreeMap<String, Value>) -> Result<()> {
    let app = &config["app"];
    ensure!(
        app["withGlobalTauri"] == true,
        "enable app.withGlobalTauri for the Kotlin SDK"
    );
    let Some([window]) = app["windows"].as_array().map(Vec::as_slice) else {
        bail!("KtPane requires one local main window at startup. Check app.windows");
    };
    ensure!(
        window.is_object()
            && window.get("label").is_none_or(|label| label == "main")
            && window.get("create").is_none_or(|create| create == true)
            && window.get("url").is_none_or(|url| url
                .as_str()
                .is_some_and(|url| !url.contains([':', '\\']) && !url.trim().starts_with("//"))),
        "KtPane requires one local main window at startup. Check app.windows"
    );
    ensure!(
        app.get("security").is_none_or(Value::is_object),
        "invalid app.security"
    );
    let selected = match app["security"].get("capabilities") {
        None => &[][..],
        Some(value) => value
            .as_array()
            .with_context(|| format!("expected {SELECTION} array"))?
            .as_slice(),
    };
    // Tauri includes every capability file for an absent or empty selection.
    if selected.is_empty() {
        for extra in others.values() {
            check_other(extra)?;
        }
        return Ok(());
    }
    ensure!(
        selected.iter().any(|entry| entry == "main"),
        "{SELECTION} excludes the main capability in main.json"
    );
    let mut seen = BTreeSet::new();
    for entry in selected {
        let id = entry
            .as_str()
            .or_else(|| entry["identifier"].as_str())
            .with_context(|| format!("invalid {SELECTION} entry"))?;
        ensure!(seen.insert(id), "duplicate {SELECTION} entry {id}");
        if entry == "main" {
            continue;
        }
        let cap = if entry.is_string() {
            others
                .get(id)
                .with_context(|| format!("{SELECTION} references missing {id}"))?
        } else {
            entry
        };
        check_other(cap)?;
    }
    Ok(())
}

// Tauri resolves references by identifier, not by the name of the JSON or
// TOML file. List and named-list files may contribute multiple capabilities.
fn collect(others: &mut BTreeMap<String, Value>, dir: &Path, main: &Path) -> Result<()> {
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let kind = entry.file_type()?;
        ensure!(
            !kind.is_symlink(),
            "unexpected symlink in {}",
            dir.display()
        );
        let path = entry.path();
        if kind.is_dir() {
            collect(others, &path, main)?;
            continue;
        }
        if path == main || dir.ends_with("schemas") {
            continue;
        }
        ensure!(
            kind.is_file(),
            "unexpected capability file {}",
            path.display()
        );
        let value: Value = match path.extension().and_then(|v| v.to_str()) {
            Some("json") => serde_json::from_slice(&fs::read(&path)?)?,
            Some("toml") => toml::from_str(&fs::read_to_string(&path)?)?,
            _ => continue,
        };
        let caps = value
            .as_array()
            .or_else(|| value["capabilities"].as_array())
            .map_or(std::slice::from_ref(&value), Vec::as_slice);
        for cap in caps {
            let id = cap["identifier"]
                .as_str()
                .with_context(|| format!("missing capability identifier in {}", path.display()))?;
            ensure!(
                id != "main" && others.insert(id.to_owned(), cap.clone()).is_none(),
                "duplicate capability {id}"
            );
        }
    }
    Ok(())
}

pub struct Host {
    pub config: Value,
    before: Vec<u8>,
    manifest: Value,
}

impl Host {
    pub fn read(root: &Path) -> Result<Self> {
        project::check_environment()?;
        let plan = Changes::new(root);
        let mut others = BTreeMap::new();
        // Read through Changes before traversing the directory to check all ancestors.
        let before = plan
            .read(MAIN)?
            .with_context(|| format!("missing {MAIN}"))?;
        collect(
            &mut others,
            &root.join("src-tauri/capabilities"),
            &root.join(MAIN),
        )?;
        let mut host = Self::inspect(before, &others, |path| {
            plan.read(path)?.with_context(|| format!("missing {path}"))
        })?;
        // A grant changes a shared file, so validate all desktop overlays.
        // Only the selected target determines the returned build settings.
        let target = std::env::consts::OS;
        let mut selected = None;
        for os in ["macos", "windows", "linux"] {
            if let Some(config) = project::platform_config(&plan, &host.config, os)? {
                check_config(&config, &others)
                    .with_context(|| format!("check src-tauri/tauri.{os}.conf.json"))?;
                if os == target {
                    selected = Some(config);
                }
            }
        }
        if let Some(config) = selected {
            host.config = config;
        }
        Ok(host)
    }

    fn inspect(
        before: Vec<u8>,
        others: &BTreeMap<String, Value>,
        read: impl Fn(&str) -> Result<Vec<u8>>,
    ) -> Result<Self> {
        let config = project::base_config(&read(project::TAURI_CONFIG)?)?;
        check_config(&config, others)?;
        let manifest =
            serde_json::from_slice(&before).context("invalid src-tauri/capabilities/main.json")?;
        check_main(&manifest)?;
        let declared = declared_commands(&main_body(&read("src-tauri/build.rs")?)?)
            .context("cannot verify src-tauri/build.rs AppManifest::commands")?;
        let registered = handlers(&main_body(&read("src-tauri/src/main.rs")?)?)
            .context("cannot verify src-tauri/src/main.rs invoke_handler registration")?;
        for name in commands() {
            ensure!(declared.contains(name), "build.rs does not declare {name}");
            ensure!(
                registered.contains(name),
                "main.rs does not register {name} in invoke_handler"
            );
        }
        Ok(Self {
            config,
            before,
            manifest,
        })
    }

    pub fn grant_count(&self) -> usize {
        self.manifest["permissions"]
            .as_array()
            .unwrap()
            .iter()
            .filter(|entry| {
                entry
                    .as_str()
                    .is_some_and(|id| id.starts_with("allow-ktpane-"))
            })
            .count()
    }

    // Custom permission sets may provide these grants indirectly. Report
    // uncertainty without rewriting the user's ACL or assuming it is effective.
    pub fn close_warnings(&self) -> Vec<String> {
        let entries = self.manifest["permissions"].as_array().unwrap();
        let has = |name: &str| entries.iter().any(|e| permission(e).ok() == Some(name));
        [
            "core:event:allow-listen",
            "core:event:allow-unlisten",
            "core:window:allow-destroy",
        ]
        .into_iter()
        .filter_map(|allow| {
            let deny = allow.replace(":allow-", ":deny-");
            if has(&deny) {
                Some(format!("Close protection: explicit {deny} in {MAIN}"))
            } else if !has(allow) {
                Some(format!(
                    "Close protection: {allow} not explicit in {MAIN}. Verify custom permissions."
                ))
            } else {
                None
            }
        })
        .collect()
    }

    fn grant(&mut self, capability: Capability) -> Result<Option<Vec<u8>>> {
        let entries = self.manifest["permissions"].as_array_mut().unwrap();
        let len = entries.len();
        for allow in capability.grants() {
            if !entries.iter().any(|p| p == &allow) {
                entries.push(json!(allow));
            }
        }
        if entries.len() == len {
            return Ok(None);
        }
        check_main(&self.manifest)?;
        Ok(Some(format!("{:#}\n", self.manifest).into_bytes()))
    }
}

pub const FONT_GRANTS: [&str; 2] = [
    "allow-ktpane-font-system-manifest",
    "allow-ktpane-font-system-face",
];

/// Additively grant the desktop font bridge permissions on an existing main capability.
/// Preserves user grants and formatting conventions used by `Host::grant`. Returns `None`
/// when both grants are already present. Invalid or non-local capabilities return `Err`.
pub fn merge_font_permissions(before: &[u8]) -> Result<Option<Vec<u8>>> {
    let mut manifest: Value =
        serde_json::from_slice(before).context("invalid src-tauri/capabilities/main.json")?;
    check_main(&manifest)?;
    let entries = list(&manifest)?;
    let has = |allow: &str| entries.iter().any(|e| permission(e).ok() == Some(allow));
    let missing: Vec<&str> = FONT_GRANTS
        .iter()
        .copied()
        .filter(|allow| !has(allow))
        .collect();
    if missing.is_empty() {
        return Ok(None);
    }
    let list = manifest["permissions"]
        .as_array_mut()
        .context("expected capability permissions array")?;
    for allow in missing {
        list.push(json!(allow));
    }
    check_main(&manifest)?;
    Ok(Some(format!("{:#}\n", manifest).into_bytes()))
}

pub fn check_template(files: &mut BTreeMap<String, Vec<u8>>, editor: bool) -> Result<()> {
    let read = |path: &str| {
        files
            .get(path)
            .cloned()
            .with_context(|| format!("missing template asset {path}"))
    };
    let mut host = Host::inspect(read(MAIN)?, &BTreeMap::new(), read)?;
    if editor {
        files.insert(
            MAIN.into(),
            host.grant(Capability::Documents)?
                .context("template unexpectedly has document access")?,
        );
    }
    Ok(())
}

pub fn enable(root: &Path, capability: Capability, dry_run: bool) -> Result<()> {
    let mut plan = Changes::new(root);
    ensure!(
        plan.read("ktpane.toml")?.is_some(),
        "missing ktpane.toml, run ktpane init first"
    );
    let mut host = Host::read(root)?;
    if let Some(after) = host.grant(capability)? {
        println!("Local main window: {}", capability.grants().join(", "));
        plan.plan(MAIN, Some(host.before), after);
    }
    plan.apply(dry_run)
}

// Only recognize the straightforward registration used by generated hosts.
// Looking for command names in the text would accept comments, string literals,
// and handler macros unrelated to the builder that actually runs.
fn main_body(bytes: &[u8]) -> Result<syn::Block> {
    let file = syn::parse_file(std::str::from_utf8(bytes)?).context("invalid Rust host source")?;
    let mut mains = file.items.into_iter().filter_map(|item| match item {
        Item::Fn(function) if function.sig.ident == "main" => Some(function),
        _ => None,
    });
    let main = mains.next().context("missing main function in Rust host")?;
    ensure!(
        mains.next().is_none(),
        "cannot verify conditional main functions"
    );
    Ok(*main.block)
}

fn method<'a>(mut expr: &'a Expr, name: &str) -> Option<&'a syn::ExprMethodCall> {
    while let Expr::MethodCall(call) = expr {
        if call.method == name {
            return Some(call);
        }
        expr = &call.receiver;
    }
    None
}

fn declared_commands(body: &syn::Block) -> Option<BTreeSet<String>> {
    let Stmt::Expr(expr, _) = body.stmts.last()? else {
        return None;
    };
    let mut expr = expr;
    while let Expr::MethodCall(call) = expr {
        expr = &call.receiver;
    }
    let Expr::Call(build) = expr else { return None };
    let Expr::Path(path) = &*build.func else {
        return None;
    };
    if path.path.segments.last()?.ident != "try_build" {
        return None;
    }
    let manifest = method(build.args.first()?, "app_manifest")?.args.first()?;
    let binding = if let Expr::Path(name) = manifest {
        let id = name.path.get_ident()?;
        body.stmts.iter().rev().find_map(|stmt| {
            if let Stmt::Local(local) = stmt
                && let Pat::Ident(pat) = &local.pat
                && pat.ident == *id
            {
                return Some(&*local.init.as_ref()?.expr);
            }
            None
        })?
    } else {
        manifest
    };
    let Expr::Reference(array) = method(binding, "commands")?.args.first()? else {
        return None;
    };
    let Expr::Array(commands) = &*array.expr else {
        return None;
    };
    commands
        .elems
        .iter()
        .map(|entry| {
            if let Expr::Lit(lit) = entry
                && let syn::Lit::Str(value) = &lit.lit
                && lit.attrs.is_empty()
            {
                return Some(value.value());
            }
            None
        })
        .collect()
}

fn handlers(body: &syn::Block) -> Result<BTreeSet<String>> {
    for stmt in &body.stmts {
        if let Stmt::Expr(expr, _) = stmt
            && let Some(run) = method(expr, "run")
            && let Some(handler) = method(&run.receiver, "invoke_handler")
            && let Some(Expr::Macro(call)) = handler.args.first()
            && call
                .mac
                .path
                .segments
                .last()
                .is_some_and(|s| s.ident == "generate_handler")
        {
            let paths = call
                .mac
                .parse_body_with(Punctuated::<syn::Path, Token![,]>::parse_terminated)?;
            return Ok(paths
                .iter()
                .map(|path| path.segments.last().unwrap().ident.to_string())
                .collect());
        }
    }
    bail!("expected tauri::generate_handler![...] on the running Tauri builder")
}
