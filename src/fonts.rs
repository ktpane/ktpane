//! Fonts and their redistribution notices travel together. The application
//! owns Main.kt: only exact historical template entries are migratable.
use crate::{changes::Changes, upgrade::fingerprint};
use anyhow::Result;
use std::path::Path;

const ENTRY: &[u8] = include_bytes!("../templates/base/webApp/src/Main.kt");
const ORIGINAL: &str = "aa951e4627505235e5a745afb40b6603749a8eee3571ff70218df0ab0411050d";
const EXPANDED: &str = "a7ca6fcded71a394af9a1aa4d009686c395be39f25be74cf2643aaa79f4cf793";
// Unchanged across alpha.1, beta.1 and beta.2. A project may customize
// Main.kt independently of the 59 files managed by its manifest.
const SERIAL_ENTRY: &str = "a23936c540430e29b2a7f2c55fbd406aeefc0c252fde05a8a3d5eb2d6dba45f3";
// Three-font parallel preload used by 1.1.0-beta.3 through 1.2.0-alpha.1.
const PARALLEL_ENTRY: &str = "e24b34333d377177c56381fd54362c1b7f59b2255f6afbb6ab85390a6260ca60";
// Four-font preload from 1.2.0-alpha.4 (verified against its frozen lock snapshot).
pub const ALPHA4_ENTRY: &str =
    "2cac85dd7ca0e1bb82d8e8cb6c7e64612dff501c8c854907e458e5c340c83a65";
const FILES: &[&str] = &[
    "noto-sc.woff2",
    "OFL.txt",
    "noto-emoji.woff2",
    "OFL-emoji.txt",
    "noto-symbols.woff2",
    "OFL-symbols.txt",
    "noto-devanagari.woff2",
    "OFL-devanagari.txt",
];

pub fn resource<'a>(path: &'a str, module: &str) -> Option<&'a str> {
    let name = path
        .strip_prefix(module)?
        .strip_prefix("/composeResources/files/")?;
    FILES.contains(&name).then_some(name)
}

pub enum EntrySource {
    User,
    Legacy,
    Serial,
    Parallel,
    Alpha4,
}

pub fn plan_entry(plan: &mut Changes<'_>, module: &str, source: EntrySource) -> Result<()> {
    let path = format!("{module}/src/Main.kt");
    let before = plan.read(&path)?;
    let digest = before.as_deref().map(fingerprint);
    if digest.as_deref() == Some(&fingerprint(ENTRY)) {
        return Ok(());
    }
    let migratable = match source {
        EntrySource::User => false,
        EntrySource::Legacy => matches!(digest.as_deref(), Some(ORIGINAL | EXPANDED)),
        EntrySource::Serial => digest.as_deref() == Some(SERIAL_ENTRY),
        EntrySource::Parallel => digest.as_deref() == Some(PARALLEL_ENTRY),
        EntrySource::Alpha4 => digest.as_deref() == Some(ALPHA4_ENTRY),
    };
    if module == "webApp" && migratable {
        println!(
            "Fonts  migrate unchanged template entry {path} (offline SC, emoji, symbols and Devanagari, bounded preload)"
        );
        let mut entry = ENTRY.to_vec();
        if before
            .as_ref()
            .is_some_and(|b| b.windows(2).any(|p| p == b"\r\n"))
        {
            entry = std::str::from_utf8(ENTRY)?
                .replace("\r\n", "\n")
                .replace('\n', "\r\n")
                .into_bytes();
        }
        plan.plan(&path, before, entry);
    } else {
        println!(
            "Fonts  custom entry preserved. To enable local fallbacks, compare {path} with webApp/src/Main.kt from 'ktpane new font-example'. Use your module's generated Res and preload emoji, symbols and Devanagari before App()."
        );
    }
    Ok(())
}

pub fn host_main_rs_registered(text: &str) -> bool {
    text.contains("mod fonts;")
        && text.contains("fonts::ktpane_font_system_manifest")
        && text.contains("fonts::ktpane_font_system_face")
}

/// Idempotently add `mod fonts;` and the two font handlers to a customized main.rs.
/// Returns `None` when already registered or when safe unique anchors are absent.
pub fn merge_main_rs(text: &str) -> Option<String> {
    if host_main_rs_registered(text) || syn::parse_file(text).is_err() {
        return None;
    }
    let mut out = text.to_owned();
    if !out.contains("mod fonts;") {
        if out.matches("mod documents;").count() == 1 {
            out = out.replacen("mod documents;", "mod documents;\nmod fonts;", 1);
        } else if out.matches("\nuse ").count() >= 1 {
            out = out.replacen("\nuse ", "\nmod fonts;\nuse ", 1);
        } else {
            return None;
        }
    }
    if !out.contains("fonts::ktpane_font_system_manifest")
        || !out.contains("fonts::ktpane_font_system_face")
    {
        let needle = "tauri::generate_handler![";
        if out.matches(needle).count() != 1 {
            return None;
        }
        let open = out.find(needle)? + needle.len();
        let close = open + out[open..].find(']')?;
        let body = &out[open..close];
        if body.contains('[') || body.contains(';') {
            return None;
        }
        let mut insert = String::new();
        if !body.contains("fonts::ktpane_font_system_manifest") {
            insert.push_str("\n            fonts::ktpane_font_system_manifest,");
        }
        if !body.contains("fonts::ktpane_font_system_face") {
            insert.push_str("\n            fonts::ktpane_font_system_face,");
        }
        out.insert_str(open, &insert);
    }
    (out != text).then_some(out)
}

