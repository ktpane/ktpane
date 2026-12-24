"""Generate the static KtPane site from the shared Kotlin examples and reference data."""

from pathlib import Path
from html import escape as esc
import json
import os
import re
import shutil
from functools import cache
from hashlib import sha256

import catalog_index
from wasm import catalog

from icons import icon as i, tool, LOGO, sprite
from sections import NAV, sidebar, build_chapters
from previews import palettes, sample, wall
from comparison import aliases, reference
import headers
import seo

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
DIST = Path(os.environ.get("KTPANE_SITE_OUTPUT") or ROOT / "target/website").resolve()
WASM = Path(os.environ.get("KTPANE_SITE_WASM") or ROOT / "target/website-wasm").resolve()
SHOWCASE = WASM / "showcase"
INDEX = WASM / "catalog-index.json"
SRC = ROOT / "templates/showcase/webApp/src"
LIBRARY = ROOT / "kotlin/ktpane-ui/src/dev/ktpane/ui"
GROUPS = {
    "基础与主题": (
        "文字、容器与主要操作，建立一致的界面层级。",
        "PaneButton PaneText PaneBadge PaneCard PaneTheme",
    ),
    "输入与选择": (
        "收集文本、处理中文输入，或从一组选项中做出选择。",
        "PaneTextField PaneTextArea PaneCheckbox PaneSwitch PaneRadioGroup PaneSelect",
    ),
    "导航与集合": (
        "切换工作视图，在有限空间中浏览大量内容。",
        "PaneTabs PaneList PaneListItem PaneGrid",
    ),
    "提示与反馈": (
        "说明操作结果、显示进度，在关键决策前请求确认。",
        "PaneProgress PaneTooltip PaneDialog PaneToastHost",
    ),
    "自适应布局": ("根据容器宽度组织导航、内容和辅助面板。", "SplitPane AdaptivePane PaneScaffold"),
}
# New groups keep the same order and names as the offline Showcase.
EXTRA_GROUPS = {
    "Panel": ("多面板布局", "在侧边抽屉、主从界面和多向分栏之间选择。"),
    "Action": ("操作与表格", "组织浮层、菜单、表单、命令搜索与数据列表。"),
    "Chart": ("可视化", "用真实 Compose 画布呈现数据，支持键盘逐点浏览。"),
    "Input": ("高级输入", "输入数值、搜索选项、编辑敏感字段和组合选择。"),
    "Navigation": ("导航与状态", "组织内容层级、分页、工具栏和加载反馈。"),
    "Workspace": ("桌面工作区", "组合菜单、侧栏与属性面板，为文稿管理键盘焦点。"),
    "Picker": ("日期与颜色", "选择日历日期、起止区间、时间和自定义颜色。"),
    "Display": ("内容展示", "组织头像、步骤、统计、时间线和代码片段。"),
    "Essential": ("界面组合", "分组操作、输入装饰、阅读方向与决策确认。"),
    "Message": ("消息与反馈", "构建对话界面并收集反馈，控制输入、状态和滚动。"),
    "Form": ("编辑与提交", "跟随内容增高、校验字段和处理提交反馈。"),
    "Desktop": ("桌面操作", "为工作区添加标题、图标操作和状态栏。"),
    "Editing": ("列表编辑", "用键盘和鼠标选择、标记和排序。"),
    "Tool": ("工作台与工具", "在文档和可视化工作区中组织内容、移动节点、反馈和分享。"),
    "Precision": ("数值与选择", "通过输入、刻度和坐标选择精确的值。"),
    "Motion": ("动态呈现", "用数字、动效与图形传达状态。"),
    "Visual": ("比较与流向", "比较配对数据、比例、目标和流向。"),
    "Plot": ("进阶图形", "用不同形状展示分布、关系和实时变化。"),
    "Workbench": ("工作区与内容", "处理多栏阅读、引用编辑、Markdown 正文、按需加载、图片集和本地短片。"),
}
catalog_source = (SRC / "App.kt").read_text()
for key, (label, text) in EXTRA_GROUPS.items():
    members = re.findall(r'Control\("(\w+)", "' + key + '"', catalog_source)
    if members:
        GROUPS[label] = (text, " ".join(members))
