"""Check static page integrity after generating the site. No network access needed."""

import argparse
from hashlib import sha256
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlsplit
from tempfile import TemporaryDirectory
import json
import re
import subprocess
import sys

import catalog_index
from build import DIST, HERE, INDEX, ORDER, CAT, SRC, RECIPES, read_catalog
from guides import TEMPLATES, WORKBENCHES, app_source, code, template_command, workbench_args, workbench_commands
from sections import NAV
from comparison import REFERENCES
from catalog_images import TONES, TILES, dimensions, name as sheet_name, verify_thumbnails
from previews import SHEET_ROWS
from wasm import catalog


class Page(HTMLParser):
    def __init__(self, path: Path):
        super().__init__()
        self.ids = set()
        self.links = []
        self.examples = []
        self.recipes = set()
        self.snippets = {}
        self.source = self.version = None
        self.expected = None
        self.code = None
        self.cards = []
        self.nav = []
        self.in_nav = False
        self.feed(path.read_text())
        self.close()
        assert self.expected is None, f"Missing source in {path}"

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "nav":
            self.in_nav = True
        if tag == "a" and self.in_nav:
            self.nav.append(attrs["href"])
        if key := attrs.get("id"):
            assert key not in self.ids, f"Duplicate id {key}"
            self.ids.add(key)
        if tag in ["a", "script", "link"]:
            link = attrs.get("href", attrs.get("src"))
            if link and not urlsplit(link).scheme:
                self.links.append(link)
        if tag == "html":
            self.source = attrs.get("data-source")
            self.version = attrs.get("data-version")
        if "catalog-card" in attrs.get("class", "").split():
            assert attrs["data-digest"] == CAT[attrs["data-component"]]["digests"][""]
        if "data-sheet" in attrs:
            self.cards.append((attrs["aria-label"], int(attrs["data-sheet"]), int(attrs["data-row"])))
        if "data-sample" in attrs:
            self.examples.append((attrs["data-component"], attrs["data-sample"]))
            assert self.expected is None, self.examples[-2]
            name, sample = self.examples[-1]
            if "data-recipe" in attrs:
                assert sample == "" and name in RECIPES, (name, sample)
                self.recipes.add(name)
                self.expected = sha256(RECIPES[name].encode()).hexdigest()
            else:
                self.expected = CAT[name]["digests"][sample]
            assert attrs["data-version"] == catalog.VERSION, (name, sample)
            assert attrs["data-digest"] == self.expected, (name, sample)
        if tag == "code" and self.expected:
            self.code = []

    def handle_data(self, data):
        if self.code is not None:
            self.code.append(data)

    def handle_endtag(self, tag):
        if tag == "nav":
            self.in_nav = False
        if tag == "code" and self.code is not None:
            source = "".join(self.code)
            assert sha256(source.encode()).hexdigest() == self.expected, self.examples[-1]
            self.snippets[self.examples[-1]] = source
            self.expected = self.code = None


def check_workbench_media(page, html, csp):
    """Check the host connection policy against both of the reader's allowlists."""
    origins = set()
    for kind in ("images", "videos"):
        tags = re.findall(rf'<meta name="fieldnotes-{kind}" content="([^"]*)">', html)
        if len(tags) != (1 if page == "feed" else 0):
            raise ValueError(f"Unexpected {kind} configuration in {page}")
        if tags:
            sources = tags[0].split()
            if not sources or any(not re.fullmatch(r"https://[a-z0-9.-]+(:\d+)?", o) for o in sources):
                raise ValueError(f"Fieldnotes expects explicit HTTPS origins for {kind}")
            origins.update(sources)

    def connections(policy):
        return [sorted(parts[1:]) for rule in policy.split(";")
                if (parts := rule.split()) and parts[0] == "connect-src"]

    base = catalog.ROOT / "templates/base/src-tauri/tauri.conf.json"
    local, = connections(json.loads(base.read_text())["app"]["security"]["csp"])
    # The opt-in metadata endpoint is deliberately not a media origin.
    metadata = "https://scout.jumble.social"
    if metadata in origins:
        raise ValueError("The metadata service cannot be a media source")
    if page == "feed":
        origins.add(metadata)
    if connections(csp) != [sorted(origins.union(local))]:
        raise ValueError(f"Host and reader media origins differ in {page}")


