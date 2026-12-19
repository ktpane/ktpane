"""Lightweight HTML interactions. The live Kotlin examples are on the detail pages."""

from functools import lru_cache
from math import cos, pi, sin

from icons import icon as i, tool


def switch(label, checked=False):
    return f'<label class="switch">{label}<input type="checkbox" role="switch" {"checked" if checked else ""}></label>'


def tabs(items, key=""):
    return (
        '<div class="tabs" '
        + key
        + ">"
        + "".join(
            f'<button aria-pressed="{str(j == 0).lower()}">{label}</button>'
            for j, label in enumerate(items.split())
        )
        + "</div>"
    )


def row(items):
    return f'<div class="row">{items}</div>'


def btn(label, style="", attr=""):
    return f'<button class="btn {style}" {attr}>{label}</button>'


def tag(label, color=""):
    return f'<span class="tag {color}">{label}</span>'


def drag():
    return """<div class="drag-pair" style="--ratio:41%"><span>原稿</span>
    <button role="slider" aria-label="拖动调整分栏" aria-valuemin="20" aria-valuemax="80" aria-valuenow="41"></button>
    <span>译文</span></div>"""


def palettes():
    return (
        '<div class="tones" role="group" aria-label="主题颜色">'
        + "".join(
            f'<button data-tone="{name}" title="{label}" aria-label="{label}主题"><span style="background:{color}">{i("check")}</span></button>'
            for name, label, color in [
                ("ink", "石墨", "#292b30"),
                ("jade", "松绿", "#078463"),
                ("blue", "靛蓝", "#4f60de"),
                ("orange", "琥珀", "#e77224"),
                ("rose", "玫瑰", "#df4676"),
            ]
        )
        + "</div>"
    )


def sample(name):
    previews = {
        "PaneButton": row(
            btn(i("send") + "发布", "primary", 'data-feedback="已发布"')
            + btn("存草稿", "", 'data-feedback="草稿已保存"')
            + btn("删除", "danger", "data-confirm")
        ),
        "PaneText": '<div class="type-demo"><b>山间工作室</b><span>设计周报，星期五</span><small>最后编辑于 14:30</small></div>',
        "PaneCard": '<div class="mini-panel"><b>团队空间</b>'
        + tag("共享中")
        + "<p>8 个成员 · 24 份文档</p></div>",
        "PaneBadge": row(tag("已同步") + tag("草稿", "gray") + tag("3 条未读", "amber")),
        "PaneTheme": palettes(),
        "PaneTextField": '<input class="field" aria-label="项目名称" placeholder="输入项目名称…" maxlength="48">',
        "PaneTextArea": '<textarea class="field" rows="3" aria-label="编辑文稿">今天的设计评审&#10;记录新的想法…</textarea>',
        "PaneCheckbox": '<div class="mini-stack"><label><input type="checkbox" checked> 自动保存草稿</label><label><input type="checkbox"> 关闭前提醒我</label></div>',
        "PaneSwitch": '<div class="mini-stack">'
        + switch("桌面通知", True)
        + switch("提示音")
        + "</div>",
        "PaneRadioGroup": '<div class="mini-stack"><label><input type="radio" name="format" checked> PNG 图片</label><label><input type="radio" name="format"> JPEG 图片</label></div>',
        "PaneSelect": '<select class="field" aria-label="导出格式"><option>PNG 图片</option><option>JPEG 图片</option><option>WebP 图片</option></select>',
        "PaneTabs": tabs("概览 动态 设置"),
        "PaneList": '<div class="mini-stack">'
        + "".join(
            f'<button data-feedback="已选择{a}">{i("file")} {a}</button>'
            for a in ["项目计划", "设计规范", "工作笔记"]
        )
        + "</div>",
        "PaneListItem": f'<button class="mini-item" data-feedback="已打开设计手册">{i("book")}<span><b>设计手册</b><small>最后编辑于昨天</small></span>{i("chev")}</button>',
        "PaneGrid": '<div class="mini-grid">'
        + "".join(
            f'<button aria-pressed="{str(j == 0).lower()}">{a}</button>'
            for j, a in enumerate("海岸 山林 城市 高原 湖畔 田野".split())
        )
        + "</div>",
        "PaneProgress": '<div class="mini-stack"><label>正在同步 <output>64%</output></label><input aria-label="同步进度" type="range" value="64"></div>',
        "PaneTooltip": f'<button class="btn tip" data-tip="复制链接" data-feedback="链接已复制" aria-label="复制链接">{i("link")}</button>',
        "PaneDialog": btn("删除草稿", "", "data-confirm"),
        "PaneToastHost": btn("显示通知", "", 'data-feedback="文稿已保存"'),
        "SplitPane": drag(),
        "AdaptivePane": '<div class="mini-adapt">'
        + tabs("窄屏 中屏 宽屏", "data-adaptive")
        + '<div class="mini-columns"><span></span><span></span><span></span></div></div>',
        "PaneScaffold": f'<div class="mini-scaffold"><button aria-expanded="true" aria-label="收起或展开导航">{i("panel")} 工作区</button><div><span></span><span></span><span></span></div></div>',
    }
    return previews.get(name) or extra_sample(name)


