//! Generate from the installed executable, without a checkout or the network.
use anyhow::{Context, Result, ensure};
use std::{fs, path::Path};

const FILES: &[(&str, &[u8])] = include!(concat!(env!("OUT_DIR"), "/files.rs"));

#[derive(Clone, Copy, clap::ValueEnum)]
pub enum Template {
    Minimal,
    Desktop,
    Editor,
    Showcase,
}

impl Template {
    fn prefix(self) -> &'static str {
        match self {
            Self::Minimal => "templates/minimal/",
            Self::Desktop => "templates/desktop/",
            Self::Editor => "templates/editor/",
            Self::Showcase => "templates/showcase/",
        }
    }
}

pub struct App<'a> {
    pub name: &'a str,
    pub module: &'a str,
    pub template: Template,
    pub id: String,
}

impl<'a> App<'a> {
    pub fn new(
        name: &'a str,
        module: &'a str,
        template: Template,
        id: Option<String>,
    ) -> Result<Self> {
        ensure!(
            name.len() <= 64
                && name.starts_with(|c: char| c.is_ascii_lowercase())
                && !name.ends_with('-')
                && name
                    .bytes()
                    .all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == b'-'),
            "use a project name like my-app (lowercase ASCII letters, digits and hyphens, 1-64 characters)"
        );
        ensure!(
            !matches!(
                name,
                "build" | "deps" | "examples" | "incremental" | "con" | "aux" | "prn" | "nul"
            ) && !(name.len() == 4
                && matches!(&name[..3], "com" | "lpt")
                && name.as_bytes()[3].is_ascii_digit()),
            "reserved project name {name}"
        );
        crate::project::validate_module(module)?;
        let id = id.unwrap_or_else(|| {
            if name.len() <= 63 {
                format!("dev.ktpane.{name}")
            } else {
                // A 64-character name needs more than one DNS label. Keep
                // both labels valid even when the split falls on a hyphen.
                format!("dev.ktpane.long.{}x.x{}", &name[..32], &name[32..])
            }
        });
        ensure!(
            id.len() <= 253
                && id.contains('.')
                && id.split('.').all(|part| {
                    part.len() <= 63
                        && part.starts_with(|c: char| c.is_ascii_alphabetic())
                        && !part.ends_with('-')
                        && part
                            .bytes()
                            .all(|ch| ch.is_ascii_alphanumeric() || ch == b'-')
                }),
            "invalid application identifier {id:?}, use a reverse domain like dev.example.myapp"
        );
        Ok(Self {
            name,
            module,
            template,
            id,
        })
    }

    fn render(&self, data: &[u8]) -> Vec<u8> {
        let Ok(text) = std::str::from_utf8(data) else {
            return data.to_vec();
        };
        text.replace("__KTPANE_NAME__", self.name)
            .replace("__KTPANE_TITLE__", self.name)
            .replace("__KTPANE_ID__", &self.id)
            .replace("__KTPANE_MODULE__", self.module)
            .into_bytes()
    }

    pub fn files(&self) -> Result<std::collections::BTreeMap<String, Vec<u8>>> {
        let mut files = std::collections::BTreeMap::new();
        for &(path, data) in FILES {
            let name = if let Some(name) = path.strip_prefix("runtime/web/") {
                format!("web-static/{name}")
            } else if let Some(name) = path
                .strip_prefix("templates/base/")
                .or_else(|| path.strip_prefix(self.template.prefix()))
                .or_else(|| path.strip_prefix("examples/ime-lab/"))
                .or_else(|| path.strip_prefix("kotlin/"))
            {
                match name {
                    "gitignore" | "gitattributes" => format!(".{name}"),
                    _ => name.to_owned(),
                }
            } else {
                continue;
            };
            let mut bytes = self.render(data);
            // A generated project may never go through a Git checkout.
            if name == "kotlin.bat" {
                bytes = std::str::from_utf8(&bytes)?
                    .replace("\r\n", "\n")
                    .replace('\n', "\r\n")
                    .into_bytes();
            }
            if name == CAPABILITIES && matches!(self.template, Template::Editor) {
                bytes = with_access(&bytes, Capability::Documents)?
                    .context("template unexpectedly has document access")?;
            }
            ensure!(
                files.insert(name.clone(), bytes).is_none(),
                "duplicate template asset: {name}"
            );
        }
        files.insert(
            "ktpane.toml".into(),
            format!("web_module = {:?}\n", self.module).into_bytes(),
        );
        files.insert(
            "licenses/ktpane/LICENSE".into(),
            include_bytes!("../LICENSE").to_vec(),
        );
        files.insert(
            "licenses/ktpane/NOTICE".into(),
            include_bytes!("../NOTICE").to_vec(),
        );
        for path in [
            "webApp/src/App.kt",
            "ktpane-sdk/module.yaml",
            "src-tauri/src/main.rs",
            "src-tauri/Cargo.lock",
        ] {
            ensure!(
                files.contains_key(path),
                "incomplete template, missing {path}"
            );
        }
        crate::upgrade::record(&mut files, self.name)?;
        Ok(files)
    }
}