pub fn host_build_rs_declared(text: &str) -> bool {
    text.contains("\"ktpane_font_system_manifest\"") && text.contains("\"ktpane_font_system_face\"")
}

/// Idempotently add the two font command names to `AppManifest::commands(&[...])`.
pub fn merge_build_rs(text: &str) -> Option<String> {
    if host_build_rs_declared(text) || syn::parse_file(text).is_err() {
        return None;
    }
    let needle = "commands(&[";
    if text.matches(needle).count() != 1 {
        return None;
    }
    let open = text.find(needle)? + needle.len();
    let close = open + text[open..].find(']')?;
    let body = &text[open..close];
    if body.contains(';') {
        return None;
    }
    let mut insert = String::new();
    if !body.contains("\"ktpane_font_system_manifest\"") {
        insert.push_str("\n        \"ktpane_font_system_manifest\",");
    }
    if !body.contains("\"ktpane_font_system_face\"") {
        insert.push_str("\n        \"ktpane_font_system_face\",");
    }
    let mut out = text.to_owned();
    out.insert_str(open, &insert);
    (out != text).then_some(out)
}

fn simple_file_name(value: &str) -> bool {
    !value.is_empty()
        && !value.contains('/')
        && !value.contains('\\')
        && value != "."
        && value != ".."
        && !value.contains("..")
}

// The original notice is required whenever the original font is shipped.
// A user-provided pair is reported for manual review by doctor.
fn requires_template_notice(plan: &Changes<'_>, module: &str, name: &str) -> Result<bool> {
    let font = match name {
        "OFL.txt" => "noto-sc.woff2",
        "OFL-emoji.txt" => "noto-emoji.woff2",
        "OFL-symbols.txt" => "noto-symbols.woff2",
        "OFL-devanagari.txt" => "noto-devanagari.woff2",
        _ => return Ok(false),
    };
    let path = format!("{module}/composeResources/files/{font}");
    Ok(plan.read(&path)?.as_deref() == Some(crate::scaffold::font(font)?))
}

/// Inspect the files without executing the Kotlin wrapper or inferring what a
/// custom font resolver actually renders.
pub fn inspect(
    root: &Path,
    module: &str,
    new_fonts: &[String],
    mut issue: impl FnMut(bool, String),
) -> Result<()> {
    let plan = Changes::new(root);
    let entry = plan.read(&format!("{module}/src/Main.kt"))?;
    let digest = entry.as_deref().map(fingerprint);
    let template = digest.as_deref() == Some(&fingerprint(ENTRY));
    let legacy = matches!(
        digest.as_deref(),
        Some(ORIGINAL | EXPANDED | SERIAL_ENTRY | PARALLEL_ENTRY | ALPHA4_ENTRY)
    );
    for name in FILES {
        let path = format!("{module}/composeResources/files/{name}");
        let kind = if name.starts_with("OFL") {
            "font license"
        } else {
            "font"
        };
        let Some(bytes) = plan.read(&path)? else {
            if new_fonts.contains(&path) && !requires_template_notice(&plan, module, name)? {
                println!("Fonts  upgrade adds {kind} {path}");
            } else {
                issue(
                    true,
                    format!("missing {kind} {path}. Check ktpane upgrade --dry-run"),
                );
            }
            continue;
        };
        let expected = crate::scaffold::font(name)?;
        if fingerprint(&bytes) != fingerprint(expected) {
            issue(
                bytes.is_empty() || requires_template_notice(&plan, module, name)?,
                format!("custom or damaged {kind} {path}. Verify its contents and license"),
            );
        }
    }
    if template {
        println!("Fonts  offline template preload (SC, emoji, symbols, Devanagari)");
    } else if legacy {
        issue(
            false,
            "legacy font preload. Check ktpane upgrade --dry-run".into(),
        );
    } else {
        let text = entry
            .as_deref()
            .and_then(|b| std::str::from_utf8(b).ok())
            .unwrap_or("");
        let message = if text.contains("FontFamily")
            || text.contains("preload(")
            || text.contains("PaneTheme")
        {
            "custom font setup, verify offline glyph coverage manually"
        } else {
            "no template font preload detected. Check your custom entry point"
        };
        issue(false, format!("{module}: {message}"));
    }
    inspect_packs(&plan, new_fonts, &mut issue)?;
    inspect_host_bridge(&plan, &mut issue);
    Ok(())
}

