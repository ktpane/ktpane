# KtPane 桌面应用框架规划

2026-12-18 · 个人项目 · 暂定名 KtPane · Rust CLI · [使用方式与首版功能](usage.md)

当前实现见[运行说明](../README.zh-CN.md)和[验证记录](verification.md)。下文保留前期调研与目标设计。现有开发模式由 CLI 启动本地预览和源码监听，发布模式用 Cargo 编译嵌入资源的应用，再按配置调用 Tauri CLI 打包。

**KtPane 以 TAURI® 2 为桌面宿主，以 Compose Multiplatform Web（Kotlin®/Wasm）实现 UI。** Tauri 启动原生进程，管理窗口、系统 WebView、权限和进程间通信（IPC）。WebView 加载 Wasm，Compose 通过 `ComposeViewport` 绘制界面。KtPane 提供 Kotlin SDK、宿主适配和构建工具。CLI 是开发入口，最终用户运行打包后的桌面应用。

**体验对标 Tauri + Expo Web + PanelUI。** 在 CMP 层提供 [KtPane UI](ui.md)，优先解决响应式分栏、桌面文本输入和焦点管理。Rust CLI 负责开发时的构建与刷新。建议组件库可单独引入，保留已有 Compose 项目的接入方式。详见 [KtPane UI 目标与中文输入验证](ui-and-ime.md)。

建议用文本编辑器做第一次验收。桌面窗口里能输入中文，调用系统对话框保存文件，取消保存时保留内容，并正确显示权限错误。可在普通浏览器中复用同一份 UI 做对照，浏览器端通过下载导出文本。

## 构建与依赖管理