ORDER = " ".join(names for _, names in GROUPS.values()).split()
CAT = {}
RECIPES = catalog.recipes()
SOURCE = ""
DOCS = [
    ("/docs/quick-start/", "快速开始"),
    ("/docs/cli/", "命令参考"),
    ("/docs/component-map/", "组件对照表"),
    ("/layouts/", "布局实验"),
    ("/blocks/", "可复制区块"),
]
REPO_URL = "https://github.com/ktpane/ktpane"
SITE_URL = "https://ktpane.aporia.top/"
# Solid brand glyph kept separate from the stroke-based icon sprite in icons.py.
GH_MARK = (
    '<svg class="gh-mark" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">'
    '<path d="M12 .3a12 12 0 0 0-3.8 23.4c.6.1.8-.3.8-.6v-2c-3.3.7-4-1.6-4-1.6-.6-1.4-1.4-1.8-1.4-1.8'
    "-1-.7.1-.7.1-.7 1.2.1 1.8 1.2 1.8 1.2 1 1.8 2.8 1.3 3.5 1 .1-.8.4-1.3.7-1.6-2.7-.3-5.5-1.3-5.5-5.9 "
    "0-1.3.5-2.4 1.2-3.2 0-.4-.5-1.6.2-3.2 0 0 1-.3 3.3 1.2a11.5 11.5 0 0 1 6 0c2.3-1.5 3.3-1.2 3.3-1.2"
    ".7 1.6.2 2.8.1 3.2.8.8 1.2 1.9 1.2 3.2 0 4.6-2.8 5.6-5.5 5.9.4.4.8 1.1.8 2.2v3.3c0 .3.2.7.8.6"
    'A12 12 0 0 0 12 .3"/></svg>'
)


def read_catalog():
    global SOURCE
    CAT.clear()
    CAT.update(catalog.read(SRC))
    if sorted(CAT) != sorted(ORDER):
        raise ValueError("Duplicate or missing component in site navigation")
    # A stale binary must not be advertised with new source code.
    SOURCE = catalog.verify(WASM, CAT)
    for n in CAT:
        slug = re.sub("([a-z])([A-Z])", r"\1-\2", n.removeprefix("Pane")).lower()
        slug = {"PaneXYPad": "xy-pad"}.get(n, slug)
        cat = next(g for g, (_, members) in GROUPS.items() if n in members.split())
        CAT[n].update(category=cat, slug=slug, url=f"/components/{slug}/")


def url(n):
    return CAT[n]["url"]


