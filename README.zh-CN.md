<p align="center">
  <a href="https://ktpane.aporia.top/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset=".github/assets/hero-dark.svg">
      <img src=".github/assets/hero-light.svg" alt="KtPane — 用 Kotlin 精心构建桌面应用" width="100%">
    </picture>
  </a>
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-0d8a78" alt="许可证：Apache-2.0"></a>
  <a href="CHANGELOG.md"><img src="https://img.shields.io/badge/release-1.2.0--alpha.5-243b3d" alt="版本：1.2.0-alpha.5"></a>
  <a href="https://ktpane.aporia.top/components/"><img src="https://img.shields.io/badge/components-169-0d8a78" alt="组件数：169"></a>
  <a href="https://www.jetbrains.com/compose-multiplatform/"><img src="https://img.shields.io/badge/stack-Compose%20Wasm%20%2B%20Tauri%202-243b3d" alt="技术栈：Compose Wasm + Tauri 2"></a>
</p>

<p align="center">
  <b><a href="https://ktpane.aporia.top/">官网首页</a></b> ·
  <a href="https://ktpane.aporia.top/docs/">使用文档</a> ·
  <a href="https://ktpane.aporia.top/components/">组件目录</a> ·
  <a href="https://ktpane.aporia.top/layouts/">布局</a> ·
  <a href="https://ktpane.aporia.top/blocks/">区块</a> ·
  <a href="https://ktpane.aporia.top/themes/">主题</a> ·
  <a href="https://ktpane.aporia.top/templates/">模板</a> ·
  <a href="https://ktpane.aporia.top/sdk/">SDK</a> ·
  <a href="README.md">English</a>
</p>

---

