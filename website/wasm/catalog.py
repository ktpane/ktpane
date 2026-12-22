"""One checked catalog for static code panels and the compiled preview dispatcher."""

from hashlib import sha256
import json
from pathlib import Path
import re
import textwrap
import tomllib

WEBSITE = Path(__file__).resolve().parents[1]
ROOT = WEBSITE.parent
PACKAGE = tomllib.loads((ROOT / "Cargo.toml").read_text())["package"]
RECIPE_NAMES = (
    "ChartStates", "CommandCenter", "ContainerLab", "Dashboard", "EditorPreview",
    "FileExplorer", "Preferences", "ThemeStudio", "UnsavedChanges",
)
VERSION = PACKAGE["version"]
MEDIA = {
    Path(entry).name: ROOT / entry.removeprefix("/")
    for entry in PACKAGE["include"]
    if entry.startswith("/templates/showcase/web-static/media/")
}
EXAMPLE_FILES = {
    Path(f).name
    for f in PACKAGE["include"]
    if f.startswith("/templates/showcase/webApp/src/") and f.endswith("Examples.kt")
}
SAMPLE_IMPORTS = """import androidx.compose.foundation.*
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
import kotlinx.coroutines.launch"""


def examples(path):
    # Same convention as ExamplePage.kt. Only top-level composables from
    # reviewed example files, including any private helper they call.
    source = path.read_text(encoding="utf-8")
    imports = "\n".join(line for line in source.splitlines() if line.startswith("import "))
    public, helpers = {}, {}
    for block in source.split("\n@Composable\n")[1:]:
        body, end, _ = block.partition("\n}")
        symbol = re.match(r"(private )?fun (\w+)\(", body)
        if not symbol or not end:
            raise ValueError(f"Unsupported example declaration in {path}")
        name = symbol[2]
        if name in public or name in helpers:
            raise ValueError(f"Duplicate example function {name} in {path}")
        functions = helpers if symbol[1] else public
        functions[name] = "@Composable\n" + body + end
    for name, example in public.items():
        if not name.endswith("Example"):
            raise ValueError(f"Unexpected public example {name} in {path}")
        parts = [example]
        remaining = helpers.copy()
        while key := next((k for k in remaining if any(k + "(" in p for p in parts)), None):
            parts.append(remaining.pop(key))
        yield name.removesuffix("Example"), (imports, "\n\n".join(parts))


def _unique_keys(pairs):
    # json.loads silently keeps the last duplicate within one file.
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate catalog key {key}")
        result[key] = value
    return result


def read(src):
    controls = (src / "App.kt").read_text(encoding="utf-8")
    meta = re.findall(
        r'Control\("(\w+)", "(\w+)", "[^"]+", "([^"]+)",\s+"([^"]+)",\s+"[^"]+"\)\s+\{ (\w+)Example\(it\) }',
        controls,
    )
    names = {row[0] for row in meta}
    if not names or len(names) != len(meta) or len(meta) != controls.count('Control("'):
        raise ValueError("Malformed or duplicate Showcase control")
    if {group + "Examples.kt" for _, group, *_ in meta} != EXAMPLE_FILES:
        raise ValueError("Showcase group names disagree with Cargo.toml")
    sources = {}
    for file in sorted(EXAMPLE_FILES):
        if not (src / file).is_file():
            raise ValueError(f"Missing Showcase source {file}")
        for name, code in examples(src / file):
            if name in sources:
                raise ValueError(f"Duplicate Showcase example {name}")
            sources[name] = (file, *code)

    docs = {}
    for path in sorted((WEBSITE / "data").glob("*.json")):
        items = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=_unique_keys)
        if overlap := docs.keys() & items.keys():
            raise ValueError(f"Duplicate component {overlap} in {path}")
        for item in items.values():
            item["docs_path"] = path.relative_to(ROOT).as_posix()
        docs.update(items)
    if names != docs.keys() or names != sources.keys():
        raise ValueError(f"Unmatched docs {names ^ docs.keys()} or examples {names ^ sources.keys()}")
    for name, group, en, hint, target in meta:
        file, imports, body = sources[name]
        if file != f"{group}Examples.kt" or target != name:
            raise ValueError(f"Wrong Showcase group or preview target for {name}")
        item = docs[name]
        samples = {"": body, "usage": item["usage"]}
        samples.update({str(i): ex["code"] for i, ex in enumerate(item["examples"])})
        digests = {}
        for key, code in samples.items():
            if not isinstance(code, str) or not code.strip():
                raise ValueError(f"Missing Kotlin code for {name}/{key}")
            full = (SAMPLE_IMPORTS if key else imports) + "\n\n" + code
            digests[key] = sha256(full.encode()).hexdigest()
        item.update(
            group=group,
            example_path=file,
            en=en,
            hint=hint,
            body=body,
            imports=imports,
            sample_imports=SAMPLE_IMPORTS,
            samples=samples,
            digests=digests,
        )
    return docs


