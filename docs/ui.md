# KtPane UI

### 1.2.0-alpha.3 内容与媒体

- [内容工程](../tests/consumer/Content.kt) 与 [公开 API 全家族工程](../tests/consumer/PickerPublic.kt) 示例涵盖离线索引、肤色序列、最近快照、自定义短码身份、三种布局、浮层封装、反应胶囊、引用与 Markdown。完整语义和平台约束见 [EmojiPicker 增量说明](a3-content.md#emoji-picker-2026)。
  - `PaneEmojiPicker(state, selected, ...)`（默认 `PaneEmojiLayout.Panel` 方格，`layout = PaneEmojiLayout.Sphere` 切球面）与独立 `PaneEmojiSphere(state, selected, ...)` 共用 `PaneEmojiIndex`（3,944 序列、1,931 基础项、330 个支持真实肤色序列替换的项；30 个 family 灰牌序列默认隐藏可用 `includeFamilySequences = true` 打开）。旧七参 `PaneEmojiPicker(items, selected, ...)` 保留可用。
  - 在宿主页面 `rememberPaneEmojiState()` 持有肤色与最近使用（`record` 去重上限 32，网格展示会话快照前 24 项，点选时不在指针下重排；重开浮层刷新快照；传 `recent` 参数可受控覆盖展示并替换首分区标签）。`tone`/`setSkinTone`/`setTone` 控制 0..5 档肤色，选择直接回传 `item.glyph(toneIndex)` 真实序列，非肤色项（如国旗）不拼接后缀。
  - 消息输入连续插入用非模态 `PaneEmojiPickerPopup(open, onOpenChange, state, dismissOnSelect = false, returnFocus = ...)` 或 `PaneEmojiPickerButton(state, label = ...)`；选后自动关闭并指定回焦目标用 `dismissOnSelect = true` 加 `returnFocusOnSelect`。Esc 先清搜索词再关浮层，不会连带关闭外层对话。底部快捷反应用 `PaneEmojiReactions(value, onToggle, emojis = ..., onMoreSelect = ...)`（`value` 受控高亮，`＋` 展开完整选择器）。自定义图片传 `resources` 与 `onCustomSelect`，按 `(source, shortcode)` 区分同名不同来源，不写最近使用；缺位图回退字面短码。嵌入官网等常驻场景设 `autoFocusSearch = false` 避免抢宿主焦点。
- [图片接口](../kotlin/ktpane-ui/src/dev/ktpane/ui/ImageResources.kt) 封装同源请求、缩放采样和重试。已知宽高比时传 `ratio` 占位。内容变化时更新版本化 URL。查看器由调用者持有列表与选中索引，图片被移除时应按资源键重新找位置。
- [预览播放器](../kotlin/ktpane-ui/src/dev/ktpane/ui/VideoPreview.kt) 供短片实验。视频元素脱离 DOM，音频和媒体时钟留在 WebView，取样帧进入 Compose。多个播放器可同时挂载，同一页面只播放其中一个。早期试验数据见[媒体试验](a3-media.md)。
- [文件入口](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Resources.kt) 使用页面内临时票据。挂载后在目标区域响应拖入和粘贴，释放时分别关闭接收区和票据。不要把 URL 保存为重启可读的路径。

[159 个组件的走查记录](component-audit.md)列出了每项的参照、键鼠操作、动效和窄屏表现。

在生成工程的 `webApp/src/App.kt` 中导入 `dev.ktpane.ui.*`。组件源码随工程放在本地模块 `ktpane-ui`，可直接阅读和修改。UI 模块面向 Compose Web/Wasm，支持在普通浏览器中调试。调用系统文件对话框等桌面能力还需要 [KtPane SDK](sdk.md) 和 Tauri 宿主。

## 按需显示图片集

[PaneDeferredContent 与 PaneMediaGallery](../kotlin/ktpane-ui/src/dev/ktpane/ui/MediaGallery.kt) 可以独立使用。前者在 `visible = false` 时只组合显示按钮，后者按顺序排图，溢出时可横向浏览。点图打开 `PaneImageViewer`，按 Esc 返回。传 `enableViewer = false` 可关闭大图入口。

以下示例使用 [Showcase 随包图片](../templates/showcase/web-static/media/)。在其他工程替换成自己的资源。应用负责自动加载规则和单条记录的授权范围。将所有需要延迟的请求放到 `content` 中，提前预取或提前创建播放器会绕过这一步。

```kotlin
@Composable
fun TrailPictures(postId: String, automatic: Boolean) {
    var revealed by remember(postId) { mutableStateOf(false) }
    PaneDeferredContent(
        visible = automatic || revealed,
        onReveal = { revealed = true },
        label = "显示 2 项媒体内容",
    ) {
        PaneMediaGallery(listOf(
            PanePicture("media/0.jpg", "紫色山峦", 820f / 480f),
            PanePicture("media/1.jpg", "青色山峰", 480f / 720f),
        ))
    }
}
```

- 单条记录离开组合后，示例中的手动选择会丢失。要跨滚动保留选择，将状态提升到页面，按稳定 ID 保存。切换账号或页面时按应用规则清理。隐藏时内容会退出组合，已经下载的图片仍可能在缓存中。
- `PanePicture` 的第三个参数是宽除以高。尺寸未知时省略，图片集会在解码后调整宽度。使用 `maxHeight` 限制高度，实际显示还受窗口和容器尺寸约束。
- 正文把图片分成多组时，可传 `onOpen` 接收组内下标和触发图片的 `FocusRequester`。将下标换算成整篇中的位置，再交给统一的 `PaneImageViewer`。传入回调后由调用方决定是否打开，优先于 `enableViewer`。[示例](../website/data/workbench.json)演示跨组翻页并将焦点还给触发图片。
- 查看器默认在首尾停止，左右键始终翻页。启用 `loop` 后支持首尾循环，启用 `panOnZoom` 后，放大时四个方向键只移动图片。点百分比按钮恢复到 100% 即可用方向键翻页。
- `PaneMediaGallery`、`PaneResourceImage` 和 `PaneImageViewer` 默认不请求跨站图片。若应用允许指定的远程图床，为 `allowedOrigins` 传入完整的 HTTPS 来源列表，如 `listOf("https://images.example.org")`，另检查宿主 CSP 的 `connect-src` 和图床 CORS。来源由应用配置，避免从用户提交的链接直接生成。图片集会把同一份列表传给大图查看器。

## 同页短片预览

给同一个页面上的两段视频分别传入 `PaneVideoPreview`。下面两段共用同一个文件，便于对照帧号。宽屏、窄屏下都可以用 [官网的双片示例](../website/data/workbench.json)试验如何切换和移除播放器。

```kotlin
Column(Modifier.widthIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    PaneVideoPreview("media/clock.mp4", "帧号 A", autoplay = true, loop = true)
    PaneVideoPreview("media/clock.mp4", "帧号 B")
}
```

- 两段都默认静音。A 的视频画面完全可见并停留 200 毫秒后尝试自动播放，到达末尾循环。B 沿用默认的手动播放和单次播放。启动 B 时 A 暂停，保留进度。移除 B 会释放它自己的解码资源。
- 画面从完整可见变成部分可见时暂停一次，仍可手动继续播放。完全离开可见区域后暂停。重新完整进入时，只有开启了自动播放的播放器才会尝试继续。
- 关闭 `autoplay` 仍会读取可见视频的预览。需要在确认前避免发出媒体请求时，将整个播放器放进 `PaneDeferredContent`。
- 普通尺寸下，播放时鼠标静止约 2.5 秒会隐藏控制条。移动鼠标后恢复，键盘聚焦、打开菜单和暂停时保留控件。
- 播放短片需让宿主 CSP 的 `media-src` 允许 `blob:`。跨站 HTTPS 视频另需设置 `allowedOrigins`，并检查宿主 `connect-src` 与视频服务器 CORS。短片整段读取，容器和编解码支持取决于 WebView。

默认失败提示带有「重新载入」按钮。传入 `failure` 可以替换整块错误界面。下面的「重试」按钮会调用组件提供的回调，为当前资源重新创建播放器。

```kotlin
PaneVideoPreview("media/clock.mp4", "帧号时钟", failure = { message, retry ->
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(message)
        PaneButton("重试") { retry() }
    }
})
```

## 组合工作区和编辑器

在 alpha.2 中，[空白消费工程](../tests/consumer/README.md)只替换 App.kt 就能运行以下能力。另有[三份交互示例](../templates/showcase/webApp/src/WorkbenchExamples.kt)，可将各自函数与文件开头的导入一起复制。

| 使用场景 | 组件负责 | 调用方负责 |
| --- | --- | --- |
| 有界多栏窗口 | `PaneWorkspace` 让正文获得至少 240 dp 和总宽 75% 中较小的值。先分配导航再分配详情，零宽时在动画结束后移除对应栏 | 在断点主动关栏，选择单栏路由。把选中项、草稿和滚动状态提升到外层，保留各栏独立的 `LazyListState` |
| 读到一半缩窗或前插 | `readingAnchor()` 优先选全可见行，记录像素偏移及相邻稳定键。`restoreAnchor` 先找原键，再找最近可见邻项，等距优先后项，最后截断到可用序号 | 在数据变化前取锚点，变化后传入与列表同顺序的唯一键。长文按段落分键，重排后验证同段仍可见。不要把像素偏移当字符位置 |
| 对话尾部增高 | `PaneMessageScroller` 结合 `PaneReadingState` 跟踪最后一项的实际下边缘。上滚暂停，主动回到底部恢复跟随 | 每个会话持有独立状态。区分“正在阅读”和“请求跟随”，切页和前插期间不要自行滚到末尾 |
| 带引用的草稿 | `PaneComposer` 负责候选、键盘确认、引用区间和可见性，`PaneEditorSnapshot` 保存正文、双向选区、引用、版本和有序附件元数据 | 为每个来源和对象分配稳定 ID。版本由调用方递增。保存到带账号、会话和回复目标的键。收到确认后只清理与发送快照一致的版本 |
| 异步内容 | `PaneAsyncImage` 预留宽高比，按实测像素尺寸请求资源，切换键取消旧任务，出错可重试 | 编写可取消的加载器，负责解码、缓存、授权与内容绘制。示例色卡只演示状态 |

在编辑器里输入 `@` 并选中候选。下例让同名项具有不同来源。还原时先等待组合输入结束，附件状态从 `saved.attachments` 恢复，重新访问实际文件必须由宿主授权。

```kotlin
val state = remember { TextFieldState() }
val refs = remember { PaneReferences() }
val sources = remember {
    listOf("archive", "review").map { source ->
        PaneSuggestionSource('@', source, source) {
            listOf(PaneSuggestion("42", "样品", source, "@样品"))
        }
    }
}
var saved by remember { mutableStateOf<PaneEditorSnapshot?>(null) }
Column {
    PaneComposer(state, sources, references = refs, placeholder = "输入 @")
    PaneButton("保存", enabled = !state.isPaneComposing) {
        saved = state.paneEditorSnapshot(refs, (saved?.revision ?: 0L) + 1)
    }
    PaneButton("恢复", enabled = saved != null && !state.isPaneComposing) {
        saved?.restoreInto(state, refs)
    }
}
```

区间以 UTF-16 计数，起点包含、终点不包含。引用必须按位置排序、互不重叠，且正文片段匹配。便捷构造函数以组标题作为来源，已有调用可以继续使用。涉及持久化或多语言时应显式传稳定的 `source`。撤销与重做的身份记录最多 16 步，前后文本合计超过 65,536 个 UTF-16 单元时不保留该步的身份历史。删除后粘贴同名纯文本不会自动绑定对象。输入法组合期间禁止用快照覆盖文档。

## 浏览组件

[官网目录](https://ktpane.aporia.top/components/)提供预览、不同状态和可复制代码。[Blocks](https://ktpane.aporia.top/blocks/)展示完整布局。

### 离线或在系统 WebView 验证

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

169 个综合示例分组放在生成工程的 `webApp/src/*Examples.kt` 中。CLI 创建工程时会将这些文件的副本放入 `webApp/composeResources/files/` 供离线显示。新模板在 `ExamplePage.kt` 用一行 `// ktpane:publish-showcase-sources` 开启同步。`dev`、`preview`、`web` 和 `build` 只在本次暂存目录刷新已列入 CLI 清单且已有对应资源的示例文本。编辑前确认代码可以公开，删掉标记可停用。旧 Showcase 需自行加标记并对照[新版示例页](../templates/showcase/webApp/src/ExamplePage.kt)合并辅助函数提取逻辑。直接运行 Kotlin Toolchain 仍要手工同步 `.kt.txt`。保留独立的 `@Composable` 行、`fun 组件名Example(` 声明和顶格结束的右花括号。

## 按场景查找组件

运行[本地文档站](../website/README.md)，从 `/components/` 进入详情。还可以打开 `/docs/component-map/`，用 PanelUI Web 或 shadcn/ui 中的名称查找对应的 Kotlin 示例。对照表按常见用途匹配，实际参数以对应详情页为准。

目录卡片使用实际 Compose 示例的静态截图，随五种强调色和明暗外观切换。较高的示例会等比缩小。点「试用」可在目录中操作控件。点标题进入详情页，可切换尺寸并查看 Kotlin 代码。截图生成和键鼠复测的区别见[走查记录](component-audit.md#如何解读结果)。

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

`PaneTheme()` 默认跟随系统外观，也可传入 `colors = LightPaneColors.copy(...)`。在控件外部用 `LocalPaneColors.current` 读取颜色。组件的动效会跟随系统的“减少动态效果”偏好，自定义过渡可以读取 `paneReduceMotion()`。

主题沿用 `LocalTextStyle` 的字体，默认由 `PaneTheme` 统一装配与兜底。模板在首次显示内容前并发读取本地的 Noto Sans SC 子集、Noto Color Emoji、Noto Sans Symbols 2 常用符号和 [Noto Sans Devanagari 子集](a2-fonts.md)，通过 `LocalPaneBundledFonts` 传给 `PaneTheme`。Wasm 文本和输入框可以离线回退到这些字体；某个随包文件读取失败或超时（默认 12 秒）时，会自动改用 `web-static/fonts/` 下的本地目录包兜底。

字体相关参数（均在 `content` 之前，只接受标准 Compose 类型）：

- `fontMode`：`PaneFontMode.Default`（默认）在 Tauri 桌面宿主优先通过宿主桥读取系统 UI 字体与当前语言对应的系统 CJK 字体，纯浏览器环境、读取失败或 ACL 权限被拒时自动回退随包与本地包；`PaneFontMode.Bundled` 完全不调用系统字体接口。
- `locale`：决定全局默认汉字地区字形（如 `zh-TW` 用繁体字形、`ja` 用日文字形），默认取浏览器语言。切换 `locale` 会原地重新测量和绘制，不重挂载内容。单行或单段需要不同地区字形时用 `rememberPaneCjkFontFamily(regionTag)`（如 `Text(..., fontFamily = rememberPaneCjkFontFamily("ja"))` 或 `SpanStyle(fontFamily = ...)`），不受外层 `locale` 影响。
- `fontFamily` / `extraFonts` / `emojiFontFamily`：分别覆盖主文字 `FontFamily`、预装额外的标准 `Font` 列表（命中的字符不再下载对应字体包）、覆盖整套 Emoji 字体。默认正文与 `PaneEmojiPicker` 共用同一套彩色 Emoji（`LocalPaneEmojiFontFamily`）；一旦用 `emojiFontFamily` 覆盖，未覆盖到的 Emoji 不会再混入默认彩色 Emoji。

未预装的文字按缺字码点从随包 `web-static/fonts/` 的 156 个本地目录包按需下载（带长度与 SHA-256 校验，`fontFallbackUrl = null`，绝不请求 `fonts.gstatic.com`），装包后原地重排。单个包连续失败 3 次后停止自动重试并进入 `LocalPaneFontStatus.failedPackages`；无包覆盖的码点进入 `unsupportedCodepoints` 且不重复拉包；调用 `LocalPaneFontStatus.retry()` 可手动重试恢复。自定义入口请保留 [Main.kt](../templates/base/webApp/src/Main.kt) 中的字体预加载、`LocalPaneBundledFonts` 提供以及对应的资源与许可。完整机制、来源合规、验收分级与未测边界见[字体方案](fonts.md)。

## 图标和动效

[`PaneIcons`](../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt) 提供 20 个矢量图标，包括 `Inbox`、`Star`、`Filter` 和 `Edit`。`Back`、`Forward`、`PanelLeft` 随从右到左的布局镜像。也可把自己的 `ImageVector` 传给 `PaneIcon` 或 `PaneIconButton`。

- 已有文字说明时，用 `PaneIcon(PaneIcons.Inbox)` 作为装饰。单独传达信息的图标可设置 `description`。
- 可点击的图标用 `PaneIconButton(PaneIcons.Edit, "编辑标题") { … }`。按钮和图标共用一个焦点，非空的 `label` 同时用于辅助功能和提示。设置 `busy = true` 可阻止重复提交。
- [PaneToggle 撤销提示](../tests/consumer/Toggle.kt) 传入 pressedLabel、releaseLabel 和 busy。选中后悬停或键盘聚焦能看到撤销动作。调用方收到回执再更新 pressed，确认和失败提示由业务决定。
- [PaneTagInput 单项模式](../tests/consumer/Tags.kt) 传入草稿和 onAdd、onRemove。等待确认时设置 busy，成功后用提交时的文本核对当前草稿再清空。移除按值请求，空草稿退格不删除。批量粘贴仍用 onTagsChange。
- 紧凑操作菜单用 [PaneIconMenu](../tests/consumer/IconMenu.kt)。提供非空操作名称，按原始选项下标指定图标和禁用项。触发器和文字菜单共用键盘与焦点逻辑。需要等待确认的操作由页面持有状态，避免菜单关闭时丢失。
- 图标需要保留选中值时，使用 `PaneIconToggle(PaneIcons.Sparkles, "收藏", saved, checkedIcon = PaneIcons.Check, checkedLabel = "取消收藏") { target -> request(target) }`。调用方控制 `checked`、`checkedTint` 和 `busy`，等写入成功再提交目标值。见[独立工程](../tests/consumer/IconToggle.kt)。
- 鼠标停留或键盘聚焦 400 毫秒后，`PaneTooltip` 显示提示。聚焦时按 Esc 可收起提示。按下鼠标、Enter 或空格时会先收起提示，避免遮住即将打开的浮层。

[`PaneMotion`](../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt) 提供以毫秒计的共享时长。自定义动画可用 `tween(PaneMotion.Selection)`。开启减少动效后，切换状态时直接显示结果，保留点击、键盘操作和拖动时的反馈。

| 场景 | 时长 |
| --- | --- |
| 按下、悬停、选中 | `Press` 85、`Hover` 130、`Selection` 155 |
| 展开、浮层、导航 | `Expand` 205、`Overlay` 235、`Navigation` 310 |
| 球体定位、粒子变形 | `Spatial` 540、`Morph` 620 |

### 同文案的通知能否分别撤销

`PaneNoticeQueue.show` 只合并同类、同文案且没有操作的提示。传入 `actionLabel`、`onAction` 时，每一项独立排队。点击一次只移除队首，随后调用对应的回调。要批量撤销，请由应用把多个操作封装为同一个回调。

## 宽度来自当前容器

`SplitPane`、`PaneScaffold` 和 `PaneMultiSplit` 会在拖动结束时尝试还焦到本次拖动前的编辑器。单击分隔条仍可用方向键调整。无需在拖动回调里再调用 `restorePaneCaret()`。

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
| `PaneButton` | `style` 可选 `Primary`（`text` 版默认）、`Secondary`、`Quiet` 或 `Danger`。操作期间可设 `enabled = false`。`text` 版保留 5 参默认重载（`modifier`/`enabled`/`style` 有默认值）并提供 6 参显式来源重载（`modifier`、`enabled`、`style`、`interactionSource` 均无默认值，需显式传入）。另有插槽重载（`label` 与 `selected` 为必填参数，`style` 默认 `Quiet`，`content` 为 `RowScope` 插槽）可放图标与计数，支持 `minHeight`、`minWidth`、`contentPadding`、`shape` 和 `interactionSource` |
| `PaneTextField` / `PaneTextArea` | 单行和多行输入。优先用状态接口。多行可通过 `onCaret` 获得 Compose 排版报告的插入点矩形、行数和选区末端。单行可传 `error: String? = null`（非 null 时错误色边框，非空白时写入无障碍 `Error` 语义，输入框自身不绘制错误文案，可见文案配 `PaneFormField`）与 `shape: Shape? = null`（`null` 时由 `fieldStyle` 取主题圆角） |
| `PaneSearchField` | 传入 `state: TextFieldState`，`onSearch` 在非组词回车时传入去首尾空格的词。`pill` 切换胶囊圆角并默认打开 `leadingIcon`；`iconClear` 用文字或关闭图标清空按钮（组词时禁用，清空后恢复焦点）；`label` 单独指定无障碍名称（默认等于 `placeholder`），`trailing` 插槽放附加操作。Esc 先清空再关闭候选，组词确认不触发 `onSearch` |
| `PaneCheckbox` / `PaneSwitch` | 传入 `checked`、`label`，由调用方在 `onCheckedChange` 中保存变化。可显式传 `interactionSource` 与外框共享状态读取，不传该参数的重载自动创建内部来源 |
| `PaneTabs` / `PaneRadioGroup` | 传入非空文字列表、所选下标和 `onSelect`。默认左右键成功移焦后选中，Home 和 End 跳到首尾。标签可传 `activation = PaneTabActivation.Manual`，用 Enter 或空格确认。可选 `content` 只绘制文字和选中指示，点击、焦点和角色由外层处理。单选组与 `PaneChoiceCards` 共用同心绘制的圆环和内点 |
| `PaneContentBlock.Text.linkParagraphs` | 按行拆出正文和最后一个普通链接，保留行内引用位置。调用方决定哪些链接属于普通链接，在选出结果之后检查是否可以联网 |
| `PaneLinkPreview` | 用 `providerKey` 隔离来源和账号。距窗口 400 dp 内调用挂起的 `load`，返回 `PaneLinkMetadata`。异常回退到域名和路径。图片需提供 `allowedOrigins`。省略 `onOpen` 为只读。禁止预览时移除整个调用。见[双来源示例](../tests/consumer/Links.kt) |
| `PaneResourceAvatar` | 传稳定的 `identity` 和可读的 `name`。有图时居中裁剪，空值、拒绝访问或解码失败时按身份生成渐变，可替换 `placeholder` 和 `fallback`。需要隐藏时从组合中省略整个调用，传空地址仍会保留头像位置 |
| `PaneHoverCard` | 可继续传 `label`，或用 `trigger = { anchor -> … }` 自定义触发项。把 `anchor` 放在真正可聚焦的控件上，位于 `clickable` 或 `focusable` 之前。悬停或聚焦打开辅助说明，点击行为由调用者提供。表单使用弹层 |
| `PaneChoiceCards` | `preview = { index -> … }` 在等宽选项内显示示意图和标题。左右键换项，Home 和 End 选择首尾，跳过禁用项。图形只作说明，每张卡只有一个单选目标。原来的纵向说明卡保持上下键操作 |
| `PaneComposer` | `suggestionLeading = { item -> … }` 可按 `item.source` 和 `item.id` 提供图标或头像。省略整个内容时收回间距，行本身保留键盘选择和确认。见[独立工程](../tests/consumer/Avatars.kt) |
| `PaneAvatarGroup` | `overlap` 默认为头像直径的四分之一。宽度不足时，更多成员会归入 `+N`。悬停或聚焦头像可展开间距。名单可用 Esc、关闭按钮或外部点击收起，焦点回到 `+N` 后可按 Enter 重开 |
| `PaneChip` | `onSelectedChange` 控制正文选择，`onRemove` 单独启用移除按钮。焦点在移除按钮时也可按 Delete 或退格键。用 `removeLabel` 指明要移除的内容。`interactionSource` 只作用于标签主体，移除按钮独立持有自己的交互源 |
| `PaneSelect` | 短列表下拉选择。保持下标在候选范围内。方向键移动焦点，Enter 确认，Escape 关闭 |
| `PaneMultiSelect` | 用 `Set<Int>` 保存已选下标。点标签正文保留选项，点右侧关闭图标移除该项。`removeLabel = { "移除 $it" }` 可按选项生成可访问名称 |
| `PaneInputOTP` | 用一个 `TextFieldState` 管理所有格子的选区、粘贴和退格。默认 6 位，可设 1–12 位。输入时只保留数字 0–9，保留前导零。填满并结束组词后调用 `onComplete` |
| `PaneListItem` | 受控的可选条目，适用于列表和网格。支持第二行 `description`、`enabled` 开关选择交互、`leading` 前导槽（清除子语义避免污染行名称）、`trailing` 尾随操作槽（在行选择目标之外，内部按钮点击不触发行 `onClick`）以及可选的 `contentDescription` 覆盖行名称 |
| `PaneEmpty` | 传入 `title`、`description` 与可选 `action`。`variant` 可选 `PaneEmptyStyle.Card`（默认卡片边框）、`Plain`（无边框）或 `Inline`（左对齐紧凑行内间距） |
| `PaneProgress` | 传入 0 到 1 的比例。未知进度建议展示「处理中」等文字 |
| `PanePopover` | 用于按钮旁的短表单。提交时调用内容块收到的关闭函数。Esc 关闭后可从原按钮重开。需要保留的草稿放在浮层外 |
| `PaneToastHost` | 用 `rememberPaneToastState()` 建立状态，在 `Box` 最上层放置提示宿主。调用 `state.show("已完成")` 显示消息 |

当前窗口内的重排会复用记忆的状态。输入法在组词时还没有提交最终文字，处理应用快捷键前应检查 `editor.composition`。跨平台输入和候选窗口位置的验收方法见[输入法对照台](ui-and-ime.md)。

### 日期和跨月区间

`PaneCalendar` 内嵌显示月份，`PaneDatePicker` 选定日期后收起浮层，`PaneDateRangePicker` 接收 `start` 和可空的 `end`。已有完整区间时，再点一天会得到新的起点和 `null` 终点。第二次点选即使早于起点，`onChange` 也会按从早到晚的顺序返回两个日期。

三者共用固定六行的月历。相邻月份的可见日期为只读，仍会显示连续的选区。示例中 2027 年 12 月 29 日至 2028 年 1 月 4 日含首尾共 7 天，可来回切月查看。用 `minDate` 和 `maxDate` 限制范围，所选日期也需在范围内。

| 日期网格聚焦后 | 操作 |
| --- | --- |
| 左右键、上下键 | 前后移动一天或一周 |
| Home、End | 移至当月首日或末日 |
| Page Up、Page Down | 切换月份。同时按 Shift 切换年份 |
| Enter、空格 | 确认焦点所在日期 |

通过 `weekdays` 传入从周一开始的七个短标签。要本地化切月按钮的名称和提示，可在月历外层使用 `CompositionLocalProvider(LocalPaneCalendarLabels provides PaneCalendarLabels("Previous month", "Next month")) { … }`。

### 抽屉和焦点归还

保留 `PaneDrawer`、`PaneSheet` 或带 `open` 参数的 `PaneDialog`，通过更改 `open` 控制显示。这样关闭时能完成退场动画，打开途中按 Esc 也能从当前位置收起。将同一个 `FocusRequester` 绑定到触发按钮并传给 `returnFocus`，关闭后即可用键盘继续操作。触发按钮需要保留在界面上。

下例沿用第一段示例的导入，另需导入 `androidx.compose.ui.focus.FocusRequester` 和 `androidx.compose.ui.focus.focusRequester`。打开抽屉后按 Esc，再按 Enter 试试焦点是否回到了原按钮。

```kotlin
@Composable
fun DisplayOptions() {
    val trigger = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButton("显示选项", Modifier.focusRequester(trigger)) { open = true }
        PaneText(if (showTime) "周末的徒步路线 · 10:42" else "周末的徒步路线")
    }
    PaneDrawer(
        title = "显示选项",
        open = open,
        onDismissRequest = { open = false },
        end = true,
        returnFocus = trigger,
        icon = PaneIcons.Filter,
        description = "更改会立即应用到列表",
        scrollBody = true,
        footer = { PaneButton("完成") { open = false } },
    ) {
        PaneSwitch(showTime, "显示时间") { showTime = it }
    }
}
```

抽屉默认从布局起始侧滑入，宽度为 304 dp。`end = true` 切换至末侧。长表单可设置 `scrollBody = true`，只滚动标题和底栏之间的内容。自带滚动的列表和编辑器应保留默认的有限高度。在 `PaneDrawer` 详情页可分别试用左右两侧。另一个导航示例位于 `/layouts/navigation/`，在 600 和 960 dp 处切换布局。

### 画布、球体与任务状态

- `PaneCanvas` 默认显示点阵，`grid = true` 切换到网格。光斑跟随指针，离开时在最后位置淡出，重新进入时接着移动。设置 `glow = false` 可关闭光斑。
- `PanePlanet` 按经度较短的方向转向新的 `selected` 点。转动中可改选或按住拖动，松开后有惯性。方向键微调，Home 回到选中点。提供 `onSelect` 后，Enter 选择离中心最近的可见点。陆地点阵只作示意。
- `PaneThinkingOrbs` 根据 `PaneThinkingState` 在 10 种形态间过渡。用 `finish` 选择 `PaneOrbFinish.Dots`、`Links`、`Trails` 或 `Glyphs`，用 `label` 说明任务状态。`Done`、`Error` 和 `Idle` 抵达目标后停止运动。`playing = false` 暂停播放，暂停期间切换状态会直接显示新形态。

升级时请检查对 `PaneThinkingState` 的穷尽式 `when`。原来的 `Searching`、`Reading`、`Writing`、`Done` 顺序保留，新增 `Thinking`、`Listening`、`Waiting`、`Solving`、`Error` 与 `Idle`。只处理原四种状态的代码需要补充分支。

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
