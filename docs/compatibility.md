# KtPane 1.0.0 的兼容范围与升级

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

## 从 0.1.0 升级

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