def avatars():
    return (
        '<div class="avatars" aria-label="协作者">'
        + "".join(
            f'<span class="avatar a{n}">{text}</span>' for n, text in enumerate(["YL", "M", "肖", "+2"])
        )
        + "</div>"
    )


def wall():
    return f"""<div class="wall" id="wall">
      <div class="stack">
        <div class="tile control-tile">
          {row(btn(i("send") + "发布", "primary", "data-publish") + btn("存草稿", "", "data-feedback=草稿已保存") + btn("取消", "quiet", "data-cancel"))}
          <label class="find-field">{i("find")}<input type="search" placeholder="查找组件…" aria-label="查找组件" data-query><kbd>↵</kbd></label>
          <div class="row spaced">{row(tag("已同步") + tag("草稿", "gray"))}{switch('<span class="sr">同步设置</span>', True)}</div>
          <div class="thin"></div>
          <div class="row spaced"><label><input type="checkbox" checked> 发送通知</label><button class="subtle" data-confirm>删除草稿 {i("out")}</button></div>
        </div>
        <div class="tile">
          <div class="row spaced"><b>最近文件</b><a class="muted" href="/components/list/">{i("out")}</a></div>
          {"".join(f'<button class="fileitem" data-feedback="已选中{n}"><span class="file-icon {c}">{i(g)}</span><span>{n}<small>{info}</small></span>{i("chev")}</button>' for c, n, g, info in [("", "界面设计规范", "layers", "设计 · 4.2 MB"), ("sky", "周会纪要", "file", "文稿 · 24 KB"), ("amber", "组件资源", "folder", "文件夹 · 12 项")])}
        </div>
      </div>
      <div class="stack">
        <div class="tile stats">
          <div class="row spaced"><b>工作区访问量</b><select id="period" aria-label="统计周期"><option>近 7 天</option><option>近 30 天</option><option>近 90 天</option></select></div>
          <div class="figures"><strong id="metric">24,680</strong><span id="trend">↗ 18.6%</span></div>
          <div id="chart"></div>
        </div>
        <div class="tile cloud">
          <div class="row spaced"><b>云端备份</b>{i("cloud")}</div>
          <div class="row spaced"><span class="muted">已用空间</span><b id="pct">64%</b></div>
          <input type="range" aria-label="调整存储用量" value="64">
          <div class="row spaced"><small id="quota">6.4 GB / 10 GB</small><button class="subtle" data-sync>立即同步 {i("right")}</button></div>
        </div>
      </div>
      <div class="stack">
        <div class="tile todos">
          <div class="row spaced"><b>本周任务 <span id="amount"></span></b>{tool("plus", "新增任务", "data-add")}</div>
          <div id="todo-list">
            {"".join(f'<label><input type="checkbox" {"checked" if j < 2 else ""}><span>{label}</span><i></i></label>' for j, label in enumerate(["整理设计规范", "更新组件文档", "优化分栏布局", "测试键盘导航"]))}
          </div>
          <form hidden id="new-todo"><input class="field" placeholder="输入任务后按回车" aria-label="新任务" maxlength="40" required>{tool("check", "保存任务").replace('type="button"', 'type="submit"')}</form>
          <div class="thin"></div><div class="row spaced">{avatars()}<button class="subtle" id="filter-todo">仅待办</button></div>
        </div>
        <div class="tile split-tile"><div class="row spaced"><b>双栏编辑</b><a href="/components/split-pane/" aria-label="查看分栏组件">{i("out")}</a></div>
          {drag()}<small class="drag-info">拖动分隔条调整宽度</small>
        </div>
      </div>
      <div class="stack">
        <div class="tile calendar">
          <div class="row spaced"><b id="month"></b><div class="row">{tool("prev", "上个月", 'data-month="-1"')}{tool("chev", "下个月", 'data-month="1"')}</div></div>
          <div class="week">{"".join(f"<span>{x}</span>" for x in "日一二三四五六")}</div>
          <div id="dates"></div><div class="date-info">{i("calendar")}<span id="date-note"></span><button id="today">今天</button></div>
        </div>
        <div class="tile alerts"><div class="row spaced"><b>通知偏好</b>{i("bell")}</div>{switch("桌面通知", True)}{switch("邮件摘要")}</div>
      </div>
    </div>"""


