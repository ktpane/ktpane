# KtPane

[English](README.md) · 简体中文 · [官网](https://ktpane.aporia.top/) · [组件目录](https://ktpane.aporia.top/components/)

KtPane 让你用 Kotlin 开发桌面应用。[Tauri 2](https://v2.tauri.app/) 管理原生窗口和系统 WebView，[Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) 通过 Kotlin/Wasm 和 Skiko 绘制界面。应用从 Kotlin SDK 调用桌面功能。Rust CLI 负责调度 Kotlin Toolchain 和 Cargo，Kotlin 模块和依赖用 YAML 声明，无需配置 Gradle。

**KtPane 1.2.0-alpha.3** 是[本地预览版](docs/alpha3-1.2.md)。[Fieldnotes 与 Studio](examples/workbench/README.md) 分别连接四个隔离 Nostr 中继和本机官方 Harness 进程。Studio 默认由本机测试服务回显文件和输入，用来核对实际传输与恢复。浏览器回放单独保留，操作不会发到公网或调用付费模型。[1.1.0-rc.1](docs/rc-1.md) 保留为迁移基线。主要验证平台为 Apple 芯片的 macOS。Linux ARM64 的桌面安装记录来自 1.0，Windows 仍处于实验阶段。详见[兼容范围与升级说明](docs/compatibility.md)和[验证记录](docs/verification.md)。

![KtPane UI 示例，左侧调整工作区设置，右侧实时预览效果](docs/ui-showcase.png)

## 运行第一个应用

生成的桌面工程需要 Rust 和 Cargo 1.92 或更高版本。单独编译 CLI 需要 Rust 1.89 或更高版本。请先准备 [Tauri 所需的平台开发工具](https://v2.tauri.app/start/prerequisites/)。生成应用包时还需要 Tauri CLI 2。

在本仓库根目录执行以下命令。第一条会把 CLI 安装到 Cargo 的可执行文件目录，请确保该目录已加入 `PATH`。新应用 `hello` 将与本仓库放在同一层目录。

```sh
cargo install --locked --path .
ktpane new ../hello --id dev.example.hello
cd ../hello
ktpane doctor
ktpane dev
```

1. 输入一个新标题，点击 **Set window title**，观察系统窗口标题栏。打开[最小示例源码](templates/minimal/webApp/src/App.kt)，可以看到按钮如何在 Kotlin 协程里调用 `KtPane.window.setTitle(...)`。
2. 修改 `webApp/src/App.kt` 里的 `Hello, KtPane` 并保存。Kotlin 编译成功后，桌面进程保持运行，窗口中的页面会自动刷新。编译失败时旧页面仍然可用，修复错误后再保存即可。
3. 按 Ctrl+C 退出 `dev`，再运行 `ktpane preview`。从浏览器打开终端显示的本地地址，试试同一套 UI。此时调用桌面命令会返回 `DesktopResult.Unavailable`。

`new` 从 CLI 内置文件生成独立工程，生成后可以脱离本仓库开发。首次构建可能会下载 Kotlin Toolchain 0.15.0、JDK、pnpm 和工程依赖。构建时 CLI 会执行项目里的 Kotlin 包装脚本和 Cargo 构建脚本，请只在可信工程中运行。

## 选择适合的起点

每个应用使用一个新目录或空目录。项目名由 1 到 64 个小写英文字母、数字或连字符组成，以字母开头，以字母或数字结尾，例如 `my-app`。

| 创建命令 | 可以试什么 |
| --- | --- |
| `ktpane new hello --template minimal` | 从一个输入框和按钮开始，修改原生窗口标题。省略 `--template` 时使用此模板。 |
| `ktpane new studio --template desktop` | 拖动分隔条、改变窗口宽度、切换主题，边编辑边看预览。 |
| `ktpane new notes --template editor` | 编辑笔记、打开文本、另存为，试试关闭带未保存内容的窗口。已启用 `documents` 权限。 |

日常查组件、试交互和复制代码请用[官网目录](https://ktpane.aporia.top/components/)。需要离线浏览或在系统 WebView 中复查时，可运行 `ktpane new gallery --template showcase`，再进入 `gallery` 运行 `ktpane dev`。已有 Showcase 工程继续支持升级。

日常开发从 `webApp/src/App.kt` 开始。`ktpane-ui/` 存放 [Compose 组件源码](docs/ui.md)，其中 `AdaptivePane` 可以按容器实际分到的宽度调整布局。`ktpane-sdk/` 提供 [Kotlin 桌面接口](docs/sdk.md)。`src-tauri/` 是可以直接编辑的 Tauri 工程，窗口能调用哪些原生功能由其中的权限配置决定。

## 接入现有工程

如果已经有 Kotlin Toolchain 工程，且顶层包含 `wasm-js/app` 模块，可以在该工程根目录先预览变更。把 `webApp` 换成你的模块名。只有一个符合条件的模块时可以省略 `--module`。

```sh
ktpane init --module webApp --dry-run
ktpane init --module webApp
ktpane dev
```

`init` 会保留原有 Kotlin 入口，加入本地 UI 和 SDK 模块、字体与许可、Tauri 宿主及运行时文件，并在 `ktpane.toml` 中记录选中的模块。如果无法安全修改 YAML，或目标文件存在冲突，命令会停止并说明原因。

## 按需启用桌面权限

以下命令只调整本地 `main` 窗口的权限。每条命令都可以加上 `--dry-run` 预览变更。修改后重新构建宿主使权限生效。例如，要在最小示例中启用文本文件读写，可以在应用目录中依次运行下面两条命令。

```sh
ktpane add documents --dry-run
ktpane add documents
```

| 命令 | 允许应用执行的操作 |
| --- | --- |
| `ktpane add documents` | 通过系统文件选择器打开和另存 UTF-8 文本。 |
| `ktpane add dialog` | 显示系统消息框或确认框。 |
| `ktpane add clipboard` | 读取或写入系统剪贴板中的纯文本。 |

## 开发、构建与升级

在应用目录运行命令，也可以用 `ktpane --project PATH <命令>` 指定目录。同一个工程同时只运行一次构建或监听任务。

| 命令 | 行为 |
| --- | --- |
| `ktpane doctor` | 检查本地工具、项目来源、升级冲突、目标平台配置和关闭保护权限。 |
| `ktpane doctor --build` | 在编译前检查当前打包目标、打包器版本和所需参数。 |
| `ktpane dev` | 监听 Kotlin、资源和宿主文件。只改 `web-static/` 时可复用校验通过的 Debug 产物。原生变更会等你正常关闭窗口后再重建。取消关闭可保留当前窗口。 |
| `ktpane dev --fast` | 修改已有的应用 Kotlin 源码时，复用当前项目的编译器。其他变更自动使用标准流程。 |
| `ktpane dev --no-watch` | 构建并启动一次，关闭自动刷新。 |
| `ktpane preview` | 在本机回环地址启动带自动刷新的浏览器预览。 |
| `ktpane web` | 编译 Debug 前端，将资源放到 `build/ktpane/web/` 后退出。 |
| `ktpane build --no-bundle` | 生成 Release 可执行文件，跳过 Tauri 打包。 |
| `ktpane build` | 生成可执行文件。启用 `bundle.active` 时继续打包，并打印产物的实际路径。 |
| `ktpane clean --dry-run` | 预览要清理的 KtPane 网页暂存目录。执行 `ktpane clean` 后仍会保留 Kotlin 缓存和 Rust 构建产物。 |
| `ktpane upgrade --dry-run` | 对照 `ktpane.lock`、本地改动和已安装 CLI 内置的框架源码。执行 `ktpane upgrade` 应用更新，遇到冲突会停止。 |

**原生重启前需要保存。** 出现 `Native changes pending` 后，CLI 暂缓刷新，正常退出应用后再合并修改。Ctrl+C 会直接终止会话。旧版 Notes 的 `App.kt` 由你维护，请参考[关闭监听状态](docs/sdk.md#close-status)接入失败提示。

**确认实际构建内容。** `ktpane build` 在成功后输出 `build/ktpane/release-assets.json`，记录各前端文件的来源、大小与 SHA-256。请从 `web-static/` 移除旧版编译器产物。

**升级前先完整备份。** 从 0.1.0 和两份已识别的 1.0.0 工程迁移时，CLI 会补齐本地字体与许可，只更新与旧模板完全匹配的入口。自定义入口请参考 [Main.kt](templates/base/webApp/src/Main.kt)。同版本不同快照会停止。回退请恢复备份及原 CLI。

**开发模式会整页刷新。** 在应用中通过 [rememberDevSnapshot](docs/ui.md) 登记需要恢复的内容。Notes 在自动刷新时保留文稿、选区、主题、字号和分栏宽度。手动刷新、宿主重启和关闭窗口前仍需保存草稿。终端会分别记录前端资源准备完成的时间，以及应用首次发出 `window.ktpaneReady` 信号的时间。

**加快 Kotlin 修改后的构建。** 在生成的项目中执行 `ktpane dev --fast`，保存 `webApp/src` 里已有的 Kotlin 文件。终端出现 `ready (fast)` 表示本次使用了常驻编译器。第一次构建走标准流程，如果完全命中缓存，可能还需要一次常规源码构建才能启用加速。标准构建提前提供编译记录时，CLI 会在链接期间预热 JVM。完整构建通过校验后，后台进程才会准备私有链接缓存。设置 `KTPANE_LINK_TIMINGS=1` 可查看每次快速链接的分段耗时，设置 `KTPANE_IR_STATS=1` 可查看重建文件。[Mac 前台实测](docs/beta-3.md)分别记录独立首改、连续编辑、页面重载和原生按键回显。默认堆上限 1024 MiB，空闲 180 秒后释放。详见[适用范围、内存配置和回退规则](docs/usage.md#fast-dev)。

打包默认调用 `cargo tauri`，也可以将 `KTPANE_TAURI_CLI` 设为 Tauri CLI 2 可执行文件的路径。默认在 macOS 生成带临时签名的 `.app`，Linux 生成 `.deb`，Windows 选用 NSIS。可以在 `src-tauri/tauri.conf.json` 里通过 `bundle.targets` 覆盖这些默认值。正式分发所需的签名和公证需另行处理。

## 已验证范围

- **macOS Apple 芯片**已实测创建独立项目、修改原生窗口标题、在同一桌面进程里刷新前端，以及为 `hello` 和 Notes 生成 `.app`。在[输入法对照台](docs/ui-and-ime.md)里，左侧 Compose 文本框也已通过真实中文输入测试。
- **Linux ARM64** 在隔离的 Debian 桌面中安装了 Notes 的 `.deb`。断网后通过真实 GTK 文件对话框验证了取消、打开、另存为、再次读取与退出，并验证了卸载。
- **仍待验证**的部分包括 Windows 桌面运行、macOS 系统文件选择器、跨屏和不同缩放比例下的候选窗定位。进度见[验证记录](docs/verification.md)和[路线图](docs/roadmap.md)。
- **字体**。桌面宿主默认（`PaneFontMode.Default`）优先读取系统 UI 字体与匹配语言的系统 CJK 字体；`Bundled` 模式、纯浏览器环境或宿主读取失败时，回退到内置的 Noto Sans SC 子集、Noto Color Emoji、Noto Sans Symbols 2、Noto Sans Devanagari 子集，以及 `web-static/fonts/` 下 156 个按需加载（带 SHA-256 校验、不访问 `fonts.gstatic.com`）的离线文字包，并附[字体许可](examples/ime-lab/webApp/composeResources/files)。可用标准 Compose 的 `fontFamily`、`extraFonts`、`emojiFontFamily` 自补字体，用 `rememberPaneCjkFontFamily(regionTag)` 指定地区字形，通过 `LocalPaneFontStatus`（含 `retry()`）查看加载状态。详见[字体方案](docs/fonts.md)与[字体来源记录](docs/fonts-provenance.json)。系统字体提取已在 macOS 通过 CoreText 单元测试；端到端桌面 IPC 路径目前用模拟桥验证（尚未在真实桌面窗口内对照），Windows/Linux 字体目录扫描未在实机验证。

在本仓库根目录执行 `cargo test --locked` 和 `node --test tests/compose-ime.test.mjs` 可以检查 CLI 与输入法适配逻辑。要对比 Compose 和 WebView 原生文本编辑，请运行 `ktpane --project examples/ime-lab dev`。在仓库根目录直接运行 `ktpane dev` 也会默认选择这个示例。

[CLI 源码](src/main.rs) · [SDK 指南](docs/sdk.md) · [UI 指南](docs/ui.md) · [使用设计](docs/usage.md) · [架构说明](docs/desktop-tooling.md) · [扩展 Rust 命令](examples/custom-command/README.md) · [本地打包 CLI](docs/packaging.md)

KtPane 是独立的个人项目。设计文档中包含后续规划，当前命令请以 `ktpane --help` 和上方命令表为准。

KtPane 自有代码采用 [Apache-2.0](LICENSE)。Kotlin 包装脚本和字体的许可见 [NOTICE](NOTICE)。
