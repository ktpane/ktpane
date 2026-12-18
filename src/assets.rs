use anyhow::{Context, Result, bail, ensure};
use std::{
    fs::{self, File},
    io::Read,
    path::Path,
};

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
    ] {
        match root.join(dir).symlink_metadata() {
            Ok(meta) => ensure!(!meta.is_symlink(), "cannot use a symlink for {dir}"),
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

/// Prepare an entire generation before switching the path known to tauri.conf.json.
/// Keep the last good tree until the host consuming this generation also succeeds.
pub fn publish(root: &Path, release: bool, run_host: impl FnOnce() -> Result<()>) -> Result<()> {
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

    copy_tree(&source, &next)?;
    for (name, bytes) in crate::scaffold::runtime() {
        fs::write(next.join(name), bytes)?;
    }
    let overlay = root.join("web-static");
    if overlay.try_exists()? {
        copy_tree(&overlay, &next)?;
    }
    validate(&next, &module)?;
    prepare_entry(&next, &module)?;

    let had_web = web.try_exists()?;
    if had_web {
        fs::rename(&web, &previous)?;
    }
    let result = fs::rename(&next, &web)
        .context("cannot activate staged frontend")
        .and_then(|_| {
            println!("Frontend  {}", web.display());
            run_host()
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

fn copy_tree(from: &Path, to: &Path) -> Result<()> {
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
        let dest = to.join(entry.file_name());
        let ty = entry.file_type()?;
        if ty.is_dir() {
            copy_tree(&entry.path(), &dest)?;
        } else if ty.is_file() {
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

fn validate(dir: &Path, module: &str) -> Result<()> {
    for name in REQUIRED {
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
        let error = publish(root, false, no_host).unwrap_err();
        assert!(error.to_string().contains("invalid WebAssembly header"));
        fs::remove_file(source.join("import-map-loader.js")).unwrap();
        let error = publish(root, false, no_host).unwrap_err();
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
        assert!(copy_tree(&source, &dest).is_err());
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
        prepare_entry(dir, "client").unwrap();
        let result = fs::read_to_string(dir.join("index.html")).unwrap();
        assert!(result.contains(
            r#"<script type="importmap">{"imports":{"mod":"./vendors/mod.js"}}</script>"#
        ));
        assert!(result.contains("boot.mjs") && !result.contains("client.mjs"));
    }
}

/// Inline the toolchain's import map so that Tauri can hash it for its CSP.
/// Parse the generated JSON, never evaluate a project's loader in the CLI.
fn prepare_entry(dir: &Path, module: &str) -> Result<()> {
    const LOADER: &str = r#"<script src="import-map-loader.js"></script>"#;
    let path = dir.join("index.html");
    let html = fs::read_to_string(&path)?;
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
        entry = entry.replacen(&format!(r#"src="{module}.mjs""#), r#"src="boot.mjs""#, 1);
    }
    fs::write(path, entry)?;
    Ok(())
}
