# KtPane 使用方式与首版功能

2026-12-20 · 1.1.0-rc.1 开发指南与验收场景

命令速查见[运行说明](../README.zh-CN.md)。完整接口见 [SDK 文档](sdk.md)与 [UI 文档](ui.md)。升级前阅读[兼容说明](compatibility.md)。平台验证见[测试记录](verification.md)。

**KtPane 让 Kotlin 开发者用 Compose 写桌面界面，在协程里调用本机能力，最后构建出可以离线运行的应用。** 普通应用开发者主要编辑 Kotlin 文件。需要定制原生行为时，可以直接打开生成的 Tauri 工程。

已确定采用 Rust 编写 CLI，以 Tauri 2 为宿主，Compose Multiplatform Web/Wasm 绘制 UI，Kotlin Toolchain 管理 Kotlin 工程，不依赖 Gradle。技术选型、构建证据和验证范围见[架构规划](desktop-tooling.md)。

## 1. 第一次使用

可在 macOS ARM64 和 Linux ARM64 上构建独立 `ktpane` 可执行文件。把它放进 PATH 后，可在任意目录运行 `ktpane doctor`。开发机需要 Rust、Cargo 和平台构建工具。构建安装包另需 Tauri CLI 2。项目自带 Kotlin Toolchain 包装脚本。首次构建需要联网获取工具和依赖，CLI 提前显示下载阶段，不自动修改全局工具版本。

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

默认的 `minimal` 模板提供一个输入框和修改窗口标题的按钮，默认关闭文件读写。把 `App()` 替换成自己的界面即可。想从编辑器示例开始时指定 `--template editor`，它预先开启下文的 `documents` 能力。

保留 `minimal` 模板 `webApp/src/App.kt` 顶部的包名和导入，用下面的函数替换原来的 `App()`。点击按钮，系统窗口标题应变为「专注中」。初始窗口的标题、尺寸和图标由宿主配置决定。

```kotlin
@Composable
fun App() {
    val scope = rememberCoroutineScope()
    PaneTheme {
        PaneButton("开始专注") {
            scope.launch { KtPane.window.setTitle("专注中") }
        }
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

预览列出拟写入的文件。已有 `project.yaml` 和 `webApp/module.yaml` 会加入本地模块和依赖，`webApp/src/` 保持不变。生成的 `ktpane.toml` 指定 Web 模块，`ktpane.lock` 供后续升级使用。三份离线字体和对应许可将添加到所选模块的 `composeResources/files/`。自定义入口请对照[字体与升级说明](compatibility.md)检查接入。

接入后，`ktpane dev` 应直接显示原有界面。`./kotlin run -m webApp` 仍能在浏览器运行。原项目无需改写 Compose 入口。只有想使用桌面能力时，才需在业务代码里调用 SDK。

- 只有一个 `wasm-js/app` 时可以省略 `--module`。有多个候选时列出名称和路径，提示明确选择，不能悄悄选第一个。
- 预览不执行项目构建脚本，不下载依赖，不写项目文件。正式接入前检查全部冲突，能保留用户注释和结构才自动修改 YAML。无法安全修改时给出具体差异。
- 同一工程、同一模块重复执行得到「无需修改」。遇到来源不明的 `src-tauri/`、同名 SDK 或指向另一模块的配置时，列出冲突并停止，保留原有文件。
- 首版接入范围是已有 Kotlin Toolchain 的顶层可执行 Web 模块。只有 Android、JVM、Gradle 或共享库的工程，给出缺少的条件，不改写工程。缺少项目包装脚本时，预览列出拟添加的脚本，接入后可用 `ktpane doctor` 查看版本。

## 2. 日常主要编辑哪些文件

```text
notes/
├── project.yaml                 Kotlin 模块清单
├── kotlin / kotlin.bat          固定 Kotlin Toolchain 版本
├── ktpane.toml                  选择 UI 模块
├── ktpane.lock                  升级所需的版本与文件摘要
├── web-static/                  加载器、输入适配和页面资源
├── webApp/
│   ├── module.yaml              Compose 与业务依赖
│   ├── src/Main.kt              ComposeViewport 入口
│   ├── src/App.kt               界面和交互，主要编辑这里
│   └── composeResources/        图片、文字、字体
├── ktpane-sdk/                  Kotlin 桌面 API
├── ktpane-ui/                   Compose 组件和响应式布局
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

可从三个问题了解 SDK。当前是否在桌面窗口里？如何操作当前窗口？如何让用户选择一个文件并完成读写？

| Kotlin API | 调用方得到什么 |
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