fn inspect_packs(
    plan: &Changes<'_>,
    new_fonts: &[String],
    issue: &mut impl FnMut(bool, String),
) -> Result<()> {
    let packs_added_by_upgrade = new_fonts
        .iter()
        .any(|p| p.starts_with("web-static/fonts/"));
    let Some(catalog) = plan.read("web-static/fonts/catalog.json")? else {
        if packs_added_by_upgrade {
            println!("Fonts  upgrade adds web-static/fonts/ script pack catalog and local font files");
        } else {
            issue(
                true,
                "missing font pack catalog web-static/fonts/catalog.json. Check ktpane upgrade --dry-run"
                    .into(),
            );
        }
        return Ok(());
    };
    let parsed: serde_json::Value = match serde_json::from_slice(&catalog) {
        Ok(value) => value,
        Err(err) => {
            issue(
                true,
                format!("invalid font pack catalog web-static/fonts/catalog.json: {err}"),
            );
            return Ok(());
        }
    };
    let Some(packs) = parsed["packs"].as_array() else {
        issue(
            true,
            "font pack catalog web-static/fonts/catalog.json has no packs array".into(),
        );
        return Ok(());
    };
    let mut added_missing = 0usize;
    for pack in packs {
        let id = pack["id"].as_str().unwrap_or("");
        let file = pack["file"].as_str().unwrap_or("");
        if !simple_file_name(id) || !simple_file_name(file) {
            issue(
                true,
                format!("font pack entry in catalog.json has invalid id or file: {id:?} {file:?}"),
            );
            continue;
        }
        for (path, kind) in [
            (format!("web-static/fonts/{file}"), "font pack"),
            (
                format!("web-static/fonts/licenses/{id}-OFL.txt"),
                "font pack license",
            ),
        ] {
            match plan.read(&path)? {
                None => {
                    if new_fonts.contains(&path) {
                        added_missing += 1;
                    } else {
                        issue(
                            true,
                            format!("missing {kind} {path}. Check ktpane upgrade --dry-run"),
                        );
                    }
                }
                Some(bytes) if bytes.is_empty() => {
                    issue(true, format!("empty {kind} {path}"));
                }
                Some(_) => {}
            }
        }
    }
    if added_missing > 0 {
        println!("Fonts  upgrade adds {added_missing} missing font pack files under web-static/fonts/");
    }
    Ok(())
}

fn inspect_host_bridge(plan: &Changes<'_>, issue: &mut impl FnMut(bool, String)) {
    if let Some(acl) = plan
        .read("src-tauri/capabilities/main.json")
        .ok()
        .flatten()
        .and_then(|b| String::from_utf8(b).ok())
        && !crate::capabilities::FONT_GRANTS
            .iter()
            .all(|grant| acl.contains(&format!("\"{grant}\"")))
    {
        issue(
            false,
            "desktop font bridge permissions are not granted in src-tauri/capabilities/main.json; system fonts fall back to bundled fonts. Check ktpane upgrade --dry-run".into(),
        );
    }
    let build_declared = plan
        .read("src-tauri/build.rs")
        .ok()
        .flatten()
        .and_then(|b| String::from_utf8(b).ok())
        .is_some_and(|t| host_build_rs_declared(&t));
    let main_registered = plan
        .read("src-tauri/src/main.rs")
        .ok()
        .flatten()
        .and_then(|b| String::from_utf8(b).ok())
        .is_some_and(|t| host_main_rs_registered(&t));
    if !build_declared || !main_registered {
        issue(
            false,
            format!(
                "desktop font bridge is not fully registered (build.rs declared: {build_declared}, main.rs handlers: {main_registered}); bundled fonts are used on desktop"
            ),
        );
    }
}

