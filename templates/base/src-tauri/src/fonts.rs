//! System font discovery and single-face extraction for the WebView.
//!
//! The WebView never receives a filesystem path and can never pass a path in:
//! `ktpane_font_system_manifest` registers discovered OS font faces under
//! opaque process-local ids, and `ktpane_font_system_face` only serves ids
//! issued by that registry. `.ttc` collections (e.g. PingFang on macOS, Noto
//! CJK on Linux) are split into one standalone SFNT so Skia `makeFromData`
//! can load the exact face (and correct regional CJK glyphs) directly.

use serde::Serialize;
use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{Mutex, OnceLock},
};

const MAX_INPUT_BYTES: u64 = 320 * 1024 * 1024;
const MAX_RETURN_BYTES: usize = 160 * 1024 * 1024;
#[cfg(not(target_os = "macos"))]
const MAX_SCANNED_FILES: usize = 30_000;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FontCandidate {
    pub id: String,
    pub role: String,
    pub family: String,
    pub post_script_name: String,
    pub weight: u16,
    pub italic: bool,
    pub variable: bool,
}

#[derive(Clone, Debug)]
struct FaceRef {
    path: PathBuf,
    face_index: u32,
}

struct Registry {
    by_id: HashMap<String, FaceRef>,
    id_by_key: HashMap<(PathBuf, u32), String>,
    next: u64,
}

fn registry() -> &'static Mutex<Registry> {
    static R: OnceLock<Mutex<Registry>> = OnceLock::new();
    R.get_or_init(|| {
        Mutex::new(Registry {
            by_id: HashMap::new(),
            id_by_key: HashMap::new(),
            next: 1,
        })
    })
}

fn register_face(path: PathBuf, face_index: u32) -> Option<String> {
    let mut reg = registry().lock().ok()?;
    let key = (path, face_index);
    if let Some(id) = reg.id_by_key.get(&key) {
        return Some(id.clone());
    }
    if reg.by_id.len() >= 4096 {
        return None;
    }
    let id = format!("sf{}", reg.next);
    reg.next += 1;
    reg.by_id.insert(
        id.clone(),
        FaceRef {
            path: key.0.clone(),
            face_index: key.1,
        },
    );
    reg.id_by_key.insert(key, id.clone());
    Some(id)
}

#[derive(Debug)]
struct FaceInfo {
    index: u32,
    family: String,
    post_script: String,
    weight: u16,
    italic: bool,
    variable: bool,
}

// ---------------------------------------------------------------------------
// Pure-Rust SFNT / TTC parsing and single-face serialization
// ---------------------------------------------------------------------------

fn be16(b: &[u8], off: usize) -> Option<u16> {
    let s = b.get(off..off + 2)?;
    Some(u16::from_be_bytes([s[0], s[1]]))
}

fn be32(b: &[u8], off: usize) -> Option<u32> {
    let s = b.get(off..off + 4)?;
    Some(u32::from_be_bytes([s[0], s[1], s[2], s[3]]))
}

fn checksum(data: &[u8]) -> u32 {
    let mut sum = 0u32;
    let mut chunks = data.chunks_exact(4);
    for c in &mut chunks {
        sum = sum.wrapping_add(u32::from_be_bytes([c[0], c[1], c[2], c[3]]));
    }
    let rem = chunks.remainder();
    if !rem.is_empty() {
        let mut last = [0u8; 4];
        last[..rem.len()].copy_from_slice(rem);
        sum = sum.wrapping_add(u32::from_be_bytes(last));
    }
    sum
}

fn table_dir<'a>(sfnt: &'a [u8], base: usize) -> Result<Vec<([u8; 4], u32, u32)>, String> {
    let magic = be32(sfnt, base).ok_or("truncated sfnt header")?;
    if magic != 0x0001_0000 && magic != u32::from_be_bytes(*b"OTTO") && magic != u32::from_be_bytes(*b"true") {
        return Err("unsupported sfnt flavor".into());
    }
    let count = be16(sfnt, base + 4).ok_or("truncated table count")? as usize;
    if count == 0 || count > 512 {
        return Err("implausible table count".into());
    }
    let dir_end = base + 12 + count * 16;
    if dir_end > sfnt.len() {
        return Err("truncated table directory".into());
    }
    let mut out = Vec::with_capacity(count);
    for i in 0..count {
        let rec = base + 12 + i * 16;
        let tag = [sfnt[rec], sfnt[rec + 1], sfnt[rec + 2], sfnt[rec + 3]];
        let off = be32(sfnt, rec + 8).unwrap();
        let len = be32(sfnt, rec + 12).unwrap();
        let end = (off as u64).saturating_add(len as u64);
        if end > sfnt.len() as u64 {
            return Err("table out of range".into());
        }
        out.push((tag, off, len));
    }
    Ok(out)
}

fn face_offsets(sfnt: &[u8]) -> Result<Vec<usize>, String> {
    if sfnt.len() < 12 {
        return Err("font file too small".into());
    }
    if &sfnt[0..4] == b"ttcf" {
        let count = be32(sfnt, 8).ok_or("truncated ttcf header")? as usize;
        if count == 0 || count > 1024 || 12 + count * 4 > sfnt.len() {
            return Err("invalid ttcf face table".into());
        }
        let mut offsets = Vec::with_capacity(count);
        for i in 0..count {
            let off = be32(sfnt, 12 + i * 4).unwrap() as usize;
            if off >= sfnt.len() {
                return Err("ttcf face offset out of range".into());
            }
            offsets.push(off);
        }
        Ok(offsets)
    } else {
        // Validate standalone sfnt before advertising it.
        table_dir(sfnt, 0)?;
        Ok(vec![0])
    }
}

fn decode_name_record(buf: &[u8]) -> String {
    if buf.is_empty() {
        return String::new();
    }
    // UTF-16BE heuristic: ASCII code units have zero high bytes.
    if buf.len() % 2 == 0 && buf.len() >= 2 && buf[0] == 0 && buf[1] != 0 {
        let units: Vec<u16> = buf
            .chunks_exact(2)
            .map(|p| u16::from_be_bytes([p[0], p[1]]))
            .collect();
        return String::from_utf16_lossy(&units).trim().to_string();
    }
    // Also handle all-zero-odd-start names conservatively via UTF-16BE if valid.
    String::from_utf8_lossy(buf)
        .trim_matches('\0')
        .trim()
        .to_string()
}