开发者可以在 `src-tauri/src/` 添加自己的 Rust 命令，例如对一段文本计算摘要，声明窗口权限，再在 Kotlin 侧写一个小的适配函数。仓库提供一份[可运行的扩展示例](../examples/custom-command/README.md)，验证自定义命令与内置命令共存、成功返回和错误传递。首版不承诺根据任意 Rust 类型自动生成 Kotlin 接口。

## 4. CLI 命令与失败行为

| 命令 | 成功时 | 失败或边界情况 |
| --- | --- | --- |
| `ktpane doctor` | 在工程外检查 Rust、Cargo、Tauri CLI 和平台依赖，在工程内追加 Kotlin 包装脚本、模块、SDK、权限和产物路径检查 | 分开报告缺失、版本冲突、尚未验证。列出修复步骤，不静默安装软件 |
| `ktpane doctor --build` | 追加检查当前平台的打包开关、目标格式和 Tauri CLI 参数 | 发现缺少打包器或参数时在编译前报错，允许单独执行 `build --no-bundle` |
| `ktpane new <name>` | 创建独立工程，打印目录和下一条命令。`--template` 可选 `minimal`、`desktop`、`editor` 或 `showcase`，`--id` 指定应用标识 | 非空目录不覆盖。省略标识时派生本地开发值，正式分发前请核对标识 |
| `ktpane init` | 将指定或唯一的 `wasm-js/app` 接入桌面宿主。支持 `--module`、`--dry-run` | 冲突时报告涉及的文件和原因，预检失败不留下半套宿主 |
| `ktpane add documents` | 给本地主窗口启用文件对话框及受限读写。支持 `--dry-run` | 只支持列明的内置能力。已有权限冲突时展示差异，不扩大授权 |
| `ktpane dev` | 在一个桌面窗口中运行，按变更类型重新编译或重启。支持 `--no-watch` | 第一次构建失败不打开空白窗口。运行中 Kotlin 编译失败保留上次成功的页面 |
| `ktpane dev --fast` | 复用当前开发会话的 Kotlin/Wasm 编译器，打印编译和链接时间 | 不兼容时自动使用标准构建，不能与 `--no-watch` 同用 |
| `ktpane build` | 构建当前平台 Release，列出实际应用包、安装包路径及签名状态。支持 `--no-bundle` 只生成可执行产物 | 任一阶段失败返回非零退出码，不把上次的包显示成本轮结果，不上传或发布 |

所有命令支持 `--help`。`ktpane --version` 显示 CLI 版本。缺少必要参数时给出完整的重试命令。非交互环境不等待人工选择。诊断中区分 Kotlin 编译、静态资源、Rust 编译、桌面启动和打包错误，保留原始文件名、行号和上游错误信息。

### 开发时改代码，窗口会怎样

| 开发者操作 | 预期行为 |
| --- | --- |
| 首次运行 `dev` | 依次显示选中模块、编译、同步资源和启动进度。只打开桌面窗口 |
| 修改 Kotlin、Compose 资源或引用的本地库 | 合并短时间内的连续保存，成功后整页刷新。应用可通过 [rememberDevSnapshot](ui.md) 保留显式登记的数据 |
| 改错一行 Kotlin，再改回来 | 终端指出错误位置，旧页面继续可用。修复后自动重新编译并刷新 |
| 修改 Rust、Cargo 依赖、权限或窗口配置 | CLI 提示 `Native changes pending`，旧窗口继续工作。取消关闭可继续编辑，应用正常退出后合并变更并重建一次。未保存内容不会跨进程自动恢复 |
| 用 `dev --no-watch` 调试未保存文稿 | 禁用源码变化触发的自动刷新与重启。手动退出并重启才加载改动 |
| 没有待重启任务时正常退出应用 | 结束本次会话和它启动的子进程并释放端口 |
| 按 Ctrl+C | 直接停止开发进程和窗口，可能丢失草稿，请先保存 |

原生重启等待的是原宿主进程成功退出。多窗口或托盘应用需要从应用内退出，关闭某一个窗口可能仍会保留进程。等待时 Kotlin 修改也会暂缓发布。关闭被取消后，开发者可以继续使用当前窗口。前端和宿主同时修改时，如果前端编译失败，修好后才会启动新宿主。原生编译失败时按提示修改原生文件重试。

### 确认当前工程与发布产物

