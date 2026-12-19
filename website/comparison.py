"""Cross-reference desktop web patterns by use, independent of implementation details."""

from html import escape as esc

REFERENCES = {
    "PanelUI Web": {
        "Alert": "PaneAlert",
        "Alert Dialog": "PaneAlertDialog",
        "Avatar": "PaneAvatar",
        "Badge": "PaneBadge",
        "Bar Picker": "PaneBarPicker",
        "Breadcrumb": "PaneBreadcrumb",
        "Button": "PaneButton",
        "Button Group": "PaneButtonGroup",
        "Canvas": "PaneCanvas",
        "Card": "PaneCard",
        "Checkbox": "PaneCheckbox",
        "Chip": "PaneChip",
        "Choice Cards": "PaneChoiceCards",
        "Citations": "PaneCitations",
        "Color Picker": "PaneColorPicker",
        "Combobox": "PaneCombobox",
        "Command": "PaneCommand",
        "Command Dock": "PaneCommandDock",
        "CurrencyInput": "PaneCurrencyInput",
        "Date Picker": "PaneDatePicker",
        "Day Grid": "PaneDayGrid",
        "Dialog": "PaneDialog",
        "Emoji Picker": "PaneEmojiPicker",
        "Exchange": "PaneExchange",
        "Feedback": "PaneFeedback",
        "Field": "PaneFormField",
        "Flow": "PaneFlow",
        "Frame": "PaneFrame",
        "Input": "PaneTextField",
        "Inspector": "PaneInspector",
        "KPI": "PaneKpi",
        "Label": "PaneLabel",
        "Lane Board": "PaneLaneBoard",
        "Menu": "PaneMenu",
        "Message": "PaneMessage",
        "Micro": "PaneMicro",
        "Model Picker": "PaneModelPicker",
        "Nav Rail": "PaneNavRail",
        "Navigation Menu": "PaneNavigationMenu",
        "Not Found": "PaneNotFound",
        "Pagination": "PanePagination",
        "Planet": "PanePlanet",
        "Prompt": "PanePrompt",
        "Radio Group": "PaneRadioGroup",
        "Range Meter": "PaneRangeMeter",
        "Rolling Number": "PaneRollingNumber",
        "Scroll Area": "PaneScrollArea",
        "Scroll Header": "PaneScrollHeader",
        "Select": "PaneSelect",
        "Share": "PaneShare",
        "Sheet": "PaneSheet",
        "Slider": "PaneSlider",
        "Soundwave": "PaneSoundwave",
        "Spinner": "PaneSpinner",
        "Stat": "PaneStat",
        "Steps": "PaneSteps",
        "Switch": "PaneSwitch",
        "Table": "PaneTable",
        "Table of Contents": "PaneTableOfContents",
        "Tabs": "PaneTabs",
        "Tap Menu": "PaneTapMenu",
        "Textarea": "PaneTextArea",
        "Thinking Orbs": "PaneThinkingOrbs",
        "Tilt Card": "PaneTiltCard",
        "Time Picker": "PaneTimePicker",
        "Timeline": "PaneTimeline",
        "Toast": "PaneToastHost",
        "Toolbar": "PaneToolbar",
        "Tooltip": "PaneTooltip",
        "Usage": "PaneUsage",
        "Workbench": "PaneWorkbench",
        "XY Pad": "PaneXYPad",
    },
    "PanelUI Charts": {
        "Area Chart": "PaneAreaChart",
        "Bar Chart": "PaneBarChart",
        "Bubble Chart": "PaneBubbleChart",
        "Bump Chart": "PaneBumpChart",
        "Candlestick Chart": "PaneCandlestickChart",
        "Funnel Chart": "PaneFunnelChart",
        "Heatmap Chart": "PaneHeatmapChart",
        "Hex Chart": "PaneHexChart",
        "Line Chart": "PaneLineChart",
        "Live Line Chart": "PaneLiveLineChart",
        "Mirror Area Chart": "PaneMirrorAreaChart",
        "Pie Chart": "PanePieChart",
        "Plot": "PanePlot",
        "Polar Area Chart": "PanePolarAreaChart",
        "Pyramid Chart": "PanePyramidChart",
        "Radar Chart": "PaneRadarChart",
        "Ring Chart": "PaneRingChart",
        "Sankey Chart": "PaneSankeyChart",
        "Scatter Chart": "PaneScatterChart",
        "Treemap Chart": "PaneTreemapChart",
        "Waterfall Chart": "PaneWaterfallChart",
    },
    "shadcn/ui": {
        "Accordion": "PaneAccordion",
        "Alert": "PaneAlert",
        "Alert Dialog": "PaneAlertDialog",
        "Aspect Ratio": "PaneAspectRatio",
        "Attachment": "PaneAttachment",
        "Avatar": "PaneAvatar",
        "Badge": "PaneBadge",
        "Breadcrumb": "PaneBreadcrumb",
        "Bubble": "PaneBubble",
        "Button": "PaneButton",
        "Button Group": "PaneButtonGroup",
        "Calendar": "PaneCalendar",
        "Card": "PaneCard",
        "Carousel": "PaneCarousel",
        "Chart": "PaneLineChart",
        "Checkbox": "PaneCheckbox",
        "Code Block": "PaneCodeBlock",
        "Collapsible": "PaneCollapsible",
        "Combobox": "PaneCombobox",
        "Command": "PaneCommand",
        "Context Menu": "PaneContextMenu",
        "Data Table": "PaneDataTable",
        "Date Picker": "PaneDatePicker",
        "Dialog": "PaneDialog",
        "Direction": "PaneDirection",
        "Drawer": "PaneDrawer",
        "Dropdown Menu": "PaneMenu",
        "Empty": "PaneEmpty",
        "Field": "PaneFormField",
        "Hover Card": "PaneHoverCard",
        "Input": "PaneTextField",
        "Input Group": "PaneInputGroup",
        "Input OTP": "PaneInputOTP",
        "Item": "PaneListItem",
        "Kbd": "PaneKbd",
        "Label": "PaneLabel",
        "Marker": "PaneMarker",
        "Menubar": "PaneMenubar",
        "Message": "PaneMessage",
        "Message Scroller": "PaneMessageScroller",
        "Native Select": "PaneNativeSelect",
        "Navigation Menu": "PaneNavigationMenu",
        "Pagination": "PanePagination",
        "Popover": "PanePopover",
        "Progress": "PaneProgress",
        "Questionnaire": "PaneQuestionnaire",
        "Radio Group": "PaneRadioGroup",
        "Resizable": "SplitPane",
        "Scroll Area": "PaneScrollArea",
        "Select": "PaneSelect",
        "Separator": "PaneSeparator",
        "Sheet": "PaneSheet",
        "Sidebar": "PaneSidebar",
        "Skeleton": "PaneSkeleton",
        "Slider": "PaneSlider",
        "Spinner": "PaneSpinner",
        "Switch": "PaneSwitch",
        "Table": "PaneTable",
        "Tabs": "PaneTabs",
        "Textarea": "PaneTextArea",
        "Toast": "PaneToastHost",
        "Toggle": "PaneToggle",
        "Toggle Group": "PaneToggleGroup",
        "Tooltip": "PaneTooltip",
        "Trace": "PaneTrace",
        "Typography": "PaneText",
    },
}

