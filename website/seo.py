"""Public URLs and link previews for the static site, independent of the preview host."""

from html import escape
from pathlib import Path
from xml.etree import ElementTree as ET

from icons import LOGO

ORIGIN = "https://ktpane.aporia.top"
CARD = "/assets/social-card.png"
ICON = '<link rel="icon" type="image/svg+xml" sizes="any" href="/assets/logo.svg">'


def metadata(route: str, title: str, description: str) -> str:
    title = escape(title + " · KtPane")
    desc = escape(description)
    url = escape(ORIGIN + route)
    return f"""<title>{title}</title>
<meta name="description" content="{desc}">
<link rel="canonical" href="{url}">
{ICON}
<meta property="og:type" content="website">
<meta property="og:site_name" content="KtPane">
<meta property="og:locale" content="zh_CN">
<meta property="og:title" content="{title}">
<meta property="og:description" content="{desc}">
<meta property="og:url" content="{url}">
<meta property="og:image" content="{ORIGIN}{CARD}">
<meta property="og:image:type" content="image/png">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="KtPane，使用 Kotlin、Compose Multiplatform 和 Tauri 构建桌面应用">
<meta name="twitter:card" content="summary_large_image">"""


def write_site_files(dist: Path, routes: set[str]) -> None:
    # Use the routes just rendered. An old build may contain stale index.html files.
    sitemap = ET.Element("urlset", xmlns="http://www.sitemaps.org/schemas/sitemap/0.9")
    for route in sorted(routes):
        ET.SubElement(ET.SubElement(sitemap, "url"), "loc").text = ORIGIN + route
    ET.indent(sitemap)
    ET.ElementTree(sitemap).write(
        dist / "sitemap.xml", encoding="utf-8", xml_declaration=True
    )
    (dist / "robots.txt").write_text(
        f"User-agent: *\nAllow: /\nSitemap: {ORIGIN}/sitemap.xml\n", encoding="utf-8"
    )
    favicon = LOGO.replace(
        'class="logo"', 'xmlns="http://www.w3.org/2000/svg"'
    ).replace(
        ' aria-hidden="true">',
        "><style>svg{color:#151616;--accent:#057b5c}"
        "@media (prefers-color-scheme:dark){svg{color:#fff;--accent:#56d4aa}}</style>",
    )
    (dist / "assets/logo.svg").write_text(favicon, encoding="utf-8")

    # The same Wasm document also serves every embedded sample. Keep its
    # loading screen out of search results and share the standalone workbench.
    showcase = dist / "showcase/index.html"
    html = showcase.read_text(encoding="utf-8")
    original = '<title>KtPane UI · Showcase</title>\n  <link rel="icon" href="data:,">'
    if html.count(original) != 1:
        raise ValueError(
            "Review Showcase metadata after changing the Wasm HTML template"
        )
    head = metadata(
        "/showcase/",
        "组件工作台 Showcase",
        "在浏览器中运行 Compose Wasm 示例，切换组件和主题，查看 Kotlin 源码。",
    )
    showcase.write_text(
        html.replace(original, head + '\n<meta name="robots" content="noindex">'),
        encoding="utf-8",
    )

    (dist / "404.html").write_text(
        f"""<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex">{ICON}<title>页面未找到 · KtPane</title>
</head><body><h1>404 · 页面未找到</h1><a href="/">回到 KtPane</a></body></html>""",
        encoding="utf-8",
    )
    (dist / "_redirects").write_text("/examples/ /templates/ 301\n", encoding="utf-8")
    legacy = dist / "examples"
    legacy.mkdir(exist_ok=True)
    (legacy / "index.html").write_text(
        f"""<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta http-equiv="refresh" content="0;url=/templates/"><meta name="robots" content="noindex">
<link rel="canonical" href="{ORIGIN}/templates/">{ICON}<title>应用模板 · KtPane</title>
</head><body><a href="/templates/">浏览四套应用模板</a></body></html>""",
        encoding="utf-8",
    )
