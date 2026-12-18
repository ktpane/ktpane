# Notes 文档命令回归测试

在仓库根目录运行。使用支持 Wasm GC 的 Node.js、Rust 工具链和当前平台的 Tauri 构建依赖。首次构建时 Kotlin Toolchain 和 Cargo 可能需要下载依赖。

```sh
cargo build --locked -j 2
node tests/native_documents/run.mjs target/debug/ktpane
```

Windows 下最后一个参数使用 `target/debug/ktpane.exe`。若已配置 `CARGO_TARGET_DIR`，传入对应位置的 CLI。

测试通过 `ktpane new --template editor` 创建临时项目。Kotlin 入口使用生成的 SDK，Node 把调用参数交给 Rust 测试进程，将返回的 JSON 或拒绝原因原样交回 Kotlin。Rust 保留模板中的命令注册、Tauri 权限、输入校验、文件读写与序列化。

测试只修改该临时副本。Tauri 使用模拟窗口，固定的文件选择结果替代系统对话框。每个请求使用独立进程，测试文稿在同一临时目录中保留到最后一项断言完成。测试不会打开桌面窗口。

覆盖另存并替换已有文件、打开、取消打开、取消另存、只读目标、非 UTF-8 文件、非法建议名、打开和保存超过 8 MiB 的文件、其他窗口和远端来源。成功路径逐字节核对中文、emoji、引号、反斜杠、CRLF 与 LF。失败路径检查原文件保持不变。越权请求、非法建议名和超限保存均不得进入文件选择器。

Compose 编辑器的焦点、保存期间继续编辑和草稿保留另见 [Notes 界面测试](../notes-smoke.mjs)。实际系统文件选择器、WebView 消息传输和系统授权提示仍需桌面实测。
