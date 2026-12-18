# KtPane 使用方式与首版功能

2026-12-18 · 产品设计与验收场景

本文保留产品目标和早期接口草案，示例输出可能与当前实现不同。当前命令和限制见[运行说明](../README.zh-CN.md)，实际接口见 [SDK 文档](sdk.md)与 [UI 文档](ui.md)。独立工程创建、已有工程接入、权限预览、开发态刷新和本地打包已接入 CLI。各平台的实测结果见[验证记录](verification.md)。

**KtPane 让 Kotlin 开发者用 Compose 写桌面界面，在协程里调用本机能力，最后构建出可以离线运行的应用。** 普通应用开发者主要编辑 Kotlin 文件。需要定制原生行为时，可以直接打开生成的 Tauri 工程。

已确定采用 Rust 编写 CLI，以 Tauri 2 为宿主，Compose Multiplatform Web/Wasm 绘制 UI，Kotlin Toolchain 管理 Kotlin 工程，不依赖 Gradle。下文是建议的首版使用设计。技术选型、构建证据和验证范围见[架构规划](desktop-tooling.md)。

## 1. 第一次使用

首版先提供 macOS ARM64 的独立 `ktpane` 可执行文件。把它放进 PATH 后，可在任意目录运行 `ktpane doctor`。开发机需要 Rust、Cargo、Tauri 2 CLI 和平台构建工具。项目自带 Kotlin Toolchain 包装脚本。首次构建需要联网获取工具和依赖，CLI 提前显示下载阶段，不自动修改全局工具版本。

### 我想先看到一个完整应用

```sh
ktpane doctor
ktpane new notes --template editor --id com.example.notes
cd notes
ktpane dev
```

打开一个标题为「未命名」的桌面窗口，里面有文本编辑区、「打开」和「另存为」。输入「你好，KtPane 👋」后标题出现星号。选择「另存为」会弹出系统对话框。取消后星号和原文都在，写入成功后标题变成文件名。关掉窗口，重新启动并打开刚才的文件，应读回完全相同的文字。

中文输入还要单独验收。在第二行中间用系统拼音组词，观察候选窗能否跟随插入点。滚动后再次组词，确认选词只插入一次，取消组词不改动原文。分栏、缩放与跨屏测试见 [KtPane UI 验收设计](ui-and-ime.md)。

在 `ktpane dev` 运行时修改 `webApp/src/App.kt` 里的按钮文案，保存后窗口刷新。最后退出开发模式并执行 `ktpane build`，终端打印应用包实际路径。关掉开发环境并断网，从该路径启动，重复刚才的操作。

**这条路径不要求开发者写 Rust、JavaScript、HTML 或构建脚本。** 编辑器是可删除的示例，框架交付的能力是窗口控制、原生文件交互和应用构建。

### 我准备从空白项目开始

```sh
ktpane new timer
cd timer
ktpane dev
```

默认的 `minimal` 模板只有一个窗口、一个 Compose 按钮和一段更新窗口标题的 Kotlin 示例，不启用文件读写。把 `App()` 替换成自己的界面即可。想从编辑器示例开始时指定 `--template editor`，它预先开启下文的 `documents` 能力。

开发者第一次验证桌面能力，只要改这段 Kotlin。点击按钮，变化应当出现在系统窗口标题栏里。初始窗口的标题、尺寸和图标由宿主配置决定，Compose 负责窗口内容，应用无需再声明一个窗口。

```kotlin
@Composable
fun App() {
    val scope = rememberCoroutineScope()
    Button(onClick = {
        scope.launch { KtPane.window.setTitle("专注中") }
    }) {
        Text("开始专注")
    }
}
```

### 我已经有一个能在浏览器里运行的项目

在现有 Kotlin Toolchain 工程根目录执行以下命令。假设 Web 模块名叫 `webApp`。

```sh
ktpane init --module webApp --dry-run
ktpane init --module webApp
ktpane dev
```

预览应列出具体文件。以已有 `project.yaml` 和 `webApp/module.yaml` 的项目为例，预期输出如下。

```text
选中 webApp（wasm-js/app）
+ ktpane.toml                 记录宿主使用的 UI 模块
+ ktpane-sdk/                 Kotlin 桌面 API
+ src-tauri/                  Rust 宿主、应用配置及窗口权限
~ project.yaml                加入本地 SDK 模块
~ webApp/module.yaml          引用本地 SDK
= webApp/src/                 保留 main() 和 App()
预览结束，未写入文件
```

接入后，`ktpane dev` 应直接显示原有界面。`./kotlin run -m webApp` 仍能在浏览器运行。原项目无需改写 Compose 入口。只有想使用桌面能力时，才需在业务代码里调用 SDK。

- 只有一个 `wasm-js/app` 时可以省略 `--module`。有多个候选时列出名称和路径，提示明确选择，不能悄悄选第一个。
- 预览不执行项目构建脚本，不下载依赖，不写项目文件。正式接入前检查全部冲突，能保留用户注释和结构才自动修改 YAML。无法安全修改时给出具体差异。
- 同一工程、同一模块重复执行得到「无需修改」。遇到来源不明的 `src-tauri/`、同名 SDK 或指向另一模块的配置时，列出冲突并停止，保留原有文件。
- 首版接入范围是已有 Kotlin Toolchain 的可执行 Web 模块。只有 Android、JVM、Gradle 或共享库的工程，给出缺少的条件，不改写工程。缺少项目包装脚本时，预览列出拟添加的脚本和版本。

