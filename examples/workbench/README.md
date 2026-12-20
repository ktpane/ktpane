# Fieldnotes 和 Studio

两个桌面应用共用 [Kotlin 源码](src/)，各自拥有独立的 Tauri 主窗口、应用标识和存储空间。Fieldnotes 参考 Jumble，桌面默认进入本机中继，只有此页的文字回复会签名收发。Studio 参考 DeepSeek Harness，默认向本地 Rust 收件箱投递，回答和工具单独回放。无需外网账号或模型密钥。

## 从仓库生成可独立修改的工程

安装 [开发工具](../../README.zh-CN.md)，在仓库根目录运行以下命令。生成器要求目标目录尚不存在。它会复制当前示例源码，后续对仓库源码的改动不会自动同步进生成的工程。

```sh
cargo build --locked
python3 -B examples/workbench/create.py --cli target/debug/ktpane --page feed target/my-fieldnotes
python3 -B examples/workbench/create.py --cli target/debug/ktpane --page chat target/my-studio
target/debug/ktpane --project target/my-fieldnotes doctor
target/debug/ktpane --project target/my-studio doctor
```

在两个终端各启动一条命令。首次构建可能下载工具链和依赖。打包后的应用可以断网运行。

```sh
target/debug/ktpane --project target/my-fieldnotes dev
target/debug/ktpane --project target/my-studio dev
```

在 macOS 上执行 `build` 可生成本地测试用的 .app。其他平台可用 `build --no-bundle` 验证可执行文件。当前示例生成器将安装包目标设为 macOS 的 `app`。

## 亲手走一遍

- **Fieldnotes 本机中继**　打开第二位小满的回复，输入 `@小满` 后选择第二项 `@mika`，发送并点击正文提及，再重启核对同一条记录。详见[本机中继用例](../../docs/a2-fieldnotes.md)。
- **Studio 宿主收件**　输入 `@Notes`，选择 `Shared/Notes.kt`，切换模型和权限，先选「拒收一次」再发送。重试后打开收件箱核对路径、文件内容、会话与消息编号。选择「延迟 3 秒」，发送后立即继续打字。详见[宿主收件用例](../../docs/a2-studio.md)。
- **Fieldnotes 离线样本**　切到「发现」。右栏滚到第七条回复左右，点击头像，再从作者页返回。切换左侧栏和单栏，检查左右两条时间线的滚动是否互相影响。中栏滚动后，从顶部接收 100 条动态，点新动态提示再返回阅读位置。写回复，用 `@` 选一个小满，添加三份示例附件，点击失败的文档重试。按 Esc 保存，重启后从草稿箱打开。
- **Studio**　点击「回放回答」，中途向上滚动，加载更早历史，再回到底部。展开「已完成，用时 10 秒」下的调用，插入并行步骤，打开参数后返回对话。输入 `/` 切换命令，输入 `@` 选择同名文件。留一段草稿，点「模拟审批」，看详情后拒绝，检查选区是否恢复。
- **工作台设置**　两边都有外观开关、异步名称校验、日期和数值控件。表单的样本参数只在当次编辑有效。输入「系统」会触发较慢的占用校验，马上改成别的名称可以验证旧结果不会覆盖新值。

草稿存放在当前 WebView 的 localStorage，按示例、身份和对象区分。关闭浏览器隐私窗口或清理网站数据会丢失草稿。不要输入机密资料。离线演示的动态与对话仅在运行期间存在。本机中继的隔离身份、密钥及消息和 Studio 的收件与文件快照写入各自的应用数据目录。隔离测试密钥未加密，只用于本机演示。Studio 的「允许一次」只更新内存计数。它独有的 [replay_steps](replay.rs) 只返回固定的五个序号，不能执行工具或访问本地目录。没有向公网发帖、调用模型、上传或跳转外部 URL。

## 复验真实宿主

两个应用先分别运行 `ktpane build`，再在源码仓库用下列命令验证。运行原生测试需要桌面会话。测试将真实前端与宿主复制到临时目录，隔离存储，依次启动两次。真实业务数据、测试私钥和宿主日志不放进仓库。浏览器桥接测试另见[中继](../../docs/a2-fieldnotes.md)与[收件箱](../../docs/a2-studio.md)。

```sh
target/debug/ktpane --project target/my-fieldnotes build
target/debug/ktpane --project target/my-studio build
python3 -B tests/workbench_native.py target/my-fieldnotes target/my-studio
cargo test --locked --manifest-path examples/workbench/relay/Cargo.toml
python3 -B tests/studio_inbox.py
```

## macOS 系统拼音

启用简体拼音后，在可见的桌面上执行。脚本在两个应用的临时副本中分别打开非持久化 WKWebView，向当前测试进程的 AppKit 窗口发送虚拟按键，并用窗口列表测量系统候选面板。运行中需要测试窗口保持前台。默认每端 30 轮，回车到首个字母间隔 28 ms，具体限制见[真机记录](../../docs/a2-pinyin.md)。

```sh
python3 -B tests/workbench_pinyin.py target/my-fieldnotes target/my-studio
```

## 可重复的浏览器测试

```sh
target/debug/ktpane --project target/my-fieldnotes web
python3 -m http.server 57841 --bind 127.0.0.1 --directory target/my-fieldnotes/build/ktpane/web
```

在另一个终端用已安装 Playwright 和 Chromium 的 Node 环境运行。下面两组性能测试还需要本机安装 Google Chrome。测试仅接受本机 HTTP 地址，阻止外部请求，使用隔离的页面和测试剪贴板。每组输出 JSON、起止截图，失败时保留本轮截图。动效和性能需要分开跑，等其他编译结束再采样。

```sh
node tests/workbench.mjs http://127.0.0.1:57841 layout density feed drafts chat ime fonts edges roundtrip retention
node tests/workbench.mjs http://127.0.0.1:57841 motion
WORKBENCH_OUT=target/timing/foreground WORKBENCH_CHROME=1 WORKBENCH_HEADED=1 node tests/workbench.mjs http://127.0.0.1:57841 performance
WORKBENCH_OUT=target/timing/headless WORKBENCH_CHROME=1 node tests/workbench.mjs http://127.0.0.1:57841 performance
```

直接打开 `/?page=feed`、`/?page=chat`、`/?page=form`、`/?page=compose` 或 `/?page=streams`。前两页与两个应用共用代码。浏览器版用内存事件替代桌面 IPC。其余页面分别用于三个输入框和混合表单、双锚点候选、事件序号和取消订阅检查。详见 [验收口径与已知边界](../../docs/alpha2-1.2.md)。