def render(route, title, main, section, desc):
    dest = DIST / route.lstrip("/")
    dest.mkdir(exist_ok=True, parents=True)
    links = "".join(
        f'<a href="/{key}/" {"aria-current=page" if key == section else ""}>{label}</a>'
        for key, label in NAV.items()
    )
    doc = f'''<!doctype html><html lang="zh-CN" data-mode="light" data-tone="jade" data-source="{SOURCE}" data-version="{esc(catalog.VERSION)}">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
{seo.metadata(route, title, desc)}
<link rel="stylesheet" href="/assets/base.css">
<link rel="stylesheet" href="/assets/samples.css"><link rel="stylesheet" href="/assets/minis.css"><link rel="stylesheet" href="/assets/docs.css">
<script>try{{for(const k of ['mode','tone']){{let v=localStorage.getItem('ktpane-'+k);if(v)document.documentElement.dataset[k]=v}}}}catch{{}}</script>
<script defer src="/assets/site.js"></script><script defer src="/assets/samples.js"></script>
<link rel="stylesheet" href="/assets/chapters.css"><link rel="stylesheet" href="/assets/guides.css">
<script defer src="/assets/live.js"></script><script defer src="/assets/experiments.js"></script>
<script defer src="/assets/guides.js"></script></head>
<body>{sprite()}<a class="skip" href="#main">跳到正文</a>
<header class="top"><div class="wide topbar">
<a class="brand" href="/">{LOGO}KtPane</a><nav>{links}</nav>
<button class="search-launch" aria-label="搜索全站">{i("find")}<span>搜索全站…</span><kbd>⌘ K</kbd></button>
<div class="tools">{tool("sun", "切换明暗主题", "data-mode-switch")}
<a class="tool github-tool" href="{REPO_URL}" target="_blank" rel="noreferrer noopener" aria-label="GitHub 仓库" title="GitHub 仓库">{GH_MARK}</a>
<a class="btn dark" href="/templates/">创建项目 {i("right")}</a>
{tool("menu", "展开导航", 'id="hamburger" aria-expanded="false"')}</div></div>
<div class="mobile-nav" hidden>{links}<a class="mobile-github" href="{REPO_URL}" target="_blank" rel="noreferrer noopener">{GH_MARK}GitHub 仓库</a></div></header>
<main id="main">{main}</main>
<footer class="wide"><div class="foot-main"><a class="brand" href="/">{LOGO}KtPane</a><div class="foot-meta">v{esc(catalog.VERSION)} · <a href="{REPO_URL}/blob/main/LICENSE" target="_blank" rel="noreferrer noopener">Apache-2.0</a></div><div class="foot-links"><a href="/docs/">文档</a><a href="/components/">组件</a><a href="/themes/">主题</a><a href="/templates/">应用模板</a><a href="{REPO_URL}" target="_blank" rel="noreferrer noopener">GitHub</a></div></div>
<div class="foot-sub">官网 <a href="{SITE_URL}">ktpane.aporia.top</a> · 仓库 <a href="{REPO_URL}" target="_blank" rel="noreferrer noopener">github.com/ktpane/ktpane</a> · 设计参考 <a href="https://panelui.dev/" target="_blank" rel="noreferrer noopener">Panel UI</a> 与 <a href="https://ui.shadcn.com/" target="_blank" rel="noreferrer noopener">shadcn/ui</a>（独立实现，无隶属关系）</div></footer>
<dialog id="search" aria-label="搜索全站"><div class="row">{i("find")}<input id="query" type="search" placeholder="搜索组件、命令或页面…" aria-label="搜索内容" autocomplete="off"><button data-dismiss><kbd>Esc</kbd></button></div>
<div class="results"></div><div class="statusbar">↑ ↓ 选择　 ↵ 打开　 Esc 关闭</div></dialog>
<dialog id="confirm" aria-labelledby="confirm-title"><h3 id="confirm-title">删除这份草稿？</h3><p>这里使用演示数据，你的本地文件会保留。</p>
<form method="dialog" class="row">{btn_ghost("取消")}<button value="yes" class="btn red">删除草稿</button></form></dialog>
<div id="message" role="status" aria-live="polite"></div></body></html>'''
    (dest / "index.html").write_text(doc)


def btn_ghost(title):
    return f'<button class="btn">{title}</button>'


def home_links():
    descriptions = [
        "安装工具链，启动第一个 Tauri 窗口。",
        f"查看 {len(ORDER)} 个控件和对应 Kotlin 用法。",
        "拖动容器和分隔条，检查布局如何切换。",
        "把完整的工作区和设置界面复制到项目。",
        "查看趋势、比较分类、用键盘核对数据。",
        "选择颜色、密度与字号，导出主题。",
        "从四套应用中选择一个起点。",
        "访问窗口、文档、剪贴板与原生对话框。",
    ]
    return "".join(
        f'<a href="/{k}/"><b>{v} {i("right")}</b><span>{d}</span></a>'
        for (k, v), d in zip(NAV.items(), descriptions, strict=True)
    )


def hero():
    return f"""<section class="hero">
    <canvas id="waves" aria-hidden="true"></canvas>
    <a class="news" href="/components/"><span>v{esc(catalog.VERSION)}</span> 探索 KtPane UI 的 {len(ORDER)} 个组件 {i("right")}</a>
    <h1>用 <em>Kotlin</em> 构建桌面应用</h1>
    <p>用 Compose Multiplatform 编写界面，以 Tauri 驱动原生窗口。<br>从一个按钮开始，搭建完整的桌面工作区。</p>
    <div class="cta"><a href="/docs/" class="btn dark">快速开始 {i("right")}</a><button class="command" data-copy="ktpane new hello" aria-label="复制 ktpane new hello 命令">{i("terminal")}<code>ktpane new hello</code>{i("copy")}</button><a href="{REPO_URL}" target="_blank" rel="noreferrer noopener" class="btn gh-cta">{GH_MARK}GitHub</a></div>
    </section>
    <section class="wide examples-wall" aria-label="交互场景">
    <div class="row spaced wall-head"><div class="row"><b>主题</b>{palettes()}</div>
    <div class="row">{tool("reset", "重置场景", 'id="reset-wall"')}<a href="/components/">浏览全部组件 {i("right")}</a></div></div>
    {wall()}
    <div class="wall-note">网页交互示意 · 进入组件详情可运行真实的 Compose / Wasm 示例</div></section>
    <section class="wide featured"><div class="row spaced"><div><h2>从组件到桌面工作区</h2><p>拖动预览区右侧边缘，看看导航栏和详情栏如何随窗口宽度变化。</p></div><a href="/layouts/workspace/" class="btn">打开布局实验 {i("right")}</a></div>
    {live("PaneScaffold", "", 430)}</section>
    <section class="wide destinations"><h2>继续探索</h2><div class="chapter-grid">
    {home_links()}</div></section>"""


