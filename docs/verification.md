# 验证记录

[1.2.0-alpha.3 逐项验收](alpha3-1.2.md) · [媒体](a3-media.md) · [Emoji 与富文本](a3-content.md) · [Fieldnotes 实时中继](a3-fieldnotes.md) · [Studio 与 Harness](a3-studio.md) · [1.2.0-alpha.2 基线](alpha2-1.2.md)

[1.1.0-rc.1 本地候选版验收](rc-1.md) · [1.1.0-beta.3 主动刷新和 IR 重建](beta-3.md) · [1.1.0-beta.2 独立首改、阶段计时和键盘输入](beta-2.md) · [1.1.0-beta.1 前台性能与复测方法](beta-1.md) · [1.1.0-alpha.1 的升级、回退、交互和性能验收](alpha-1.md)

## 历史基线

2026-12-18 · KtPane 1.0.0 · 进度和验收条件见 [路线图](roadmap.md)。

## 测试覆盖范围

| 环境 | 已观察到的行为 | 还需要验证 |
| --- | --- | --- |
| macOS 27.2.1，Apple 芯片 | 空目录创建独立工程。开发版通过真实 Tauri IPC 修改两次原生标题，第二次由修改 Kotlin 触发，同一宿主进程保持运行。Release 版读取最大化状态并修改原生标题。生成 hello.app 和 notes.app 并通过本地临时签名检查 | 真实系统文件对话框、跨显示器缩放、签名身份和公证、在干净机器上安装 |
| macOS 中文输入 | 用户在左侧 Compose 输入框确认可以正常输入中文。保留右侧原生 textarea 对照。模拟逐字组词与取消见[输入记录](ui-and-ime.md) | 候选窗多屏移动、不同输入法、文档滚动后定位 |
| Chromium | 在真实 Wasm UI 中操作工作区、Notes 和组件展示。覆盖分栏、缩放、主题、选项、弹层、回删、保存后继续编辑及中文组词。浏览器测试用模拟的 Tauri 接口收集参数 | WebView2 的实际系统候选窗。Blink 文末换行后组词时隐藏元素与屏幕预编辑串可能短暂不同 |
| Linux ARM64 | 在 Debian trixie 容器中运行 CLI 测试，1.0.0 通过 34 项。Xvfb、Openbox 和 WebKitGTK 2.54.3 运行真实 Tauri 窗口，GTK 文件选择器可打开、取消、另存、重开。包含中文、换行和 emoji 的原文与副本均为 49 字节，SHA-256 一致。另测了未保存时取消关闭与放弃更改 | 系统中文输入法、物理屏幕和其他发行版 |
| Windows x64 | macOS 上 Rust 1.98.0 针对 x86_64-pc-windows-gnu 执行 CLI 和测试代码的 cargo check | MSVC 编译、WebView2 窗口、安装包、中文输入 |

开发版首次测得修改 Kotlin 到新前端资源就绪耗时 28.28 秒，随后收到原生标题更新。该数据来自一次完整构建后的源码修改，受机器负载影响。仅改静态资源时会校验并复用上次成功的 Kotlin 链接结果。使用 34 MB 的对照台 Debug 静态资源和模拟编译器，测试机上的两次静态资源就绪分别耗时 258 ms 和 239 ms。两项计时都不等于用户看到首帧的时间。

## 本地交付检查

