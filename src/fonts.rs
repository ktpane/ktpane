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
        Some(ORIGINAL | EXPANDED | SERIAL_ENTRY | PARALLEL_ENTRY)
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
        let message = if text.contains("FontFamily") || text.contains("preload(") {
            "custom font setup, verify offline glyph coverage manually"
        } else {
            "no template font preload detected. Check your custom entry point"
        };
        issue(false, format!("{module}: {message}"));
    }
    Ok(())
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
}
