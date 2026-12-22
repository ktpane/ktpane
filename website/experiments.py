"""Runnable workspaces, standalone blocks, charts and visual theme configuration."""

from pathlib import Path
from html import escape as esc
import json
import re
from icons import icon as i
from previews import palettes
from sections import SECTIONS

HERE = Path(__file__).parent
LIB = HERE.parent / "kotlin/ktpane-ui/src/dev/ktpane/ui"
LAYOUTS = {
    "adaptive": (
        "容器断点",
        "同时观察外层与两个子面板的实际可用宽度。",
        "ContainerLab",
        "AdaptivePane",
        "保持窗口大小不变，拖动下方分隔线。父容器和两个子面板独立判断布局。开启自定义选项，将默认的 600 / 960 dp 改为 380 / 700 dp。",
        [599, 600, 959, 960],
    ),
    "split": (
        "双栏编辑与预览",
        "调整左右栏的首选比例，比较改写前后的内容。",
        "EditorPreview",
        "SplitPane",
        "宽度达到 600 dp 显示左右两栏。拖动分隔条，或按 Tab 聚焦后使用左右键，每次移动 5%。默认每侧最小 220 dp，空间不足时均分。缩窄后通过标签返回编辑。",
        [360, 599, 600, 880],
    ),
    "workspace": (
        "三栏工作区",
        "调整文件栏、编辑区与属性栏，查看每一栏在窄屏下的去向。",
        "FileExplorer",
        "PaneScaffold",
        "小于 680 dp 时，点「目录」打开文件抽屉。680–919 dp 使用窄导航轨，点左边的「目」选择文稿。达到 920 dp 后显示两根拖柄。回到宽屏可找回本次预览中保留的栏宽。",
        [679, 680, 919, 920, 1120],
    ),
    "grid": (
        "网格与密度",
        "切换最小单元宽度，观察列数和已选项。",
        "PaneGrid",
        "PaneGrid",
        "分别选择几个素材，再切换紧凑、标准和宽松。列数由容器宽度、间距及单元的最小宽度共同决定。使用稳定的 ID 跟踪选择。",
        [320, 480, 768, 1024],
    ),
    "master-detail": (
        "列表与详情",
        "编辑笔记，返回原来的列表位置。",
        "PaneMasterDetail",
        "PaneMasterDetail",
        "在 640 dp 以上同时显示列表与详情。缩窄后选择笔记，输入内容再返回列表。选中项、滚动位置和每一份文稿由外层管理。",
        [360, 639, 640, 880],
    ),
    "navigation": (
        "侧栏、导航轨与抽屉",
        "在窄屏上通过抽屉访问原来的导航项。",
        "PaneDrawer",
        "PaneDrawer",
        "按 Tab 找到目录，Enter 打开，Esc 关闭并返回触发按钮。扩大容器后依次切换为图标导航轨和完整侧栏。各形态共用当前目录。",
        [360, 599, 600, 959, 960],
    ),
    "multi-split": (
        "上下与多面板",
        "折叠一栏、切换拆分方向并恢复首尾比例。",
        "PaneMultiSplit",
        "PaneMultiSplit",
        "拖动两根分隔条，聚焦后可用方向键步进 12 dp。记住比例后切换方向、折叠末栏再恢复。示例在当前会话保留偏好，跨会话由应用保存首尾比例。",
        [360, 720, 1024],
    ),
}
BLOCKS = {
    "file-explorer": (
        "文件工作区",
        "在文件、编辑器与详情面板之间切换。",
        "FileExplorer",
        504,
        "PaneScaffold PaneDrawer PaneList PaneTextArea",
        "尝试搜索「笔记」，修改标题并在另一份文件中输入。示例使用五份内存文稿，接入真实读写时请参考文档 SDK。",
        "/sdk/documents/",
    ),
    "editor-preview": (
        "编辑与预览",
        "宽屏双栏编辑，窄屏切换预览，始终共享同一份草稿。",
        "EditorPreview",
        512,
        "SplitPane AdaptivePane PaneTabs PaneTextArea",
        "在段落中输入中文，缩窄到 600 dp 以下，切换到预览再返回。末行显示 UTF-16 长度与选区位置。",
        "/templates/editor/",
    ),
    "preferences": (
        "偏好设置面板",
        "联动通知和提示音，应用设置后可以撤销。",
        "Preferences",
        458,
        "PaneCard PaneSelect PaneSwitch PaneCheckbox",
        "切换导出格式，点击应用后再撤销。恢复默认只修改草稿。示例不将设置写入磁盘。",
        "/themes/builder/",
    ),
    "unsaved-changes": (
        "未保存退出确认",
        "在关闭前处理保存、取消、放弃与失败。",
        "UnsavedChanges",
        408,
        "PaneDialog PaneTextField PaneSwitch",
        "开启模拟失败，尝试保存，关闭失败开关后再重试。这里模拟的是关闭请求，真实窗口应监听 onCloseRequested，成功后再销毁。",
        "/sdk/window/",
    ),
    "command-center": (
        "搜索与命令工作区",
        "用键盘查找一份文档，执行后回到编辑处。",
        "CommandCenter",
        454,
        "PaneCommand PaneTextArea",
        "将焦点移入编辑器，按 ⌘/Ctrl K 搜索文件。按上下键定位并回车打开，再选择返回上一份。浏览器或操作系统可能保留部分快捷键。",
        "/sdk/shortcuts/",
    ),
    "dashboard": (
        "数据看板",
        "从折线图定位到表格行，反向选择后核对访问量。",
        "Dashboard",
        800,
        "PaneLineChart PaneDataTable PaneTabs",
        "切换 7 天、14 天和空数据。表格和图表都读取同一个采样序列。表格内的文本筛选只影响列表。",
        "/charts/line/",
    ),
}
CHARTS = {
    "data": (
        "数据与状态",
        "区分加载中、无数据、零值、断点、负数与错误。",
        "ChartStates",
        "PaneLineChart",
    ),
    "line": ("折线图", "切换时间区间，逐点检查趋势和异常值。", "PaneLineChart", "PaneLineChart"),
    "area": ("面积图", "以基线为参照，比较正负变化，保留缺失区间。", "PaneAreaChart", "PaneAreaChart"),
    "bar": ("柱状图", "按类别分组，切换横向与纵向排列。", "PaneBarChart", "PaneBarChart"),
    "donut": ("环形图", "开关分类，观察总量、细小扇区和占比。", "PaneDonutChart", "PaneDonutChart"),
}
THEMES = {
    "presets": ("主题预设", "比较五种强调色与库默认值。切换预览不会覆盖应用的设置。"),
    "colors": ("九个语义色", "查看颜色值与使用位置，分别复制明暗模式的 Kotlin 常量。"),
    "builder": (
        "调色与代码导出",
        "编辑两套色板、字号、圆角与密度。真实 Compose 预览和 Kotlin 代码同步更新。",
    ),
    "compare": ("场景对照", "对照同一个表单在浅色和深色下的错误、禁用与焦点状态。"),
    "typography": ("字体与排版", "调整正文字号，同步查看标题、辅助文字、代码及中英文混排。"),
    "density": ("密度、间距与圆角", "比较紧凑和舒适两种密度，再单独调节控件圆角。"),
}
ROLES = {
    "canvas": "窗口与工作区背景",
    "surface": "卡片和输入框底色",
    "ink": "主要文字",
    "muted": "次要文字",
    "line": "控件边框与分隔线",
    "accent": "主操作与选中项",
    "onAccent": "主按钮上的文字",
    "tint": "轻强调背景",
    "danger": "错误与危险操作",
}