**KtPane 让你用 Kotlin 构建桌面应用，并且每一个组件的源码都在你手里，可读、可改、随工程一起维护。** [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) 通过 Kotlin/Wasm 和 Skiko 在系统 WebView 中绘制界面，[Tauri 2](https://v2.tauri.app/) 管理原生窗口，并通过类型安全的 Kotlin SDK 暴露桌面能力。Kotlin 模块和依赖用 YAML 声明——**无需配置 Gradle**。组件体系本身**很大程度上参考了 [Panel UI](https://github.com/panel-ui/PanelUI) 和 [shadcn/ui](https://github.com/shadcn-ui/ui)**（详见[参考与致谢](#参考与致谢)）。

<p align="center">
  <img src="docs/ui-showcase.png" alt="KtPane UI 示例：左侧调整工作区设置，右侧实时预览效果" width="100%">
</p>
<p align="center"><sub>Compose UI 实时工作区预览（中文区域设置）——中文排版与输入是一等公民。可在<a href="https://ktpane.aporia.top/">组件目录</a>中切换强调色、密度与深浅外观。</sub></p>

## 为什么选择 KtPane

- 🧩 **组件源码属于工程，不是黑盒依赖。** `ktpane new` 和 `ktpane init` 会把 `ktpane-ui` 与 `ktpane-sdk` 作为本地源码模块直接放进你的工程。你可以直接读 Compose 实现、改主题令牌或改布局，然后随应用一起发布。
- 🎨 **语义化主题与密度令牌。** 用 `PaneColors`（`canvas`、`surface`、`ink`、`muted`、`line`、`accent`、`tint`、`danger`）和 `PaneMetrics`（圆角、间距、控件高度、内边距）定制外观，配合 `CompactPaneMetrics`、`PaneStyle` 和明暗主题。可以在[主题实验页](https://ktpane.aporia.top/themes/)里实时调整配色、字号、密度和圆角并复制 Kotlin 代码。
- ⚡ **桌面窗口里的顺畅反馈闭环。** `ktpane dev` 在同一桌面进程内编译并刷新 Kotlin 改动，编译失败时保留最后可用的页面。`ktpane dev --fast` 在修改已有应用源码时复用项目本地的 Kotlin/Wasm 编译器，遇到不支持的变更自动回退标准构建。
- 🪟 **真实的桌面能力，明确的权限边界。** 通过 `KtPane` 调用原生窗口、文件、对话框和剪贴板接口，返回类型化的 `DesktopResult`（`Ok`、`Failed`、`Unavailable`、`Denied`、`Cancelled`）。原生权限通过 Tauri ACL 和 `ktpane add` 按能力显式授予，绝不悄悄扩大。
- 📦 **声明式模块与可核对升级。** 模块用 YAML 声明，由 Kotlin Toolchain 和 Cargo 构建。CLI 内置全部模板可离线执行 `ktpane new`，用 `ktpane.lock` 记录框架文件，`ktpane upgrade` 写入前先检查本地改动与冲突。
- 🌏 **为中文输入和多文字离线显示而做。** 桌面宿主默认（`PaneFontMode.Default`）优先读取系统 UI 字体和匹配语言的系统 CJK 字体，回退到内置子集以及应用同源加载的 **156 个带 SHA-256 校验的离线字体包**——不访问 `fonts.gstatic.com`。正文与 `PaneEmojiPicker` 统一彩色 Emoji，支持 `locale` 切换 CJK 地区字形，并在 WKWebView 中测试过 macOS 拼音组词输入。

## 参考与致谢

**KtPane 的组件体系、视觉语言和目录组织很大程度上参考了 [Panel UI](https://github.com/panel-ui/PanelUI)（[官网](https://panelui.dev/)）与 [shadcn/ui](https://github.com/shadcn-ui/ui)（[官网](https://ui.shadcn.com/)）。** 在设计组件目录、API 形态、主题令牌与文档呈现方式时，我们深入研究和借鉴了这两个项目。两个上游项目均采用 **MIT 许可证**；KtPane 使用 Kotlin 为 Compose Multiplatform 独立实现，以 Apache-2.0 许可发布，**与这两个项目均无官方隶属或背书关系**。

### 具体参考了哪些方面

- **参考 [Panel UI](https://github.com/panel-ui/PanelUI)：**
  - **组件覆盖面与视觉语言** —— Panel UI 的 Web 目录（**72 个通用组件和 21 个图表**）是 KtPane 组件库的两张主要参照表之一，为控件组合方式、留白、圆角、密度和明暗配色处理提供了重要参照。
  - **组合式 API 优先于巨型参数列表** —— Panel UI 的 [Composition](https://panelui.dev/docs/web/composition)、[Command](https://panelui.dev/docs/web/components/command) 和 [Combobox](https://panelui.dev/docs/web/components/combobox) 理念（行为与外观分离、触发器可组合）影响了 `PaneCommand`、`PaneCombobox` 以及工作区基础部件的设计。
  - **表单语义与语义色令牌** —— 标签、描述、校验信息之间的明确关联以及语义化配色思路，启发了 `PaneFormField` 和 `PaneColors` / `PaneMetrics` 令牌模型。

- **参考 [shadcn/ui](https://github.com/shadcn-ui/ui)：**
  - **「源码开放、归使用者所有」的理念** —— shadcn/ui 让用户把组件源码拿进自己工程自由定制的思路，启发了 KtPane 把 `ktpane-ui` 源码直接放进生成工程的做法；本 README 简洁克制的版式也参考了 shadcn/ui 与 Panel UI 的 README 写法。
  - **目录分类与组件命名对照** —— [shadcn/ui 主目录](https://ui.shadcn.com/docs/components)的全部 **66 个条目**在 KtPane 中都有映射（例如 `Accordion → PaneAccordion`、`Alert → PaneAlert`、`DataTable → PaneDataTable`）。
  - **由基础组件拼装区块，以及可追溯的 Registry / CLI** —— shadcn/ui 的 Data Table、Sidebar 与 [Blocks](https://ui.shadcn.com/blocks)（由基础部件组合成完整页面、从成品能追到源码）启发了 KtPane 提供可复制合并 `App.kt` 的[区块栏目](https://ktpane.aporia.top/blocks/)；shadcn/ui 的 [Registry](https://ui.shadcn.com/docs/registry/registry-item-json) 与 [CLI](https://ui.shadcn.com/docs/cli)（声明依赖、安装前可看差异）启发了我们的离线清单与 `ktpane add --dry-run` 预览流程——同时针对桌面场景调整为权限显式授予，不会因为引入区块就自动扩大权限。

### 数字对照

官网的[组件对照表](https://ktpane.aporia.top/docs/component-map/)对照了 Panel UI Web（72 个组件 + 21 个图表）与 shadcn/ui（66 个条目）共 **159 条目录映射**，去重后对应 **126 个 KtPane 组件**；KtPane 另有 **43 个**面向桌面工作区、编辑器、布局和展示的组件，合计官网目录中的 **169 个组件**。这里的对照只按常见用途建立索引；Kotlin 参数签名、状态管理和平台行为以 KtPane 自己的 API 为准，见各[组件详情页](https://ktpane.aporia.top/components/)。详细差距分析见 [docs/component-gaps.md](docs/component-gaps.md)，映射源码见 [website/comparison.py](website/comparison.py)。

## 快速开始

环境要求：生成的桌面工程需要 Rust 和 Cargo **1.92+**（单独编译 CLI 需要 **1.89+**）、你所在操作系统的 [Tauri 开发依赖](https://v2.tauri.app/start/prerequisites/)，以及打包时所需的 Tauri CLI 2。

克隆本仓库，把 `ktpane` CLI 安装到 Cargo 的 `bin` 目录（请确保该目录已加入 `PATH`）：

```sh
git clone https://github.com/ktpane/ktpane.git
cd ktpane
cargo install --locked --path .
```

在仓库同级目录创建一个独立工程，检查环境并在原生桌面窗口中启动：

```sh
ktpane new ../hello --id dev.example.hello
cd ../hello
ktpane doctor
ktpane dev
```

建议先试试这三件事：

1. **修改原生窗口标题。** 在应用里输入新标题并点击 **Set window title**——按钮会在 Kotlin 协程里调用 `KtPane.window.setTitle(...)`，直接改变系统标题栏。
2. **修改并保存 `webApp/src/App.kt`。** Kotlin 编译成功后界面在同一桌面进程中刷新；如果编译失败，最后可用的页面会保持可见，修好再保存即可。
3. **试试浏览器预览。** 按 Ctrl+C 退出 `dev`，运行 `ktpane preview` 并打开终端打印的本地地址。在纯浏览器中调用桌面命令会返回 `DesktopResult.Unavailable`，而不是静默失败。

> 首次构建可能会下载 Kotlin Toolchain 0.15.0、JDK、pnpm 和工程依赖。构建时 CLI 会执行项目的包装脚本和 Cargo 构建脚本，请只在可信工程中运行。

## 代码示例

生成工程的 `webApp/src/App.kt` 直接使用标准 Compose 和 `dev.ktpane.ui.*` 组件，颜色令牌来自 `LocalPaneColors`：

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val title = rememberTextFieldState("KtPane Studio")
    var pinned by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready") }

    PaneTheme {
        Box(
            Modifier.fillMaxSize().background(LocalPaneColors.current.canvas),
            contentAlignment = Alignment.Center,
        ) {
            PaneCard(Modifier.padding(24.dp).widthIn(max = 420.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaneText("Workspace settings")
                    PaneTextField(state = title, label = "Window title")
                    PaneSwitch(checked = pinned, label = "Pin window", onCheckedChange = { pinned = it })
                    PaneButton(text = "Apply title", onClick = {
                        scope.launch {
                            status = when (val result = KtPane.window.setTitle(title.text.toString())) {
                                is DesktopResult.Ok -> "Updated"
                                is DesktopResult.Failed -> result.message
                                DesktopResult.Unavailable -> "Unavailable in browser preview"
                                DesktopResult.Denied -> "Permission denied"
                                DesktopResult.Cancelled -> "Cancelled"
                            }
                        }
                    })
                    PaneBadge(text = status)
                }
            }
        }
    }
}
```

用 `PaneStyle` 和 `PaneColors` 在局部调整密度与主题，无需改动组件内部实现：

```kotlin
import androidx.compose.ui.graphics.Color
import dev.ktpane.ui.*

// 在 @Composable 函数中：
PaneTheme(colors = LightPaneColors.copy(accent = Color(0xFF3B6CF6))) {
    PaneStyle(CompactPaneMetrics) {
        // 子组件自动继承紧凑间距、32.dp 控件高度和 6.dp 圆角。
    }
}
```

## 组件

官网提供 **[169 个组件](https://ktpane.aporia.top/components/)**，覆盖桌面通用控件、工作台布局、图表和 AI 对话界面。每个组件都有实时 Compose 预览、多场景示例、带默认值的参数签名表和可复制的 Kotlin 代码。部分代表组件：

- **按钮与操作：** `PaneButton`、`PaneIconButton`、`PaneButtonGroup`、`PaneToggle`、`PaneToggleGroup`、`PaneProgressButton`、`PaneChip`、`PaneMenu`、`PaneMenubar`、`PaneContextMenu`
- **表单与输入：** `PaneForm`、`PaneFormField`、`PaneTextField`、`PaneTextArea`、`PanePasswordField`、`PaneSearchField`、`PaneInputOTP`、`PaneSelect`、`PaneMultiSelect`、`PaneCombobox`、`PaneCommand`、`PaneCheckbox`、`PaneRadioGroup`、`PaneSwitch`、`PaneSlider`、`PaneDatePicker`、`PaneColorPicker`
- **数据与展示：** `PaneCard`、`PaneDataTable`、`PaneTable`、`PaneSortable`、`PaneList`、`PaneTree`、`PaneBadge`、`PaneAvatar`、`PaneKbd`、`PaneEmpty`、`PaneStat`、`PaneRichText`、`PaneMarkdown`、`PaneCodeBlock`、`PaneCarousel`
- **浮层与反馈：** `PaneDialog`、`PaneAlertDialog`、`PaneDrawer`、`PaneSheet`、`PanePopover`、`PaneTooltip`、`PaneHoverCard`、`PaneAlert`、`PaneToastHost`、`PaneProgress`、`PaneSkeleton`、`PaneSpinner`
- **布局与导航：** `PaneScaffold`、`PaneWorkspace`、`PaneMasterDetail`、`SplitPane`、`AdaptivePane`、`PaneMultiSplit`、`PaneGrid`、`PaneTabs`、`PaneDocumentTabs`、`PaneAccordion`、`PaneBreadcrumb`、`PanePagination`、`PaneSidebar`、`PaneNavRail`、`PaneNavigationMenu`、`PaneSteps`
- **工作台、AI 与媒体：** `PaneComposer`、`PaneMessage`、`PaneMessageScroller`、`PaneBubble`、`PaneCitations`、`PaneAttachment`、`PaneEmojiPicker`、`PanePrompt`、`PaneModelPicker`、`PaneThinkingOrbs`、`PaneTrace`、`PaneAsyncImage`、`PaneMediaGallery`、`PaneImageViewer`、`PaneVideoPreview`
- **图表与可视化：** `PaneLineChart`、`PaneBarChart`、`PaneAreaChart`、`PanePieChart`、`PaneDonutChart`、`PaneScatterChart`、`PaneRadarChart`、`PaneHeatmapChart`、`PaneSankeyChart`、`PaneTreemapChart`、`PaneCandlestickChart`、`PaneLiveLineChart`——另有 [`/charts/`](https://ktpane.aporia.top/charts/) 的 **23 个图表页面**

还可以浏览：[布局实验室](https://ktpane.aporia.top/layouts/)（7 个可调容器宽度的交互布局）、[区块](https://ktpane.aporia.top/blocks/)（6 个可整体复制 `App.kt` 的应用页面组合）、[主题](https://ktpane.aporia.top/themes/)（强调色、密度、圆角与字号）和 [Kotlin SDK 手册](https://ktpane.aporia.top/sdk/)（10 页，含权限变更预览）。

## 选择适合的模板

每个应用需要一个新目录或空目录。项目名由 1–64 个小写英文字母、数字或连字符组成，以字母开头、字母或数字结尾。

| 创建命令 | 你会得到什么 |
| --- | --- |
| `ktpane new hello --template minimal` | 修改原生窗口标题的输入框与按钮。省略 `--template` 时的默认模板。 |
| `ktpane new studio --template desktop` | 可拖动的分栏分隔条、主题切换和实时编辑预览。 |
| `ktpane new notes --template editor` | 文本编辑、打开 / 另存为，以及带未保存内容关闭时的确认。默认启用 `documents` 权限。 |
| `ktpane new gallery --template showcase` | 离线组件目录 Showcase，适合在系统 WebView 中复查交互与回归测试。 |

在 [`/templates/`](https://ktpane.aporia.top/templates/) 可以在线对比各个模板。

## 接入现有工程

如果已经有包含顶层 `wasm-js/app` 模块的 Kotlin Toolchain 工程，可以先预览变更再写入（只有一个符合条件的模块时可省略 `--module`）：

```sh
ktpane init --module webApp --dry-run
ktpane init --module webApp
ktpane dev
```

`init` 保留你的 Kotlin 入口，加入本地 UI 和 SDK 模块、字体与许可、Tauri 宿主及运行时文件，并在 `ktpane.toml` 中记录所选模块。如果无法安全修改 YAML 或发现文件冲突，命令会停止并说明原因。

## 按需启用桌面权限

只为本地 `main` 窗口授予真正用到的能力。每条命令都支持 `--dry-run` 预览权限变更，修改后需重新构建宿主才能生效。

```sh
ktpane add documents --dry-run
ktpane add documents
```

| 命令 | 授予的权限 |
| --- | --- |
| `ktpane add documents` | 通过系统文件选择器打开和另存 UTF-8 文本（`ktpane_open_text`、`ktpane_save_text_as`）。 |
| `ktpane add dialog` | 显示系统消息框和确认框。 |
| `ktpane add clipboard` | 读取或写入系统剪贴板中的纯文本。 |

修改窗口标题已包含在默认宿主权限中。`PaneFontMode.Default` 使用的字体宿主命令由模板与升级流程增量合并。自定义 Rust 命令见 [SDK 指南](docs/sdk.md)（[扩展示例](examples/custom-command/README.md)）和关闭状态监听说明。

## 常用命令

在应用目录内运行，或用全局参数 `--project PATH` 指定工程目录。同一个工程同一时刻只运行一个构建或监听任务。

| 命令 | 作用 |
| --- | --- |
| `ktpane new <目录> [--template …]` | 从 CLI 内置文件离线生成独立工程。 |
| `ktpane init [--module …]` | 为现有 Kotlin Toolchain `wasm-js/app` 模块添加 Tauri 宿主，不替换 `App.kt`。 |
| `ktpane doctor [--build]` | 检查本地工具、工程来源、升级冲突和打包配置。 |
| `ktpane dev [--fast] [--no-watch]` | 监听 Kotlin、资源和宿主文件；保存后刷新页面，宿主变更在正常退出后重建。 |
| `ktpane preview` | 在本机回环地址提供带自动刷新的浏览器预览（无桌面能力）。 |
| `ktpane web` | 编译 Debug 前端资源到 `build/ktpane/web/` 后退出。 |
| `ktpane build [--no-bundle]` | 编译 Release 前端和桌面可执行文件；除非传 `--no-bundle`，否则继续调用 Tauri 打包。 |
| `ktpane add <能力>` | 为本地 `main` 窗口授予 `documents`、`dialog` 或 `clipboard`（支持 `--dry-run`）。 |
| `ktpane upgrade [--dry-run]` | 对照已安装 CLI 的框架文件、`ktpane.lock` 和本地改动；只应用不冲突的更新。 |
| `ktpane clean [--dry-run]` | 清理暂存的 KtPane 网页资源，保留 Kotlin 缓存和 Rust 构建产物。 |

几个使用要点：

- **原生重启前先正常关闭窗口。** 当终端提示 `Native changes pending` 时，正常退出窗口让 CLI 在保留工作进度的前提下重建；Ctrl+C 会直接终止会话。
- **前端刷新默认会重置内存状态。** 需要跨刷新保留的字段用 [`rememberDevSnapshot`](docs/ui.md) 登记；Notes 模板会自动恢复草稿、选区、主题、字号和分栏宽度。
- **核对构建产物与升级。** Release 构建会把各文件的 SHA-256 写入 `build/ktpane/release-assets.json`。执行 `ktpane upgrade` 前先完整备份（自定义入口或冲突改动会中止升级而不是被覆盖）；打包格式在 `src-tauri/tauri.conf.json` 的 `bundle.targets` 中配置。

更深入的说明：[使用设计与 `--fast` 调优](docs/usage.md) · [SDK 与关闭保护](docs/sdk.md) · [UI 组件与字体](docs/ui.md) · [架构说明](docs/desktop-tooling.md) · [本地打包 CLI](docs/packaging.md)

## 项目状态与平台支持

当前版本：**`1.2.0-alpha.5`**（见[更新日志](CHANGELOG.md)）。项目仍在积极开发中，预览版本之间 API 和模板可能调整。

- **macOS（Apple 芯片）** —— 主要开发与验证平台。已实测生成独立工程、窗口标题 IPC、同一进程内刷新前端、构建 `.app`，并在[输入法对照台](docs/ui-and-ime.md)的 Compose 输入框中手动验证过拼音输入。
- **Linux ARM64** —— 在隔离的 Debian 桌面中安装过 Notes 的 `.deb`，断网通过真实 GTK 文件选择器验证过取消、打开、另存为和再次读取（安装包结果来自 1.0 基线）。
- **Windows** —— 仍处于实验阶段；Windows 桌面运行、macOS 系统文件选择器交互以及跨缩放比例的输入法候选窗定位尚未完成实机验证。详见[兼容范围](docs/compatibility.md)、[验证记录](docs/verification.md)和[路线图](docs/roadmap.md)。
- **字体边界** —— 宿主系统字体提取已在 macOS 通过 CoreText 单元测试；端到端桌面 `invoke` 路径目前用模拟桥验证（尚未在真实启动的桌面窗口中对照），Windows/Linux 的字体目录扫描未在实机验证。详见[字体指南](docs/fonts.md)。
- **示例工程** —— [Fieldnotes 与 Studio](examples/workbench/README.md) 使用隔离的本地中继和本机 Harness SDK 进程，回显回复确定可复现，不访问公网、不调用付费模型。早期基线记录：[1.1.0-rc.1](docs/rc-1.md)、[alpha.3 验收记录](docs/alpha3-1.2.md)。

## 参与贡献与社区

欢迎各种形式的贡献——问题反馈、组件提议、文档修正和代码。

- **[贡献指南](CONTRIBUTING.md)** —— 环境搭建、本地检查命令（`cargo test --locked`、`node --test tests/compose-ime.test.mjs`、站点检查）、分层边界与验收标准。
- **[行为准则](CODE_OF_CONDUCT.md)** —— 社区行为规范与私密举报方式。
- **[报告问题](https://github.com/ktpane/ktpane/issues/new?template=bug_report.yml)** · **[提出新功能](https://github.com/ktpane/ktpane/issues/new?template=feature_request.yml)** —— 已启用 issue 模板；目前未开启 Discussions，使用疑问和想法也欢迎直接发 issue。
- **[AGENTS.md](AGENTS.md)** —— 我们关于复刻取证、分层归属和证据分级（L0–L5）的工作约定。CI（`.github/workflows/verify.yml`）目前通过手动 `workflow_dispatch` 触发。

## 安全

安全漏洞请通过 [GitHub 私密漏洞报告](https://github.com/ktpane/ktpane/security/advisories/new) **私下上报**，不要发在公开 issue 中。受支持版本、报告范围与桌面权限模型见 [SECURITY.md](SECURITY.md)。

## 许可证

KtPane 自有代码采用 [Apache-2.0](LICENSE) 许可。Kotlin 包装脚本与字体许可详见 [NOTICE](NOTICE)，离线文字包来源记录见[字体来源清单](docs/fonts-provenance.json)。

[Panel UI](https://github.com/panel-ui/PanelUI) 与 [shadcn/ui](https://github.com/shadcn-ui/ui) 均为 MIT 许可的开源项目，是本项目独立的设计灵感来源——详情见[参考与致谢](#参考与致谢)。
