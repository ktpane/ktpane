"""Build a static Showcase from the same allowlisted Kotlin sources as the CLI."""

import json
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import textwrap
import tomllib

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
WORK = ROOT / "target" / "website-wasm"
PROJECT = WORK / "project"
SRC = PROJECT / "webApp/src"
RES = PROJECT / "webApp/composeResources/files"
RELEASE = PROJECT / "build/tasks/_webApp_buildWasmJsAppWasmJsRelease"
OUTPUT = WORK / "showcase"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, str):
        data = data.encode()
    if not path.exists() or path.read_bytes() != data:
        path.write_bytes(data)


def templates():
    # Work only on copies in the ignored build directory. No Tauri host is needed.
    files = tomllib.loads((ROOT / "Cargo.toml").read_text())["package"]["include"]
    for entry in files:
        path = entry.removeprefix("/")
        if path in ("examples/ime-lab/kotlin", "examples/ime-lab/kotlin.bat"):
            dest = PROJECT / Path(path).name
        elif path.startswith("examples/ime-lab/webApp/composeResources/files/"):
            dest = RES / Path(path).name
        elif path.startswith("kotlin/") and "/tests/" not in path:
            dest = PROJECT / path.removeprefix("kotlin/")
        elif path.startswith("templates/showcase/webApp/src/"):
            dest = SRC / Path(path).name
        elif path == "templates/base/project.yaml" or path.startswith("templates/base/webApp/"):
            dest = PROJECT / path.removeprefix("templates/base/")
        else:
            continue
        data = (ROOT / path).read_bytes()
        if dest == SRC / "App.kt":
            # Hook the existing entry point and preserve the complete catalog.
            for old, new in [
                (
                    b"val initialDark = isSystemInDarkTheme()",
                    b"val initialDark = siteInitialDark()",
                ),
                (b"PaneTheme(dark) {", b"WebsiteShowcase(dark, controls) {"),
            ]:
                if data.count(old) != 1:
                    raise ValueError("Review the Showcase entry point before updating this adapter")
                data = data.replace(old, new)
        write(dest, data)
        if dest.name.endswith("Examples.kt"):
            write(RES / (dest.name + ".txt"), data)
    (PROJECT / "kotlin").chmod(0o755)
    write(SRC / "WebsiteShowcase.kt", (HERE / "WebsiteShowcase.kt").read_bytes())
    names = re.findall(r'Control\("(\w+)",', (SRC / "App.kt").read_text())
    if not names or len(names) != len(set(names)):
        raise ValueError("The Showcase must have unique component names")
    return names


def samples(names):
    snippets = {}
    for path in sorted((HERE.parent / "data").glob("*.json")):
        for name, item in json.loads(path.read_text(encoding="utf-8")).items():
            if name not in names or name in snippets:
                raise ValueError(f"Unexpected or duplicate component {name} in {path}")
            snippets[name] = {"usage": item["usage"]}
            for i, example in enumerate(item["examples"]):
                snippets[name][str(i)] = example["code"]
    if missing := set(names) - snippets.keys():
        raise ValueError(f"Missing documentation samples for {sorted(missing)}")

    out = [
        """package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun WebsiteSample(item: Control, sample: String) {
    when (item.name + "/" + sample) {"""
    ]
    functions = []
    for name, by_id in snippets.items():
        for key, code in by_id.items():
            if not isinstance(code, str) or not code.strip():
                raise ValueError(f"Missing Kotlin code for {name}/{key}")
            fn = f"{name}_sample_{key}"
            out.append(f'        "{name}/{key}" -> {fn}()')
            functions.append(
                f"@Composable\nprivate fun {fn}() {{\n{textwrap.indent(code, '    ')}\n}}\n"
            )
    out.extend(["        else -> item.preview(false)", "    }", "}", ""])
    write(SRC / "WebsiteSamples.kt", "\n".join(out + functions))
    print(
        f"Generated {len(functions)} documentation samples alongside {len(names)} demos.",
        flush=True,
    )


def recipes():
    entries = []
    for path in sorted((HERE.parent / "recipes").glob("*.kt")):
        name = path.stem
        if not re.fullmatch(r"[A-Z]\w*", name) or f"fun {name}()" not in path.read_text():
            raise ValueError(f"Missing standalone recipe entry in {path}")
        write(SRC / path.name, path.read_bytes())
        entries.append(f'        "{name}" -> {name}()')
    write(
        SRC / "WebsiteRecipes.kt",
        """package dev.ktpane.app

import androidx.compose.runtime.Composable

@Composable
internal fun WebsiteRecipe(name: String) {
    when (name) {
"""
        + "\n".join(entries)
        + "\n    }\n}\n",
    )


def compile_wasm():
    samples(templates())
    recipes()
    cmd = [PROJECT / ("kotlin.bat" if os.name == "nt" else "kotlin")]
    if cache := os.environ.get("KTPANE_KOTLIN_CACHE_DIR"):
        cmd.append(f"--shared-cache-dir={Path(cache).resolve()}")
    subprocess.run([*cmd, "build", "-m", "webApp", "--variant", "release"], cwd=PROJECT, check=True)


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


def package(dest):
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
    write(dest / "index.html", html.replace("__KTPANE_TITLE__", "KtPane UI · Showcase"))
    write(dest / "boot.mjs", (HERE / "boot.mjs").read_bytes())
    write(dest / "ktpane.css", (static / "ktpane.css").read_bytes())
    for name in ("ktpane.mjs", "compose-ime.mjs"):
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
    for name in (
        "noto-sc.woff2", "noto-emoji.woff2", "noto-symbols.woff2",
        "OFL.txt", "OFL-emoji.txt", "OFL-symbols.txt",
        *[f.name for f in SRC.glob("*Examples.kt")],
    ):
        if name.endswith(".kt"):
            name += ".txt"
        content = (RELEASE / resources / name).read_bytes()
        if content != (RES / name).read_bytes():
            raise ValueError(f"Stale Compose resource {name}")
        write(dest / resources / name, content)
    for name in ("webApp.wasm", "skiko.wasm"):
        write(dest / name, lean_wasm((RELEASE / name).read_bytes()))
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


def stage():
    # The last successful bundle survives an incomplete build or failed checks.
    with TemporaryDirectory(dir=WORK) as tmp:
        new = Path(tmp) / "new"
        old = Path(tmp) / "old"
        package(new)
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
    compile_wasm()
    stage()