def side(active):
    links = ['<div class="side-heading">开发指南</div>']
    links.extend(f'<a href="{u}">{label}</a>' for u, label in DOCS)
    links.append(
        f'<div class="side-heading">KtPane UI</div><a href="/components/" {"aria-current=page" if active == "all" else ""}>{i("grid")} 全部组件 <small>{len(ORDER)}</small></a>'
    )
    for group, (_, names) in GROUPS.items():
        links.append(f'<div class="side-heading">{group}</div>')
        for name in names.split():
            links.append(
                f'<a href="{url(name)}" {"aria-current=page" if active == name else ""}>{name}</a>'
            )
    return sidebar(links)


def searchtext(n):
    c = CAT[n]
    return " ".join(
        [
            n,
            c["slug"],
            c["title"],
            c["en"],
            c["summary"],
            c["category"],
            aliases(n),
            *(s["title"] for s in c["examples"]),
        ]
    )


def directory():
    options = "".join(f'<option value="{group}">{group}</option>' for group in GROUPS)
    filters = "".join(
        f'<button aria-pressed="{str(x == "全部").lower()}" data-category="{x}">{x}</button>'
        for x in ["全部", *GROUPS]
    )
    groups = []
    indices = {name: i for i, name in enumerate(ORDER)}
    for group, (desc, names) in GROUPS.items():
        cards = []
        for n in names.split():
            c = CAT[n]
            cards.append(f'''<article class="catalog-card" data-search="{esc(searchtext(n))}" data-component="{n}" data-digest="{c["digests"][""]}">
            <button class="run-card" aria-label="运行 {n} 示例" title="运行 Compose / Wasm 示例">{i("play")} 试用</button>
            <div class="mini">{sample(n, indices[n])}</div>
            <a href="{url(n)}"><strong>{n}</strong> <span>{c["title"]}</span>{i("out")}<p>{esc(c["summary"])}</p></a></article>''')
        groups.append(f'''<section class="family" data-group="{group}"><h2>{group}<span>{len(cards)}</span></h2>
          <p>{desc}</p><div class="card-grid">{"".join(cards)}</div></section>''')
    return f"""<div class="wide docs-layout catalog">{side("all")}<article class="body-copy">
    <div class="row spaced"><h1>组件目录</h1>{palettes()}</div>
    <p class="lead">{len(ORDER)} 个组件。点「试用」运行 Compose / Wasm，点组件名查看用法与 Kotlin 代码。</p>
    <a class="map-link" href="/docs/component-map/">按 PanelUI 或 shadcn/ui 名称查找 {i("right")}</a>
    <div class="filter"><label class="find-field">{i("find")}<input type="search" id="filter" placeholder="搜索组件或用途…" aria-label="搜索组件或用途"><kbd>/</kbd></label>
    <select id="category-select" aria-label="组件分类"><option value="全部">全部分类</option>{options}</select>
    <div class="chips">{filters}</div></div>
    <div hidden class="no-results"><h3>没有找到匹配的组件</h3><button class="btn" id="clear-filter">清空筛选</button></div>
    {"".join(groups)}</article></div>
    <dialog id="quick-demo" aria-labelledby="demo-title"><div class="row spaced"><h3 id="demo-title"></h3>{tool("close", "关闭预览", "data-close")}</div>
    <div class="viewport"><div class="pending" role="status"></div></div>
    <div class="row spaced"><button class="btn" data-again>{i("reset")} 重置</button><a class="btn dark" id="demo-link">用法与代码 {i("right")}</a></div></dialog>"""


