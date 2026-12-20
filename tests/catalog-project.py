"""Compile the Kotlin copied from the built site in one fresh CLI minimal project."""

import argparse
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import textwrap

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "website"))
import build  # noqa: E402
from check import Page, check_cli  # noqa: E402
from wasm import catalog  # noqa: E402


def exercise(cli, project):
    subprocess.run([cli, "new", project], check=True)
    src = project / "webApp/src"
    package = "package dev.ktpane.app\n\n"
    # The default example includes its imports and any private helpers.
    # Every other snippet is a composable body with shared imports.
    bodies = []
    for name in build.ORDER:
        page = Page(build.DIST / build.url(name).strip("/") / "index.html")
        for key in build.CAT[name]["samples"]:
            code = page.snippets[name, key]
            if not key:
                (src / f"{name}.kt").write_text(package + code + "\n")
                continue
            imports, _, body = code.partition("\n\n")
            assert imports == catalog.SAMPLE_IMPORTS and body
            bodies.append(f"@Composable\nfun {name}_{key}() {{\n{textwrap.indent(body, '    ')}\n}}")
    (src / "Samples.kt").write_text(package + catalog.SAMPLE_IMPORTS + "\n\n" + "\n\n".join(bodies))
    recipes = {}
    for section in ("blocks", "themes", "layouts", "charts"):
        for html in (build.DIST / section).glob("*/index.html"):
            page = Page(html)
            for name in page.recipes:
                recipes[name] = page.snippets[name, ""]
    assert recipes == catalog.recipes()
    for name, code in recipes.items():
        (src / f"{name}.kt").write_text(code)
    (src / "App.kt").write_text(package + """import androidx.compose.runtime.Composable
import dev.ktpane.ui.PaneTheme

@Composable
fun App() {
    PaneTheme {
        PaneCarouselExample(false)
        PaneButton_usage()
        EditorPreview()
    }
}
""")
    print(f"Checking {len(build.ORDER)} examples, {len(bodies)} inline snippets and {len(recipes)} recipes", flush=True)
    subprocess.run([cli, "web"], cwd=project, check=True)
    if not (project / "build/ktpane/web/webApp.wasm").is_file():
        raise ValueError("Missing compiled sample module")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cli", required=True, type=Path)
    args = parser.parse_args()
    build.read_catalog()
    check_cli(args.cli)
    with TemporaryDirectory() as tmp:
        exercise(args.cli.resolve(), Path(tmp) / "catalogtest")
