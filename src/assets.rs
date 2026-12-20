use anyhow::{Context, Result, bail, ensure};
use std::{
    collections::HashMap,
    fs::{self, File},
    io::Read,
    path::Path,
    sync::Arc,
};

pub(crate) type Files = HashMap<String, Arc<[u8]>>;

// The served page and the last successful linker output share identical
// content, including the large Wasm binaries. Compare bytes only on rebuild,
// never while polling. This also catches same-size external replacements.
pub(crate) fn snapshot(path: &Path, previous: Option<&Files>) -> Result<Files> {
    fn read(dir: &Path, prefix: &str, files: &mut Files, previous: Option<&Files>) -> Result<()> {
        ensure!(
            dir.symlink_metadata()?.is_dir(),
            "expected web asset directory"
        );
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let kind = entry.file_type()?;
            let name = entry.file_name();
            let key = format!("{prefix}/{}", name.to_str().context("non-UTF-8 web asset")?);
            if kind.is_dir() {
                read(&entry.path(), &key, files, previous)?;
            } else {
                ensure!(kind.is_file(), "unexpected dev asset {key}");
                let data = fs::read(entry.path())?;
                let content = previous
                    .and_then(|files| files.get(&key))
                    .filter(|old| old.as_ref() == data.as_slice())
                    .cloned()
                    .unwrap_or_else(|| data.into());
                files.insert(key, content);
            }
        }
        Ok(())
    }

    let mut files = Files::new();
    read(path, "", &mut files, previous)?;
    Ok(files)
}

const REQUIRED: &[&str] = &[
    "index.html",
    "import-map-loader.js",
    "webApp.mjs",
    "webApp.wasm",
    "webApp.import-object.mjs",
    "webApp.js-builtins.mjs",
    "skiko.mjs",
    "skiko.wasm",
];

fn verify_paths(root: &Path) -> Result<()> {
    for dir in [
        "build",
        "build/ktpane",
        "build/ktpane/web",
        "build/ktpane/web.next",
        "build/ktpane/web.previous",
        "build/ktpane/build.lock",
        "build/ktpane/release-assets.json",
    ] {
        match root.join(dir).symlink_metadata() {
            Ok(meta) => {
                ensure!(!meta.is_symlink(), "cannot use a symlink for {dir}");
                if dir.ends_with(".json") || dir.ends_with(".lock") {
                    ensure!(meta.is_file(), "expected a regular file for {dir}");
                }
            }
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => (),
            Err(error) => return Err(error.into()),
        }
    }
    Ok(())
}

/// Restrict cleanup to trees owned by staging, never Cargo targets or Kotlin caches.
pub fn clean(root: &Path, dry_run: bool) -> Result<()> {
    verify_paths(root)?;
    if !root.join("build/ktpane").is_dir() {
        return Ok(());
    }
    let _guard = if dry_run { None } else { Some(lock(root)?) };
    for dir in [
        "build/ktpane/web",
        "build/ktpane/web.next",
        "build/ktpane/web.previous",
    ] {
        let path = root.join(dir);
        if path.is_dir() {
            println!(
                "{} {dir}",
                if dry_run { "Would remove" } else { "Removing" }
            );
            if !dry_run {
                fs::remove_dir_all(path)?;
            }
        }
    }
    let receipt = root.join("build/ktpane/release-assets.json");
    if receipt.is_file() {
        println!(
            "{} build/ktpane/release-assets.json",
            if dry_run { "Would remove" } else { "Removing" }
        );
        if !dry_run {
            fs::remove_file(receipt)?;
        }
    }
    Ok(())
}

/// Keep concurrent invocations from switching frontendDist while Tauri embeds it.
pub fn lock(root: &Path) -> Result<File> {
    verify_paths(root)?;
    let dir = root.join("build/ktpane");
    fs::create_dir_all(&dir)?;
    let file = File::options()
        .create(true)
        .truncate(false)
        .write(true)
        .open(dir.join("build.lock"))?;
    file.try_lock()
        .context("cannot lock build/ktpane, another ktpane command may be running")?;
    Ok(file)
}

