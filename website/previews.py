"""Interactive home page and static, lazy-loaded previews of the real Kotlin examples."""

from icons import icon as i, tool


def switch(label, checked=False):
    return f'<label class="switch">{label}<input type="checkbox" role="switch" {"checked" if checked else ""}></label>'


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


# Each image contains light and dark captures of six consecutive catalog entries.
SHEET_ROWS = 6
TONES = ("jade", "ink", "orange", "blue", "rose")


def sheet_name(index, tone):
    return f"{tone}-{index}"


def sample(name, index):
    sheet, row = divmod(index, SHEET_ROWS)
    return (
        f'<button type="button" class="compose-card" data-open-example data-row="{row}" '
        f'data-sheet="{sheet}" style="--row:{row};--rows:{SHEET_ROWS}" '
        f'aria-label="试用 {name}"><img alt="" decoding="async"></button>'
    )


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
