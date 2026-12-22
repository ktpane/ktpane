"""Check the directory passed to Pages Direct Upload, independently of the build."""

import json
from pathlib import Path
import re
import stat
import tomllib


REPO = Path(__file__).resolve().parents[1]
MAX_FILES = 20_000
MAX_FILE_BYTES = 25 * 1024 * 1024
RESOURCES = "showcase/composeResources/webapp.generated.resources/files/"
LICENSES = {
    "showcase/licenses/ktpane/LICENSE", "showcase/licenses/ktpane/NOTICE",
    "showcase/vendors/@js-joda/core/LICENSE",
    *(RESOURCES + name for name in ("OFL.txt", "OFL-emoji.txt", "OFL-symbols.txt", "OFL-devanagari.txt")),
}

# Only files the static site serves. A new file copied into assets/ by a sync
# client must not become public just because it has a familiar extension.
PUBLIC_FILES = {
    *LICENSES,
    "index.html", "404.html", "_redirects", "_headers", "robots.txt", "sitemap.xml",
    "favicon.ico", "favicon.svg", "showcase/index.html", "examples/index.html",
    "components/index.html", "assets/search.json", "assets/logo.svg", "assets/social-card.png",
    *("assets/" + name + ".css" for name in ("base", "chapters", "docs", "guides", "minis", "samples")),
    *("assets/" + name + ".js" for name in ("experiments", "guides", "live", "samples", "site")),
    *("showcase/" + name for name in (
        "boot.mjs", "ktpane.css", "compose-ime.mjs", "ktpane.mjs", "media.mjs", "skiko.mjs", "skiko.wasm",
        "media/0.jpg", "media/1.jpg", "media/2.jpg", "media/clock.mp4",
        "webApp.mjs", "webApp.import-object.mjs", "webApp.js-builtins.mjs", "webApp.wasm",
        "vendors/@js-joda/core/dist/js-joda.esm.js",
    )),
    *(RESOURCES + name for name in ("noto-sc.woff2", "noto-emoji.woff2", "noto-symbols.woff2", "noto-devanagari.woff2")),
}
ROUTE = re.compile(r"/(?:docs|components|blocks|layouts|charts|sdk|themes|templates)/(?:[a-z0-9-]+/)?")
SHEET = re.compile(r"assets/previews/(?:jade|ink|blue|orange|rose)-(?:0|[1-9][0-9]*)\.webp")

# Check high-confidence signatures without printing matching values. Terms like
# "token", "localhost" and "password" also occur in legitimate documentation.
SECRET = re.compile(
    rb"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----|github_pat_[\w-]{32,}|gh[pousr]_[\w-]{24,}"
    rb"|(?:AKIA|ASIA)[A-Z0-9]{16}|sk-[A-Za-z0-9_-]{24,}|cf[a-z]_[A-Za-z0-9_-]{32,}"
)
LITERAL = re.compile(
    rb"""(?i)\b(?:[a-z0-9_]+_)?(?:api[_-]?(?:key|token)|access[_-]?token|client[_-]?secret|secret|password|token)"""
    rb"""["']?\s*[:=]\s*["']?[a-z0-9+._/-]{16,}|\bbearer\s+[a-z0-9._-]{20,}"""
)
LOCAL = re.compile(
    rb"/(?:Users|home|root|tmp|private/var|private/tmp|var/folders)/|[a-zA-Z]:[\\/]+Users[\\/]"
    rb"|file:///|https?://(?:127\.0\.0\.1|localhost|\[::1\])(?=[:/?#\s'\"<]|$)"
)


def inventory(root):
    """Walk real directories only, including normally hidden paths."""
    if root.is_symlink() or not root.is_dir():
        raise ValueError("Expected a static output directory, not a link")
    pending = [root]
    files = {}
    while pending:
        for path in pending.pop().iterdir():
            relative = path.relative_to(root).as_posix()
            info = path.lstat()
            if stat.S_ISDIR(info.st_mode):
                if path.name.startswith(".") or path.name.lower() in {"functions", "_worker.js", "node_modules"}:
                    raise ValueError(f"Unexpected directory: {relative}")
                pending.append(path)
                continue
            if not stat.S_ISREG(info.st_mode):
                raise ValueError(f"Link or special file: {relative}")
            if not 0 < info.st_size <= MAX_FILE_BYTES:
                raise ValueError(f"Invalid static file size ({info.st_size} bytes): {relative}")
            files[relative] = info.st_size
            if len(files) > MAX_FILES:
                raise ValueError(f"Pages file count exceeds {MAX_FILES}")
    if "index.html" not in files or "assets/search.json" not in files:
        raise ValueError("Missing site index or search catalog")
    return files


def public_examples():
    # The CLI manifest is also the Wasm build's source allowlist. An unlisted
    # local *Examples.kt or a renamed .kt.txt file is not a public snippet.
    manifest = tomllib.loads((REPO / "Cargo.toml").read_text(encoding="utf-8"))
    return {
        RESOURCES + Path(name).name + ".txt": REPO / name.lstrip("/")
        for name in manifest["package"]["include"]
        if re.fullmatch(r"/templates/showcase/webApp/src/\w+Examples\.kt", name)
    }


def check_content(name, data):
    if name.startswith("showcase/media/"):
        source = REPO / "templates/showcase/web-static/media" / Path(name).name
        if not source.is_file() or data != source.read_bytes():
            raise ValueError(f"Unrecognized media sample in {name}")
        return
    # Skiko's virtual filesystem initializes /home/web_user inside the browser.
    if name == "showcase/skiko.mjs":
        data = data.replace(b'"/home/web_user"', b'""')
    if LOCAL.search(data):
        raise ValueError(f"Local path or development URL in {name}")
    if SECRET.search(data) or LITERAL.search(data):
        raise ValueError(f"Potential private key or token in {name}")
    if not name.endswith((".wasm", ".webp", ".woff2", ".png", ".ico")):
        if b"\0" in data or b"sourceMappingURL=" in data:
            raise ValueError(f"Unexpected binary or debug reference in {name}")


def audit(root: Path) -> dict:
    """Reject unexpected uploads before invoking Wrangler. Never log file contents."""
    root = Path(root)
    files = inventory(root)
    examples = public_examples()
    catalog = json.loads((root / "assets/search.json").read_bytes())
    if not isinstance(catalog, list):
        raise ValueError("Invalid search catalog")
    routes = set()
    for entry in catalog:
        if not isinstance(entry, dict) or not isinstance(entry.get("url"), str):
            raise ValueError("Invalid search catalog entry")
        url = entry["url"].split("#", 1)[0]
        if ROUTE.fullmatch(url):
            routes.add(url[1:] + "index.html")

    for name in files:
        if SHEET.fullmatch(name):
            if not (REPO / "website" / name).is_file():
                raise ValueError(f"Stale catalog sheet: {name}")
        elif name not in PUBLIC_FILES and name not in routes and name not in examples:
            raise ValueError(f"Unexpected file in public output: {name}")
        data = (root / name).read_bytes()
        check_content(name, data)
        if name in examples and data != examples[name].read_bytes():
            raise ValueError(f"Public example differs from its Kotlin source: {name}")

    if "showcase/index.html" in files:
        missing = (LICENSES | examples.keys()) - files.keys()
        if missing:
            raise ValueError(f"Missing license or public example: {min(missing)}")

    largest = max(files, key=files.get)
    return {
        "files": len(files), "bytes": sum(files.values()),
        "largest": largest, "largest_bytes": files[largest],
        "examples": len(files.keys() & examples.keys()),
    }
