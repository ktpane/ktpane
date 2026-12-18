# KtPane UI

在生成工程的 `webApp/src/App.kt` 中导入 `dev.ktpane.ui.*`。组件源码随工程放在本地模块 `ktpane-ui`，可直接阅读和修改。UI 模块面向 Compose Web/Wasm，支持在普通浏览器中调试。调用系统文件对话框等桌面能力还需要 [KtPane SDK](sdk.md) 和 Tauri 宿主。

## 运行示例

```sh
ktpane new gallery --template showcase
cd gallery
ktpane dev
```

需要对比浏览器和系统 WebView 时，可以退出桌面窗口后运行 `ktpane preview`。在演示应用里完成几项操作即可了解布局和状态的关系。

- 在「交互控件」里输入中英文名称，展开配色菜单，按方向键选择后按 Enter。试着切换间距、置顶、实时预览、主题和语言。停留在「重置」按钮上可以看到提示。
- 在「组件目录」内搜索 `text`，在网格和列表之间切换。拖窄窗口，网格随可用宽度调整列数。
- 在「分栏」里编辑文本，拖动分隔条，观察两栏换行。选区、草稿和分隔比例由相应状态对象持有。
- 如果要试真实的文件读写，使用 `ktpane new notes --template editor`。该模板注册了文稿权限。保存旧快照的同时可以继续编辑，较新的内容仍标记为未保存。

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
