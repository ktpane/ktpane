# KtPane UI

在生成工程的 `webApp/src/App.kt` 中导入 `dev.ktpane.ui.*`。组件源码随工程放在本地模块 `ktpane-ui`，可直接阅读和修改。UI 模块面向 Compose Web/Wasm，支持在普通浏览器中调试。调用系统文件对话框等桌面能力还需要 [KtPane SDK](sdk.md) 和 Tauri 宿主。

## 运行示例

```sh
ktpane new gallery --template showcase
cd gallery
ktpane dev
```

需要对比浏览器和系统 WebView 时，可以退出桌面窗口后运行 `ktpane preview`。在演示应用里完成几项操作即可了解布局和状态的关系。

- 默认打开「组件目录」。搜索 `text`，从网格或列表点进示例。在 `PaneTextField` 中试试输入中文、超长提示和禁用状态，点「下一个」体验 `PaneTextArea` 的多行编辑和选区。「重置示例」只恢复当前示例。返回目录后仍保留过滤条件和浏览位置。
- 每个示例都附有 Kotlin 函数。宽窗口下可并排对照，布局示例和窄窗口下向下滚动查看。「显示导入」展开文件导入项，「复制代码」包含导入项和当前函数。若 WebView 不允许写入剪贴板，可选中文字自行复制。
- `AdaptivePane` 和 `PaneScaffold` 都提供宽度预设。「全宽」跟随窗口尺寸。宽于窗口的预设可以横向滚动。在 `PaneScaffold` 中编辑标题、拖动分隔条，再切换宽度观察内容和栏宽。
- 在「交互控件」里输入中英文名称，展开配色菜单，按方向键选择后按 Enter。试着切换间距、置顶、实时预览、主题和语言。停留在「重置」按钮上可以看到提示。
- 在「分栏」里编辑文本，拖动分隔条，观察两栏换行。选区、草稿和分隔比例由相应状态对象持有。
- 如果要试真实的文件读写，使用 `ktpane new notes --template editor`。该模板注册了文稿权限。保存旧快照的同时可以继续编辑，较新的内容仍标记为未保存。

![PaneSelect 示例，左侧选择图片格式和背景，右侧查看对应的 Kotlin 函数](ui-example.png)

159 个综合示例分组放在生成工程的 `webApp/src/*Examples.kt` 中。CLI 创建工程时会将这些文件的副本放入 `webApp/composeResources/files/` 供离线显示。修改生成工程中的示例函数后，如需同步代码面板，请把对应的 `.kt` 文件复制到该目录并加上 `.txt` 后缀。保留独立的 `@Composable` 行、`fun 组件名Example(` 声明和顶格结束的右花括号。

## 按场景查找组件

运行[本地文档站](../website/README.md)，从 `/components/` 进入详情。还可以打开 `/docs/component-map/`，用 PanelUI Web 或 shadcn/ui 中的名称查找对应的 Kotlin 示例。对照表按常见用途匹配，实际参数以对应详情页为准。

| 要解决的问题 | 可先试用 | 需要由应用决定的部分 |
| --- | --- | --- |
| 侧栏、列表、编辑和详情如何共存 | `PaneScaffold`、`PaneMasterDetail`、`PaneMultiSplit`、`PaneWorkbench` | 断点、草稿、选中项、跨会话的分栏比例 |
| 如何定位命令和切换文稿 | `PaneCommand`、`PaneMenubar`、`PaneDocumentTabs`、`PaneTree` | 快捷键冲突、未保存文稿确认、历史记录 |
| 如何处理输入和提交 | `PaneAutoTextArea`、`PaneFormField`、`PaneForm`、`PaneTagInput` | 校验规则、实际保存动作、失败提示 |
| 如何管理列表和表格 | `PaneSelectionMode`、`PaneSortable`、`PaneTable`、`PaneDataTable` | 稳定标识、筛选、排序和数据存储 |
| 如何做可交互的工作区 | `PaneCanvas`、`PaneFlow`、`PaneLaneBoard`、`PaneInspector` | 节点、连线、拖动结果的保存和撤销 |
| 如何查看指标与趋势 | `PaneKpi`、`PaneLiveLineChart`、`PaneSankeyChart`、`PanePlot` | 指标单位、数据更新、缺失值语义 |
| 如何处理消息、邀请和通知 | `PaneMessageScroller`、`PanePrompt`、`PaneShare`、`PaneNotification` | 消息协议、实际邀请、访问控制和操作回调 |