def extra_sample(name):
    """Lightweight hints only. The adjacent play button launches the actual component."""
    controls = {
        "PaneDrawer": btn(i("panel") + " 项目目录", "", "data-open-example"),
        "PaneMasterDetail": '<div class="mini-split"><b>收件箱</b><span>本周计划</span></div>',
        "PaneMultiSplit": '<div class="mini-split"><b>文件</b><span>工作区</span><b>详情</b></div>',
        "PaneMenu": btn("更多操作 " + i("down"), "", "data-open-example"),
        "PanePopover": btn(i("layers") + " 显示选项", "", "data-open-example"),
        "PaneCommand": btn(i("find") + " 搜索命令　<kbd>⌘ K</kbd>", "", "data-open-example"),
        "PaneFormField": '<label class="mini-stack">邮箱地址<input class="field" placeholder="you@example.com" type="email"></label>',
        "PaneDataTable": '<div class="mini-stack"><b>项目　　　　负责人</b><span>海岸画册　　林冬</span><span>设计手记　　许诺</span></div>',
        "PaneSlider": '<div class="mini-stack"><label>音量<output>50%</output></label><input aria-label="音量" type="range"></div>',
        "PaneStepper": '<label>份数　<input class="field" type="number" min="1" max="100" value="2"></label>',
        "PaneCombobox": btn("选择城市　　　" + i("down"), "", "data-open-example"),
        "PaneMultiSelect": row(
            tag("摄影") + tag("旅行") + btn(i("plus") + " 标签", "", "data-open-example")
        ),
        "PaneToggleGroup": tabs("左对齐 居中 右对齐"),
        "PaneInputOTP": '<input class="field otp" aria-label="验证码" inputmode="numeric" maxlength="6" placeholder="······">',
        "PaneSearchField": '<input class="field" type="search" placeholder="搜索文档" aria-label="搜索文档">',
        "PanePasswordField": btn("••••••••　" + i("eye"), "", "data-open-example"),
        "PaneAccordion": '<details class="mini-stack"><summary>如何创建项目？</summary><code>ktpane new notes</code></details>',
        "PaneBreadcrumb": row("项目 " + i("chev") + " 设计 " + i("chev") + " 工作区"),
        "PanePagination": tabs("1 2 3 4 5"),
        "PaneTree": '<details class="mini-stack" open><summary>webApp</summary><div>　└ src / App.kt</div></details>',
        "PaneToolbar": tabs("编辑 预览 分享"),
        "PaneSeparator": '<span>文稿</span><span class="mini-separator"></span><span>历史</span>',
        "PaneAlert": tag("请检查未保存的更改", "amber"),
        "PaneEmpty": '<div class="mini-stack">' + i("folder") + "<b>还没有文件</b>创建第一份文稿</div>",
        "PaneSpinner": row('<i class="mini-spinner"></i>正在保存'),
        "PaneSkeleton": '<div class="mini-stack mini-skeleton"><b></b><b></b><b></b></div>',
    }
    if name in ("PaneLineChart", "PaneAreaChart", "PaneBarChart", "PaneDonutChart"):
        if name == "PaneDonutChart":
            return '<div class="mini-donut"></div>'
        if name == "PaneBarChart":
            return (
                '<div class="mini-bars">'
                + "".join(f'<b style="height:{n}%"></b>' for n in (45, 65, 35, 76, 58, 85, 90))
                + "</div>"
            )
        fill = "M3 61L31 40L59 53L87 13L115 34L143 8"
        shape = f'<path d="{fill}V70H3Z" fill="var(--tint)"/>' if name == "PaneAreaChart" else ""
        return f'<svg width="160" viewBox="0 0 148 72">{shape}<path d="{fill}" fill="none" stroke="var(--accent-fg)" stroke-width="3" stroke-linejoin="round"/></svg>'
    if name in controls:
        return controls[name]
    mini = _scenes().get(name)
    if mini:
        return (
            f'<button class="mp-demo" type="button" data-open-example aria-label="查看 {name} 的交互效果">'
            f'<span aria-hidden="true">{mini}</span></button>'
        )
    return btn(i("play") + " " + name.removeprefix("Pane"), "", "data-open-example")


# The whole drawing is one preview trigger, never a second set of working controls.
def _picture(svg):
    return f'<svg class="mp-svg" viewBox="0 0 192 100" aria-hidden="true">{svg}</svg>'


def _rect(x, y, width, height, fill="currentColor", opacity=1, radius=3):
    return (
        f'<rect x="{x}" y="{y}" width="{width}" height="{height}" rx="{radius}"'
        f' fill="{fill}" opacity="{opacity}"/>'
    )


def _dots(points, *, bubble=False):
    return "".join(
        f'<circle cx="{x}" cy="{y}" r="{r if bubble else 3.5}" fill="currentColor" opacity="{a}"/>'
        for x, y, r, a in points
    )


def _polygon(radii, center=(96, 50)):
    n = len(radii)
    return " ".join(
        f"{center[0] + r * sin(2 * pi * j / n):.1f},{center[1] - r * cos(2 * pi * j / n):.1f}"
        for j, r in enumerate(radii)
    )