def highlight(source):
    tokens = r'("(?:\\.|[^"\\])*"|//[^\n]*|@Composable|\b(?:val|fun|var|if|else|by|in|true|false|null|private|import|suspend|class|when|while|remember|it)\b|\b[A-Z]\w*|\b\d+(?:\.\d+)?\w*)'

    def paint(x):
        kind = (
            "lit"
            if x.startswith('"')
            else "comment"
            if x.startswith("//")
            else "name"
            if x[:1].isupper() or x.startswith("@")
            else "num"
            if x[:1].isdigit()
            else "kw"
        )
        text = esc(x)
        if kind == "lit":
            # Keep the reserved example addresses as code. Otherwise Cloudflare
            # injects a link and a decoder script into the Kotlin block.
            text = text.replace("@example.com", "<span>@</span>example.com")
        return f'<span class="{kind}">{text}</span>'

    return "".join(paint(x) if idx % 2 else esc(x) for idx, x in enumerate(re.split(tokens, source)))


def codebox(source, language="Kotlin", imports=""):
    text = highlight(source) if language == "Kotlin" else esc(source)
    extra = '<button data-imports aria-expanded="false">显示导入</button>' if imports else ""
    return f"""<div class="codebox"><div><span>{language}</span>{extra}<button data-copy-code>{i("copy")} 复制代码</button></div>
    <pre tabindex="0"><code><span hidden class="imports">{esc(imports) + chr(10) * 2 if imports else ""}</span>{text}</code></pre></div>"""


def live(name, sample_id, height, *, recipe=False, layout=False, options=""):
    if recipe:
        if name not in RECIPES or sample_id:
            raise ValueError(f"Unknown recipe {name}/{sample_id}")
        snippet = RECIPES[name]
        digest = sha256(snippet.encode()).hexdigest()
        code = codebox(snippet)
        options += " data-recipe"
    else:
        c = CAT[name]
        if sample_id not in c["samples"]:
            raise ValueError(f"Unknown sample {name}/{sample_id}")
        digest = c["digests"][sample_id]
        code = codebox(c["samples"][sample_id], imports=c["imports"] if not sample_id else c["sample_imports"])
    options += f' data-digest="{digest}" data-version="{esc(catalog.VERSION)}"'
    return viewer(name, sample_id, height, code, layout, options)


def viewer(name, sample_id, height, code, layout, options):
    sizes = "".join(
        tool(ic, title, f'data-size="{size}" aria-pressed="{str(size == "full").lower()}"')
        for size, ic, title in [
            ("full", "monitor", "填满容器"),
            ("640", "tablet", "中等宽度 640 px"),
            ("360", "phone", "窄屏 360 px"),
        ]
    )
    grip = '<button class="resize-edge" role="slider" aria-label="拖动调整预览宽度" title="拖动调整宽度" aria-valuemin="280"></button>'
    return f'''<div class="viewer" data-component="{name}" data-sample="{sample_id}" {options} {"data-experiment" if layout else ""} style="--vh:{height}px">
    <div class="vbar"><div class="v-tabs"><button data-view="preview" aria-pressed="true">{i("eye")} 预览</button><button data-view="code" aria-pressed="false">{i("code")} 代码</button></div>
    <small class="width-read"></small><div class="tools">{sizes}<span></span>
    {tool("out", "独立打开", "data-popout")}{tool("reset", "重置示例", "data-restart")}{tool("expand", "全屏预览", "data-zoom")}</div></div>
    <div class="stage"><div class="viewport"><div class="pending" role="status">正在准备示例…</div>{grip}</div></div>
    <div class="source" hidden>{code}</div></div>'''


@cache
def library_source():
    return "\n".join(file.read_text() for file in sorted(LIBRARY.glob("*.kt")))


@cache
def overloads(name):
    parts = []
    source = library_source()
    for m in re.finditer(r"(?m)^fun (?:<T(?: : Any)?> )?" + name + r"\(", source):
        pos = m.end()
        depth = 1
        while depth:
            if source[pos] == "(":
                depth += 1
            if source[pos] == ")":
                depth -= 1
            pos += 1
        parts.append("@Composable\n" + source[m.start() : pos])
    assert parts, name
    return parts