def links(items):
    return (
        '<div class="chapter-links">'
        + "".join(f'<a class="btn" href="{url}">{label} {i("right")}</a>' for label, url in items)
        + "</div>"
    )


def contextual(name, item):
    targets = [
        (title, "/layouts/" + slug + "/")
        for slug, (title, _, _, control, *_) in LAYOUTS.items()
        if control == name
    ]
    targets += [
        (values[0], "/blocks/" + slug + "/")
        for slug, values in BLOCKS.items()
        if name in values[4].split()
    ][:2]
    targets += [
        (values[0], "/charts/" + slug + "/") for slug, values in CHARTS.items() if name == values[2]
    ]
    if name == "PaneTheme":
        targets.append(("主题编辑器", "/themes/builder/"))
    keys = {
        "PaneAvatar": "头像向辅助技术提供姓名。需要操作时，在头像与姓名外放一个可聚焦的控件，保留独立的文字入口。",
        "PaneAvatarGroup": "Tab 进入头像组后头像展开。聚焦剩余人数，用回车或向下键打开名单，Esc 关闭并回到人数按钮。",
        "PaneChoiceCards": "纵向卡片用上下键切换，横向预览卡片用左右键切换。禁用项会被跳过。",
        "PaneComposer": "输入触发字符后，用上下键选择候选，回车或 Tab 插入，Esc 关闭。候选前的图片和图标应让焦点留在编辑器中。",
        "PaneHoverCard": "用 Tab 聚焦触发控件，等待预览出现。保持焦点并按 Esc 收起。自定义触发控件可以单独响应回车。",
        "PaneCarousel": "聚焦箭头、封面或页点，用左右键切换，Home 和 End 跳至首尾。启用自动播放时，进入焦点会暂停。",
        "PaneDeferredContent": "用 Tab 聚焦显示按钮，回车或空格显示当前条目。另一条仍须单独确认。",
        "PaneMediaGallery": "缩窄窗口，聚焦图片后用左右键横向浏览，Home 和 End 跳至首尾。回车看大图，Esc 返回。",
        "PaneChip": "按空格切换筛选。Tab 进入独立的移除按钮，按 Delete、Backspace 或回车移除该项。",
        "PaneStat": "数值和对比信息作为一组朗读。示例中的切换统计周期按钮可以用回车或空格操作。",
        "PaneSteps": "用 Tab 聚焦可用步骤，按回车或空格选择。横向使用左右键，纵向使用上下键，Home 和 End 跳到首尾可用步骤。",
        "PaneCommand": "在示例中按 ⌘/Ctrl K，使用上下键选中并回车执行。中文组词期间先确认候选。Esc 关闭。",
        "PaneMenu": "上下键从可用项中选择，回车执行。关闭后焦点回到触发控件。快捷键标签只作提示。",
        "PanePopover": "Tab 进入浮层中的操作。Esc 或点击外部关闭，焦点返回触发按钮。",
        "PaneFormField": "Tab 逐项检查。提交时聚焦第一个错误字段，保留其他内容。",
        "PaneDataTable": "表头按回车排序，表体按上下键移动，按回车选择。按行标识保留选择。",
        "PaneTabs": "左右键切换视图。将需要保留的草稿放在标签内容之外。",
        "PaneRadioGroup": "左右键更换选项，同组只允许选择一项。",
        "PaneSelect": "聚焦后按下方向键展开，使用上下键切换。Esc 取消，回车确认。",
        "PaneDialog": "Tab 在对话框内移动，按 Esc 请求关闭。破坏性操作需要主动选择。",
        "PaneTooltip": "用 Tab 聚焦触发控件，稍等后出现提示。移开焦点收起。",
        "PaneTextField": "Tab 定位输入框，Shift 加方向键选择文字。确认输入法候选后再提交。",
        "PaneTextArea": "用方向键移动光标，按住 Shift 扩大选区。滚动后请用系统输入法检查候选位置。",
        "PaneDrawer": "Esc 收起抽屉。为 returnFocus 提供触发按钮的焦点请求器。",
        "PaneMultiSplit": "Tab 聚焦分隔条。左右布局用左右键，上下布局用上下键。",
        "PaneScaffold": "Tab 到分隔条，左右键调整宽度。窄屏请提供额外的目录和属性入口。",
        "PaneLaneBoard": "聚焦卡片后，左右键换列，上下键调整顺序，回车移到下一列。也可以直接拖动。",
        "PaneFlow": "Tab 聚焦节点，四个方向键按逻辑坐标移动节点。按回车让视口移至当前节点。",
        "PaneNativeSelect": "系统 WebView 接管选单键盘事件。展开后用方向键选择，回车提交，Esc 退出。",
        "PaneButtonGroup": "沿排列方向用方向键移动焦点，跳过禁用操作。回车或空格执行。",
        "PaneFeedback": "输入法确认组词后才可提交。Esc 取消，保留外部传入的草稿。",
        "PanePlanet": "聚焦球面后用方向键旋转。按 Home 回到所选城市。",
        "SplitPane": "Tab 聚焦分隔条后，左右方向键每次改变 5% 的占比。",
    }
    if name in ("PaneTextField", "PaneTextArea", "PaneCommand"):
        targets.append(("输入法对照", "/docs/input/"))
    static = name in {
        "PaneText",
        "PaneBadge",
        "PaneProgress",
        "PaneCard",
        "PaneTheme",
        "AdaptivePane",
        "PaneSeparator",
        "PaneSpinner",
        "PaneSkeleton",
    }
    default = (
        "展示内容本身不参与 Tab 顺序。用文字补充颜色和状态，内部交互由对应控件接收焦点。"
        if static
        else "按 Tab 或 Shift + Tab 在可用控件间移动。聚焦按钮后用回车或空格操作。"
    )
    if item["group"] in ("Chart", "Plot", "Visual"):
        default = "点击绘图区或按 Tab 聚焦，左右键查看数据，Home 和 End 跳到首尾。使用数据表核对读数。"
    return "".join(f'<a class="btn" href="{u}">{v}{i("right")}</a>' for v, u in targets), keys.get(
        name, default
    )


