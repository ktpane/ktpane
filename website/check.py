"""Check static page integrity after generating the site. No network access needed."""

from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlsplit
import json
import subprocess

from build import DIST, HERE, ORDER, CAT, SRC, read_catalog
from sections import NAV
from comparison import REFERENCES
from catalog_images import TONES, TILES, dimensions, name as sheet_name
from previews import SHEET_ROWS


class Page(HTMLParser):
    def __init__(self, path: Path):
        super().__init__()
        self.ids = set()
        self.links = []
        self.examples = []
        self.cards = []
        self.nav = []
        self.in_nav = False
        self.feed(path.read_text())
        self.close()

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
        if "data-sheet" in attrs:
            self.cards.append((attrs["aria-label"], int(attrs["data-sheet"]), int(attrs["data-row"])))
        if "data-sample" in attrs:
            self.examples.append((attrs["data-component"], attrs["data-sample"]))

    def handle_endtag(self, tag):
        if tag == "nav":
            self.in_nav = False


def check():
    read_catalog()
    pages = {
        "/" + p.parent.relative_to(DIST).as_posix() + "/": Page(p)
        for p in DIST.glob("**/index.html")
        if p.parent != DIST and p.parent != DIST / "showcase"
    }
    pages["/"] = Page(DIST / "index.html")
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
    for module in ("compose-ime.mjs", "ktpane.mjs"):
        assert (DIST / "showcase" / module).read_bytes() == (HERE.parent / "runtime/web" / module).read_bytes(), module
    assert (DIST / "showcase/boot.mjs").read_bytes() == (HERE / "wasm/boot.mjs").read_bytes()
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
    for suffix in ("", "-emoji", "-symbols"):
        font = "noto" + (suffix or "-sc") + ".woff2"
        for name in (font, f"OFL{suffix}.txt"):
            assert (packaged / name).read_bytes() == (bundled / name).read_bytes(), name
    for file in SRC.glob("*Examples.kt"):
        assert (packaged / (file.name + ".txt")).read_bytes() == file.read_bytes(), file.name
    pages["/"].links.extend(item["url"] for item in entries)
    for url, page in pages.items():
        if url != "/examples/":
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
    for script in (HERE / "assets").glob("*.js"):
        subprocess.run(["node", "--check", script], check=True)
    assert (DIST / "404.html").is_file()
    for name in ("webApp", "skiko"):
        with (DIST / "showcase" / f"{name}.wasm").open("rb") as f:
            assert f.read(4) == b"\0asm"
    print(
        f"{len(pages)} HTML routes + Showcase, {count} Kotlin previews, {len(entries)} search entries checked."
    )


if __name__ == "__main__":
    check()
