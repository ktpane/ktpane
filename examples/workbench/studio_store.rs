//! Private, local Studio inbox. A receipt means durable input, never tool execution.
use serde::{Deserialize, Serialize};
use std::{
    collections::HashSet,
    fs::{self, File},
    io::{Read, Write},
    path::{Path, PathBuf},
};
use tempfile::NamedTempFile;

const MAX_LOG: u64 = 8 * 1024 * 1024;
const MAX_FILE: u64 = 16 * 1024;
const FILES: &[(&str, &str)] = &[
    ("App/Notes.kt", "package app\nval title = \"App note\""),
    (
        "Shared/Notes.kt",
        "package shared\nval title = \"Shared note\"",
    ),
    ("README.md", "# KtPane Studio\nLocal sample workspace"),
];

#[derive(Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Reference {
    source: String,
    id: String,
    start: usize,
    text: String,
}

#[derive(Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Submission {
    pub(super) message_id: String,
    workspace: String,
    pub(super) session: String,
    revision: u32,
    pub(super) model: String,
    permission: String,
    pub(super) text: String,
    selection: [usize; 2],
    references: Vec<Reference>,
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct ResolvedFile {
    pub(super) id: String,
    bytes: usize,
    pub(super) content: String,
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Receipt {
    pub sequence: usize,
    pub(super) request: Submission,
    pub(super) files: Vec<ResolvedFile>,
}

type Result<T> = std::result::Result<T, &'static str>;

fn check(value: bool) -> Result<()> {
    if value { Ok(()) } else { Err("invalid") }
}

impl Submission {
    pub fn validate(&self) -> Result<()> {
        check(
            self.message_id.len() == 32 && self.message_id.bytes().all(|b| b.is_ascii_hexdigit()),
        )?;
        check(self.workspace == "Notes")?;
        check(
            matches!(self.session.as_str(), "notes" | "docs")
                || self.session.strip_prefix("new-").is_some_and(|id| {
                    id.parse::<i32>()
                        .is_ok_and(|value| value > 0 && value.to_string() == id)
                }),
        )?;
        check(matches!(
            self.model.as_str(),
            "deepseek-flash High" | "deepseek-flash" | "deepseek-pro"
        ))?;
        check(matches!(
            self.permission.as_str(),
            "view" | "workspace" | "full"
        ))?;
        check(self.revision > 0 && self.revision <= i32::MAX as u32)?;
        check(
            !self.text.trim().is_empty()
                && self.text.len() <= 32 * 1024
                && self.references.len() <= 32,
        )?;
        // CMP stores half-open ranges and selection cursors in UTF-16 units.
        let text: Vec<u16> = self.text.encode_utf16().collect();
        for pos in self.selection {
            check(pos <= text.len() && !matches!(text.get(pos), Some(0xdc00..=0xdfff)))?;
        }
        let mut end = 0;
        for reference in &self.references {
            check(
                reference.start >= end && reference.start < text.len() && reference.id.len() <= 256,
            )?;
            let display = match reference.source.as_str() {
                "file" if FILES.iter().any(|(id, _)| id == &reference.id) => &reference.id,
                "session" => match reference.id.as_str() {
                    "session-笔记编辑器的布局检查" => "笔记编辑器的布局检查",
                    "session-离线文档与目录恢复" => "离线文档与目录恢复",
                    _ => return Err("invalid"),
                },
                _ => return Err("invalid"),
            };
            check(reference.text == format!("@{display}"))?;
            let span: Vec<u16> = reference.text.encode_utf16().collect();
            end = reference.start + span.len();
            check(text.get(reference.start..end) == Some(&span))?;
        }
        Ok(())
    }
}

pub(super) fn bounded_read(path: &Path, limit: u64) -> Result<Vec<u8>> {
    let metadata = fs::symlink_metadata(path).map_err(|_| "storage")?;
    if !metadata.is_file() || metadata.len() > limit {
        return Err("storage");
    }
    let mut contents = Vec::new();
    File::open(path)
        .and_then(|f| f.take(limit + 1).read_to_end(&mut contents))
        .map_err(|_| "storage")?;
    if contents.len() as u64 > limit {
        return Err("storage");
    }
    Ok(contents)
}

pub(super) fn write_atomic(path: &Path, bytes: &[u8], create: bool) -> Result<()> {
    let parent = path.parent().ok_or("storage")?;
    let mut staged = NamedTempFile::new_in(parent).map_err(|_| "storage")?;
    staged
        .write_all(bytes)
        .and_then(|_| staged.as_file().sync_all())
        .map_err(|_| "storage")?;
    if create {
        staged.persist_noclobber(path).map_err(|_| "storage")?;
    } else {
        staged.persist(path).map_err(|_| "storage")?;
    }
    #[cfg(unix)]
    File::open(parent)
        .and_then(|dir| dir.sync_all())
        .map_err(|_| "storage")?;
    Ok(())
}

pub(super) fn directory(path: PathBuf) -> Result<PathBuf> {
    fs::create_dir_all(&path).map_err(|_| "storage")?;
    if !fs::symlink_metadata(&path).map_err(|_| "storage")?.is_dir() {
        return Err("storage");
    }
    Ok(path)
}

/// Only the application's own sample files are resolved. No caller-supplied path is joined.
fn resolve(root: &Path, reference: &Reference) -> Result<ResolvedFile> {
    let (id, sample) = FILES
        .iter()
        .find(|(id, _)| id == &reference.id)
        .ok_or("invalid")?;
    let mut dir = directory(root.join("workspace"))?;
    let name = match id.split_once('/') {
        Some((folder, file)) => {
            dir = directory(dir.join(folder))?;
            file
        }
        None => id,
    };
    let path = dir.join(name);
    if !path.try_exists().map_err(|_| "storage")? {
        write_atomic(&path, sample.as_bytes(), true)?;
    }
    let bytes = bounded_read(&path, MAX_FILE)?;
    Ok(ResolvedFile {
        id: id.to_string(),
        bytes: bytes.len(),
        content: String::from_utf8(bytes).map_err(|_| "storage")?,
    })
}

/// A single bounded snapshot and a separate stable lock file keep readers and writers
/// in agreement across process restarts and concurrent launches of this workbench.
pub fn inbox(root: &Path) -> Result<Vec<Receipt>> {
    let path = root.join("inbox.json");
    if !path.try_exists().map_err(|_| "storage")? {
        return Ok(Vec::new());
    }
    let receipts: Vec<Receipt> =
        serde_json::from_slice(&bounded_read(&path, MAX_LOG)?).map_err(|_| "corrupt")?;
    let mut ids = HashSet::new();
    for (index, item) in receipts.iter().enumerate() {
        if item.sequence != index + 1
            || item.request.validate().is_err()
            || !ids.insert(&item.request.message_id)
            || item
                .files
                .iter()
                .any(|file| file.bytes != file.content.len() || file.bytes as u64 > MAX_FILE)
            || item.files.iter().map(|file| &file.id).ne(item
                .request
                .references
                .iter()
                .filter(|r| r.source == "file")
                .map(|r| &r.id))
        {
            return Err("corrupt");
        }
    }
    Ok(receipts)
}

pub fn accept(root: &Path, request: Submission, refuse: bool) -> Result<(usize, bool)> {
    request.validate()?;
    directory(root.to_path_buf())?;
    let lock = File::options()
        .read(true)
        .write(true)
        .create(true)
        .truncate(false)
        .open(root.join("inbox.lock"))
        .map_err(|_| "storage")?;
    lock.lock().map_err(|_| "storage")?;
    let mut receipts = inbox(root)?;
    if let Some(stored) = receipts
        .iter()
        .find(|row| row.request.message_id == request.message_id)
    {
        if stored.request != request {
            return Err("conflict");
        }
        return Ok((stored.sequence, true));
    }
    if refuse {
        return Err("refused");
    }
    let files = request
        .references
        .iter()
        .filter(|r| r.source == "file")
        .map(|r| resolve(root, r))
        .collect::<Result<Vec<_>>>()?;
    let sequence = receipts.len() + 1;
    receipts.push(Receipt {
        sequence,
        request,
        files,
    });
    let bytes = serde_json::to_vec(&receipts).map_err(|_| "storage")?;
    if bytes.len() as u64 > MAX_LOG {
        return Err("full");
    }
    write_atomic(&root.join("inbox.json"), &bytes, false)?;
    Ok((sequence, false))
}