def gallery(section, data):
    return (
        '<div class="chapter-grid">'
        + "".join(
            f'<a href="/{section}/{slug}/"><b>{r[0]} {i("right")}</b><span>{r[1]}</span></a>'
            for slug, r in data.items()
        )
        + "</div>"
    )


def preview(live, name, height, *, options="", layout=False):
    recipe = (HERE / "recipes" / (name + ".kt")).is_file()
    return live(name, "", height, recipe=recipe, options=options, layout=layout)


def pages(cat, live, codebox):
    result = {}
    # Share the order and the component documentation with the corresponding charts.
    for _, names in SECTIONS["charts"]:
        for slug in names.split():
            if slug not in CHARTS:
                component = "Pane" + slug.title().replace("-", "") + ("" if slug == "plot" else "Chart")
                item = cat[component]
                CHARTS[slug] = (item["title"], item["summary"], component, component)
    for section, title, desc, entries, sample, height in [
        (
            "layouts",
            "布局实验室",
            "拖动容器边缘，或切换临界宽度。每个面板按收到的 Compose 约束独立布局。",
            LAYOUTS,
            "ContainerLab",
            372,
        ),
        (
            "blocks",
            "可复制区块",
            "选一块能直接放进应用的界面。每个示例附完整 Kotlin 文件、使用入口和依赖。",
            BLOCKS,
            "EditorPreview",
            512,
        ),
        (
            "charts",
            "图表",
            "在 Compose 画布上查看本地样本。用鼠标或方向键检查具体数值，也可以展开数据表。",
            CHARTS,
            "PaneLineChart",
            568,
        ),
        (
            "themes",
            "主题",
            "调整应用配色与文字尺寸，查看真实控件并复制 Kotlin 主题。",
            THEMES,
            "ThemeStudio",
            422,
        ),
    ]:
        root = f"/{section}/"
        picker = palettes() if section == "themes" else ""
        result[root] = (
            title,
            desc,
            gallery(section, entries)
            + f'<section id="try"><h2>交互预览</h2>{picker}'
            + preview(live, sample, height, layout=section == "layouts")
            + "</section>",
        )
    for slug, (title, desc, sample, control, help_text, sizes) in LAYOUTS.items():
        controls = " ".join(f'<button data-width="{size}">{size}</button>' for size in sizes)
        frame = (
            live(sample, "2", 490, layout=True)
            if slug == "navigation"
            else preview(live, sample, 490, layout=True)
        )
        body = f"""<section id="preview" class="measure">
        <div class="lab-controls"><b>临界宽度</b>{controls}
        <label>自定义 <input type="number" min="280" max="2560" step="1" aria-label="自定义宽度" placeholder="px"></label>
        <label>显示比例 <select aria-label="显示比例"><option value="auto">自动</option>
        <option value="1">100%</option><option value=".75">75%</option><option value=".5">50%</option></select></label>
        <button class="btn" data-measure-reset>还原</button></div>
        {frame}<div class="readouts"><b data-dp>等待布局…</b><span data-scale></span>
        <button class="btn" data-share>复制当前链接</button></div></section>
        <section id="behavior"><h2>调整时会发生什么</h2><p>{help_text}</p>
        <p>上方的 px 表示预览窗口宽度，dp 由 Compose 在内部测量。自动模式把超宽预览缩小到当前页面，内容的实际约束保持不变。</p></section>"""
        result[f"/layouts/{slug}/"] = (
            title,
            desc,
            body
            + links(
                [
                    (control, cat[control]["url"]),
                    ("工作区模板", "/templates/desktop/"),
                    ("文件工作区", "/blocks/file-explorer/"),
                ]
            ),
        )
    for slug, (title, desc, name, height, controls, help_text, reference) in BLOCKS.items():
        body = preview(live, name, height)
        code = (HERE / "recipes" / f"{name}.kt").read_text()
        body += f"""<section id="files"><h2>带回自己的项目</h2><p>{help_text}</p>
        <p>使用本地模块 <code>ktpane-ui</code>，无需新增宿主权限。展开文件查看完整代码，在 minimal 工程里替换 App 入口。保留你的原文件备份。</p>"""
        entry = (
            "package dev.ktpane.app\n\nimport androidx.compose.runtime.Composable\nimport dev.ktpane.ui.PaneTheme\n\n@Composable\nfun App() {\n    PaneTheme { "
            + name
            + "() }\n}"
        )
        joined = code.rstrip() + "\n\n" + entry[entry.index("@Composable") :]
        body += f"""<div class="bundle"><b>webApp/src/</b>
        <button class="btn" data-copy="{esc(joined)}">{i("copy")} 复制合并版 App.kt</button></div>
        <details><summary>{name}.kt　·　界面与状态</summary>{codebox(code)}</details>
        <details><summary>App.kt　·　应用入口</summary>{codebox(entry)}</details></section>
        <section id="depends"><h2>使用的组件</h2>"""
        body += (
            links([(n, cat[n]["url"]) for n in controls.split()] + [("进一步了解", reference)])
            + "</section>"
        )
        result[f"/blocks/{slug}/"] = (title, desc, body)
    for slug, (title, desc, sample, name) in CHARTS.items():
        c = cat[name]
        body = preview(live, sample, 580)
        description = c["params"].get("data", "") + c["advice"]
        body += f'<section id="values"><h2>数据与操作</h2><p>{esc(description)}</p>'
        body += codebox(c["usage"], imports=c["sample_imports"]) + "</section>"
        if slug != "data":
            for j, ex in enumerate(c["examples"]):
                body += f'<section id="variant-{j}"><h2>{esc(ex["title"])}</h2><p>{esc(ex["note"])}</p>{live(name, str(j), 490)}</section>'
        result[f"/charts/{slug}/"] = (
            title,
            desc,
            body + links([(name + " 参数", c["url"]), ("查看数据看板", "/blocks/dashboard/")]),
        )
    for slug, (title, desc) in THEMES.items():
        result[f"/themes/{slug}/"] = (title, desc, theme(slug, live, codebox))
    return result


