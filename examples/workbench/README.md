# Fieldnotes 和 Studio

两个桌面应用共用 [Kotlin 源码](src/)，各自拥有独立的 Tauri 主窗口、应用标识和存储空间。Fieldnotes 参考 Jumble，桌面默认连接四个本机中继，支持签名文字动态与回复。Studio 参考 DeepSeek Harness，收件后可经官方本机 SDK 进程发送到回环服务。回环服务只回显请求，不做模型推理。工具与审批另有离线回放。无需外网账号或模型密钥。

Studio 的 SDK 路径要求在 macOS 默认位置安装 DeepSeek Harness，本轮核验版本为 0.2.2-rc.5。仅示例宿主会启动其中的 `dsh`，通过专用工作目录与独立会话测试收件、命令、事件及重开。缺少程序时可检查宿主错误，框架本身没有这项依赖。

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

- **实时中继**　Fieldnotes 打开「中继与身份」，投递 12 条，再从新动态提示进入列表。切换身份和中继拒收策略，再试「发布动态」。按[多中继验收](../../docs/a3-fieldnotes.md)核对补发和重开。
- **关注**　在本机中继点作者头像，确认创建公开名单。侧栏「关注」可按动态、回复切换。点人数管理名单，作者页「与你」显示双方提及。[复验步骤](../../docs/replication/jumble-follow.md)
- **屏蔽词**　在「本机中继 → 工作台设置」编辑私密和公开两组词。自己的动态也参与匹配。两个组有同一个词时，两处都移除才会恢复。[复验步骤](../../docs/replication/jumble-words.md)
- **屏蔽作者**　用动态「…」选择私密或公开屏蔽。在「中继与身份 → 屏蔽列表」查看、转换或解除。工作台设置可隐藏提及已屏蔽用户的内容。[复验步骤](../../docs/replication/jumble-mutes.md)
- **中继收藏**　用签名身份点击动态或回复的书签，再从本机中继侧栏打开「收藏」。迟雨与周末分开保存。只在四个本机中继发送列表，发现页仍有独立的离线样例收藏。[复验步骤](../../docs/replication/jumble-bookmarks.md)
- **敏感内容**　发布与回复时可标记。设置默认隐藏正文，临时显示只展开当前卡片。完全隐藏时仍为自己的帖子保留提示。正文和媒体分开控制，警告不会加密或删除本机原文。[复验步骤](../../docs/replication/jumble-warnings.md)
- **链接预览**　同一段只为最后一个普通网址显示卡片。「工作台设置 → 允许联网获取摘要」默认关闭，打开后会将完整网址发给 scout.jumble.social。「从不」时手动展开图片不会开启链接预览。点正文网址可复制或查看本机讨论。[复验步骤](../../docs/replication/jumble-links.md)
- **显示头像**　「工作台设置 → 外观 · 显示头像」即时切换，重启保留。隐藏后可点作者名看资料，当前账号和作者页大头像仍能访问图片站点。正文图有独立开关。[复验步骤](../../docs/replication/jumble-avatars.md)包括同名作者、悬停、查看原图和返回。
- **编辑本机资料**　「本机中继 → 中继与身份 → 编辑本机资料」填写允许的 HTTPS 地址和简介。保存后使用当前测试身份签名并回读 `kind 0` 事件。清空地址会改用按公钥生成的头像。资料只在本机测试中继流转，加载图片会访问相应站点。离线样例继续使用插画。
- **正文图片**　「工作台设置 → 常规 · 媒体 → 自动加载媒体文件」可选「始终」或「从不」。用[多段样本](../../docs/replication/jumble-media.md)核对预览、独立展开、跨组查看和重开。预览或展开时可能直接连接获准的图片站点，发布的消息保留原始 URL。
- **正文短片**　[同一组 MP4](../../docs/replication/jumble-video.md)用于区分「自动加载媒体文件」「视频自动播放」和「视频循环播放」。切到「从不」后，单击折叠条才开始请求。可以分别控制相邻短片，手动播放会接管上一条。预览只请求首帧所需的短片文件，默认暂停。
- **本机媒体**　点 Fieldnotes 中栏顶部的图片图标，切图、缩放，播放带帧号的短片，或选自己的本机文件。[本机预览](../../docs/a3-media.md)不会把附件传给中继。
- **Harness 会话**　Studio 新建会话，输入 `@Notes` 选择第二个同名文件。发送后核对回答里的 `Shared note` 和「轨迹」。另开空会话，仅发送 `/compact`。详见[会话回读与失败恢复](../../docs/a3-studio.md)。

- **Fieldnotes 本机中继**　打开第二位小满的回复，输入 `@小满` 后选择第二项 `@mika`，发送并点击正文提及，再重启核对同一条记录。详见[本机中继用例](../../docs/a2-fieldnotes.md)。
- **Studio 宿主收件**　输入 `@Notes`，选择 `Shared/Notes.kt`，切换模型和权限，先选「拒收一次」再发送。重试后打开收件箱核对路径、文件内容、会话与消息编号。选择「延迟 3 秒」，发送后立即继续打字。详见[宿主收件用例](../../docs/a2-studio.md)。
- **Fieldnotes 离线样本**　切到「发现」。右栏滚到第七条回复左右，点击头像，再从作者页返回。切换左侧栏和单栏，检查左右两条时间线的滚动是否互相影响。中栏滚动后，从顶部接收 100 条动态，点新动态提示再返回阅读位置。写回复，用 `@` 选一个小满，添加三份示例附件，点击失败的文档重试。按 Esc 保存，重启后从草稿箱打开。
- **Studio 离线回放**　点击「回放回答」，中途向上滚动，加载更早历史，再回到底部。展开「已完成，用时 10 秒」下的调用，插入并行步骤，打开参数后返回对话。输入 `/` 切换命令，输入 `@` 选择同名文件。留一段草稿，点「模拟审批」，看详情后拒绝，检查选区是否恢复。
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
