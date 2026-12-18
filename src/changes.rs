//! Preview and apply the same file plan. Do all preflight checks before writing.
use anyhow::{Context, Result, ensure};
use std::{fs, io::Write, path::Path};

struct Edit {
    name: String,
    before: Option<Vec<u8>>,
    after: Vec<u8>,
}

pub struct Changes<'a> {
    root: &'a Path,
    edits: Vec<Edit>,
}

impl<'a> Changes<'a> {
    pub fn new(root: &'a Path) -> Self {
        Self {
            root,
            edits: Vec::new(),
        }
    }

    pub fn read(&self, name: &str) -> Result<Option<Vec<u8>>> {
        let path = self.root.join(name);
        for ancestor in path.ancestors().take_while(|p| *p != self.root) {
            match fs::symlink_metadata(ancestor) {
                Ok(meta) => ensure!(
                    !meta.is_symlink(),
                    "refusing to edit through symlink {}",
                    ancestor.display()
                ),
                Err(err) if err.kind() == std::io::ErrorKind::NotFound => (),
                Err(err) => return Err(err.into()),
            }
        }
        if path.try_exists()? {
            ensure!(path.is_file(), "expected a file at {name}");
            Ok(Some(fs::read(path)?))
        } else {
            Ok(None)
        }
    }

    pub fn plan(&mut self, name: &str, before: Option<Vec<u8>>, after: Vec<u8>) {
        if before.as_ref() != Some(&after) {
            self.edits.push(Edit {
                name: name.into(),
                before,
                after,
            });
        }
    }

    pub fn apply(self, dry_run: bool) -> Result<()> {
        if self.edits.is_empty() {
            println!("Already configured. No changes.");
            return Ok(());
        }
        for edit in &self.edits {
            ensure!(
                self.read(&edit.name)? == edit.before,
                "unexpected existing file or concurrent change at {}",
                edit.name
            );
            println!(
                "{} {}",
                if edit.before.is_some() { "~" } else { "+" },
                edit.name
            );
        }
        if dry_run {
            println!("Dry run. No files written.");
            return Ok(());
        }
        let mut dirs = Vec::new();
        for (i, edit) in self.edits.iter().enumerate() {
            let dest = self.root.join(&edit.name);
            let result = (|| -> Result<()> {
                if let Some(parent) = dest.parent() {
                    for dir in parent.ancestors().take_while(|p| !p.exists()) {
                        dirs.push(dir.to_owned());
                    }
                    fs::create_dir_all(parent)?;
                }
                write(
                    &dest,
                    &edit.after,
                    edit.before.is_some(),
                    edit.name == "kotlin",
                )
            })();
            if let Err(err) = result {
                for prior in self.edits[..i].iter().rev() {
                    let path = self.root.join(&prior.name);
                    if self.read(&prior.name)?.as_ref() != Some(&prior.after) {
                        eprintln!("left concurrently modified {} untouched", prior.name);
                        continue;
                    }
                    if let Some(old) = &prior.before {
                        write(&path, old, true, false)?;
                    } else {
                        fs::remove_file(path)?;
                    }
                }
                dirs.sort_by_key(|dir| std::cmp::Reverse(dir.components().count()));
                for dir in dirs {
                    let _ = fs::remove_dir(dir);
                }
                return Err(err).with_context(|| format!("cannot apply {}", edit.name));
            }
        }
        Ok(())
    }
}

fn write(dest: &Path, bytes: &[u8], replace: bool, executable: bool) -> Result<()> {
    let mut file = tempfile::NamedTempFile::new_in(dest.parent().unwrap())?;
    file.write_all(bytes)?;
    if executable {
        crate::scaffold::make_executable(file.path())?;
    }
    if replace {
        file.as_file()
            .set_permissions(fs::metadata(dest)?.permissions())?;
        file.persist(dest)?;
    } else {
        file.persist_noclobber(dest)?;
    }
    Ok(())
}