目录展示的文件、邀请、消息及实时数据都来自本地示例。打开 `/sdk/` 可查看实际操作需要的 Tauri 权限。`PaneNativeSelect` 嵌入系统 HTML 选择框，其他选择控件由 Compose 渲染。系统输入法候选窗位置需要在目标 WebView 上验证。

## 从一个控件开始

下面的代码可以直接替换生成工程的 `App.kt`，保留模板原有的 `Main.kt`。使用 `TextFieldState` 可同时保存文本、选区以及正在输入的拼音。

```kotlin
package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    val title = rememberTextFieldState("你好，KtPane")
    var dark by remember { mutableStateOf(false) }
    var greeting by remember { mutableStateOf("") }
    PaneTheme(dark = dark) {
        Column(
            Modifier.fillMaxSize().background(LocalPaneColors.current.canvas).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PaneSwitch(dark, "深色模式") { dark = it }
            PaneTextField(title, Modifier.fillMaxWidth(), placeholder = "输入名称")
            PaneButton("更新预览", enabled = title.text.isNotBlank()) {
                greeting = title.text.toString()
            }
            PaneText(greeting)
        }
    }
}
```

`PaneTheme()` 默认跟随系统外观，也可传入 `colors = LightPaneColors.copy(...)`。在控件外部用 `LocalPaneColors.current` 读取颜色。主题保留 `LocalTextStyle` 的字体，模板已随应用打包常用中文和拉丁字形。其他文字、稀有汉字和 emoji 需要自行补充字体并验证。

## 宽度来自当前容器

`AdaptivePane` 按自身收到的宽度工作。把它放入分栏内部，在窗口宽度保持不变时，拖动分隔条也能让工具栏切换布局。

```kotlin
@Composable
fun ResponsiveEditor() {
    val editor = rememberTextFieldState()
    var fraction by remember { mutableFloatStateOf(.55f) }
    SplitPane(
        fraction = fraction,
        onFractionChange = { fraction = it },
        modifier = Modifier.fillMaxSize(),
        minPaneWidth = 160.dp,
        onDragFinished = { restorePaneCaret() },
        start = {
            PaneTextArea(editor, Modifier.fillMaxSize())
        },
        end = {
            Column {
                AdaptivePane(Modifier.fillMaxWidth(), mediumAt = 260.dp, expandedAt = 460.dp) { size ->
                    PaneText(if (size == PaneSize.Compact) "预览" else "预览 · ${editor.text.length}")
                }
                PaneText(editor.text.toString())
            }
        }
    )
}
```

上面的函数使用与第一段示例相同的导入。布局需要有限的宽度和高度。长文本预览可按需加上 Compose Foundation 的 `verticalScroll`。编辑器应尽量保留在同一个组合位置。只切换装饰内容可以减少焦点和滚动状态丢失的机会。

| 布局 | 宽度与交互 |
| --- | --- |
| `AdaptivePane` | 默认断点为 600 和 960 dp。传入 `mediumAt` 和 `expandedAt` 自行调整 |
| `SplitPane` | `fraction` 为去除分隔条后的左侧宽度占比。支持鼠标拖动和聚焦后左右键微调 |
| `PaneScaffold` | 至少 920 dp 时展示完整导航、内容、详情。680–919 dp 时导航变为窄栏。低于 680 dp 时只展示主内容 |
| `rememberPaneWidths()` | 用于 `PaneScaffold`。记录导航和详情的首选宽度。窗口缩小时自动约束宽度，拉宽后恢复先前偏好 |
| `PaneList` / `PaneGrid` | 基于惰性布局。必须提供稳定、唯一的 `key`。网格按 `minCellWidth` 自动决定列数。容器需要有界高度 |

