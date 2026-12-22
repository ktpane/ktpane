# KtPane 1.2.0-alpha.3 迁移与兼容范围

[1.2.0-alpha.3](alpha3-1.2.md) 识别[冻结的 alpha.2](../src/upgrade/ktpane-1.2.0-alpha.2.json)。新增 UI、SDK、按需加载的 `web-static/media.mjs` 与数据许可，沿用应用现有的入口、内容和权限。新建 Showcase 附带本地媒体样片。升级不会覆盖已有 Showcase 业务示例、应用资源或自行编辑的 CSP。使用 `PaneVideoPreview` 时需要为当前应用显式设置 `media-src 'self' blob:` 并提供自己的资源。要让拖入文件交给网页处理，需在对应的 Tauri 窗口设置 `dragDropEnabled: false`。默认模板不请求任意路径访问权限。

[1.2.0-alpha.2 本地预览](alpha2-1.2.md)识别[冻结的 alpha.1](../src/upgrade/ktpane-1.2.0-alpha.1.json)和[rc.1](../src/upgrade/ktpane-1.1.0-rc.1.json)。按下文相同的备份、预览和升级步骤操作。从 alpha.1 升级会更新 UI、输入与字体运行时、NOTICE 和锁文件，新增[天城文字体与 OFL](a2-fonts.md)。默认模块中与旧模板完全一致的 `Main.kt` 会接入第四份字体。自定义入口、现有字体、应用正文和权限保持原样。新增字体或许可与用户文件同名且内容不同，会在写入前阻止升级。工作台由示例生成器独立创建，新版的中继和收件命令仅属于对应示例。回退请用旧 CLI 和完整备份。下方保留历史版本的变化说明。

[本地候选版验收](rc-1.md)覆盖工程识别、重启、资源、升级回退和官网。历史测试见 [Beta 3 开发性能](beta-3.md)、[Beta 2 开发性能](beta-2.md)、[Beta 1 开发性能](beta-1.md)和 [Alpha 验收记录](alpha-1.md)。应用自身版本仍由开发者管理。

## 从已识别的历史版本升级到 1.1.0-rc.1

1. 停止该项目的开发服务，先在工程目录外备份整个项目，包括隐藏文件、`ktpane.lock`、本地改动、未跟踪资源和权限。留好当初创建该工程的 CLI。两个 1.0.0 包不能通过版本号区分。
2. 用目标 CLI 的绝对路径执行 `ktpane --version` 和 `ktpane upgrade --dry-run`。核对显示的旧快照、字体接入提示、`+` 新增项和 `~` 替换项。预览不会写文件。
3. 确认后用同一份 CLI 执行 `ktpane upgrade`，随后运行 `ktpane doctor` 和 `ktpane dev`。有自定义入口时，检查断网显示、输入、选区和启动。再次执行升级应显示 `No changes`。