## 2. 日常主要编辑哪些文件

```text
notes/
├── project.yaml                 Kotlin 模块清单
├── kotlin / kotlin.bat          固定 Kotlin Toolchain 版本
├── ktpane.toml                  选择 UI 模块
├── webApp/
│   ├── module.yaml              Compose 与业务依赖
│   ├── src/main.kt              ComposeViewport 入口
│   ├── src/App.kt               界面和交互，主要编辑这里
│   └── composeResources/        图片、文字、字体
├── ktpane-sdk/                  首版随模板提供的 Kotlin 库
└── src-tauri/
    ├── tauri.conf.json          应用标识、名称、初始窗口和打包配置
    ├── capabilities/            哪个窗口可调用哪些能力
    ├── Cargo.toml               原生依赖
    └── src/                     KtPane 宿主适配与用户自定义 Rust 代码
```

`ktpane.toml` 首版只保存一个选择，避免开发时反复猜测目标模块。窗口配置、应用版本、权限和依赖各自在原有文件中维护。

```toml
web_module = "webApp"
```

`new` 和 `init` 随 CLI 交付配套的本地 SDK 与宿主适配代码，首次体验无需等 Maven 或 crates.io 上有 KtPane 包。项目可以把生成的源码提交到自己的仓库。`dev` 和 `build` 不重新生成这些源码，不覆盖自定义 Rust 命令，也不自动升级 SDK。若 UI 在跨端共享模块中，建议由 `webApp` 把保存等操作作为回调传给共享界面，避免其他平台依赖桌面 SDK。

## 3. 从 Kotlin 调用桌面功能

首版围绕三个问题设计 SDK。当前是否在桌面窗口里？如何操作当前窗口？如何让用户选择一个文件并完成读写？

| Kotlin API 草案 | 调用方得到什么 |
| --- | --- |
| `KtPane.isDesktop` | 标识当前是否运行在 KtPane 宿主中。不能用它推断文件权限 |
| `KtPane.window.setTitle(title)` | 更新当前原生窗口标题，无需知道窗口标签或 IPC 命令名 |
| `KtPane.documents.openText()` | 原生打开对话框和 UTF-8 读取一次完成，返回文件显示名与文本 |
| `KtPane.documents.saveTextAs(name, text)` | 原生另存为对话框和 UTF-8 写入一次完成，返回实际保存的显示名 |

后面三个操作都是挂起函数。调用方拿到 `DesktopResult<T>`。成功有返回值，取消、缺少宿主、权限拒绝、其他失败分开处理。普通浏览器中 `isDesktop` 为假，桌面调用返回 `Unavailable`，网页可继续使用自己的下载逻辑。

### 给已有应用增加「另存为」

```sh
ktpane add documents --dry-run
ktpane add documents
```

预览列出将允许的两个操作、目标窗口和配置文件。正式执行只为本地 `main` 窗口启用「打开文本」和「另存为文本」，再次执行无改动。SDK 接口随基础模板提供，未启用时宿主拒绝调用。CLI 不修改业务 UI，也不向页面开放任意路径读写、目录枚举或命令执行。

开发者在现有按钮处理函数里可以这样使用。下例假设有 Compose 协程作用域、编辑状态和提示函数。

```kotlin
fun saveAs() = scope.launch {
    val snapshot = editor.snapshot()
    when (val result = KtPane.documents.saveTextAs(snapshot.name, snapshot.text)) {
        is DesktopResult.Ok -> editor.markSaved(snapshot.revision, result.value.name)
        DesktopResult.Cancelled -> Unit
        DesktopResult.Unavailable -> showMessage("请在桌面应用中使用另存为")
        DesktopResult.Denied -> showMessage("没有文件写入权限")
        is DesktopResult.Failed -> showMessage(result.message)
    }
}
```

**文件操作由宿主完成，编辑状态由应用维护。** 页面只提交建议文件名和内容，实际路径来自系统对话框。宿主写入成功才返回成功。系统拒绝访问时保留可诊断原因，文件编码错误或磁盘写入失败返回 `Failed`，不在日志中输出文档内容。

编辑器示例还要处理三个容易漏掉的情况。

1. 保存过程中继续输入，旧版本写入成功只能标记该版本已保存。窗口标题仍需为更新后的内容保留星号。
2. 打开另一份文件前有未保存内容时，先提示「另存为 / 放弃更改 / 取消」。取消另存为、读取失败或解码失败都应保留原文。
3. 连续点击另存为只出现一个对话框。用户取消操作不显示错误。

### 内置能力不够时

开发者可以在 `src-tauri/src/` 添加自己的 Rust 命令，例如对一段文本计算摘要，声明窗口权限，再在 Kotlin 侧写一个小的适配函数。首版交付一份可运行的扩展示例，验证自定义命令与内置命令共存、成功返回和错误传递。首版不承诺根据任意 Rust 类型自动生成 Kotlin 接口。

