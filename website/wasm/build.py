"""Build a static Showcase from the same allowlisted Kotlin sources as the CLI."""

import json
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

if __package__:
    from . import catalog
else:
    import catalog

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
WORK = Path(os.environ.get("KTPANE_SITE_WASM") or ROOT / "target/website-wasm").resolve()
PROJECT = WORK / "project"
RES = PROJECT / "webApp/composeResources/files"
RELEASE = PROJECT / "build/tasks/_webApp_buildWasmJsAppWasmJsRelease"
OUTPUT = WORK / "showcase"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, str):
        data = data.encode()
    if not path.exists() or path.read_bytes() != data:
        path.write_bytes(data)


def compile_wasm():
    items = catalog.read(ROOT / "templates/showcase/webApp/src")
    files = catalog.project_files(items)
    source = catalog.source_id(files)
    files["webApp/src/WebsiteSource.kt"] = (
        f'package dev.ktpane.app\n\ninternal const val previewSource = "{source}"\n'
    )
    for directory in ("webApp", "ktpane-ui", "ktpane-sdk"):
        for file in (PROJECT / directory / "src").rglob("*.kt"):
            if file.relative_to(PROJECT).as_posix() not in files:
                raise ValueError(f"Unexpected Kotlin input {file}. Use a clean KTPANE_SITE_WASM directory.")
    for dest, data in files.items():
        write(PROJECT / dest, data)
    (PROJECT / "kotlin").chmod(0o755)
    count = sum(len(c["samples"]) for c in items.values())
    print(f"Generated {count} previews and {len(catalog.RECIPE_NAMES)} recipes.", flush=True)
    cmd = [PROJECT / ("kotlin.bat" if os.name == "nt" else "kotlin")]
    if cache := os.environ.get("KTPANE_KOTLIN_CACHE_DIR"):
        cmd.append(f"--shared-cache-dir={Path(cache).resolve()}")
    subprocess.run([*cmd, "build", "-m", "webApp", "--variant", "release"], cwd=PROJECT, check=True)
    return source


def uint32(buf, pos):
    """Read one unsigned LEB128 section length."""
    value = 0
    for shift in range(0, 35, 7):
        b = buf[pos]
        pos += 1
        value |= (b & 127) << shift
        if b < 128 and value <= 0xFFFFFFFF:
            return pos, value
    raise ValueError("Invalid Wasm length")


def lean_wasm(data):
    # Keep executable sections and Skiko's dylink metadata intact. Remove the
    # name section, which by itself takes several MB even for a Release build.
    if data[:8] != b"\0asm\x01\0\0\0":
        raise ValueError("Expected a Wasm module")
    result = bytearray(data[:8])
    pos = 8
    while pos < len(data):
        section = data[pos]
        body, size = uint32(data, pos + 1)
        end = body + size
        if end > len(data):
            raise ValueError("Truncated Wasm section")
        if section == 0:
            offset, length = uint32(data, body)
            if data[offset : offset + length] == b"name":
                pos = end
                continue
        part = data[pos:end]
        if section == 2:
            # Kotlin puts local paths in diagnostic string imports. Restrict
            # replacements to the compiler's file marker and keep UTF-8 byte
            # counts unchanged so import and section lengths remain valid.
            for module in ("webApp", "ktpane-ui", "ktpane-sdk"):
                marker = f"File '<{module}>".encode()
                for project in (str(PROJECT), PROJECT.as_posix()):
                    path = project.encode()
                    alias = b"/build/ktpane".ljust(len(path), b"_")
                    part = part.replace(marker + path, marker + alias)
        result.extend(part)
        pos = end
    return result


