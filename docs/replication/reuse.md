# 组件复用治理 · G0–G9 全量实施与验收记录（2026-12-24）

[47 张工单](reuse.tsv) · [公共入口及调用分布](reuse-components.tsv) · [历史签名](03-signatures.tsv) · [标签回归](../../tests/reuse-tabs.mjs) · [矩阵](04-matrix.md) · [验收工单](06-tickets.md)

## 0. 范围、分级口径与授权边界

- **基线与日期**：对照基线 `8221543`、实施起点 `605d784`（基线根树 `01e6cb7c...`）、新测日期 `2026-12-24`，均保留不变。`docs/replication/03-signatures.tsv`（181 行）为历史签名基线，未改写。
- **环境**：macOS arm64（Darwin 27.2.0），本地 `127.0.0.1` loopback 静态服务与本地回环中继。浏览器 Chromium `156.0.8078.4`（Playwright 自带）与本机 Google Chrome（`content-chrome`、终轮官网图表审计、批 3 `motion`/`alignment`/`embedded`/`views` 与官网缩略图用 `--chrome` 指定本机 Chrome）。除明确标注的原版对照（英文访客）外，工作台与组件示例界面语言为中文样本。
- **分级口径**：按 [04-matrix.md](04-matrix.md) 的 L0 缺失、L1 静态、L2 样本交互（工作台离线样本）、L3 真实子能力（公开组件在独立空白工程浏览器交互）、L4 真实闭环含失败恢复、L5 加原版对照和独立复用。本文逐动作报告，**凡未完成原版同数据闭环的不标 L5**，最高标到 L4；未测、失败、阻塞、不适用、预存问题与新测分开列出。
- **授权与安全边界**：本次 `/goal` 授权本地实施、本地验证（含修复 KtPane 公共组件真实缺陷与修正测试脚本错误假设/时序）与本地 commit。**未 `git push`、未部署生产站或预览站、未运行 CI、未访问外部账号、未调用付费模型、未联网安装依赖**。所有浏览器测试只连 `127.0.0.1`，非本地 HTTP(S) 请求一律 `route.abort()`（`https://*.invalid` 图片源仅本地拦截返回可解码 PNG，绝不真实出网），非本地 WebSocket 关闭。Cargo 构建均设 `CARGO_NET_OFFLINE=true`（离线锁定 `--locked --offline`）。
- **历史保留方式**：第 12 节保留第一批基线、Jumble/暮光/Studio 首项对照与首批结果原文（其中命令输出路径统一改用仓库相对路径示例 `target/reuse-audit.tsv`，信号表保留首批时点数值）；第 1–11 节是全量收口的实测终值与逐工单结果。第 13 节集中列出截至全部收尾后仍未测、阻塞、预存与环境层现象。

## 1. 47 张工单分组结论与层级总览

下表与 [reuse.tsv](reuse.tsv) 第 5 列一一对应（完整证据数值、时间戳与未测边界以 `reuse.tsv` 和本文对应专节为准）。

| 分组 | 工单 | 结论层级（未做原版同数据闭环不标 L5） | 核心证据入口 | 主要未测 / 阻塞 / 预存边界 |
| --- | --- | --- | --- | --- |
| G0 校准与基线 | G0-01 | L1 静态审计+对账 | `tools/reuse_audit.py`、`reuse-components.tsv`（204→213、1960→2341） | 静态正则按名字汇总，不解析重载/别名/反射，不据零调用删声明 |
| | G0-02 | L2 + L4（部分原版标签样式对照） | 工作台 12 套件、`reuse-live-identity.mjs`、原生 WKWebView `NATIVE:a2-ok-sent/reopened` | 原版 Jumble 仅证实 active 样式切换，未证实同数据过滤/滚动/键盘 |
| | G0-03 | L1 边界划分 + L3 实测 | `controlFrame`、`moveInGroup`、`rememberPaneHoverHint`、`modalScrim`；`composer-edit`、`overlays-focus` | 焦点归属不同的候选不强行合并（菜单/Select 与 Tabs/Composer 实测区分） |
| G1 交互状态 | G1-01～G1-06 | L3 独立工程（G1-06 另含 L2 与官网 core/desktop） | `interaction.mjs` 13 项全 1；官网 core 各 5/5；input 41/41（两路）；desktop 三路各 42/42 | 未测 VoiceOver 实听、NSAccessibility 原生树、Windows forced-colors、硬件触控笔多指并发；`PaneButton` 不在 desktop 42 项名单内（由 core 与 Interaction 覆盖） |
| G2 键盘与焦点 | G2-01～G2-06 | L3 独立工程 + L4 macOS 系统拼音（G2-06） | `groups.mjs` 11 项全 1、`menus-anchors.mjs`、`overlays-focus.mjs`、`composer-edit.mjs`；拼音两宿主各 30 轮 | 未测第三方中文输入法、Windows/Linux IME、原生跨窗口系统焦点竞争；系统拼音两宿主分开运行原因见第 10 节 |
| G3 弹层与定位 | G3-01～G3-06 | L3 独立工程 + L2 工作台 motion | `overlays-focus`（`reducedMotionCloseMs:132`）、`menus-anchors`（6 组锚点各 4/4）、`hover-hints` 12 项全 1；`workbench-motion.mjs` 240/240 | 未测 `.app` 沙盒包合成器表现、NSWindow 外桌面点击、系统 VoiceOver 模态光标；`anchors_dpr2-200pct-layout` 为 DPR+布局尺寸组合模拟 |
| G4 输入与组词 | G4-01～G4-06 | L3 独立工程 + L4 系统拼音（G4-04）；官网 input 全量通过 | `inputs-text.mjs`、`composer-edit.mjs` 16 项、`picker-public.mjs` 6 段、库修复④⑤红→绿；官网 input 41/41 与 41/41 | Web DOM 不序列化 `aria-invalid`/`aria-errormessage`（已实测披露）；未穷举全部 Unicode ZWJ 组合与跨平台彩色 Emoji 字库 |
| G5 迁移与变体 | G5-01～G5-06 | L3 + L2（G5-04/G5-05 变体部分含 L1） | `reuse-tabs.mjs` 5/5、`avatars.mjs` 双提供方、`interaction.mjs`；官网 desktop `PaneEmpty` 等 42 项三宽度全过 | `PaneTabs` 动态删除焦点标签落点未单独建 fixture；`PaneEmpty` `Plain`/`Inline` 未单独建像素/间距 fixture；头像源在本地拦截 `.invalid` 测试未走公网 CORS |
| G6 滚动与媒体 | G6-01～G6-04 | L3 独立工程 + L2 工作台（G6-01） | `media-scroll.mjs`（Carousel 13 项、滚动锚点 6 项、ImageViewer 5 项）、`Reading.kt`、`gallery.mjs`；库修复①红→绿 | `MediaGallery` 失败卡片嵌套同名按钮为 `605d784` 预存（基线实测 `6 !== 3`）；未测真触屏多指惯性曲线与 `.app` 内图片解码 |
| G7 图表与数值 | G7-01～G7-04 | L3 独立工程 + 官网 charts/input 实测 | `charts-use.mjs` 13 段 48 项布尔全 1 + 8 隔离页 `require` 预期抛错；官网 input 41/41 两路；官网 charts 32 项（结果见第 11 节） | 色盲辅助纹理未自动评估（以图例和表格模式提供等价数据访问）；普通收起过渡观测在 Playwright headless 下受长任务影响，已用本机 Chrome 验证（见 9.6） |
| G8 剪贴板/回归/外部消费 | G8-01～G8-04 | L3 外部工程与模板 + L4 原生 custom-protocol WKWebView（`.app` 打包阻塞） | `clipboard-use.mjs` 13 项、`example-copy-clipboard.mjs` 7 项、25 组独立工程全 PASS、工作台 12 套件、模板三工程与 152 复制示例、官网审计 | `.app` 未打出（离线无 `tauri-cli`）；Windows/Linux 无环境全未测；原生 WKWebView 剪贴板权限弹窗未单测；系统拼音第二宿主激活限制已单列 |
| G9 公开决策与规范 | G9-01～G9-02 | L1 公开决策/文档同步 + 全量 L3/L4 证据回溯 | `internal` 修饰符源码核对、26 处参数说明与 `docs/ui.md` 同步、3 个抽查路径沿记录闭环 | 未决风险清单见第 13 节；`03-signatures.tsv` 181 行历史基线保留不改 |

## 2. G0 静态审计口径、对账与信号终值（G0-01）

### 2.1 `tools/reuse_audit.py` 实测口径

在仓库根执行（`target/` 已被 `.gitignore` 忽略，不写入仓库根或入库文件）：

```bash
mkdir -p target
python3 -B tools/reuse_audit.py > target/reuse-audit.tsv
```

源码与实测核对结果（2026-12-24）：

- 文件清单来自 `git ls-files`（**包含 `git add -N` 的 intent-to-add 路径**），扫描 `ROOTS = ('kotlin/', 'examples/', 'templates/', 'website/', 'tests/')` 下的 Kotlin 文件，共 **146 个 Kotlin 文件、850 个顶层函数**（脚本汇总行口径）。
- `DECL` 正则匹配行首（无缩进）`fun` 声明，允许前置 `public/private/internal/inline/suspend/actual/external/operator/tailrec/infix` 修饰符——因此**同时包含 internal 与 private 顶层函数**，与「公开 API 口径」不同。
- 扫描前用 `MASK` 正则把三引号字符串、块注释、行注释、普通字符串与字符字面量替换为等长空白（保留换行，保证行号准确）。
- 输出为 TSV（`csv.writer` 默认 `lineterminator` 与引号规则：签名字段含 `"` 时会被双引号包裹，解析必须用 `csv.reader`，不能用字符串切 `\t`）。stdout 共 **858 行** = 1 行表头 + **429 行 `声明`**（全部位于 `kotlin/` 下：`ktpane-ui` 392、`ktpane-sdk` 38）+ **428 行 `调用`**。
- 同名调用按函数名汇总，**不解析重载、扩展接收者别名、import 别名、反射、函数引用或字符串模板中的调用**；调用候选排除同行声明位置。**不能据零次调用删除声明**；示例是否真实入口还需核对 `website/wasm/catalog.py` 和 `ExamplePage.kt` 的提取逻辑。

### 2.2 `reuse-components.tsv` 对账（C001–C184）

`reuse-components.tsv` 共 **184 行**（`C001`–`C184`，编号沿用不重新编号）。其中 `605d784 声明` / `试点声明` 列是**空格分隔的 `文件:行` 位置列表**（如 `Controls.kt:60` 或 `Controls.kt:61 Controls.kt:70 Controls.kt:94`），不是整数计数，对账时必须 `.split()` 按空格拆词：

- **声明位置数 `204 → 213`（+9 个重载）**，且与当前源码「非 `private`/`internal`/`protected` 的 `fun` 声明位置」独立复算 **213** 完全一致（184 行逐行 **0 mismatch**）：

| 公开函数 | `605d784` 位置数 | 当前位置数 | 增量 | 新增内容说明 |
| --- | ---: | ---: | ---: | --- |
| `PaneButton` | 1 | 3 | +2 | 显式 `interactionSource` 重载 + `label`/`selected`/`content` 插槽重载 |
| `PaneTabs` | 1 | 3 | +2 | 首批 `activation`/`content` 重载与后续显式签名扩展 |
| `PaneCheckbox` | 1 | 2 | +1 | `interactionSource` 重载 |
| `PaneSwitch` | 1 | 2 | +1 | `interactionSource` 重载 |
| `PaneListItem` | 1 | 2 | +1 | `description`/`leading`/`trailing` 等扩展重载（旧 4 参调用保留） |
| `PaneEmpty` | 1 | 2 | +1 | `variant: PaneEmptyStyle` 重载（默认 `Card`） |
| `PaneChip` | 2 | 3 | +1 | `interactionSource` 重载 |
| **合计** | **204**（对应项小计 9） | **213**（对应项小计 18） | **+9** | 其余 177 个入口声明位置数不变 |

- **同名调用总数 `1960 → 2341`**（+381）：按 7 个调用归属桶（库内、SDK、工作台示例、其他示例、模板、网站、测试，列名以 `reuse-components.tsv` 表头为准）逐行求和，**184/184 行 7 桶之和等于该行总调用数**，全表总数与分项全部吻合。
- **三组易混数字区分**：184 是公开入口**名称数**（C001–C184）；213 是当前**公开函数声明位置数**（含重载）；169 是官网目录组件条目数（`catalog` 实测 `cards:169`）。`03-signatures.tsv` 的 181 行是更早版本留下的历史签名基线，按治理约定不改写。

### 2.3 静态信号三时点对照

直接订阅信号（`collectIsHoveredAsState` / `collectIsFocusedAsState` / `collectIsPressedAsState`）与关键共享原语计数（在 `ktpane-ui` 库源码内统计）：

| 信号 | `605d784` 基线 | 第一批收尾时点 | 全量终值（2026-12-24） | 判读 |
| --- | ---: | ---: | ---: | --- |
| `moveInGroup` 调用 | 4 | 10 | **10** | 新接 ChoiceRow、ToggleGroup、Steps、MenuActions、WorkspaceMenu、Select 等；保持 `internal` |
| `onPreviewKeyEvent` | 59 | 55 | **56** | 首批曾因收敛按键处理降到 55；全量阶段 `PaneSelect` 等接入统一 Esc/焦点守卫后回到 56（净减 3，菜单各自 Tab/Esc 与父菜单切换保留） |
| 直接订阅悬停 / 焦点 / 按压 | 32 / 30 / 8 | 29 / 26 / 6 | **29 / 25 / 6** | `controlFrame`、Button、Chip 主体/删除按钮、开关等复用统一状态读取；Chip 删除按钮独立持有交互源 |
| `PaneTabs` 同名调用 | 35 | 37 | **45** | 首批迁移暮光与 Studio 各一处到 37；全量独立测试、示例与模板新用例合计升至 45（`605d784` 的 35 处旧位置参数调用全部兼容未破） |
| `PaneSeparator` 同名调用 | 41 | 53 | **53** | 暮光原 `FeedLine` 的 12 处入口全部迁移到 `PaneSeparator`（41 + 12 = 53），无残留硬编码分隔薄封装 |

## 3. 库缺陷修复：5 组红→绿完整证据

本轮在独立消费工程中先复现失败（红），再对 `kotlin/ktpane-ui` 做最小修复转绿。库内中间编译错误、测试脚本自身假设调整与产品运行时缺陷分开列出。以下时间戳均为 2026-12-24 UTC（部分原始断言输出带完整 ISO 时间，部分脚本日志时间精确到秒）。

### 3.1 ① Carousel 方向、循环/夹紧与受控拒收（G6-02）

- **源码定位与根因**：`kotlin/ktpane-ui/src/dev/ktpane/ui/Carousel.kt` 新增内部 `CarouselMath`（`:63-101`），统一 `stepTarget(anchorLogical, delta, count, cyclic)`（非循环 `target.coerceIn(0, count-1)`、循环 `target.mod(count)`、`count<=0` 安全返回 0）、`directionSign`/`keyStep`（统一水平、垂直与 RTL 物理方向键映射）与 `indicatorWindow`（首尾夹紧窗口起点）；`:88-92` `stepTarget` 入口、`:137-147`、`:171-181` 键盘/指示器/数据缩减路径。基线把**含 `contentPadding` 偏移的 Pager 原始页码**与**逻辑索引 `select()`** 混用，导致非循环首尾边界回绕/偏页、受控拒收请求漏发，键盘处理也缺少组词守卫。
- **红证据（修复前）**（`2026-12-24T06:57:26.847Z`）：
  `Error: until failed reject mode emits 2 onSelect requests (ArrowRight + next arrow) while cur stays 0 /cb cur=0 count=5 loop=false accept=false req=8 last=1/`
  预期：受控拒收（`cur` 保持 0）时按 `ArrowRight` 与点击下一页箭头各发出一次受控 `onSelect` 请求，累计请求数 `req=9`；实际基线 `req=8`（少发一次，内部状态已混用）。
- **最小修复**：Pager 原始页码与逻辑索引显式分离，边界/循环/RTL/键盘步进统一走 `CarouselMath`，非法 `count`/`index` 由 `require` 抛错（保持 fail-fast 契约），加入组词守卫。
- **绿证据**（`tests/consumer/media-scroll.mjs`，独立工程）全 1：
  `carouselSinglePageDisabled:1`、`carouselNonLoopFirstBoundaryNoWrap:1`、`carouselNonLoopLastBoundaryNoWrap:1`、`carouselLoopWrap:1`、`carouselControlledRejectSnapBack:1`、`carouselRapidTurnsSettleControlled:1`、`carouselShrinkClamped:1`、`carouselWide7IndicatorWindow:1`、`carouselCompact5IndicatorWindow:1`、`carouselRtlArrowMapping:1`、`carouselMouseDragPaging:1`；`carouselIndicatorSelectedAttr:"aria-selected"`、`carouselIndicatorClickAndAriaChecked:1`；非法参数隔离用例 `carouselInvalidCountZeroError:"pageerror:Failed requirement."`、`carouselInvalidIndexError:"pageerror:Failed requirement."`。

### 3.2 ② Esc 分层与组词守卫（G3-04、G2-06）