def _plots():
    """Simple SVGs keep the directory free of Wasm downloads and live chart instances."""
    ink, muted = "var(--ink)", "var(--muted)"
    axis = '<path d="M5 18h182M5 48h182M5 78h182" stroke="var(--line)" stroke-dasharray="3 4"/>'
    dots = [
        (14, 73, 8, 0.36),
        (27, 56, 5, 0.7),
        (49, 41, 14, 0.35),
        (49, 66, 10, 0.65),
        (73, 47, 7, 0.7),
        (86, 65, 12, 0.44),
        (89, 26, 6, 1),
        (115, 38, 19, 0.8),
        (139, 59, 7, 0.45),
        (150, 27, 11, 0.45),
        (174, 18, 8, 0.9),
        (179, 37, 5, 0.6),
    ]
    rising = "M6 74L29 59L47 67L68 35L92 53L113 41L139 47L163 19L186 27"
    plots = {
        "Scatter": axis
        + _dots(dots)
        + '<path d="M9 70L182 21" stroke="currentColor" stroke-dasharray="4 3" opacity=".4"/>',
        "Bubble": axis + _dots(dots, bubble=True),
        "Heatmap": "".join(
            _rect(3 + 19 * j, 9 + 17 * k, 16, 14, opacity=0.09 + ((j * 13 + k * 9 + j * k) % 23) / 26)
            for j in range(10)
            for k in range(5)
        ),
        "Waterfall": axis
        + "".join(
            _rect(7 + j * 26, top, 20, height, fill, alpha)
            for j, (top, height, fill, alpha) in enumerate(
                [
                    (58, 32, "currentColor", 1),
                    (31, 27, "currentColor", 0.6),
                    (31, 12, muted, 0.65),
                    (19, 24, "currentColor", 0.6),
                    (19, 18, muted, 0.6),
                    (26, 11, "currentColor", 0.7),
                    (26, 64, "currentColor", 1),
                ]
            )
        ),
        "Pie": '<path d="M96 50V5A45 45 0 1 1 51 50Z" fill="currentColor"/>'
        '<path d="M93 47H48A45 45 0 0 1 93 2Z" fill="currentColor" opacity=".33"/>'
        '<path d="M96 50L72 88A45 45 0 0 1 51 50Z" stroke="var(--bg)" stroke-width="2" fill="var(--muted)"/>',
        "Radar": "".join(
            f'<polygon fill="none" stroke="var(--line)" points="{_polygon([r] * 6)}"/>'
            for r in [15, 30, 45]
        )
        + f'<polygon fill="currentColor" fill-opacity=".2" stroke="currentColor" stroke-width="2" points="{_polygon([44, 27, 43, 29, 16, 45])}"/>'
        + f'<polygon fill="none" stroke="{muted}" stroke-dasharray="3 3" points="{_polygon([27, 40, 12, 20, 36, 29])}"/>',
        "Funnel": "".join(
            _rect(96 - w / 2, 6 + 18 * j, w, 15, opacity=1 - j * 0.16)
            for j, w in enumerate([176, 141, 89, 60, 31])
        ),
        "LiveLine": axis
        + f'<path d="{rising}" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linejoin="round"/>'
        '<circle cx="186" cy="27" r="5" fill="currentColor"/><circle class="mp-beat" cx="186" cy="27" r="11" fill="currentColor" opacity=".2"/>',
        "Bump": "".join(
            f'<path d="{d}" fill="none" stroke="{c}" opacity="{a}" stroke-width="3"/>'
            for d, c, a in [
                ("M6 14C45 14 29 50 66 50S95 84 126 84S158 14 186 14", "currentColor", 1),
                ("M6 50C45 50 29 14 66 14S95 50 126 50S158 84 186 84", muted, 0.5),
                ("M6 84C45 84 29 84 66 84S95 14 126 14S158 50 186 50", "currentColor", 0.36),
            ]
        )
        + "".join(
            f'<circle cx="{x}" cy="{y}" r="4.5" fill="currentColor" stroke="var(--bg)"/>'
            for x, y in [(6, 14), (66, 50), (126, 84), (186, 14)]
        ),
        "Candlestick": axis
        + "".join(
            f'<path d="M{x} {top - 8}v{height + 17}" stroke="{c}" stroke-width="1.5"/>'
            + _rect(x - 5, top, 10, height, c, 1, 1)
            for x, top, height, c in [
                (11, 58, 19, muted),
                (30, 44, 28, "currentColor"),
                (49, 40, 13, "currentColor"),
                (68, 46, 25, muted),
                (87, 39, 27, "currentColor"),
                (106, 24, 21, "currentColor"),
                (125, 25, 15, muted),
                (144, 30, 24, muted),
                (163, 21, 26, "currentColor"),
                (182, 14, 12, "currentColor"),
            ]
        ),
        "Hex": "".join(
            f'<polygon fill="currentColor" opacity="{0.1 + ((j * 3 + k * 13) % 17) / 20}" points="{_polygon([9] * 6, (16 + 17 * j + 8.5 * (k % 2), 13 + k * 15))}"/>'
            for j in range(10)
            for k in range(6)
        ),
        "MirrorArea": '<path d="M4 50V39L24 26L52 31L76 9L100 26L120 22L145 30L169 11L188 25V50Z" fill="currentColor" opacity=".82"/>'
        '<path d="M4 53V64L24 71L52 89L76 72L100 83L120 92L145 70L169 80L188 63V53Z" fill="currentColor" opacity=".3"/>',
        "PolarArea": "".join(
            f'<path d="M96 50 l{r * sin(a):.2f} {-r * cos(a):.2f} A{r} {r} 0 0 1 {96 + r * sin(a + pi / 4):.2f} {50 - r * cos(a + pi / 4):.2f} Z" stroke="var(--bg)" stroke-width="1.5" fill="currentColor" opacity="{0.32 + j * 0.09}"/>'
            for j, r in enumerate([38, 26, 45, 27, 21, 47, 37, 29])
            for a in [j * pi / 4]
        ),
        "Pyramid": "".join(
            f'<path d="M{96 - 17 * j} {5 + 18 * j}h{34 * j}l15 16H{81 - 17 * j}Z" fill="currentColor" opacity="{1 - 0.16 * j}"/>'
            for j in range(5)
        ),
        "Ring": "".join(
            f'<circle cx="96" cy="50" fill="none" stroke="currentColor" opacity="{a}" r="{r}" stroke-width="8" stroke-linecap="round" stroke-dasharray="{span} 300" transform="rotate(-90 96 50)"/>'
            for r, span, a in [(42, 226, 0.92), (30, 119, 0.66), (18, 50, 0.36)]
        ),
        "Sankey": '<g fill="none" stroke="currentColor" opacity=".3"><path d="M16 26C92 26 97 30 176 30" stroke-width="30"/>'
        '<path d="M16 51C92 51 97 82 176 82" stroke-width="16"/><path d="M16 82C92 82 97 53 176 53" stroke-width="16"/></g>'
        + _rect(7, 10, 10, 50)
        + _rect(7, 73, 10, 18)
        + _rect(175, 14, 10, 48)
        + _rect(175, 73, 10, 18),
        "Treemap": _rect(3, 6, 88, 88)
        + _rect(94, 6, 58, 54, opacity=0.6)
        + _rect(155, 6, 34, 54, ink, 0.35)
        + _rect(94, 63, 38, 31, opacity=0.28)
        + _rect(135, 63, 54, 31, opacity=0.8),
    }
    scenes = {"Pane" + key + "Chart": _picture(svg) for key, svg in plots.items()}
    scenes["PanePlot"] = _picture(
        axis
        + '<path d="M6 57L29 47L47 54L68 14L92 39L113 29L139 27L163 6L186 12V49L163 35L139 65L113 55L92 65L68 51L47 85L29 70L6 90Z" fill="currentColor" opacity=".17"/>'
        + f'<path d="{rising}" stroke="currentColor" stroke-width="2" fill="none"/>'
        + _dots(
            [
                (x, y, 0, 1)
                for x, y in [
                    (6, 74),
                    (29, 59),
                    (47, 67),
                    (68, 35),
                    (92, 53),
                    (113, 41),
                    (139, 47),
                    (163, 19),
                    (186, 27),
                ]
            ]
        )
    )
    return scenes


