//! Keep offline Showcase snippets current in the staged frontend. Never edit
//! the user's resource files or mutate Kotlin Toolchain's cached outputs.
use crate::changes::Changes;
use anyhow::{Context, Result};
use std::{fs, path::Path};

const EXAMPLES: &[&str] = include!(concat!(env!("OUT_DIR"), "/examples.rs"));
const OPT_IN: &str = "// ktpane:publish-showcase-sources";

pub fn stage(root: &Path, module: &str, next: &Path) -> Result<()> {
    let files = next.join("composeResources/webapp.generated.resources/files");
    if module != "webApp" || !files.is_dir() {
        return Ok(());
    }
    let project = Changes::new(root);
    let Some(page) = project.read("webApp/src/ExamplePage.kt")? else {
        return Ok(());
    };
    if !std::str::from_utf8(&page)?
        .lines()
        .any(|line| line == OPT_IN)
    {
        return Ok(());
    }
    // Only previously packaged pairs from the template are eligible. In
    // particular, a similarly named local *Examples.kt is not automatically public.
    for file in EXAMPLES {
        let target = files.join(format!("{file}.txt"));
        if !target.try_exists()? {
            continue;
        }
        let path = format!("webApp/src/{file}");
        let source = project.read(&path)?.with_context(|| {
            format!("missing Showcase source {path}, remove the matching {file}.txt resource too")
        })?;
        if fs::read(&target)? != source {
            fs::write(target, source)?;
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn edits_only_refresh_opted_in_staged_example_pairs() -> Result<()> {
        let dir = tempfile::tempdir()?;
        let root = dir.path();
        let src = root.join("webApp/src");
        let resources = root.join("webApp/composeResources/files");
        let next = root.join("web.next");
        let staged = next.join("composeResources/webapp.generated.resources/files");
        for path in [&src, &resources, &staged] {
            fs::create_dir_all(path)?;
        }
        for name in ["BasicExamples.kt", "MyPrivateExamples.kt"] {
            fs::write(src.join(name), "updated")?;
            fs::write(resources.join(format!("{name}.txt")), "original")?;
            fs::write(staged.join(format!("{name}.txt")), "original")?;
        }
        let sample = staged.join("BasicExamples.kt.txt");
        fs::write(src.join("ExamplePage.kt"), "other project")?;
        stage(root, "webApp", &next)?;
        assert_eq!(fs::read_to_string(&sample)?, "original");
        fs::write(src.join("ExamplePage.kt"), OPT_IN)?;
        stage(root, "webApp", &next)?;
        assert_eq!(fs::read_to_string(&sample)?, "updated");
        for file in [
            resources.join("BasicExamples.kt.txt"),
            staged.join("MyPrivateExamples.kt.txt"),
        ] {
            assert_eq!(fs::read_to_string(file)?, "original");
        }
        fs::remove_file(src.join("BasicExamples.kt"))?;
        assert!(stage(root, "webApp", &next).is_err());
        #[cfg(unix)]
        {
            std::os::unix::fs::symlink(
                src.join("MyPrivateExamples.kt"),
                src.join("BasicExamples.kt"),
            )?;
            assert!(stage(root, "webApp", &next).is_err());
        }
        Ok(())
    }
}