- **源码定位**：`Workspace.kt` 的 `PaneInspector` Escape 分支（`:523-528`）统一走 `isPaneEscape()`（`PaneTextArea.kt:43-50`：仅 `KeyEventType.KeyDown` 且非组词、非浏览器组词中的 Esc 才算取消键）；`DestinationList` 的 NavRail 悬停提示补 `onPreviewKeyEvent` Esc 分支（`:479-484`）并加 `hintTarget` 越界保护（`:431-438`），提示可见时 Esc 只关提示并消费、不透传到外层返回。
- **绿证据**（`hover-hints.mjs`、`inputs-text.mjs`）：`railHintEscLayering:1`、`tooltipPendingEscPassThrough:1`（提示尚在延迟等待期按 Esc 透传给外层，不误消费）、`searchEnterTrimEscLayering:1`、`searchPreeditEscOuterDelta:0`（组词期 Esc 外层 delta 为 0）、`imeCompositionGuard:1`、`nestedEscLayering:1`、`doubleEscLatch:1`。

### 3.3 ③ `HoverPanel` 悬停延迟/Esc 抑制与自定义触发器槽回调丢失（G3-04）

- **源码定位**：`Workspace.kt:236-267` 的 `HoverPanel` 统一到内部 `rememberPaneHoverHint` 状态机，并把 `hintEscape` 同时挂到触发器与悬浮卡片（触发器和卡片内 Esc 都能关闭并抑制旧焦点立即重开），同时修复自定义触发器 `content` 插槽分支丢失内部 `open`/`onHover` 回调的问题（此前调用方只传自定义触发器内容时，纯悬停不弹、离开也不走 `closeDelay` 关闭）；`Overlays.kt` 中 `PaneHoverHintState` 共享延迟与抑制状态。
- **红证据（修复前，UTC）**：
  - `05:45:09` 与 `05:58:55`：`untilCount failed custom trigger hover card closes after leave + closeDelay: "自定义卡正文" expected 0, got 1`（离开后未在 `closeDelay` 内关闭）；`opens on pure hover expected 1, got 0`（自定义触发器纯悬停未打开）。
  - `06:03:08`：`hoverOpen failed for 自定义悬停触发 -> 自定义卡正文`。
- **测试脚本自身校准（与库缺陷分开记录）**：早期 `hover-hints.mjs` 自身在 `05:57:09Z` 调整过两处测试假设——悬停停留等待从 `110ms`/`90ms` 收紧到 `50ms` 以适配短延迟测试夹具，并把「提示尚未弹出时按 Esc 应透传外层」的断言明确为透传分支（`tooltipPendingEscPassThrough`）。这两处是脚本参数/前提校准，不计入库修复效果；上面 3 组库缺陷红输出均在该脚本校准之外的自定义触发器行为本身。
- **绿证据**：`hover-hints.mjs` **12 项全 1**：`tooltipQuickPassIgnored`、`tooltipEscConsumeAndSuppress`、`tooltipPendingEscPassThrough`、`hoverCardKeepOpenEscSuppress`、`hoverCardFocusRetainsOpen`、`hoverCardTabClosesAndMovesFocus`、`hoverCardEscapeOnlyAndConsume`、`hoverCardCustomTriggerSlot`、`railHintEscLayering`、`railReenterShowsHint`、`railLeaveHoverDoesNotReopenFocusedHint`、`railHoverPassAndRecovery`。

### 3.4 ④ `PaneSelect` 长列表离屏选中项与外部点击焦点归还（G3-02、G2-05）

- **源码定位**：`Overlays.kt:316-329` `PaneSelect` 的 `focusOption`、`:344`、`:369-371`。基线使用 `rememberScrollState` 包全量 `Column` 并为每个选项放独立 `FocusRequester` 直接 `requestFocus()`，长列表靠后项在滚动视图外无法获得焦点，外部点击关闭（`restore=false`）后焦点也没有留在触发器。
- **红证据（修复前，UTC）**：
  - `06:02:40`：`Error: openByClick failed: 长选15 -> 长选15`（长列表第 15 项离屏，点击打开后键盘定位/聚焦失败）。
  - `05:45:09`、`06:08:16`：`AssertionError [ERR_ASSERTION]: outside dismissal (restore=false) did not leave focus on select trigger`（实际 `1 !== 0`，焦点未留在触发器上）。
- **最小修复**：列表改为 `LazyColumn` + `LazyListState`；`focusOption` 对目标项先按需 `scroll.scrollToItem(index)` 滚入可视区，再在最多 `repeat(8)` 帧内重试 `scope.request(key)` 等待节点就位并请求焦点；协程作用域使用 `uiScope.launch`。外部点击关闭走 `close(restore=false)` 语义后焦点保持在触发器，关闭后按 `ArrowUp` 不会误重开（`overlays-focus` 硬断言）。
- **编译中间修正（非产品逻辑问题）**：首次改库时写了 `scope.launch` 编译失败，因为 `GroupFocusScope` 不是 `CoroutineScope`；改为 `uiScope.launch` 后编译通过并转绿。
- **绿证据**：`menus-anchors.mjs` 全 PASS（`selectNavigationAndRestore:1`、`menuLongBoundariesAndFocus:1` 等）与 `overlays-focus.mjs` 全 PASS（`selectFocusAndOutsideClick:1` 等）。

### 3.5 ⑤ 同帧 `ArrowDown` → `Enter` 陈旧活动项（G4-05）

- **源码定位**：`Inputs.kt:171-177`（`SearchOptions` / Combobox 候选）与 `Actions.kt:260-269`（`PaneCommand`）。基线用 `remember(matches) { mutableIntStateOf(0) }` 存**位置索引**，同一帧内先派发 `ArrowDown` 再派发 `Enter` 时，Compose 重组尚未执行，按 `Enter` 的回调闭包读到旧 `current`（第 0 项）。
- **最小修复**：改为存稳定标识 `currentId`，每次事件处理时基于**当次** `indices`/`matches` 即时计算 `activeNow = if (currentId in indices) currentId else 首项` 与 `pos = indices.indexOf(activeNow).coerceAtLeast(0)`；方向键/`PageUp`/`PageDown` 基于 `pos` 更新 `currentId`，`Enter`/`NumPadEnter` 取 `matches.getOrNull(pos)` 执行。
- **精确红→绿隔离证据**（临时复现脚本同一入口连续 8 次独立试验，每次同帧派发 `ArrowDown` 紧接 `Enter`）：
  - 红 `2026-12-24T07:04:36.592Z`（Command）：
    `{"mode":"command","ok":0,"stale":8,"got":[[0,1],[0,2],[0,3],[0,4],[0,5],[0,6],[0,7],[0,8]]}`
    （8 次全部 `ok=0`、`stale=8`：期望项依次为 1..8，实际全部提交 `[0,k]` 的第 0 项）。
  - 红 `2026-12-24T07:05:02.988Z`（Combobox）：
    `{"mode":"combobox","ok":1,"stale":7,"got":[0,0,0,0,0,0,0,0]}`
  - 绿（Command，修复后 8 次）：
    `{"mode":"command","ok":8,"stale":0,"got":[[1,1],[1,2],[1,3],[1,4],[1,5],[1,6],[1,7],[1,8]]}`
  - 绿 `2026-12-24T07:12:47.465Z`（Combobox，含循环回绕）：
    `{"mode":"combobox","ok":8,"stale":0,"got":[1,2,3,0,1,2,3,0]}`
- **配套绿测**：`composer-edit.mjs` 的 `commandRawIndexAndFocusReturn:1`、`commandDuplicateLabelsRawIndices:1`、`commandEmptyEnterEscLayering:1`、`commandWrapAndPageStep:1`；`inputs-text.mjs` 的 `comboboxFilterAndOriginalIndex:1`、`comboboxReopenAndFocusReturn:1`；官网 `website-audit-input.mjs` 中 Combobox/MultiSelect 随全量 41/41（两路）通过。

## 4. 参数说明与文档同步（26 处差异明细）

对比 `605d784` 到当前工作树的 `website/data/{controls,display,inputs,navigation,patterns}.json`，参数说明共 **26 处差异 = 25 个新增参数键 + 1 个更新既有键**（不是 26 个新参数；其中 2 个新增键 `PaneTabs.activation`/`content` 属第一批，23 个新增键属全量阶段：`controls` 12 个 + `display` 1 个 + `inputs` 5 个 + `navigation` 1 个 + `patterns` 的 `PaneListItem` 4 个 = 23）：

| 文件 | 组件 | 变更类型 | 参数键 | 批次与默认值核对 |
| --- | --- | --- | --- | --- |
| `patterns.json` | `PaneTabs` | 新增 | `activation`、`content` | 首批 2 个：`activation` 默认 `PaneTabActivation.Automatic`（`Manual` 仅确认提交）；`content` 自定义标签插槽 |
| `patterns.json` | `PaneListItem` | 新增 | `contentDescription`、`enabled`、`leading`、`trailing` | 全量 4 键（`Collections.kt:72` 扩展重载）：`contentDescription: String? = null`（非 null 时覆盖行名称，否则由 `label` 提供可读名）、`enabled: Boolean = true`、`leading: (@Composable () -> Unit)? = null`（内部 `clearAndSetSemantics` 清除子语义避免头像/图标文案污染行名称）、`trailing: (@Composable RowScope.() -> Unit)? = null`（位于行选择目标之外，内部按钮保留自身角色与标签）。`description: String? = null` 是 `605d784` 已有的参数说明键，不计入新增；旧重载保留在 `Collections.kt:58` |
| `patterns.json` | `PaneTabs` | 修改既有键 | `onSelect` | 补明「点击当前项仍可重选，Home 或 End 停在原项不重复提交」 |
| `controls.json` | `PaneButton` | 新增 | `interactionSource` | 外部可传 `MutableInteractionSource`；显式 `interactionSource` 重载无默认值，旧 5 参重载内部 `remember` 自建 |
| `controls.json` | `PaneButton` | 新增 | `label`、`selected`、`minHeight`、`minWidth`、`contentPadding`、`shape`、`content` | 插槽重载 7 键：`label`（写入 `contentDescription`）、`selected`（写入 `selected` 语义）必填无默认；`style` 默认 `PaneButtonStyle.Quiet`（旧 text 重载为 `Primary`）；`minHeight = LocalPaneMetrics.current.controlHeight`、`minWidth = 36.dp`、`contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)`、`shape = RoundedCornerShape(LocalPaneMetrics.current.radius)` |
| `controls.json` | `PaneTextField` | 新增 | `error`、`shape` | 默认均为 `null`（不改变旧外观）；非 null `error` 画错误边框并写入 Compose `Error` 语义，非空白可见提示由 `PaneFormField` 承载 |
| `controls.json` | `PaneCheckbox`、`PaneSwitch` | 新增 | `interactionSource`（各 1） | 默认 `remember { MutableInteractionSource() }`，可外部传入共享悬停/按压态 |
| `display.json` | `PaneChip` | 新增 | `interactionSource` | 主体选择交互源；移除按钮仍独立持有自己的交互源避免删除触发选中 |
| `inputs.json` | `PaneSearchField` | 新增 | `label`、`pill`、`iconClear`、`leadingIcon`、`trailing` | 5 键：`label` 默认等于 `placeholder`（`"搜索"`）；`pill = false`；`iconClear = false`；`leadingIcon = pill`；`trailing = {}`（同时保留旧尾 lambda 位置重载，`searchLegacyTrailingLambda:1` 实测） |
| `navigation.json` | `PaneEmpty` | 新增 | `variant` | 默认 `PaneEmptyStyle.Card`（保留边框卡片）；`Plain` 去边框；`Inline` 紧凑行内左对齐。`PaneEmptyStyle` 枚举源码在 `Navigation.kt` 已核对 |

同步面：

- `docs/ui.md` 已同步 `PaneListItem`（`Collections.kt:72` 重载、`enabled`/`leading`/`trailing`/`contentDescription` 默认值与 `trailing` 的 `RowScope` 类型）、`PaneButton`（含插槽与显式源重载）、`PaneTextField`/`PaneTextArea`（`error`/`shape` 与 Web ARIA 现状）、`PaneSearchField`（`state` 参数序列与 `pill`/`iconClear`/`leadingIcon`/`trailing` 及旧尾 lambda 兼容）、`PaneCheckbox`/`PaneSwitch`/`PaneChip`（`interactionSource`）、`PaneTabs`/`PaneRadioGroup`（`activation`/`Manual` 语义）、`PaneListItem`（前后插槽/副标题/行尾隔离）、`PaneEmpty`（`variant` 三态）。所有默认值说明已逐项与 Kotlin 源码核对一致。
- `tests/consumer/README.md` 已补充新增 11 组独立 fixture（10 组 `.kt`+`.mjs` 加 `Tabs.kt` 配 `tests/reuse-tabs.mjs`）的覆盖点与复现命令，并记录 `MediaGallery` 预存嵌套按钮与 `website-audit-*` 时序要求。
- `docs/replication/README.md`、`04-matrix.md`、`06-tickets.md` 头部导航链接统一指向 `reuse.md`（组件复用治理记录 G0–G9）、`reuse-components.tsv`（184 个公共入口）与 `reuse.tsv`（G0–G9 工单）。

## 5. 独立空白消费工程（L3）：25 组全 PASS

### 5.1 隔离原则与归属

- 每个工程均由当前源码 CLI（`target/debug/ktpane new <目录>`）生成空白模板，只把 `tests/consumer/<Name>.kt`（或对应样例）作为 `webApp/src` 入口放入，仅依赖公开 `ktpane-ui`/`ktpane-sdk` API 编译 `web`（`CARGO_NET_OFFLINE=true target/debug/ktpane --project <目录> web`），在 `127.0.0.1` 静态服务下由 Playwright 驱动浏览器交互并读取独立证据（DOM 属性、ARIA 树、像素 RGB、真实剪贴板回读、AbortSignal、事件计数）。
- 全程无工作台私有文件、无未导出内部类型、无无关权限。**所有结论均含至少两组数据或提供方/受控拒收反例**（如受控拒收再恢复、禁用后恢复、双来源头像提供方、自定义 recent/tones、多语言与亮暗主题、宽窄视口与减少动效）。
- 合计 **25 组独立消费工程全部 PASS（L3）**，严格按相对 `HEAD` 的文件新增状态归属：**11 组本次新增 fixture**（`ChartsUse, ClipboardUse, ComposerEdit, Groups, HoverHints, InputsText, Interaction, MediaScroll, MenusAnchors, OverlaysFocus` 共 10 组新 `.kt` + 对应 `.mjs`，以及新增 `Tabs.kt` 配 `tests/reuse-tabs.mjs`）+ **14 组预存 fixture**（`HEAD` 已有的 `App, Avatars, Channels, Clips, Content, Gallery, IconMenu, IconToggle, Links, Media, PickerPublic, Reading, Tags, Toggle` 共 14 个 `.kt`，其中 `App` 用 `check.mjs` 驱动）。这 14 个预存 `.kt` 本轮均未修改（`PickerPublic.kt` 虽在更早未提交快照中出现，但在 `605d784` 已被跟踪）。批次归属：`batch3` 名单的 23 组 = 10 组新增 fixture（不含 `Tabs`）+ 13 组预存 fixture（不含 `Reading`）；再补上单独运行的 `Reading.kt`（预存）与 `Tabs.kt`（新增），正好 23 + 2 = 25 组。