pub fn publish_release(
    root: &Path,
    run_host: impl FnOnce(&dyn Fn() -> Result<()>) -> Result<()>,
) -> Result<()> {
    stage(root, true, None, run_host)
}

/// Prepare an entire generation before switching the path known to tauri.conf.json.
/// Keep the last good tree until the host consuming this generation also succeeds.
pub fn publish(root: &Path, run_host: impl FnOnce() -> Result<()>) -> Result<()> {
    stage(root, false, None, |_| run_host())
}

pub fn publish_debug(
    root: &Path,
    compiled: &Files,
    ready: impl FnOnce() -> Result<()>,
) -> Result<()> {
    stage(root, false, Some(compiled), |_| ready())
}

fn stage(
    root: &Path,
    release: bool,
    compiled: Option<&Files>,
    run_host: impl FnOnce(&dyn Fn() -> Result<()>) -> Result<()>,
) -> Result<()> {
    let variant = if release { "Release" } else { "Debug" };
    let module = crate::project::web_module(root)?;
    let source = root.join(format!(
        "build/tasks/_{module}_buildWasmJsAppWasmJs{variant}"
    ));
    let build = root.join("build/ktpane");
    let next = build.join("web.next");
    let web = build.join("web");
    let previous = build.join("web.previous");

    // An interrupted rename may leave the old generation under its backup name.
    if previous.try_exists()? {
        if web.try_exists()? {
            fs::remove_dir_all(&previous)?;
        } else {
            fs::rename(&previous, &web)?;
        }
    }
    if next.try_exists()? {
        fs::remove_dir_all(&next)?;
    }

    if let Some(compiled) = compiled {
        // Use the verified bytes, never re-read private compiler output
        // between checking a generation and publishing it.
        for (key, bytes) in compiled {
            let relative = Path::new(key.strip_prefix('/').context("invalid asset key")?);
            ensure!(
                relative
                    .components()
                    .all(|p| matches!(p, std::path::Component::Normal(_))),
                "invalid asset path"
            );
            if hidden(relative) {
                continue;
            }
            let dest = next.join(relative);
            fs::create_dir_all(dest.parent().context("invalid asset parent")?)?;
            fs::write(dest, bytes)?;
        }
    } else {
        copy_tree(&source, &next, None)?;
    }
    // Compiler products must exist independently of any overlay.
    validate_compiler(&next, &module)?;
    if release && root.join("ktpane.toml").is_file() {
        crate::fonts::verify_staged(root, &module, &next)?;
    }
    crate::examples::stage(root, &module, &next)?;
    for (name, bytes) in crate::scaffold::runtime() {
        fs::write(next.join(name), bytes)?;
    }
    let overlay = root.join("web-static");
    match overlay.symlink_metadata() {
        Ok(_) => copy_tree(&overlay, &next, Some(&overlay))?,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => (),
        Err(e) => return Err(e.into()),
    }
    for (name, _) in crate::scaffold::runtime() {
        required_file(&next, name)?;
    }
    prepare_entry(&next, &module)?;
    let receipt = if release {
        let expected = release_receipt(root, &module, &next)?;
        let mut file = tempfile::NamedTempFile::new_in(&build)?;
        serde_json::to_writer_pretty(&mut file, &expected)?;
        Some((expected, file))
    } else {
        None
    };

    let had_web = web.try_exists()?;
    if had_web {
        fs::rename(&web, &previous)?;
    }
    let result = fs::rename(&next, &web)
        .context("cannot activate staged frontend")
        .and_then(|_| {
            println!("Frontend  {}", web.display());
            let verify = || {
                if let Some((expected,_))=&receipt {
                    ensure!(*expected==release_receipt(root,&module,&web)?,
                        "staged assets changed while building the desktop app. Check build scripts and try again");
                }
                Ok(())
            };
            run_host(&verify)?;
            if let Some((_,receipt)) = receipt {
                let path = build.join("release-assets.json");
                receipt
                    .persist(&path)
                    .context("cannot publish release asset list")?;
                println!("Release assets  {}", path.display());
            }
            Ok(())
        });
    if let Err(error) = result {
        if web.try_exists()? {
            fs::rename(&web, &next)?;
        }
        if had_web {
            fs::rename(&previous, &web).context("restore build/ktpane/web.previous manually")?;
        }
        return Err(error);
    }
    if had_web {
        fs::remove_dir_all(&previous)?;
    }
    Ok(())
}