- 在工程里运行 `ktpane doctor`。诊断和 `upgrade --dry-run` 共用只读检查，显示工程版本、框架快照和冲突。只有显式执行 `upgrade` 才更新受管文件。
- 基础文件为 `src-tauri/tauri.conf.json`。本机按系统加载 `tauri.macos.conf.json`、`tauri.windows.conf.json` 或 `tauri.linux.conf.json`。对象递归合并，数组整体替换，`null` 删除字段。共享权限变更还要核对其他平台。保持 `build.frontendDist` 为 `../build/ktpane/web`。避免用外部 `TAURI_CONFIG` 注入第二份配置。显式跨系统目标不在支持范围内。
- 只生成可执行文件时用 `ktpane build --no-bundle`。需要安装包时先运行 `ktpane doctor --build`，可用 `KTPANE_TAURI_CLI` 指定独立打包器路径。检查参数成功后仍须实际构建和安装验证，正式签名和公证另行处理。
- 在 `web-static/` 中放入口、样式和自定义运行时。避免复制编译目录里的 Wasm、Skiko、生成的模块和依赖。同名冲突会阻止发布。隐藏文件、隐藏目录和以 `~` 结尾的备份文件不会入包。自定义入口引用的额外资源由应用自行验证。
- 构建成功后检查 `build/ktpane/release-assets.json`。它列出本次提交给宿主的前端文件、字节数、来源和原始字节 SHA-256。它保留最近一次成功的 Release 记录，Debug 构建可改变当前网页目录。构建失败会恢复上一次暂存目录。Cargo 产生的中间文件不在恢复范围内。`ktpane clean` 同时移除清单。
- `ktpane`、`skiko`、`boot`、`compose-ime` 与运行时文件名冲突，不能作为 Web 入口模块名。普通业务库可以使用这些名字。

<a id="fast-dev"></a>

### 加快应用源码的重新编译

在生成的项目中运行 `ktpane dev --fast`。第一次构建由项目的 Kotlin 包装器完成。CLI 只读取本次构建的日志。若标准工具链在链接完成前写出成功的源码编译记录，CLI 会先核对工具链和参数，在临时目录预编译一遍，丢弃输出。完整构建成功后重新核对两项任务。参数或工具链变化时丢弃提前启动的进程。出现 `Fast compiler configured for edits` 表示已取得可用参数。JVM 在后台准备链接缓存，可编辑已有的 `webApp/src/*.kt` 文件。子目录里的源码也适用。若初始化完全命中缓存，第一次改源码仍走标准构建。首次启用和空闲回收后的第一次修改有 JVM 启动成本。

| 日志或变更 | 实际行为 |
| --- | --- |
| `Preheating Kotlin compiler during standard build` | 检测到当前构建的源码编译记录，开始尝试提前启动。不保证复用成功。 |
| `Continuing early JVM preheat` | 本次完整参数匹配，沿用预热 JVM 开始准备私有缓存。 |
| `Reused Kotlin Toolchain dependency cache` | 已将依赖缓存独立复制并重新链接成功，应用自身的旧缓存不会复制。 |
| `Private Wasm cache ready` | 预热完成，可直接处理已有的 Kotlin 源码。提前保存时会单列等待时间。 |
| `ready (fast)` | 复用 Kotlin 编译器和独立的 Debug 链接缓存。生成的新 Wasm 和 JS 一起发布，随后照常重载页面。 |
| `ready (static)` | 仅修改静态文件时复用上次成功编译的内存快照。私有输出目录的后续变化不会进入页面。 |
| `ready (Kotlin)` | 使用标准构建。新增、移除、重命名源码或改动模块、依赖、资源、SDK、UI 库时重新获取参数。 |
| `Fast compiler waiting` | 本次没有可验证的调用记录，继续使用标准构建。支持生成模板使用的 Kotlin Toolchain 0.15.0、Kotlin 2.5.0 和配套 JDK 25。 |
| `Fast compiler fallback` | 编译器异常退出、超时或输出不完整时，自动用标准构建重试当前修改。连续两次故障后，本次会话停止尝试加速。 |
| `Keeping frontend` | 源码报错时继续显示上次成功的页面。按终端提示修复并保存即可。 |

JVM 不监听网络端口。CLI 在 `build/ktpane/compiler-v1/` 下单独保存 KLIB 和增量链接缓存。每次获取受支持的编译参数后，后台预热都可与宿主启动并行。首次生成私有缓存时，用当前工具链计算源目录和目标目录，优先复制本次构建的依赖。缓存不可用时单独准备。链接器最多使用 4 个线程读取本轮片段，按原顺序交回 Kotlin 生成单个 Wasm。预热期间保存的修改仍需等待预热结束。会话退出时回收进程并删除临时参数和输出目录，磁盘缓存保留给后续构建。标准任务产物保持独立。发布构建、浏览器预览和普通 `ktpane dev` 不启用常驻编译器。