| 序号 | fixture | 归属 | 驱动脚本 | 关键实测 PASS 证据（摘自日志原文） |
| ---: | --- | --- | --- | --- |
| 1 | `ChartsUse` | 新增 | `charts-use.mjs` | 13 段全量（`line,uncontrolled,bar,donut,scatter,bubble,heatmap,live,area,precision,meter,currency,cases`）PASS；48 项布尔全 1 且 `mainPageErrorsZero:1`；8 个 `requireGuardCasesThrownOnIsolatedPages` 在独立隔离页按预期抛错（主页零异常） |
| 2 | `ClipboardUse` | 新增 | `clipboard-use.mjs` | 13 项全过：`denyFailureResetByCodeChangeMs:376`、其余布尔全 1，0 IPC、0 `permissions.query` |
| 3 | `ComposerEdit` | 新增 | `composer-edit.mjs` | 16 项全 1（含 `composerDomCompositionGuard:1`、`cdpPreeditSeen:1`、`composerCdpPreeditNoSubmit:1`、`commandWrapAndPageStep:1`） |
| 4 | `Groups` | 新增 | `groups.mjs` | 11 项全 1：`gateRefusalAndKey, autoVsManual, radioAndDuplicateKeys, multiToggleGroup, buttonGroup, stepsBoundaries, menusEmptyDisabled, dynamicReorderRemove, rtlTabs, choiceCardsAxes, imeCompositionGuard` |
| 5 | `HoverHints` | 新增 | `hover-hints.mjs` | 12 项全 1（名单见 3.3） |
| 6 | `InputsText` | 新增 | `inputs-text.mjs` | 全过：`otpFocusGeometryStable:1, otpLeadingZeroAndComplete:1, otpFilterAndThreshold:1, otpCompositionGuard:1, textFieldPasteObserved:"粘贴词", formFieldHelperErrorSwap:1, autoTextAreaEnterNewline:1, searchEnterTrimEscLayering:1, searchCompositionGuards:1, searchPreeditEscOuterDelta:0, searchPillIconClear:1, searchTrailingSlot:1, searchLegacyTrailingLambda:1, comboboxFilterAndOriginalIndex:1, comboboxReopenAndFocusReturn:1, shareClipboardGranted:1, shareInviteValidation:1, shareInviteFlowAndFailureRecovery:1, shareClipboardDeniedNoIpc:1`；`textFieldErrorWebSemantics` 如实记录字符串值（见 6.3） |
| 7 | `Interaction` | 新增 | `interaction.mjs` | 13 项全 1：`hoverIsolated, focusIsolated, externalSourcesSeparate, pressCancelAndKeys, inFlightDisableUnmount, disabledBlocksBoth, busyReasonReadable, busyReadableAndRecover, listItemTrailingIsolated, reorderRemoveUnderPress, geometry_light, geometry_dark, reducedMotion`；前置打印 `BUSY DOM`（`role:"button", text:"同步中", disabled:"true"` 及两个 `role:"progressbar"` 带 `aria-label`/`disabled:"true"`） |
| 8 | `MediaScroll` | 新增 | `media-scroll.mjs` | 滚动锚点 6 项（`anchorPrependYDelta:0`、`anchorRemovedKeyNeighbourFallback:"行17"`、`anchorPageSwitchKey:"新00"` 等全 1）+ Carousel 13 项 + `resourceImage*` 6 项（`resourceImageRaceFinalBlue:"32,72,224"` 等）+ `imageViewer*` 5 项 + 头像/分组 7 项（`switchAvatarGreenPlaceholderRGB:"51,170,85"`、`resourceAvatarIdentitySwitchNoBleed:1` 等）全部 1 |
| 9 | `MenusAnchors` | 新增 | `menus-anchors.mjs` | 全过：`menuLongBoundariesAndFocus:1, menuDisabledAndSingle:1, menubarNavigationAndIndices:1, selectNavigationAndRestore:1, contextMenuKeyboardAndPointer:1, rtlHorizontalLogic:1`；锚点 6 组各 4 分：`anchors_desktop-ltr, anchors_narrow-ltr, anchors_short-ltr, anchors_dpr2-200pct-layout, anchors_desktop-rtl, anchors_narrow-rtl` 全为 4；`removedAnchorNoResidue:2` |
| 10 | `OverlaysFocus` | 新增 | `overlays-focus.mjs` | `returnFocusForeignBaseline:1, nestedEscLayering:1, doubleEscLatch:1, olderCloseKeepsNewerFocus:1, exitGuardAndHotZoneClean:1, reopenDuringExit:1, menuFocusReturnRules:1, selectFocusAndOutsideClick:1, removedTriggerSafe:1, drawerDismissRules:1, sheetDismissRules:1, reducedMotionCloseMs:132, reducedMotionImmediateUnmount:1`；`selectOutsideClickThroughFirstClick:0` 为脚本允许的两种策略值之一（配合硬断言 `underClicks == ucBeforeOut + 1` 与关闭后 `ArrowUp` 不重开，非失败，见 3.4/6.4） |
| 11 | `Tabs` | 新增 | `tests/reuse-tabs.mjs` | `reuse-tabs-frozen.log`：`PASS consumer 1280, PASS feed 1280, PASS chat 1280, PASS feed 380, PASS chat 380`（5/5）；独立工程 1280 精确核对 17 次回调及反例 |
| 12 | `PickerPublic` | 预存（`605d784` 已跟踪） | `picker-public.mjs` | `ok:true, passed:6, errors:[], external:[]`：`index-state {items:3944, groups:9, baseItems:1931, familyHits:30}`；`panel {customTones:6, controlledRecent:"🚀,🎉,👍", tonedGlyph:"👩🏽‍💻"}`；`popup-button {continuous:"🎉🎉", layeredEscape:true, returnFocusA:1, returnFocusOnSelect:1}`；`sphere {multiMatchTotal:35, distinctStepPicks:["💝","💟"], zeroMatchEnterIgnored:true, standalonePick:"🚀"}`；`reactions {defaultFive:true, pixelHighlight:true, onMoreSelect:"🚀", narrowDarkReducedMotion:true}`；`legacy-family {legacySelects:["🌙","🔔"], familySequenceLength:8}` |
| 13 | `Tags` | 预存 | `tags.mjs` | 批量粘贴去重 `Saved 1 / requests 2`、移除与禁用态语义核对通过 |
| 14 | `IconMenu` | 预存 | `icon-menu.mjs` | 菜单记录 `History 2 0 0 text1`：方向键跳过禁用项、禁用项点击保持打开、全禁用不展开 |
| 15 | `IconToggle` | 预存 | `icon-toggle.mjs` | 受控请求/拒绝再试计数 `requests` 3 与禁用拦截通过 |
| 16 | `Toggle` | 预存 | `toggle.mjs` | 开关切换与拒绝再试计数 `requests` 3 通过 |
| 17 | `Links` | 预存 | `links.mjs` | 5 个宽度、2 个链接提供方、1 次取消与 1 次回退核对通过 |
| 18 | `Avatars` | 预存 | `avatars.mjs` | `errors:[], unexpected:[]`；east 像素 RGB `[226,59,77]`、west `[8,111,215]`、圆外 `[255,255,255]`；损坏/拒绝回退确定性身份渐变；撤销权限与隐藏慢请求真实 `AbortSignal` 取消 `cancelled:["west.invalid","east.invalid"]`；提及行收起宽度 102→42 |
| 19 | `App` | 预存 | `check.mjs` | `{"region":"范围 18→16","refs":"关联 bins/42@0, labs/42@12","files":"附件 B/标签.pdf 正常, A/标签.pdf 失败","failures":[]}`（另含选区替换样本 `@样品 👩🏽‍💻 @样品 甲乙`） |
| 20 | `Channels` | 预存 | `channels.mjs` | 通道订阅/退订生命周期 `{active:0, started:200, closed:200}` |
| 21 | `Content` | 预存 | `content.mjs` | `{emoji:true, links:7, parent:0, external:[], errors:[]}` |
| 22 | `Gallery` | 预存 | `gallery.mjs`（本轮修选择器假设，见 9.4） | `errors:[], unexpected:[], leases:36, pending:{started:3, cancelled:3}`；3 个叶子重试按钮、双图排列、指示点拖拽、缩放边界、窄窗尺寸全过 |
| 23 | `Media` | 预存 | `media.mjs` | `{video:20, urls:0, swaps:20}`（真实 Chrome H.264 解码与 20 次换源 Blob URL 归零） |
| 24 | `Clips` | 预存 | `clips.mjs` | `{players:10, urls:0, errors:[]}`（多播放器离屏暂停、拒播恢复与对象 URL 回收） |
| 25 | `Reading` | 预存 | 工程内自带判据 | 921dp 以上宽度下前插、异步增高、12 次重排、原锚点删除回退和空列表检查全部 PASS（退出码 0 / 自带断言无错误） |

### 5.2 早期 `BUILD_FAIL` 与 fixture/脚本迭代说明（与产品运行时缺陷分开）

部分 fixture 在首轮编写时有 Kotlin 编译或脚本前提错误，均通过日志区分（不把 `BUILD_FAIL` 算成产品缺陷，也不把修完 fixture 后的通过冒充「首轮一次通过」）：

- **fixture 编译错误**：例如 `MenusAnchors` 初版在库外把 `GroupFocusScope` 当 `CoroutineScope` 直接调 `scope.launch`（编译器报 receiver 类型不符，与库内④那次中间错误同类），以及部分 fixture 漏写 `Alignment`、`TextFieldState` 等 import 或按猜测签名传参。逐一按真实公开签名修正 import/参数后编译通过并 PASS。
- **fixture 驱动脚本前提错误**：`picker-public.mjs` 初版在切到独立球面后用单次 `getByRole` 计数判断，未等异步重排完成导致 `batch3-run1` FAIL；改为 `waitRoleCount` 条件轮询后在 `batch-fix1-run1.log` 与后续合批复跑中稳定 PASS（`Gallery` 与 `PickerPublic` 合批复跑均 PASS）。同理 `hover-hints.mjs` 的 `05:57:09Z` 悬停时长校准与 `overlays-focus` 的关闭耗时采样窗口校准均单独记录，不改变库断言目标。

## 6. 测试时序、定位与 Web ARIA 序列化契约

### 6.1 可观测性与时钟契约（实测依据）

1. **ARIA 镜像几何同步周期约 455ms**：Compose Web 的无障碍镜像节点是绝对定位 `DIV`，其文本/角色更新与几何（`getBoundingClientRect`/`boundingBox`）同步不在同一个合成帧内完成，实测几何稳定滞后可达 **~455ms**。连续 3 个 `requestAnimationFrame`（~50–70ms）读到的可能是**同一个陈旧矩形**。
   - 正确做法：要求 `ktpanePreviewHeight` 与按钮 `boundingBox` 的 `(x,y,width,height)` 组合在**墙钟窗口 ≥500ms（官网图表 `steadyBox`）或 ≥550ms（工作台 `取消`）**内保持不变才点击。窗口必须超过 455ms 镜像同步周期。
2. **embed 根容器 `Alignment.Center` 垂直重居中**：`website/wasm/WebsiteShowcase.kt:126-131` 的内容外层是 `Box(..., contentAlignment = Alignment.Center)`。内容高度变化（如表格展开/收起）时，即使按钮在文档流里的相对位置不变，整块内容会在视口内**重新垂直居中**，按钮的视口 `y` 坐标随之移动；镜像 `DIV` 坐标滞后就会用旧坐标点空。
3. **`ktpanePreviewHeight` 与 `ktpane-content-resize` 唯一写入源**：全局搜索 `website/runtime/templates/kotlin/tests` 确认，写入与事件派发**只**在 `website/wasm/WebsiteShowcase.kt:74-82` 的 `reportHeight`：

   ```kotlin
   private fun reportHeight(height: Double): Unit = js("""
       {
           const next = Math.ceil(height);
           if (window.ktpanePreviewHeight !== next) {
               window.ktpanePreviewHeight = next;
               window.dispatchEvent(new Event("ktpane-content-resize"));
           }
       }
   """)
   ```

   唯一调用点是 `:129-130` 根 `Box` 的 `Modifier.onSizeChanged { reportHeight((it.height / density + padding.value * 2).toDouble()) }`。
   - 推论一：`ktpanePreviewHeight` 是 `Math.ceil` 后的整数，且**只有整数高度变化才发事件**——不能假设每帧都发事件，也不能假设小数进度都会触发。
   - 推论二：`onSizeChanged` 发生在布局阶段，**异步于鼠标点击事件**；点击后立即读高度仍是旧值。
   - 推论三：写入 `ktpanePreviewHeight` 与 `dispatchEvent` 在同一段同步 JS 内紧邻执行，**不存在绕过事件直接改 `window.ktpanePreviewHeight` 的第二写入者**（本结论在排查收起 `heights.length===1` 时起到排除假设的作用）。
4. **坐标点击而非 DOM `.click()`**：所有交互测试用 `tab.mouse.click(cx, cy, {delay:55..65})` 在真实坐标按下/抬起（更接近用户输入链路并触发指针悬停/按压态），因此在点击前必须保证矩形坐标新鲜（见 6.1.1）；纯无障碍树断言才用 `ariaSnapshot()`/`getByRole()` 定位。
5. **其它已验证的采集契约**：
   - **条件轮询而非单次读取**：列表/候选/焦点变化用 `waitRoleCount` 或 `expect(text, present)` 轮询（如 `input` 24×70ms、`input` 27×68ms），不依赖固定 `sleep` 后单次采样；轮询超时必须抛出带现场树的错误。
   - **FIFO 事件冲刷与字符边界正则**：验证「零回调/零请求」这类负向断言时，先冲刷事件队列（`dispatch` 往返 + 双 rAF）并给正例证明监听器活着（如 `barPickerDisabledZeroCallbacksPositiveFlush`），正则匹配字符时用边界避免把前缀相同的标签误命中。
   - **相邻 `PaneText` 语义合并**：Compose 对相邻无交互分隔的 `PaneText` 会合并进父语义节点的文本（如 `已选 🌈 · 彩虹` 出现在行文本中，不一定是单个独立按钮名），选择器写 `button(/彩虹/)` 或文本片段 `expect("已选 🌈 · 彩虹")` 而不是要求精确全等按钮名。
   - **CDP 会话清理**：每个脚本在 `finally` 中对自己 `newCDPSession` 创建的会话做一次 `cdp.detach()`（重复 `detach` 会抛错；不 detach 会残留 `Page.screencast` 订阅影响后续帧率与内存）。
   - **IME 注入区分**：CDP `Input.imeSetComposition` 产生组词预编辑（`isComposing=true`，不发 `input` 最终提交），`Input.insertText` 模拟 IME 提交确认文本（结束预编辑并插入一次）；二者配合才能验证「组词期 Enter 不发送、提交确认只入一次」。

### 6.2 Web DOM / ARIA 映射实测表

Compose Multiplatform Web 通过隐藏 DOM 镜像表达语义，**Compose `SemanticsProperties` 的键与最终 HTML ARIA 属性不是一一对应**。本轮全部以 DOM `getAttribute`/`outerHTML` 实测为准：

| 语义概念 | Web DOM 实际输出（实测） | 证据与边界 |
| --- | --- | --- |
| 选中（Tabs / Carousel 指示器等部分组件） | `aria-selected="true"` | Carousel 指示器实测 `carouselIndicatorSelectedAttr:"aria-selected"` 且 `carouselIndicatorClickAndAriaChecked:1`；部分组件（如 `role="tab"`）也带 `aria-selected` |
| 选中（Radio / Switch / Checkbox） | `aria-checked="true/false"` 或原生 `checked` | `input`、`groups` 实测 `'switch "暂停图形" [checked]'`、`checkbox "斜体" [checked]` |
| 禁用 | `aria-disabled="true"` 或原生 `disabled="true"` | `BUSY DOM` 实测 `disabled="true"`（`role:"button"` 与 `role:"progressbar"` 均输出 `disabled`）；普通禁用控件见 `aria-disabled` |
| 忙碌与原因 | 可读文本（如 `同步中`）写入 DOM 文本；部分忙碌按钮同时映射为 `role="progressbar"` 带 `aria-label` | `interaction` 打印 `BUSY DOM` 三项原文；文案层原因可读，进度语义角色由组件实现决定 |
| **错误（Compose `Error` 语义）** | **不序列化为 `aria-invalid` 或 `aria-errormessage`**；输入框错误态自身不另画可见文字提示（非 null 画红边框，非空白写 `Error` 语义） | `inputs-text-InputsText.log` 实测 `"textFieldErrorWebSemantics"` 的字符串值为（已直接从日志核对原文）：`{"ariaInvalidBefore":null,"ariaInvalidDuring":null,"ariaInvalidAfter":null,"hasAriaInvalidAttrDuring":false,"hasAriaErrormessage":false,"visibleErrorText":false}`。可见错误提示由 `PaneFormField` 承载（`formFieldHelperErrorSwap:1` 通过）。测试**没有**把缺 `aria-invalid` 当通过 `aria-invalid` 断言，而是断言实际 DOM 状态并披露映射限制 |
| `stateDescription` | **不序列化进 Web DOM** | 因此不写「验证 `stateDescription`」这类结论；改用可观测角色、`aria-selected`/`aria-checked`/`disabled` 与可见文本验证 |
| 画布图表 / 滑杆类读数 | `role="slider"`，带 `aria-label`、`aria-valuemin`、`aria-valuemax`、`aria-valuenow`、`aria-valuetext`（如 `"#2 · 10"`）；单项数据时省略 min/max range | `charts-use.mjs` 实测 HTML：`<div aria-label="禁用柱" aria-disabled="true" role="slider" aria-valuemin="0.0" aria-valuemax="2.0" aria-valuenow="1.0" aria-valuetext="#2 · 10" ...>`；`indexProgressSemanticsOmitsRangeForSingleItemAndKeepsForMulti:1` |

### 6.3 受控、回调与确认语义差异表（防止跨组件一刀切）

| 组件 / 能力 | 实测确认的回调与内部状态契约 | 关键反例（已测） |
| --- | --- | --- |
| `PaneTabs` / `ChoiceRow`（`activation`） | 默认 `Automatic`：方向键移动焦点到不同项即触发一次选择；`Manual`：方向键只移焦不提交，`Enter`/`Space` 才提交。**点击当前已选标签仍会重选（触发 `onSelect` 并可回顶滚动），但键盘 `Home`/`End` 停在原项时不重复提交 `onSelect`** | `reuse-tabs.mjs` 独立工程精确核对 17 次回调与反例；`groups.mjs` `autoVsManual:1` |
| 图表 `selected`（`PaneLineChart`、`PaneDonutChart` 等） | 受控 `selected != null` 时组件**不修改内部 `internal` 选中**，只回调 `onSelect`；非受控按数据内容结构键决定是否保留内部选中（结构未变的重组保留，内容真变才重置）。图例过滤改变占比但不改回调的原始数据索引；散点缺失 `y` 的数据行在表格保留且选中传原始索引 | `chartControlledRejectAndAcceptRecovery`、`chartUncontrolledRememberPointsStructuralKeyKeepsSelection`、`chartUncontrolledChangedContentResetsInternalSelection`、`donutFilterVisibleShareOriginalIndexAndTableFilter` 全 1 |
| `Carousel` / 图片查看器 | 非循环边界不回调不绕回；受控拒收（父组件不改传入 `page`）时页码回弹到受控值且每次有效用户动作各发一次请求；单项禁用翻页且不发请求；缩页数后索引夹紧 | `carouselControlledRejectSnapBack:1`、`carouselNonLoopFirstBoundaryNoWrap:1`、`carouselSinglePageDisabled:1`、`imageViewerFirstPageBoundaryNoCallback:1`、`imageViewerOutOfRangeDismissOnce:1`（关闭回调仅一次） |
| 菜单 / `PaneSelect` 与 `PaneCommand` | 方向键只移焦点，`Enter`/`Space` 才选中；菜单选中后关闭并归还焦点，`Tab` 关闭不归还触发器焦点，`Esc` 关闭归还；`PaneSelect` 外部点击 `close(restore=false)` 后焦点留在触发器，`ArrowUp` 不重开；首次外部点击是否被遮罩消费关闭属于两种允许策略之一（见 `overlays-focus`），硬断言保证底层按钮最终收到且仅收到补点那一次点击 | `menuFocusReturnRules:1`、`selectFocusAndOutsideClick:1`、`commandEmptyEnterEscLayering:1`、`selectOutsideClickThroughFirstClick` 硬断言 |
| 弹层关闭（Dialog/Drawer/Sheet/嵌套菜单） | `rememberModalDismiss` 保证每个 `open` 周期关闭回调**仅一次**；`doubleEscLatch` 吞掉退出窗口内的重复 Esc；内层先消费 Esc 外层不关闭（组词期 Esc 也不触发关闭） | `doubleEscLatch:1`、`nestedEscLayering:1`、`drawerDismissRules:1`、`sheetDismissRules:1` |