Kotlin 侧采用 [Kotlin Toolchain（原 Amper）](https://blog.jetbrains.com/amper/2026/06/kotlin-toolchain-0-11/)。新项目由 `project.yaml` 列出模块，各模块用 `module.yaml` 声明依赖和编译设置。提交 `kotlin` 和 `kotlin.bat` 固定项目工具链版本。默认构建不生成 Gradle 文件、不调用 Gradle，也不要求安装 KtPane Gradle 插件。已有 Gradle 项目的迁移需要另行设计，`init` 不自动改写现有构建。

| 范围 | 配置和工具 | 输出 |
| --- | --- | --- |
| Compose UI 和 Kotlin SDK | Kotlin Toolchain，应用模块选 `wasm-js/app` | 含 `index.html`、`.mjs`、应用 Wasm、Skiko 及依赖资源的静态目录 |
| 桌面宿主和插件 | `src-tauri/Cargo.toml`、Cargo | Rust 宿主及原生扩展 |
| 桌面应用分发 | `src-tauri/tauri.conf.json`、Tauri CLI | 嵌入静态资源的应用和平台安装包 |
| 开发工作流 | Rust 编写的 KtPane CLI | 生成和接入工程、启用桌面能力、调度构建、校验产物、启动窗口和诊断错误 |

建议先锁定 [Kotlin Toolchain 0.15.0](https://github.com/JetBrains/kotlin-toolchain/releases/tag/v0.15.0)，[默认版本](https://github.com/JetBrains/kotlin-toolchain/blob/v0.15.0/sources/frontend-api/src/org/jetbrains/amper/frontend/schema/DefaultVersions.kt)为 Kotlin 2.5.0 和 Compose 1.13.0。工具链仍处于 [Alpha](https://kotlinlang.org/docs/multiplatform/kotlin-toolchain.html)，升级时用同一个最小工程回归构建和桌面启动。

对应的 `webApp/module.yaml` 可按 [JetBrains 的 Compose Wasm 示例](https://github.com/JetBrains/kotlin-toolchain/blob/v0.15.0/sources/test-integration/test-projects/wasm-js-app-with-compose/module.yaml) 声明。

```yaml
product: wasm-js/app

dependencies:
  - $compose.foundation
  - $compose.material3

settings:
  compose: enabled
```

### 本机验证

2026-12-18 在 macOS ARM64 的独立临时工程里，用上面的模块配置、一个包含 `webApp` 的 `project.yaml` 和一个 `ComposeViewport` 计数按钮验证了 Release 构建。项目包装脚本使用 0.15.0，全局命令保留 0.12.0。

- `./kotlin build -m webApp --variant release` 构建成功。工程没有 Gradle 文件，构建日志显示工具链调用 pnpm 安装依赖，并用 JDK 25 运行 Kotlin 编译器和链接器，未见 Gradle 调用。
- 产物在 `build/tasks/_webApp_buildWasmJsAppWasmJsRelease/`，包含 HTML、MJS、Wasm、`composeResources/` 和 `vendors/`。入口脚本均存在，应用及 Skiko 两个 Wasm 文件均通过 Node.js 的 `WebAssembly.validate`。
- 验证范围到 Web 产物。Tauri 窗口渲染、IPC 和安装包尚未验证。该输出目录是当前版本的观测结果，框架配置应避免直接依赖内部任务名。

### 与 Tauri 的连接

[Wasm Web 应用指南](https://kotlin-toolchain.org/0.15/user-guide/product-types/wasm-js-app/)说明该目标用 `build` 生成网页资源，`package` 不适用。工具链可处理 Kotlin 库的传递 npm 依赖，尚不支持在应用中直接声明任意 npm 包。首个 IPC 用例可通过 [Tauri 提供的全局 JS API](https://v2.tauri.app/develop/calling-rust/#basic-example) 和 Kotlin/Wasm 互操作调用 Rust。此方案需要启用 `withGlobalTauri`，限于应用自带页面，按窗口约束命令权限。后续如需单独打包 JS 适配层，再评估 npm 工作流。

## 名称和个人仓库

| 候选 | 公开检索结果 | 建议 |
| --- | --- | --- |
| [Kauri](https://github.com/search?q=kauri+in%3Aname+fork%3Afalse+is%3Apublic&type=repositories) | GitHub 331 条名称检索结果里，42 个仓库短名忽略大小写后完全一致。另有同方向的 Stream29/kauri-demo、[同名 CLI](https://github.com/mhashim6/kauri) 和 [npm 包](https://registry.npmjs.org/kauri) | 保留为本地目录名即可 |
| [KTauri](https://github.com/search?q=ktauri+in%3Aname+fork%3Atrue&type=repositories) | GitHub 仓库名含 fork 的查询为 0。未找到同名公开包 | 能表达技术组合，但直接拼入上游完整词标，不建议用作独立产品名 |
| [KtPane](https://github.com/search?q=ktpane+in%3Aname+fork%3Atrue&type=repositories) | 唯一模糊命中是 `fkasap/Ktpanel2`。未找到精确同名仓库或包 | 首选。Kt 指 Kotlin，pane 指窗格，命令用 `ktpane` |
| [WasmPane](https://github.com/search?q=wasmpane+in%3Aname&type=repositories) | GitHub 仓库名查询为 0 | 若后续希望服务其他 Wasm 前端，可选这个名称 |

[上游商标指南](https://tauri.app/about/trademark/)对将词标及明显变体用于独立产品名有限制。插件和模板另有命名约定，不能直接推及整个工具。建议使用独立品牌，在简介中说明技术关系与非官方身份。

本次用已登录的个人账号查询 `ic-timon/kauri`、`ic-timon/ktauri`、`ic-timon/ktpane`、`ic-timon/wasmpane` 均返回 404。KTauri 和 KtPane 均查过 npm、crates.io、Homebrew 主仓库、[Maven Central](https://central.sonatype.com/solrsearch/select?q=ktpane&rows=20&wt=json) 和 [Gradle Plugin Portal](https://plugins.gradle.org/search?term=ktpane)。结果仅反映当日公开记录，未保留名称，也未进行商标清查。

## Stream29 的 Kauri 做到了哪一步

核查的是 [主分支 bf37b6e](https://github.com/Stream29/kauri-demo/tree/bf37b6e182b53e997ba036d357e4f88ed21d5234) 的源码和 [0.1.0 预发布](https://github.com/Stream29/kauri-demo/releases/tag/0.1.0) 的构建记录。两份证据对应不同提交。本次没有执行第三方应用。

| 层次 | 源码和发布物能确认的内容 | 对本项目的启发 |
| --- | --- | --- |
| 桌面宿主 | [窗口实现](https://github.com/Stream29/kauri-demo/blob/bf37b6e182b53e997ba036d357e4f88ed21d5234/framework/src/nativeMain/kotlin/dev/kauri/framework/WebViewWindow.kt)用 Kotlin/Native 对接各系统 WebView，限制同一时刻一个活动窗口 | 这条路线需要自己维护窗口和平台生命周期。我们用现成 Tauri 宿主 |
| 资源和通信 | [应用入口](https://github.com/Stream29/kauri-demo/blob/bf37b6e182b53e997ba036d357e4f88ed21d5234/app/desktop/src/nativeMain/kotlin/dev/kauri/host/Main.kt)用 Ktor 在本机随机端口提供内嵌资源，核验来源和会话凭据。[共享接口](https://github.com/Stream29/kauri-demo/blob/bf37b6e182b53e997ba036d357e4f88ed21d5234/app/shared/src/commonMain/kotlin/dev/kauri/api/DesktopService.kt)通过 kRPC 支持系统信息、笔记读写和 Flow 事件 | 借鉴 Kotlin 调用方式，优先复用 Tauri IPC。发布版无需为此额外启动 Ktor |
| 开发工具 | 有应用启动参数、测试模式、[构建与发布脚本](https://github.com/Stream29/kauri-demo/blob/bf37b6e182b53e997ba036d357e4f88ed21d5234/scripts/release-all-mac.sh)。未发现面向第三方工程的通用创建、接入、诊断 CLI | 做一个能接入已有项目、能诊断错误的工具 |
| 交付 | 0.1.0 有 macOS ARM64、Windows x64、Linux x64 和 ARM64 四个压缩包。附件 `VALIDATION.txt` 和 `BUILD-INFO.txt` 记录了 macOS 非 GUI 测试，GUI 未执行，Windows 和 Linux 只到编译、链接及产物检查 | 分开记录能编译、能启动、能交互、能安装四项结果 |

作者还用它做了 [FeedReader](https://github.com/Stream29/FeedReader)。这个项目可以参考其应用场景和验证方法。Kauri 主仓库本次未找到明确的项目许可证，按 [GitHub 的许可说明](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository) 规划独立实现，不复制源码。

## 现有工具还缺什么

[Enaium 的配置](https://github.com/Enaium/tauri-kotlin-multiplatform/blob/66b0f5a18b625d9c43fa0323fb824a42e7800665/src-tauri/tauri.conf.json)已经用 Gradle 启动开发服务、构建 Wasm，再由 [Kotlin 代码](https://github.com/Enaium/tauri-kotlin-multiplatform/blob/66b0f5a18b625d9c43fa0323fb824a42e7800665/src/composeApp/src/webMain/kotlin/cn/enaium/tauri/Greeting.kt)调用 Rust 的 `greet`。[krine-launcher](https://github.com/mani1232/krine-launcher/blob/master/composeApp/bridge/tauri.conf.json)也用了类似配置。两者都写死了 8080，而 [Kotlin 开发服务器](https://kotlinlang.org/docs/multiplatform/build-and-run-kmp.html)在端口被占时可能改用另一个端口。这时桌面窗口可能连到无关服务。

本机在 macOS ARM64 临时目录用 npm 版 [官方脚手架](https://v2.tauri.app/start/create-project/) 和 [Tauri CLI](https://v2.tauri.app/reference/cli/) 做了以下检查，未编译示例、启动窗口或构建安装包。

| 实测操作 | 结果 | 工具设计 |
| --- | --- | --- |
| `create-tauri-app --template compose` | 退出码 1，模板列表没有 Compose。npm 包版本 4.7.5，命令自报 4.8.0 | 自带固定版本的 Kotlin 工程模板 |
| `tauri init --ci` 指定 Gradle 钩子、开发地址和产物目录 | 2.13.1 生成 `src-tauri`，四个配置字段均与输入一致 | 复用官方初始化，校验应用标识、权限和资源目录 |
| 在已有 `src-tauri` 的目录换应用名再初始化 | 告警后退出码仍为 0，配置 SHA-256 未变。[源码](https://github.com/tauri-apps/tauri/blob/tauri-cli-v2.13.1/crates/tauri-cli/src/init.rs#L197-L207)也有这个分支 | 提前列出冲突，完成后检查文件内容，不默认使用 `--force` |
| 对比省略钩子参数与显式传空字符串 | 前者生成 `npm run dev` 和 `npm run build`，后者不生成这两个钩子 | 由 KtPane CLI 调度 Kotlin Toolchain 时显式置空，避免重复构建和递归调用 |

## Rust CLI 与宿主分工

CLI 确定用 Rust 实现，作为独立的 `ktpane` 开发工具分发。运行时由应用自己的 Tauri 宿主管理窗口和原生能力，最终用户不需要安装 KtPane CLI。命令、模板、SDK 接口和验收场景统一维护在[使用设计](usage.md)中，当前各项验收状态见[验证记录](verification.md)。

```text
构建时    ktpane（Rust）→ Kotlin Toolchain → Web 静态资源 → Tauri CLI + Cargo → 桌面应用包

运行时    Tauri 宿主 → 系统 WebView → Compose UI
          Compose UI → Kotlin SDK → Tauri IPC → Rust 命令 → 系统对话框与文件读写
```

建议首版使用 [Tauri CLI 的 Cargo 入口](https://v2.tauri.app/reference/cli/)。前期初始化验证使用了 npm 版 CLI，下面的 Rust 调度方式尚需实测。遇到已有构建钩子先说明冲突，不自动覆盖。

| 入口 | KtPane 负责 | 复用的工具 |
| --- | --- | --- |
| `doctor` | 区分环境问题、项目配置问题和未验证的运行能力 | Kotlin 包装脚本版本、Rust 和 Cargo 版本、工程内的 `cargo tauri info` |
| `new` / `init` | 选择目标模块、预览变更、写入配套 SDK 与宿主适配文件、检查结果 | Kotlin Toolchain 模板和 Tauri 宿主配置 |
| `add documents` | 只在受管的应用主窗口配置中加入两个受限命令的许可 | Tauri 命令权限与窗口能力配置 |
| `dev` | 校验调试资源，监听 Kotlin 和资源文件，编译成功后切换页面 | `./kotlin build -m webApp`，再运行 `cargo tauri dev`，由 Tauri 监听宿主改动 |
| `build` | 校验本轮发布资源和最终产物，报告真实路径与签名状态 | `./kotlin build -m webApp --variant release`，再运行 `cargo tauri build` |

建议将调试与发布资源隔离，校验成功后同步到各自的固定目录，避免 Tauri 配置依赖 Kotlin Toolchain 内部输出路径。例如发布目录取项目根的 `build/ktpane/release`，相应 `frontendDist` 为 `../build/ktpane/release`。开发时通过 `--config` 指向调试目录，省略 `devUrl`，使用 [Tauri 内置静态服务器](https://github.com/tauri-apps/tauri/blob/tauri-cli-v2.13.1/crates/tauri-cli/src/dev.rs#L237-L268)。源码监听与重新编译由 KtPane 负责，整页刷新不保留 Compose 状态。

## SDK 和权限的验证重点

1. **从界面到原生调用。** 用 [Wasm 的 JS 互操作](https://kotlinlang.org/docs/wasm-js-interop.html) 调用 [Tauri 命令](https://v2.tauri.app/develop/calling-rust/)。先验证修改原生窗口标题，再验证文件对话框、返回值、取消和错误。浏览器缺少宿主时显式返回能力不可用。
2. **在宿主验证权限。** 按 [Tauri 官方说明](https://v2.tauri.app/security/capabilities/)，普通应用命令注册后默认可供所有窗口调用。建议用 `AppManifest::commands` 配合命令许可和窗口能力配置，限制到本地 `main` 窗口。在未启用、未授权窗口和远端页面分别验证调用被拒绝，包括绕过 Kotlin SDK 直接请求 IPC 的场景。文件路径只由原生对话框确定。
3. **按平台补验证。** macOS 用 WKWebView，Windows 用 WebView2，Linux 用 WebKitGTK。分别记录 [WebView 版本](https://v2.tauri.app/reference/webview-versions/)和 [WasmGC 等运行要求](https://kotlinlang.org/docs/wasm-faq.html)。能启动 GUI 并完成保存操作后才标记对应组合可用。签名、公证、自动更新另列。

JetBrains 已有 [Tauri API 绑定源码](https://github.com/JetBrains/kotlin-wrappers/tree/master/kotlin-tauri-apps-api)，但本次核对的 [2026.12.2-2.13.0 发布元数据](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin-wrappers/kotlin-tauri-apps-api/2026.12.2-2.13.0/kotlin-tauri-apps-api-2026.12.2-2.13.0.module)只有 common 和 JS 变体。接入前需用 `wasmJs` 实际编译验证。首版先封装用例所需的少量接口，暂缓全量绑定生成、独立 Gradle 插件和自研窗口框架。

## GitHub 发布草案

- 采用单仓库管理。Rust CLI 放在 `src/`，框架模块位于 `kotlin/` 和 `runtime/`，模板、示例和文档分别位于 `templates/`、`examples/` 和 `docs/`。
- 简介草案为「A desktop application framework with a TAURI host and a Compose Multiplatform UI running on Kotlin/Wasm.」
- 首次公开前确认名称、可见性和许可证。README 标出非官方关系、真实可跑命令、录屏、验证过的平台组合和已知限制。打包、签名和发布状态单列。

TAURI is a trademark of [The Tauri Programme within the Commons Conservancy](https://tauri.app/).