def color_tokens():
    src = (LIB / "Theme.kt").read_text()
    palettes = {}
    for mode in ("Light", "Dark"):
        raw = src.split(f"val {mode}PaneColors = PaneColors(", 1)[1].split("\n)", 1)[0]
        matches = re.findall(r"(\w+) = Color(?:\(0xff([\da-f]{6})\)|\.(White|Black))", raw)
        values = {
            role: (value or ("ffffff" if named == "White" else "000000"))
            for role, value, named in matches
        }
        assert list(values) == list(ROLES)
        palettes[mode.lower()] = values
    return esc(json.dumps(palettes))


def theme(slug, live, codebox):
    if slug == "compare":
        return (
            '<div class="theme-pair">'
            + "".join(
                f"<section><h2>{name}</h2>"
                + preview(live, "ThemeStudio", 522, options=f'data-pinned="{mode}"')
                + "</section>"
                for mode, name in (("light", "浅色外观"), ("dark", "深色外观"))
            )
            + "</div>"
            + links([("导出颜色与尺寸", "/themes/builder/")])
        )
    rows = "".join(
        f'<label class="tone-role"><input type="color" data-role="{key}" aria-label="{key}"><span><b>{key}</b><small>{desc}</small></span>'
        f'<button type="button" title="复制 Kotlin 色值" data-color-copy="{key}"></button></label>'
        for key, desc in ROLES.items()
    )
    form = f"""<div class="theme-bar">
        <div class="theme-mode"><button data-appearance="light">浅色</button><button data-appearance="dark">深色</button></div>
        {palettes()}<button class="btn" data-defaults>恢复默认</button>
        <button class="btn" data-share>复制配置链接</button></div>"""
    density = (
        """<div class="lab-controls">
        <label>密度<select name="density"><option value="0">舒适</option><option value="1">紧凑</option></select></label>
        <label>正文<select name="type-size">"""
        + "".join(f"<option {'selected' if x == 14 else ''}>{x}</option>" for x in range(12, 23))
        + """</select> sp</label>
        <label>圆角<input aria-label="圆角" name="radius" type="number" min="0" max="20" value="8"> dp</label></div>"""
    )
    if slug == "typography":
        form += "<p>以正文字号为基准，标题增加 8 sp，辅助文字减少 2 sp，代码减少 1 sp。主题保留应用提供的字体。调窄预览检查中文和英文的换行。</p>"
    if slug == "density":
        form += "<p>紧凑模式使用 5 dp 间距、32 dp 控件高度和 12 dp 卡片内边距。舒适模式分别使用 8、36 和 20 dp。更改圆角后，再查看输入框与按钮的焦点轮廓。</p>"
    size_controls = density if slug in ("typography", "density", "builder") else ""
    roles = f'<div class="tone-roles">{rows}</div>' if slug in ("builder", "colors") else ""
    return f"""<section id="preview" class="theme-lab" data-colors="{color_tokens()}">
    {form}{size_controls}
    <div class="theme-grid">{roles}<div>{preview(live, "ThemeStudio", 505)}
    <p class="contrast" aria-live="polite"></p></div></div>
    </section><section id="export"><h2>导出 Kotlin</h2>
    <p>复制到应用模块，在 Compose 中用 AppTheme 包裹内容。复制链接只包含配色和尺寸，预览里输入的内容不会写入链接。</p>
    <div class="theme-code">{codebox("")}</div></section>""" + links(
        [("PaneTheme 参数", "/components/theme/"), ("并排对照", "/themes/compare/")]
    )
