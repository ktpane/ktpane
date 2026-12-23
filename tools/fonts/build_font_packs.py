"""Build offline Noto Sans script packs for KtPane web-static distribution.

Maintainer tool, not embedded into the ktpane CLI crate. Requires fontTools,
brotli and uharfbuzz. Pins Google Fonts to COMMIT and verifies every downloaded
file against its git blob sha1 from the GitHub git tree before subsetting.

Outputs (deterministic given pinned fontTools/brotli/uharfbuzz):
  templates/base/web-static/fonts/noto-sans-latin.woff2
  templates/base/web-static/fonts/noto-sans-<script>.woff2
  templates/base/web-static/fonts/cjk-{tc,hk,jp,kr}.woff2
  templates/base/web-static/fonts/licenses/<id>-OFL.txt
  templates/base/web-static/fonts/catalog.json
  docs/fonts-provenance.json
"""

from concurrent.futures import ThreadPoolExecutor, as_completed
from hashlib import sha1, sha256
from io import BytesIO
import json
import os
from pathlib import Path
import re
import sys
import unicodedata as pyunicodedata
import urllib.parse
import urllib.request

from fontTools import unicodedata as u
from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables.otBase import USE_HARFBUZZ_REPACKER
from fontTools.varLib.instancer import instantiateVariableFont
import uharfbuzz as hb

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "templates/base/web-static/fonts"
LICENSES = OUT / "licenses"
PROVENANCE = ROOT / "docs/fonts-provenance.json"
WORK = Path(os.environ.get("KTPANE_FONT_WORK", "/tmp/ktpane-font-build"))
SRC_CACHE = WORK / "src"
COMMIT = "ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9"
RAW = f"https://raw.githubusercontent.com/google/fonts/{COMMIT}/"

SKIP_DIRS = {
    "notosans", "notosanssc", "notosanstc", "notosanshk", "notosansjp", "notosanskr",
    "notosansdisplay", "notosansmono", "notosansmath", "notosanssymbols",
    "notosanssymbols2", "notosansnko_todelist",
}
SKIP_SUFFIXES = ("ui", "unjoined", "looped")
# "Kikakui" ends in "ui" by name, not as a UI-variant suffix.
KEEP_UI_SUFFIX_DIRS = {"notosansmendekikakui"}

CJK_PACKS = [
    ("cjk-tc", "notosanstc", "CJK TC", "tw"),
    ("cjk-hk", "notosanshk", "CJK HK", "hk"),
    ("cjk-jp", "notosansjp", "CJK JP", "jp"),
    ("cjk-kr", "notosanskr", "CJK KR", "kr"),
]

# Self-contained copies of the four bundled offline fonts. They live under
# web-static/fonts so blank consumer apps and emoji/symbol recovery work without
# copying composeResources files; they are never embedded into Wasm.
BUNDLED_COPIES = [
    {
        "id": "cjk-sc",
        "font": "noto-sc.woff2",
        "license": "OFL.txt",
        "role": "cjk",
        "region": "sc",
        "scripts": ["Hani"],
    },
    {
        "id": "emoji",
        "font": "noto-emoji.woff2",
        "license": "OFL-emoji.txt",
        "role": "emoji",
        "region": None,
        "scripts": ["Zyyy"],
    },
    {
        "id": "symbols",
        "font": "noto-symbols.woff2",
        "license": "OFL-symbols.txt",
        "role": "symbols",
        "region": None,
        "scripts": ["Zyyy"],
    },
]
BUNDLED_DIR = ROOT / "examples/ime-lab/webApp/composeResources/files"