def dispatch(items):
    out = [
        "package dev.ktpane.app\n",
        SAMPLE_IMPORTS,
        f'\ninternal const val previewVersion = "{VERSION}"\n',
        "@Composable",
        "internal fun WebsiteSample(item: Control, sample: String, still: Boolean) {",
        '    when (item.name + "/" + sample) {',
    ]
    functions = []
    for name, item in items.items():
        for key, code in item["samples"].items():
            if key:
                fn = f"{name}_sample_{key}"
                call = f"{fn}()"
                functions.append(
                    f"@Composable\nprivate fun {fn}() {{\n{textwrap.indent(code, '    ')}\n}}\n"
                )
            elif name == "PaneLiveLineChart":
                call = "PaneLiveLineChartExample(simulate = !still)"
            else:
                call = "item.preview(false)"
            digest = item["digests"][key]
            out.append(
                f'        "{name}/{key}" -> {{ {call}\n'
                f'            PreviewIdentity("{name}", "{key}", "{digest}") }}'
            )
    out.extend(["        else -> MissingPreview()", "    }", "}", ""])
    return "\n".join(out + functions)


def recipes():
    # Keep unreviewed .kt files out of the public bundle.
    result = {}
    for name in RECIPE_NAMES:
        path = WEBSITE / "recipes" / (name + ".kt")
        text = path.read_text(encoding="utf-8")
        if text.count(f"\nfun {name}() {{") != 1:
            raise ValueError(f"Missing standalone recipe entry in {path}")
        result[name] = text
    return result


def recipe_dispatch(sources):
    out = [
        "package dev.ktpane.app\n",
        "import androidx.compose.runtime.Composable\n",
        "@Composable",
        "internal fun WebsiteRecipe(name: String) {",
        "    when (name) {",
    ]
    for name, code in sources.items():
        digest = sha256(code.encode()).hexdigest()
        out.append(f'        "{name}" -> {{ {name}()\n            PreviewIdentity("{name}", "", "{digest}") }}')
    return "\n".join(out + ["        else -> MissingPreview()", "    }", "}", ""])


def template_files():
    """Paths in the CLI-created project mapped to original, reviewed sources."""
    for entry in PACKAGE["include"]:
        path = entry.removeprefix("/")
        if path in ("examples/ime-lab/kotlin", "examples/ime-lab/kotlin.bat") or path.startswith(
            "examples/ime-lab/webApp/composeResources/files/"
        ):
            dest = path.removeprefix("examples/ime-lab/")
        elif path.startswith("kotlin/") and "/tests/" not in path:
            dest = path.removeprefix("kotlin/")
        elif path.startswith("templates/showcase/webApp/src/"):
            dest = path.removeprefix("templates/showcase/")
        elif path == "templates/base/project.yaml" or path.startswith("templates/base/webApp/"):
            dest = path.removeprefix("templates/base/")
        else:
            continue
        yield dest, ROOT / path


def project_files(items):
    files = {dest: path.read_bytes() for dest, path in template_files()}
    # Hook the existing entry point and preserve the complete offline catalog.
    app = files["webApp/src/App.kt"]
    for old, new in [
        (b"val initialDark = isSystemInDarkTheme()", b"val initialDark = siteInitialDark()"),
        (b"PaneTheme(dark) {", b"WebsiteShowcase(dark, controls) {"),
    ]:
        if app.count(old) != 1:
            raise ValueError("Review the Showcase entry point before updating this adapter")
        app = app.replace(old, new)
    files["webApp/src/App.kt"] = app
    for name in EXAMPLE_FILES:
        files[f"webApp/composeResources/files/{name}.txt"] = files[f"webApp/src/{name}"]
    sources = recipes()
    for name, text in sources.items():
        files[f"webApp/src/{name}.kt"] = text.encode()
    files["webApp/src/WebsiteShowcase.kt"] = (WEBSITE / "wasm/WebsiteShowcase.kt").read_bytes()
    files["webApp/src/WebsiteSamples.kt"] = dispatch(items).encode()
    files["webApp/src/WebsiteRecipes.kt"] = recipe_dispatch(sources).encode()
    return files


def fingerprint(files):
    manifest = {name: sha256(data).hexdigest() for name, data in files}
    return sha256(json.dumps(manifest, sort_keys=True).encode()).hexdigest()


def source_id(project):
    inputs = dict(project)
    for name, path in MEDIA.items():
        inputs["media/" + name] = path.read_bytes()
    for name in (
        "website/wasm/boot.mjs", "runtime/web/ktpane.mjs", "runtime/web/compose-ime.mjs", "runtime/web/media.mjs",
        "templates/base/web-static/index.html", "templates/base/web-static/ktpane.css",
    ):
        inputs[name] = (ROOT / name).read_bytes()
    return fingerprint(
        (name, data if name.endswith((".woff2", ".jpg", ".mp4")) else data.replace(b"\r\n", b"\n"))
        for name, data in inputs.items()
    )


def proof(source, showcase):
    # Bind all staged modules and resources to one compiled catalog. Exclude
    # the wrapper HTML that carries the seal itself.
    artifact = fingerprint(
        (p.relative_to(showcase).as_posix(), p.read_bytes())
        for p in showcase.rglob("*") if p.is_file() and p != showcase / "index.html"
    )
    return f'<meta name="ktpane-catalog" content="{source}.{artifact}">'


def verify(work, items):
    showcase = work / "showcase"
    source = source_id(project_files(items))
    tag = proof(source, showcase)
    if tag not in (showcase / "index.html").read_text():
        raise ValueError("Stale Showcase previews. Rebuild with python3 website/wasm/build.py")
    return source