fn read_name_entries(sfnt: &[u8], tables: &[([u8; 4], u32, u32)]) -> Vec<(u16, u16, u16, String)> {
    let mut result = Vec::new();
    for (tag, off, len) in tables {
        if tag != b"name" {
            continue;
        }
        let start = *off as usize;
        let table = match sfnt.get(start..start + *len as usize) {
            Some(t) => t,
            None => continue,
        };
        let Some(count) = be16(table, 2).map(usize::from) else {
            continue;
        };
        let string_off = match be16(table, 4).map(usize::from) {
            Some(v) => v,
            None => continue,
        };
        for i in 0..count {
            let rec = 6 + i * 12;
            if rec + 12 > table.len() {
                break;
            }
            let platform = be16(table, rec).unwrap();
            let _enc = be16(table, rec + 2).unwrap();
            let lang = be16(table, rec + 4).unwrap();
            let name_id = be16(table, rec + 6).unwrap();
            let length = be16(table, rec + 8).unwrap() as usize;
            let offset = be16(table, rec + 10).unwrap() as usize;
            let abs = string_off + offset;
            if abs + length > table.len() {
                continue;
            }
            let raw = &table[abs..abs + length];
            let text = if platform == 0 || platform == 3 {
                let units: Vec<u16> = raw
                    .chunks_exact(2)
                    .map(|p| u16::from_be_bytes([p[0], p[1]]))
                    .collect();
                String::from_utf16_lossy(&units).trim().to_string()
            } else {
                decode_name_record(raw)
            };
            if !text.is_empty() {
                result.push((platform, lang, name_id, text));
            }
        }
    }
    result
}

fn pick_name(entries: &[(u16, u16, u16, String)], id: u16) -> String {
    // Prefer Windows English (platform 3, lang 0x0409), then any Windows, then Mac English, then any.
    let best = entries
        .iter()
        .filter(|(_, _, nid, _)| *nid == id)
        .max_by_key(|(p, lang, _, _)| match (*p, *lang) {
            (3, 0x0409) => 4,
            (3, _) => 3,
            (0, _) => 2,
            (1, 0) => 1,
            _ => 0,
        });
    best.map(|(_, _, _, s)| s.clone()).unwrap_or_default()
}

fn inspect_face(sfnt: &[u8], base: usize, index: u32) -> Result<FaceInfo, String> {
    let tables = table_dir(sfnt, base)?;
    let entries = read_name_entries(sfnt, &tables);
    let mut family = pick_name(&entries, 16);
    if family.is_empty() {
        family = pick_name(&entries, 1);
    }
    let mut post_script = pick_name(&entries, 6);
    if post_script.is_empty() {
        post_script = family.replace(' ', "");
    }
    let mut weight = 400u16;
    let mut italic = false;
    let mut variable = false;
    for (tag, off, len) in &tables {
        let start = *off as usize;
        let slice = &sfnt[start..start + *len as usize];
        match tag {
            b"OS/2" if slice.len() >= 6 => {
                let w = be16(slice, 4).unwrap_or(400);
                if w > 0 {
                    weight = w;
                }
                if slice.len() >= 64 {
                    let fs_sel = be16(slice, 62).unwrap_or(0);
                    italic = fs_sel & 0x01 != 0;
                }
            }
            b"head" if slice.len() >= 46 => {
                let mac_style = be16(slice, 44).unwrap_or(0);
                if mac_style & 0x02 != 0 {
                    italic = true;
                }
                if weight == 400 && mac_style & 0x01 != 0 {
                    weight = 700;
                }
            }
            b"fvar" => variable = true,
            _ => {}
        }
    }
    Ok(FaceInfo {
        index: index as u32,
        family,
        post_script,
        weight,
        italic,
        variable,
    })
}

fn scan_faces(sfnt: &[u8]) -> Result<Vec<FaceInfo>, String> {
    let offsets = face_offsets(sfnt)?;
    let mut out = Vec::with_capacity(offsets.len());
    for (i, base) in offsets.into_iter().enumerate() {
        if let Ok(info) = inspect_face(sfnt, base, i as u32) {
            if !info.family.is_empty() || !info.post_script.is_empty() {
                out.push(info);
            }
        }
    }
    Ok(out)
}

/// Extract one face from an SFNT or TTC into a standalone SFNT with a rebuilt
/// table directory, 4-byte alignment, recomputed per-table checksums (head
/// adjustment excluded) and a valid `head.checkSumAdjustment`.
fn extract_face(sfnt: &[u8], face_index: usize) -> Result<Vec<u8>, String> {
    let offsets = face_offsets(sfnt)?;
    let base = *offsets.get(face_index).ok_or("face index out of range")?;
    let mut tables = table_dir(sfnt, base)?;
    tables.sort_by(|a, b| a.0.cmp(&b.0));

    let count = tables.len();
    let num_tables_u16 = u16::try_from(count).map_err(|_| "too many tables")?;
    let mut pow2 = 1usize;
    let mut selector = 0u16;
    while pow2 * 2 <= count {
        pow2 *= 2;
        selector += 1;
    }
    let search_range = (pow2 * 16) as u16;
    let range_shift = (count * 16) as u16 - search_range;

    let header_size = 12 + count * 16;
    let mut body = Vec::new();
    let mut records = Vec::with_capacity(count);
    let mut head_body_offset = None;

    for (tag, off, len) in &tables {
        let start = *off as usize;
        let mut data = sfnt
            .get(start..start + *len as usize)
            .ok_or("table slice out of range")?
            .to_vec();
        let new_off = header_size + body.len();
        if tag == b"head" {
            if data.len() < 12 {
                return Err("invalid head table".into());
            }
            data[8..12].copy_from_slice(&0u32.to_be_bytes());
            head_body_offset = Some(new_off);
        }
        let sum = checksum(&data);
        records.push((*tag, sum, new_off as u32, *len));
        body.extend_from_slice(&data);
        while body.len() % 4 != 0 {
            body.push(0);
        }
    }

    let mut out = Vec::with_capacity(header_size + body.len());
    let version = be32(sfnt, base).unwrap_or(0x0001_0000);
    let version = if version == u32::from_be_bytes(*b"true") {
        0x0001_0000u32
    } else {
        version
    };
    out.extend_from_slice(&version.to_be_bytes());
    out.extend_from_slice(&num_tables_u16.to_be_bytes());
    out.extend_from_slice(&search_range.to_be_bytes());
    out.extend_from_slice(&selector.to_be_bytes());
    out.extend_from_slice(&range_shift.to_be_bytes());
    for (tag, sum, off, len) in &records {
        out.extend_from_slice(tag);
        out.extend_from_slice(&sum.to_be_bytes());
        out.extend_from_slice(&off.to_be_bytes());
        out.extend_from_slice(&len.to_be_bytes());
    }
    out.extend_from_slice(&body);

    if let Some(head_off) = head_body_offset {
        let adjust = 0xB1B0_AFBAu32.wrapping_sub(checksum(&out));
        out[head_off + 8..head_off + 12].copy_from_slice(&adjust.to_be_bytes());
    }
    Ok(out)
}

fn read_font_file(path: &Path) -> Result<Vec<u8>, String> {
    let meta = fs::metadata(path).map_err(|_| "font file unavailable".to_string())?;
    if !meta.is_file() || meta.len() < 12 || meta.len() > MAX_INPUT_BYTES {
        return Err("font file size rejected".into());
    }
    fs::read(path).map_err(|_| "font file read failed".into())
}