# Representative shaping strings per primary script code (space U+0020 is kept
# in every pack so samples with spaces shape in the subset font too).
SCRIPT_SAMPLES = {
    "Adlm": ["𞤲𞥋𞤢𞤣 𞤕𞤭𞥅"],
    "Arab": ["مرحبا بالعالم ١٢٣", "سلام دنیا"],
    "Armn": ["Բարև ձեզ աշխարհ"],
    "Beng": ["স্বাগতম বাংলা ক্ষ ষ্ট"],
    "Bopo": ["ㄅㄆㄇ"],
    "Cans": ["ᐊᓂᓂᐊ"],
    "Cher": ["ᏣᎳᎩ ᎠᏰᎵ"],
    "Deva": ["नमस्ते कि क्षि शक्ति हिन्दी १२३"],
    "Ethi": ["ሰላም ለዓለም ፍቅር"],
    "Geor": ["გამარჯობა საქართველო"],
    "Gujr": ["નમસ્તે ગુજરાતી ક્ષ જ્ઞ"],
    "Guru": ["ਸਤਿ ਸ੍ਰੀ ਅਕਾਲ ਪੰਜਾਬੀ ਕ੍ਰ ਟ੍ਰ"],
    "Hani": ["汉字骨直語"],
    "Hang": ["한국어 가나다라"],
    "Hira": ["ひらがな日本語"],
    "Kana": ["カタカナ日本語"],
    "Khmr": ["សួស្ដីភាសាខ្មែរ គ"],
    "Knda": ["ನಮಸ್ಕಾರ ಕನ್ನಡ ಕ್ಷ ಜ್ಞ"],
    "Laoo": ["ສະບາຍດີ ພາສາລາວ ກັ"],
    "Mlym": ["നമസ്കാരം മലയാളം ക്ഷ ജ്ഞ"],
    "Mong": ["ᠮᠣᠩᠭᠣᠯ ᠦᠰᠦᠭ"],
    "Mymr": ["မင်္ဂလာပါ မြန်မာ ေပါင်"],
    "Orya": ["ନମସ୍କାର ଓଡ଼ିଆ କ୍ଷ ଜ୍ଞ"],
    "Sinh": ["ආයුබෝවන් සිංහල ක්ෂ ඥ"],
    "Syrc": ["ܫܠܡܐ ܥܠܡܐ"],
    "Taml": ["வணக்கம் தமிழ் க்ஷ ஜ்ஞ"],
    "Telu": ["నమస్కారం తెలుగు క్ష జ్ఞ"],
    "Thaa": ["އަސްލާމް ވަލައްކުމް"],
    "Thai": ["สวัสดีชาวโลก ก็ เก้า ที่"],
    "Tibt": ["བཀྲ་ཤིས་བདེ་ལེགས།"],
    "Yiii": ["ꆈꌠ꒿ꋖ"],
    "Latn": ["Hello world 123", "Tiếng Việt — chữ viết có dấu", "Čeština žluťoučký kůň"],
    "Grek": ["Γειά σου Κόσμε Ελληνικά"],
    "Cyrl": ["Привет мир Съешь ещё этих мягких французских булок"],
}

ASCII_ALNUM = set(range(0x30, 0x3A)) | set(range(0x41, 0x5B)) | set(range(0x61, 0x7B))


def git_blob_sha1(data):
    return sha1(f"blob {len(data)}\0".encode() + data).hexdigest()


def load_tree():
    path = WORK / "tree.json"
    if not path.exists():
        url = f"https://api.github.com/repos/google/fonts/git/trees/{COMMIT}?recursive=1"
        path.write_bytes(urllib.request.urlopen(url, timeout=60).read())
    tree = json.loads(path.read_text())["tree"]
    return {e["path"]: e for e in tree if e.get("type") == "blob"}


TREE = None


def fetch(repo_path):
    entry = TREE[repo_path]
    cache = SRC_CACHE / repo_path
    if cache.is_file():
        data = cache.read_bytes()
        if git_blob_sha1(data) == entry["sha"]:
            return data
    cache.parent.mkdir(parents=True, exist_ok=True)
    url = RAW + urllib.parse.quote(repo_path)
    last = None
    for attempt in range(4):
        try:
            data = urllib.request.urlopen(url, timeout=90).read()
            got = git_blob_sha1(data)
            if got != entry["sha"]:
                raise RuntimeError(f"sha1 mismatch for {repo_path}: {got} != {entry['sha']}")
            cache.write_bytes(data)
            return data
        except Exception as exc:  # retry transient network errors
            last = exc
    raise RuntimeError(f"failed to download {repo_path}: {last}")


