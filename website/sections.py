"""Common navigation for the static catalog, guides and full-size experiments."""

from html import escape
from icons import icon
import re

NAV = {
    "docs": "文档",
    "components": "组件",
    "layouts": "布局",
    "blocks": "区块",
    "charts": "图表",
    "themes": "主题",
    "templates": "模板",
    "sdk": "桌面 SDK",
}

SECTIONS = {
    "docs": [
        ("起步", "quick-start environment architecture existing-project"),
        ("开发", "development cli input component-map"),
        ("交付", "build upgrade platforms"),
    ],
    "layouts": [
        ("容器与分栏", "adaptive split workspace grid"),
        ("导航与窗口", "master-detail navigation multi-split"),
    ],
    "blocks": [
        ("工作区", "file-explorer editor-preview command-center"),
        ("设置与反馈", "preferences unsaved-changes"),
        ("数据", "dashboard"),
    ],
    "charts": [
        ("基础", "data plot"),
        ("趋势与变化", "line live-line area mirror-area candlestick bump waterfall"),
        ("比较", "bar radar pyramid polar-area ring"),
        ("构成与流向", "donut pie hex treemap funnel sankey"),
        ("分布与关系", "scatter bubble heatmap"),
    ],
    "themes": [("颜色", "presets colors"), ("配置", "builder compare"), ("规范", "typography density")],
    "templates": [("起始工程", "minimal desktop editor"), ("离线示例与回归", "showcase")],
    "sdk": [
        ("接入", "getting-started results permissions"),
        ("原生能力", "window documents clipboard dialog"),
        ("交互与扩展", "events shortcuts custom-commands"),
    ],
}


def sidebar(links):
    html = "".join(links)
    return f'<aside class="side"><div class="side-scroll">{html}</div></aside><details class="page-menu"><summary>浏览本栏目录 {icon("down")}</summary><div>{html}</div></details>'


def nav_page(path, pages):
    section = path.split("/")[1]
    root = "/" + section + "/"
    title, description, body = pages[path]
    menu = []
    ordered = []

    def item(target, name):
        ordered.append(target)
        active = 'aria-current="page"' if target == path else ""
        menu.append(f'<a href="{target}" {active}>{escape(name)}</a>')

    item(root, NAV[section] + "概览")
    for group, slugs in SECTIONS[section]:
        menu.append(f'<div class="side-heading">{group}</div>')
        for slug in slugs.split():
            target = root + slug + "/"
            item(target, pages[target][0])
    index = ordered.index(path)

    def turn(idx, back):
        if idx < 0 or idx >= len(ordered):
            return "<span></span>"
        url = ordered[idx]
        label = escape(pages[url][0])
        label = icon("left") + label if back else label + icon("right")
        return f'<a href="{url}">{label}</a>'

    crumb = (
        f'<a href="{root}">{NAV[section]}</a> {icon("chev")} {escape(title)}'
        if root != path
        else section.upper()
    )
    heads = re.findall(r'<section[^>]* id="([\w-]+)"[^>]*>\s*<h2>(.*?)</h2>', body)
    toc = "".join(f'<a href="#{anchor}">{text}</a>' for anchor, text in heads)
    compact = section in ("docs", "sdk") and path != root and toc
    right = f'<aside class="toc"><b>本页内容</b>{toc}</aside>' if compact else ""
    return f"""<div class="wide docs-layout {"detail" if compact else "catalog"} chapter">{sidebar(menu)}
    <article class="body-copy"><div class="crumb">{crumb}</div>
    <h1>{escape(title)}</h1><p class="lead">{escape(description)}</p>{body}
    <div class="page-turn">{turn(index - 1, True)}{turn(index + 1, False)}</div>
    </article>{right}</div>"""


def build_chapters(render, pages, entries):
    expected = {f"/{s}/" for s in SECTIONS}
    expected.update(
        f"/{s}/{slug}/" for s in SECTIONS for _, paths in SECTIONS[s] for slug in paths.split()
    )
    assert expected == pages.keys(), (expected - pages.keys(), pages.keys() - expected)
    for path, (title, desc, body) in pages.items():
        section = path.split("/")[1]
        render(path, title, nav_page(path, pages), section, desc)
        terms = " ".join(re.findall(r"(?:ktpane [a-z-]+|KtPane\.[a-zA-Z.]+|Pane[A-Z]\w+)", body))
        entries.append(
            dict(name=title, title=NAV[section], url=path, text=path + " " + desc + " " + terms)
        )
