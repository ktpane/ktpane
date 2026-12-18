# 在 KtPane 中扩展 Rust 命令

这个示例用本地命令 `inspect_text` 统计 Unicode 标量值和 UTF-8 字节数。Compose 界面调用它得到结构化结果，随后调用内置的 `KtPane.window.setTitle` 更新标题。命令只处理传入的字符串，不访问文件、剪贴板或网络。

## 从仓库根目录运行

准备 Python 3.9+ 和 [KtPane 开发环境](../../README.zh-CN.md)。下面用仓库中的 Rust CLI 创建新工程，第一次构建可能需要下载依赖。

```sh
cargo build --locked
python3 examples/custom-command/create.py target/text-inspector --cli target/debug/ktpane
target/debug/ktpane --project target/text-inspector dev
```

使用已安装的同版本 CLI 时，可省略 `--cli`，再在生成目录中运行 `ktpane dev`。Windows 上把 `python3` 换成 `python`，本地编译的 CLI 路径为 `target/debug/ktpane.exe`。目标目录必须尚不存在。生成后项目可以独立移动和修改。

| 在主窗口操作 | 预期结果 |
| --- | --- |
| 保留初始文本 `KtPane 中文`，点击「统计」 | 显示 9 个 Unicode 标量值，13 个 UTF-8 字节。标题变为 `KtPane · 13 B` |
| 点击「清空」，再点「统计」 | Rust 拒绝空输入，界面显示「请输入非空文本。」 |
| 输入超过 1024 个 UTF-8 字节的测试文本，点击「统计」 | Rust 返回 `too_long`，界面显示字节上限 |
| 用 `ktpane preview` 在浏览器预览中点击「统计」 | 没有桌面宿主，界面提示用 `ktpane dev` 运行 |

Rust 的 `chars().count()` 按 Unicode 标量值计数。组合字符可能包含多个标量值。1024 字节上限由 Rust 检查，以原始输入的 UTF-8 长度为准。

## 接入点

[create.py](create.py) 先用 `ktpane new --template minimal` 生成项目。它只在新项目中做以下改动，继续使用模板的 SDK、UI、Cargo 锁文件和宿主配置。

1. 将 [inspect.rs](inspect.rs) 放到 `src-tauri/src/`。在 `src/main.rs` 中声明 `mod inspect;`，把 `inspect::inspect_text` 加入原有的 `tauri::generate_handler!`。
2. 在 `src-tauri/build.rs` 的 `AppManifest::commands` 中声明 `inspect_text`，让 Tauri 生成命令权限。仅在 `capabilities/main.json` 的权限列表中加入 `allow-inspect-text`。该能力限定本地 `main` 窗口，脚本在模板出现远程来源或其他窗口范围时会停止。
3. 将 [Inspect.kt](Inspect.kt) 和 [App.kt](App.kt) 放到 `webApp/src/`。适配器通过 `core.invoke("inspect_text", { text })` 调用宿主，检查成功结果中的两个整数，分别处理 Rust 业务错误、权限拒绝和浏览器回退。界面不会显示底层 IPC 错误原文。
4. 将 [inspect_ipc.rs](tests/inspect_ipc.rs) 放到 `src-tauri/tests/`。测试加载实际命令与应用权限，使用 Tauri 模拟窗口，检查成功、空白输入、1024 字节边界、第二窗口和远程来源拒绝。远程 URL 只用于权限判定。

## 自动验证

在仓库根目录运行以下命令。每次均使用独立临时工程，测试结束后自动移除。第一条编译完整 Wasm 应用并运行 Rust 宿主与 IPC 测试，适合无图形界面的环境。

```sh
python3 examples/custom-command/tests/verify.py --cli target/debug/ktpane
python3 examples/custom-command/tests/verify.py --cli target/debug/ktpane --desktop
```

`--desktop` 还会启动真实系统 WebView。测试只在临时项目插入探针，自动发起成功、空白和超限三次调用，再用内置标题命令通知宿主并关闭窗口。它不模拟鼠标或键盘输入。若只需复查已生成项目的原生测试，可在该项目运行 `ktpane web` 后执行 `cargo test --locked --manifest-path src-tauri/Cargo.toml --features custom-protocol`。