fn hidden(path: &Path) -> bool {
    path.iter().any(|name| {
        let name = name.to_string_lossy();
        name.starts_with('.') || name.ends_with('~')
    })
}

fn customizable(path: &Path) -> bool {
    path == Path::new("index.html")
        || path == Path::new("boot.mjs")
        || path.extension().is_some_and(|ext| ext == "css")
        || crate::scaffold::runtime().any(|(name, _)| path == Path::new(name))
}

fn copy_tree(from: &Path, to: &Path, overlay: Option<&Path>) -> Result<()> {
    ensure!(
        from.symlink_metadata()
            .with_context(|| format!("missing {}", from.display()))?
            .is_dir(),
        "expected an asset directory at {}",
        from.display()
    );
    fs::create_dir_all(to)?;
    for entry in fs::read_dir(from)? {
        let entry = entry?;
        if hidden(Path::new(&entry.file_name())) {
            continue;
        }
        let dest = to.join(entry.file_name());
        let ty = entry.file_type()?;
        if ty.is_dir() {
            copy_tree(&entry.path(), &dest, overlay)?;
        } else if ty.is_file() {
            if let Some(base) = overlay {
                let path = entry.path();
                let name = path.strip_prefix(base)?;
                ensure!(
                    !dest.try_exists()? || customizable(name),
                    "web-static/{} conflicts with Kotlin compiler output {}. Move or rename the static file",
                    name.display(),
                    name.display()
                );
            }
            fs::copy(entry.path(), &dest)
                .with_context(|| format!("cannot copy {}", entry.path().display()))?;
        } else {
            bail!(
                "unsupported asset (symlink or special file) {}",
                entry.path().display()
            );
        }
    }
    Ok(())
}

fn validate_compiler(dir: &Path, module: &str) -> Result<()> {
    for name in REQUIRED {
        if *name == "index.html" {
            continue;
        }
        let name = name.replacen("webApp", module, 1);
        let path = dir.join(&name);
        let metadata = path
            .metadata()
            .with_context(|| format!("missing asset {}", path.display()))?;
        ensure!(
            metadata.is_file() && metadata.len() > 0,
            "empty or invalid asset {}",
            path.display()
        );
        if name.ends_with(".wasm") {
            let mut header = [0; 8];
            File::open(&path)?
                .read_exact(&mut header)
                .with_context(|| format!("truncated {name}"))?;
            ensure!(
                &header == b"\0asm\x01\0\0\0",
                "invalid WebAssembly header in {name}"
            );
        }
    }
    Ok(())
}