def parameters(signature):
    # Split on actual parameter boundaries, not commas in type or default expressions.
    signature = signature.split("(", 1)[1][:-1].strip().rstrip(",")
    fields = []
    start = depth = 0
    for index, char in enumerate(signature):
        if char in "(<{[":
            depth += 1
        elif char in ")}]" or (char == ">" and signature[index - 1] != "-"):
            depth -= 1
        elif char == "," and depth == 0:
            fields.append(signature[start:index].strip())
            start = index + 1
    fields.append(signature[start:].strip())
    for field in fields:
        key, rest = field.split(": ", 1)
        kind, _, default = rest.partition(" = ")
        yield key, kind, default


def api_tables(name, descriptions=None):
    variants = overloads(name)
    if descriptions is None:
        descriptions = CAT[name]["params"]
    tables, seen = [], set()
    for index, signature in enumerate(variants, 1):
        rows = []
        for key, kind, default in parameters(signature):
            seen.add(key)
            if not descriptions.get(key):
                raise ValueError(f"Missing parameter description for {name}({key})")
            rows.append(
                f"<tr><td><code>{esc(key)}</code><small>{esc(kind)}</small></td>"
                f"<td>{esc(descriptions[key])}</td><td><code>{esc(default or '必填')}</code></td></tr>"
            )
        if len(variants) > 1:
            tables.append(f"<h3>重载 {index} / {len(variants)}</h3>")
        tables.append(
            "<table><thead><tr><th>参数与类型</th><th>说明</th><th>默认值</th></tr></thead>"
            f"<tbody>{''.join(rows)}</tbody></table>"
        )
    if seen != descriptions.keys():
        raise ValueError(f"Stale parameter descriptions for {name} {descriptions.keys() - seen}")
    return "".join(tables)


def api_reference(name):
    # A related composable can share a catalog page while keeping its own
    # checked signature and defaults, separate from the main API's overloads.
    sections = []
    for symbol, descriptions in [(name, CAT[name]["params"]), *CAT[name].get("variantParams", {}).items()]:
        signatures = "\n\n".join(overloads(symbol))
        sections.append(f"""<p>在 Compose 界面中使用 <code>dev.ktpane.ui.{esc(symbol)}</code>。</p>
        {api_tables(symbol, descriptions)}
        <details><summary>查看完整 Kotlin 签名</summary>{codebox(signatures)}</details>""")
    return "".join(sections)


def detail(name, idx):
    c = CAT[name]
    prev = ORDER[idx - 1] if idx else None
    nxt = ORDER[idx + 1] if idx + 1 < len(ORDER) else None
    height = (
        380
        if name in ("AdaptivePane", "PaneScaffold")
        else 296
        if name
        in (
            "PaneList",
            "PaneListItem",
            "PaneGrid",
            "SplitPane",
            "PaneCard",
            "PaneSelect",
            "PaneDialog",
            "PaneTextArea",
        )
        else 224
    )
    height = dict(
        Panel=478,
        Action=384,
        Chart=552,
        Navigation=324,
        Input=324,
        Picker=502,
        Display=350,
        Workspace=408,
        Essential=380,
        Message=462,
        Plot=514,
        Visual=544,
        Tool=458,
        Motion=442,
        Precision=454,
        Form=430,
        Desktop=390,
        Editing=460,
    ).get(c["group"], height)
    height = {
        "PaneMenu": 278,
        "PanePopover": 315,
        "PaneDataTable": 430,
        "PaneStepper": 240,
        "PaneLaneBoard": 332,
        "PaneTable": 320,
        "PaneShare": 508,
        "PanePlot": 585,
    }.get(name, height)
    samples = []
    toc = [("preview", "交互预览"), ("usage", "基本用法"), ("examples", "场景示例")]
    for j, item in enumerate(c["examples"]):
        title = esc(item["title"])
        anchor = f"example-{j + 1}"
        toc.append((anchor, title.split(" · ")[0]))
        samples.append(f'''<section id="{anchor}" class="example-section"><h3>{title}</h3><p>{esc(item["note"])}</p>
        {live(name, str(j), max(192, height - 32))}</section>''')
    toc.extend([("keys", "键盘与焦点"), ("api", "API 参考"), ("related", "相关组件")])
    right = "".join(
        f'<a class="{"sub" if ref.startswith("example-") else ""}" href="#{ref}">{label}</a>'
        for ref, label in toc
    )
    related = "".join(f'<a class="btn" href="{url(n)}">{n}{i("right")}</a>' for n in c["related"])
    from experiments import contextual

    extra, keyboard = contextual(name, c)
    related += extra
    nav = (f'<a href="{url(prev)}">{i("left")} {prev}</a>' if prev else "<span></span>") + (
        f'<a href="{url(nxt)}">{nxt} {i("right")}</a>' if nxt else ""
    )
    return f"""<div class="wide docs-layout detail">{side(name)}<article class="body-copy">
    <div class="crumb"><a href="/components/">组件</a> {i("chev")} <a href="/components/?group={c["category"]}">{c["category"]}</a></div>
    <div class="row spaced title-line"><h1>{name}<span>{c["title"]}</span></h1>{palettes()}</div>
    <p class="lead">{esc(c["summary"])}</p>
    <section id="preview">{live(name, "", height)}<small class="hint">{i("pointer")} {esc(c["hint"])}</small></section>
    <section id="usage"><h2>基本用法</h2><p>{esc(c["advice"])}</p>
    {codebox(c["usage"], imports=c["sample_imports"])}<details><summary>运行这段代码</summary>{live(name, "usage", height)}</details></section>
    <section id="examples"><h2>场景示例</h2>{"".join(samples)}</section>
    <section id="keys"><h2>键盘与焦点</h2><p>{esc(keyboard)}</p></section>
    <section id="api"><h2>API 参考</h2>{api_reference(name)}</section>
    <section id="related"><h2>相关组件</h2><div class="row">{related}</div></section>
    <div class="page-turn">{nav}</div></article>
    <aside class="toc"><b>本页内容</b>{right}<hr><a href="/components/">返回组件目录 {i("right")}</a></aside></div>"""