/// Kotlin may reuse an old resource tree. Compare the staged files with the
/// app's actual fonts (which can be customized), including every notice.
pub fn verify_staged(root: &Path, module: &str, staged: &Path) -> Result<()> {
    use anyhow::{Context, ensure};
    let project = Changes::new(root);
    let dir = staged.join(format!(
        "composeResources/{}.generated.resources/files",
        module.to_lowercase().replace('-', "_")
    ));
    for name in FILES {
        let path = format!("{module}/composeResources/files/{name}");
        let expected = project
            .read(&path)?
            .with_context(|| format!("missing release resource {path}"))?;
        if requires_template_notice(&project, module, name)? {
            ensure!(
                fingerprint(&expected) == fingerprint(crate::scaffold::font(name)?),
                "changed font license {path}. Restore the notice for the supplied font"
            );
        }
        let asset = dir.join(name);
        let bytes = std::fs::read(&asset)
            .with_context(|| format!("missing release asset {} for {path}", asset.display()))?;
        ensure!(
            !bytes.is_empty() && bytes == expected,
            "empty or stale release asset {} for {path}",
            asset.display()
        );
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;
    #[test]
    fn custom_fonts_and_notices_must_match_release_files() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        let src = root.join("webClient/composeResources/files");
        let dst = root.join("composeResources/webclient.generated.resources/files");
        for base in [&src, &dst] {
            fs::create_dir_all(base)?;
            for name in FILES {
                fs::write(base.join(name), "custom")?;
            }
        }
        verify_staged(root, "webClient", root)?;
        for base in [&src, &dst] {
            fs::write(
                base.join("noto-sc.woff2"),
                crate::scaffold::font("noto-sc.woff2")?,
            )?;
        }
        assert!(
            verify_staged(root, "webClient", root)
                .unwrap_err()
                .to_string()
                .contains("OFL.txt")
        );
        for base in [&src, &dst] {
            fs::write(base.join("noto-sc.woff2"), "custom")?;
        }
        for name in FILES {
            fs::write(dst.join(name), "stale")?;
            assert!(
                verify_staged(root, "webClient", root)
                    .unwrap_err()
                    .to_string()
                    .contains(name)
            );
            fs::remove_file(dst.join(name))?;
            assert!(
                verify_staged(root, "webClient", root)
                    .unwrap_err()
                    .to_string()
                    .contains(name)
            );
            fs::write(dst.join(name), "custom")?;
        }
        Ok(())
    }

    #[test]
    fn host_bridge_merges_are_additive_and_idempotent() {
        let custom_main = include_str!("../templates/base/src-tauri/src/main.rs")
            .replace("mod fonts;\n", "")
            .replace("            fonts::ktpane_font_system_manifest,\n", "")
            .replace("            fonts::ktpane_font_system_face,\n", "")
            .replace("mod documents;", "mod documents;\nmod inspect;")
            .replace("ktpane_set_title,", "ktpane_set_title,\n            inspect::inspect_text,");
        assert!(!host_main_rs_registered(&custom_main));
        let merged = merge_main_rs(&custom_main).expect("merge stock-like custom main");
        assert!(host_main_rs_registered(&merged));
        assert!(merged.contains("mod inspect;"));
        assert!(merged.contains("inspect::inspect_text,"));
        assert!(merged.contains("fonts::ktpane_font_system_manifest,"));
        assert!(merge_main_rs(&merged).is_none(), "second merge must be a no-op");
        // Partial registration only fills what is missing.
        let partial = custom_main.replace("mod documents;", "mod documents;\nmod fonts;");
        let partial_merged = merge_main_rs(&partial).unwrap();
        assert!(host_main_rs_registered(&partial_merged));
        assert_eq!(partial_merged.matches("mod fonts;").count(), 1);
        // Unparseable or anchor-less hosts are left untouched.
        assert!(merge_main_rs("fn main( {").is_none());
        assert!(merge_main_rs("fn other() {}").is_none());

        let custom_build = include_str!("../templates/base/src-tauri/build.rs")
            .replace("        \"ktpane_font_system_manifest\",\n", "")
            .replace("        \"ktpane_font_system_face\",\n", "")
            .replace("\"ktpane_set_title\",", "\"ktpane_set_title\",\n        \"inspect_text\",");
        assert!(!host_build_rs_declared(&custom_build));
        let merged_build = merge_build_rs(&custom_build).unwrap();
        assert!(host_build_rs_declared(&merged_build));
        assert!(merged_build.contains("\"inspect_text\","));
        assert!(merge_build_rs(&merged_build).is_none());
        assert!(merge_build_rs("fn main() { foo(&[1]); bar(&[").is_none());
    }

    #[test]
    fn font_permissions_merge_preserves_grants_and_is_idempotent() {
        let base = br#"{"identifier":"main","windows":["main"],"permissions":["core:default","allow-inspect-text"]}"#;
        let merged = crate::capabilities::merge_font_permissions(base)
            .unwrap()
            .expect("grants added");
        let text = String::from_utf8(merged.clone()).unwrap();
        assert!(text.contains("\"allow-inspect-text\""));
        assert!(text.contains("\"allow-ktpane-font-system-manifest\""));
        assert!(text.contains("\"allow-ktpane-font-system-face\""));
        assert!(
            crate::capabilities::merge_font_permissions(&merged)
                .unwrap()
                .is_none()
        );
        // Remote capabilities or conflicting deny rules are refused.
        let remote = br#"{"identifier":"main","windows":["main"],"remote":{"urls":["https://x"]},"permissions":[]}"#;
        assert!(
            crate::capabilities::merge_font_permissions(remote)
                .is_err()
        );
    }
}
