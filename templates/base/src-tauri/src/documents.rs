// Only the native picker can provide a path. Never expose a reusable filesystem
// handle, directory permission or full path to the webview.
use crate::desktop::{failed, present, DesktopError, DialogGuard, Result};
use serde::Serialize;
use std::{
    fs,
    future::Future,
    io::{self, Read, Write},
    path::Path,
};

const MAX_BYTES: usize = 8 * 1024 * 1024;

#[derive(Debug, Serialize)]
pub struct Document {
    name: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    text: Option<String>,
}

async fn pick<F>(
    window: tauri::WebviewWindow,
    show: impl FnOnce(rfd::AsyncFileDialog) -> F + Send + 'static,
) -> Result<rfd::FileHandle>
where
    F: Future<Output = Option<rfd::FileHandle>> + Send + 'static,
{
    present(window, |parent| {
        show(rfd::AsyncFileDialog::new().set_parent(&parent))
    })
    .await?
    .ok_or(DesktopError::Cancelled)
}

#[tauri::command]
pub async fn ktpane_open_text(window: tauri::WebviewWindow) -> Result<Document> {
    let _guard = DialogGuard::acquire()?;
    let file = pick(window, |dialog| dialog.pick_file()).await?;
    tauri::async_runtime::spawn_blocking(move || read_document(file.path()))
        .await
        .map_err(|_| failed("Failed to read the document"))?
}

#[tauri::command]
pub async fn ktpane_save_text_as(
    window: tauri::WebviewWindow,
    name: String,
    text: String,
) -> Result<Document> {
    validate_name(&name)?;
    validate_size(text.len())?;
    let _guard = DialogGuard::acquire()?;
    let file = pick(window, move |dialog| dialog.set_file_name(name).save_file()).await?;
    tauri::async_runtime::spawn_blocking(move || write_document(file.path(), &text))
        .await
        .map_err(|_| failed("Failed to save the document"))?
}

fn validate_name(name: &str) -> Result<()> {
    if name.trim().is_empty()
        || matches!(name, "." | "..")
        || name.contains(['/', '\\', ':'])
        || name.chars().any(char::is_control)
    {
        return Err(failed("Suggest a filename without a directory"));
    }
    Ok(())
}

fn validate_size(bytes: usize) -> Result<()> {
    if bytes > MAX_BYTES {
        return Err(failed("The document exceeds 8 MiB"));
    }
    Ok(())
}

fn basename(path: &Path) -> Result<String> {
    path.file_name()
        .map(|name| name.to_string_lossy().into_owned())
        .ok_or_else(|| failed("Expected a filename"))
}

fn read_document(path: &Path) -> Result<Document> {
    if !fs::symlink_metadata(path)?.is_file() {
        return Err(failed("Expected a regular file"));
    }
    let mut data = Vec::new();
    fs::File::open(path)?
        .take(MAX_BYTES as u64 + 1)
        .read_to_end(&mut data)?;
    validate_size(data.len())?;
    let text = String::from_utf8(data).map_err(|_| failed("Expected a UTF-8 text file"))?;
    Ok(Document {
        name: basename(path)?,
        text: Some(text),
    })
}

fn write_document(path: &Path, text: &str) -> Result<Document> {
    validate_size(text.len())?;
    let name = basename(path)?;
    atomic_write(path, |file| file.write_all(text.as_bytes()))?;
    Ok(Document { name, text: None })
}

fn writable_target(path: &Path) -> Result<Option<fs::Metadata>> {
    let metadata = match fs::symlink_metadata(path) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(error) => return Err(error.into()),
    };
    if !metadata.is_file() {
        return Err(failed("Expected a regular file"));
    }
    if metadata.permissions().readonly() {
        return Err(DesktopError::Denied);
    }
    // Directory write permission can allow a rename even when the user cannot
    // write this file. Check effective access without truncating or creating it.
    fs::File::options().write(true).open(path)?;
    Ok(Some(metadata))
}

fn same_revision(before: &fs::Metadata, after: &fs::Metadata) -> bool {
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        if (before.dev(), before.ino()) != (after.dev(), after.ino()) {
            return false;
        }
    }
    before.len() == after.len()
        && before.modified().ok() == after.modified().ok()
        && before.created().ok() == after.created().ok()
}