## 4. CLI 命令与失败行为

| 命令 | 成功时 | 失败或边界情况 |
| --- | --- | --- |
| `ktpane doctor` | 在工程外检查 Rust、Cargo、Tauri CLI 和平台依赖，在工程内追加 Kotlin 包装脚本、模块、SDK、权限和产物路径检查 | 分开报告缺失、版本冲突、尚未验证。列出修复步骤，不静默安装软件 |
| `ktpane new <name>` | 创建独立工程，打印目录和下一条命令。`--template` 可选 `minimal` 或 `editor`，`--id` 指定应用标识 | 非空目录不覆盖。省略标识时派生本地开发值，构建时提醒核对正式标识 |
| `ktpane init` | 将指定或唯一的 `wasm-js/app` 接入桌面宿主。支持 `--module`、`--dry-run` | 冲突时报告涉及的文件和原因，预检失败不留下半套宿主 |
| `ktpane add documents` | 给本地主窗口启用文件对话框及受限读写。支持 `--dry-run` | 只支持列明的内置能力。已有权限冲突时展示差异，不扩大授权 |
| `ktpane dev` | 在一个桌面窗口中运行，按变更类型重新编译或重启。支持 `--no-watch` | 第一次构建失败不打开空白窗口。运行中 Kotlin 编译失败保留上次成功的页面 |
| `ktpane build` | 构建当前平台 Release，列出实际应用包、安装包路径及签名状态。支持 `--no-bundle` 只生成可执行产物 | 任一阶段失败返回非零退出码，不把上次的包显示成本轮结果，不上传或发布 |

所有命令支持 `--help`。`ktpane --version` 显示 CLI 版本。缺少必要参数时给出完整的重试命令。非交互环境不等待人工选择。诊断中区分 Kotlin 编译、静态资源、Rust 编译、桌面启动和打包错误，保留原始文件名、行号和上游错误信息。

### 开发时改代码，窗口会怎样

| 开发者操作 | 预期行为 |
| --- | --- |
| 首次运行 `dev` | 依次显示选中模块、编译、同步资源和启动进度。只打开桌面窗口 |
| 修改 Kotlin、Compose 资源或引用的本地库 | 合并短时间内的连续保存，成功后整页刷新。首版不保留内存状态，启动时明确提示 |
| 改错一行 Kotlin，再改回来 | 终端指出错误位置，旧页面继续可用。修复后自动重新编译并刷新 |
| 修改 Rust、Cargo 依赖、权限或窗口配置 | 终端说明重启原因，自动重启一次宿主并加载最新配置。进程重启会重置内存状态 |
| 用 `dev --no-watch` 调试未保存文稿 | 禁用源码变化触发的自动刷新与重启。手动退出并重启才加载改动 |
| 关闭最后一个窗口或按 Ctrl+C | 结束本次会话和它启动的子进程，释放端口，其他项目不受影响 |

### 构建后交付什么

`ktpane build` 单独编译 Release 并校验入口脚本、Wasm、Skiko 和资源。调试输出不能用于发布。最终结果报告平台、架构、版本、实际路径、是否签名，以及 macOS 公证是否已验证。未能确认的状态显示「未知」。`--no-bundle` 的结果明确标注为「未生成安装包」。

首个验收平台建议用 macOS ARM64。关闭开发服务、断网，启动本轮生成的 `.app`，打开并另存包含中文、换行和 emoji 的文本，用系统编辑器核对。能打包、能运行、已签名、已公证分别记录。

## 5. 首版验收顺序

| 阶段 | 必须能现场演示的结果 |
| --- | --- |
| A · 新建和开发 | 用 `new` 创建最小工程，只改 Kotlin 就能更新原生标题。故意写错再修复，窗口恢复，退出无残留进程 |
| B · 原生能力 | 从 minimal 模板增加 documents，验证启用前被拒绝、启用后可打开和保存。编辑器示例通过取消、拒绝、写入失败和保存期间继续编辑四项检查 |
| C · 现有工程 | 对独立工程执行预览、接入、再次接入。预览前后文件一致，原有界面和浏览器入口可用，第二次接入无差异 |
| D · 交付 | 干净检出后完成诊断与构建，离线运行应用并读回文件。再故意破坏一次构建，确认 CLI 不会误报旧包成功 |

**建议 A 到 D 都通过后发布第一个开发者预览版。** 之后先补 Windows 和 Linux 的真实运行验证，再按下列应用场景扩展。

| 后续场景 | 开发者需要的功能 |
| --- | --- |
| 截图或取色工具 | 全局快捷键唤起窗口、读写剪贴板、系统通知 |
| 常驻计时器 | 关闭窗口后驻留托盘、菜单控制开始和暂停、从 Kotlin 订阅原生事件 |
| 多文档编辑器 | 多窗口标识与生命周期、原生菜单、关闭前拦截、窗口间传递事件 |

状态保留式热重载、通用插件管理、自动升级、签名公证自动化和应用商店发布暂不列入首版。