def check_cli(executable):
    """Use the real documented commands, without launching a host. Use CARGO_NET_OFFLINE with a primed cache."""
    executable = executable.resolve(strict=True)
    version = subprocess.check_output([executable, "--version"], text=True).strip()
    if version != f"ktpane {catalog.VERSION}":
        raise ValueError(f"Website expects ktpane {catalog.VERSION}, found {version}")
    snapshots = set()
    with TemporaryDirectory() as tmp:
        for key, (name, _, _) in TEMPLATES.items():
            args = template_command(key).split()[1:]
            subprocess.run([executable, *args], cwd=tmp, capture_output=True, check=True)
            project = Path(tmp) / name
            lock = json.loads((project / "ktpane.lock").read_text())
            if lock["version"] != catalog.VERSION or lock["package"] != name or not lock["snapshot"]:
                raise ValueError(f"Unexpected ktpane.lock for {key}")
            snapshots.add(lock["snapshot"])
            policy = json.loads((project / "src-tauri/capabilities/main.json").read_text())
            if sorted(policy["permissions"]) != catalog_index.template_permissions(key):
                raise ValueError(f"Website and CLI disagree on {key} main window permissions")
            if (project / "webApp/src/App.kt").read_text() != app_source(key, name):
                raise ValueError(f"Website template source differs from {key}")
            media = project / "web-static/media"
            if key == "showcase":
                for item, source in catalog.MEDIA.items():
                    if (media / item).read_bytes() != source.read_bytes():
                        raise ValueError(f"CLI and preview media differ for {item}")
                for dest, path in catalog.template_files():
                    actual = (project / dest).read_bytes()
                    expected = path.read_bytes()
                    if not dest.endswith(".woff2"):
                        actual = actual.replace(b"\r\n", b"\n")
                        expected = expected.replace(b"\r\n", b"\n")
                    if actual != expected:
                        raise ValueError(f"CLI and preview sources differ for {dest}")
            elif media.exists():
                raise ValueError(f"Unexpected media samples in {key}")
        for page in WORKBENCHES:
            (script, *args), (_, _, dest, _) = workbench_args(page, str(executable))
            creator = HERE.parent / script
            project = Path(tmp) / dest
            subprocess.run([sys.executable, creator, *args], cwd=tmp, check=True, capture_output=True)
            html = (project / "web-static/index.html").read_text()
            if f'<meta name="workbench" content="{page}">' not in html:
                raise ValueError(f"Unexpected workbench route for {page}")
            config = json.loads((project / "src-tauri/tauri.conf.json").read_text())
            check_workbench_media(page, html, config["app"]["security"]["csp"])
            policy = json.loads((project / "src-tauri/capabilities/main.json").read_text())
            commands = {
                "feed": ["feed_relay", "feed_watch", "feed_unwatch", "feed_open_url"],
                "chat": ["replay_steps", "studio_submit", "studio_inbox", "studio_watch", "studio_unwatch",
                         "studio_start", "studio_runs"],
            }[page]
            permissions = catalog_index.template_permissions("minimal") + [
                "allow-" + name.replace("_", "-") for name in commands
            ]
            if (policy.get("windows") != ["main"] or "remote" in policy
                    or sorted(policy["permissions"]) != sorted(permissions)):
                raise ValueError(f"Unexpected workbench permissions for {page}")
            modules = ["feed.rs"] if page == "feed" else [
                "replay.rs", "studio.rs", "studio_store.rs", "studio_harness.rs", "studio_provider.rs",
            ]
            for module in modules:
                if (project / "src-tauri/src" / module).read_bytes() != (creator.parent / module).read_bytes():
                    raise ValueError(f"Stale host module {module}")
            if page == "feed":
                for item, source in catalog.MEDIA.items():
                    if (project / "web-static/media" / item).read_bytes() != source.read_bytes():
                        raise ValueError(f"Stale workbench sample {item}")
                for source in (creator.parent / "relay/src").glob("*.rs"):
                    if (project / "src-tauri/relay/src" / source.name).read_bytes() != source.read_bytes():
                        raise ValueError(f"Stale relay module {source.name}")
            for source in (creator.parent / "src").glob("*.kt"):
                if (project / "webApp/src" / source.name).read_bytes() != source.read_bytes():
                    raise ValueError(f"Stale {page} example source {source.name}")
    if len(snapshots) != 1:
        raise ValueError("Templates disagree on framework snapshot")
    print(f"{version} · {len(TEMPLATES)} template commands · {len(WORKBENCHES)} workbenches · framework snapshot {snapshots.pop()}")