def parse_font_meta(text):
    name = re.search(r'^name:\s*"([^"]+)"', text, re.M).group(1)
    primary = re.search(r'^primary_script:\s*"([A-Z][a-z]{3})"', text, re.M)
    scripts = set()
    if primary:
        scripts.add(primary.group(1))
    for lang in re.findall(r'^languages:\s*"([^"]+)"', text, re.M):
        parts = lang.split("_")
        if len(parts) >= 2 and re.fullmatch(r"[A-Z][a-z]{3}", parts[1]):
            scripts.add(parts[1])
    # Pick normal 400 font entry (all instances of a variable TTF share filename).
    fonts = []
    for m in re.finditer(r"^fonts \{\n(.*?)^\}", text, re.S | re.M):
        block = m.group(1)
        fn = re.search(r'filename:\s*"([^"]+)"', block)
        st = re.search(r'style:\s*"([^"]+)"', block)
        wt = re.search(r"weight:\s*(\d+)", block)
        cp = re.search(r'copyright:\s*"([^"]+)"', block)
        if fn:
            fonts.append({
                "filename": fn.group(1),
                "style": st.group(1) if st else "normal",
                "weight": int(wt.group(1)) if wt else 400,
            })
    if not fonts:
        raise RuntimeError(f"no fonts block in {name}")
    normal = [f for f in fonts if f["style"] == "normal"]
    pool = normal or fonts
    exact = [f for f in pool if f["weight"] == 400]
    chosen = (exact or sorted(pool, key=lambda f: abs(f["weight"] - 400)))[0]
    return {"name": name, "scripts": sorted(scripts), "filename": chosen["filename"]}


def to_ranges(points):
    out = []
    for cp in sorted(points):
        if out and cp == out[-1][1] + 1:
            out[-1][1] = cp
        else:
            out.append([cp, cp])
    return [n for r in out for n in r]


def rename_font(font, family, commit):
    name = font["name"]
    for nid in (1, 2, 3, 4, 6, 16):
        name.removeNames(nameID=nid)
    ps = re.sub(r"[^A-Za-z0-9-]", "", family.replace(" ", ""))[:60]
    values = {
        1: family,
        2: "Regular",
        3: f"{ps}-400-{commit[:8]}",
        4: f"{family} Regular",
        6: f"KtPaneSans-{ps.split('KtPaneSans-')[-1] if ps.startswith('KtPaneSans-') else ps}",
        16: family,
    }
    values[6] = ("KtPaneSans-" + re.sub(r"[^A-Za-z0-9-]", "", family.removeprefix("KtPane Sans ")))[:63]
    for nid, value in values.items():
        name.setName(value, nid, 3, 1, 0x409)
        name.setName(value, nid, 1, 0, 0)
    if "OS/2" in font:
        font["OS/2"].usWeightClass = 400
        font["OS/2"].fsSelection = (font["OS/2"].fsSelection & ~0x21) | 0x40
    if "head" in font:
        font["head"].macStyle = 0


def shape_positions(sfnt_bytes, text):
    f = hb.Font(hb.Face(sfnt_bytes))
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    buf.flags = hb.BufferFlags.REMOVE_DEFAULT_IGNORABLES
    hb.shape(f, buf)
    glyphs = [g.codepoint for g in buf.glyph_infos]
    pos = [
        (g.cluster, p.x_advance, p.y_advance, p.x_offset, p.y_offset)
        for g, p in zip(buf.glyph_infos, buf.glyph_positions, strict=True)
    ]
    return glyphs, pos


def samples_for(scripts, cmap, pack_id):
    texts = []
    for s in scripts:
        texts.extend(SCRIPT_SAMPLES.get(s, []))
    # Keep samples whose non-space codepoints are all present in the subset cmap.
    usable = [t for t in texts if all(ord(c) == 0x20 or ord(c) in cmap for c in t)]
    if not usable:
        # Numerals, signs, fraction blocks and scripts newer than the host
        # Python's unicodedata (category Cn) still shape normally in HarfBuzz.
        letters = [
            cp for cp in sorted(cmap)
            if cp > 0x20 and cp != 0x25CC and pyunicodedata.category(chr(cp)) not in ("Cc", "Cf")
        ][:12]
        if letters:
            usable.append("".join(chr(cp) for cp in letters))
    return usable[:2]