/// Locate a face in `path` by PostScript name, preferring exact match then prefix.
fn find_face_in_file(path: &Path, post_script: &str) -> Result<(u32, FaceInfo), String> {
    let bytes = read_font_file(path)?;
    let faces = scan_faces(&bytes)?;
    let found = faces
        .iter()
        .find(|f| f.post_script == post_script)
        .or_else(|| {
            faces.iter().find(|f| {
                post_script.starts_with(&f.post_script) || f.post_script.starts_with(post_script)
            })
        })
        .ok_or("postscript face not found in font file")?;
    Ok((found.index, FaceInfo {
        index: found.index,
        family: found.family.clone(),
        post_script: found.post_script.clone(),
        weight: found.weight,
        italic: found.italic,
        variable: found.variable,
    }))
}

fn cached_bytes_cache() -> &'static Mutex<Vec<(String, Vec<u8>)>> {
    static C: OnceLock<Mutex<Vec<(String, Vec<u8>)>>> = OnceLock::new();
    C.get_or_init(|| Mutex::new(Vec::new()))
}

fn face_bytes_for_id(id: &str) -> Result<Vec<u8>, String> {
    if !id.starts_with("sf") || id.len() > 32 || !id[2..].bytes().all(|b| b.is_ascii_digit()) {
        return Err("unknown font face id".into());
    }
    if let Ok(mut cache) = cached_bytes_cache().lock() {
        if let Some(pos) = cache.iter().position(|(k, _)| k == id) {
            let item = cache.remove(pos);
            let bytes = item.1.clone();
            cache.insert(0, item);
            return Ok(bytes);
        }
    }
    let face = {
        let reg = registry().lock().map_err(|_| "font registry poisoned")?;
        reg.by_id
            .get(id)
            .cloned()
            .ok_or_else(|| "unknown font face id".to_string())?
    };
    let file = read_font_file(&face.path)?;
    let bytes = extract_face(&file, face.face_index as usize)?;
    if bytes.len() > MAX_RETURN_BYTES {
        return Err("extracted font face too large".into());
    }
    if let Ok(mut cache) = cached_bytes_cache().lock() {
        let total_after: usize = cache.iter().map(|(_, b)| b.len()).sum::<usize>() + bytes.len();
        if cache.len() < 4 && total_after <= 96 * 1024 * 1024 {
            cache.insert(0, (id.to_string(), bytes.clone()));
        }
    }
    Ok(bytes)
}

// ---------------------------------------------------------------------------
// Platform discovery
// ---------------------------------------------------------------------------

struct DiscoveredFace {
    role: &'static str,
    path: PathBuf,
    face_index: u32,
    info: FaceInfo,
}

fn candidate_from_face(role: &'static str, path: PathBuf, info: &FaceInfo) -> Option<FontCandidate> {
    let id = register_face(path, info.index)?;
    Some(FontCandidate {
        id,
        role: role.to_string(),
        family: info.family.clone(),
        post_script_name: info.post_script.clone(),
        weight: info.weight,
        italic: info.italic,
        variable: info.variable,
    })
}

fn cjk_family_preferences(locale: &str, os: &str) -> Vec<&'static str> {
    let l = locale.to_ascii_lowercase();
    let script_hant = l.contains("hant");
    let script_hans = l.contains("hans");
    let region_tw = l.contains("tw") || l.contains("zh-tw");
    let region_hk = l.contains("hk") || l.contains("mo");
    let is_ja = l.starts_with("ja");
    let is_ko = l.starts_with("ko");
    let is_zh = l.starts_with("zh") || l.contains("-zh") || l.contains("_zh");

    match os {
        "macos" => {
            if is_ja {
                vec!["Hiragino Sans", "Hiragino Kaku Gothic ProN"]
            } else if is_ko {
                vec!["Apple SD Gothic Neo"]
            } else if script_hant || region_tw || (is_zh && !script_hans && !l.starts_with("zh-cn") && !l.starts_with("zh-sg")) {
                if region_hk {
                    vec!["PingFang HK", "PingFang TC", "PingFang SC"]
                } else {
                    vec!["PingFang TC", "PingFang HK", "PingFang SC"]
                }
            } else {
                vec!["PingFang SC", "PingFang TC", "Hiragino Sans GB"]
            }
        }
        "windows" => {
            if is_ja {
                vec!["Yu Gothic", "Meiryo", "MS Gothic"]
            } else if is_ko {
                vec!["Malgun Gothic"]
            } else if script_hant || region_tw || (is_zh && !script_hans && !l.starts_with("zh-cn")) {
                if region_hk {
                    vec!["Microsoft JhengHei", "Microsoft YaHei"]
                } else {
                    vec!["Microsoft JhengHei", "Microsoft YaHei"]
                }
            } else {
                vec!["Microsoft YaHei", "SimHei"]
            }
        }
        _ => {
            if is_ja {
                vec!["Noto Sans CJK JP", "Noto Sans JP", "IPAGothic", "IPAPGothic"]
            } else if is_ko {
                vec!["Noto Sans CJK KR", "Noto Sans KR", "NanumGothic"]
            } else if script_hant || region_tw || (is_zh && !script_hans && !l.starts_with("zh-cn")) {
                if region_hk {
                    vec!["Noto Sans CJK HK", "Noto Sans HK", "Noto Sans CJK TC"]
                } else {
                    vec!["Noto Sans CJK TC", "Noto Sans TC", "Noto Sans CJK SC"]
                }
            } else {
                vec!["Noto Sans CJK SC", "Noto Sans SC", "WenQuanYi Micro Hei", "Source Han Sans SC"]
            }
        }
    }
}

fn locale_display_cjk(locale: &str) -> Vec<&'static str> {
    cjk_family_preferences(locale, if cfg!(target_os = "macos") {
        "macos"
    } else if cfg!(target_os = "windows") {
        "windows"
    } else {
        "linux"
    })
}

/// True when `path` or its contents match a preferred family (family or PS name).
fn families_match(candidate_family: &str, candidate_ps: &str, preferred: &str) -> bool {
    if candidate_family.eq_ignore_ascii_case(preferred) {
        return true;
    }
    // Accept localized subfamilies like "PingFang SC Semibold" or PS prefix "PingFangSC-".
    let compact_pref: String = preferred.chars().filter(|c| c.is_alphanumeric()).collect();
    let compact_fam: String = candidate_family.chars().filter(|c| c.is_alphanumeric()).collect();
    if !compact_pref.is_empty() && compact_fam.starts_with(&compact_pref) {
        return true;
    }
    let ps_compact: String = candidate_ps.chars().filter(|c| c.is_alphanumeric()).collect();
    ps_compact.starts_with(&compact_pref)
}

#[cfg(target_os = "windows")]
fn collect_face_matches(path: &Path, families: &[&str], out: &mut Vec<DiscoveredFace>, max_per_family: usize) {
    let Ok(bytes) = read_font_file(path) else {
        return;
    };
    let Ok(faces) = scan_faces(&bytes) else {
        return;
    };
    for fam in families {
        let mut matching: Vec<&FaceInfo> = faces
            .iter()
            .filter(|f| {
                !f.italic
                    && families_match(&f.family, &f.post_script, fam)
                    && (f.weight == 400 || f.weight == 500 || f.weight == 600 || f.weight == 700 || f.variable)
            })
            .collect();
        // Exact family match first, then weight closest to 400 (and one bold option).
        matching.sort_by_key(|f| {
            let exact = if f.family.eq_ignore_ascii_case(fam) { 0 } else { 1 };
            let wdist = if f.variable { 0 } else { (i32::from(f.weight) - 400).abs() };
            (exact, wdist, f.index)
        });
        for m in matching.into_iter().take(max_per_family) {
            out.push(DiscoveredFace {
                role: "cjk",
                path: path.to_path_buf(),
                face_index: m.index,
                info: FaceInfo {
                    index: m.index,
                    family: m.family.clone(),
                    post_script: m.post_script.clone(),
                    weight: m.weight,
                    italic: m.italic,
                    variable: m.variable,
                },
            });
        }
    }
}