## 7. 剪贴板与示例复制契约（G8-01，L3）

- **统一适配层**：`PaneCodeBlock` 与官网 `ExamplePage` 统一走浏览器剪贴板写入适配 `writePaneClipboard`，保留 SDK/宿主结果语义（成功/失败以 `done`/返回布尔判定），**不绕过浏览器权限模型、不调宿主 IPC**。全程实测 **0 宿主 IPC、0 `permissions.query`**（避免预先探测权限触发权限弹窗或改变浏览器权限状态）。
- **`PaneCodeBlock` 契约（`tests/consumer/clipboard-use.mjs` 13 项全过）**：
  - 初始标签与自定义标签各自正确；空代码或 `enabled=false` 时复制按钮禁用且 **0 次剪贴板写入**（`codeBlockInitialLabelsAndDisabledEmpty:1`、`codeBlockDisabledEmptyNoWrite:1`）。
  - 真实授权上下文点击后 `navigator.clipboard.readText()` **逐字节回读等于代码原文**（`codeBlockCopyRealClipboardInstanceA:1`）。
  - 多实例与重叠点击提示互不串（`codeBlockCustomLabelsAndOverlap:1`）。
  - 成功后约 **2500ms** 自动复位为原按钮标签（`codeBlockSuccessAutoReset2500ms:1`）。
  - `remember(code)`：代码内容变化**立即**清空成功/失败提示，不等定时器——失败提示在代码变更后实测 **376ms** 即被清除（`codeBlockRememberCodeResetOnChange:1`、`denyFailureResetByCodeChangeMs:376`）。
  - 权限拒绝路径：显示失败提示、**不显示假成功**、源码文本保留可选中供用户手动复制（`denyFailureNoticeAndCodeRetained:1`、`denyCustomFailedLabelCoexist:1`）；失败提示同样约 2500ms 自动复位（`denyFailureAutoReset2500ms:1`）。
  - 直接调用适配函数：成功返回 true（`writePaneClipboardDirectSuccess:1`）；权限拒绝 `done=false` 且 **0 IPC**（`denyDirectDoneFalseAndZeroIpc:1`）；`writeText` 同步抛异常也被捕获并返回 `done=false`、**0 IPC**（`syncThrowCaughtDoneFalseZeroIpc:1`）。
- **官网 `ExamplePage` 契约（`tests/example-copy-clipboard.mjs` 对 `new-showcase` 模板 PASS 7 项）**：
  - 恒复制该项完整示例 `sample.full`（实测剪贴板精确回读 **1895 字节**，`grantedClipboardExactFullBytes:1895`），与「显示导入」展开开关无关；英文界面标签与精确内容一致（`englishLabelsAndExactPayload:1`）。
  - 切换示例项（`key(item)` 重建）**立即**复位 `copied` 与导入展开状态（`itemSwitchImmediateReset:1`）。
  - 成功提示存活于 2.5s 窗口内：约 2.2s 时检查仍未提前复位（`successResetRemainingMs:2201`）。
  - 权限拒绝时显示英文手动复制失败提示、按钮文字保持「复制代码」、源码保持可选（`denyEnglishFailureText:1`）；异步拒绝与同步抛错的失败提示存活时间分别实测 **2415ms**、**2428ms**（约 2.5s 后复位，`rejectFailLifetimeMs:2415`、`syncThrowFailLifetimeMs:2428`）。
- **未测边界**：原生 macOS WKWebView 沙盒内的剪贴板权限弹窗与系统菜单粘贴板行为未单独测试（原生 L4 验证的是发送/重开与系统拼音）。

## 8. 图表、热力图、实时图、Precision 与货币组词契约（G7-01～G7-04，L3）

### 8.1 图表外壳与状态（`ChartsUse` 13 段全量 48 项布尔全 1）

- **外壳复用与高度稳定**：`Chart` 与 `PlotContent` 共用标题、读数、图例、数据表切换、加载/错误/空态外壳。`LineChart` 加载中保留选中项（`lineLoadingMessageAndSelectionSurvival`）、错误态自定义/空白/默认中英文文案回退正确（`lineErrorCustomBlankDefaultAndEnglish`）、NaN/`Infinity`/空集/全缺失给中英文提示且恢复后正常（`lineNonFiniteEmptyAllMissingBilingualAndRecovery`）。表格行点击选中并映射回原始数据索引（`chartFormatDatasetTableRowClickAndEnglishLabels`）。窄面板 `tableOnly` 直接渲染表格行、无画布与切换钮（`chartTableOnlyNarrowFallbackRowsWithoutCanvasOrToggle`）。
- **环形/饼图/散点/气泡/实时图**：
  - `donutRingPointerHitAngleGeometry`：环形图按圆环半径区间与角度几何命中扇区，不是外接矩形命中；`donutAllHiddenMessageAndAutoSelectOnRecheck`（图例全部隐藏给提示、重新勾选自动选中）、`donutExtremeZeroNegativeMessagesBilingual`（合计为零/含负数中英文提示）。
  - `scatterTableKeepsMissingYRowAndSelectsOriginalIndex`、`scatterPointClickHoverAndKeyboardNullYContract`（缺失 `y` 点在悬停/键盘/表格下的空值契约一致）、`bubbleSizeReadoutNegativeValidationAndI18n`（尺寸读数与负值校验中英文）。
  - `livePausedFreezesWindowAndLabelTracksOffsetIndices`：实时折线暂停时窗口与读数冻结，恢复后滚动窗口标签跟踪 `offset` 原始数据下标。
  - 默认标题随语言切换（`chartDefaultKindTitleFollowsLanguage`），数值舍入/百分比/占比仅合并同义规则；`PaneMoney` 用 `BigDecimal`/最小单位精确解析、格式化与换算并 `require` 拒绝非法输入（`paneMoneyParseFormatConvertExactAndRequire`），不走二进制浮点漂移。

### 8.2 线性 vs 二维空间导航与 `require` 反例

- **线性索引规则**：折线、柱状、分组柱共用线性步进与首末夹紧，到边界不再产生越界回调（`chartLinePointerKeyboardLinearStepsAndBoundaryCallbacks`、`barGroupedSlotsLabelsTableAndKeyboard`）。
- **二维热力图空间规则（G7-02 反例重点）**：纵移步长是行宽的非线性原始索引（`heatmapSpatialKeyboardStepsNonLinearIndices`），**不会退化成 `+1` 线性移动**；纵向移动跳过未采集洞格、到网格边界不首尾绕回（`heatmapHoleSkippingVerticalAndNoWrapAtBoundary`）；点击洞格经事件冲刷证明零回调（`heatmapHolePointerClickNoCallbackProvenByFlush`）；重复坐标给优雅提示不崩溃（`heatmapSelectionSurvivalAndDuplicateCoordinatesGracefulMessage`）。
- **Precision 组件**：`BarPicker`、`DayGrid`、`RangeMeter`、`XYPad` 复用 `PrecisionSurface` 索引进度语义；单项数据时省略 `aria-valuemin`/`aria-valuemax` 避免退化相等范围（`indexProgressSemanticsOmitsRangeForSingleItemAndKeepsForMulti`）。`DayGrid` 首尾空白格忽略且回调传原始天索引（`dayGridLeadingAndTrailingEmptyCellsIgnoredWithOriginalIndices`），方向键按周行空间移动并夹紧（`dayGridSpatialNudgeDirectionsAndBounds`）；`RangeMeter` 锁定/禁用与恢复（`rangeMeterDisabledAndReEnableRecovery`）。
- **8 个隔离页 `require` 参数防御全部按预期抛错**（主页 `mainPageErrorsZero:1`）：
  `bar-empty`、`bar-bad-sel`、`bar-bad-labels`、`day-bad-weekday`、`meter-bad-range`、`meter-bad-value`、`xy-bad-coord` 共 7 项均为 `"pageerror:Failed requirement."`；`live-bad-window` 为 `"pageerror:windowSize must be positive"`。反例在**各自独立的隔离页面**加载，避免某个参数故意触发页面 `pageerror` 后污染其余用例的主页零错误计数。

### 8.3 `PaneCurrencyInput` 组词与回调计数契约

官网 `CurrencyInput`/`Exchange` 交互（非法 `12.999` 显示「金额格式有误」、`0.08` 换算「最小单位 · 8」、交换方向 `USD 14.29` ↔ `CNY 700.00`）在 `website-audit-input.mjs` 两路全量通过。独立工程 `charts-use.mjs` 另对回调计数做了细粒度断言（全 1）：

| 场景 | 回调与显示行为 | 断言 |
| --- | --- | --- |
| 合法金额输入 | 解析为对应币种最小单位（如 `0.08` → `8` 分）并按币种格式化显示 | `currencyParseValidMinorAndFormatDisplay` |
| 非法文本（如 `'12.999'` 超出小数位） | 原文本 `'12.999'` 原样保留显示，不强行吞字符；仅在输入文本**变化**的那次发出一次 `null` 金额，不在每次重组/每键重复发 `null` | `currencyInvalidTextShownAndNullAmountEmitsOnlyOnChange` |
| 组词预编辑（`Input.imeSetComposition`） | 预编辑期间**即使当前字符串看似合法也抑制金额回调**；`Input.insertText` 提交确认后才发一次有效金额 | `currencyCdpPreeditSuppressesValidAmountUntilCommitOnce` |
| JPY（0 小数位）与组词期币种下拉 | JPY 小数位规则为 0；组词期间禁用币种下拉防止币种被切导致数字含义突变 | `currencyJpyDigitsZeroAndCurrencyDropdownDisabledDuringPreedit` |
| 非组词状态切换币种 | 更新输入标签并按新币种小数位重发换算后的金额 | `currencySwitchUpdatesLabelAndReemitsAmount` |

## 9. 6 个测试脚本改动：逐一前红后绿与根因区分

本轮共修改 **6 个测试脚本**。共同原则：**不放宽任何业务断言**；只修正脚本自身的错误前提（陈旧矩形坐标、错误的文本/分类选择器、单次提前采样、基线帧余量不足），并把每个脚本的问题与产品库缺陷明确分开。所有失败前态与通过后态均保留在本地日志中（`target/reuse/...` 下日志不入库，表中给出文件名便于本机核对；下文同时给出用仓库内正式入口复现的命令）。

### 9.1 `tests/workbench-motion.mjs`：审批「取消」按钮矩形 550ms 墙钟稳定窗（G3-01 / G8-03）

- **业务断言（未改）**：每次开/关配对中，screencast 帧 `blank`（空白/纯色帧数）必须为 0、`changed`（开闭差异像素）必须 > 15，且 `suggestions` 非减少动效的 `closing`（独立可辨的中间退出帧）不得缺失；结束后 `chat()` 状态必须全部复位。
- **原假设错误与根因**：`tap("取消")` 直接取一次 `boundingBox()` 就点击。审批卡片替换输入框时，按钮虽已出现在无障碍树中，但卡片 `animateContentSize` 仍在移动；ARIA 镜像矩形按自身节奏同步（约 455ms），连续 3 次 rAF（~70ms）可能读到同一个旧矩形。点击旧坐标导致未命中「取消」按钮，超时失败。
- **前红（run1）**：`approval/dark/no-preference/1` 失败——点击时的 `rect.y=742`，而 5s 超时检查时按钮真实 `rect.y=720`，日志输出带完整 `positions` 轨迹的超时错误。
- **脚本修正**：仅对 `name === "取消"` 增加 `positions` 轨迹采集，要求 `(x, y, height)` 在**墙钟 ≥550ms** 内完全不变才点击（最多 40×100ms，不满足则 `assert` 失败并输出 `positions`）。业务阈值 `blank/changed/closing` 一字未改。
- **后绿（run2）**：`EXIT_CODE=0 ELAPSED_S=326.8`；`motion.json` 共 **240 条**记录全过：`blank` 最大值 **0**、`changed` 最小值 **815**，`suggestions` 的 `no-preference` 20 组 `closing` 最小值 **5**；快切反向（`suggestions-reverse`）无重叠候选残留且焦点回输入框（`/m`、光标 2），`approval` 取消后无残留。

### 9.2 `tests/workbench-performance.mjs`：基线帧后 50ms 采样余量（G8-03）

- **业务断言（未改）**：脚本本身**没有延迟毫秒数阈值门控**（设计如此：性能分布作观测报告）。它的 PASS 条件是：输入前存在已绘制的基线帧、输入目标未被隐藏、每次输入后都有新帧与 `verify`/`cleanup` 断言通过、全程 `failures=0`。本轮不添加也不伪造延迟阈值门控。
- **原假设错误与根因**：脚本在基线帧刚写入采集缓冲后立即发输入；在高帧率/背压下，`Page.screencastFrame` 到达 Node 回调与页面实际产生输入之间最小只隔了 **2.1ms**，`scroll` 段首个采样点取不到「严格早于输入」的前置基线帧。
- **前红（run1）**：`scroll` 段报 `No pre-input baseline`（日志中实测最小基线帧时间戳与输入时间戳间距仅 **2.1ms**）。
- **脚本修正**：在拿到基线帧后增加 **50ms** 余量再发输入，确保输入时间戳之前已有充足基线帧落盘。未改任何采样长度、未删任何验证步骤。
- **后绿（run2）**：`RC=0 ELAPSED_S=160.4`，`performance` 各段 `failures=0`。环境：Chromium `156.0.8078.4`，viewport `1280×820`，每段 `samples=30`（原始 `performance.json`）：

| 阶段 | p50 (ms) | p95 (ms) | max (ms) | >100ms 次数 | focused 样本 | DOM listeners（前→后） | peak JS heap (MiB) | longTasks |
| --- | ---: | ---: | ---: | ---: | ---: | --- | ---: | --- |
| `tool` | 66.75 | 82.07 | 82.93 | 0 | 30 | 75 → 98 | 94.84 | n=0 |
| `candidate` | 104.31 | 115.77 | 144.81 | 23 | 30 | 88 → 87 | 90 | n=0 |
| `candidateSwitch` | 40.58 | 46.71 | 47.46 | 0 | 30 | 88 → 195 | 48.3 | n=0 |
| `scroll` | 64.49 | 178.52 | 195.17 | 4 | 30 | 74 → 142 | 142.06 | n=14，p50=79、p95=228、max=228ms |

  说明：`candidate` 段 `over100=23`、`scroll` 段 p95 178.52ms 与 14 个 longTask 是离线样本下真实观测到的延迟分布，**如实列出，未因脚本无阈值门控而宣称「性能无卡顿」**；`focused=30` 与 `failures=0` 证明 30 次样本均在目标聚焦且校验通过条件下采集。

### 9.3 `tests/consumer/picker-public.mjs`：独立球面切换后的条件轮询（G4-06）

- **原假设错误**：从表情面板切换到独立球面模式后，fixture 的列表重排是异步提交的；脚本用一次即时 `getByRole(...).count()` 判断新面板已就绪，在旧节点尚未卸载/新节点尚未挂载完成的窗口内误判数量。属于测试脚本读取时机假设错误，非库缺陷（修正前对应失败日志 `batch3-run1`）。
- **修正**：改为 `waitRoleCount(locator, expected)` 轮询直到数量满足或超时抛错；业务断言（球面步进多匹配 35 项、步进挑到不同项 `["💝","💟"]`、零匹配 Enter 忽略、独立选择 `🚀`）完全不变。
- **后绿**：`batch-fix1-run1.log` 中 `Gallery` + `PickerPublic` 合批 PASS，随后单独与全量复跑均 `ok:true, passed:6, errors:[], external:[]`。

### 9.4 `tests/consumer/gallery.mjs` 与 `MediaGallery` 预存嵌套按钮（G6-04）