## 控件与交互

| 组件 | 常用方式 |
| --- | --- |
| `PaneText` / `PaneCard` / `PaneBadge` | 文本、带内边距的内容区和短状态提示 |
| `PaneButton` | `style` 可选 `Primary`、`Secondary`、`Quiet` 或 `Danger`。操作期间可设 `enabled = false` |
| `PaneTextField` / `PaneTextArea` | 单行和多行输入。优先用状态接口。多行可通过 `onCaret` 获得 Compose 排版报告的插入点矩形、行数和选区末端 |
| `PaneCheckbox` / `PaneSwitch` | 传入 `checked`、`label`，由调用方在 `onCheckedChange` 中保存变化 |
| `PaneTabs` / `PaneRadioGroup` | 标签或单选组。传入非空文字列表、所选下标和 `onSelect`。聚焦时支持左右方向键 |
| `PaneSelect` | 短列表下拉选择。保持下标在候选范围内。方向键移动焦点，Enter 确认，Escape 关闭 |
| `PaneListItem` | 受控的可选条目，适用于列表和网格。支持第二行说明 |
| `PaneProgress` | 传入 0 到 1 的比例。未知进度建议展示「处理中」等文字 |
| `PaneTooltip` | 指针停留或键盘聚焦后延迟显示，适合解释控件用途 |
| `PaneDialog` | 提供 `title`、`onDismissRequest`、`actions` 与正文。由调用方控制关闭和确认动作 |
| `PaneToastHost` | 用 `rememberPaneToastState()` 建立状态，在 `Box` 最上层放置提示宿主。调用 `state.show("已完成")` 显示消息 |

当前窗口内的重排会复用记忆的状态。输入法在组词时还没有提交最终文字，处理应用快捷键前应检查 `editor.composition`。跨平台输入和候选窗口位置的验收方法见[输入法对照台](ui-and-ime.md)。

## 开发刷新时保留指定状态

`ktpane dev` 和 `ktpane preview` 在重新构建前端后会刷新整个页面。普通 `remember` 值随页面重建。需要延续的状态可以用 `rememberDevSnapshot` 登记，每个实例使用唯一的键。下例在顶部导入 `androidx.compose.foundation.text.input.TextFieldState` 后即可使用。

```kotlin
@Composable
fun SearchBox() {
    val query = rememberDevSnapshot(
        key = "search.v1",
        create = { fields -> TextFieldState(fields["query"].orEmpty()) },
    ) { state ->
        if (state.composition != null) null
        else mapOf("query" to state.text.toString())
    }
    PaneTextField(query, Modifier.fillMaxWidth(), placeholder = "搜索")
}
```

只有 CLI 开发客户端设置了 `window.ktpaneDev` 并发出可取消的 `ktpane:before-reload` 事件，才会调用 `capture`。当前标签页的 `sessionStorage` 临时接收已登记的字符串字段，新页面创建状态时读取一次并立即移除对应条目。模板不会在输入时写入文稿，发布包和静态网页默认不读写这些条目。请勿登记密钥或敏感数据。同源页面脚本可以读取临时内容。

编辑器模板记录文件名、上次保存的正文、未保存的草稿、选区方向、主题选择、两侧首选宽度及字号。恢复后按正文与上次保存内容的差异判断是否仍需保存。撤销历史、搜索框、滚动位置和输入法临时拼音不恢复。

- 组词、等候系统文件对话框或确认未保存更改时，模板让 `capture` 返回 `null`。旧页面继续运行，开发客户端每 400 毫秒重试一次。
- 临时存储被禁用、文稿超出浏览器配额或捕获失败时，会取消本轮刷新并调用 `onFailure`。编辑器保留旧页面和当前文稿，显示提示。此时请先用桌面版另存为，或在浏览器预览中复制正文到安全位置，再手动刷新。
- 手动刷新、关闭窗口、重启应用和原生宿主重建都不触发上述保存流程。重要文稿请显式保存到文件。