pub fn create(path: &Path, template: Template, id: Option<String>) -> Result<()> {
    let name = path
        .file_name()
        .and_then(|s| s.to_str())
        .context("expected a project directory name")?;
    let app = App::new(name, "webApp", template, id)?;
    let files = app.files()?;
    let parent = path
        .parent()
        .filter(|p| !p.as_os_str().is_empty())
        .unwrap_or(Path::new("."));
    let exists = path.try_exists()?;
    if exists {
        ensure!(
            path.symlink_metadata()?.is_dir() && fs::read_dir(path)?.next().is_none(),
            "refusing to replace non-empty directory or symlink {}",
            path.display()
        );
    }
    fs::create_dir_all(parent)?;
    let staging = tempfile::Builder::new()
        .prefix(".ktpane-")
        .tempdir_in(parent)?;
    for (file, data) in files {
        let out = staging.path().join(file);
        fs::create_dir_all(out.parent().unwrap())?;
        fs::write(out, data)?;
    }
    make_executable(&staging.path().join("kotlin"))?;
    // Windows won't rename over an empty directory. Never recursively delete user data.
    if exists {
        fs::remove_dir(path)?;
    }
    if let Err(err) = fs::rename(staging.path(), path) {
        if exists {
            let _ = fs::create_dir(path);
        }
        return Err(err).with_context(|| format!("cannot create {}", path.display()));
    }
    println!(
        "Created {} ({})\n  cd {}\n  ktpane dev",
        path.display(),
        app.id,
        path.display()
    );
    Ok(())
}

pub fn make_executable(_path: &Path) -> Result<()> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        fs::set_permissions(_path, fs::Permissions::from_mode(0o755))?;
    }
    Ok(())
}

pub const CAPABILITIES: &str = "src-tauri/capabilities/main.json";

#[derive(Clone, Copy, clap::ValueEnum)]
pub enum Capability {
    Documents,
    Clipboard,
    Dialog,
}

impl Capability {
    fn permissions(self) -> [&'static str; 2] {
        match self {
            Self::Documents => ["allow-ktpane-open-text", "allow-ktpane-save-text-as"],
            Self::Clipboard => ["allow-ktpane-read-text", "allow-ktpane-write-text"],
            Self::Dialog => ["allow-ktpane-message", "allow-ktpane-confirm"],
        }
    }
}

fn with_access(data: &[u8], capability: Capability) -> Result<Option<Vec<u8>>> {
    use serde_json::{Value, json};
    let mut manifest: Value = serde_json::from_slice(data)?;
    ensure!(
        manifest["identifier"] == "main"
            && manifest["windows"] == json!(["main"])
            && manifest.get("remote").is_none()
            && manifest.get("webviews").is_none()
            && manifest.get("local") != Some(&Value::Bool(false)),
        "permissions require an exclusively local main window capability"
    );
    let list = manifest["permissions"]
        .as_array_mut()
        .context("expected permissions array")?;
    let mut changed = false;
    for name in capability.permissions() {
        let deny = name.replacen("allow-", "deny-", 1);
        ensure!(
            !list.iter().any(|p| p == &deny || p["identifier"] == deny),
            "conflicting permission {deny}"
        );
        if !list.iter().any(|permission| permission == name) {
            ensure!(
                !list.iter().any(|p| p["identifier"] == name),
                "conflicting scope for {name}"
            );
            list.push(json!(name));
            changed = true;
        }
    }
    Ok(changed.then(|| format!("{manifest:#}\n").into_bytes()))
}

pub fn runtime() -> impl Iterator<Item = (&'static str, &'static [u8])> {
    FILES
        .iter()
        .filter_map(|&(name, data)| name.strip_prefix("runtime/web/").map(|name| (name, data)))
}

pub fn enable(root: &Path, capability: Capability, dry_run: bool) -> Result<()> {
    let mut plan = crate::changes::Changes::new(root);
    ensure!(
        plan.read("ktpane.toml")?.is_some(),
        "missing ktpane.toml, run ktpane init first"
    );
    let before = plan
        .read(CAPABILITIES)?
        .context("missing KtPane main capability")?;
    let host = plan
        .read("src-tauri/build.rs")?
        .context("missing host manifest")?;
    let host = std::str::from_utf8(&host)?;
    for permission in capability.permissions() {
        let command = permission.trim_start_matches("allow-").replace('-', "_");
        ensure!(
            host.contains(&format!("\"{command}\"")),
            "host does not declare {command}, update the host template first"
        );
    }
    if let Some(after) = with_access(&before, capability)? {
        println!("Local main window: {}", capability.permissions().join(", "));
        plan.plan(CAPABILITIES, Some(before), after);
    }
    plan.apply(dry_run)
}
