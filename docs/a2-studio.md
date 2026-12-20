# Studio 本地收件与 Harness 协议验证

2026-12-20，KtPane 1.2.0-alpha.2，Apple M4，macOS 27.2.1。对应 A2-13 和编辑链路的 Studio 消费端。对照 [原版实机记录](replication/observations.md#h-run)、[H05 提交](replication/02-harness.md#H05)、[H06 引用](replication/02-harness.md#H06)、[H08 模型](replication/02-harness.md#H08)、[H09 权限](replication/02-harness.md#H09)、[H23 协议](replication/02-harness.md#H23) 和 [T06 验证问题](replication/05-feasibility.md#T06)。

**范围**　桌面 Studio 将结构化消息交给本机 Rust 宿主，能看到独立读回的正文和文件。界面内的「回放回答」「模拟审批」、预置对话与工具仍是样本。浏览器直接打开为回放模式。原版 `dsh` 在另一项隔离试验中运行，Studio 尚未把用户编辑的消息转发给它。没有使用真实模型、原版登录资料或计费接口。

对照 [alpha.1 差距矩阵](replication/04-matrix.md#D43)，D43 的本地收件、D44 的受限文件引用增加了独立回读。D40 仅恢复已收件的用户请求，未恢复原版模型历史。D46、D47 仅验证当轮提交的选项，未据此提升实际模型切换与权限执行等级。D66 的试验结论限公开 SDK。

## 在桌面验证一封消息

1. 打开「收件箱」，将下一条设为「拒收一次」，点「完成」。选择「仅可查看」和 `deepseek-pro`，输入 `👩🏽‍💻 你好 @Notes`，选择第二份 `Shared/Notes.kt`。点向上箭头，拒收后确认编辑器保留全文，收件箱没有新记录。
2. 将下一条改为「延迟 3 秒」，原样重发。宿主先落盘，再延迟返回。趁等待时在末尾追加「下一版」。第一封消息只包含提交时的文字，回执到达后编辑器仍应保留新版本。
3. 点击「宿主已收件」或右上角「收件箱」。按收件序号核对会话、修订、选区、模型、权限和请求 ID。引用的半开区间从 UTF-16 下标 11 开始。核对 `Shared/Notes.kt` 的内容中有 `Shared note`，第一份同名文件为 `App note`。点击「验证去重」，序号与总数不变。
4. 正常发送新版本，收件箱多一封，核对成功后对应草稿清空。新建会话，键入 `@离线` 并选择会话。再次延迟发送，在写盘后、回执前重新打开客户端。应能从收件记录找回会话与消息，已收件的相同版本不再作为待发草稿出现。

## 两次确认如何保护草稿

| 责任层 | 可复查的实现及限制 |
| --- | --- |
| 公共编辑器 | [PaneEditorSnapshot 与 PaneReference](../kotlin/ktpane-ui/src/dev/ktpane/ui/Suggestions.kt) 保存文字、选区、引用来源、稳定 ID、显示文字和位置。输入法组词中拒绝提交。快照可以携带附件，Studio 此处只使用受限的工作区文件引用。 |
| Studio | [ChatInput](../examples/workbench/src/ChatInput.kt) 按会话选择入口。[ChatHost](../examples/workbench/src/ChatHost.kt) 以 JSON 保存编辑版本、随机 128 位消息 ID 和模型权限选择到 WebView 本地存储。原样重试沿用 ID。收到序号后再调 `studio_inbox`，核对同一序号、请求和当前编辑快照才清稿。重启时用同一份草稿日志对账。 |
| 受限宿主 | [studio.rs](../examples/workbench/studio.rs) 通过两个异步命令进入 [studio_store.rs](../examples/workbench/studio_store.rs)。仅允许 `Notes` 与指定会话及选项。标识相同且载荷相同时返回已有序号，标识相同但载荷不同则拒绝。独立锁文件协调多进程写入，临时文件同步后原子替换。 |
| 可见证据 | [ChatInbox](../examples/workbench/src/ChatInbox.kt) 展示读回的请求与文件副本。可刷新、切换、重复提交。受理不会生成虚构回答、工具记录、用量或系统权限。 |

收件箱位于应用本地数据目录的 `studio-v1/inbox.json`，以明文保存。示例工作区是同层的 `workspace`，只解析 `App/Notes.kt`、`Shared/Notes.kt`、`README.md`，首次引用时创建示例文件。未开放用户任意路径、附件上传或网络。单条正文限 UTF-8 32 KiB、引用最多 32 项、每个文件 16 KiB，整个收件箱 8 MiB。超限保留草稿，示例尚无归档清理界面。请勿填入敏感内容。

## 验收与复测

在仓库根目录执行。独立进程试验使用 Cargo 离线缓存。浏览器试验需要 Playwright 与 Chromium，把端口换为本机此版工作台的静态资源服务。桌面命令试验使用已生成、已构建的 Studio 项目目录。协议试验默认使用 Mac 安装包自带的 `dsh`。

```sh
python3 -B tests/studio_inbox.py
python3 -B tests/studio_inbox.py --ui http://127.0.0.1:57843
python3 -B tests/workbench_native.py target/ktpane-chat
python3 -B tests/studio_harness.py
```

| 操作 | 数据、反例与实测 | 层级与证据边界 |
| --- | --- | --- |
| A2-13，W20 输入持久化 | 两个会话、两份同名文件。12 组错误请求均拒绝，包括工作区越界、引用身份错误、代理对内选区和按码点错误计数。6 个独立进程并发提交同一请求，磁盘新增 1 条，另 5 条回原序号。相同 ID 改载荷遭拒，4 种损坏存档读写都报错且原字节保留 | L4，限 [Rust 收件与再启动](../tests/studio_inbox.py)。直接核对实际文件、JSON、另一进程读回 |
| A2-13，W20 文件定位 | 无效 UTF-8 与超出 16 KiB 的文件均未新增记录。修改第二份同名文件，在另一会话按顺序引用两份文件。第二次收件包含变更后的文字与实际字节数，重试第一封仍读回原版本 | L4，限示例工作区的按序引用。未开放任意文件读取 |
| A2-13，W20 编辑器至宿主 | Chromium 1280 × 820，缩放 100%。两会话，两组模型权限。选中第二个同名文件与会话引用，先拒收，再延迟、编辑、刷新、重复提交和正常发送。第二会话在写盘后回执前刷新。最终 3 条记录，草稿只清对应版本 | L3，[Wasm 与独立进程](../tests/studio-ui.mjs) 使用测试传输调用真实 Rust 存储。延迟由测试传输注入。未据此推断原生输入法、视觉动效或 Tauri 权限 |
| A2-13，W20 草稿迁移 | 同一页分别写入 alpha.1 格式的文件引用和截断的 JSON。重开后前者保留选区与引用身份，后者原位不变。输入新文字后再核对原始坏稿已独立备份 | L4，限浏览器本地存储。备份键使用独立的 `harness-recovery` 命名空间，未提供备份管理界面 |
| W19，D47、D66 协议 | 原版 SDK 两个连续实例，工作目录分会话，首条序号 0、交错事件、指令及重启见下文 | L3，[原版 SDK 试验](../tests/studio_harness.py)。未打包到 Studio，无真实模型和审批执行 |

### 固定版本的 Harness SDK 观察

本机 DeepSeek Harness 0.2.2-rc.5，对照 [9c2670d 的协议声明](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L193-L242) 和[恢复用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/server/tests/resume.spec.ts#L179-L195)。独立测试限定临时 `HOME`、`DSH_HOME` 和工作区，用假密钥及本机回环 Messages 服务。会话在原版 `dsh --profile sdk` 进程内运行，沿用公开 JSON-RPC。任何反向执行请求都令测试失败。

1. 初始化返回 `deepseek-harness-sdk-runtime`、协议 `0.0.1`。A 切到子目录，B 仍在初始目录。A 尝试不存在的目录和未支持的 `session/cancel`，均返回 `-32603`，原目录未变。不能由请求失败推断执行已终止。
2. A 的 `session/prompt` 返回消息 ID。待 `session/wait` 完成，共收到 26 条 `session.event` 和 2 条 `session.status`。A 的 23 条事件序号从 0 连续到 22，另 3 条属于 B。A 的状态依次是 `running` 和 `idle`。测试提供方输出 `Studio 回`、`读成功` 两个增量，公开 SDK 只观察到合并后的 1 条 `assistant/message`，不能宣称已接通逐字流。
3. B 通过 `session/query` 向空会话发 `/compact`，在响应到达前已有 `command/run` 与 `command/done`。随后核对同一 `commandId` 对应的 `session.query.completed`，没有第二次提供方请求。这里只证明命令生命周期，未验证长历史压缩率。
4. 关闭首个运行时，启动新进程执行 `session/resume`，返回 `{}`。再次等待后没有旧事件重放，测试提供方请求数保持为 1。两个进程均通过 `shutdown` 正常退出。生产版若需历史全文、单会话停止、审批及临时增量，需要为各自的协议和恢复来源另行验收。