def build_pack(spec):
    kind = spec["kind"]
    src_dir = spec["dir"]
    meta = parse_font_meta(fetch(f"ofl/{src_dir}/METADATA.pb").decode("utf-8"))
    ofl_bytes = fetch(f"ofl/{src_dir}/OFL.txt").replace(b"\r\n", b"\n")
    if b"SIL OPEN FONT LICENSE" not in ofl_bytes:
        raise RuntimeError(f"missing OFL text for {src_dir}")
    ttf_path = f"ofl/{src_dir}/{meta['filename']}"
    ttf_bytes = fetch(ttf_path)

    font = TTFont(BytesIO(ttf_bytes), recalcTimestamp=False)
    font.cfg[USE_HARFBUZZ_REPACKER] = False
    axes = {a.axisTag: a.defaultValue for a in font["fvar"].axes} if "fvar" in font else {}
    if "wght" in axes:
        axes["wght"] = 400
    if "wdth" in axes:
        axes["wdth"] = 100
    if axes:
        instantiateVariableFont(font, axes, inplace=True)
    # Also build an instanced (unsubsetted) reference font to compare shaping.
    ref_font = TTFont(BytesIO(ttf_bytes), recalcTimestamp=False)
    ref_font.cfg[USE_HARFBUZZ_REPACKER] = False
    ref_axes = {a.axisTag: a.defaultValue for a in ref_font["fvar"].axes} if "fvar" in ref_font else {}
    if "wght" in ref_axes:
        ref_axes["wght"] = 400
    if "wdth" in ref_axes:
        ref_axes["wdth"] = 100
    if ref_axes:
        instantiateVariableFont(ref_font, ref_axes, inplace=True)
    ref_font.flavor = None
    ref_buf = BytesIO()
    ref_font.save(ref_buf)
    ref_sfnt = ref_buf.getvalue()

    cmap_all = font.getBestCmap()
    source_cps = sorted(cmap_all.keys())
    if kind == "latin":
        scripts = ["Latn", "Grek", "Cyrl"]
        chosen = [
            cp for cp in source_cps
            if u.script(chr(cp)) in ("Latn", "Grek", "Cyrl")
            or (u.script(chr(cp)) == "Zinh" and (u.script_extension(chr(cp)) & {"Latn", "Grek", "Cyrl"}))
            or 0x300 <= cp <= 0x36F
        ]
        chosen = sorted(set(chosen) | set(range(0x20, 0x7F)) | set(range(0xA0, 0x100))
                        | set(range(0x2000, 0x2070)) | set(range(0x20A0, 0x20D0)) | {0xFEFF})
        family = "KtPane Sans Latin"
        role = "latin"
        file_name = "noto-sans-latin.woff2"
    elif kind == "cjk":
        scripts = meta["scripts"]
        region = spec["region"]
        def in_cjk(cp):
            if 0x2E80 <= cp <= 0x303F or 0x3400 <= cp <= 0x4DBF or 0x4E00 <= cp <= 0x9FFF or 0xF900 <= cp <= 0xFAFF:
                return True
            if 0x20000 <= cp <= 0x323AF:
                return True
            if region in ("tw", "hk") and (0x3100 <= cp <= 0x312F or 0x31A0 <= cp <= 0x31BF):
                return True
            if region == "jp" and (0x3040 <= cp <= 0x30FF or 0x31F0 <= cp <= 0x31FF or 0xFF66 <= cp <= 0xFF9F):
                return True
            if region == "kr" and (0x1100 <= cp <= 0x11FF or 0x3130 <= cp <= 0x318F or 0xAC00 <= cp <= 0xD7A3 or 0xA960 <= cp <= 0xA97C or 0xD7B0 <= cp <= 0xD7FB):
                return True
            return False
        chosen = sorted({cp for cp in source_cps if in_cjk(cp)} | {0x20, 0x25CC})
        family = f"KtPane Sans {spec['label']}"
        role = "cjk"
        file_name = f"{spec['id']}.woff2"
    else:
        S = set(meta["scripts"])
        # Never claim Latin/Greek/Cyrillic letters, ASCII digits or Hangul kana in script packs.
        forbidden_scripts = {"Latn", "Grek", "Cyrl", "Hang"}
        chosen = []
        for cp in source_cps:
            sc = u.script(chr(cp))
            if sc in S and sc not in forbidden_scripts:
                chosen.append(cp)
            elif sc == "Zinh" and (u.script_extension(chr(cp)) & S) and cp not in ASCII_ALNUM:
                chosen.append(cp)
        chosen = sorted(set(chosen))
        if len(chosen) < 16:
            # Numeral blocks like Mayan Numerals U+1D2E0..U+1D2F3 are classified as
            # Common (Zyyy). When a dense single block of Zyyy codepoints exists in
            # cp >= 0x1000, keep that densest run instead of general punctuation.
            zyyy = sorted({cp for cp in source_cps if cp >= 0x1000 and cp != 0xFEFF and u.script(chr(cp)) == "Zyyy"})
            runs = []
            for cp in zyyy:
                if runs and cp - runs[-1][-1] <= 8:
                    runs[-1].append(cp)
                else:
                    runs.append([cp])
            densest = max(runs, key=lambda r: (len(r), -r[0])) if runs else []
            if len(densest) >= 16:
                chosen = densest
        chosen = sorted(set(chosen) | {0x20, 0x25CC})
        scripts = meta["scripts"]
        label = spec.get("label") or meta["name"].removeprefix("Noto Sans ").removeprefix("Noto Serif ")
        family = f"KtPane Sans {label}"
        role = "script"
        file_name = f"noto-sans-{spec['id']}.woff2"

    if len(chosen) < 16:
        raise RuntimeError(f"{spec['id']}: too few codepoints after filter: {len(chosen)}")

    options = Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    subsetter = Subsetter(options)
    subsetter.populate(unicodes=chosen)
    subsetter.subset(font)
    rename_font(font, family, COMMIT)
    font.flavor = "woff2"
    out_buf = BytesIO()
    font.save(out_buf)
    pack_bytes = out_buf.getvalue()

    # Verify internal family name and legal copyright/OFL strings survived subset+rename.
    verify_tt = TTFont(BytesIO(pack_bytes))
    actual_family = verify_tt["name"].getDebugName(1)
    assert actual_family == family, (spec["id"], actual_family, family)
    assert verify_tt["name"].getDebugName(0), f"missing copyright in {spec['id']}"

    final_cmap = verify_tt.getBestCmap()
    # ASCII letters/digits never claimed by non-latin packs.
    if role in ("script", "cjk"):
        bad_ascii = [cp for cp in ASCII_ALNUM if cp in final_cmap]
        assert not bad_ascii, (spec["id"], bad_ascii[:10])

    samples = samples_for(scripts if kind != "latin" else ["Latn", "Grek", "Cyrl"], final_cmap, spec["id"])
    if kind == "cjk":
        samples = {
            "tw": ["繁體中文骨直繪畫", "臺灣文字測試"],
            "hk": ["香港繁體字骨直", "粵語測試"],
            "jp": ["日本語骨直漢字", "ひらがなカタカナ"],
            "kr": ["한국어한글가나다라", "大韓民國測試"],
        }[spec["region"]]
        samples = [s for s in samples if all(ord(c) == 0x20 or ord(c) in final_cmap for c in s)]
    assert samples, f"{spec['id']}: no usable shaping sample"
    pack_sfnt_tt = TTFont(BytesIO(pack_bytes))
    pack_sfnt_tt.flavor = None
    pack_sfnt_buf = BytesIO()
    pack_sfnt_tt.save(pack_sfnt_buf)
    pack_sfnt = pack_sfnt_buf.getvalue()
    for text in samples:
        g_pack, p_pack = shape_positions(pack_sfnt, text)
        g_ref, p_ref = shape_positions(ref_sfnt, text)
        assert g_pack and all(g_pack), f"{spec['id']}: .notdef glyph in {text!r}: {g_pack}"
        assert len(p_pack) == len(p_ref), f"{spec['id']}: glyph count differs for {text!r}: {len(p_pack)} vs {len(p_ref)}"
        assert p_pack == p_ref, f"{spec['id']}: shaping positions differ from source for {text!r}"

    (OUT / file_name).write_bytes(pack_bytes)
    license_rel = f"licenses/{spec['id']}-OFL.txt"
    (LICENSES / f"{spec['id']}-OFL.txt").write_bytes(ofl_bytes)

    entry = {
        "id": spec["id"],
        "file": file_name,
        "bytes": len(pack_bytes),
        "sha256": sha256(pack_bytes).hexdigest(),
        "family": family,
        "role": role,
        "scripts": scripts if role != "cjk" else (["Hang"] if spec.get("region") == "kr" else ["Hani"]),
        "ranges": to_ranges(final_cmap.keys()),
    }
    if role == "cjk":
        entry["region"] = spec["region"]
    provenance = {
        "id": spec["id"],
        "source_dir": src_dir,
        "source_file": ttf_path,
        "source_sha256": sha256(ttf_bytes).hexdigest(),
        "ofl_path": f"ofl/{src_dir}/OFL.txt",
        "ofl_sha256": sha256(ofl_bytes).hexdigest(),
        "license_file": license_rel,
        "instanced_axes": axes,
        "renamed_to": family,
        "codepoints": len(final_cmap),
        "bytes": len(pack_bytes),
        "sha256": sha256(pack_bytes).hexdigest(),
        "shaping_samples": samples,
    }
    print(f"[ok] {spec['id']:28s} {len(final_cmap):6d} cp {len(pack_bytes)/1024:8.1f} KiB  {family}", flush=True)
    return entry, provenance