def check():
    read_catalog()
    source = catalog.verify(DIST, CAT)
    verify_thumbnails(source)
    catalog_index.verify(INDEX, catalog_index.index(DIST, CAT, ORDER, source))
    pages = {
        "/" + p.parent.relative_to(DIST).as_posix() + "/": Page(p)
        for p in DIST.glob("**/index.html")
        if p.parent != DIST and p.parent != DIST / "showcase"
    }
    pages["/"] = Page(DIST / "index.html")
    assert set.union(*(page.recipes for page in pages.values())) == set(RECIPES)
    overview = (DIST / "templates/index.html").read_text()
    for page in WORKBENCHES:
        assert code(workbench_commands(page)) in overview, f"Stale {page} workbench commands"
    for key, (name, _, _) in TEMPLATES.items():
        page = (DIST / f"templates/{key}/index.html").read_text()
        assert code(app_source(key, name), "App.kt") in page, f"Stale {key} template source"
        assert code(f"{template_command(key)}\ncd {name}\nktpane dev") in page, f"Stale {key} command"
    assert all("/showcase/" not in page.links for page in pages.values()), "Use the component catalog"
    entries = json.loads((DIST / "assets/search.json").read_text())
    assert len({row["url"] for row in entries}) == len(entries), "Duplicate search targets"
    assert len(set(ORDER)) == len(ORDER)
    assert len({CAT[n]["url"] for n in ORDER}) == len(ORDER), "Slug collision"
    assert [len(d) for d in REFERENCES.values()] == [72, 21, 66]
    for mapping in REFERENCES.values():
        for term, name in mapping.items():
            row = next(x for x in entries if x["url"] == CAT[name]["url"])
            assert term in row["text"], (term, name)
    packaged = DIST / "showcase/composeResources/webapp.generated.resources/files"
    assert (DIST / "showcase/boot.mjs").read_bytes() == (HERE / "wasm/boot.mjs").read_bytes()
    for item, path in catalog.MEDIA.items():
        assert (DIST / "showcase/media" / item).read_bytes() == path.read_bytes(), item
    assert 'content="media-src blob:"' in (DIST / "showcase/index.html").read_text()
    for module in ("compose-ime.mjs", "ktpane.mjs", "media.mjs"):
        assert (DIST / "showcase" / module).read_bytes() == (HERE.parent / "runtime/web" / module).read_bytes(), module
    assert pages["/components/"].cards == [
        ("试用 " + n, *divmod(i, SHEET_ROWS)) for i, n in enumerate(ORDER)
    ]
    for tone in TONES:
        for i in range(TILES):
            file = sheet_name(i, tone) + ".webp"
            image = (HERE / "assets/previews" / file).read_bytes()
            assert dimensions(image) == (1280, 384 * SHEET_ROWS), file
            assert (DIST / "assets/previews" / file).read_bytes() == image, file
    bundled = HERE.parent / "examples/ime-lab/webApp/composeResources/files"
    for suffix in ("", "-emoji", "-symbols", "-devanagari"):
        font = "noto" + (suffix or "-sc") + ".woff2"
        for name in (font, f"OFL{suffix}.txt"):
            assert (packaged / name).read_bytes() == (bundled / name).read_bytes(), name
    for file in SRC.glob("*Examples.kt"):
        assert (packaged / (file.name + ".txt")).read_bytes() == file.read_bytes(), file.name
    pages["/"].links.extend(item["url"] for item in entries)
    for url, page in pages.items():
        if url != "/examples/":
            assert page.source == source and page.version == catalog.VERSION, url
            assert page.nav == [f"/{key}/" for key in NAV], (url, page.nav)
        for link in page.links:
            path, _, anchor = urlsplit(link)[2:]
            path = path or url
            assert path.startswith("/"), (url, link)
            assert path in pages or path == "/showcase/" or (DIST / path[1:]).is_file(), (url, link)
            if anchor:
                assert anchor in pages[path].ids, (url, link)
    count = 0
    for n in ORDER:
        comp = CAT[n]
        assert len(comp["examples"]) >= 2, n
        assert all(ex["code"].strip() and ex["note"].strip() for ex in comp["examples"]), n
        examples = pages[comp["url"]].examples
        ids = ["", "usage", *(str(j) for j in range(len(comp["examples"])))]
        assert examples == [(n, key) for key in ids], n
        count += len(ids)
    for asset in (HERE / "assets").iterdir():
        if asset.suffix in {".js", ".css"}:
            staged = DIST / "assets" / asset.name
            assert asset.read_bytes() == staged.read_bytes(), f"Stale {asset.name}"
            if asset.suffix == ".js":
                subprocess.run(["node", "--check", staged], check=True)
    assert (DIST / "404.html").is_file()
    for name in ("webApp", "skiko"):
        with (DIST / "showcase" / f"{name}.wasm").open("rb") as f:
            assert f.read(4) == b"\0asm"
    print(
        f"{len(pages)} HTML routes + Showcase, {count} Kotlin previews, {len(RECIPES)} recipes, "
        f"{TILES * len(TONES)} WebP sheets, {len(entries)} search entries checked."
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cli", type=Path, help="Also check template commands with this local KtPane CLI")
    args = parser.parse_args()
    if args.cli:
        check_cli(args.cli)
    check()