SOURCES = {
    "PanelUI Web": "https://panelui.dev/docs/web/components",
    "PanelUI Charts": "https://panelui.dev/docs/web/components",
    "shadcn/ui": "https://ui.shadcn.com/docs/components",
}

# Describe where the application or host must take over, in the same row as the demo.
NOTES = {
    "PaneMarker": "同名但用途不同。shadcn/ui Marker 标注对话中的系统状态，PaneMarker 高亮文本匹配项。",
    "PaneShare": "本地成员与角色。实际邀请、鉴权和持久化由应用完成。",
    "PaneExchange": "按给定整数比例换算，不请求实时汇率。",
    "PaneFeedback": "提供草稿、长度检查和回调，提交目标由应用指定。",
    "PaneFlow": "移动节点、平移画布、按 ID 连线。图的存取和历史记录由应用管理。",
    "PaneLaneBoard": "应用内移动卡片，使用受控列表，不写入数据库。",
    "PaneModelPicker": "本地选项、筛选与收藏。未接入模型服务。",
    "PaneSoundwave": "根据输入电平绘制，示例不访问麦克风。",
    "PanePlanet": "球面经纬网、坐标点和示意陆块，适合展示相对位置。",
    "PaneLiveLineChart": "示例用定时器追加本地读数，应用可提供实时数据。",
    "PanePlot": "支持共享坐标域中的线、点、区间带和参考线。",
    "PanePrompt": "演示本地输入和回调，模型调用由应用处理。",
    "PaneNativeSelect": "嵌入系统 WebView 的 HTML select，外观和键盘行为取决于平台。",
    "PaneAttachment": "用于展示附件和操作。访问本地文件需要接入宿主权限。",
    "SplitPane": "两栏分隔。三栏与垂直布局另见 PaneMultiSplit。",
    "PaneTable": "只读表格。排序、筛选和选择另见 PaneDataTable。",
    "PaneLineChart": "作为图表入口，其他图形可在图表目录中选择。",
    "PaneToastHost": "适合短提示。队列、重试、撤销另见 PaneNotification。",
    "PaneFormField": "单个输入的标签、提示及错误。多字段校验见 PaneForm。",
    "PaneCommandDock": "内联筛选、方向键选择、回车执行或 Esc 收起。需要模态搜索和全局快捷键时使用 PaneCommand。",
    "PaneText": "排版、密度及颜色可在主题编辑器中统一配置。",
}