def package(dest, source):
    static = ROOT / "templates/base/web-static"
    # Only the ES module referenced in the import map belongs on the web.
    joda = "vendors/@js-joda/core"
    esm = f"{joda}/dist/js-joda.esm.js"
    loader = (RELEASE / "import-map-loader.js").read_text()
    raw = loader.split("JSON.stringify(", 1)[1].lstrip()
    imports, _ = json.JSONDecoder().raw_decode(raw)
    if imports != {"imports": {"@js-joda/core": "./" + esm}}:
        raise ValueError("Update the vendor allowlist for the new Kotlin import map")
    inline = json.dumps(imports, separators=(",", ":")).replace("<", "\\u003c")
    html = (static / "index.html").read_text()
    html = html.replace('<html lang="en">', '<html lang="zh-CN">')
    html = html.replace(
        '<script src="import-map-loader.js"></script>',
        f'<script type="importmap">{inline}</script>',
    )
    html = html.replace("Loading __KTPANE_TITLE__…", "正在加载 KtPane UI…")
    write(dest / "boot.mjs", (HERE / "boot.mjs").read_bytes())
    write(dest / "ktpane.css", (static / "ktpane.css").read_bytes())
    for name, path in catalog.MEDIA.items():
        write(dest / "media" / name, path.read_bytes())
    for name in ("ktpane.mjs", "compose-ime.mjs", "media.mjs"):
        write(dest / name, (ROOT / "runtime/web" / name).read_bytes())
    for name in ("LICENSE", "NOTICE"):
        write(dest / "licenses/ktpane" / name, (ROOT / name).read_bytes())
    for name in (
        "skiko.mjs",
        "webApp.mjs",
        "webApp.js-builtins.mjs",
        "webApp.import-object.mjs",
        esm,
        f"{joda}/LICENSE",
    ):
        write(dest / name, (RELEASE / name).read_bytes())
    resources = Path("composeResources/webapp.generated.resources/files")
    font_root = static / "fonts"
    for path in sorted(font_root.rglob("*")):
        if path.is_file():
            write(dest / "fonts" / path.relative_to(font_root), path.read_bytes())
    for name in (
        "noto-sc.woff2", "noto-emoji.woff2", "noto-symbols.woff2", "noto-devanagari.woff2",
        "OFL.txt", "OFL-emoji.txt", "OFL-symbols.txt", "OFL-devanagari.txt",
        *sorted(catalog.EXAMPLE_FILES),
    ):
        if name.endswith(".kt"):
            name += ".txt"
        content = (RELEASE / resources / name).read_bytes()
        if content != (RES / name).read_bytes():
            raise ValueError(f"Stale Compose resource {name}")
        write(dest / resources / name, content)
    for name in ("webApp.wasm", "skiko.wasm"):
        write(dest / name, lean_wasm((RELEASE / name).read_bytes()))
    current = catalog.read(ROOT / "templates/showcase/webApp/src")
    if catalog.source_id(catalog.project_files(current)) != source:
        raise ValueError("Preview sources changed during compilation. Rebuild the website.")
    html = html.replace("<head>", '<head>\n  <meta http-equiv="Content-Security-Policy" content="media-src blob:">')
    tag = catalog.proof(source, dest)
    html = html.replace("</head>", f"  {tag}\n</head>")
    write(dest / "index.html", html.replace("__KTPANE_TITLE__", "KtPane UI · Showcase"))
    subprocess.run(
        [
            "node",
            "-e",
            """
        for (const file of ["webApp.wasm", "skiko.wasm"]) {
            if (!WebAssembly.validate(require("node:fs").readFileSync(file))) throw new Error(file)
        }
    """,
        ],
        cwd=dest,
        check=True,
    )

    markers = [
        str(ROOT).encode(),
        ROOT.as_posix().encode(),
        b"/Users/",
        b"/home/",
        b"/private/var/",
        b"file:///",
        b"localhost:",
        b"127.0.0.1:",
    ]
    for f in dest.rglob("*"):
        if f.is_file():
            data = f.read_bytes()
            if f.name == "skiko.mjs":
                # Emscripten creates a virtual home inside the browser's FS.
                data = data.replace(b'"/home/web_user"', b'""')
            if any(s in data for s in markers):
                raise ValueError(f"Review unexpected local path in {f.relative_to(dest)}")


def stage(source):
    # The last successful bundle survives an incomplete build or failed checks.
    with TemporaryDirectory(dir=WORK) as tmp:
        new = Path(tmp) / "new"
        old = Path(tmp) / "old"
        package(new, source)
        if OUTPUT.exists():
            OUTPUT.rename(old)
        try:
            new.rename(OUTPUT)
        except OSError:
            if old.exists():
                old.rename(OUTPUT)
            raise
    files = [p for p in OUTPUT.rglob("*") if p.is_file()]
    print(f"{OUTPUT} · {len(files)} files · {sum(p.stat().st_size for p in files):,} bytes")


if __name__ == "__main__":
    stage(compile_wasm())