- macOS ARM64 和 Debian ARM64 分别通过 34 项 Rust 测试，Node 输入适配测试通过 5 项。两种主机的本地 CLI 压缩包均通过 SHA-256 校验，分别从安装的 CLI 离线生成了四个模板，每个工程 47 个文件。打包过程见[打包指南](packaging.md)。
- 从最初的 `a59e149` 编译 0.1.0，使用 [upgrade.py](../tests/upgrade.py) 迁移四个模板。业务修改、原应用标识、添加的剪贴板权限保持不变，冲突阻止写入。重复升级与尝试降级也有断言。
- macOS 的[自定义命令示例](../examples/custom-command/README.md)通过 16 项 Rust 测试和真实桌面窗口验证。Kotlin 通过 IPC 获得 Rust 的结构化返回值、空输入错误、过长错误并设置原生标题。
- 使用 1.0.0 的 macOS CLI 接入已有的 `webClient` 模块。预览不写文件，接入保留 Kotlin 入口，再次执行无变更。修改源码后在同一 Tauri 进程收到了两次标题更新。原有入口未设置 `window.ktpaneReady`，终端只记录资源准备时间。
- Linux 将 macOS 构建的 Release Web 资源嵌入在 Debian 上用 Cargo 编译的 Tauri 宿主。用 Tauri CLI 2.13.1 生成 deb，安装到临时容器并断开网络。以普通用户运行两次 [linux_notes.py](../tests/linux_notes.py)，验证 GTK 文件对话框取消、中文与 emoji 文件另存、重开、键入 `abc`、Alt+F4 后 Escape 取消、保留草稿再保存、正常退出。最后用 dpkg 卸载并确认程序已移除。
- 另用 Linux 版 1.0.0 CLI 在独立 Debian 容器中创建编辑器并执行 `ktpane web`。从空缓存获取 Kotlin 工具链后，测试设定的 720 MiB 堆上限导致 Wasm 链接失败。将编译进程堆上限调到 1080 MiB 并复用已下载的依赖，重试成功。应用和 Skiko 的 Debug Wasm 均通过 Node.js 的 `WebAssembly.validate`。这两个堆设置只用于本次容器测试。
- 文档读写测试验证字节一致性。模板字体对子集外的字符可能缺字，文件中的 emoji 在测试窗口中未完整显示。

## 发布资源和开发刷新

- 在 Linux 的嵌入式资源构建中复现过底部显示输入法辅助文字、顶部裁切的情况。Tauri 为内联样式加入的 CSP nonce 阻止了 Compose 在 Shadow DOM 中插入样式。改为外部 CSS 后，实测文字颜色透明、定位为 absolute、宽度 1 CSS 像素，底部不再重复显示。macOS 的 Release 冒烟测试也检查了样式表是否成功加载。
- Chromium 下的实际预览通过静态资源刷新和 Kotlin 重新编译恢复了中文草稿、未保存标记与反向选区。测试还覆盖组词、存储错误和其他监听者取消刷新。详见[测试脚本](../tests/notes-refresh.mjs)。手动刷新、宿主重启、撤销栈和滚动位置不在恢复范围。

另一次 macOS 开发刷新测试中，监听器从首次检测到修改起，用 17.86 秒准备好前端资源，19.87 秒收到新页面的首帧信号。该信号由测试应用发出，和用户实际按键响应存在差别。这是一次测量，未做性能承诺。

## 重复验证