- **预存问题（库侧，本轮不改语义）**：`PaneMediaGallery` 的失败卡片自身是 `Role.Button`，同时把内部「重新加载 · 第x张」`PaneIconButton` 的文案合并进描述，导致无障碍树出现**嵌套同名按钮**（`button "重新加载 · 第一张": - button "重新加载 · 第一张"`）。用严格 `getByRole('button', {name:...})` 查询会同时匹配外层与内层两个节点。
- **基线实证（证明非本轮引入）**：在未改库与未改 `gallery.mjs` 选择器的 `605d784` 基线源码上原样复跑，报同样的 `AssertionError [ERR_ASSERTION]: 6 !== 3`（找到 6 个匹配节点而非 3 个；基线复跑日志 `gallery-baseline-605d784.log`，基线复跑时间记录 `2026-12-24T07:54:09Z`）。
- **干净可重跑的 `605d784` 基线验证步骤（全部仓库相对路径，无任何个人路径）**：

  ```bash
  # 以下命令在仓库根执行，只写入 target/ 下全新目录，不改动仓库内已跟踪文件
  # 1. 生成全新空白工程（目标目录须尚不存在）
  target/debug/ktpane new target/gallery-baseline-proj

  # 2. 将工程内 ktpane-ui/src 替换为 605d784 的库源码
  mkdir -p target/gallery-baseline-605d784-tree
  git archive 605d784 kotlin/ktpane-ui/src | tar -x -C target/gallery-baseline-605d784-tree
  rm -rf target/gallery-baseline-proj/ktpane-ui/src
  cp -R target/gallery-baseline-605d784-tree/kotlin/ktpane-ui/src \
    target/gallery-baseline-proj/ktpane-ui/src

  # 3. 仅替换 webApp/src/App.kt 为 Gallery.kt（保留模板原 Main.kt；与 gallery.mjs 头注释一致）
  cp tests/consumer/Gallery.kt target/gallery-baseline-proj/webApp/src/App.kt

  # 4. 离线编译 web（产物输出在 <工程>/build/ktpane/web）
  CARGO_NET_OFFLINE=true target/debug/ktpane --project target/gallery-baseline-proj web

  # 5. 导出 605d784 原版 gallery.mjs 到 target/（不覆盖仓库 tests/consumer/gallery.mjs）
  git show 605d784:tests/consumer/gallery.mjs > target/gallery-baseline-605d784.mjs

  # 6. 另起一个终端在本地提供 build/ktpane/web（验证后 Ctrl-C 关闭该 http.server）：
  #    python3 -m http.server 58581 --bind 127.0.0.1 --directory target/gallery-baseline-proj/build/ktpane/web
  #    然后在能解析 playwright 的 Node 环境执行：
  WORKBENCH_OUT=target/gallery-baseline-out \
    node target/gallery-baseline-605d784.mjs http://127.0.0.1:58581/
  ```

  预期稳定复现：`AssertionError [ERR_ASSERTION]: Expected values to be strictly equal: 6 !== 3`（`code: 'ERR_ASSERTION', actual: 6, expected: 3`，栈帧指向导出脚本第 `198:10` 行 `assert.equal(await page.getByRole("button",{name:/重新加载/}).count(),3)`），错误快照里打印嵌套结构 `button "重新加载 · 第一张": - button "重新加载 · 第一张"`（第二、三张相同）。脚本用 `createRequire(import.meta.url)("playwright")` 加载 Playwright，因此放在 `target/` 下与放在 `tests/` 下加载方式一致；`WORKBENCH_OUT` 保证任何截图/日志输出也留在 `target/` 下。

- **脚本修正（不放宽重试断言）**：`gallery.mjs` 把重试按钮定位改为只选**叶子按钮**（`filter({hasNot: page.getByRole('button')})`，即不包含子按钮的那一层），仍然严格断言命中 **3 个**重试按钮并逐个触发重试验证失败/恢复逻辑（`6 !== 3` 中的「6」是嵌套造成的双倍节点数，「3」才是真实卡片数，因此叶子过滤后仍是精确 `=== 3` 断言）。
- **后绿**：`errors:[]`、`unexpected:[]`、`leases:36`、`pending:{started:3, cancelled:3}`。`MediaGallery` 的嵌套同名按钮语义结构作为**预存已知缺陷保留未改**，并同步写入 `reuse-components.tsv` 与 `tests/consumer/README.md`。

### 9.5 `tests/website-audit-input.mjs`：`EmojiPicker` 三处预存选择器失效（G4-06、G8-02）

- **原假设错误（`605d784` 预存脚本与后续示例文案演进脱节）**：经 `git cat-file blob 605d784:tests/website-audit-input.mjs` 核对，基线第 **298** 行逐字为：

  ```js
  await touch("tab","天气"); await enter("按名称搜索","彩虹"); await button(/彩虹/); await expect("已选 · 🌈 彩虹"); await shot();
  ```

  三处选择器/期望与当前示例文案不符（`Precision.kt:393` 与 `templates/showcase/webApp/src/PrecisionExamples.kt:102-109` 源码及当前 `Precision.kt` 对照核对）：① 分类 tab 旧值 `"天气"`，而示例中 `🌈`（彩虹）所在分类标签为 **`"动物与自然"`**；② 搜索输入框可访问名称（label/placeholder）旧值 `"按名称搜索"`，当前为 **`"搜索中文、英文或符号"`**；③ 选中后回显文本旧值 `"已选 · 🌈 彩虹"`（圆点在 emoji 前），当前组件实际输出为 **`"已选 🌈 · 彩虹"`**（emoji 在前、圆点分隔名称在后）。前两点导致根本进不了正确搜索状态（点不到 `天气` tab 或找不到 `按名称搜索` 输入框），第三点即使进入也会因文本顺序不符断言失败。
- **前红（修复前）**：批 1 跑官网 `input`（普通与 `320`+减少动效两路）时均只有 `EmojiPicker` 一项失败，其余 **40/41** 通过（报 `Missing target` / 超时等待 `"天气"` tab）。其它 40 项当时已全部通过，证明不是环境加载问题。
- **脚本修正（仅改第 298 行选择器与精确期望，不动断言机制）**：

  ```js
  await touch("tab","动物与自然"); await enter("搜索中文、英文或符号","彩虹"); await button(/彩虹/); await expect("已选 🌈 · 彩虹"); await shot();
  ```

- **后绿（实测）**：`only=EmojiPicker` 1/1 PASS；`input-full`（普通 `width:480, reduced:false`）**41/41** PASS（脚本内 `elapsedMs=130926`，批外层含启动墙钟 131.6s，`ok:true`）；`input-320-reduce-full`（`?auditWidth=320&motion=reduce`，返回 `width:320, reduced:true`）**41/41** PASS（脚本内 `elapsedMs=124729`，批外层含启动墙钟 125.4s，`ok:true`）。三路 `blockedCount:0`、无新增 `mainErrors`。

### 9.6 `tests/website-audit-charts.mjs`：几何误点、reduce 迟到采样与 headless 收起长任务（G7-01）

这是本轮最复杂的一处测试时序排查，分三个阶段，全部用直接证据推进，**终稿保留了全部业务断言原式**（`expanded > initial && e1.heights.length > 1`、`Math.abs(e2.h - initial) < 2 && e2.heights.length > 1`、`r1.h === expanded && r1.heights.length === 1`、`Math.abs(r2.h - initial) < 2 && r2.heights.length === 1`），并只删除了一个从未调用的辅助别名 `tableButton`。

#### 阶段 A：`Missing 数据表` 坐标误点 → `steadyBox`（修脚本，不改库）

- **前红**：批 1 `charts`（`site-batch1-summary.json` 记录耗时 205.5s，`ok:false`）在 Playwright 默认无头 Chromium 下有 **9 项**因点击 `数据表` 未展开而报 `Missing 数据表`（随后的 `charts-retry9` 只对这 9 个组件用 `?only=PaneLineChart,PaneBubbleChart,PaneWaterfallChart,PaneFunnelChart,PaneLiveLineChart,PaneCandlestickChart,PaneHexChart,PanePolarAreaChart,PanePlot` 重跑，确认原点击问题在 `steadyBox` 后全部消失）。
- **根因（6.1 已给源码定位）**：点按钮用 `mouse.click` 读 ARIA 镜像矩形，但镜像矩形同步滞后（~455ms）且 embed 外层 `Box` 为 `Alignment.Center`——展开后高度变化使内容垂直重居中，按钮 `y` 已移动，脚本用旧坐标点到了空白处；`expect("收起表格")` 因此超时。
- **修正**：新增 `steadyBox(name)`（要求 `ktpanePreviewHeight` 与按钮 `(x,y,width,height)` 组合连续 **≥500ms** 不变，最多 40×100ms，否则抛 `Table toggle did not settle`），再执行坐标点击。

#### 阶段 B：普通 `tableHeights` 采样误拼 → `transition`（修采样时序，断言原式保留）

- **前红**：`charts-retry9`（重跑上述 9 项）中 **7/9 通过**，仅 `PaneWaterfallChart` 与 `PaneLiveLineChart` 2 项报 `Reduced motion expanded in steps`；批 2 `charts-full`（全量 32 项，耗时 `234732ms`）中 **30/32 通过**，仅 `PaneLineChart` 与 `PaneAreaChart` 2 项报 `Reduced motion expanded in steps`。两处失败快照的 ARIA 树里都已出现 `button "收起表格"`（如 `PaneLineChart` 树中 `button "收起表格"`、`text: 6/14 153 次`）——证明**表格在界面上已经成功展开、按钮文案已切换**，失败纯粹发生在 reduce 展开后的高度变化数组长度断言上，不是展开功能失败。
- **根因**：旧脚本用固定 sleep 或短路 `&&` 分段采样 `ktpanePreviewHeight`，把点击前的旧值、点击后迟到的单值、或跨阶段残留值拼进 `changes` 数组。对于 `paneReduceMotion() == true` 的 `PlotTable`（`Charts.kt:212-222`：`if (paneReduceMotion()) { if (visible) Column(...) }`，直接增删 `Column` 无 `AnimatedVisibility`），高度应当**一次到位**：`heights.length === 1`。而 `paneReduceMotion()` 本身通过 `window.matchMedia('(prefers-reduced-motion: reduce)')` 的 `change` 事件异步写入 Compose `mutableStateOf`（`Motion.kt:35-44,54-66`），`emulateMedia` 后立刻点击存在偏好尚未写入的窗口；同时 `onSizeChanged → reportHeight` 也在点击事件之后若干帧才回调。
- **修正 `transition(name, doneWhen)`**：
  1. 先 `await steadyBox(name)` 与 `button(name)` 前稳定矩形；
  2. 点击前在页面里执行 `window.__watch = []; window.__watchLast = performance.now()`，并仅在未挂过时（`if (!window.__watchInstalled)`）挂一个持久 `ktpane-content-resize` 监听器（避免每次重复挂监听器导致同一事件被 push 多次——这也排除了监听器泄漏造成的伪多事件）；
  3. 点击后每 60ms 读 `{h: window.ktpanePreviewHeight, quiet: performance.now() - window.__watchLast}`，直到 `doneWhen(h)` 为真且 `quiet >= 200ms`（连续 200ms 无新高度事件）才读取快照。
- 修正后 **reduce 相关 4 项断言在所有后续轮次中 0 失败**（包括 `length === 1` 与精确终值相等）。

#### 阶段 C：普通收起 `length === 1` 的实证根因（不是放宽断言，而是定位环境帧阻塞）

在 `transition` 修好后，`PaneDonutChart` 的普通收起断言 `e2.heights.length > 1` 仍间歇失败：

- **失败现象**：`Math.abs(e2.h - initial) < 2` **成立**（`finalH = 460 === initial`，终态高度精确回到收起高度），但 `heights = [460]`（只有 1 次高度事件），抛 `Missing collapse transition`。`charts-full-after-transition.json` 全量 run1 曾 **32/32 PASS**（`elapsedMs=237566`，237.566s）；全量 run2（`charts-full-after-transition-r2.json`）为 **31/32** 仅 `PaneDonutChart` 报 `Missing collapse transition`（`elapsedMs=234248`，234.248s）；中间插桩全量轮（`charts-instrumented.json`）同样因收起过渡项失败（235.424s）；`DonutChart` 单独连跑约 50% 触发 `heights=[460]`。
- **排查排除假设**：
  - 已全局确认 `window.ktpanePreviewHeight` 唯一写入点是 `WebsiteShowcase.kt:78`，且下一行同步 `dispatchEvent`（`WebsiteShowcase.kt:74-82`），**不存在**绕过事件的第二写入者。因此失败轮轮询中先读到 `[548, quiet:218]`（高度停在 548 已 218ms 无新事件）再读到 `460`，只能说明**布局高度真的停在中间值后突然在下一渲染帧跳到 460**，不是观察者漏读了事件。
  - `PlotTable` 在 `Charts.kt:212-222` 的 `exit = shrinkVertically(tween(PaneMotion.Selection), shrinkTowards = Alignment.Top) + fadeOut(tween(110))` 与 `Motion.kt`（`PaneMotion.Selection = 155`、`Expand = 205`）经 `git cat-file` 与 `605d784` 对比**逐字节一致**——155ms 收起动画不是本轮库改动引入的。
- **三组浏览器启动模式 A/B（`DonutChart` 各 6 轮，`rAF` 同步测 `maxGap`）**：

| 启动配置 | 展开事件数 `e1len` | 收起事件数 `e2len` | 收起 `maxGap` (ms) | 结果 |
| --- | --- | --- | --- | --- |
| Playwright 默认无头 Chromium | 10–12 | `[10, 1, 2, 1, 1, 2]` | 167 / 183 | 4/6 轮 `length === 1` 失败 |
| Playwright 无头 Chromium + `--disable-gpu-vsync --disable-frame-rate-limit` | 35–60 | `[1, 1, 3, 52, 25, 6]` | 167–196 | 仍有 2/6 失败；第 6 轮 `heights=[603,601,599,596,593,460]` 显示前段以 2–3px/帧正常推进到 `593` 后突跳 |
| 有头 Chrome（`channel:"chrome", headless:false`） | **6 轮全 13** | **6 轮全 10** | **18–33** | **6/6 全过** |

  关键推论：解锁帧率后展开达到 35–60 个高度事件，但**收起中途仍出现一次 ~170ms 停顿**（`[603,601,599,596,593,460]` 前段平滑推进到 `593` 后最后一步跳完）——说明根因不是「帧率上限低」，而是**收起窗口内发生了一次阻塞主线程的长任务**，导致渲染帧间隔（167ms）≥ 155ms 的收起 tween 时长，Compose 按 `withFrameNanos` 帧时间戳插值直接以进度 1.0 收尾，中间无渲染帧，自然只产生一次终态高度事件。

- **直接证据：`PerformanceObserver({entryTypes:["longtask"]})` 实测主线程长任务**（`DonutChart` 各 6 轮）：

| 配置 | 收起窗口 `longtask` 记录 `[开始ms, 持续ms]`（相对点击） | `e1len` / `e2len` |
| --- | --- | --- |
| Playwright 默认无头 Chromium（6 轮摘要） | r0 `[[42,102],[146,172]]`；r1 `[[68,205]]`；r4 `[[8,72],[80,167]]`；r5 `[[40,93],[4,166]]` | r4 `12 / 1`、r5 `12 / 1`（长任务背靠背覆盖点击后 8ms 至 247ms 共约 239ms，期间无任何渲染帧）；r1 `12 / 4`；r0/r2/r3 因帧穿插有 8–10 个高度事件 |
| 本机 Chrome（`channel:"chrome", headless:true`，即本地 runner 的 `--chrome`） | **6 轮 `e1long=[]` 且 `e2long=[]`（零长任务）** | **6 轮全部 `e1len=13, e2len=10`** |
| Playwright Chromium 有头（`headless:false`） | 5/6 轮零长任务，仅首轮 `[[87,79]]`（79ms < 155ms） | **6/6 全过，`e1len` 12–13、`e2len` 7–10** |

  同时 DOM `MutationObserver` 在收起窗口记录到的 `childList` 增删为 `[0,0]`（镜像 ARIA 节点的内容更新不走 `childList` 增删），长任务主要消耗在无头软件渲染的合成/光栅化与 Wasm GC 路径，而非简单 DOM 节点插入数。

- **结论定性**：`PaneDonutChart` 收起单帧直达是 **Playwright 捆绑 Chromium 的默认 headless 软件渲染环境下，收起窗口内 166–205ms 主线程长任务覆盖 155ms tween 所致的平台/采集环境现象**；产品终态高度精确正确（`460 === initial`）、减少动效契约稳定（单次到位），且 `PlotTable`/`Motion.kt` 与基线一致，**不是库缺陷，也不是本轮改动回归**。测试断言 `length > 1` 不放宽，官网图表审计改用与脚本原设计（playwright-cli 常驻浏览器）一致的 **本机 Chrome（`--chrome`）** 环境执行。

- **`charts` 终轮官网全量实测结果**：`charts` 终轮官网全量实测结果（本机 Chrome，`--chrome`，URL `http://127.0.0.1:58500/blocks/`）：**连续 3 轮全量 32/32 PASS**（`charts-chrome-r1.json`、`charts-chrome-r2.json`、`charts-chrome-r3.json`），三份结果均为 `ok: true`、`mainErrors: []`、`blockedCount: 0`，返回 `passed` 数组长度均为 **32**（21 个 plot + 11 个 run，含 `PanePlanet`、`PaneRollingNumber`、`PaneSoundwave`、`PaneThinkingOrbs`、`PaneTiltCard`、`PaneMicro`、`PaneKpi`、`PaneAnimatedBadge`、`PaneCircularText`、`PaneMarquee`），`elapsedMs` 依次为 **227611ms、228612ms、228537ms**（进程墙钟 228.4s / 229.44s / 229.36s）。三轮中 21 个图表的普通展开（`length > 1`）、普通收起（`length > 1` 且终值 `<2`）与减少动效单次到位（`length === 1`）断言全部通过，无任何重跑或跳过。这同时反证了 9.6 阶段 C 的结论：断言本身严格有效且可稳定满足，之前默认无头 Chromium 的 `length === 1` 仅由收起窗口的 >155ms 主线程长任务造成。

## 10. 工作台 L2、动效/性能、Tabs、原生 WebView、系统拼音与中继 L4

### 10.1 工作台 12 套件 L2 离线样本回归（冻结库 `target/reuse/wb`，`http://127.0.0.1:58431`）

12 套件**全部 PASS**（样本为工作台自带中文离线数据，非外部真实账号）：