def _calendar(multiple):
    def cell(day):
        active = day in (12, 16) if multiple else day == 14
        span = multiple and 12 < day < 16
        style = "mp-active" if active else "mp-soft" if span else ""
        return f'<span class="{style}">{day}</span>'

    return (
        '<span class="mp-calendar"><b>2028 · 02</b>' + "".join(cell(n) for n in range(7, 28)) + "</span>"
    )


def _strips(*styles):
    return (
        '<span class="mp-lines">'
        + "".join(f'<span style="width:{n}%"></span>' for n in styles)
        + "</span>"
    )


def _box(body, cls=""):
    return f'<span class="mp-box {cls}">{body}</span>'


def _flex(*parts):
    children = "".join(part if part.startswith("<") else f"<span>{part}</span>" for part in parts)
    return f'<span class="mp-flex">{children}</span>'


def _column(*parts):
    return '<span class="mp-column">' + "".join(parts) + "</span>"


def _chip(text, cls=""):
    return f'<span class="mp-chip {cls}">{text}</span>'


def _progress(amount):
    return f'<span class="mp-progress"><span style="width:{amount}%"></span></span>'


@lru_cache(maxsize=1)
def _scenes():
    """Small diagrams for controls that depend on pointer state or Kotlin data."""
    people = "".join(f"<span>{text}</span>" for text in ["林", "J", "夏", "+3"])
    picture = _picture(
        '<rect x="2" y="2" width="188" height="96" rx="9" fill="var(--tint)"/>'
        '<circle cx="145" cy="26" r="10" fill="currentColor" opacity=".55"/>'
        '<path d="M2 84 L62 26 134 97H11Q2 97 2 88Z" opacity=".72" fill="currentColor"/>'
        '<path d="M82 97L136 44L190 88Q190 97 181 97Z" fill="currentColor" opacity=".44"/>'
    )
    waves = _picture(
        "".join(
            _rect(2 + n * 5, 50 - h / 2, 3, h, opacity=0.95 if n < 24 else 0.24)
            for n in range(38)
            for h in [12 + abs(round(55 * sin(n * 0.28) * cos(n * 1.42))) + n % 5]
        )
    )
    point_field = _picture(
        "".join(
            f'<circle cx="{x * 11 + 8}" cy="{y * 11 + 6}" r="{2.25 if 6 < x < 11 and 2 < y < 7 else 1.1}" fill="currentColor" opacity="{0.8 if 6 < x < 11 and 2 < y < 7 else 0.27}"/>'
            for x in range(17)
            for y in range(9)
        )
    )
    steps = _flex(_chip(i("check"), "mp-active"), "─", _chip("2", "mp-soft"), "─", _chip("3"))
    thumb = _picture(
        '<rect x="1" y="1" width="190" height="98" rx="8" fill="var(--tint)"/>'
        '<path d="M114 2v96M2 36h188" stroke="currentColor" stroke-dasharray="4 2"/>'
        '<circle cx="114" cy="36" r="6" fill="currentColor" stroke="var(--bg)" stroke-width="2"/>'
    )
    table = _box(
        _column(
            _flex("<b>项目</b>", "<b>版本</b>"),
            _flex("设计规范", "<small>1.2</small>"),
            _flex("草稿箱", "<small>1.0</small>"),
        )
    )
    stack = _column(
        _flex(i("folder"), "项目文件"), _flex(i("file"), "界面设计"), _flex(i("file"), "产品手册")
    )
    currency = _flex("<strong>38.50</strong>", _chip("CNY " + i("down"), "mp-soft"))
    chat = _column(_chip("周六几点见？", "mp-in"), _chip("九点南门见。", "mp-out mp-soft"))
    usage = _column(_flex("工作区空间", "<b>72%</b>"), _progress(72), "<small>7.2 GB / 10 GB</small>")
    titles = _column("<b>项目手册</b>", _strips(100, 76, 93))
    date = _flex(i("calendar"), "2028-02-29", i("down"))
    sidebar = _column(i("panel"), i("file"), i("layers"))
    pane = _flex(sidebar, _strips(86, 60, 96, 73))
    scenes = {
        "Avatar": '<span class="mp-face">周</span>',
        "AvatarGroup": f'<span class="mp-people">{people}</span>',
        "AspectRatio": picture,
        "Carousel": _flex(i("prev"), picture, i("chev")),
        "CodeBlock": _box(
            _column(_flex("<small>Kotlin</small>", i("copy")), '<code>PaneText("你好")</code>')
        ),
        "Kbd": _flex(*[f"<kbd>{key}</kbd>" for key in ("⌘", "Shift", "K")]),
        "Chip": _flex(_chip("设计 " + i("close"), "mp-soft"), _chip("灵感"), _chip("文档")),
        "Stat": _column(
            "<small>本周新增</small>", _flex("<strong>1,284</strong>", _chip("↗ 16%", "mp-soft"))
        ),
        "Timeline": _column(
            _flex("<small>09:10</small>", "●  新建项目"),
            _flex("<small>12:30</small>", "●  邀请同事"),
            _flex("<small>15:15</small>", "○  等待评审"),
        ),
        "Steps": _column(steps, "<small>第 2 步 · 选择样式</small>"),
        "ButtonGroup": '<span class="mp-group"><span>撤销</span><span>重做</span><span>保存</span></span>',
        "InputGroup": _box(_flex("<small>https://</small>", "ktpane", "<small>.dev</small>")),
        "Label": _column("<b>项目名称</b>", _box("旅行手册")),
        "Toggle": _flex(_chip("<b>B</b>", "mp-soft"), _chip("<em>I</em>"), _chip("<u>U</u>")),
        "Marker": "在<mark>文字</mark>中查找<mark>文字</mark>",
        "Direction": _column(_flex(i("right"), "简体中文"), _flex("العربية", i("left"))),
        "AlertDialog": _box(
            _column("<b>确定移除草稿？</b>", _flex(_chip("取消"), _chip("移除", "mp-danger")))
        ),
        "NavigationMenu": _flex("首页", _chip("文档 " + i("down"), "mp-soft"), "模板"),
        "Sheet": _box(
            _column(
                '<span class="mp-handle"></span>',
                _flex(i("copy"), "复制副本"),
                _flex(i("link"), "分享链接"),
            )
        ),
        "ChoiceCards": _flex(
            _box(_column(i("grid"), "网格"), "mp-selected"), _box(_column(i("layers"), "列表"))
        ),
        "ProgressButton": _chip('<span class="mini-spinner"></span> 导出中 64%', "mp-soft"),
        "Attachment": _box(
            _flex(i("file"), _column("<b>行程清单.txt</b>", "<small>2.4 KB</small>"), i("close"))
        ),
        "Bubble": chat,
        "Message": _column(_flex("小林", "<small>09:15</small>"), _chip("周末一起去美术馆？", "mp-in")),
        "MessageScroller": _column(chat, _flex(i("down"), "<small>跳到最新</small>")),
        "Prompt": _box(
            _column(
                "<small>写一条便笺…</small>", _flex(i("plus"), _chip(i("send") + " 记下", "mp-active"))
            )
        ),
        "Questionnaire": _column(
            "<b>何时出发？</b>", _flex(_chip("● 上午", "mp-soft"), _chip("○ 下午"))
        ),
        "Trace": _column(
            _flex(i("check"), "整理文稿", "<small>完成</small>"),
            _flex(i("down"), "核对标题", "<small>展开</small>"),
            _strips(81, 64),
        ),
        "Citations": _column(
            _flex("参考资料", _chip("1", "mp-soft"), _chip("2"), _chip("3")), _box("参观指南 · 第 3 页")
        ),
        "Rating": '<span class="mp-stars">★★★★<span>★</span></span>',
        "Calendar": _calendar(False),
        "DatePicker": _box(date),
        "DateRangePicker": _calendar(True),
        "TimePicker": _column(
            _flex("<small>＋</small>", "<small>＋</small>"),
            _flex(_chip("09"), ":", _chip("30")),
            _flex("<small>−</small>", "<small>−</small>"),
        ),
        "ColorPicker": _column(
            '<span class="mp-swatches">'
            + "".join(
                f'<span style="background:#{color}"></span>'
                for color in ("007263", "425dce", "804cc2", "dc5476", "e68d35")
            )
            + "</span>",
            "<code>#007263</code>",
        ),
        "ContextMenu": _box(
            _column(_flex(i("copy"), "复制", "<kbd>⌘ C</kbd>"), _flex(i("folder"), "移至文件夹"))
        ),
        "Menubar": _box(_flex("文件", "编辑", "视图", "窗口")),
        "HoverCard": _box(
            _flex('<span class="mp-face">林</span>', _column("<b>林冬</b>", "<small>产品设计师</small>"))
        ),
        "Collapsible": _box(_column(_flex(i("down"), "项目详情"), _strips(76, 93))),
        "ScrollArea": _box(_flex(_strips(72, 91, 96, 74, 53), '<span class="mp-rail"></span>')),
        "Sidebar": _box(stack),
        "NavRail": _box(pane),
        "Inspector": _box(
            _column(_flex("<b>属性</b>", i("more")), _flex(_chip("W　342"), _chip("H　160")))
        ),
        "DocumentTabs": _flex(_chip("App.kt " + i("close"), "mp-soft"), "Main.kt", i("plus")),
        "Planet": _picture(
            '<g fill="none" stroke="currentColor" transform="rotate(20 96 50)"><circle cx="96" cy="50" r="45" fill="var(--tint)"/>'
            '<ellipse cx="96" cy="50" rx="27" ry="45"/><ellipse cx="96" cy="50" rx="10" ry="45"/>'
            '<ellipse cx="96" cy="50" rx="45" ry="15"/><ellipse cx="96" cy="50" rx="45" ry="30"/>'
            '<path d="M51 50h90"/><circle cx="120" cy="40" r="5" fill="currentColor"/></g>'
        ),
        "RollingNumber": '<strong class="mp-number">12,680</strong>',
        "Soundwave": waves,
        "ThinkingOrbs": '<span class="mp-orbs"><span></span><span></span><span></span></span>',
        "TiltCard": _box(_column(i("layers"), "<b>设计档案</b>", "<small>第 08 期</small>"), "mp-tilt"),
        "Micro": _box(_column(_flex(i("folder"), "正在整理", "3 / 5"), _progress(60))),
        "Kpi": _column(
            _flex("<strong>84.2%</strong>", _chip("+4.5%", "mp-soft")),
            _picture(
                '<path d="M2 90L42 47L66 65L101 18L123 39L164 8L190 19" stroke="currentColor" fill="none" stroke-width="4"/>'
            ),
        ),
        "AnimatedBadge": _chip('<span class="mp-dot"></span> 在线', "mp-soft"),
        "CircularText": _picture(
            "".join(
                f'<text transform="translate(96 50) rotate({j * 360 / 20:.1f}) translate(0 -36)" font-size="10" text-anchor="middle" fill="currentColor">{c}</text>'
                for j, c in enumerate("KTPANE UI · KOTLIN ·")
            )
        ),
        "Marquee": _flex(_chip("Kotlin"), _chip("Wasm", "mp-soft"), _chip("Tauri")),
        "BarPicker": _picture(
            "".join(
                _rect(5 + 16 * j, 93 - v, 11, v, opacity=1 if j == 4 else 0.28, radius=2)
                for j, v in enumerate([23, 45, 32, 61, 86, 64, 26, 42, 56, 31, 68, 43])
            )
        ),
        "RangeMeter": _column(
            "<b>42</b>",
            _picture(
                "".join(
                    _rect(3 + j * 6, 83 - v, 2.5, v, opacity=1 if j <= 13 else 0.26, radius=1)
                    for j in range(32)
                    for v in [19 + max(0, 50 - abs(j - 13) * 9) + (j % 5 == 0) * 9]
                )
            ),
        ),
        "CurrencyInput": _box(currency),
        "Exchange": _column(_box(_flex("100.00", "USD")), "⇅", _box(_flex("700.00", "CNY"))),
        "DayGrid": _picture(
            "".join(
                f'<circle cx="{x * 13 + 6}" cy="{y * 13 + 10}" r="{1 + (x * 7 + y * 3) % 5}" fill="currentColor" opacity="{0.2 + ((x * y + 5) % 8) / 10}"/>'
                for x in range(15)
                for y in range(7)
            )
        ),
        "XYPad": thumb,
        "EmojiPicker": '<span class="mp-emoji">😊　☀️　💡<br>🌸　🌿　📚</span>',
        "ModelPicker": _box(
            _column(
                _flex(i("find"), "<small>查找模型</small>"), _flex("●  Oak", "★"), _flex("○  Reef", "☆")
            )
        ),
        "Usage": usage,
        "DateTimePicker": _column(_box(date), _flex(i("clock"), "10 : 15")),
        "Frame": _box(_column(_flex(i("file"), "工作手记", i("more")), _strips(88, 65, 93))),
        "Table": table,
        "NativeSelect": _box(_flex("简体中文", i("down"))),
        "ScrollHeader": _box(titles),
        "TableOfContents": _column(
            "<small>本页内容</small>", _chip("快速开始", "mp-soft"), "接入现有工程"
        ),
        "Feedback": _box(_column("<b>这有帮助吗？</b>", _flex(_chip("是", "mp-soft"), _chip("否")))),
        "TapMenu": _flex(_chip(i("copy")), _chip(i("more"), "mp-active"), _chip(i("link"))),
        "ShareSheet": _column(
            "<b>分享至</b>", _flex(_chip(i("copy") + " 复制"), _chip(i("link") + " 链接"))
        ),
        "Share": _box(_flex(i("link"), "项目链接", _chip(i("copy"), "mp-soft"))),
        "PageHeader": _column(
            _flex(i("prev"), "<b>工作档案</b>", _chip(i("plus") + " 新建", "mp-active")),
            _strips(97, 74),
        ),
        "StatusBar": _box(_flex('<span class="mp-dot"></span>', "已保存", "<small>行 8，列 24</small>")),
        "Icon": _flex(i("folder"), i("bell"), i("calendar"), i("send"), i("layers")),
        "IconButton": _flex(_chip(i("plus"), "mp-active"), _chip(i("copy")), _chip(i("more"))),
        "SelectionMode": _column(
            _chip(i("check") + " 调研记录", "mp-soft"),
            _chip(i("check") + " 设计方案", "mp-soft"),
            _chip(i("file") + " 会议纪要", "mp-selected"),
        ),
        "TagInput": _box(
            _flex(_chip("设计 " + i("close"), "mp-soft"), _chip("开发 " + i("close")), "▏")
        ),
        "Sortable": _column(
            _flex("⠿", "序章", i("down")),
            _chip("⠿　简介　" + i("prev"), "mp-soft"),
            _flex("⠿", "附录", i("down")),
        ),
        "AutoTextArea": _box(_column("写下今天的想法…", _strips(91, 65, 87), "<small>3 行</small>")),
        "Form": _column(
            _box(_flex("<b>姓名</b>", "林冬")),
            _box(_flex("<b>城市</b>", "杭州")),
            _chip("提交", "mp-active"),
        ),
        "Notification": _box(
            _flex(i("bell"), _column("<b>导出完成</b>", "<small>3 份文档</small>"), i("close"))
        ),
        "CommandDock": _box(_flex(i("find"), i("layers"), i("plus"), i("folder"), i("more"))),
        "Canvas": point_field,
        "Workbench": _box(_flex(sidebar, thumb)),
        "Flow": _picture(
            '<path d="M44 50C97 50 99 20 135 20 M44 50C97 50 99 80 135 80" fill="none" stroke="currentColor" stroke-width="2"/>'
            + _rect(4, 35, 50, 30)
            + _rect(131, 5, 55, 30, opacity=0.5)
            + _rect(131, 65, 55, 30, opacity=0.27)
        ),
        "LaneBoard": _flex(
            *[
                _box(_column("<b>" + label + "</b>", _strips(*widths)))
                for label, widths in [("待办", [90, 65, 84]), ("完成", [94, 62])]
            ]
        ),
        "NotFound": _column(
            "<strong>404</strong>", "<small>没有找到文件</small>", _chip("返回目录", "mp-soft")
        ),
    }
    return {"Pane" + key: value for key, value in scenes.items()} | _plots()