#[cfg(target_os = "windows")]
fn scan_font_dirs(roots: &[PathBuf], families: &[&str], out: &mut Vec<DiscoveredFace>, max_per_family: usize) {
    let mut seen = 0usize;
    for root in roots {
        walk_font_dir(root, 0, &mut seen, &mut |path| {
            let ext_ok = path
                .extension()
                .and_then(|s| s.to_str())
                .map(|e| {
                    let e = e.to_ascii_lowercase();
                    e == "ttf" || e == "otf" || e == "ttc"
                })
                .unwrap_or(false);
            if ext_ok {
                collect_face_matches(&path, families, out, max_per_family);
            }
        });
        if out.len() >= families.len() * max_per_family {
            break;
        }
    }
}

#[cfg(not(target_os = "macos"))]
fn walk_font_dir(dir: &Path, depth: usize, seen: &mut usize, visit: &mut impl FnMut(PathBuf)) {
    if depth > 4 || *seen >= MAX_SCANNED_FILES {
        return;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if *seen >= MAX_SCANNED_FILES {
            break;
        }
        *seen += 1;
        let path = entry.path();
        let Ok(ft) = entry.file_type() else { continue };
        if ft.is_symlink() {
            continue;
        }
        if ft.is_dir() {
            walk_font_dir(&path, depth + 1, seen, visit);
        } else if ft.is_file() {
            visit(path);
        }
    }
}

#[cfg(target_os = "macos")]
mod platform {
    use super::*;
    use std::ffi::{CStr, c_char, c_void};

    type CFTypeRef = *const c_void;
    type CFStringRef = *const c_void;
    type CFURLRef = *const c_void;
    type CFArrayRef = *const c_void;
    type CFDictionaryRef = *const c_void;
    type CTFontRef = *const c_void;
    type CTFontDescriptorRef = *const c_void;

    const K_CF_STRING_ENCODING_UTF8: u32 = 0x0800_0100;

    #[link(name = "CoreFoundation", kind = "framework")]
    extern "C" {
        fn CFStringCreateWithCString(
            alloc: CFTypeRef,
            cstr: *const c_char,
            encoding: u32,
        ) -> CFStringRef;
        fn CFStringGetCString(
            string: CFStringRef,
            buffer: *mut c_char,
            buffer_size: isize,
            encoding: u32,
        ) -> bool;
        fn CFRelease(cf: CFTypeRef);
        fn CFArrayGetCount(array: CFArrayRef) -> isize;
        fn CFArrayGetValueAtIndex(array: CFArrayRef, index: isize) -> CFTypeRef;
        fn CFDictionaryCreate(
            allocator: CFTypeRef,
            keys: *const CFTypeRef,
            values: *const CFTypeRef,
            num_values: isize,
            key_callbacks: *const c_void,
            value_callbacks: *const c_void,
        ) -> CFDictionaryRef;
        fn CFURLCopyFileSystemPath(url: CFURLRef, path_style: isize) -> CFStringRef;

        static kCTFontFamilyNameAttribute: CFStringRef;
        static kCTFontURLAttribute: CFStringRef;
    }

    #[link(name = "CoreText", kind = "framework")]
    extern "C" {
        fn CTFontCreateUIFontForLanguage(
            ui_type: u32,
            size: f64,
            language: CFStringRef,
        ) -> CTFontRef;
        fn CTFontCreateWithFontDescriptor(
            descriptor: CTFontDescriptorRef,
            size: f64,
            matrix: *const c_void,
        ) -> CTFontRef;
        fn CTFontCopyPostScriptName(font: CTFontRef) -> CFStringRef;
        fn CTFontCopyFamilyName(font: CTFontRef) -> CFStringRef;
        fn CTFontDescriptorCreateWithAttributes(attrs: CFDictionaryRef) -> CTFontDescriptorRef;
        fn CTFontDescriptorCreateMatchingFontDescriptors(
            descriptor: CTFontDescriptorRef,
            mandatory_attributes: CFArrayRef,
        ) -> CFArrayRef;
        fn CTFontDescriptorCopyAttribute(
            descriptor: CTFontDescriptorRef,
            attribute: CFStringRef,
        ) -> CFTypeRef;
    }

    struct CfOwned(CFTypeRef);
    impl Drop for CfOwned {
        fn drop(&mut self) {
            if !self.0.is_null() {
                unsafe { CFRelease(self.0) };
            }
        }
    }

    fn cf_string(s: &str) -> Option<CfOwned> {
        let c = std::ffi::CString::new(s).ok()?;
        unsafe {
            let r = CFStringCreateWithCString(std::ptr::null(), c.as_ptr(), K_CF_STRING_ENCODING_UTF8);
            if r.is_null() {
                None
            } else {
                Some(CfOwned(r))
            }
        }
    }

    fn cf_to_string(s: CFStringRef) -> Option<String> {
        if s.is_null() {
            return None;
        }
        let mut buf = [0i8; 512];
        let ok = unsafe {
            CFStringGetCString(s, buf.as_mut_ptr(), buf.len() as isize, K_CF_STRING_ENCODING_UTF8)
        };
        if !ok {
            return None;
        }
        let cstr = unsafe { CStr::from_ptr(buf.as_ptr()) };
        Some(cstr.to_string_lossy().into_owned())
    }

    fn font_url_path(font: CTFontRef) -> Option<PathBuf> {
        if font.is_null() {
            return None;
        }
        unsafe {
            extern "C" {
                fn CTFontCopyFontDescriptor(font: CTFontRef) -> CTFontDescriptorRef;
            }
            let d = CfOwned(CTFontCopyFontDescriptor(font));
            if d.0.is_null() {
                return None;
            }
            let url = CfOwned(CTFontDescriptorCopyAttribute(d.0, kCTFontURLAttribute));
            if url.0.is_null() {
                return None;
            }
            let path_str = CfOwned(CFURLCopyFileSystemPath(url.0 as CFURLRef, 0));
            let s = cf_to_string(path_str.0)?;
            Some(PathBuf::from(s))
        }
    }

    fn font_family_and_ps(font: CTFontRef) -> Option<(String, String)> {
        if font.is_null() {
            return None;
        }
        unsafe {
            let fam = cf_to_string(CTFontCopyFamilyName(font))?;
            let ps_raw = CTFontCopyPostScriptName(font);
            let ps_owned = CfOwned(ps_raw);
            let ps = cf_to_string(ps_owned.0).unwrap_or_else(|| fam.replace(' ', ""));
            Some((fam, ps))
        }
    }