| 套件 | 覆盖动作与关键实测指标 | 结论与说明 |
| --- | --- | --- |
| `fonts` | 字体打包三模式 `loaded` / `files-missing` / `all-missing`，核对 `packRequests` 回退计数精确断言 | PASS；字体回退机制有效 |
| `retention` | 30 轮切页/往返后 DOM listeners 恒为 **86**、`documents:1`，无监听器/文档累积 | PASS |
| `roundtrip` | 编辑→预览→返回→重开读回：`staleRejected:true, lines:30, selection:[251,251], preview:true, restored:true, copy:"copy event data"` | PASS；过期回执不清空新编辑、选区 UTF-16 偏移精确恢复 |
| `edges` | 候选弹窗多分辨率 caret 锚定与 above/right 翻转（如 `caret:[278,378,399]` → `popup x=278 y=401 w=288 h=187, error:0`） | PASS |
| `layout` | A15 invalidation、A13 `sessions:2, cycles:100, listeners:0`；320–1720 宽扫描与 `679/680/681`、`919/920/921` 断点两侧核对 | PASS；断点两侧布局与选中语义保持 |
| `density` | DPR `1 / 1.25 / 1.5 / 2` 下布局与双栏分隔宽度核对 | PASS |
| `feed` | A02 `drift:0`；A01 `cycles:10, nav:208`；A03 `drift:0, delayed:20, unique:1100, authors:2`；A09 `cycles:20, loads:72`；A07 `lines:15, selection:77`；A08 `accounts:2, targets:2, mention:mika, attachments:3` | PASS。**A09 说明**：`loads` 是固定时序窗口内的加载回调计数（`605d784` 基线测得 68、早期轮次 69、本轮 72），脚本断言的是区间而非固定绝对值，三者均落在断言区间内；不把它解读成精确请求配额 |
| `drafts` | `keptNewerText:true, restoredAfterReload:true, clearedMatchingDraft:true` | PASS；延迟保存/旧回执不清空较新草稿，重开恢复且匹配草稿在发送后清除 |
| `chat` | A02 `anchor:"notes/1", drift:0`；A10 `codeX:60, copiedLines:101`；A11 `restored:"notes/1", drift:0, retry:true`；A12 `decisions:3`；A04 `updates:1000, height:2309, viewport:606, gap:0`；EMOJI `mode:non-modal, continuous:["❤️","🎉"], layeredEscape:true, text:"测试草稿❤️🎉"` | PASS；1000 次流式追加后贴底无跳动，非模态表情连续插入与分层 Esc 精确 |
| `ime` | 15 组全过（Studio 与 Fieldnotes 正文/自增高/提问输入各 ×30、210 个 IME 前缀核对、7 组退格删除撤销 UTF-16 等） | PASS（合成/模拟 preedit 路径 L2，与系统拼音 L4 分开） |
| `motion` | 全矩阵 `10 cycles` 共 **240/240 PASS**（`workbench-motion.mjs` 修正后 run2，`EXIT_CODE=0`，326.8s）：`blank` 最大 0、`changed` 最小 815、`suggestions` `no-preference` 20 组 `closing` 最小 5 | PASS；详见 9.1 |
| `performance` | run2 `RC=0`（160.4s），4 段 `failures` 全 0，聚焦样本 30/30，DOM listeners 无持续递增失控 | PASS（按脚本自带的基线/输入/校验契约；无延迟阈值门控，完整分布见 9.2） |

另有 `tests/reuse-tabs.mjs` **5/5 PASS**（`reuse-tabs-frozen.log`）：`consumer 1280`、`feed 1280`、`chat 1280`、`feed 380`、`chat 380`。复现：

```bash
node tests/reuse-tabs.mjs http://127.0.0.1:58431 http://127.0.0.1:58432
```

（前一个地址是工作台静态服务根，后一个地址是仅放入 `tests/consumer/Tabs.kt` 的独立空白工程静态服务根；两个端口需先在本地起好对应产物。）

### 10.2 原生 custom-protocol WKWebView（L4，非 `.app` 打包）

- **构建与库源码同步**：`cargo build --no-bundle --release` 编译原生宿主：`studio` **163.1s**、`fieldnotes` **168.6s**，均成功（`STAGE2_NATIVE_ALL_OK=True`）。宿主内嵌的 `ktpane-ui` 源码与当前仓库逐字节比对：`NATIVE_LIB_SYNC studio mismatches=0 extra=0`、`fieldnotes mismatches=0 extra=0`。
- **运行与实测**（`workbench-native.log`，直接运行 release 宿主二进制并以 Tauri custom-protocol 加载内嵌前端，**不是 `.app` 签名沙盒包**）：两个宿主均完成原生侧真实 IPC/发送并关闭重开读回：
  - `fieldnotes NATIVE:a2-ok-sent`、`fieldnotes NATIVE:a2-ok-reopened`
  - `studio NATIVE:a2-ok-sent`、`studio NATIVE:a2-ok-reopened`
- **边界**：`.app` 应用包**未打出（明确阻塞）**——本机未安装 `cargo-tauri`（`tauri-cli`），执行 `cargo tauri` 报 `error: no such command: tauri`；Cargo 本地 registry 缓存中也没有 `tauri-cli` crate，按约束 `CARGO_NET_OFFLINE=true` 不联网安装，故 `.app` 打包与 `.app` 内 WKWebView 行为标记为**阻塞/未测**，不能用 `cargo build` 的 release 二进制冒充已打包 `.app`。

### 10.3 macOS 系统拼音输入法（L4，`com.apple.inputmethod.SCIM.ITABC`）

- **方式与隔离**：`tests/workbench_pinyin.py` + `tests/workbench-pinyin.m`（在一次性临时副本宿主上 `clang -fobjc-arc` 编译 `probe.o` 并链接进宿主，运行时把 `tauri.conf.json` 的窗口设为 `incognito: true` 隔离 `WKWebsiteDataStore`——**绝不修改用户真实草稿**；探针使用 AppKit `NSTextInputClient` 与真实输入法候选窗）。前置条件：可见桌面会话且已启用「简体拼音」（系统输入法，非合成 CDP 事件）。
- **探针失败即非零退出（不会假通过）**：失焦/非前台 `Lost foreground` → `finish(4)`；可见候选面板数 `!= 1` → `finish(6)`；当前输入源非拼音源 → `finish(8)`；测试开始前已有悬浮窗残留 → `finish(9)`；最终上屏字符串核对失败 `Commit check failed` → `finish(10)`。脚本断言 `host records` 数量与夹具预期严格一致（数量不符直接失败）。
- **实测结果（2026-12-24）**：
  - **Fieldnotes**：完成 **`committed 30`**（30/30 轮 `compositionstart → compositionupdate (n → ni → ni h → ni ha → ni hao) → compositionend '你好'` 逐阶段文本、marked 状态与候选窗 caret 偏移核对，且最终 `Commit check` 通过），随后打印 **`host records 3`** 并通过宿主记录数断言（`3` 是夹具中预期内的非组词/换行确认记录；候选确认 Enter 未造成额外误发送）。**随后同一组合脚本接着启动第 2 个宿主（Studio）时，在 macOS 27 上第二个进程窗口 `activateIgnoringOtherApps` 未能取得前台 key window（系统安全/前台激活限制），进程在探针前台检查阶段前以 `cargo run` 退出码 `5` 中断**——这是 macOS 窗口激活的环境约束，不是拼音断言失败（未打印任何 `finish(4/6/8/9/10)` 探针失败码）。
  - **Studio（单独在非沙箱终端环境运行）**：完整跑完并打印 **`committed 30`** 与 **`host records 0`**，正常退出（退出码 0）。`host records 0` 表示 Studio 宿主业务记录回调收到 0 次预期外记录——30 轮组词候选确认回车**全部只上屏「你好」，零误触发发送**，且每个输入法前缀与组词取消/提交序列均通过探针检查。
- **为什么必须分开运行**：把两个 Tauri `cargo run` 宿主塞进同一个 Python 进程串行启动时，第一个宿主退出后 macOS 27 拒绝把随后启动的非当前活跃应用窗口提升为 key window（即使调 `activateIgnoringOtherApps`）。分成两次独立宿主会话运行即可稳定完成两宿主各 30 轮系统拼音闭环；文档如实披露这次中断与分开运行的原因，不把组合脚本退出码伪装成 0。
- **未测输入法**：搜狗、微信等第三方中文输入法与 Windows/Linux 原生 IME 未测；CDP 合成组词结果已在 6.1 与本节分开标注。

### 10.4 本地四中继真实闭环（L4，`tests/reuse-live-identity.mjs`）

- **原理（脚本头注释与源码核对）**：`Only Tauri transport is substituted; Rust signs and reads real events on four loopback NIP-01 relays.` 脚本在浏览器内 `addInitScript` 注入最小的 `window.__TAURI__.core.invoke` 桥（仅替代 Tauri IPC transport），通过 `exposeFunction("ipc")` 把 `feed_relay`/`feed_watch`/`feed_unwatch` 转发给本地 `live` Rust CLI 子进程的 stdin/stdout（并把子进程 stderr 的原始 NIP-01 事件送回页面 `window.streams` 通道）。**事件签名、发布、订阅与查询读取全部由真实 Rust 代码在 4 个本地回环 NIP-01 中继上完成**。
- **为什么不用预存 `tests/workbench-live.mjs --identity`**：在 `605d784` 基线上该脚本 `--identity` 模式不可用的原因已查明——脚本预置的回复事件 ID `-1000002` 位于讨论串 `-1000000` **内部（非根行）**，而工作台身份隔离的根行读取路径不把它当根帖返回。这是脚本样本前提与页面根行口径不符，**不是中继或库缺陷**；新脚本 `tests/reuse-live-identity.mjs` 改为先点「查看讨论」进入讨论串详情再操作。
- **实测覆盖与结果**：
  `PASS reuse-live-identity {"rows":4,"parentMatch":true,"accountSwitches":2}`（`RC=0`）。覆盖：访客/只读/签名三种角色门禁（未登录与只读身份不能发布根帖/签名动作被正确拦截）、只读回复进入 `outbox`、取消草稿、**切换账号两次**后草稿与 outbox 归零并在切回时恢复、重试清空 outbox；最后通过**独立的 `read` 连接**从 relay 独立读回 `4` 行事件，断言 `rows[3].parent == rows[2].id`（回复父事件精确指向刚发送的根帖）且末行 `body == "等岸边亮灯的时候。"`。
- **复现命令（仓库根执行；所有路径为仓库相对或 `$PWD` 推导）**：

  ```bash
  # 1. 离线编译 relay 的 live 示例（Rust CLI 测试驱动）
  CARGO_NET_OFFLINE=true cargo build \
    --manifest-path examples/workbench/relay/Cargo.toml \
    --example live --locked --offline --target-dir target/a3-relay

  # 2. 按 examples/workbench/README.md 生成含当前库的工作台 web 产物并在 127.0.0.1:PORT 提供静态服务
  #    （本轮使用冻结库构建 target/reuse/wb，在 http://127.0.0.1:58431/ 提供 ?page=feed 与 ?page=chat）

  # 3. 在能解析 playwright 的 Node 环境运行（可选第 3 参数 snapshotsDir 存本地截图，目录需自行先建）
  node tests/reuse-live-identity.mjs \
    http://127.0.0.1:58431/ \
    "$PWD/target/a3-relay/debug/examples/live"
  ```

  注意：脚本第 10 行用 `createRequire(import.meta.url)("playwright")` 加载 Playwright，需保证运行仓库脚本的 Node 环境可解析 `playwright`（例如已安装 `node_modules` 的工作区或配置好 `NODE_PATH`）。

## 11. 模板、152 复制示例、CLI 快照与官网全量验收

### 11.1 空白模板、152 个复制示例与 CLI 框架快照（G8-02、G8-04）

- **CLI 离线构建**（`CARGO_NET_OFFLINE=true`）后用当前源码 CLI 生成三个全新工程并构建 Web 产物（`orchestrate-builds.log`）：
  - `new-base`（纯空白模板）：Web 编译 **58.7s**，`WEB_BUILD_OK`；`base-smoke.mjs` 浏览器冒烟 PASS。
  - `new-copied`（复制 **152 个** Showcase 示例到无 Showcase 私有依赖的独立工程）：Web 编译 **67.1s**，`WEB_BUILD_OK`；`copied-samples-browser.mjs` 在浏览器逐个核对复制示例可运行、无隐藏依赖错误，PASS。
  - `new-showcase`（Showcase 模板）：Web 编译 **69.6s**，`WEB_BUILD_OK`；`showcase-smoke` 与 `example-copy-clipboard.mjs` 均 PASS。
  - 三阶段汇总：`STAGE1_WEB_ALL_OK=True`。
- **CLI 输出与框架快照一致性**：`target/debug/ktpane` 报告版本输出为：
  `ktpane 1.2.0-alpha.5 · 4 template commands · 2 workbenches · framework snapshot 521e2ed14fa45e65e41762ec4c3e8c20b397115e44c50d0d840bdce537ce7314`
  `website/check.py` 中的 `check_cli` 段实测通过该行比对（模板内嵌框架快照、host `.rs` 与模板逐字节一致、workbench `webApp/src/*.kt` 与仓库源逐字节一致均通过，详见 11.3）。
- **示例提取与复制链路核对**：`website/wasm/catalog.py` 与 `ExamplePage.kt` 的示例提取基于同一 allowlist Kotlin 源码（复制到独立工程时把 `package` 改为 `dev.ktpane.app`），152 个示例不依赖 `Showcase` 私有辅助即可编译运行；各组件局部 `t` 函数允许保留（G8-02），不为共享双语而强迫独立复制的组件引入官网全局 i18n。

### 11.2 本地官网构建（未发布、未部署）

本地把 Wasm 与静态产物输出到 `target/reuse/` 下（**不覆盖仓库默认 `target/website` 旧目录、不写系统 `/tmp` 固定路径以外的仓库文件、不执行部署脚本**）：

```bash
KTPANE_SITE_WASM="$PWD/target/reuse/site-wasm" \
KTPANE_SITE_OUTPUT="$PWD/target/reuse/site-final" \
python3 -B -X pycache_prefix=/tmp/ktpane-pycache website/build.py
```

构建通过 `catalog.verify(DIST, CAT)` 校验，当前目录 `source` 摘要为 `0175964fa67ca5f5209d93ca1c0d9302dfb0cc4083d7be3b069272dcfdf53e0c`，`version` 为 `1.2.0-alpha.5`。本地用 `python3 -m http.server 58500 --bind 127.0.0.1 --directory "$PWD/target/reuse/site-final"` 提供静态服务，所有测试仅访问 `http://127.0.0.1:58500`。**未运行 `website/deploy.py`，未发布任何线上站点。**

### 11.3 官网浏览器审计与完整性检查汇总

本地官网静态产物 `target/reuse/site-final` 提供于 `http://127.0.0.1:58500`。环境说明：`content-chrome`、`charts` 终轮、`motion`、`alignment`、`embedded`、`views` 与 29 组缩略图明确指定 `--chrome`（本机 Google Chrome，`channel: "chrome"`）运行；批 1/批 2 的 `core`、`catalog`、`catalog-preview`、`input`、`desktop` 经同一本地 runner `chromium.launch` 执行（批汇总未单独记录 `--chrome` 标志，故如实记为 runner 默认启动配置并列出实测指标）。`ok=true` 指运行器口径（脚本未抛错、主页 `pageerror` 为空、返回的 `errors` 数组为空且非空结果要求满足）且组件命中数符合预期。

| 审计项（脚本入口） | 参数 / 环境 | 实测结果与关键指标 | 结论 |
| --- | --- | --- | --- |
| `website-audit-core.mjs`（`core-blocks`） | `/blocks/?only=PaneButton,PaneRadioGroup,PaneTabs,PaneSelect,PaneMenu`，普通亮色 | 5/5 组件通过，`ok:true` | PASS |
| `website-audit-core.mjs`（`core-reduce`） | 同上，`motion=reduce` 减少动效暗色 | 5/5 组件通过，`ok:true` | PASS |
| `website-audit-catalog.mjs`（`catalog`） | `/blocks/` | `{cards:169, initial:8, checked:338, opened: 9 个组件}`，`ok:true` | PASS |
| `website-audit-catalog-preview.mjs`（`catalog-preview`） | `/blocks/` | `{matched:6, recipes:9, staleRejected:true, rejected:6, copied:2885}`，`ok:true` | PASS |
| `website-audit-content-chrome.mjs`（`content-chrome`） | `--chrome` 本机 Chrome | `ok:true`（含内容/媒体/表情/图片命中栈检查） | PASS |
| `website-audit-input.mjs`（`input-only-emoji`） | `?only=EmojiPicker` | 1/1 PASS，`ok:true` | PASS |
| `website-audit-input.mjs`（`input-full`） | `/blocks/`（480 宽普通动效） | 41/41 PASS（`elapsedMs=130926`，批外层墙钟 131.6s），`ok:true`、`blockedCount:0` | PASS |
| `website-audit-input.mjs`（`input-320-reduce-full`） | `?auditWidth=320&motion=reduce` | 41/41 PASS（`elapsedMs=124729`，批外层墙钟 125.4s），返回 `width:320, reduced:true`，`ok:true` | PASS |
| `website-audit-desktop.mjs`（`desktop-320`） | `?width=320`（42 组件名单） | 42/42 PASS，`ok:true`、`mainErrors:[]`、`blockedCount:0` | PASS |
| `website-audit-desktop.mjs`（`desktop-768`） | 768 宽（脚本内切暗色+减少动效） | 42/42 PASS，`ok:true` | PASS |
| `website-audit-desktop.mjs`（`desktop-1280`） | 1280 宽 | 42/42 PASS，`ok:true`；三路合计 **126 个组件×宽度组合全过** | PASS |
| `website-audit-charts.mjs`（`charts`） | `/blocks/`，本机 Chrome（`--chrome`） | 本机 Chrome（`--chrome`）连续 **3 轮全量 32/32 PASS**（`elapsedMs` 227611 / 228612 / 228537 ms，合计 96 项次全过，`ok:true`、`blockedCount:0`、`mainErrors:[]`） | PASS（详见 9.6） |
| `website-audit-motion.mjs`（`motion`） | `/blocks/`（350×568，本机 Chrome `--chrome`） | 5 组件普通/减少动效高度帧全过（16.5s，`ok:true`） | PASS |
| `website-alignment.mjs`（`alignment`） | `/blocks/`，DPR 1/1.25/1.5/2（440×400，本机 Chrome `--chrome`） | 8 组像素对齐全过（11.47s），圆心偏移 `|dx|≤0.029px`、`|dy|≤0.021px`，`ok:true` | PASS |
| `website-audit-embedded.mjs`（`embedded`） | `/blocks/`（169 个组件详情页，本机 Chrome `--chrome`） | 169/169 详情页通过，`results` 169 项、`errors: []`（227.59s，`ok:true`） | PASS |
| `website-audit-views.mjs`（`views`） | `/blocks/?phase=after`，320/768/1280（本机 Chrome `--chrome`） | 169/169 组件三宽度全过（`results` 169 项、`errors: []`，218.32s，`ok:true`） | PASS |

