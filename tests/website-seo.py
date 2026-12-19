"""Offline publication checks for the generated KtPane site, including the Wasm shell."""

from html.parser import HTMLParser
import json
import os
from pathlib import Path
import struct
from xml.etree import ElementTree as ET

DIST = Path(
    os.environ.get("KTPANE_SITE_OUTPUT")
    or Path(__file__).resolve().parents[1] / "target/website"
)
BASE = "https://ktpane.aporia.top"


class Head(HTMLParser):
    def __init__(self, path):
        super().__init__()
        self.values = {}
        self.title = ""
        self.in_title = False
        html = path.read_text(encoding="utf-8")
        head, sep, _ = html.partition("</head>")
        assert sep, path
        self.feed(head)
        self.close()

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "title":
            assert not self.title
            self.in_title = True
        if tag == "link" and attrs.get("rel") in ("icon", "canonical"):
            self.add(attrs["rel"], attrs["href"])
        if tag == "meta" and (key := attrs.get("property") or attrs.get("name")):
            self.add(key, attrs["content"])

    def add(self, key, value):
        assert key not in self.values, f"Duplicate head element {key}"
        self.values[key] = value

    def handle_endtag(self, tag):
        if tag == "title":
            self.in_title = False

    def handle_data(self, text):
        if self.in_title:
            self.title += text


def check():
    records = json.loads((DIST / "assets/search.json").read_text(encoding="utf-8"))
    public = {"/", "/components/"} | {row["url"].split("#", 1)[0] for row in records}
    assert not ({"/showcase/", "/examples/", "/404.html"} & public)
    loc = ET.parse(DIST / "sitemap.xml").findall(
        ".//{http://www.sitemaps.org/schemas/sitemap/0.9}loc"
    )
    assert sorted(el.text for el in loc) == sorted(BASE + url for url in public)
    robots = (DIST / "robots.txt").read_text(encoding="utf-8").splitlines()
    assert robots == ["User-agent: *", "Allow: /", f"Sitemap: {BASE}/sitemap.xml"]
    assert (
        ET.parse(DIST / "assets/logo.svg").getroot().tag
        == "{http://www.w3.org/2000/svg}svg"
    )
    png = (DIST / "assets/social-card.png").read_bytes()
    assert png[:8] == b"\x89PNG\r\n\x1a\n" and png[12:16] == b"IHDR"
    assert struct.unpack(">II", png[16:24]) == (1200, 630)
    titles, descriptions = set(), set()
    for route in sorted(public | {"/showcase/"}):
        page = Head(DIST / route.lstrip("/") / "index.html")
        tags = page.values
        assert page.title and page.title not in titles, route
        assert tags["description"] and tags["description"] not in descriptions, route
        assert tags["canonical"] == tags["og:url"] == BASE + route, route
        assert tags["icon"] == "/assets/logo.svg", route
        assert tags.get("robots") == ("noindex" if route == "/showcase/" else None), (
            route
        )
        assert (
            tags["og:title"] == page.title
            and tags["og:description"] == tags["description"]
        ), route
        assert tags["og:type"] == "website" and tags["og:site_name"] == "KtPane", route
        assert tags["og:image"] == BASE + "/assets/social-card.png", route
        assert (tags["og:image:width"], tags["og:image:height"]) == ("1200", "630"), (
            route
        )
        assert tags["og:image:alt"] and tags["twitter:card"] == "summary_large_image", (
            route
        )
        titles.add(page.title)
        descriptions.add(tags["description"])
    legacy = Head(DIST / "examples/index.html").values
    assert legacy["robots"] == "noindex" and legacy["canonical"] == BASE + "/templates/"
    assert (
        "/examples/ /templates/ 301" in (DIST / "_redirects").read_text().splitlines()
    )
    missing = Head(DIST / "404.html").values
    assert missing["robots"] == "noindex" and "canonical" not in missing
    print(
        f"Verified {len(public)} sitemap URLs, {len(titles)} share cards, favicon, redirect and 404"
    )


if __name__ == "__main__":
    if not __debug__:
        raise SystemExit("Run without -O so that all checks are active")
    check()