fn atomic_write(path: &Path, write: impl FnOnce(&mut fs::File) -> io::Result<()>) -> Result<()> {
    let original = writable_target(path)?;
    let dir = path
        .parent()
        .ok_or_else(|| failed("No destination directory"))?;
    let mut temporary = tempfile::NamedTempFile::new_in(dir)?;
    write(temporary.as_file_mut())?;
    temporary.as_file().sync_all()?;

    // Never delete the old file first. For a new destination, refuse to
    // overwrite a file that appeared while the temporary file was written.
    if let Some(before) = original {
        if !writable_target(path)?.is_some_and(|after| same_revision(&before, &after)) {
            return Err(failed("The destination changed while saving"));
        }
        temporary.persist(path).map_err(|e| e.error)?;
    } else {
        temporary.persist_noclobber(path).map_err(|e| e.error)?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn suggested_names_are_never_paths() {
        for name in [
            "",
            " ",
            ".",
            "..",
            "dir/notes",
            "/dev/null",
            "C:\\doc",
            "doc:stream",
            "a\0b",
        ] {
            assert!(validate_name(name).is_err(), "{name:?}");
        }
        assert!(validate_name("一份 笔记.txt").is_ok());
    }

    #[test]
    fn utf8_round_trip_preserves_line_endings_and_exposes_only_basename() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("文档.txt");
        let text = "你好\r\n👋\n";
        fs::write(&path, "previous data").unwrap();
        let saved = write_document(&path, text).unwrap();
        assert_eq!(saved.name, "文档.txt");
        assert!(saved.text.is_none());
        let opened = read_document(&path).unwrap();
        assert_eq!(opened.name, saved.name);
        assert_eq!(opened.text.as_deref(), Some(text));
    }

    #[test]
    fn partially_written_temporary_file_never_replaces_original() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("document.txt");
        let original = "未修改\r\n💾";
        fs::write(&path, original).unwrap();
        let result = atomic_write(&path, |file| {
            file.write_all(b"partial")?;
            Err(io::Error::other("simulated disk failure"))
        });
        assert!(matches!(result, Err(DesktopError::Failed { .. })));
        assert_eq!(fs::read(&path).unwrap(), original.as_bytes());
        assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
    }

    #[test]
    fn a_new_or_changed_destination_is_preserved() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("document.txt");
        for newer in ["created", "edited by another process"] {
            let result = atomic_write(&path, |file| {
                file.write_all(b"our changes")?;
                fs::write(&path, newer)
            });
            assert!(result.is_err());
            assert_eq!(fs::read(&path).unwrap(), newer.as_bytes());
            assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
        }
    }

    #[cfg(unix)]
    #[test]
    fn respects_effective_write_access_even_if_other_users_have_write_bits() {
        use std::os::unix::fs::PermissionsExt;
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("document.txt");
        fs::write(&path, b"original").unwrap();
        fs::set_permissions(&path, fs::Permissions::from_mode(0o402)).unwrap();
        // A privileged test process may have write access irrespective of the mode.
        if fs::File::options().write(true).open(&path).is_err() {
            assert!(matches!(
                write_document(&path, "replacement"),
                Err(DesktopError::Denied)
            ));
            assert_eq!(fs::read(&path).unwrap(), b"original");
        }
    }

    #[cfg(windows)]
    #[test]
    fn a_destination_locked_against_replacement_is_preserved() {
        use std::os::windows::fs::OpenOptionsExt;
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("document.txt");
        fs::write(&path, b"original").unwrap();
        // Allow ordinary reads and writes but omit FILE_SHARE_DELETE so
        // staging succeeds and the final rename has to fail.
        const SHARE_READ_WRITE: u32 = 0x1 | 0x2;
        let lock = fs::File::options()
            .read(true)
            .share_mode(SHARE_READ_WRITE)
            .open(&path)
            .unwrap();
        assert!(writable_target(&path).unwrap().is_some());
        assert!(write_document(&path, "replacement").is_err());
        drop(lock);
        assert_eq!(fs::read(&path).unwrap(), b"original");
        assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
    }

    #[test]
    fn utf8_limit_counts_bytes_and_includes_the_boundary() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("doc");
        let mut text = "👋".repeat(MAX_BYTES / 4);
        write_document(&path, &text).unwrap();
        assert_eq!(read_document(&path).unwrap().text.as_ref(), Some(&text));
        text.push('x');
        assert!(write_document(&path, &text).is_err());
        assert_eq!(fs::read(&path).unwrap(), &text.as_bytes()[..MAX_BYTES]);
    }

    #[test]
    fn rejects_invalid_encoding_directories_and_oversized_files_without_data_loss() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("doc");
        fs::write(&path, [0xff]).unwrap();
        assert!(read_document(&path).is_err());
        assert!(read_document(dir.path()).is_err());
        assert!(write_document(dir.path(), "").is_err());
        assert!(write_document(&path, &"x".repeat(MAX_BYTES + 1)).is_err());
        assert_eq!(fs::read(&path).unwrap(), [0xff]);
        fs::File::create(&path)
            .unwrap()
            .set_len(MAX_BYTES as u64 + 1)
            .unwrap();
        assert!(read_document(&path).is_err());
    }

    #[cfg(unix)]
    #[test]
    fn symlinks_do_not_redirect_document_operations() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("target");
        let link = dir.path().join("link");
        fs::write(&path, "unchanged").unwrap();
        std::os::unix::fs::symlink(&path, &link).unwrap();
        assert!(read_document(&link).is_err());
        assert!(write_document(&link, "replacement").is_err());
        assert_eq!(fs::read_to_string(&path).unwrap(), "unchanged");
    }

    #[test]
    fn a_dialog_can_be_reopened_after_cancellation() {
        let first = DialogGuard::acquire().unwrap();
        assert!(DialogGuard::acquire().is_err());
        drop(first);
        assert!(DialogGuard::acquire().is_ok());
    }
}