`motion`、`alignment`、`embedded`、`views` 四项终验明细（均本机 Chrome `--chrome` 运行，4 项均 `ok:true`、`blockedCount:0`、`mainErrors:[]`，一次全部通过，无重跑）：

- **`motion`（`motion.json`，`elapsedMs` 约 16.5s 墙钟）**：在 `350×568` 视口下对 `PaneCard`（按钮 `查看路线`）、`PaneAccordion`（`通知`）、`PaneCollapsible`（`高级选项`）、`PaneBubble`（`阅读全文`）、`PaneTimeline`（`文章发布`）分别在普通与减少动效下点击展开并连续采样 480ms 内的 `ktpanePreviewHeight` 变化。普通动效高度序列（平滑中间帧）为：
  - `PaneCard`：`[190, 191, 194, 201, 208, 212, 215, 217, 218]`（9 帧）；
  - `PaneAccordion`：`[205, 203, 197, 183, 170, 162, 158, 155, 154, 153]`（10 帧，收起方向也平滑多步）；
  - `PaneCollapsible`：`[128, 130, 136, 149, 170, 188, 201, 210, 215, 219, 222, 223, 224]`（13 帧）；
  - `PaneBubble`：`[168, 169, 174, 184, 194, 201, 205, 208, 209, 210]`（10 帧）；
  - `PaneTimeline`：`[231, 230, 227, 221, 215, 211, 209, 208, 207]`（9 帧）。
  减少动效下 5 个组件**全部严格 2 帧**（如 `PaneCard` `[190, 218]`、`PaneAccordion` `[205, 153]`），即首帧旧高 + 末帧新高一次到位；且 5 个组件的减少动效首尾高度与普通动效首尾高度逐一相等（`size mismatch` 零触发）。脚本 `heights.length >= 2` 且普通 `>=3`、减少 `===2` 断言全部满足。
- **`alignment`（`alignment.json`，11.47s）**：独立读取绘制像素（不依赖图标语义框），在 DPR `1 / 1.25 / 1.5 / 2` 下分别测 `PaneChip`（`移除文档` 按钮）与 `PaneRadioGroup`（`大号` 单选）共 **8 组**。实测圆心像素偏移与墨色/描边计数：
  `PaneChip` 在 DPR 1/1.25/1.5/2 下 `dx=-0.014, 0.029, 0.007, -0.006`，`dy=-0.021, -0.008, 0.02, -0.003`（偏移绝对值均 **≤0.029px**）；`PaneRadioGroup` 四档 DPR 下 `dx=0, dy=0`（完全居中，选中态切换后 `ring` 描边像素计数分别为 76/116/168/272，`ink` 为 80/120/164/276）。脚本内置对齐与像素阈值断言全过，返回 8 项列表、未抛错。
- **`embedded`（`embedded.json`，227.59s）**：顺序访问全部 **169 个**组件详情页 `/components/<slug>/`（从 `/assets/search.json` 读取并校验 `pages.length === 169`），每个页面保持同一个挂载 iframe 不重启，依次切换到 `1366×768`、`375×640`、`900×440` 三种视口检查 `.viewer`：iframe 不重启（`win.auditName === name`）、不裁切内容（`clientHeight + 1 >= ktpanePreviewHeight`）、宽度在 `260..v.clientWidth+1`、无文档或工具栏横向溢出、宽窗下侧栏底边与 footer 顶边间距差 ≤1px（无 `short border`）、无残留 `loading` 浮层。实测 `results` **169 项**、`errors: []`。抽样 `PaneButton` 在 375/900/1366 宽度下 iframe 尺寸分别为 `[341,196,152]`、`[637,196,152]`、`[769,196,152]`（宽、iframe 高、内容高，均贴合无裁切）。
- **`views`（`views-after.json`，218.32s，`phase: "after"`）**：两个并行 lane 对全部 **169 个**组件在同一个已挂载 Wasm 树上依次设置 `320×568`（普通亮色）、`768×480`（自动切换暗色+减少动效，再切回时用 `ktpanePreviewTheme` 恢复对应主题）与 `1280×800`（普通亮色）三种视口，核对 `ktpanePreviewWidth` 落在夹紧区间（`min(559, w-37) .. w-35`）、内在高度 `0 < natural < 5000`、非占位文案且画布可见、横向溢出 `document.documentElement.scrollWidth - innerWidth <= 1`、可见交互控件不越出视口（`outside` 为 `[]`）。实测 `results` **169 项**（169×3 = **507 个组件×宽度组合**）、`errors: []`，所有记录 `overflow` 为 0 且 `outside` 为 `[]`（如 `AdaptivePane` 在 320/768/1280 下 `width` 分别为 284/732/1244，`overflow:0, outside:[]`）。507 张常规截图与 10 张超高出框补充截图（共 517 张 PNG）全部写入隔离工作目录 `target/reuse/views-work/output/playwright/audit/after/`（通过把运行器 `cwd` 设为 `target/reuse/views-work` 并传绝对路径脚本/输出参数实现，**未写仓库根 `output/`**）。

### 11.4 缩略图 `?verify`、`--record` 与完整 `website/check.py`

全部 29 组（29 sheet × 5 tones = **145 张**无损 WebP，共 **1690** 个组件×外观状态）均在本机 Google Chrome（`--chrome`）下完成 `?verify` 像素核对、`catalog_images.py --record` 官方证明更新与完整 `website/check.py` 校验。运行器全程只放行 `127.0.0.1`、拦截非本地 HTTP(S)、关闭 WebSocket；所有子进程 `cwd` 均设为 `target/` 下隔离目录，截图与 JSON 报告只落在 `target/`（不入库），**未写仓库根 `output/`**。`catalog_images.py`、`check.py`、`catalog-sheets.mjs` 的比较阈值与校验规则**一行未改**。

**（1）全量 `?verify --chrome` 首轮完整扫描（6 批串行，失败不中止后续批次）**

本地静态站 `target/reuse/site-final` 通过 `http://127.0.0.1:58500/blocks/` 提供（核对过 `/assets/search.json` 与 `/assets/previews/jade-2.webp` 与磁盘字节一致，`source=0175964f...`）。6 批原始结果存于 `target/reuse/thumb-scan2/scan2-summary.json`：

| 批次 | `sheets` | `ok` | JSON `elapsedMs` / 外层墙钟 | `blockedCount` / `mainErrors` | findings |
| --- | --- | --- | --- | --- | --- |
| 0 | `0,1,2,3,4` | `false`（仅因像素比对差异抛 `Error(JSON)`） | 32836ms / 33.59s | 0 / `[]` | **10 条，全部是 `PaneList`**（sheet 2 其余 5 格全过） |
| 1 | `5,6,7,8,9` | `true` | 32681ms / 33.43s | 0 / `[]` | 0 |
| 2 | `10,11,12,13,14` | `true` | 32927ms / 33.68s | 0 / `[]` | 0 |
| 3 | `15,16,17,18,19` | `true` | 32792ms / 33.52s | 0 / `[]` | 0 |
| 4 | `20,21,22,23,24` | `true` | 33668ms / 34.43s | 0 / `[]` | 0 |
| 5 | `25,26,27,28` | `true` | 23808ms / 24.56s | 0 / `[]` | 0 |

更早一次单独跑批 0（`elapsedMs=33183`）也复现出**完全相同**的 10 条 `PaneList` findings，即两次运行里**只有 sheet 2 的 `PaneList` 一个组件**超出像素阈值，其余 **28 组（sheet）与 sheet 2 上的 `PaneListItem`、`PaneGrid`、`PaneProgress`、`PaneTooltip`、`PaneDialog` 5 个组件共 140 张 WebP 像素完全一致**。

**（2）差异根因：库改动导致的真实预期排版变化，非字体或渲染抖动**

- **源码原因**：本轮把 `PaneListItem`（`kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt:72` 新重载；旧签名 `:58` 委托给它）外层容器由 `Column`（默认 `Arrangement.Top`）改为 `Row(verticalAlignment = Alignment.CenterVertically)`，并将 `selectable` 移入内层行。
- **为何只命中 `PaneList` 而不命中 `PaneListItem`**：
  - `PaneList` 示例（`templates/showcase/webApp/src/ChoiceExamples.kt:113`）给 `PaneListItem` 传了 `Modifier.heightIn(min = row)`（`row = controlHeight + 6.dp`）。旧 `Column` 把文字放在最小高度行的顶部，新 `Row(CenterVertically)` 把文字放到行内垂直居中，因此文字纵向位置下移、四行视觉间距变均匀。
  - `PaneListItem` 自身示例（`ChoiceExamples.kt:125-129`）未加高度约束、高度包裹内容，`Column` 与单行 `Row(CenterVertically)` 高度与外边界一致，像素不变；`PanelExamples.kt:147`（`PaneMasterDetail` 内）第三参 `target` 只是 `focusRequester` 修饰符且无额外高度约束，同样像素不变——这些分组实测全部通过。
- **逐格像素与边界数据**：5 个色调（`jade/ink/orange/blue/rose`）× 浅/深两列共 10 格，`changed`（RGB 差和 >24 的像素数，上限 200）分别为浅色 `2585, 2603, 2573, 2556, 2559`、深色 `2617, 2670, 2629, 2633, 2635`；`ink` 在 4102–47069 之间（下限 150 远超），`seam` 全为 `0`，`clipping` 报告数为 `0`（无超高裁切）。`jade` 色调该行合并差异包围盒为 `x=[38,742]`、行内 `y(rel)=[111,347]`（两列合计差异像素 5202），精确落在四行文字区域。
- **排除字体与渲染随机性**：把非 `verify` 模式单独重采一次 `?sheets=2`（7.26s 墙钟，`ok=true`，`blockedCount=0`），得到的 5 张 `<tone>-2.png` 与上一轮 verify 捕获的同名 5 张 PNG **逐字节 SHA-256 完全相同（5/5 一致）**。另人工并排查看新旧 `jade-2` 该格合成图：中文（`第 1 页`…`第 4 页`）、`已选第 1 页`、`跳至末页` 字形完整清晰、无豆腐块、无缩放毛刺异常、无裁切，唯一差别即文字在行内垂直居中。`website/README.md:124` 提到的「无头 Chromium Headless Shell 与本机 Chrome 缩放边缘差异」亦已通过全程使用 `--chrome` 排除。

**（3）按 `website/README.md:126` 官方流程重编码与复验**

1. **仅编码变动分组 sheet 2**：用非 verify 捕获的 PNG 目录执行 `python3 -B website/catalog_images.py <捕获previews目录> --sheets 2`（内部调用本机 `cwebp -quiet -lossless -m 4` 无损编码并断言尺寸 `(1280, 384*6) = (1280, 2304)`）。返回 `rc=0`（0.67s），stdout：`Packaged 5 lossless WebP sheets, 382,604 bytes`。编码前后对仓库 `website/assets/previews/` 全部 145 张 `.webp` 做 SHA-256 对比，变更文件集合**严格等于** `{blue-2, ink-2, jade-2, orange-2, rose-2}.webp`（恰好 5 张），其余 **140 张 `.webp` 字节完全未变**。
2. **重新生成本地静态站**：带 `KTPANE_SITE_WASM=target/reuse/site-wasm`、`KTPANE_SITE_OUTPUT=target/reuse/site-final` 执行 `python3 -B website/build.py`，返回 `rc=0`（1.55s），输出 `Generated 169 component references in ...`（并更新 `target/reuse/site-wasm/catalog-index.json`，均在 `target/` 内）。核对 `site-final/assets/previews/` 的 5 张新 WebP 与仓库字节一致，`/components/` 的 `source` 仍为 `0175964f...`。
3. **复验全部报告并核对字节覆盖**：重跑批 0 `?verify&sheets=0,1,2,3,4 --chrome`（外层墙钟 33.88s，`rc=0`、`ok=true`、`errors` 为空、5 个 sheet 全过），保存为 `verify-final-0.json`；与首轮已通过的批 1–5（`pass-1..5.json`，覆盖 sheet 5–28）共 6 份报告合并。在跑 `--record` 之前，先逐键核验 6 份报告里 `report["images"]` 的每一个键值都等于当前仓库 `website/assets/previews/<key>.webp` 的实际 SHA-256，结果 **145/145 键完全匹配且恰好覆盖全部 145 个不重复键**（`record()` 内部还再次校验了每份报告的 `source`、`version`、`styles` 与当前重建 `DIST` 完全一致）。
4. **官方 `--record` 生成证明**：执行 `python3 -B website/catalog_images.py --record <上述6份JSON>`，返回 `rc=0`（0.28s），stdout 原文：

   ```text
   Verified 145 sheets for 1.2.0-alpha.5 · 0175964fa67ca5f5209d93ca1c0d9302dfb0cc4083d7be3b069272dcfdf53e0c
   ```

**（4）`website/wasm/thumbnail-manifest.json` 精确变更字段**

对比 `--record` 前后文件（以及 `605d784` 原清单，明细存于 `target/reuse/thumb-verify/record-diff.json`）：

| 字段 | 变更前（同 `605d784`） | `--record` 后 | 是否变化 |
| --- | --- | --- | --- |
| `version` | `1.2.0-alpha.5` | `1.2.0-alpha.5` | 否 |
| `source` | `b4e964dba7a8609256184634a726343a7dcba299a35174db12e8c0e2558d63bd` | `0175964fa67ca5f5209d93ca1c0d9302dfb0cc4083d7be3b069272dcfdf53e0c` | **是**（反映本轮 Kotlin 源码/构建输入指纹） |
| `styles` | `c880cc6bf5cf139f9e59c5196e49dfa146f42d86c172554afa640ed609366ecc` | 同左 | 否（`base.css` 未变） |
| `order` | `092d1c910bdbdc4a3bbeae7d0431797c59fc1b6ae5f80fcfcdcd746915199cd0` | 同左 | 否（目录顺序未变） |
| `rows` | `6` | `6` | 否 |
| `images` | 145 键 | 仅 `blue-2`、`ink-2`、`jade-2`、`orange-2`、`rose-2` 5 个键更新为新 WebP 的 SHA-256；**其余 140 个键与 `605d784` 逐值相等** | 仅 5/145 键 |

说明：`source` 更新与「140 张 WebP 不变」并存并不矛盾——`source` 是 Kotlin 源码与构建输入指纹（本轮确实改了库代码），而像素未变的组件不需要重编码图片，只有像素真实变化的 `PaneList` 所在的 `*-2` 五张图字节改变。

**（5）完整 `website/check.py` 本地终验**

在 `--record` 成功后立即执行完整 `website/check.py`（`KTPANE_SITE_WASM=target/reuse/site-wasm`、`KTPANE_SITE_OUTPUT=target/reuse/site-final`、`CARGO_NET_OFFLINE=true`，命令等价于 `python3 -B website/check.py --cli target/debug/ktpane`）：

- 结果：`rc=0`（墙钟 9.52s），`stderr` **完全为空**。
- `stdout` 完整原文（两行）：

  ```text
  ktpane 1.2.0-alpha.5 · 4 template commands · 2 workbenches · framework snapshot 521e2ed14fa45e65e41762ec4c3e8c20b397115e44c50d0d840bdce537ce7314
  246 HTML routes + Showcase, 713 Kotlin previews, 9 recipes, 145 WebP sheets, 618 search entries checked.
  ```

- 这一结果同时覆盖了：`verify_thumbnails` 清单与 145 张 WebP 一致性、`catalog_index.verify`、模板与工作台 `.rs`/`.kt` 与仓库逐字节一致、`check_cli` 框架快照（`521e2ed1...`）、HTML 链接/锚点/recipes/search、`REFERENCES`、字体与 `*Examples.kt`、JS `node --check`、`webApp.wasm`/`skiko.wasm` 魔数检查。
- **入库文件清单影响**：除库、示例、测试与文档改动外，官网资产侧另含 6 个变更文件入库——`website/assets/previews/{blue,ink,jade,orange,rose}-2.webp`（5 张无损 WebP 修改）与 `website/wasm/thumbnail-manifest.json`（1 个清单修改），连同其余文件共 **86 个**（28 新增 + 58 修改，0 删除）。`target/` 与 `output/` 下的截图、捕获报告、运行器与日志一律**不提交**。

## 12. 第一批基线与首项记录（历史时点原文保留）

> 以下为第一批收尾时写入的基线与对照原文，保留作历史基线记录（仅把第 11 行的 `/tmp/ktpane-reuse.tsv` 改为仓库相对路径示例 `target/reuse-audit.tsv`，信号表补充「首批时点」标注）。全量终值以第 1–11 节为准。

### 12.1 G0 静态基线（第一批原文）

对照 8221543，实施起点 605d784 仅改动 Cargo 元数据、README 和官网。以 605d784 跟踪的 135 个 Kotlin 文件固定比较样本，包含库 54、示例 27、模板 29、网站 10、测试 15。与首轮 107 个文件相比，新增 SDK、其他示例、网站 Wasm 和测试。新增的 Tabs.kt 单独作为验收样本，未计入前后对比。

