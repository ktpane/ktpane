# A2-12 · Fieldnotes 本机文字收发

2026-12-20，KtPane 1.2.0-alpha.2，macOS 27.2.1 arm64，Rust 1.98.0，Node 26.10.0，Playwright 1.64.1。此处记录[研究矩阵](replication/04-matrix.md#D08)中 D08、D10、D31 的本机文字路径增量。原版比对沿用 Jumble 26.11.2、提交 `55c7d267` 的[编辑](replication/01-jumble.md#J07)、[直接父项](replication/01-jumble.md#J09)与[重试](replication/01-jumble.md#J25)源码定位及 [JR2、JR4、JR9](replication/observations.md#j-run) 操作记录。原版走查观测了候选、回复层与草稿，未在原版签名或发帖。

## 怎样体验

1. 进入桌面应用的「本机中继」。主帖下的两位小满分别是 `@xiaoman` 和 `@mika`。窄窗先点「查看讨论」。
2. 在 `@mika` 的评论下点回复。输入 `👩🏽‍💻 你好 @小满`，从候选里明确选择第二位，换行输入「明天见」。仅键入同名文字无法建立身份引用。
3. 取消并保存草稿，切换左下角身份后确认草稿隔离。切回原身份，重开目标评论发送。核对最新收件、直属父评论及事件号，点击正文中的提及应打开 `@mika`。
4. 切换身份，刷新中继或重启应用，核对事件仍只有一条。如未取得回执，保留原内容重试。改变内容或提及将产生新的操作。

「发现」等页面仍为独立离线样例。中继仅接收本机隔离身份签署的文字，封面是示例插画。没有公网发现、真实账号、上传、视频播放、远端自定义表情、多中继签收或常驻订阅。[W12 全量用例](replication/06-tickets.md#W12)与 [W30](replication/06-tickets.md#w30-的两条签收路径) 仍需这些能力，不能据此关闭。

## 数据与权限

- [编辑器](../examples/workbench/src/FeedEditor.kt)在明确提交时调用 `paneEditorSnapshot`。按身份和目标保存版本、正文、选区、实体来源与 ID、UTF-16 位置、失败附件、根和父事件 ID。草稿兼读 v1/v2。发送前写入本地存储，重试同一操作和版本，接收后比较编辑内容再清理。应用层负责身份和目标，库里没有 Nostr 协议字段。
- [适配器](../examples/workbench/src/FeedRelay.kt)只调用本地 main 窗口的 [feed_relay](../examples/workbench/feed.rs)。宿主接收读取和文字回复两类请求，不接收节点地址、文件路径、签名材料或待签任意事件。只有 Fieldnotes 工程添加此命令。
- [宿主](../examples/workbench/relay/src/lib.rs)为 8 个测试别名生成一次性本地密钥，其中 2 个可操作。为支持重启，身份、事件和当前连接地址保存在应用本地数据目录下的 `fieldnotes-local-v1`。Unix 目录为 0700，数据文件为 0600。密钥以明文存于该测试目录，未接入生产密钥库，不应放入真实身份或私人数据。
- [中继](../examples/workbench/relay/src/transport.rs)按进程分配环回端口和随机路径，拒绝带浏览器 Origin 的连接。实现 [NIP-01](https://github.com/nostr-protocol/nips/blob/master/01.md) 的单次 EVENT/OK 和 REQ/EVENT/EOSE/CLOSE 快照子集，上限 512 条。每次发布使用新连接读回并验签。正文中的 `nostr:npub…` 按 [NIP-27](https://github.com/nostr-protocol/nips/blob/master/27.md) 编码，按 [NIP-10](https://github.com/nostr-protocol/nips/blob/master/10.md) 标注根与直接父项。附加 `fieldnotes-ref` 区分明确选择与字面文本，`fieldnotes-op` 关联重试和文档版本。

## 复测

在仓库根目录执行。浏览器测试需可用的 Playwright、Chromium 和已由本机静态服务器提供的工作台前端。

```sh
manifest=examples/workbench/relay/Cargo.toml
cargo test --manifest-path "$manifest" --locked --target-dir target/a2-relay -- --nocapture
cargo build --manifest-path "$manifest" --locked --target-dir target/a2-relay --examples
node tests/workbench-relay.mjs http://127.0.0.1:57843 target/a2-relay/debug/examples/canvas
node tests/workbench.mjs http://127.0.0.1:57843 drafts feed
```

桌面应用运行期间，`target/a2-relay/debug/examples/inbox "$APP_LOCAL_DATA/fieldnotes-local-v1/reader.json"` 可独立连接当前中继。将 `APP_LOCAL_DATA` 指向该样例标识符的应用本地数据目录。工具只读地址、订阅和验签，输出事件与作者 ID、根、父、提及和正文线长，不输出密钥、连接地址或原文。

## 结果

| 检查项与来源 | 实测步骤与反例 | 证据与结论 |
| --- | --- | --- |
| J09、J25 · 宿主 | 在第二条评论下选第二人，重复同一操作并重启。另以第一条为父，按顺序提及第二和第一位，保留第三个字面量，两个发送身份各发一次。再回复此子评论 | [Rust 集成测试](../examples/workbench/relay/tests/loopback.rs) 3/3。独立 OS 子进程从 WebSocket 取到 4 个签名事件，逐一验签，核对正文、根、直接父与提及。另一组深层回复继承 4 个不同参与者，重复操作无新事件 |
| J25 · 异常 | 非本地提交者、错误根或父、越界提及、夹带外部地址、重复操作换父、第二写者、浏览器 Origin 及非本机签名者 | 宿主或中继逐一拒绝。签名有效的陌生作者收到负回执，重读仍只有 3 条初始事件。服务销毁后旧连接地址失效 |
| J07、J09、J25 · 画布操作至第二端 | 1024 × 820，Playwright Chromium。用鼠标点「程序员」组合表情，再点第二人并保存，换身份、切回、重开。丢弃一次成功回执，重启后原样重试 | [跨进程测试](../tests/workbench-relay.mjs)通过。替换的只有 WebView 的 invoke 传输，Rust 服务照常签名、写入和读取。两次提交的操作、版本、回执和文档相同，实际新增 1 条。第三个进程 [inbox](../examples/workbench/relay/examples/inbox.rs) 在同一轮从套接字独立验签 4 条事件，根、父、提及公钥、事件号逐一一致。重载后点正文提及进入 mika |
| J07、J25 · 延迟与恢复 | 第二个身份 yu 在第一条评论下回复，延迟交付回执，期间继续输入。另在「发现」加入两个示例附件，第二个失败后存稿重开 | 完整用例共重建 5 次中继并同步重载页面。旧回执保留新的编辑，明确保存后重开匹配。失败附件重开仍禁用发送，点重试后恢复。另向隔离浏览器植入 v1、v2 两份旧稿，经正常编辑保存迁移为 v3，核对 mika 和 people 均保留。再跑 [drafts](../tests/workbench-drafts.mjs) 通过。附件属 L2 离线样例 |
| 旧版 A01、A02、A03、A07、A08、A09 · 离线回归 | [工作台回归](../tests/workbench-feed.mjs)保留 1,000 条样例，10 轮改变窗口、20 轮往返滚动，长文输入与中断恢复 | 6/6 通过。作者返回与前插后的锚点偏移均为 0，异步加载计数 87。15 行、选区末端 77、两个身份、两个回复目标、mika 身份、三个附件均保留。加载次数仅指样例插画 |
| J25 · Tauri 边界 | macOS WKWebView 隔离测试包，两次启动，用 [原生命令脚本](../tests/workbench-native.mjs) 直接调用命令，尝试越权访问 Studio、伪造根、错误提及和重试改父 | 首轮报告 sent，第二轮 reopened。拒绝项和同一事件回读通过。此项覆盖真实 Tauri 命令与权限，未在原生窗口自动操作输入法或点击提及 |

**回归中发现的问题**　最初直接比较 Compose 的可变附件列表与普通列表，未编辑的草稿也被判断为有修改。丢回执后重新打开时生成了新的操作键，收件端出现两条相同回复。改为比较附件内容快照，并要求重试前后请求、回执和事件总数同时一致。初次自动化也遇到构建并发时语义树尚未绘制的超时，改为等待对应语义就绪后重新执行，保留全部业务断言。

**分级与边界**　单个回环中继上的文字回复和重试达到 L4。原版未在相同数据上发帖，未验证与公网 Jumble 的互通或多中继故障恢复。宿主命令、Chromium 画布和独立客户端各自的观察范围如表所列。未在 Windows、Linux 运行，未验证机器掉电、磁盘满或系统拼音候选窗位置。
