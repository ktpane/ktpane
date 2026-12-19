# KtPane UI 目标与中文输入验证

2026-12-18 · [架构规划](desktop-tooling.md) · [首版使用设计](usage.md)

**Tauri + CMP Web Wasm + KtPane UI 是目标方案。Tauri + Expo Web + PanelUI 是体验标杆。** 评估两边完成同一项工作的效果。开发者能直接使用哪些组件、需要自己处理哪些交互、保存代码后还能否继续编辑，都算在内。

## 用同一个三栏编辑器验收

| 用户操作 | 预期行为 | 建议由谁负责 |
| --- | --- | --- |
| 缩窄整个窗口再拉宽 | 文件栏依次显示完整栏、图标栏或抽屉。恢复宽度后保留用户之前调好的比例 | KtPane UI 的响应式容器 |
| 保持窗口宽度，拖宽右侧助手 | 编辑器按剩余宽度实时收起工具栏，松手时保存分栏比例。输入焦点、选区、滚动位置和草稿保持连续 | KtPane UI 的分栏与局部布局 |
| 在第二行中间输入中文 | 候选窗靠近正在组词的位置。选词、取消、切换输入法不触发应用快捷键 | KtPane UI 的输入组件与快捷键处理 |
| 保存一次工具栏代码修改 | 记录保存到可交互耗时、宿主是否重启、草稿和栏宽是否保留 | Rust CLI 与应用的状态恢复机制 |