按 UI 源码中顶层 @Composable 后紧接公开 fun 的口径计数。保留 C001–C167，C168–C184 为本次增补。名称数 184，签名数从 204 到 206（注：此处「206」为第一批时点值，全量终值为 **213**，见 2.2），新增两个 PaneTabs 重载。官网有 169 个目录项，状态记忆入口、重载和官网条目各自计数。

在仓库根执行 `python3 -B tools/reuse_audit.py > target/reuse-audit.tsv` 重新生成当前库的顶层函数签名及同名调用候选。脚本读 Git 跟踪路径的工作树内容，掩去注释和字符串。候选按名字汇总，不解析重载、别名、反射、函数引用或字符串模板中的调用。不能据零次调用删除声明。示例还需核对 website/wasm/catalog.py 和 ExamplePage.kt 的提取逻辑。

| 观察项 | 基线 | 试点后（第一批时点） | 判读 |
| --- | ---: | ---: | --- |
| moveInGroup | 4 | 10 | 新接 ChoiceRow、ToggleGroup、Steps、MenuActions、WorkspaceMenu、Select |
| onPreviewKeyEvent | 59 | 55 | 菜单保留各自的 Tab、Esc 和父菜单切换（全量终值为 56，见 2.3） |
| 直接订阅悬停、焦点、按压 | 32 / 30 / 8 | 29 / 26 / 6 | Button、Chip 主体和删除按钮、controlFrame 使用同一状态读取逻辑，删除按钮独立持有交互源（全量终值为 29/25/6） |
| PaneTabs | 35 | 37 | 暮光、Studio 各迁移一处（全量终值为 45） |
| PaneSeparator | 41 | 53 | 暮光原 FeedLine 的 12 处入口全部迁移，包含网络页和编辑器 |

### 12.2 第一项操作与对照（第一批原文）

macOS arm64，Chromium 156.0.8078.4 无头、本地隔离上下文、DPR 1、默认缩放，外部请求和 WebSocket 阻断。原版英文访客，工作台中文离线样本。以下仅对照标签行为，原版内容分类与工作台离线筛选不同。

| 入口与条件 | 源码预期 | 实际及反例 |
| --- | --- | --- |
| Jumble 26.11.2，1280 × 820，访客打开测试中继详情 | [NormalFeed](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NormalFeed/index.tsx#L39) 从 feedTabs 排除隐藏项，初始化首个可见项。[Tabs](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Tabs/index.tsx#L183) 点击回调选择。[存储](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/local-storage.service.ts#L753) 保存标签配置 | 安装包渲染资源中 Notes → Replies → Notes 三次点击命中 active 样式。中继离线错误可见，无帖子，未证实过滤结果、滚动或原版键盘操作。未修改偏好 |
| 暮光 ?page=feed，FeedState 默认网页 tab=0，桌面 RELAY_TAB 走独立入口 | FeedTimeline 顶部标签修改 tab 并回顶，filtered 按当前身份和搜索词筛选。侧栏另有清空搜索动作 | 旧版点击发现、关注、收藏、发现分别为 1000、375、4、1000 条。按右键仍为 1000 条，三个标签均无 selected。新版鼠标重选后回到键 1 偏移 0，右键、End、Home 分别进入关注、收藏、发现，核对选中语义和条数。输入 @lin 后切关注再返回，命中数保持，清空恢复 1000 条 |
| Studio ?page=chat，ChatSession.inspect / ChatRoom | 首次进入轨迹保存阅读锚点，宽窗可选择工具，返回恢复阅读 | 新版右键进轨迹、左键返回，语义与 trajectory 一致，返回后键相同且偏移差不超过 2dp。未独立核对具体工具 ID |

### 12.3 复用边界和首批复验（第一批原文）

[ChoiceRow](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt) 负责点击、角色、选中状态和焦点。默认自动激活，手动模式只在确认时提交。成功移动到不同项才触发自动选择。已有位置参数调用保留。内容插槽保留两套下划线，应用持有选中项和副作用。步骤导航到边界停止，菜单循环并跳过禁用项，多选移动不自动勾选。按索引导航不保证动态重排后稳定键恢复。

1. 在仓库根运行 `cargo build --locked`。按[工作台说明](../../examples/workbench/README.md)生成新的 feed 工程，使用 `target/debug/ktpane --project <工程> web`。同一前端支持两个 page 参数。（注：全量阶段已实际构建并运行 release 原生宿主做 WKWebView L4，见 10.2。）
2. 用同一 CLI 的 new 命令生成另一空白工程，只将 [Tabs.kt](../../tests/consumer/Tabs.kt) 放到 webApp/src/App.kt，编译 web。两个工程分别在本地静态服务根目录提供 build/ktpane/web。
3. 在 Node 能加载 Playwright 的环境运行 `node tests/reuse-tabs.mjs http://127.0.0.1:58431 http://127.0.0.1:58432`，依次传工作台和独立工程地址。全部 5 组命中。工作台各测 1280 × 820 普通动效及 380 × 820 减少动效。独立工程 1280 × 820 检查 17 次回调及不应产生新回调的反例，覆盖标准、插槽、手动确认、单选、RTL、禁用菜单项、右键菜单、Chip 选择与移除、禁用按钮、步骤边界。
4. 本地运行 website/wasm/build.py 和 website/build.py。用 [官网回归](../../tests/website-audit-core.mjs) 限定 PaneButton、PaneRadioGroup、PaneTabs、PaneSelect、PaneMenu，普通亮色与减少动效暗色各 5 项通过。仅检查本地站，未发布。

**第一批收尾时点的未测边界（历史原文）**：工作台为 L2 离线样本，公开组件键盘及选择为 L3 浏览器子能力。未测打包 WebView、动态删除焦点项、强制焦点失败、跨平台、逐帧视觉、系统输入法和原版同数据闭环。其他工单分别记录，不能用本次结果替代。

对照全量收口：上述边界中「打包 WebView」至今**仍因缺离线 `tauri-cli` 阻塞未测 `.app`**（仅完成 custom-protocol release 原生宿主 L4）；「动态删除焦点项」已在 `groups`（`dynamicReorderRemove:1`）、`overlays-focus`（`removedTriggerSafe:1`）、`imageViewerRemovedTriggerSafe:1`、`Reading`（删锚点回退）实测覆盖，但 `PaneTabs` 动态删除当前焦点标签后的落点仍未单独建 fixture；「强制焦点失败」已由 `gateRefusalAndKey:1` 门禁夹具覆盖（原生窗口焦点丢失未测）；「逐帧视觉」已由 `workbench-motion` 240 组 screencast 帧分析（`blank=0`、`closing>=5`）部分覆盖（非逐像素全量帧比对）；「系统输入法」已在 macOS 简体拼音完成两宿主各 30 轮 L4（见 10.3）；「跨平台」与「原版同数据闭环」仍**未测**（Windows/Linux 无环境，原版 Jumble 仅对照了标签 active 样式）。

## 13. 仍未测、阻塞、预存问题与环境现象总清单（截至 2026-12-24 收尾）

### 13.1 明确阻塞与未测平台

1. **`.app` 应用包打包阻塞**：本机无 `cargo-tauri`/`tauri-cli`（`error: no such command: tauri`），离线 Cargo 缓存无该 crate，遵守 `CARGO_NET_OFFLINE=true` 不联网下载安装。因此 `.app` 沙盒包内的 WebView、剪贴板权限弹窗、应用签名/公证全部未测；已完成的原生 L4 是直接运行 `cargo build --no-bundle --release` 的 custom-protocol 宿主二进制。
2. **Windows 与 Linux 完全未测**：无运行环境。所有 Linux/Windows 桌面宿主、WebView2/WebKitGTK 行为、原生字体与彩色 Emoji 字库回退、Windows forced-colors 高对比度、Windows/Linux IME 均未测。
3. **移动端未测**：iOS/Android 宿主与软键盘/触屏系统 IME 未在本轮范围内。
4. **公网与付费服务未接入**：未访问外部账号、公网中继、公网 CORS 图床（均本地 `.invalid` 拦截）、付费 LLM 或外部服务；原版 Jumble 对照只覆盖本地安装包标签 active 样式切换，未做原版同数据过滤闭环（因此不标 L5）。

### 13.2 平台 / 浏览器映射限制（已实测披露，不当成业务闭环）

- Compose Web DOM 镜像**不序列化** `stateDescription`；`Error` 语义**不序列化**为 `aria-invalid` / `aria-errormessage`（可见错误提示由 `PaneFormField` 承载，`textFieldErrorWebSemantics` 原始字段实测披露）。
- 未使用系统 VoiceOver 实听朗读顺序与模态光标圈定（Accessibility Modal），未读取 macOS `NSAccessibility` 原生树，未测试跨窗口系统焦点竞争（应用切后台再激活）与 `NSWindow` 外桌面区域点击关闭。

### 13.3 预存问题（非本轮引入，保留未擅改）

- **`MediaGallery` 失败卡片嵌套同名按钮**：外层 `Role.Button` 合并内层重试按钮描述，导致无障碍树嵌套同名按钮。在 `605d784` 基线用未改选择器实测 `6 !== 3`（见 9.4 干净可重跑步骤）。本轮只把 `tests/consumer/gallery.mjs` 定位改为叶子按钮（仍精确断言 3 个并重试），未改组件库合并语义以免引入无关视觉/行为变化。后续若要修，建议卡片容器不合并子按钮 `Role`（例如显式 `clearAndSetSemantics` 或拆分为非 Button 容器 + 独立重试按钮），需单独立项并做视觉与焦点回归。

### 13.4 尚未专项覆盖的细粒度边界

- `PaneTabs` 动态删除当前焦点标签后的焦点落点未单独建 fixture（菜单与列表的 `dynamicReorderRemove`、触发器删除 `removedTriggerSafe` 已测）。
- `PaneEmpty` 的 `Plain` 与 `Inline` 两个 `variant` 已做源码/默认值/JSON 文档核对且随示例编译通过、`PaneEmpty` 示例在 desktop 三宽度通过，但未单独为两个变体建独立像素/间距测量 fixture。
- `anchors_dpr2-200pct-layout` 用 DPR 2 + 布局视口压缩模拟缩放，未在真实外接 2x/3x 显示器热插拔切换系统原生 DPI 下测原生窗口坐标。
- 强制焦点请求失败由可拒绝门禁夹具 `gateRefusalAndKey` 覆盖，未在真实 macOS 窗口失焦竞态下注入；未测硬件触控笔多指并发按压、真触屏多指惯性甩动曲线与十万级虚拟列表高频并发删除压测。
- RTL 验证了布局方向下的物理方向键/菜单/锚点映射（`rtlTabs`、`rtlHorizontalLogic`、`carouselRtlArrowMapping`、`anchors_*-rtl`），未测阿拉伯语系统 locale 下的完整双向文本混排输入。
- 颜色色盲辅助纹理/图案区分未自动评估（以图例与数据表模式提供等价数据访问）；未对指示器窗口 7/5 的断点做逐 1px 连续宽度扫描。
- 原生 WKWebView 内剪贴板权限弹窗未单测；公网 CORS 图片源未重测。

### 13.5 新组件 / 新变体评审维护规范（G9-02）

在 [reuse-components.tsv](reuse-components.tsv)、[03-components.md](03-components.md) 与本记录基础上，后续新增公开入口或变体遵循：

1. **先查既有实现与签名**：先在 `reuse-components.tsv`（C001–C184）与 `docs/ui.md` 查同名/同职责入口、现有重载、默认值与调用分布；不为「换一套文案/颜色」新增公开函数，优先复用插槽、`modifier`、现有样式枚举或 `interactionSource`。
2. **缺少第二独立场景不自动公开**：协调内部实现（`moveInGroup`、`controlFrame`、`rememberPaneHoverHint`、`CarouselMath`、`OverlayFocusCoordinator`、`rememberModalDismiss`、`modalScrim`、`isPaneKeyDown`/`isPaneEnter`/`isPaneEscape` 等）保持 `internal`。只有两个以上独立调用方（如 `ChatAction` 与 `FeedAction` 之于 `PaneButton` 插槽）或确实需要外部持有状态时，才增加**带默认值**的兼容参数，并保留旧位置参数/尾 lambda 重载可用。
3. **提交前必填契约说明**：在 `website/data/*.json`、`docs/ui.md` 与 `tests/consumer/README.md` 同步参数默认值、所属层、状态所有者、稳定键、取消时机、错误与关闭策略，写清「为什么现有入口不能满足」。
4. **必须带反例与独立工程证据**：新变体至少附 1 个能推翻预期的反例（受控拒收、禁用恢复、组词守卫、动态删除焦点项或窄宽减少动效之一），并在空白工程用公开 API 跑通 L3；未做原版同数据闭环的不标 L5。

本次按此规范抽查 3 个场景均能沿记录找到「既有实现 → 参数说明 → 反例 → 回归入口 → 实测证据」：

1. **菜单长列表跳过禁用并循环导航**：`reuse-components.tsv` 查 `PaneMenu`/菜单条目 → `Overlays.kt` 活动项与 `moveInGroup` → 反例（全禁用、离屏项、Tab 与 Esc 差异、同名不同下标）→ `tests/consumer/MenusAnchors.kt` + `menus-anchors.mjs`（`menuLongBoundariesAndFocus:1` 等）与 3.4 `focusOption` 红绿证据。
2. **标签手动确认切换与重选回顶**：`PaneTabs` → `patterns.json` `activation`/`onSelect` 与 `docs/ui.md` → 反例（Manual 未确认不发 `onSelect`、Home/End 停原项不重复提交）→ `tests/consumer/Tabs.kt` + `tests/reuse-tabs.mjs`（5/5 PASS）。
3. **带错误与胶囊清空的搜索输入**：`PaneSearchField` + `PaneFormField` → `inputs.json` `pill/iconClear/error` 说明 → 反例（Web DOM 无 `aria-invalid` 序列化、组词 Enter/Esc 不提交、组词 Esc 外层 delta 0）→ `tests/consumer/InputsText.kt` + `inputs-text.mjs`。

### 13.6 环境层现象说明（非产品缺陷）

本次执行机桌面目录位于 iCloud 云同步路径下，部分未跟踪或历史生成的构建缓存、`.pyc`、松散 git 对象带有 `SF_DATALESS`（`lstat().st_flags & 0x40000000`）标志：在沙箱内对这些未物化文件执行 `open`/`mmap` 或递归 `grep`/`git status`/`git diff`（触发 rename 检测读历史 blob）可能无限期阻塞等待系统物化，而 Python 写 `.pyc` 失败重试也会卡死。

本轮采取的纯环境层规避（**未删除、未改写任何仓库文件或绕过产品测试**）：

- 读写文件前先 `os.lstat` 检查 `stat.S_ISREG` 且非 `0x40000000`，写文件用临时文件 + `os.replace` 原子覆盖；绝不对 `target/` 做 `os.walk` 或裸 `grep -r` 扫全仓。
- 涉及 `website/` 的 Python 调用统一用 PATH 上的 Python 3.13（含 `tomllib`）并加 `-B -X pycache_prefix=/tmp/ktpane-pycache`，避免读仓库内 `__pycache__` 的 dataless `.pyc`。
- Git 仅使用纯本地 index/tree/plumbing 命令并设硬超时：`git ls-files -s -z`、`git ls-tree -r -z HEAD`、`git cat-file`、`git archive`、`git diff-index --cached --no-renames`、`git add -- <显式文件列表>`、`git write-tree`、`git commit-tree`、`git update-ref`（禁用 `git status`、`git diff` 和裸 `git commit` 内部触发的状态扫描；提交参数设 `gc.auto=0`、`maintenance.auto=false` 并加 `[skip ci]`）。最终提交只暂存本任务明确清单文件，绝不 `git add -A`/`git add .`，绝不提交 `target/`、`output/`、`.playwright-cli/`、`.ruff_cache/` 或 `examples/ime-lab` 下未跟踪的 dataless 生成文件。
- **`cargo build --locked --offline` 在本机增量目录上的环境卡死（如实记录，不计作通过）**：提交前尝试在默认 `target/` 跑 `CARGO_NET_OFFLINE=true RUSTUP_AUTO_INSTALL=0 cargo build --locked --offline` 复核宿主编译，进程 600s 内 stdout/stderr 均为 0 字节；用只读 `sample` 抓栈显示主线程 100% 卡在 `cargo::core::compiler::custom_build::prev_build_output` → `BuildOutput::parse_file` → `std::fs::read` → 内核 `read()`。随后**仅用 `lstat`（不打开文件）**检查 `target/*/build/*/output`：78 个普通文件中 **56 个带 `SF_DATALESS`**（含多个 `target/debug/build/ktpane-*/output`），证实卡死原因是读取 iCloud 驱逐的构建脚本输出缓存并等待物化，非源码编译错误。已用 `SIGTERM` 干净终止该 `cargo` 进程；改用带 30s 硬超时的 `cargo metadata --locked --offline --no-deps --format-version 1` 复测返回 **rc=0**（stdout 6194 字节，stderr 为空），离线锁定依赖解析正常。Rust 编译本身已有本轮更早的 release 原生宿主实测支撑：`cargo build --no-bundle --release` 的 `studio`（163.1s）与 `fieldnotes`（168.6s）均 `rc=0`、`NATIVE_LIB_SYNC mismatches=0`，且原生宿主 `custom-protocol` L4 闭环已运行这些二进制；`website/check.py --cli target/debug/ktpane` 也已实测 `target/debug/ktpane` 可执行并通过 `check_cli`。本轮提交的 86 个文件**不含任何 `.rs`、`Cargo.toml` 或 `Cargo.lock` 改动**（已用工作文件 blob SHA-1 与 index/HEAD 核对）。诊断记录存于 `target/reuse/cargo-dataless-diagnosis.json`（本地证据，不入库）。
