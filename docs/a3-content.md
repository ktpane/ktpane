# 1.2.0-alpha.3 · 表情与可选择正文

2026-12-21 · 对应 A3-08、09、10 与 A3-17 的内容目录。基线为 07438385。[W04、W05](replication/06-tickets.md#W04) 中仍未覆盖第三方 GIF 服务、所有序列在各系统的实际画布像素、富文本图片跨应用传输及与原版每种语法的逐帧一致性。

## 数据与组件边界

[表情索引与选择器](../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L393)提供两种用法。旧的七参数 `PaneEmojiPicker(items, selected)` 继续接受应用自己的小型列表（`glyph` 须互异，`allLabel` 控制「全部」页签）。新的 25 参数状态重载从离线 Unicode 17.0 索引读取 3,944 条 fully-qualified 序列（`PaneEmojiIndex.items`），按 Unicode 顺序分为 9 组（`PaneEmojiIndex.groups`），英文名称来自 [emoji-test.txt](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)，中文名称来自 [CLDR 48](https://github.com/unicode-org/cldr-json/tree/48.0.0/cldr-json)。[生成器](../tests/emoji-index.py)锁定三份输入摘要，数据随源码分发，许可见 [NOTICE](../NOTICE)。没有第三方运行时请求。

```kotlin
val state = rememberPaneEmojiState()
var glyph by remember { mutableStateOf<String?>(null) }
PaneEmojiPicker(state, glyph) { glyph = it }
```

去重后的基础项为 `PaneEmojiIndex.baseItems`（**1,931** 项）：按去掉肤色修饰符后的 base 分组得到 1,943 组，再把 `MergeSources` 列出的 **12** 个混合肤色 ZWJ 拼写（如 `🫱🏻‍🫲🏼`）并入统一拼写的基础项（如 `🤝`）并把被并项名称保留为检索别名，得到 1,931 项。其中 **330** 项 `supportsTone = true`（拥有 5 档真实肤色序列），其余 **1,601** 项 `supportsTone = false`（`glyph(tone)` 原样返回 base，`🇨🇳` 等非肤色序列绝不拼接肤色后缀）。`shaping.tsv` 记录全部 3,944 个序列在随包 `noto-emoji.woff2` 中各塑形成 3,944 个互异非零 COLR 字形。

`PaneEmojiItem.glyph(toneIndex)`（`toneIndex` 须在 `0..5`）从索引里的真实变体序列取值，0 为默认序列，1..5 依次对应 `🏻🏼🏽🏾🏿`（中文默认标签第 3 档为「中等肤色」）。2026-12-23 修复了旧实现用 `tone in it.glyph` 过滤导致换肤色只是筛掉不含该修饰符的条目、且永远选不出目标肤色序列的缺陷：现在选定肤色只替换 `glyph(toneIndex)` 的返回值，`onSelect` 回传并写入 `state.recent` 的都是完整真实序列。

30 个 `family` / `family: ...` 基础项（`familySilhouetteBases`）在随包 `noto-emoji.woff2` 中的字形本身是灰牌剪影占位画（Skiko 与浏览器 Canvas 2D 从字体自身 CPAL 调色板绘出一致画面，2026-12-23 像素 IoU = 1.0）。默认 `includeFamilySequences = false` 时，选择器的浏览网格和选择器内搜索都排除这 30 项（搜 `family` 显示 `emptyText`）；但底层 `PaneEmojiIndex.search(query = "family")` 仍返回全部 30 条真实 Unicode 序列，`includeFamilySequences = true` 也可让选择器正常展示与选取它们。

按账户保存最近选择时，在弹层外用 `rememberPaneEmojiState(initialRecent = saved)` 或 `remember(account) { PaneEmojiState(saved) }` 持有状态。`state.record` 最近优先、去重并最多保留 **32** 项；选择器网格展示的是 `remember(state, recent)` 固定的会话快照的前 **24** 项（`snapshotRecent.take(24)`），因此点选时手指下的格子不重排。内嵌常驻面板在重组期间保持同一快照；`PaneEmojiPickerPopup` 每次 `if (open)` 重新挂载会读取最新 `state.recent` 生成新快照。传入非空 `recent` 参数时受控覆盖 `state.recent` 的展示（用传入顺序的快照），且以 `recentLabel` 取代 `popularLabel` 作为首个分区（此时不显示常用分区）。搜索和分类属于这一轮弹层，持久化由应用决定。允许以字面符号（含 base）、简中名称、英文 Unicode 名称及被并别名按空格分词查找，未收录拼音与全部 CLDR 同义词。

[行内内容](../kotlin/ktpane-ui/src/dev/ktpane/ui/RichText.kt)使用 `PaneReference` 的来源、编号、原文和 UTF-16 位置定位。两个来源可以同时使用 `:pin:`。调用方提供已授权的位图，资源未到或失败时传 null，正文保留可复制的短码。切换来源或异步完成时，用新的不可变资源列表替换旧值。应用持有文件票据和图片缓存。重开时重新解析资源，不把整个解码位图写进草稿。

```kotlin
val a = PaneEmojiResource("route-a", "pin", firstBitmap)
val b = PaneEmojiResource("route-b", "pin", secondBitmap)
PaneRichText(":pin: :pin:",
    references = listOf(a.reference(0), b.reference(6)),
    resources = listOf(a, b))
```

`PaneRichText(String)` 提供结构化引用和 HTTP、HTTPS 文字链接，默认不执行导航。`PaneRichText(AnnotatedString)` 则直接使用调用方的样式和交互。字符串重载只提供基础链接识别，打开之前仍由应用验证允许的来源。没有自动打开网址、运行 HTML 或读取本机文件。

[Markdown](../kotlin/ktpane-ui/src/dev/ktpane/ui/Markdown.kt)只支持标题、行首列表、引用、行内强调、行内代码、普通链接、后置定义、基础表格和围栏代码等子集。每次传入当前完整文本。`documentKey` 在追加时保持稳定，替换消息时应改变。每个连续正文段用同一个可选择文本对象渲染，复制保留格式化后的换行。表格、代码块各有独立选区。整行图片只在显式提供 image 插槽时交给应用解析。原始 Markdown 由应用保存。未实现 CommonMark 全部规则、按 token 增量解析、语法高亮或跨越代码块的一次拖选。

## 实测方法

Jumble 26.11.2 的 [原版表情入口与资源](replication/01-jumble.md#J23) 及 [useEmojiPick](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiPick.ts) 用短码和来源定位。DeepSeek Harness 0.2.2-rc.5 的 [AssistantMarkdown](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/AssistantMarkdown.tsx) 与 [分块测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/tests/markdown-incremental.client.spec.tsx) 用于确定反例。历史原版运行观察见 [JR 记录](replication/observations.md)，与以下独立消费工程的浏览器读数分开。

在一个空目录通过 CLI 生成 minimal 模板后，用 [Content.kt](../tests/consumer/Content.kt) 作为唯一 App.kt。该工程只使用公开 API，不依赖工作台代码。最早的本机迭代用 alpha.2 CLI 生成工程，再覆盖这次的 UI 源文件。Chrome 浏览器测试独立于打包 WebView。仓库根目录复测命令如下。

```sh
target/debug/ktpane new target/a3/content-test
cp tests/consumer/Content.kt target/a3/content-test/webApp/src/App.kt
target/debug/ktpane --project target/a3/content-test web
python3 -m http.server 57941 --bind 127.0.0.1 --directory target/a3/content-test/build/ktpane/web
```

另一终端以能加载 Playwright 的环境运行 `node tests/consumer/content.mjs http://127.0.0.1:57941`。所有鼠标和键盘操作进入实际画布，剪贴板在测试页内拦截，外部网络请求全部拒绝。可通过 `SNAPSHOTS` 指定已存在的本地截图目录。

把 [生成器](../tests/emoji-index.py) 列出的三份固定版本输入放入本地目录，使用包含 FontTools、Brotli 和 uharfbuzz 的 Python 环境执行以下命令。结果文件 `shaping.tsv` 逐项保留原始字符和字形编号。

```sh
python3 tests/emoji-index.py target/a3/rich-data --check \
    --font examples/ime-lab/webApp/composeResources/files/noto-emoji.woff2
```

## 结果与反例

| 编号 | 条件与动作 | 观察 |
| --- | --- | --- |
| A3-08 索引 | Emoji 17.0 与两份 CLDR 48 输入，代码点回读、名称、唯一性、离线 Noto Emoji、HarfBuzz 15.0 | 3,944 序列均有英文和中文名称，分别得到 3,944 个互异非零 COLR 字形。浏览器首屏实际画布抽查程序员、红心、国旗、键帽、家庭组合。家庭组合依旧呈黑白框状 |
| A3-09 同短码 | 同时显示 3 个 `:pin:`，两个来源给出红蓝位图，第三个返回 null。交换前两项 | 两色各 176 像素，最左 x 从 18 和 40 变为 40 和 18。第三个保留短码 |
| A3-09 引用命中 | 在两个图片占位之后点击第二位作者、第二个网址和后置定义链接 | 初验发现两个用户名的点击区域都是 0，点击进入父卡片。SkParagraph 对每个占位只计算一个 UTF-16 单元。将首单元交给占位、其余原文以透明微小字保留后，同一坐标命中 `origin/b`，父卡片次数保持 0 |
| A3-10 复制 | 从标题拖选到引用段并复制，水平滚动长代码，点击复制代码 | 保留标题、段落、列表与换行，代码与独立期待值逐字一致。拦截测试页写入的剪贴板值，不检查系统级粘贴 |
| A3-10 流式分块 | 完整、逐字追加、种子 23 的随机分块，输入 646 个 UTF-16 单元。中途无闭合围栏，文末出现链接定义 | 最终正文区域像素哈希相同，第二个链接触发正确目标，缺失定义和危险链接保留原文。围栏内的伪定义无效。先前一次像素比较保留了不一致的选区高亮，统一鼠标和选区后重测 |
| A3-08 选择器（2026-12-21 基线） | 中文搜索“中国”、英文搜索“woman technologist”、向下键和回车、最近、肤色及自定义来源 | 最近选择保留两项。当时版本按包含目标修饰符过滤序列（已被 2026-12-23 的真实变体替换取代，见下节）。切至自定义包后点击自绘标记，回调精确到 `route-b:pin:` |
| A3-09～10 独立工程 | macOS arm64，Playwright Chromium 156，1120 × 820，实际 Compose canvas | [脚本](../tests/consumer/content.mjs)通过。7 个链接均来自已授权的标识或 HTTP、HTTPS。正文区域最终像素 SHA-256 为 `425343fa7709a3e8c0d66ef557d791dc02d267cbfac36d85dbd3384684d458ac`，代码 378 个 UTF-16 单元。父级误触、外部请求和页面异常均为 0 |

上述结论限于本地数据、浏览器真实交互与所列反例。字体测试只证明塑形可得到有颜色记录的字形。复制验证覆盖连续正文块以及独立代码块，不覆盖跨越独立表格和图片的一次拖选。逐字追加使用本地输入，不能推断 Harness 向客户端逐字推送。

<a id="emoji-picker-2026"></a>
### EmojiPicker 形态、浮层与运行机理（2026-12-23 增量）

本节对应 [D27（Unicode 选择、搜索、变体）](replication/04-matrix.md#D27) 的增量证据；历史原版观察沿用 [J23](replication/01-jumble.md#J23) 与 JR 记录，本轮未重跑在线 Jumble 对照。公开实现集中在 [EmojiPicker.kt](../kotlin/ktpane-ui/src/dev/ktpane/ui/EmojiPicker.kt)，状态与索引入口在 [Precision.kt](../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L393)。

**公开入口与责任层**（全部 `dev.ktpane.ui`，无 internal 依赖即可独立调用）：

| 入口 | 关键参数与默认 | 行为与边界 |
| --- | --- | --- |
| `PaneEmojiPicker(state, selected, ...)`（25 参） | `layout = PaneEmojiLayout.Panel`、`columns = 8`、`height = 392.dp`、`sphereSize = 228.dp`、`showRecent = true`、`includeFamilySequences = false`、`autoFocusSearch = true`、`english = false`、`recent = null`、`onRequestClose = null`、`emojiFontFamily = null`、`toneLabels`（6 项中英文标签） | `layout` 选 `Panel`（方格）或 `Sphere`（球面）。`require(columns >= 1)`、`require(toneLabels.size == 6)`、`require(resources.isEmpty() || onCustomSelect != null)`、`resources` 的 `(source, shortcode)` 组合键须唯一。点选内置项调 `state.record(glyph)` 与 `onSelect(glyph)`，不会自动关闭外层容器 |
| `PaneEmojiPicker`（旧 7 参 `items`） | `items`、`selected`、`modifier`、`placeholder`、`allLabel = "全部"`、`emptyText`、`onSelect` | 签名与分类页签行为保持不变，`items` 的 `glyph` 须互异，供自带小列表的旧调用方使用 |
| `PaneEmojiSphere(state, selected, ...)` | `sphereSize = 228.dp`、`height` 由 `Modifier` 决定，其余搜索/肤色/最近参数同 Panel | 球面投影 Canvas 只画朝前格子并按朝向渐隐；拖拽/滚轮/方向键带弹簧惯性，减少动效时直接到位不插值动画；外圈分类图标与肤色点，底部名称预览。搜索时非匹配项变暗不可点，自动转向首匹配并显示 `当前 / 总数`；`ArrowUp`/`ArrowDown` 步进匹配游标，Enter 选当前匹配，**零匹配时 Enter 为空操作**（不会误选隐藏项） |
| `PaneEmojiPickerPopup(open, onOpenChange, state, ...)` | `width = 352.dp`、`dismissOnSelect = false`、`returnFocus`、`returnFocusOnSelect` | 统一浮层封装：`if (open)` 挂载 `Popup(focusable = true, dismissOnBackPress = false, dismissOnClickOutside = true)`，进入用 `overlayEntrance(6.dp)`，**没有退出驻留帧**。内部固定 `autoFocusSearch = true`，打开时 `hostFocusManager.clearFocus(force = false)` 把焦点交给弹层内搜索 |
| `PaneEmojiPickerButton(state, ...)` | `label = "表情"`、`dismissOnSelect = false`、`returnFocusOnSelect` | `PaneIconButton` 触发器自带 `label` 无障碍名与 `FocusRequester`，作为默认 `returnFocus` 交给 `PaneEmojiPickerPopup` |
| `PaneEmojiReactions(...)` | `value: Set<String> = emptySet()`、`emojis = ["👍","❤️","😂","🎉","😮"]`、`moreLabel = "更多表情"`、`showMore = true`、`onMoreSelect = null`、`onToggle` | 胶囊用 `selectable(active, role = Role.Button)` 绘制受控高亮，靠近/悬停与选中放大在 `paneReduceMotion()` 时关闭。点 `＋` 展开 `dismissOnSelect = true` 的完整选择器，选中回调为 `onMoreSelect ?: onToggle`（给了 `onMoreSelect` 就不再调 `onToggle`） |

**键盘、焦点与连续插入契约**：

- 默认内嵌面板在 `autoFocusSearch = true` 时自动聚焦搜索；`autoFocusSearch = false` 适合官网嵌入或常驻侧栏，避免抢宿主键盘焦点。方向键按 `columns` 移动高亮，Enter 选当前高亮项（搜索结果变化时高亮回落到首项 `currentActive`）。
- Esc 分层：`search.text` 非空且非输入法组词中（`!search.isPaneComposing`）时只清空搜索词；已为空且提供 `onRequestClose` 时才调关闭回调，未提供 `onRequestClose` 的内嵌面板永不因 Esc 消失。Esc 判定读取最新 `search.text`，不依赖已重组的派生状态。
- 层内焦点悬空保护：CMP 1.13 `FocusOwnerImpl.dispatchKeyEvent` 在 `activeFocusTarget == null` 且 `rootFocusNode`（`Focusability.Never`）无 `KeyInput` 祖先时找不到 `focusedKeyInputNode` 而直接返回 false，Esc/Enter/方向键全部丢失（Tab 走 `handleFocusKeys` 不受影响）。因此格子 `selectable` 在按下时取焦，抬起选择后 `chooseCell` 在 `autoFocusSearch` 下立即把焦点交回弹层/面板内 `searchFocus`，搜索框清除按钮点击后同样交回 `searchFocus`；鼠标点完格子后紧接着按 Enter 能继续插入同一高亮项。
- 浮层归还焦点：`dismissOnSelect` 选中关闭时记录 `closeFocus = returnFocusOnSelect ?: returnFocus`；Esc 关闭时记录 `closeFocus = returnFocus ?: returnFocusOnSelect`；外部点击 `onDismissRequest` 清空 `closeFocus`（不跨层拽焦）。`LaunchedEffect(open)` 在关闭后的下一帧对目标 `FocusRequester` 调 `requestFocus()`。

**CMP 1.13.0 Web 平台约束与对应处理**（源码定位：`ui` 1.13.0 `ComposeWebSemanticsListener.kt`、`FocusOwnerImpl`、`Popup`/`RootNodeOwner`、`DomInputStrategy`；CMP 版本以工程实际解析的 1.13.0 / Kotlin 2.5.0 / Skiko 0.150.1 为准）：

1. **跨 `Popup` 层与 `mainOwner` 的双焦点所有者**：整个页面只有一个 `WebTextInputService` 和单个共享 `backingDomInput`，但每个 `RootNodeOwner`（`mainOwner` 与各 `Popup` 层）有独立的 `FocusOwner` 和 `textInputSessionMutex`；`ComposeWindowInternal.stopInput()` 会执行 `canvas.focus()`，`processKeyEvent` 只发给 `focusedLayer`（为空时发给 `mainOwner`）。连续插入模式若在点选后把焦点拽回宿主输入框，搜索框立刻失焦且下一击按键进入宿主而非选择器；因此 `PaneEmojiPickerPopup` 打开时先清宿主焦点，点选后焦点留在弹层内搜索框，直到关闭才归还 `returnFocus` / `returnFocusOnSelect`。
2. **CMP `Popup` 原生属性边界**：CMP 1.13 `Popup` 没有 `dismissOnEscape` 参数（Esc 必须由选择器内部 `onPreviewKeyEvent` 分层处理）；`focusable = true` 默认 `consumePointerInputOutside = true`，外部第一击会被浮层消费用于关闭而不触发下层按钮。外层弹层若用 `Dialog` 模态会吞掉连续插入体验，因此 Studio 使用非模态 `PaneEmojiPickerPopup`。
3. **退出驻留差异**：`PaneEmojiPickerPopup` 用 `if (open)` 直接卸载加 `overlayEntrance(6.dp)` 进入过渡，无退出驻留；其他基于 `overlayProgress` 的浮层（如 `PaneMenu`）仍保留退出动画驻留帧，不能混为一谈。
4. **原生输入 rAF 批处理**：`DomInputStrategy` 用 `NativeInputEventsProcessor.registerEvent` 收集原生 DOM 输入并在下一帧 rAF checkpoint 统一写入 `TextFieldState`。Playwright `insertText` 后立即点击或按 Enter 可能落在过滤前布局上；测试须先轮询 `.compose-backing-field` 文本等于目标词，再等目标格 `boundingBox` 连续两次采样位移小于 1 px。
5. **无障碍 DOM 同步节流**：`ComposeWebSemanticsListener` 的 `DEBOUNCE_MS = 100`、`MAX_TIME_IN_DEBOUNCE_MS = 1000` 只在语义安静满 100 ms 或连续变化满 1,000 ms 时才同步 a11y DOM。短于 1 秒的流式分块连发（如 `随机` 约 0.9 s 跑完）在 `ariaSnapshot` 中没有中间计数（只看到起点直接跳到终态），而画布本身按帧正常重绘；测试必须用画布像素 digest 验证流式中间帧，不能依赖 aria 计数逐帧变化。同理，`role = button` 上的 `selected = true` 映射为 `aria-selected`，ARIA button 不支持该状态，快照中不显示 `[selected]`；胶囊选中态应以回调记录、受控状态文本和胶囊像素 digest 联合验证。
6. **输入法 `<br>` 的 `IndexSizeError` 守卫**：Blink 在替换 backing 内容（尤其是组词提交或删除后）会把文本节点缩短、拆分或换成零子节点的 `<br>`，而 CMP 仍按旧 UTF-16 偏移调用 `Selection.setBaseAndExtent`，在编辑回调内抛出 `IndexSizeError` 打断输入会话。[compose-ime.mjs](../runtime/web/compose-ime.mjs) 复用同一文本节点、避免换成 `<br>`，并在 `protectComposition` 中对输入区内 `error.name === "IndexSizeError"` 返回 `{ ok: false }` 而不把异常抛穿编辑循环。该守卫由 Node 单测 `tests/compose-ime.test.mjs` 与浏览器键入测试覆盖，本轮未接物理系统拼音键盘会话实测。

**2026-12-23 本机实测证据**（macOS arm64，Playwright Chromium，CMP 1.13.0 / Kotlin 2.5.0 / Skiko 0.150.1，Web/Wasm 画布与无障碍树，全部离线或本机回环隔离中继）：

- **纯公开 API 空白工程一**：[Content.kt](../tests/consumer/Content.kt) + [content.mjs](../tests/consumer/content.mjs)（连续两次通过）。验证 `👩‍💻`（默认）→ 选 `中等肤色` 后 `👩🏽‍💻`、非肤色反例 `🇨🇳` 不受影响、Esc 清空保留内嵌选择器、`state.recent` 实时更新为 `🚀,🇨🇳,👩🏽‍💻,👩‍💻,🎉` 而屏幕格子坐标不重排、`route-a`/`route-b` 同短码 `:pin:` 靠 `source` 区分无障碍名（`route-b :pin:` 与 `route-a :pin:`）且只走 `onCustomSelect` 不污染最近、`fault` 缺位图回退字面 `:pin:` 可选中；Markdown 流式像素中间态与终态 SHA-256 `425343fa7709a3e8c0d66ef557d791dc02d267cbfac36d85dbd3384684d458ac` 一致；外部请求、父级误冒泡与页面异常均为 0。
- **纯公开 API 空白工程二**：[PickerPublic.kt](../tests/consumer/PickerPublic.kt) + [picker-public.mjs](../tests/consumer/picker-public.mjs)（连续两次通过，命令见 [tests/consumer/README.md](../tests/consumer/README.md)）。6 组全过：`PaneEmojiIndex`/`PaneEmojiState`（`3,944 / 9 / 1,931`、初始 `initialTone = 2` 与去重、`setTone`/`setSkinTone`/`null`、`record` 32 条截断）；Panel 受控 `recent` 覆盖与自定义 `recentLabel`/`toneLabels`/`肤D`（第 3 档）→ Enter 得 `👩🏽‍💻`；`PaneEmojiPickerPopup` 鼠标选后按 Enter 连续得到 `🎉🎉`、Esc×2 归还 `returnFocus`（按 Enter 触发 `宿主按钮A` 而不重开弹层）与 `PaneEmojiPickerButton`（`dismissOnSelect = true`）归还 `returnFocusOnSelect`；`Sphere` 与独立 `PaneEmojiSphere` 搜 `heart` 匹配 **35** 项、上下步进选出不同 glyph、零匹配 Enter 反例、Esc 清词再触发 `onRequestClose`、拖拽与滚轮无异常；`PaneEmojiReactions` 切换像素 digest 变化、`onMoreSelect` 不与 `onToggle` 双触发、375 px 窄屏 + 暗色 + `reducedMotion: "reduce"` 下仍可切换；旧 7 参重载分组/搜索/Enter 与 `includeFamilySequences` false→true 切换出 30 条 family 首项（UTF-16 长 8 的真实 ZWJ 序列）。错误与外部请求均为 0。
- **应用接入闭环**：Studio `ChatInput.kt` 改为非模态 `PaneEmojiPickerPopup`，`tests/workbench-chat.mjs` 的 `EMOJI` 段（键盘连续插入 `❤️`、`🎉`、Esc 分层、不关外层对话、正文 backing 精确为 `测试草稿❤️🎉`）通过，`tests/workbench-relay.mjs` 在本地隔离中继上完成 `中等肤色` → `👩🏽‍💻` 插入、`body = "👩🏽‍💻 你好 @小满\n明天见"` 真实签名发送、独立验签读回（`4 verified signed events`）与 5 次重启持久化。Fieldnotes `FeedEditor.kt` 统一改用 `PaneEmojiPickerButton` 封装并通过 `chat`/`ime`/`feed`。
- **官网与离线交付复验（2026-12-23，本机离线）**：
  - `python3 -B tests/catalog.py` 12 项通过（169 组件、713 样本、`PaneEmojiPicker` 恰好 2 个重载且最后一张参数表为 7 参 `items` 版）；`python3 -B tests/emoji-index.py target/a3/rich-data --check` 与源码逐字节一致。`python3 -B website/wasm/build.py` 在 Kotlin/Wasm release 下真实编译全部 713 份预览源码通过；`python3 -B website/build.py` 与 `python3 -B website/check.py --cli target/debug/ktpane` 核对 4 个模板命令、2 个工作台、框架快照 `533186650c2c4cfa4e471e7943776790af12040523b810961f3fb111f2fe92cb`、246 条 HTML 路由 + Showcase、713 份预览、9 个配方、145 张 WebP 和 618 条搜索数据。
  - 缩略图按 [本地复验步骤](../website/README.md#更新真实组件缩略图) 在本机 Chrome 采集与复验：首轮 `/blocks/?verify&sheets=21` 只有 `PaneEmojiPicker` 行 10 格（5 色 × 明暗 2 列）与旧 WebP 超阈值，同组其余 5 个组件 0 差异；编码替换该组 5 张 WebP 并重建静态站后，29 张报告（`verify-0` 至 `verify-28`）全部零差异通过，`--record` 更新 [thumbnail-manifest.json](../website/wasm/thumbnail-manifest.json)（`1.2.0-alpha.4`，源码摘要 `542a3cf04eb39f77adfafd31c893773453cd9c21172785be4b04d2f29f901153`，145 张 WebP）。
  - 本机 Chrome 串行运行 4 套浏览器脚本全过：`tests/website-preview-quality.mjs`（默认示例暖色像素 `366`，桌面预览高度 `344`、375 px 窄屏 `476`）；`tests/website-content.mjs`（15 组通过，表情项先点 `中等肤色` 单选再点 `女程序员` 得到 `已选 👩🏽‍💻`，4 个媒体资源均加载、错误为 0）；`tests/website-catalog.mjs`（169 张卡、338 项裁切检查与 9 个旧控件开合）；`tests/website-published.mjs`（6 组通过、169 组件、`emojiPixels = 339`、8 项必需资源齐全）。
  - 真实历史 alpha.3 → alpha.4 迁移矩阵（`python3 -B tests/upgrade_rc.py <alpha3-cli> target/debug/ktpane <空目录>`，不加 `--build`，全部离线）：alpha.3 CLI 按 HEAD `085658d` 的 `Cargo.toml`/`Cargo.lock`/`Main.kt` 及已核对哈希的 `Precision.kt`、`compose-ime.mjs` 复原（不含新增的 `EmojiPicker.kt`；本机 `.git/objects` 有 245 个对象被 iCloud 驱逐为 `dataless`，全程未触发这些远端拉取），`minimal`/`desktop`/`editor`/`showcase` 四模板 `new` 出的 `ktpane.lock` 与冻结 `tests/fixtures/ktpane-1.2.0-alpha.3.json` 完全一致（含 `snapshot df60b256…`）。四模板迁移全部 PASS：仅替换 `EmojiPicker.kt`（新增）、`Precision.kt`、`web-static/compose-ime.mjs` 与 `ktpane.lock`；调用方自定义权限、源码、CRLF 草稿与版本号全部保留；人为冲突在写入前全部拦截且原字节不动；模拟中断后半途恢复结果与一次完成 SHA-256 相同；隔离恢复后与升级前备份 SHA-256 完全一致（`minimal`/`desktop`/`editor` 恢复 95 文件，`showcase` 恢复 146 文件），且 alpha.3 CLI 对恢复目录报 `No changes`。alpha.3 CLI 二进制 SHA-256 `7f1b3a0172c40c36c0bf71982cf2321fb6ef00d8c8d51e31595652046921a1c0`、alpha.4 CLI 二进制 SHA-256 `58861ff53e74561b9a8f5639c0990f605eb1a1f69ad4ae77af11ec86732d2023`。
  - Rust 与打包离线验证：`cargo build --locked` 后更新 `tests/fixtures/ktpane-1.2.0-alpha.4.json`（仅 `snapshot` 与 `EmojiPicker.kt`、`Precision.kt`、`compose-ime.mjs` 三项哈希变化，无增删文件，`version`/`package`/`format` 不变，alpha.3 冻结清单与 `src/upgrade.rs` 未改）。`cargo test --locked --test projects` 17 项全过，`cargo test --locked --offline --test cli --test doctor --test capabilities` 24 项全过，`node tests/compose-ime.test.mjs` 20 项全过，`python3 -B tests/packaging.py` 离线打包 156 个源文件、独立安装 release CLI（无 canary、无绝对路径泄漏）、逐字节核对 minimal/desktop/editor（各 92 文件）与 showcase（143 文件）及 `*Examples.kt.txt` 一致。
- **最小记录表**（按 [AGENTS.md](../AGENTS.md) 字段汇总本节动作）：

| 编号与动作 | 版本、环境与数据 | 原版来源及观察 | KtPane 调用与责任层 | 步骤、预期、实际及反例 | 独立证据与命中数 | 结论、层级、未测边界 |
| --- | --- | --- | --- | --- | --- | --- |
| EMOJI-1 索引与肤色状态 | CMP 1.13.0 / Kotlin 2.5.0 / Skiko 0.150.1；macOS arm64 Chromium Web/Wasm；Unicode 17 + CLDR 48 固定输入 | Jumble J23（历史 JR 记录）按名称/类别/肤色/最近选择；本轮未重跑在线原版 | `PaneEmojiIndex`、`PaneEmojiState`（`UI` 层纯状态与数据） | 默认/改肤色/清肤色；40 条 `record`；期望 32 条去重截断与非肤色不改；反例 `🇨🇳` 在 5 档下仍 `🇨🇳` | 实际 `3,944/9/1,931`、330 个 `supportsTone`、32 条首 `g39` 尾 `g8`、变体 `👩🏽‍💻` 命中；`picker-public.mjs` 2 次全过 | L4（状态与序列闭环）；持久化到磁盘由应用负责，未做账号跨设备同步 |
| EMOJI-2 Panel 方格网格 | 同上；受控 `recent` 与自定义 `toneLabels`/`recentLabel` | 分类栏 + 底部预览 + 肤色圆点形态参考通用 EmojiPicker 设计；非 Jumble 逐项对照 | `PaneEmojiPicker(state, ...)`（UI 层组件，应用持有 `state`/`selected`） | 点格子、`肤D` 后搜 `woman technologist` 按 Enter；期望回传 `👩🏽‍💻` 且手指下最近格不动；反例内嵌无 `onRequestClose` 时 Esc 不关面板 | 2 次全过：`火箭`/`拉炮彩带` x 坐标不变，`肤D`→`肤色3`→`👩🏽‍💻`，Esc 清词后 `textbox` 仍在；`content.mjs` 亦 2 次全过（`👩‍💻`/`👩🏽‍💻`/`🇨🇳`） | L4；`最近` 展示前 24 项、记录上限 32 为明确契约；快照重开才刷新 |
| EMOJI-3 Sphere 球面 | 同上；`layout = Sphere` 与独立 `PaneEmojiSphere` | 球面探索形态（非 Jumble 既有功能） | `PaneEmojiPicker(layout = Sphere)`、`PaneEmojiSphere`（UI 层 Canvas + 弹簧状态） | 搜 `heart` 后 `ArrowDown`/`ArrowUp` 步进再 Enter；拖拽与滚轮；搜 `zzzznope` 按 Enter；Esc×2 | `heart` 匹配 35 项，游标 `1→2→3→2→3` 稳定，选中 `💝`/`💟` 两个不同值；零匹配 Enter 不增加序列；Esc 触发 `onRequestClose` 尾加 `close` | L4（键盘/手势与空匹配反例）；鼠标点中具体球面格的命中只做了拖拽/滚轮/独立球面键盘选取，未逐像素穷举全部朝前格 |
| EMOJI-4 浮层连续插入与焦点 | 同上；`PaneEmojiPickerPopup`、`PaneEmojiPickerButton` | Studio 聊天输入插入表情（`ChatInput.kt` 业务接入） | `PaneEmojiPickerPopup` / `PaneEmojiPickerButton`（UI 浮层）+ 宿主 `FocusRequester`（应用状态） | 打开后鼠标点 `拉炮彩带` 紧接着按 Enter；Esc 两次后按 Enter；`dismissOnSelect=true` 选 `rocket` 后按 Enter | 弹层不关得 `🎉🎉`；Esc1 留层、Esc2 关层并归还 `returnFocus`（按 Enter `宿主次数` 0→1 而不重开）；单次按钮 `单次结果 🚀` 且归还 `returnFocusOnSelect`（`目标次数` 0→1）；`PickerPublic` 2 次全过 | L4；CMP `Popup(focusable=true)` 吞外部第一击、无 `dismissOnEscape` 属性为平台已知边界；无退出驻留为有意差异 |
| EMOJI-5 反应胶囊 | 同上；默认 5 胶囊、自定义 3 项、`showMore=false` 行；375×640、暗色、`reducedMotion: reduce` | 消息反应胶囊通用交互 | `PaneEmojiReactions`（UI 受控组件）+ `PaneEmojiPickerPopup`（内部展开） | 切换 `👍`/`❤️`；点 `🔥`；点 `展开更多` 选 `火箭` 后按 Enter（焦点在 `moreTrigger`）；窄屏暗色减少动效点 `👎` | `反应值` 文本与胶囊像素 digest 同步变化（命中数 >0）；`onMoreSelect` 得 `🚀` 而 `自定义切换` 保持 1（不双触发）；Enter 在恢复的 `moreTrigger` 重开；窄屏暗色 `无加号切换` 0→1→2 | L4；`aria-selected` 在 button 角色快照不显示，已用像素与回调双重验证；未测触屏长按物理设备 |
| EMOJI-6 自定义资源与旧版兼容 | 同上；`route-a`/`route-b`/`fault` 同短码 `:pin:`，3 项 `PaneEmoji` 列表 | Jumble `useEmojiPick.ts` 短码 + 来源定位（源码级参考，链接见上节） | `PaneEmojiResource`、`onCustomSelect`（UI 回调）+ 旧 7 参 `items` 重载 + `includeFamilySequences` | 点 `route-b :pin:` 再交换位图；`fault` 无位图回退；旧版切 `天体`/`器物` 搜 `月亮` 按 Enter；`includeFamilySequences` false→true 搜 `family` | `route-b :pin:` 仅自身命中（`route-a` 0 个）；`onSelect` 不误触发、`recent` 不变、红蓝像素左右互换还原；`fault:pin:` 字面可选中；旧版回传 `🌙`/`🔔`；family 关闭时 `无匹配表情`、开启时出现 `家庭: 男人女人男孩` 且序列 UTF-16 长 8 | L4；既有 HarfBuzz 塑形记录 `shaping.tsv` 经本轮离线核对与源码 3,944 序列逐行顺序一致且含 3,944 个互异正整数 COLR 字形编号（本机默认 Python 缺 `uharfbuzz`，本轮未重跑 HarfBuzz 塑形本身），`Precision.kt:415` 记录 30 灰牌在字体 CPAL 下调色板绘制 IoU = 1.0；未覆盖第三方 GIF 服务 |
| EMOJI-7 工作台发送闭环 | Studio / Fieldnotes 本地构建 + 本机回环隔离中继；独立测试身份与密钥 | 聊天输入框连续插入、Esc 不冒泡外层 | `PaneEmojiPickerPopup`（Studio）/ `PaneEmojiPickerButton`（Fieldnotes）→ 应用草稿状态 → Rust `canvas` 签名与 `inbox` 验签 | Studio 连续插 `❤️🎉`、Esc 分层；`workbench-relay.mjs` 选中等肤色插入 `👩🏽‍💻` 续输中文与 `@`、发送、重启 5 次 | `composerText == "测试草稿❤️🎉"`；`body` 为 `"👩🏽‍💻 你好 @小满\n明天见"`，独立验签 `4 verified signed events`；`chat`/`ime`/`feed` 在两工作台通过，`errors: []` | L4（本机隔离中继真实签名闭环与重启恢复）；未在打包 Tauri WebView、WKWebView、物理拼音 IME 会话验收；未向公网发布任何内容 |
| EMOJI-8 官网、打包与升级交付 | `1.2.0-alpha.4` 本机离线 Cargo/Kotlin/Chrome | 不适用（工程交付验证，非原版业务动作） | `website/`、`build.rs` 白名单、`upgrade.rs` 迁移（CLI/交付层） | 713 样本 release 编译、`check.py`、Chrome 4 套脚本、29 张缩略图 `?verify`、Cargo `projects`/`cli`/`doctor`/`capabilities`、离线 `packaging.py`、alpha.3→alpha.4 `upgrade_rc.py` | 各项命中与计数见上列条目（246 路由、713 预览、169 卡 338 项、145 WebP、17+24 Rust 项、156 打包源文件、4 模板迁移恢复全 PASS）；错误与外链均为 0 | L4（离线工程交付闭环含冲突/中断/恢复反例）；未部署公网、未跑 CI、未做 `upgrade_rc.py --build`（升级后整包 Wasm/Tauri 重编）与 `upgrade_matrix.py`（缺两份 1.0.0 历史 CLI） |

- **分级**：上述公开组件离线行为与 Studio 本机隔离中继发送/读回/重启闭环评为 **L4**（真实闭环含失败恢复与本机独立签名回执），消费工程与两工作台复用同一公开组件未复制私有代码。未到 **L5** 的原因：本轮未与在线原版 Jumble 同条件并排重测，也未在打包 Tauri 桌面 WebView 中验收；未覆盖 Safari/WKWebView、物理系统拼音 IME 会话、Android/iOS。`PaneEmojiPickerPopup` 无退出驻留为有意设计差异（`PaneMenu` 等仍有退出驻留）。

## 官网与独立交付

- [公开调用例子](../templates/showcase/webApp/src/WorkbenchExamples.kt)从 [Showcase 静态资源](../templates/showcase/web-static/media/) 读取 3 份图片和 1 份测试短片。工作台、CLI 和站点均检查来源。网站内嵌页只允许 blob 媒体，资源桥只读取同源样本。minimal、desktop、editor 模板均未附带这些样本。
- [官网专项](../tests/website-content.mjs)在本地 Chrome 串行操作，7 组通过。命中第二个同名作者、补齐后置定义、图片切换、第二图放大切换与 Esc、MP4 实际时钟推进与暂停、无效源切回正常源、完整离线表情库检索。初测用搜索前已存在的标签作等待条件，可能点中旧帧。改用仅在过滤后可见的搜索结果再点击。只在用户点播放后取样，未在这里验收音频。
- [目录检查](../tests/website-catalog.mjs)核对 167 张目录卡的 334 组裁切与详情链接，另打开并关闭 7 个旧控件。[真实缩略图](../website/wasm/thumbnail-manifest.json)逐个运行 28 组 × 5 色 × 明暗模式，对照 140 张 WebP 中实际使用的 1,670 格。这里的 167 个目录项与研究阶段 167 个公开入口统计范围不同。
- `python3 -B website/check.py --cli target/debug/ktpane` 先查出旧版中继权限清单不一致。按实际宿主能力更新并单独验证后，四个模板、两个工作台、媒体样本、权限和 CLI 快照 `2d498713` 一致。官网源码摘要 `c6d7e326`，244 条 HTML 路由加 Showcase，695 份可编译 Kotlin 示例，9 个配方和 602 条搜索数据。本地静态包审计覆盖 454 个文件、23 份公开 Kotlin 源例。9 个目录回归和 11 个发布审计用例均通过。
- 按 [本地复验步骤](../website/README.md#更新真实组件缩略图) 构建。`tests/website-content.mjs` 与 `tests/website-catalog.mjs` 均在本地站点运行。未触发 CI、推送或官网发布。

### 候选框退场修复后的官网复测

2026-12-21，macOS arm64，本机 Chrome，框架快照 `612a7494`，官网 Kotlin 源码摘要 `e2ba9ca6`。重建 Wasm 与静态站，使用原始像素差阈值重新生成 28 份比对报告，核对 140 张 WebP 的 1,670 格后更新[清单](../website/wasm/thumbnail-manifest.json)。复测 4 个模板命令、2 个工作台、244 个 HTML 路由和 Showcase、695 份示例、9 个配方和 602 条搜索数据。7 组内容交互、167 张目录卡的 334 项检查、7 个旧组件的开合均通过。静态审计核对 454 个文件和 23 份公开源码。目录 9 项、发布审计 11 项本机测试通过。

**修复前的中文缺字反例。** 首轮两组并发采集时，组 0 的 PaneCard 和组 9 的 PaneHoverCard 在明暗两种模式中均出现中文方框，英数正常。两组改为串行后全部通过。未用失败画面替换任何 WebP。另开单个 PaneCard 预览，分别让同一份 `noto-sc.woff2` 正常响应和人为延迟 3.6 秒。前者读回中文。后者在字体响应返回前 95 ms 已把预览标为就绪，等待 2.7 秒后画面仍为方框。[模板入口](../templates/base/webApp/src/Main.kt)读取主字体的时限为 3 秒，超时后改用默认字体。这个单独的反例表明慢响应也可触发故障。并发失败当时没有逐请求计时，无法判定具体原因。

### A3-17 · 官网主字体慢响应复测

[官网加载入口](../website/wasm/boot.mjs)现将合成模块导入与主字体读取并行执行。读取完整的本地 WOFF2，核对文件头和长度后再启动 Compose。只有生成的资源加载器首次请求同一主字体时会读取这份数据，之后恢复原函数。等待主字体超过 12 秒、收到失败响应或字库头损坏时，展示错误与重试入口。该改动只用于官网 Showcase。桌面模板的默认超时、全局 fetch、Emoji 等其他字体的回退策略均未改动。

在本机站点进入任一路由，通过 Playwright 的 `run-code --filename tests/website-fonts.mjs` 运行[慢响应与重试测试](../tests/website-fonts.mjs)。本机 Chrome 使用 320 × 192 CSS 像素、2 倍像素密度，在相同的 PaneCard 检查以下六项。HTTP 失败和慢请求均为本机故障注入。

| 条件 | 独立证据 |
| --- | --- |
| 正常、延迟 3.6 秒 | 禁用主字体缓存，两个场景各只发起一次请求。慢场景在响应前没有标记就绪。截图中的中文标题与按钮区域逐字节相同 |
| HTTP 503、截断资源、无响应直至超时 | 三次均先显示重试按钮，不提前标记就绪。每次点击一次后恢复并通过相同的截图检查，主字体总请求各两次 |
| 详情页父容器 | 打开 `/components/card/`，让主示例的首次字体请求失败。页面移除失败的 iframe，点击「运行示例」后重新加载并读回实际 PaneCard 标识和就绪状态 |

这些检查只验证本地 Chrome 与本次字库。文件头检查不等同于全面验证字体内部结构，弱网下的真实分布和其他浏览器仍待验证。

另外独立抓取整张 640 × 384 像素的 PaneCard。人为延迟 3.6 秒时，修复后就绪时间比主字库响应返回晚 1,247 ms。修复前的慢响应截图摘要为 `94d690ab`，修复前正常加载、修复后正常加载及修复后慢响应的三张 PNG 均为 `605aa782d9a24410af9443042542dde95c703caf78e659998d9c097ae4bd9bbc`。单次时差仅用于确认动作先后。

**最终本地构建。** 官网源码摘要 `8907564c`，框架快照 `612a7494`。两组并发重新核对全部 28 组，原始阈值下 140 张 WebP、1,670 格首轮全部通过。没有重绘任何底图。核对新[校验清单](../website/wasm/thumbnail-manifest.json)、四模板和两工作台，复跑内容交互 7 组、目录定位与链接 334 项和七个旧组件开合，均通过。静态包审计覆盖 454 份文件、23 个公开源码，目录和发布审计分别通过 9 项、11 项测试。仅在本机验证，未发布。