// Hash the final bytes (including rewritten HTML), outside the served tree.
// Only a successful release updates this receipt. Dev edits never pay this cost.
fn release_receipt(root: &Path, module: &str, dir: &Path) -> Result<serde_json::Value> {
    use serde_json::json;
    use sha2::{Digest, Sha256};
    fn visit(
        root: &Path,
        dir: &Path,
        prefix: &str,
        files: &mut serde_json::Map<String, serde_json::Value>,
    ) -> Result<()> {
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let name = format!(
                "{prefix}{}",
                entry.file_name().to_str().context("non-UTF-8 asset")?
            );
            if entry.file_type()?.is_dir() {
                visit(root, &entry.path(), &format!("{name}/"), files)?;
                continue;
            }
            ensure!(
                entry.file_type()?.is_file(),
                "unexpected release file {name}"
            );
            let mut hasher = Sha256::new();
            let bytes = std::io::copy(&mut File::open(entry.path())?, &mut hasher)?;
            let source = if root.join("web-static").join(&name).is_file() {
                "web-static"
            } else if crate::scaffold::runtime().any(|(key, _)| key == name) {
                "runtime"
            } else if name == "ktpane-entry.css" {
                "entry"
            } else {
                "kotlin"
            };
            files.insert(
                name,
                json!({"bytes":bytes, "sha256":format!("{:x}",hasher.finalize()), "source":source}),
            );
        }
        Ok(())
    }
    let mut files = serde_json::Map::new();
    visit(root, dir, "", &mut files)?;
    Ok(
        json!({"version":env!("CARGO_PKG_VERSION"), "variant":"release", "module":module, "files":files}),
    )
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::tempdir;

    #[test]
    fn lock_is_exclusive_for_one_project() {
        let dir = tempdir().unwrap();
        let guard = lock(dir.path()).unwrap();
        assert!(lock(dir.path()).is_err());
        drop(guard);
        assert!(lock(dir.path()).is_ok());
    }

    #[test]
    fn rejects_missing_files_and_non_wasm_before_switching() {
        let dir = tempdir().unwrap();
        let root = dir.path();
        let _guard = lock(root).unwrap();
        let old = root.join("build/ktpane/web");
        fs::create_dir(&old).unwrap();
        fs::write(old.join("index.html"), "previous").unwrap();

        let source = root.join("build/tasks/_webApp_buildWasmJsAppWasmJsDebug");
        fs::create_dir_all(&source).unwrap();
        for file in REQUIRED {
            fs::write(source.join(file), "definitely-not-wasm").unwrap();
        }
        let no_host = || panic!("should never launch host");
        let error = publish(root, no_host).unwrap_err();
        assert!(error.to_string().contains("invalid WebAssembly header"));
        fs::remove_file(source.join("import-map-loader.js")).unwrap();
        let error = publish(root, no_host).unwrap_err();
        assert!(error.to_string().contains("import-map-loader.js"));
        assert_eq!(
            fs::read_to_string(old.join("index.html")).unwrap(),
            "previous"
        );
    }

    #[cfg(unix)]
    #[test]
    fn staging_does_not_follow_links() {
        let dir = tempdir().unwrap();
        let source = dir.path().join("web-static");
        fs::create_dir(&source).unwrap();
        std::os::unix::fs::symlink(dir.path(), source.join("link")).unwrap();
        let dest = dir.path().join("staged");
        assert!(copy_tree(&source, &dest, None).is_err());
        assert!(!dest.join("link").exists());
    }
}