| 输入 | 预期处理 |
| --- | --- |
| 1.1.0-beta.3 | 核对[冻结清单](../src/upgrade/ktpane-1.1.0-beta.3.json)（快照 `76d21dd8…`），更新 SDK 的两个源码和两个测试文件以及锁文件。早期同号试验快照 `110babd4…` 仍会被拒绝。旧 Notes 的应用源码保留，按[监听状态](sdk.md#close-status)自行接入警告 |
| 1.1.0-alpha.1、1.1.0-beta.1、1.1.0-beta.2 | 三个版本共用[同一份冻结清单](../src/upgrade/ktpane-1.1.0-alpha.1.json)。升级时逐项核对锁文件格式、框架快照和 59 项受管文件。默认工程更新 SDK、`web-static/ktpane.mjs`、未修改的 `webApp/src/Main.kt` 和 `ktpane.lock`。自定义入口保留，运行时文件有冲突会在写入前停止 |
| 0.1.0、初版 1.0.0、扩展版 1.0.0 | 对照[对应历史锁文件](../src/upgrade/)，使用[冻结输入](../src/upgrade/legacy/)按包名、模块名渲染 Cargo 清单、Cargo.lock 和 boot.mjs 再逐项匹配。数量分别为 27、29、53，数量本身不能标识来源 |
| 相同版本与框架快照 | 保留本地单边修改，可补回缺失的字体或许可。相同版本出现不同摘要、未知格式或不同受管清单时拒绝写入 |
| 较高版本、锁文件缺失或未知来源 | 停止。请找回原始备份。手动重命名模块的工程需要先在副本中恢复原模块名和相应配置再预览 |
| 两份旧 CLI 曾经互相覆盖 | 遗留文件可能与目标框架冲突。优先恢复混用前的副本，勿以手改锁文件或删除冲突文件的方式绕过预检 |

新锁文件使用 `format = 2`。框架版本按 SemVer 优先级比较，构建元数据不参与排序。`snapshot` 对规范化的受管模板和默认入口计算摘要，`files` 按项目实际路径和渲染结果记录基线。即使模板完全相同，也只接受明确列出的历史版本。摘要用于识别变更，不能证明分发来源。若升级被打断，保留原锁文件，先重新预览。已写入目标内容的文件可以跳过，最后才写入新锁。

**回退**　关闭应用与开发进程，将升级后的目录整体移到一旁。在空位置恢复整个升级前的副本，换回原 CLI，再跑 `upgrade --dry-run`。确认无意外变更后再逐项合并升级后新增的业务数据。Beta.3 CLI 的 `upgrade` 会拒绝向 RC.1 工程写入。已发出的两份 1.0.0 之间仍然缺少这项保护。

### 字体和入口归属

默认把四份字体和四份 OFL 许可作为一组放在所选模块的 `composeResources/files/` 下。新接入和旧版迁移都不会覆盖同名异内容资源。先妥善保存自定义文件，迁至独立名称并更新引用后再重试。

`Main.kt` 仍归应用管理。仅旧模板的默认 `webApp/src/Main.kt` 与历史内容完全一致时，升级才会替换预载入口，并保留 CRLF 换行。自定义入口保持原样。使用本地字体时，参考[预载示例](../templates/base/webApp/src/Main.kt)，导入该模块生成的 `Res`，把中文字体交给 `LocalTextStyle`，在首次排版前调用解析器预载 emoji、符号和[天城文](a2-fonts.md)。保留超时、异常降级和协程取消处理。`doctor` 检查资源和许可，并提示自定义入口，无法推断所有自定义字体实际包含的字形。

### 主窗口权限

`init`、`add` 与 `doctor` 自动处理模板形态的本地单主窗口。预检覆盖三个桌面平台的 JSON 配置覆盖项、已启用的能力文件、内联能力、授权与拒绝、宿主构建声明和命令注册。未选择具体能力时还会读取其他能力文件，规则见 [Tauri Capabilities](https://v2.tauri.app/security/capabilities/)。

- 主能力必须来自 `src-tauri/capabilities/main.json`。其中直接声明的单独拒绝可以保留，不能通过 `add` 改成允许。其他已启用的能力若另行声明 KtPane 授权或拒绝，预检会要求人工核对。
- `doctor` 展示的数量是直接声明的 `allow-ktpane-*` 条目数。静态检查不会展开自定义权限集或验证每个权限名的实际效果。遇到多窗口或复杂的自定义注册，请结合宿主 ACL 测试核对目标窗口和运行时行为。

## 1.0.0 兼容基线

KtPane 1.0.0 以源码和本地 CLI 包交付。面向 Kotlin 开发者的接口包括创建应用、接入已有模块、调试、构建、升级和调用桌面能力。使用前先确认目标系统具备 Tauri 所需的平台工具。具体测试环境见[验证记录](verification.md)。

## 版本和平台

| 范围 | 1.0.0 的约定 |
| --- | --- |
| macOS ARM64 | 主要开发平台。已在本机运行 Rust CLI、开发和发布版 Tauri 窗口，构建带临时签名的应用。未做外部分发签名和公证 |
| Linux ARM64 | 在 Debian trixie 验证了 CLI、WebKitGTK 窗口、离线文档读写和 deb 安装卸载。其他发行版、桌面和系统输入法需另测 |
| Windows | 实验性支持。仅对 Rust CLI 和测试代码做了 Windows GNU 目标检查。没有验证 MSVC、WebView2、NSIS、输入法和文件对话框 |
| 工具链 | Rust 1.89+ 编译 CLI，建议开发机直接使用满足宿主要求的 1.92+。使用模板内的 Kotlin Toolchain 0.15.0、Kotlin 2.5.0、Compose 1.13.0 和 Tauri 2 锁文件。打包实测 Tauri CLI 2.13.1 |
| 独立版本 | CLI 的版本和生成应用各自独立。应用从 0.1.0 起步。应用作者在 `src-tauri/tauri.conf.json` 和 `src-tauri/Cargo.toml` 中管理自己的版本 |

## 应用可以依赖哪些接口

1. [命令参考](../README.zh-CN.md)列出的命令、必需参数、模板名、权限组及成功或失败的退出码语义。终端的自然语言和计时输出可能改变。
2. [Kotlin SDK](sdk.md) 的 `KtPane` 入口、`DesktopResult` 结果类型、文档数据类型与事件取消方式。浏览器预览可以检测桌面能力缺失。工程可以直接扩展 [Tauri 命令](../examples/custom-command/README.md)。
3. [UI 文档](ui.md)中列出的 Compose 组件和状态对象的源码调用方式。应用通过本地 Kotlin 模块编译。框架没有独立发布的二进制 Kotlin 库。
4. `ktpane.toml` 中的 `web_module` 和工程内的 `ktpane.lock`。前者指定顶层模块，后者记录已分发的框架文件，用于判断升级是否安全。

1.x 维护版本会尽量保持上述接口的源码兼容性。新增能力应显式申请权限。内部 JS 适配器、Skiko 导出名称、CSS 选择器、编译器生成的文件布局与暂存路径可能随上游变化。升级 Kotlin、Compose 或 WebView 前先测输入法、资源加载和自定义 IPC。

## 历史路径 · 0.1.0 到原始 1.0.0

保留当前工程的一份可恢复副本，停止该工程的开发进程。安装新版 CLI 后在工程根目录执行。

```sh
ktpane --version
ktpane upgrade --dry-run
ktpane upgrade
ktpane doctor
ktpane dev
```

- 预览会对照旧版文件摘要、当前文件和新版模板。仅框架有变动时自动升级。只有本地有改动时保留本地版本。同一个文件两边都改过时，在写入前停止。
- 碰到冲突时，将自定义修改另存一份。用生成该工程的旧 CLI 创建同名样例，核对差异后先恢复相应文件，再升级并重新应用自定义内容。不要删除或手工改写锁文件。没有原始锁文件的工程可先用新版创建独立样例，对照迁移。
- 默认管理 SDK、UI、Web 运行时、宿主 Rust 源码和测试、宿主 Cargo 清单与锁文件、框架许可。旧版不再管理的文件会提示人工检查。
- 应用自己的 `App.kt`、窗口设置、权限、应用标识、Kotlin 包装脚本和页面布局保持原样。示例代码的后续更新也需要单独合并。例如旧 Notes 工程可以参考[新版关闭确认框](../templates/editor/webApp/src/App.kt)，将确认操作迁至 `PaneDialog`。
- 开发模式的自动刷新仅恢复明确登记的数据。用户手动刷新、原生进程重启和退出前仍要保存文稿。

从原始源码提交 `a59e149` 构建 0.1.0 CLI 后，可用 [tests/upgrade.py](../tests/upgrade.py) 对照 1.0.0。脚本在临时目录验证全部四种模板，检查权限与业务代码保留、冲突、重复升级和禁止降级。

```sh
python3 tests/upgrade.py /path/to/old/ktpane /path/to/new/ktpane
```