开发模式采用整页刷新。对照 [Fast Refresh](https://reactnative.dev/docs/fast-refresh) 分别测量重建时间和状态保留。Notes 通过 [rememberDevSnapshot](ui.md) 恢复显式登记的草稿与界面状态，输入法正在组词时，自动刷新会等待。

## 候选位置由谁决定

[PanelUI 的多行输入](https://github.com/panel-ui/PanelUI/blob/3df449d74409b02ab305c17089e931fae2313c1c/packages/panelui/src/components/ai-input/index.tsx#L579-L601) 通过 [React Native Web](https://github.com/necolas/react-native-web/blob/e5f5751c69cbd9cd03fed40d880ad9fbb00d8f2b/packages/react-native-web/src/exports/TextInput/index.js#L366) 使用网页文本控件。CMP 1.13.0 则在画布上绘制可见文字，另行同步输入位置。

1. [Compose 文本布局](https://github.com/JetBrains/compose-multiplatform-core/blob/v1.13.0/compose/foundation/foundation/src/skikoMain/kotlin/androidx/compose/foundation/text/input/internal/TextInputSession.skiko.kt#L92-L117) 获取插入点矩形并换算到根视图坐标。
2. [Web 输入会话](https://github.com/JetBrains/compose-multiplatform-core/blob/v1.13.0/compose/ui/ui/src/webMain/kotlin/androidx/compose/ui/window/WebTextInputSession.kt#L39-L57) 观察矩形变化。浏览器端移动[透明的可编辑元素](https://github.com/JetBrains/compose-multiplatform-core/blob/v1.13.0/compose/ui/ui/src/webMain/kotlin/androidx/compose/ui/platform/DomInputStrategy.kt#L259-L277)，单行用 `span`，多行用 `div`。
3. WebView 向系统输入法报告文字位置。输入法决定候选窗如何贴近组词位置、如何在窗口边缘避让。验证时分别记录可见光标、网页输入元素、系统查询的字符矩形和实际候选窗。

## 已落地的双栏原型

在仓库根目录运行 `cargo run --locked -- dev`。左栏是 KtPane UI 的 `PaneTextArea`，右栏用 `HtmlElementView` 托管原生网页输入框。两栏的文字独立，便于对照同一操作。点击「定位光标」会把左栏插入点移到第一个「中文」之后。底部只显示左栏排版与焦点数据，不读取系统候选窗。

在 macOS 27.2.1 ARM64 上测试 CMP 1.13.0 和 Tauri 2.13.1。根据 [CMP-10986](https://youtrack.jetbrains.com/issue/CMP-10986) 和 [SKIKO-1230](https://youtrack.jetbrains.com/issue/SKIKO-1230)，WebKit 的 JavaScript 尾调用可能影响 Wasm 之间传递的浮点参数。[示例加载器](../runtime/web/ktpane.mjs) 在识别到 WebKit 时让 Kotlin/Wasm 直接使用 Skiko 的 Wasm 导出，保留其余 JavaScript 辅助方法。此做法依赖当前生成模块的内部结构。升级 Kotlin 或 Skiko 时需要重新验证，暂不作为所有项目的默认配置。

### 实际 Tauri 窗口

在同一台机器上使用 1180 × 758 的内容区。输入点在第二行「中文」之后，偏移为 24。以下值以 WebView 左上角为原点，单位为 CSS 像素。

| 加载方式 | Compose 光标 x / y | 光标高度 | 透明输入元素高度 |
| --- | --- | ---: | ---: |
| 工具链原始转发 | 56 / 195.55 | 1.45 | 1.44 |
| 直接使用 Skiko Wasm 导出 | 96 / 278.60 | 31.40 | 31.39 |

两种方式都有 WebGL 绘制调用、焦点和非空画布。光标高度揭示了原始转发下的排版异常。当前自动检查要求光标和输入元素高度均大于 5，且两者的 x、y、高度分别相差不到 1。这个阈值仅适用于本例的字号、初始文本和布局。

```sh
cargo run --locked -- web
KTPANE_CHECK_GEOMETRY=1 cargo run --locked --manifest-path examples/ime-lab/src-tauri/Cargo.toml --features smoke-test
KTPANE_CHECK_GEOMETRY=1 KTPANE_SKIKO_NATIVE=1 cargo run --locked --manifest-path examples/ime-lab/src-tauri/Cargo.toml --features smoke-test
```

最后一条关闭适配。在复现缺陷的系统上预计返回非零值。已修复的系统可能两条都通过。普通构建不包含自动测试逻辑。

### 同一前端在独立 WKWebView 中的组合输入

加入组词保护前，另用本机临时测试程序加载相同的 Release 网页。通过 WebKit 文本接口模拟标记 `nihao` 和插入「你好」，查询选区的字符矩形。以下为 x / y，右栏位置与左栏不同，按每行内部的变化判断。

| 测试对象 | 组词前 | 模拟组词 | 提交后 |
| --- | --- | --- | --- |
| Compose 原始转发 | 95 / 195 | 9 / 741 | 55 / 730 |
| Compose 直接调用 | 135 / 293 | 49 / 281 | 135 / 281 |
| 右侧原生网页输入框 | 663 / 279 | 716 / 279 | 703 / 279 |

使用直接调用后，WKWebView 快照能看到 Compose 界面，纵向跳至底部的现象未再复现。仍有两项差异。模拟组词时左栏未显示预编辑串，字符矩形向左偏移。提交后左右栏均写入「你好」。这次测量没有弹出真实系统候选窗，不能据此宣布输入法定位通过。

在 Chrome 中又分别聚焦两栏、拖动分隔条并继续输入。松手后焦点回到原编辑框，两次输入前的选区偏移均保留为 24，插入两个汉字后变成 26。窗口缩至 680 × 506 后，示例内容按面板剩余宽度换行。

### WebKit 组词保护

在同一台 Mac 逐字模拟 `n → ni → nih → niha → nihao`。修复前，左栏每次收到预编辑文本后，[Compose 恢复选区](https://github.com/JetBrains/compose-multiplatform-core/blob/v1.13.0/compose/ui/ui/src/webMain/kotlin/androidx/compose/ui/platform/BackingDomInput.kt#L79-L86)都会触发空的 `compositionend`，选区回到 24。之后单独插入「你好」也能写入文字，因此验收时需要检查中间状态。

[组词保护](../runtime/web/compose-ime.mjs) 只在 WebKit 上包装 CMP 的 `setBaseAndExtent` Wasm 导入。组词时跳过两端均在当前 Compose 输入元素内的选区写回，组词结束或失焦时恢复同步。右侧 `textarea` 和浏览器全局选区接口保持原样。升级工具链后要重新核对导入名与输入元素类名。

修复后的 Release 网页在独立 WKWebView 中，左栏的选区逐步前进至 25、26、27、28、29。左右栏均保留 `nihao`，模拟确认时均收到 `insertFromComposition`，选区落在 26。左栏另测缩短预编辑串、取消后输入英文、重新组词后提交和继续英文输入。在此基础上，用户实测左栏可以正常输入中文。多屏和缩放下的候选窗位置仍需单独核对。

运行 `node --test tests/compose-ime.test.mjs` 可检查保护范围、结束组词和失焦后的恢复。此单元测试不启动系统输入法。

### Chromium 换行后的拼音

Compose Web 使用可编辑的 `div` 接收多行输入。文本为 `abc\n` 时，Chromium 可能将光标从偏移 4 退到 3。只改写 `beforeinput` 的目标范围可以纠正 Compose 接收的坐标，但浏览器仍可能在上一行开始组词，下一次预编辑更新又触发一次 `compositionstart`。

[Runtime](../runtime/web/compose-ime.mjs) 在 Blink 中核对真实选区。只有多行输入节点以换行结尾、浏览器将末端退回一个位置时，才在同一 DOM 文本节点末尾临时添加 U+200B，再恢复选区。定位字符在选区外，受 DOM Range 跟踪。首次输入、选区离开末尾或失焦时只移除这次添加的字符。文末的 Delete 不能删除定位字符。无法在单一节点恢复位置时，保留针对下一次输入的范围补偿。

Compose 1.13 会合并同一帧的输入事件，组词事件可能使同帧的 Enter 被跳过。Runtime 仅在多行输入框处理普通 Enter 时，将对应的 Wasm 输入检查提前到微任务。选词中的回车、带 Ctrl、Meta 或 Alt 的快捷键和普通动画仍使用原来的调度。

运行[官网输入测试](../tests/website-ime.mjs)时，Chromium 按 `n → ni → nih → niha → nihao` 更新预编辑，再提交「你好」。核对组词只开始一次、每一步的光标位置和文本、连续空行、取消重试、选区及删除。[Notes 测试](../tests/notes-smoke.mjs)还核对传给模拟宿主的原始文稿，包括最后一个换行符。系统拼音候选窗口的位置和真实选词仍需在对应平台验证。

### Chromium 选区替换

在分栏编辑器中全选较长的文稿，立即换成包含表情和空行的短文本。Blink 可能先将输入元素拆成多个节点，Compose 仍尝试把旧选区写回首个文本节点。旧偏移超过节点长度会触发 `IndexSizeError`，正文已变化，大纲和后续交互却停止更新。

[输入适配](../runtime/web/compose-ime.mjs) 在 Blink 上跳过这次写入，条件是选区两端指向同一个 Compose 输入文本节点，且至少一个偏移超过当前长度。下次有效写入正常执行。[嵌入预览回归](../tests/website-preview-quality.mjs) 检查多行替换、大纲刷新和切换文件后的草稿保留。

在单行的下拉搜索、带后缀的输入框和金额输入中，全选后用较短的值替换也会触发这一时序。保护范围同时覆盖 Compose 创建的单行 `span` 和多行 `div`。普通网页输入、有效选区及跨节点选区沿用浏览器原有行为，见[适配测试](../tests/compose-ime.test.mjs)与[输入交互回归](../tests/website-audit-input.mjs)。

## 早期独立样例的结果

在 macOS 27.2.1、Kotlin Toolchain 0.15.0、CMP 1.13.0 下构建独立的 Wasm 样例。窗口为 940 × 600，设备像素比为 1。多行框为 450 × 110，字号 20 sp，行高 28 sp，样例内嵌 Noto Sans SC 测试字形。使用 `BasicTextField(state)` 和旧的 `TextFieldValue` 重载，分别记录结果。

第一行是 `Compose desktop input`，第二行是 `中文候选框测试 Second line for input`。把编辑区向右移 180，父容器向上滚动 80，将插入点移到「中文」之后。模拟组词 `nihao`，再提交「你好」。对照页以普通 `textarea` 显示相同文字，直接移动控件以达到相同位置。

| Release 测试对象和观测层 | 组词前 y | 模拟组词 y | 提交后 y |
| --- | ---: | ---: | ---: |
| Chrome，CMP 新版接口的网页输入元素 | 133 | 133 | 133 |
| 独立 WKWebView，普通 textarea 的字符矩形 | 129 | 129 | 129 |
| 独立 WKWebView，CMP 新版接口的字符矩形 | 102 | 583 | 574 |
| 独立 WKWebView，CMP 旧接口的字符矩形，输入框另放在下方 | 242 | 242 | 242 |

只比较同一行中坐标的变化。Chrome 用 DevTools 协议模拟输入并观察 DOM。WKWebView 通过测试窗口的文本输入客户端模拟标记文本和提交，再用 [WebKit 的异步选区和字符矩形查询](https://github.com/WebKit/WebKit/blob/main/Source/WebKit/UIProcess/API/mac/WKWebViewMac.mm#L677-L708) 将屏幕坐标换算到视图左上角。该查询仅用于诊断。旧接口在组词时也出现横向偏移，不能据此认定可用。

新版接口在 WKWebView 的 Debug 和 Release 样例里均出现异常。组词时网页输入元素的目标纵坐标为 693，受[视口边界限制](https://github.com/JetBrains/compose-multiplatform-core/blob/v1.13.0/compose/ui/ui/src/webMain/kotlin/androidx/compose/ui/window/ComposeWindow.web.kt#L133-L155)后落在 572。另一次诊断中，组词前 Compose 排版返回的第二行插入点高度约 1.4，Chrome 对应值约 28。需先排查排版和输入坐标同步。以上数据无法单独确定根因。

**验证边界**　WKWebView 的页面快照为空白，未完成可见光标与候选窗的目视比对。本轮没有启动 Tauri，也没有通过真实中文输入法选词。普通网页控件仅作为输入路径对照。此结果不能替代完整 PanelUI 页面或其他系统 WebView 的实测。

## 通过标准与后续决策

- 先在真实的 macOS Tauri 窗口中验证可见文字、字体加载与插入点，再用系统拼音输入法复测。加测单行、软换行、长文内部滚动、父级滚动、拖动分栏和不同缩放比例的显示器。分别记录 [WKWebView、WebView2、WebKitGTK](https://v2.tauri.app/reference/webview-versions/) 的版本与结果。
- 用同一系统输入法和相同排版的原生网页输入框作对照。允许系统在边缘翻转候选窗，不能跳到无关行、窗口角落或上一个输入框。若操作系统在拖动时结束组词，重新组词后仍要定位正确。
- 在带发送快捷键的输入框中，回车确认候选时不发送、不额外换行。组合结束后用户主动发送一次只生成一条消息。取消组词应保留原文。缩窄窗口时尽量保持编辑控件挂载和焦点。
- 优先评估标准 Compose 文本框。若目标 WebView 上仍有可复现问题，再验证由 Compose 管理布局和状态、编辑时使用对齐的网页输入控件。替代方案也要通过焦点、选区、滚动、撤销、无障碍和中文组词验收。