def aliases(name):
    return " ".join(
        key for mapping in REFERENCES.values() for key, target in mapping.items() if target == name
    )


def reference(catalog):
    groups = []
    count = len(set(target for mapping in REFERENCES.values() for target in mapping.values()))
    for index, (source, mapping) in enumerate(REFERENCES.items()):
        rows = []
        for label, name in mapping.items():
            c = catalog[name]
            note = NOTES.get(name, c["summary"])
            rows.append(f"""<li><a href="{c["url"]}"><span>{esc(label)}</span><code>{name}</code>
                 <small>{esc(note)}</small></a></li>""")
        groups.append(f"""<section id="source-{index}" data-origin="{esc(source)}"><h2>{esc(source)}</h2>
            <a class="map-origin" href="{SOURCES[source]}" target="_blank" rel="noopener">查看原目录 ↗</a>
            <ul>{"".join(rows)}</ul></section>""")
    total = sum(len(items) for items in REFERENCES.values())
    return (
        "组件对照表",
        f"从 PanelUI Web 和 shadcn/ui 的名称查找 Kotlin 示例。{total} 个目录条目对应 {count} 个 KtPane 组件。按常见用途匹配，各库的 API 和行为有差异。",
        f"""<div class="component-map">
        <div class="map-tools"><label class="find-field"><input type="search" placeholder="搜索原名、KtPane 名称或用途" aria-label="搜索对照表"></label>
        <select aria-label="筛选来源"><option value="">全部来源</option>{"".join(f"<option>{name}</option>" for name in REFERENCES)}</select>
        <span role="status">共 {total} 项</span></div>
        {"".join(groups)}
        <p>范围为桌面 Web 目录，PanelUI 的移动端专属能力另行评估。打开任一行可运行预览、查看参数和复制 Kotlin 代码。</p>
        <a class="btn" href="/components/">返回全部组件</a> <a class="btn" href="/charts/">浏览图表</a>
        </div>""",
    )