def build_bundled_pack(spec):
    font_bytes = (BUNDLED_DIR / spec["font"]).read_bytes()
    ofl_bytes = (BUNDLED_DIR / spec["license"]).read_bytes()
    font = TTFont(BytesIO(font_bytes))
    cmap = font.getBestCmap()
    family = font["name"].getDebugName(16) or font["name"].getDebugName(1)
    file_name = f"{spec['id']}.woff2"
    (OUT / file_name).write_bytes(font_bytes)
    license_rel = f"licenses/{spec['id']}-OFL.txt"
    (LICENSES / f"{spec['id']}-OFL.txt").write_bytes(ofl_bytes)
    entry = {
        "id": spec["id"],
        "file": file_name,
        "bytes": len(font_bytes),
        "sha256": sha256(font_bytes).hexdigest(),
        "family": family,
        "role": spec["role"],
        "scripts": spec["scripts"],
        "ranges": to_ranges(cmap.keys()),
    }
    if spec["role"] == "cjk":
        entry["region"] = spec["region"]
    provenance = {
        "id": spec["id"],
        "bundled_copy_of": f"examples/ime-lab/webApp/composeResources/files/{spec['font']}",
        "source_sha256": sha256(font_bytes).hexdigest(),
        "ofl_path": f"examples/ime-lab/webApp/composeResources/files/{spec['license']}",
        "ofl_sha256": sha256(ofl_bytes).hexdigest(),
        "license_file": license_rel,
        "instanced_axes": {},
        "renamed_to": family,
        "codepoints": len(cmap),
        "bytes": len(font_bytes),
        "sha256": sha256(font_bytes).hexdigest(),
        "shaping_samples": [],
    }
    print(f"[ok] {spec['id']:28s} {len(cmap):6d} cp {len(font_bytes)/1024:8.1f} KiB  (bundled copy)", flush=True)
    return entry, provenance


