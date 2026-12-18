# 验证记录

2026-12-18 · 预发布版本 · 进度和验收条件见 [路线图](roadmap.md)。

## 测试覆盖范围

| 环境 | 已观察到的行为 | 还需要验证 |
| --- | --- | --- |
| macOS 27.2.1，Apple 芯片 | 空目录创建独立工程。开发版通过真实 Tauri IPC 修改两次原生标题，第二次由修改 Kotlin 触发，同一宿主进程保持运行。Release 版读取最大化状态并修改原生标题。生成 hello.app 和 notes.app 并通过本地临时签名检查 | 真实系统文件对话框、跨显示器缩放、签名身份和公证、在干净机器上安装 |
| macOS 中文输入 | 用户在左侧 Compose 输入框确认可以正常输入中文。保留右侧原生 textarea 对照。模拟逐字组词与取消见[输入记录](ui-and-ime.md) | 候选窗多屏移动、不同输入法、文档滚动后定位 |
| Chromium | 在真实 Wasm UI 中操作工作区、Notes 和组件展示。覆盖分栏、缩放、主题、选项、弹层、回删、保存后继续编辑及中文组词。浏览器测试用模拟的 Tauri 接口收集参数 | WebView2 的实际系统候选窗。Blink 文末换行后组词时隐藏元素与屏幕预编辑串可能短暂不同 |
| Linux ARM64 | 在 Debian trixie 容器中运行 CLI 测试，首次通过 30 项。Xvfb、Openbox 和 WebKitGTK 2.54.3 运行真实 Tauri 窗口，GTK 文件选择器可打开、取消、另存、重开。包含中文、换行和 emoji 的原文与副本均为 49 字节，SHA-256 一致。另测了未保存时取消关闭与放弃更改 | 系统中文输入法、物理屏幕与安装包 |
| Windows x64 | macOS 上 Rust 1.98.0 针对 x86_64-pc-windows-gnu 执行 CLI 和测试代码的 cargo check | MSVC 编译、WebView2 窗口、安装包、中文输入 |

开发版首次测得修改 Kotlin 到新前端资源就绪耗时 28.28 秒，随后收到原生标题更新。该数据来自一次完整构建后的源码修改，受机器负载影响。仅改静态资源时会校验并复用上次成功的 Kotlin 链接结果。使用 34 MB 的对照台 Debug 静态资源和模拟编译器，测试机上的两次静态资源就绪分别耗时 258 ms 和 239 ms。两项计时都不等于用户看到首帧的时间。

## 发布资源和开发刷新

- 在 Linux 的嵌入式资源构建中复现过底部显示输入法辅助文字、顶部裁切的情况。Tauri 为内联样式加入的 CSP nonce 阻止了 Compose 在 Shadow DOM 中插入样式。改为外部 CSS 后，实测文字颜色透明、定位为 absolute、宽度 1 CSS 像素，底部不再重复显示。macOS 的 Release 冒烟测试也检查了样式表是否成功加载。
- Chromium 下的实际预览通过静态资源刷新和 Kotlin 重新编译恢复了中文草稿、未保存标记与反向选区。测试还覆盖组词、存储错误和其他监听者取消刷新。详见[测试脚本](../tests/notes-refresh.mjs)。手动刷新、宿主重启、撤销栈和滚动位置不在恢复范围。

## 重复验证

在仓库根目录运行基础检查。CLI 测试包括模拟编译器、错误恢复、变更预览、应用权限、产物校验和终止子进程。平台检查需要相应的 [Tauri 开发依赖](https://v2.tauri.app/start/prerequisites/)。

```sh
cargo fmt --all -- --check
cargo clippy --locked --all-targets -- -D warnings
cargo test --locked
node --test tests/compose-ime.test.mjs
cargo build --locked
```

下面两条命令需要有图形桌面，会给独立的临时工程加上测试观察器并启动实际窗口。测试完成后自动退出。Windows 将 CLI 文件路径改为 `target/debug/ktpane.exe`。测试会编译应用，首次构建时间取决于工具链和依赖缓存。

```sh
python3 tests/desktop_smoke.py target/debug/ktpane
python3 tests/desktop_smoke.py target/debug/ktpane --release
```

生成编辑器后可以验证 Tauri 访问控制，测试宿主替换了对话框入口，不会修改个人文件。Web 资源必须先生成。

```sh
target/debug/ktpane new target/verify-editor --template editor
target/debug/ktpane --project target/verify-editor web
cargo test --locked --manifest-path target/verify-editor/src-tauri/Cargo.toml --features custom-protocol
node kotlin/ktpane-sdk/tests/bridge.mjs
node tests/native_documents/run.mjs
```

[Notes 测试](../tests/notes-smoke.mjs) 和 [组件展示测试](../tests/showcase-smoke.mjs) 头部有浏览器命令。SDK 的 Node 测试会用 Kotlin Toolchain 编译 Wasm。它为 macOS、Windows 和浏览器构造不同的环境和 IPC 响应，检验参数、异步返回、事件和取消订阅。它没有读取系统剪贴板。

[文档命令测试](../tests/native_documents/README.md) 在 macOS 上通过 11 项。实际 Kotlin/Wasm SDK 的请求经生成工程的 Tauri 命令表和权限配置进入 Rust 文件操作。测试替换了窗口和文件选择器，验证含中文、emoji、CRLF 的内容逐字节一致、取消处理、只读文件、无效编码、超过 8 MiB 的打开与保存请求、无效文件名以及未授权来源。

## 发布前检查

1. 用干净的项目目录运行四种模板。至少在各目标平台从新工程执行 `dev`，测试编译失败后恢复、Ctrl+C 退出和原生命令权限。
2. 在 Notes 保存包含中文、换行和 emoji 的 UTF-8 文稿。验证取消选择没有写入，打开后逐字节对照原文，再测试未保存时关闭窗口。
3. 关闭开发服务器，启动本轮实际打出的应用包。分别记录离线启动、系统菜单、输入法、文件交互、安装和卸载。只通过编译的目标保持未验证标记。
4. 核验版本、依赖许可、升级说明、签名和分发范围。临时签名适用于本地测试。外部发布和公证单独验收。
