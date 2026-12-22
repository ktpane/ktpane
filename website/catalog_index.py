"""Local provenance for displayed sources, the Wasm bundle and its thumbnail sheets."""

from hashlib import sha256
import json
from pathlib import Path
import re

from experiments import BLOCKS
from guides import CAPS, TEMPLATES, app_source, template_command
from previews import SHEET_ROWS, TONES, sheet_name
from wasm import catalog


def template_permissions(key):
    policy = catalog.ROOT / "templates/base/src-tauri/capabilities/main.json"
    granted = json.loads(policy.read_text())["permissions"]
    return sorted(granted + (CAPS["documents"] if key == "editor" else []))


def imports(code):
    return [line for line in code.splitlines() if line.startswith("import ")]


def preview(path, code, digest):
    # These samples run in a plain browser. A page-local shortcut uses the
    # SDK without requiring Tauri permissions or a native global shortcut.
    return {
        "source": path,
        "sourceSha256": digest,
        "imports": imports(code),
        "dependencies": ["ktpane-ui"] + (["ktpane-sdk"] if "dev.ktpane.sdk." in code else []),
        "additionalPermissions": [],
        "artifact": "showcase/webApp.wasm",
    }


def index(dist, items, order, source):
    artifacts = {}

    def artifact(path):
        if path not in artifacts:
            artifacts[path] = sha256((dist / path).read_bytes()).hexdigest()
        return path

    for module in ("webApp.wasm", "skiko.wasm", "boot.mjs", "ktpane.mjs", "compose-ime.mjs", "media.mjs"):
        artifact("showcase/" + module)
    for sample in catalog.MEDIA:
        artifact("showcase/media/" + sample)
    components = {}
    for i, name in enumerate(order):
        item = items[name]
        samples = {}
        for key, body in item["samples"].items():
            if key:
                pointer = "usage" if key == "usage" else f"examples/{key}/code"
                origin = f'{item["docs_path"]}#/{name}/{pointer}'
            else:
                origin = f'templates/showcase/webApp/src/{item["example_path"]}#{name}Example'
            code = (item["sample_imports"] if key else item["imports"]) + "\n\n" + body
            samples[key] = preview(origin, code, item["digests"][key])
        sheet, row = divmod(i, SHEET_ROWS)
        components[name] = {
            "page": artifact(item["url"].strip("/") + "/index.html"),
            "samples": samples,
            "thumbnail": {
                "row": row, "sample": "",
                "sheets": {
                    tone: artifact(f"assets/previews/{sheet_name(sheet, tone)}.webp") for tone in TONES
                },
            },
        }
    recipes = {
        name: preview(f"website/recipes/{name}.kt", code, sha256(code.encode()).hexdigest())
        for name, code in catalog.recipes().items()
    }
    blocks = {
        slug: {
            "recipe": entry[2], "components": entry[4].split(),
            "page": artifact(f"blocks/{slug}/index.html"),
        }
        for slug, entry in BLOCKS.items()
    }
    templates = {}
    for key, (name, _, _) in TEMPLATES.items():
        path = f"templates/{key}/webApp/src/App.kt"
        rendered = app_source(key, name)
        templates[key] = {
            "command": template_command(key),
            "source": path,
            "sourceSha256": sha256((catalog.ROOT / path).read_text().encode()).hexdigest(),
            "renderedSha256": sha256(rendered.encode()).hexdigest(),
            "imports": imports(rendered),
            "mainWindowPermissions": template_permissions(key),
            "page": artifact(f"templates/{key}/index.html"),
        }
    module = "templates/base/webApp/module.yaml"
    config = (catalog.ROOT / module).read_text()
    declarations = config.split("dependencies:\n", 1)[1].split("\n\n", 1)[0]
    dependencies = re.findall(r"^  - (\S+)$", declarations, re.M)
    if not dependencies or len(dependencies) != len(declarations.splitlines()):
        raise ValueError(f"Review dependency syntax in {module}")
    return {
        "format": 1,
        "version": catalog.VERSION,
        "previewSourceSha256": source,
        "webApp": {
            "source": module,
            "dependencies": dependencies,
        },
        "components": components,
        "recipes": recipes,
        "blocks": blocks,
        "templates": templates,
        "artifactsSha256": artifacts,
    }


def write(path: Path, data):
    # The index stays alongside the compiler project, never in the public site.
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def verify(path, data):
    if not path.is_file() or json.loads(path.read_text(encoding="utf-8")) != data:
        raise ValueError("Missing or stale catalog-index.json. Rebuild with python3 website/build.py")