def build_specs():
    specs = [{"kind": "latin", "id": "latin", "dir": "notosans", "region": None}]
    for pack_id, src_dir, label, region in CJK_PACKS:
        specs.append({"kind": "cjk", "id": pack_id, "dir": src_dir, "label": label, "region": region})
    dirs = sorted({p.split("/")[1] for p in TREE if p.startswith("ofl/notosans") and p.count("/") == 2})
    for d in dirs:
        short = d.removeprefix("notosans").lower()
        if d in SKIP_DIRS or not short:
            continue
        if d not in KEEP_UI_SUFFIX_DIRS and any(d.endswith(suf) for suf in SKIP_SUFFIXES):
            continue
        # Keep base syriac only from syriac/syriaceastern/syriacwestern (distinct styles are small).
        specs.append({"kind": "script", "id": short, "dir": d, "region": None})
    # Scripts that only have a Noto Serif (not Noto Sans) family at COMMIT; both are SIL OFL 1.1.
    specs.append({"kind": "script", "id": "tibetan", "dir": "notoseriftibetan", "label": "Tibetan", "region": None})
    specs.append({"kind": "script", "id": "yezidi", "dir": "notoserifyezidi", "label": "Yezidi", "region": None})
    return specs


def main():
    global TREE
    WORK.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    LICENSES.mkdir(parents=True, exist_ok=True)
    TREE = load_tree()
    specs = build_specs()
    only = sys.argv[1].split(",") if len(sys.argv) > 1 else None
    if only:
        specs = [s for s in specs if s["id"] in only]
    bundled = [
        {"kind": "bundled", **b}
        for b in BUNDLED_COPIES
        if not only or b["id"] in only
    ]
    print(f"Building {len(specs)} packs from {COMMIT} plus {len(bundled)} bundled copies ...", flush=True)
    entries = {}
    provenance = {}
    errors = []
    with ThreadPoolExecutor(max_workers=8) as pool:
        futures = {pool.submit(build_pack, s): s["id"] for s in specs}
        futures.update({pool.submit(build_bundled_pack, b): b["id"] for b in bundled})
        for fut in as_completed(futures):
            pid = futures[fut]
            try:
                entry, prov = fut.result()
                entries[pid] = entry
                provenance[pid] = prov
            except Exception as exc:
                errors.append((pid, repr(exc)))
                print(f"[FAIL] {pid}: {exc!r}", flush=True)

    if errors:
        print(f"{len(errors)} packs failed:", errors, flush=True)
        sys.exit(1)

    # Partial smoke runs merge into the existing full catalog and provenance
    # instead of shrinking them to the requested subset.
    if only and (OUT / "catalog.json").is_file():
        existing = json.loads((OUT / "catalog.json").read_text(encoding="utf-8"))
        for item in existing.get("packs", []):
            entries.setdefault(item["id"], item)
    ordered = sorted(entries.values(), key=lambda e: e["id"])
    catalog = {
        "version": 1,
        "baseUrl": "fonts/",
        "packs": ordered,
    }
    (OUT / "catalog.json").write_text(
        json.dumps(catalog, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8"
    )
    if only and PROVENANCE.is_file():
        old_doc = json.loads(PROVENANCE.read_text(encoding="utf-8"))
        for item in old_doc.get("packs", []):
            provenance.setdefault(item["id"], item)
    if not only or provenance:
        doc = {
            "commit": COMMIT,
            "upstream": "https://github.com/google/fonts",
            "license": "SIL Open Font License 1.1",
            "reservedFontNamePolicy": (
                "Family names renamed to 'KtPane Sans <Script>' (name IDs 1/2/3/4/6/16) for both "
                "OFL Reserved Font Name compliance and deterministic runtime lookup; copyright "
                "(name ID 0) and full OFL.txt are preserved and paired per pack. "
                "Bundled offline copies (cjk-sc, emoji, symbols) keep their original family names "
                "and original OFL notices byte-for-byte."
            ),
            "subsetParameters": {
                "axes": "instantiateVariableFont wght=400 wdth=100 (when present)",
                "layout_features": ["*"],
                "name_IDs": ["*"],
                "name_languages": ["*"],
                "USE_HARFBUZZ_REPACKER": False,
                "flavor": "woff2",
                "toolVersions": {"fontTools": __import__("fontTools").version, "uharfbuzz": hb.__version__},
            },
            "packs": [provenance[k] for k in sorted(provenance)],
        }
        PROVENANCE.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    total = sum(e["bytes"] for e in ordered)
    cat_bytes = (OUT / "catalog.json").stat().st_size
    sync_cargo_include()
    print(f"TOTAL {len(ordered)} packs, {total/1024/1024:.2f} MiB woff2, catalog.json {cat_bytes/1024:.1f} KiB", flush=True)


def sync_cargo_include():
    """Keep package.include in Cargo.toml covering every web-static font file.

    build.rs only embeds files listed in Cargo.toml package.include, so newly
    added packs must be listed there or `ktpane new` would omit them.
    """
    cargo = ROOT / "Cargo.toml"
    text = cargo.read_text(encoding="utf-8")
    m = re.search(r"^include = \[(.*?)^\]", text, re.S | re.M)
    if not m:
        raise RuntimeError("package.include block not found in Cargo.toml")
    lines = m.group(1).splitlines()
    actual_fonts = sorted(
        "/templates/base/web-static/fonts/" + p.relative_to(OUT).as_posix()
        for p in OUT.rglob("*") if p.is_file()
    )
    font_idxs = [i for i, l in enumerate(lines) if '"/templates/base/web-static/fonts/' in l]
    font_lines = [f'    "{p}",' for p in actual_fonts]
    if font_idxs:
        insert_at = sum(1 for l in lines[:font_idxs[0]] if '"/templates/base/web-static/fonts/' not in l)
    else:
        anchor = next((i for i, l in enumerate(lines) if '"/templates/base/web-static/ktpane.css"' in l), len(lines) - 1)
        insert_at = anchor + 1
    kept = [l for l in lines if '"/templates/base/web-static/fonts/' not in l]
    out = kept[:insert_at] + font_lines + kept[insert_at:]
    new_text = text[:m.start(1)] + "\n".join(out) + "\n" + text[m.end(1):]
    if new_text != text:
        cargo.write_text(new_text, encoding="utf-8")
        print(f"[ok] synced Cargo.toml package.include ({len(actual_fonts)} font entries)", flush=True)


if __name__ == "__main__":
    main()