    fn add_font_face(role: &'static str, font: CTFontRef, out: &mut Vec<DiscoveredFace>) {
        if font.is_null() {
            return;
        }
        let (Some(path), Some((family, ps))) = (font_url_path(font), font_family_and_ps(font)) else {
            return;
        };
        if let Ok((index, info)) = find_face_in_file(&path, &ps) {
            // Prefer real file metadata for weight/variable flags, keep CoreText's family label if missing.
            let mut info = info;
            if info.family.is_empty() {
                info.family = family;
            }
            out.push(DiscoveredFace {
                role,
                path,
                face_index: index,
                info,
            });
        }
    }

    fn system_ui_font(locale: &str, ui_type: u32) -> Option<CTFontRef> {
        unsafe {
            let loc = cf_string(locale);
            let loc_ptr = loc.as_ref().map(|c| c.0).unwrap_or(std::ptr::null());
            let f = CTFontCreateUIFontForLanguage(ui_type, 0.0, loc_ptr);
            if f.is_null() {
                None
            } else {
                Some(f)
            }
        }
    }

    fn matching_family_fonts(family: &str, out: &mut Vec<CTFontRef>) {
        unsafe {
            let Some(fam_str) = cf_string(family) else { return };
            let keys = [kCTFontFamilyNameAttribute];
            let values = [fam_str.0];
            let dict = CFDictionaryCreate(
                std::ptr::null(),
                keys.as_ptr(),
                values.as_ptr(),
                1,
                std::ptr::null(),
                std::ptr::null(),
            );
            if dict.is_null() {
                return;
            }
            let dict_owned = CfOwned(dict);
            let desc = CTFontDescriptorCreateWithAttributes(dict);
            if desc.is_null() {
                return;
            }
            let desc_owned = CfOwned(desc);
            let arr = CTFontDescriptorCreateMatchingFontDescriptors(desc, std::ptr::null());
            if arr.is_null() {
                return;
            }
            let arr_owned = CfOwned(arr);
            let count = CFArrayGetCount(arr).min(64);
            for i in 0..count {
                let item = CFArrayGetValueAtIndex(arr, i);
                let font = CTFontCreateWithFontDescriptor(item as CTFontDescriptorRef, 0.0, std::ptr::null());
                if !font.is_null() {
                    // Verify family really matched (avoid system fallback masquerading).
                    let fam_match = font_family_and_ps(font)
                        .map(|(f, _)| families_match(&f, "", family))
                        .unwrap_or(false);
                    if fam_match {
                        out.push(font);
                    } else {
                        CFRelease(font);
                    }
                }
            }
            drop((arr_owned, desc_owned, dict_owned));
        }
    }

    pub fn discover(locale: &str) -> Vec<DiscoveredFace> {
        let mut out = Vec::new();
        // System UI font (variable SFNS on macOS) + bold variant if available.
        for ui_type in [2u32, 0u32] {
            if let Some(f) = system_ui_font(locale, ui_type) {
                add_font_face("ui", f, &mut out);
                unsafe { CFRelease(f) };
                break;
            }
        }
        // Static UI bold companion for non-variable UI fonts.
        if let Some(first_ui) = out.iter().find(|f| f.role == "ui") {
            if !first_ui.info.variable {
                let mut bolds = Vec::new();
                matching_family_fonts(&first_ui.info.family, &mut bolds);
                for b in bolds {
                    if let Some((_, ps)) = font_family_and_ps(b) {
                        if let Some(path) = font_url_path(b) {
                            if let Ok((index, info)) = find_face_in_file(&path, &ps) {
                                if info.weight >= 600 && info.weight <= 700 && !info.italic {
                                    let mut info_mut = info;
                                    info_mut.index = index;
                                    out.push(DiscoveredFace {
                                        role: "ui",
                                        path,
                                        face_index: index,
                                        info: info_mut,
                                    });
                                }
                            }
                        }
                    }
                    unsafe { CFRelease(b) };
                    if out.iter().filter(|f| f.role == "ui" && f.info.weight >= 600).count() >= 1 {
                        break;
                    }
                }
            }
        }

        let prefs = locale_display_cjk(locale);
        for fam in &prefs {
            let mut found = Vec::new();
            matching_family_fonts(fam, &mut found);
            let mut added = 0;
            for f in &found {
                if added >= 2 {
                    unsafe { CFRelease(*f) };
                    continue;
                }
                let before = out.len();
                add_font_face("cjk", *f, &mut out);
                if out.len() > before {
                    // Prefer regular weight first; matching_family_fonts order is arbitrary.
                    let info = &out[out.len() - 1].info;
                    if !info.variable && info.weight > 450 {
                        // Keep bold for later only after regular is seen.
                        out.pop();
                    } else {
                        added += 1;
                    }
                }
                unsafe { CFRelease(*f) };
            }
            // If no regular got added, take the best available non-italic from found.
            if added == 0 {
                for f in &found {
                    let before = out.len();
                    add_font_face("cjk", *f, &mut out);
                    if out.len() > before {
                        break;
                    }
                }
            }
            if out.iter().any(|f| f.role == "cjk") {
                break;
            }
        }

        // Deduplicate by (path, face_index) keeping first role occurrence.
        let mut dedup = Vec::new();
        for d in out {
            if !dedup
                .iter()
                .any(|x: &DiscoveredFace| x.path == d.path && x.face_index == d.face_index)
            {
                dedup.push(d);
            }
        }
        dedup
    }
}

#[cfg(target_os = "windows")]
mod platform {
    use super::*;

    type HKEY = isize;
    const HKEY_LOCAL_MACHINE: HKEY = 0x8000_0002u32 as i32 as isize;
    const HKEY_CURRENT_USER: HKEY = 0x8000_0001u32 as i32 as isize;
    const KEY_READ: u32 = 0x20019;
    const REG_SZ: u32 = 1;
    const ERROR_SUCCESS: i32 = 0;
    const ERROR_NO_MORE_ITEMS: i32 = 259;

    #[link(name = "advapi32")]
    extern "system" {
        fn RegOpenKeyExW(hkey: HKEY, subkey: *const u16, options: u32, sam: u32, result: *mut HKEY) -> i32;
        fn RegEnumValueW(
            hkey: HKEY,
            index: u32,
            value_name: *mut u16,
            value_name_len: *mut u32,
            reserved: *mut u32,
            value_type: *mut u32,
            data: *mut u8,
            data_len: *mut u32,
        ) -> i32;
        fn RegCloseKey(hkey: HKEY) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn GetWindowsDirectoryW(buffer: *mut u16, size: u32) -> u32;
    }