默认 Java 堆上限 1024 MiB，空闲 180 秒后回收进程。JVM 的元空间、代码缓存、线程和本机内存会增加实际进程占用。可在启动前按项目调整堆上限（384–4096 MiB）和空闲时间（1–3600 秒）。

如果希望更快释放内存，建议先缩短空闲时间。[本机测试](verification.md)中 Notes 在 768 MiB 堆下无法完成首次链接。若看到 `compiler heap exhausted`，恢复默认值或提高堆上限后重启开发会话。以下命令在 macOS 或 Linux 上保留默认堆上限，空闲一分钟后释放编译器。

```sh
KTPANE_FAST_HEAP_MB=1024 KTPANE_FAST_IDLE_SECS=60 ktpane dev --fast
```

### 查看 Wasm 链接耗时

```sh
KTPANE_LINK_TIMINGS=1 ktpane dev --fast
```

仅设置为 `1` 时，常驻 JVM 会在每次成功链接后向标准错误流写一行以 `KTPANE_LINK ` 开头的 JSON。原来的编译耗时日志保持不变。按 `kind` 区分预热 `warmup` 和保存 `edit`。七段时间合计约等于 `link_ms`，单位均为毫秒。预热时定位和复制依赖缓存的 `seed_ms` 单列。Kotlin 自带的 `ic_ms` 细分属于 `cache_ms` 内部，不能重复相加。

设置 `KTPANE_IR_STATS=1` 后，`KTPANE_IR` 会列出 Kotlin 报告的简化文件名、失效原因，以及本轮重建片段内的 Wasm 函数和全局字段数。函数可能由编译器生成，数量不能直接用来推断 API 变更。两项诊断均默认关闭。

### 页面如何刷新

开发服务检测到变动后先确认文件已经稳定，再构建新版本。页面用同源 HTTP 长轮询等待新版本发布，单服务最多 4 个订阅，10 秒没有变化就重新连接。连接异常或订阅已满时，客户端在 250 毫秒后重新检查版本。组词期间等待输入法完成，应用取消 `ktpane:before-reload` 后会在 400 毫秒后再检查。每次更新仍会重载整页，需保留的状态请显式登记。

默认 WebKit 开发窗口会尝试在 Skiko 初始化期间编译应用 Wasm。只有匹配固定版本启动脚本的 `webApp` 才使用这条路径。自定义入口或预编译不可用时，仍由 Kotlin 生成的入口启动。只有与当前 Skiko 内容摘要精确匹配的地址允许长时间缓存，磁盘产物保持原样。

[本地测试方法](beta-3.md)还可以测量 WebView 初始化与键盘回显。只有一次性测试工程会注入输入框和窗口消息，正常开发工程没有这些探针。

### 构建后交付什么

`ktpane build` 单独编译 Release 并校验入口脚本、Wasm、Skiko 和资源。调试输出不能用于发布。终端列出实际路径和本地签名状态。`--no-bundle` 的结果明确标注为「未生成安装包」。

首个验收平台建议用 macOS ARM64。关闭开发服务、断网，启动本轮生成的 `.app`，打开并另存包含中文、换行和 emoji 的文本，用系统编辑器核对。能打包、能运行、已签名、已公证分别记录。

## 5. 首版验收顺序

| 阶段 | 必须能现场演示的结果 |
| --- | --- |
| A · 新建和开发 | 用 `new` 创建最小工程，只改 Kotlin 就能更新原生标题。故意写错再修复，窗口恢复，退出无残留进程 |
| B · 原生能力 | 从 minimal 模板增加 documents，验证启用前被拒绝、启用后可打开和保存。编辑器示例通过取消、拒绝、写入失败和保存期间继续编辑四项检查 |
| C · 现有工程 | 对独立工程执行预览、接入、再次接入。预览前后文件一致，原有界面和浏览器入口可用，第二次接入无差异 |
| D · 交付 | 干净检出后完成诊断与构建，离线运行应用并读回文件。再故意破坏一次构建，确认 CLI 不会误报旧包成功 |

各平台实测结果见[验证记录](verification.md)。后续可按以下场景评估扩展。

| 后续场景 | 开发者需要的功能 |
| --- | --- |
| 截图或取色工具 | 全局快捷键唤起窗口、读写剪贴板、系统通知 |
| 常驻计时器 | 关闭窗口后驻留托盘、菜单控制开始和暂停、从 Kotlin 订阅原生事件 |
| 多文档编辑器 | 多窗口标识与生命周期、原生菜单、关闭前拦截、窗口间传递事件 |

状态保留式热重载、通用插件管理、自动升级、签名公证自动化和应用商店发布暂不列入首版。