def main():
    if not (SHOWCASE / "webApp.wasm").is_file():
        raise SystemExit("Build the Kotlin demos first with python3 website/wasm/build.py")
    if INDEX.is_relative_to(DIST):
        raise ValueError("Keep KTPANE_SITE_WASM outside the public KTPANE_SITE_OUTPUT directory")
    read_catalog()
    DIST.mkdir(exist_ok=True, parents=True)
    shutil.copytree(HERE / "assets", DIST / "assets", dirs_exist_ok=True)
    # Avoid including copies from desktop file sync in the public bundle.
    shutil.copytree(
        SHOWCASE, DIST / "showcase", dirs_exist_ok=True, ignore=shutil.ignore_patterns("* [0-9]*")
    )
    entries = [dict(name=n, title=CAT[n]["title"], url=url(n), text=searchtext(n)) for n in ORDER]
    for n in ORDER:
        entries.extend(
            dict(name=ex["title"], title=n, url=url(n) + f"#example-{j + 1}", text=ex["note"])
            for j, ex in enumerate(CAT[n]["examples"])
        )
    import experiments
    import guides

    chapters = guides.pages() | experiments.pages(CAT, live, codebox)
    chapters["/docs/component-map/"] = reference(CAT)
    build_chapters(render, chapters, entries)
    (DIST / "assets/search.json").write_text(json.dumps(entries, ensure_ascii=False))
    render(
        "/",
        "用 Kotlin 构建桌面应用",
        hero(),
        "",
        "KtPane 让你用 Kotlin 和 Compose Multiplatform Web/Wasm 编写桌面界面，以 Tauri 驱动原生窗口。在线体验组件、布局和应用模板。",
    )
    render(
        "/components/",
        "组件目录",
        directory(),
        "components",
        f"浏览 KtPane UI 的 {len(ORDER)} 个桌面组件，运行 Compose Wasm 示例，查看 Kotlin 用法和参数。",
    )
    for idx, n in enumerate(ORDER):
        desc = f"{CAT[n]['summary']}在线试用 {n}，查看 Kotlin 示例与 API 参数。"
        render(url(n), n + " " + CAT[n]["title"], detail(n, idx), "components", desc)
    routes = {"/", "/components/", *chapters} | {url(n) for n in ORDER}
    seo.write_site_files(DIST, routes)
    headers.write_headers(DIST)
    catalog_index.write(INDEX, catalog_index.index(DIST, CAT, ORDER, SOURCE))
    print(f"Local catalog index: {INDEX}")
    print(f"Generated {len(ORDER)} component references in {DIST}")


if __name__ == "__main__":
    main()