    fn wide(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    fn wide_to_string(v: &[u16]) -> String {
        let end = v.iter().position(|c| *c == 0).unwrap_or(v.len());
        String::from_utf16_lossy(&v[..end])
    }

    fn windows_fonts_dir() -> PathBuf {
        let mut buf = [0u16; 260];
        let n = unsafe { GetWindowsDirectoryW(buf.as_mut_ptr(), buf.len() as u32) };
        if n > 0 && (n as usize) < buf.len() {
            PathBuf::from(wide_to_string(&buf[..n as usize])).join("Fonts")
        } else {
            PathBuf::from(r"C:\Windows\Fonts")
        }
    }

    /// Read registered font values from HKLM and HKCU Fonts keys:
    /// value name like "Microsoft YaHei (TrueType)" -> filename or full path.
    fn registered_font_entries() -> Vec<(String, PathBuf)> {
        let mut out = Vec::new();
        let subkey = wide(r"SOFTWARE\Microsoft\Windows NT\CurrentVersion\Fonts");
        let fonts_dir = windows_fonts_dir();
        for root in [HKEY_LOCAL_MACHINE, HKEY_CURRENT_USER] {
            let mut handle: HKEY = 0;
            let rc = unsafe { RegOpenKeyExW(root, subkey.as_ptr(), 0, KEY_READ, &mut handle) };
            if rc != ERROR_SUCCESS {
                continue;
            }
            for idx in 0..20_000u32 {
                let mut name_buf = [0u16; 512];
                let mut name_len = name_buf.len() as u32;
                let mut vtype = 0u32;
                let mut data_buf = [0u8; 2048];
                let mut data_len = data_buf.len() as u32;
                let r = unsafe {
                    RegEnumValueW(
                        handle,
                        idx,
                        name_buf.as_mut_ptr(),
                        &mut name_len,
                        std::ptr::null_mut(),
                        &mut vtype,
                        data_buf.as_mut_ptr(),
                        &mut data_len,
                    )
                };
                if r == ERROR_NO_MORE_ITEMS {
                    break;
                }
                if r != ERROR_SUCCESS || vtype != REG_SZ {
                    continue;
                }
                let name = wide_to_string(&name_buf[..(name_len as usize).min(name_buf.len())]);
                let file_wide: Vec<u16> = data_buf[..(data_len as usize).min(data_buf.len())]
                    .chunks_exact(2)
                    .map(|p| u16::from_le_bytes([p[0], p[1]]))
                    .collect();
                let file_str = wide_to_string(&file_wide);
                if file_str.is_empty() {
                    continue;
                }
                let file_path = PathBuf::from(&file_str);
                let full = if file_path.is_absolute() {
                    file_path
                } else {
                    fonts_dir.join(&file_path)
                };
                out.push((name, full));
            }
            unsafe { RegCloseKey(handle) };
        }
        out
    }

    fn strip_registry_suffix(name: &str) -> &str {
        name.strip_suffix(" (TrueType)")
            .or_else(|| name.strip_suffix(" (OpenType)"))
            .or_else(|| name.strip_suffix(" (All res)"))
            .unwrap_or(name)
    }

    pub fn discover(locale: &str) -> Vec<DiscoveredFace> {
        let mut out = Vec::new();
        let entries = registered_font_entries();
        let ui_prefs = ["Segoe UI"];
        let cjk_prefs = locale_display_cjk(locale);

        for (role, prefs, max_per) in [
            ("ui", ui_prefs.as_slice(), 2usize),
            ("cjk", cjk_prefs.as_slice(), 2usize),
        ] {
            for pref in prefs {
                let mut matched_paths: Vec<PathBuf> = Vec::new();
                for (reg_name, path) in &entries {
                    let family_name = strip_registry_suffix(reg_name);
                    if families_match(family_name, family_name, pref)
                        && !family_name.contains("Light")
                        && !family_name.contains("Italic")
                        && !family_name.contains("Bold")
                        && path.is_file()
                        && !matched_paths.contains(path)
                    {
                        matched_paths.push(path.clone());
                    }
                    if matched_paths.len() >= max_per {
                        break;
                    }
                }
                // Fallback to scanning fonts dir by file metadata when registry entry missing.
                let mut before = out.len();
                for path in matched_paths {
                    collect_face_matches(&path, &[*pref], &mut out, max_per);
                    for d in out.iter_mut().skip(before) {
                        d.role = role;
                    }
                    before = out.len();
                }
                if out.iter().filter(|d| d.role == role).count() == 0 {
                    scan_font_dirs(&[windows_fonts_dir()], &[*pref], &mut out, max_per);
                    for d in out.iter_mut().skip(before) {
                        d.role = role;
                    }
                }
                if out.iter().any(|d| d.role == role) {
                    break;
                }
            }
        }

        // Dedup by path + face index.
        let mut dedup: Vec<DiscoveredFace> = Vec::new();
        for d in out {
            if !dedup
                .iter()
                .any(|x| x.path == d.path && x.face_index == d.face_index)
            {
                dedup.push(d);
            }
        }
        dedup
    }
}

#[cfg(all(not(target_os = "macos"), not(target_os = "windows")))]
mod platform {
    use super::*;

    fn font_roots() -> Vec<PathBuf> {
        let mut roots = vec![
            PathBuf::from("/usr/share/fonts"),
            PathBuf::from("/usr/local/share/fonts"),
        ];
        if let Ok(home) = std::env::var("HOME") {
            let h = PathBuf::from(home);
            roots.push(h.join(".local/share/fonts"));
            roots.push(h.join(".fonts"));
        }
        roots
    }

    pub fn discover(locale: &str) -> Vec<DiscoveredFace> {
        let roots = font_roots();
        let mut out = Vec::new();
        // Pick Regular (400) non-italic candidates only for deterministic primary selection.
        let ui_prefs = ["Noto Sans", "Cantarell", "DejaVu Sans", "Liberation Sans", "Ubuntu"];
        for pref in ui_prefs {
            scan_font_dirs_filtered(&roots, pref, &mut out, "ui", 1);
            if out.iter().any(|d| d.role == "ui") {
                break;
            }
        }
        let prefs = locale_display_cjk(locale);
        for pref in prefs {
            scan_font_dirs_filtered(&roots, pref, &mut out, "cjk", 1);
            if out.iter().any(|d| d.role == "cjk") {
                break;
            }
        }
        out
    }