#[cfg(test)]
mod entrypoint_tests {
    use super::*;
    #[test]
    fn stages_toolchain_css_externally_without_overwriting_project_assets() {
        let temp = tempfile::tempdir().unwrap();
        let dir = temp.path();
        let html = r#"<head><style>body {margin:0}</style><script src="import-map-loader.js"></script></head>"#;
        fs::write(dir.join("index.html"), html).unwrap();
        fs::write(
            dir.join("import-map-loader.js"),
            r#"script.textContent = JSON.stringify({"imports":{}});"#,
        )
        .unwrap();
        let css = dir.join("ktpane-entry.css");
        fs::write(&css, "custom").unwrap();
        assert!(prepare_entry(dir, "client").is_err());
        assert_eq!(fs::read_to_string(&css).unwrap(), "custom");
        assert_eq!(fs::read_to_string(dir.join("index.html")).unwrap(), html);
        fs::remove_file(&css).unwrap();
        prepare_entry(dir, "client").unwrap();
        let entry = fs::read_to_string(dir.join("index.html")).unwrap();
        assert!(entry.contains(r#"<link rel="stylesheet" href="ktpane-entry.css">"#));
        assert!(!entry.contains("<style>"));
        assert_eq!(fs::read_to_string(css).unwrap(), "body {margin:0}");
    }

    #[test]
    fn converts_kotlin_loader_to_static_importmap_for_the_configured_module() {
        let temp = tempfile::tempdir().unwrap();
        let dir = temp.path();
        fs::write(dir.join("index.html"),r#"<body><script src="import-map-loader.js"></script><script src="client.mjs" type="module"></script></body>"#).unwrap();
        fs::write(dir.join("import-map-loader.js"),r#"script.textContent = JSON.stringify({"imports":{"mod":"./vendors/mod.js"}});document.currentScript.after(script);"#).unwrap();
        fs::write(dir.join("boot.mjs"), "// boot").unwrap();
        assert!(
            prepare_entry(dir, "client")
                .unwrap_err()
                .to_string()
                .contains("vendors/mod.js")
        );
        fs::create_dir(dir.join("vendors")).unwrap();
        fs::write(dir.join("vendors/mod.js"), "// dependency").unwrap();
        prepare_entry(dir, "client").unwrap();
        let result = fs::read_to_string(dir.join("index.html")).unwrap();
        assert!(result.contains(
            r#"<script type="importmap">{"imports":{"mod":"./vendors/mod.js"}}</script>"#
        ));
        assert!(result.contains("boot.mjs") && !result.contains("client.mjs"));
    }
}

fn required_file(dir: &Path, name: &str) -> Result<()> {
    let path = dir.join(name);
    ensure!(
        path.metadata().is_ok_and(|m| m.is_file() && m.len() > 0),
        "missing or empty required asset {}",
        path.display()
    );
    Ok(())
}

/// Inline the toolchain's import map so that Tauri can hash it for its CSP.
/// Parse the generated JSON, never evaluate a project's loader in the CLI.
fn prepare_entry(dir: &Path, module: &str) -> Result<()> {
    const LOADER: &str = r#"<script src="import-map-loader.js"></script>"#;
    let path = dir.join("index.html");
    let html =
        fs::read_to_string(&path).with_context(|| format!("missing asset {}", path.display()))?;
    ensure!(!html.trim().is_empty(), "empty index.html");
    for (tag, name) in [
        (r#"src="boot.mjs""#, "boot.mjs"),
        (r#"href="ktpane.css""#, "ktpane.css"),
    ] {
        if html.contains(tag) {
            required_file(dir, name)?;
        }
    }
    let Some(head_end) = html.find(LOADER) else {
        return Ok(());
    };
    let source = fs::read_to_string(dir.join("import-map-loader.js"))?;
    let (_, json) = source
        .split_once("JSON.stringify(")
        .context("unrecognized import-map-loader.js, verify Kotlin Toolchain version")?;
    let mut stream = serde_json::Deserializer::from_str(json).into_iter::<serde_json::Value>();
    let map = stream.next().context("missing Kotlin import map")??;
    ensure!(
        json[stream.byte_offset()..].trim_start().starts_with(");"),
        "unexpected data after Kotlin import map"
    );
    ensure!(map["imports"].is_object(), "import map has no imports");
    for url in map["imports"]
        .as_object()
        .unwrap()
        .values()
        .filter_map(|v| v.as_str())
    {
        if let Some(asset) = url.strip_prefix("./") {
            ensure!(
                Path::new(asset)
                    .components()
                    .all(|c| matches!(c, std::path::Component::Normal(_))),
                "unexpected import map path {url}"
            );
            required_file(dir, asset)?;
        }
    }
    let safe_json = map.to_string().replace('<', "\\u003c");
    let mut entry = html.replacen(
        LOADER,
        &format!(r#"<script type="importmap">{safe_json}</script>"#),
        1,
    );
    // The Kotlin Toolchain and early KtPane templates put one stylesheet
    // before the loader. An inline <style> makes Tauri add a CSP nonce,
    // which blocks Compose's own Shadow DOM stylesheet in packaged apps.
    if let Some(start) = entry[..head_end].find("<style>") {
        let end = entry[start..head_end]
            .find("</style>")
            .context("unclosed entry stylesheet, use a separate CSS file")?
            + start;
        ensure!(
            !entry[end..head_end].contains("<style>"),
            "move multiple inline stylesheets in index.html to separate CSS files"
        );
        let path = dir.join("ktpane-entry.css");
        ensure!(
            !path.try_exists()?,
            "ktpane-entry.css already exists, move the inline stylesheet to a separate file"
        );
        fs::write(path, &entry[start + "<style>".len()..end])?;
        entry.replace_range(
            start..end + "</style>".len(),
            r#"<link rel="stylesheet" href="ktpane-entry.css">"#,
        );
    }
    if dir.join("boot.mjs").is_file() {
        required_file(dir, "boot.mjs")?;
        entry = entry.replacen(&format!(r#"src="{module}.mjs""#), r#"src="boot.mjs""#, 1);
    }
    fs::write(path, entry)?;
    Ok(())
}

#[cfg(test)]
mod ownership_tests {
    use super::*;
    use sha2::{Digest, Sha256};
    #[test]
    fn release_owns_compiler_files_preserves_customizations_and_rolls_back() -> Result<()> {
        let tmp = tempfile::tempdir()?;
        let root = tmp.path();
        let _lock = lock(root)?;
        let kt = root.join("build/tasks/_webApp_buildWasmJsAppWasmJsRelease");
        let overlay = root.join("web-static");
        let web = root.join("build/ktpane/web");
        let manifest = root.join("build/ktpane/release-assets.json");
        for dir in [&kt, &overlay] {
            fs::create_dir_all(dir.join("vendors"))?;
            fs::create_dir_all(dir.join(".hidden"))?;
            fs::write(dir.join(".hidden/draft"), "not part of the app")?;
            fs::write(dir.join("vendors/.DS_Store"), "temporary")?;
        }
        for name in REQUIRED {
            fs::write(
                kt.join(name),
                if name.ends_with(".wasm") {
                    b"\0asm\x01\0\0\0".as_slice()
                } else {
                    b"generated"
                },
            )?;
        }
        fs::write(kt.join("vendors/lib.js"), "dependency")?;
        fs::write(kt.join("style.css"), "base")?;
        fs::write(overlay.join("style.css"), "custom")?;
        fs::write(overlay.join("ktpane.mjs"), "custom-runtime")?;
        fs::write(overlay.join("index.html"), "custom-entry")?;
        publish_release(root, |verify| verify())?;
        let receipt = fs::read(&manifest)?;
        let data: serde_json::Value = serde_json::from_slice(&receipt)?;
        let files = &data["files"];
        for (name, src) in [
            ("ktpane.mjs", "web-static"),
            ("style.css", "web-static"),
            ("index.html", "web-static"),
            ("compose-ime.mjs", "runtime"),
            ("webApp.wasm", "kotlin"),
            ("vendors/lib.js", "kotlin"),
        ] {
            assert_eq!(files[name]["source"], src);
            assert_eq!(
                files[name]["sha256"],
                format!("{:x}", Sha256::digest(fs::read(web.join(name))?))
            );
        }
        assert!(!web.join(".hidden").exists() && !web.join("vendors/.DS_Store").exists());
        assert_eq!(fs::read_to_string(web.join("style.css"))?, "custom");
        let no_host = || panic!("must reject before Cargo");
        for name in [
            "webApp.wasm",
            "webApp.mjs",
            "skiko.mjs",
            "webApp.import-object.mjs",
            "vendors/lib.js",
        ] {
            fs::write(overlay.join(name), b"\0asm\x01\0\0\0old")?;
            let msg = publish_release(root, |_| no_host())
                .unwrap_err()
                .to_string();
            assert!(
                msg.contains(name) && msg.contains("web-static") && msg.contains("Kotlin"),
                "{msg}"
            );
            fs::remove_file(overlay.join(name))?;
        }
        fs::write(
            overlay.join("index.html"),
            r#"<script src="boot.mjs"></script>"#,
        )?;
        assert!(
            publish_release(root, |_| no_host())
                .unwrap_err()
                .to_string()
                .contains("boot.mjs")
        );
        fs::write(overlay.join("index.html"), "changed")?;
        let result = publish_release(root, |verify| {
            fs::write(web.join("index.html"), "from build hook")?;
            verify()
        });
        assert!(
            result
                .unwrap_err()
                .to_string()
                .contains("staged assets changed")
        );
        assert!(publish_release(root, |_| bail!("packager failed")).is_err());
        assert_eq!(fs::read_to_string(web.join("index.html"))?, "custom-entry");
        assert_eq!(fs::read(&manifest)?, receipt);
        fs::remove_file(kt.join("webApp.wasm"))?;
        fs::write(overlay.join("webApp.wasm"), b"\0asm\x01\0\0\0old")?;
        assert!(
            publish_release(root, |_| no_host())
                .unwrap_err()
                .to_string()
                .contains("missing asset")
        );
        Ok(())
    }
}