在仓库根目录运行基础检查。CLI 测试包括模拟编译器、错误恢复、变更预览、应用权限、产物校验和终止子进程。平台检查需要相应的 [Tauri 开发依赖](https://v2.tauri.app/start/prerequisites/)。

```sh
cargo fmt --all -- --check
cargo clippy --locked --all-targets -- -D warnings
cargo test --locked
node --test tests/compose-ime.test.mjs
cargo build --locked
```

下面的命令需要有图形桌面，会给独立的临时工程加上测试观察器并启动实际窗口。测试完成后自动退出。Windows 将 CLI 文件路径改为 `target/debug/ktpane.exe`。测试会编译应用，首次构建时间取决于工具链和依赖缓存。

```sh
python3 tests/desktop_smoke.py target/debug/ktpane
python3 tests/desktop_smoke.py target/debug/ktpane --release
python3 tests/desktop_smoke.py target/debug/ktpane --existing
python3 examples/custom-command/tests/verify.py --cli target/debug/ktpane --desktop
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

在安装了 GTK 文件门户、Xvfb、xauth、D-Bus、Openbox 和 xdotool 的 Linux 桌面测试一个已安装的 Notes。请用普通用户运行。脚本创建临时 HOME、独立虚拟屏幕和会话总线，只向虚拟桌面发送按键。

```sh
python3 tests/linux_notes.py /usr/bin/ktpane-notes
```

## 验证常驻编译器

在仓库根目录构建本地 CLI。以下检查会在独立临时项目中执行真实 Kotlin 编译，使用测试宿主验证刷新和回退，不需要给应用授予文件权限。

```sh
cargo build --release --locked
python3 -B tests/fast_compiler.py target/release/ktpane
```

在 macOS 上还可对两个模板逐次保存文案，由实际 Tauri 宿主回读修改后的窗口标题。关闭其他构建任务，保持测试窗口可见。下面的命令会在同一个临时目录内分别运行两种模式，记录每次修改的标题、PID、资源就绪时间、桌面回执、应用就绪信号和编译器 RSS。

```sh
work=$(mktemp -d)
for app in hello notes; do
    for mode in default fast; do
        python3 -B tests/dev_performance.py --work "$work" --cli target/release/ktpane \
            --app "$app" --mode "$mode" --edits 30
    done
done
```

工作目录中每组对应一份 JSONL 和一份日志。统计 `kind=edit` 的行，单列首次保存、后续中位数和 P95。若测试环境会隐藏窗口，macOS 14 及以上可以在新目录中给两种模式都加上 `--before-frame`，在 Wasm 入口先回读窗口标题，并记下可见性。此时 `ipc_ms` 只表示新版 Wasm 能调用原生接口，不能当作 Compose 首帧时间。窗口隐藏时可能没有帧信号。测试结束后可移除该临时目录。

### 2026-12-19 Beta.2 原生键盘回读

在 macOS 上用同一份 Release CLI 取得 120 次有效独立首改和 60 次有效热态输入回执。另有 19 次无效首改尝试和两次连续会话的准备保存。完整方法见 [Beta.2 实测](beta-2.md)。可使用 `--stages` 让测试宿主在可见 Compose 帧后对自己的输入框发送一次原生按键，独立核对输入事件、文本变化和窗口回执。

### 2026-12-19 Beta.1 前台对照

在解锁的 Mac 上使用 `--foreground`，验证原生前台进程、窗口焦点、遮挡状态和可见的 Compose 帧。脚本为每次文案保存核对独立回执。两版各跑 Hello 和 Notes 各 30 次。完整命令、测量边界和分阶段结果见 [Beta.1 前台跑测](beta-1.md)。

### 2026-12-19 优化前的本地对照

Apple M4、32 GiB、macOS 27.2.1。标准模式使用 `dd51dec`，加速模式使用本地 Release CLI，默认堆上限 1024 MiB。四组都开启 `--before-frame`，每组在同一个 Tauri 进程内保存已有的 `App.kt` 文案 30 次，逐次核实原生窗口标题。保留依赖缓存，两组加速测试均从空的专用链接缓存开始。以下计时从保存到开发服务器发布资源，包含第一次保存。P95 取第 29 个顺序统计量。

| 应用 | 标准中位数 | 加速中位数 | 加速 P95 | 加速首次保存 | 加速命中 | 编译器 RSS 采样最大值 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Hello | 9.55 s | 2.46 s | 3.12 s | 16.86 s | 30/30 | 1458 MiB |
| Notes | 10.76 s | 2.91 s | 4.30 s | 18.66 s | 30/30 | 1424 MiB |

首次保存赶上了预热。其余 29 次保存的加速中位数分别为 2.45 s 和 2.90 s。Hello 标准组有 11 次与另一轮故障测试重叠，剩下 19 次的中位数为 9.11 s。RSS 每隔约 250 ms 采集一次，只统计常驻 JVM。堆外内存也计入 RSS。

另按版本匹配 `App ready` 日志。窗口在回执时可见且收到帧信号的加速样本中，Hello 有 28 次，中位数 3.57 s，Notes 有 18 次，中位数 4.34 s。隐藏窗口可能暂停帧回调，测试也可能在最后一次回调前结束。这些数据不能代表所有窗口的显示延迟。该对照只覆盖两个模板的连续文案编辑。

## 分发前检查

1. 用干净的项目目录运行四种模板。至少在各目标平台从新工程执行 `dev`，测试编译失败后恢复、Ctrl+C 退出和原生命令权限。
2. 在 Notes 保存包含中文、换行和 emoji 的 UTF-8 文稿。验证取消选择没有写入，打开后逐字节对照原文，再测试未保存时关闭窗口。
3. 关闭开发服务器，启动本轮实际打出的应用包。分别记录离线启动、系统菜单、输入法、文件交互、安装和卸载。只通过编译的目标保持未验证标记。
4. 核验版本、依赖许可、升级说明、签名和分发范围。临时签名适用于本地测试。外部发布和公证单独验收。

### 2026-12-20 Beta.3 前台输入与 IR 实验

[前台性能与复测命令](beta-3.md)包括独立首改 120 次、共享常量热态 60 次、同期旧版热态 60 次，以及独立文件热态 61 次。每次有效保存都要求匹配版本的真实窗口键盘事件和文本回执。[IR 实验](../tests/dev_ir.py)另用五类改动比较重建范围，两个模板各有 25 次正式修改和 5 次准备修改。不同改法的样本不合并。未运行 CI 或部署。