    fn scan_font_dirs_filtered(
        roots: &[PathBuf],
        family: &str,
        out: &mut Vec<DiscoveredFace>,
        role: &'static str,
        max_per: usize,
    ) {
        let mut seen = 0usize;
        let mut added = 0usize;
        for root in roots {
            walk_font_dir(root, 0, &mut seen, &mut |path| {
                if added >= max_per {
                    return;
                }
                let ext_ok = path
                    .extension()
                    .and_then(|s| s.to_str())
                    .map(|e| matches!(e.to_ascii_lowercase().as_str(), "ttf" | "otf" | "ttc"))
                    .unwrap_or(false);
                if !ext_ok {
                    return;
                }
                let Ok(bytes) = read_font_file(&path) else { return };
                let Ok(faces) = scan_faces(&bytes) else { return };
                let mut matching: Vec<&FaceInfo> = faces
                    .iter()
                    .filter(|f| !f.italic && families_match(&f.family, &f.post_script, family))
                    .collect();
                matching.sort_by_key(|f| (f.weight.abs_diff(400), f.index));
                for m in matching {
                    if added >= max_per {
                        break;
                    }
                    // Prefer plain regular family over Display/Mono/Cn subfamilies when possible.
                    if added == 0 && m.family != family && m.family.contains("Mono") {
                        continue;
                    }
                    out.push(DiscoveredFace {
                        role,
                        path: path.clone(),
                        face_index: m.index,
                        info: FaceInfo {
                            index: m.index,
                            family: m.family.clone(),
                            post_script: m.post_script.clone(),
                            weight: m.weight,
                            italic: m.italic,
                            variable: m.variable,
                        },
                    });
                    added += 1;
                }
            });
            if added >= max_per {
                break;
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Commands and testable inner functions
// ---------------------------------------------------------------------------

pub fn manifest_inner(locale: Option<String>) -> Result<Vec<FontCandidate>, String> {
    let locale = locale
        .filter(|s| s.len() <= 64 && s.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_'))
        .unwrap_or_else(|| "en-US".to_string());
    let discovered = platform::discover(&locale);
    let mut out = Vec::with_capacity(discovered.len());
    for d in discovered {
        if let Some(c) = candidate_from_face(d.role, d.path, &d.info) {
            out.push(c);
        }
    }
    Ok(out)
}

pub fn face_bytes_inner(id: String) -> Result<Vec<u8>, String> {
    face_bytes_for_id(&id)
}

#[tauri::command]
pub fn ktpane_font_system_manifest(locale: Option<String>) -> Result<Vec<FontCandidate>, String> {
    manifest_inner(locale)
}

#[tauri::command]
pub fn ktpane_font_system_face(id: String) -> Result<tauri::ipc::Response, String> {
    let bytes = face_bytes_inner(id)?;
    Ok(tauri::ipc::Response::new(bytes))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_mini_sfnt_with_magic(ps_name: &str, family: &str, weight: u16, magic: u32) -> Vec<u8> {
        // Build name table (platform 3, encoding 1, lang 0x0409 UTF-16BE).
        let utf16: Vec<u16> = family.encode_utf16().collect();
        let ps16: Vec<u16> = ps_name.encode_utf16().collect();
        let mut strings = Vec::new();
        let fam_off = 0u16;
        let ps_off = utf16.len() as u16 * 2;
        for u in &utf16 {
            strings.extend_from_slice(&u.to_be_bytes());
        }
        for u in &ps16 {
            strings.extend_from_slice(&u.to_be_bytes());
        }
        let count = 2u16;
        let string_off = 6 + count * 12;
        let mut name = Vec::new();
        name.extend_from_slice(&0u16.to_be_bytes());
        name.extend_from_slice(&count.to_be_bytes());
        name.extend_from_slice(&string_off.to_be_bytes());
        for (nid, len, off) in [(1u16, utf16.len() as u16 * 2, fam_off), (6, ps16.len() as u16 * 2, ps_off)] {
            name.extend_from_slice(&3u16.to_be_bytes());
            name.extend_from_slice(&1u16.to_be_bytes());
            name.extend_from_slice(&0x0409u16.to_be_bytes());
            name.extend_from_slice(&nid.to_be_bytes());
            name.extend_from_slice(&len.to_be_bytes());
            name.extend_from_slice(&off.to_be_bytes());
        }
        name.extend_from_slice(&strings);
        while name.len() % 4 != 0 {
            name.push(0);
        }

        let mut head = vec![0u8; 54];
        head[0..4].copy_from_slice(&0x0001_0000u32.to_be_bytes());
        let mut os2 = vec![0u8; 78];
        os2[4..6].copy_from_slice(&weight.to_be_bytes());
        os2[62..64].copy_from_slice(&0x40u16.to_be_bytes());

        let mut tables: Vec<([u8; 4], Vec<u8>)> = vec![
            (*b"OS/2", os2),
            (*b"head", head),
            (*b"name", name),
            (*b"test", vec![1, 2, 3, 4, 5]),
        ];
        tables.sort_by(|a, b| a.0.cmp(&b.0));
        let count = tables.len();
        let mut pow2 = 1usize;
        let mut entry_selector = 0u16;
        while pow2 * 2 <= count {
            pow2 *= 2;
            entry_selector += 1;
        }
        let search_range = (pow2 * 16) as u16;
        let range_shift = (count * 16) as u16 - search_range;
        let header_size = 12 + count * 16;
        let mut body = Vec::new();
        let mut records = Vec::new();
        let mut head_off = 0;
        for (tag, data) in &tables {
            let new_off = header_size + body.len();
            if tag == b"head" {
                head_off = new_off;
            }
            let sum = checksum(data);
            records.push((*tag, sum, new_off as u32, data.len() as u32));
            body.extend_from_slice(data);
            while body.len() % 4 != 0 {
                body.push(0);
            }
        }
        let mut out = Vec::new();
        out.extend_from_slice(&magic.to_be_bytes());
        out.extend_from_slice(&(count as u16).to_be_bytes());
        out.extend_from_slice(&search_range.to_be_bytes());
        out.extend_from_slice(&entry_selector.to_be_bytes());
        out.extend_from_slice(&range_shift.to_be_bytes());
        for (tag, sum, off, len) in records {
            out.extend_from_slice(&tag);
            out.extend_from_slice(&sum.to_be_bytes());
            out.extend_from_slice(&off.to_be_bytes());
            out.extend_from_slice(&len.to_be_bytes());
        }
        out.extend_from_slice(&body);
        let adj = 0xB1B0_AFBAu32.wrapping_sub(checksum(&out));
        out[head_off + 8..head_off + 12].copy_from_slice(&adj.to_be_bytes());
        out
    }

    fn make_mini_sfnt(ps_name: &str, family: &str, weight: u16) -> Vec<u8> {
        make_mini_sfnt_with_magic(ps_name, family, weight, 0x0001_0000)
    }

    #[test]
    fn extract_face_preserves_otto_magic_for_cff_faces() {
        let cff = make_mini_sfnt_with_magic("CffFace-Regular", "CffFace", 400, u32::from_be_bytes(*b"OTTO"));
        let ttc = make_ttc(&[cff.clone()]);
        let out = extract_face(&ttc, 0).unwrap();
        assert_eq!(&out[0..4], b"OTTO");
        assert_eq!(out, cff);
        assert_eq!(checksum(&out), 0xB1B0_AFBA);
    }

    fn make_ttc(faces: &[Vec<u8>]) -> Vec<u8> {
        let count = faces.len();
        let header_size = 12 + count * 4;
        let mut body = Vec::new();
        let mut offsets = Vec::new();
        for f in faces {
            let base = header_size + body.len();
            offsets.push(base as u32);
            // TTC table offsets are absolute from the start of the TTC file.
            let mut relocated = f.clone();
            let n_tables = be16(&relocated, 4).unwrap() as usize;
            for i in 0..n_tables {
                let off_pos = 12 + i * 16 + 8;
                let old = be32(&relocated, off_pos).unwrap();
                relocated[off_pos..off_pos + 4]
                    .copy_from_slice(&(old + base as u32).to_be_bytes());
            }
            body.extend_from_slice(&relocated);
            while body.len() % 4 != 0 {
                body.push(0);
            }
        }
        let mut out = Vec::new();
        out.extend_from_slice(b"ttcf");
        out.extend_from_slice(&0x0001_0000u32.to_be_bytes());
        out.extend_from_slice(&(count as u32).to_be_bytes());
        for o in offsets {
            out.extend_from_slice(&o.to_be_bytes());
        }
        out.extend_from_slice(&body);
        out
    }

    #[test]
    fn ttc_single_face_extraction_preserves_names_and_checksums() {
        let f0 = make_mini_sfnt("TestRegular", "Test Family", 400);
        let f1 = make_mini_sfnt("TestBold", "Test Family", 700);
        let ttc = make_ttc(&[f0.clone(), f1.clone()]);

        let extracted0 = extract_face(&ttc, 0).unwrap();
        let extracted1 = extract_face(&ttc, 1).unwrap();
        assert_eq!(extracted0, f0, "extracted single face should match canonical standalone sfnt");
        assert_eq!(extracted1, f1);

        let info0 = scan_faces(&extracted0).unwrap().pop().unwrap();
        assert_eq!(info0.family, "Test Family");
        assert_eq!(info0.post_script, "TestRegular");
        assert_eq!(info0.weight, 400);

        // Full-file checksum with checkSumAdjustment populated equals 0xB1B0AFBA.
        assert_eq!(checksum(&extracted1), 0xB1B0_AFBA);

        assert!(extract_face(&ttc, 2).is_err());
        assert!(extract_face(&[0u8; 40], 0).is_err());
        let mut broken = ttc.clone();
        broken[0..4].copy_from_slice(b"wOFF");
        assert!(extract_face(&broken, 0).is_err());
    }

    #[test]
    fn opaque_registry_rejects_unissued_and_malformed_ids() {
        assert!(face_bytes_for_id("../../etc/passwd").is_err());
        assert!(face_bytes_for_id("/System/Library/Fonts/PingFang.ttc").is_err());
        assert!(face_bytes_for_id("sf999999999").is_err());
        assert!(face_bytes_for_id("").is_err());
    }

    #[cfg(target_os = "macos")]
    #[test]
    fn scan_faces_locates_distinct_sc_and_tc_faces_inside_pingfang_ttc() {
        let sc_cjk = manifest_inner(Some("zh-CN".into()))
            .unwrap()
            .into_iter()
            .find(|c| c.role == "cjk" && c.family.contains("PingFang SC"))
            .expect("PingFang SC candidate");
        let path = registry()
            .lock()
            .unwrap()
            .by_id
            .get(&sc_cjk.id)
            .unwrap()
            .path
            .clone();
        let raw = read_font_file(&path).unwrap();
        let faces = scan_faces(&raw).expect("scan raw TTC faces");
        assert!(faces.len() >= 6, "PingFang TTC should contain multiple regional faces, got {}", faces.len());
        let sc_idx = faces
            .iter()
            .find(|f| f.post_script == sc_cjk.post_script_name)
            .map(|f| f.index)
            .expect("SC face index by postscript");
        let tc_idx = faces
            .iter()
            .find(|f| families_match(&f.family, &f.post_script, "PingFang TC") && f.weight == 400)
            .map(|f| f.index)
            .expect("TC face index in same TTC");
        assert_ne!(sc_idx, tc_idx, "SC and TC must resolve to different face indices in TTC");
        let sc_sfnt = extract_face(&raw, sc_idx as usize).unwrap();
        let tc_sfnt = extract_face(&raw, tc_idx as usize).unwrap();
        assert_eq!(checksum(&sc_sfnt), 0xB1B0_AFBA);
        assert_eq!(checksum(&tc_sfnt), 0xB1B0_AFBA);
    }

    #[cfg(target_os = "macos")]
    #[test]
    fn macos_manifest_cjk_preferences_follow_locale_script_and_region() {
        let cases = [
            ("zh-CN", "PingFang SC"),
            ("zh-TW", "PingFang TC"),
            ("zh-HK", "PingFang HK"),
            ("zh-Hant-TW", "PingFang TC"),
            ("ja", "Hiragino Sans"),
            ("ko", "Apple SD Gothic Neo"),
        ];
        for (locale, expected) in cases {
            let list = manifest_inner(Some(locale.into())).unwrap();
            let cjk = list
                .iter()
                .find(|c| c.role == "cjk")
                .unwrap_or_else(|| panic!("missing cjk candidate for {locale}"));
            assert!(
                cjk.family.contains(expected),
                "locale {locale} expected family containing {expected}, got {}",
                cjk.family
            );
            // Unknown/malicious locale strings must be sanitized, never panic.
            assert!(manifest_inner(Some("zh-CN\"; DROP".into())).is_ok());
            assert!(manifest_inner(Some("x".repeat(500))).is_ok());
        }
    }

    #[cfg(target_os = "macos")]
    #[test]
    fn macos_coretext_discovers_and_extracts_pingfang_sc_face() {
        let candidates = manifest_inner(Some("zh-CN".into())).expect("manifest ok");
        assert!(!candidates.is_empty(), "expected at least system UI candidate");
        assert!(candidates.iter().all(|c| !c.family.is_empty() && c.post_script_name.starts_with(|ch: char| ch.is_alphanumeric() || ch == '.')));
        let cjk = candidates
            .iter()
            .find(|c| c.role == "cjk" && c.family.contains("PingFang SC"))
            .or_else(|| candidates.iter().find(|c| c.role == "cjk"));
        let Some(cjk) = cjk else {
            panic!("expected CJK candidate on macOS: {candidates:?}");
        };
        assert!(cjk.family.contains("PingFang"), "expected PingFang CJK, got {}", cjk.family);

        let bytes = face_bytes_inner(cjk.id.clone()).expect("extract face bytes");
        assert_eq!(checksum(&bytes), 0xB1B0_AFBA, "checksum adjustment must be valid");
        assert_eq!(
            &bytes[0..4],
            b"OTTO",
            "PingFang is a CFF font and must keep OTTO sfntVersion"
        );
        let faces = scan_faces(&bytes).expect("extracted must be valid single-face sfnt");
        assert_eq!(faces.len(), 1, "extracted face must be standalone (not TTC)");
        assert_eq!(faces[0].post_script, cjk.post_script_name);
        assert!(bytes.len() < 40 * 1024 * 1024, "single face should be far smaller than 75MB TTC");

        // Serve the same id twice from cache with identical bytes.
        let again = face_bytes_inner(cjk.id.clone()).unwrap();
        assert_eq!(bytes, again);

        if std::env::var_os("KTPANE_FONT_TEST_DUMP").is_some() {
            let dir = std::env::temp_dir().join("ktpane-font-host-dump");
            let _ = fs::create_dir_all(&dir);
            fs::write(dir.join("cjk-sc.otf"), &bytes).unwrap();
            for ui in candidates.iter().filter(|c| c.role == "ui") {
                if let Ok(b) = face_bytes_inner(ui.id.clone()) {
                    fs::write(dir.join(format!("ui-{}.otf", ui.weight)), b).unwrap();
                }
            }
        }
    }
}
