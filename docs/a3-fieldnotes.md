# Fieldnotes · 1.2.0-alpha.3 实时讨论与恢复

2026-12-21，macOS arm64，基线 [alpha.2 本机收发](a2-fieldnotes.md)。对应 [W09–W12](replication/06-tickets.md#W09)，对照 Jumble 26.11.2，源码 `55c7d267` 的 [J09 回复](replication/01-jumble.md#J09)、[J25 签收](replication/01-jumble.md#J25)和[原版操作记录](replication/observations.md#j-run)。所有签名和中继均在本机隔离环境。没有对原版账号执行发布。

## 桌面体验

1. 使用「本机中继」。顶部显示已完成历史同步的中继数量。点右上角「中继与身份」，在「实时收件测试」点「投递 12 条」。测试作者向 A 和 B 分别发送同一批签名事件。正文只经 WebSocket 订阅与 Tauri 通道进入应用。按新动态提示加入列表，再点「返回阅读位置」。
2. 选择「投递 100 条」可以观察四个作者和 `99+`。窗口窄时点「查看讨论」。头像和提及打开作者，返回后原讨论仍在。选择左侧「发布动态」可新开一条讨论。点击中栏的图片图标进入本机媒体预览。附件没有随文字发布。
3. 在「中继与身份」选择访客或只读模式，回复时应进入身份选择。恢复签名身份可继续。左下角切换两个隔离身份。两种身份共用公开动态，草稿和待发记录分别读取。
4. 将 B、C、D 都设成「拒绝写入」，目标选全部。在第二位小满的评论下回复，选同名候选中的 `@mika`，再发送。A 会收到签名事件，界面仍显示待发。保存草稿，恢复 B，在「中继与身份」底部重试。也可以重启，从同一份未修改稿件重新提交。检查事件仅出现一次。签收门槛取目标数三分之一向上取整，最多四个。三端一成可确认，四端至少两成。
5. 切换「发现」进入单独的离线样本。此时宿主释放持续订阅，回到「本机中继」重新读取历史。媒体选择、图片查看、独立视频预览与中继发布分开验证。

## 代码与边界

- [宿主入口](../examples/workbench/feed.rs)只开放本地、限定参数的三条指令。页面通过 `PaneHostStream` 收到类型化数据，监听者的 owner 和 generation 绑定。释放旧监听不会关闭新订阅。
- [传输](../examples/workbench/relay/src/transport.rs)为四个独立的环回端口和随机路径。每个端点有独立的追加记录和状态，只接受隔离作者签署的 kind 1 文字。服务端最多 16 条并发连接和 2,048 条事件。客户端在 EOSE 之后保持读取，关闭时发送 CLOSE。断线后重新订阅，收到 CLOSED 时区分拒绝和需要认证。未接入公网、外部认证和真实密钥库。测试身份仍以明文保存在本机私有目录中，只用于隔离数据。
- [事件索引](../examples/workbench/relay/src/live.rs)保留 alpha.2 已有稿件引用的显示编号。新事件按完整 ID 分配持久编号。多源事件按签名 ID 合并，同秒根帖以持久编号打破时间并列，保留分开的根、直接父、正文引用身份。缺失上级时延后匹配。[展示模型](../examples/workbench/src/FeedRelay.kt)独立保存已读位置与新动态。
- [待发队列](../examples/workbench/relay/src/delivery.rs)在首次投递前原子写入完整已签名事件。重启查找同作者、同操作，比较正文和标签，重试未签收端。确认后保存原事件供幂等检查。四端投递和正文独立读回用不同连接，客户端不读中继的持久文件。
- [编辑器](../examples/workbench/src/FeedEditor.kt)复用 `PaneComposer`、`PaneEmojiPicker` 与编辑快照。新帖草稿使用独立目标，发布中新编辑的内容不随旧回执清空。[正文](../examples/workbench/src/Feed.kt)接入 `PaneRichText`，可选择、复制、点击身份或查看链接。签名文字不接受自定义图片附件。

## 复验

在仓库根目录操作，沿用工作台生成器和项目构建命令。将 `http://127.0.0.1:58321/` 替换为本机工作台前端服务，`target/my-fieldnotes` 替换为已构建的工程。浏览器用例需要 Playwright 和 Chromium，桌面用例需要 macOS 图形会话。

```sh
manifest=examples/workbench/relay/Cargo.toml
cargo test --manifest-path "$manifest" --locked --target-dir target/a3-relay
cargo test --manifest-path "$manifest" --locked --target-dir target/a3-relay --test realtime repeated_subscriptions -- --ignored --nocapture
cargo build --manifest-path "$manifest" --locked --target-dir target/a3-relay --examples
node tests/workbench-live.mjs http://127.0.0.1:58321/ target/a3-relay/debug/examples/live
mkdir -p target/a3-relay/frames
node tests/workbench-live.mjs http://127.0.0.1:58321/ target/a3-relay/debug/examples/live target/a3-relay/frames --identity
node tests/workbench-relay.mjs http://127.0.0.1:58321/ target/a3-relay/debug/examples/canvas
python3 -B tests/workbench_native.py target/my-fieldnotes
```

## 实测增量

| 工单和动作 | 环境、反例与命中数 | 证据与边界 |
| --- | --- | --- |
| A3-11 · [J11](replication/01-jumble.md#J11) / [J12](replication/01-jumble.md#J12) | [Rust 集成](../examples/workbench/relay/tests/realtime.rs)观测四端 EOSE 后的事件。令 A 依次离线、要求认证、拒读，B 继续接收。A 恢复取得 115 条，合并 B 独有的一条后共 116 条。访客、只读及另一可签名身份不能沿用原作者请求 | 本机订阅和恢复 L4。用户身份为隔离工作台中的测试别名。外部认证挑战、会员资格、钱包签名未测 |
| A3-11 · 寿命 | 单独运行 `repeated_subscriptions`，100 轮四端注册和释放，其中 50 轮 A 从离线到重新收到全部 3 条历史，58.49 秒。每轮销毁后接收通道均断开 | 该结果衡量实际 WebSocket 读者与回调释放，不推断进程内存 |
| A3-13 · [J09](replication/01-jumble.md#J09) / [J25](replication/01-jumble.md#J25) | [多端签收](../examples/workbench/relay/tests/realtime.rs)三端一成确认，四端一成保留待发，切换身份拒绝跨人重试，重开恢复同一事件。另测四端均落盘但所有回执丢失，重启重发，独立连接每端仍各一份。两个不同根帖可分别回复 | 本机签名文字闭环 L4。原有 [3 项整合测试](../examples/workbench/relay/tests/loopback.rs)与本版 3 项常规整合、1 项门槛单测通过；寿命测试单列 |
| A3-13 · 编辑与回复 | [Chromium 1024 × 820](../tests/workbench-relay.mjs)点击组合表情和第二位小满，丢一次成功确认，重启后重试。另一个进程从独立连接取得 4 个签名事件，验根、直接父、正文和提及。另测第二个身份、延迟确认中继续编辑、v1/v2 旧稿迁移，累计 5 次重启 | 替换 Tauri 传输，真实 Rust 和本机中继。首次高负载并行测试在第二次提交时未观察到新请求，独立整轮重跑命中全部断言。系统拼音、原生窗口操作分列 |
| A3-11 / A3-13 · 原生 IPC | [WKWebView 集成](../tests/workbench-native.mjs)两个独立启动，首轮 3 条种子，投递直达 Compose 和新消息提示，拒收政策下四端仅 A 签收，旧 generation 解除未冲掉新订阅。重启读到 6 条且同一操作补齐全部签收，正常解订后不再收到离线回调 | 真实 Tauri 隔离测试包先后返回 `sent` 和 `reopened`。原生脚本直接调用 IPC，另核对未修改 Compose 页面中的连接数、结果数和未读数 |
| A3-12 · [J02](replication/01-jumble.md#J02) / [J03](replication/01-jumble.md#J03) | [Chromium 1024 × 820](../tests/workbench-live.mjs)，2 位作者各源 12 条、4 位作者各源 100 条，两端重复送达。原列表只有一个根帖时返回准确。再次上翻达到稳定锚点 `-1000006`、偏移 120 dp，接收 100 条、点 `99+`、回到原处，中栏偏移变化 0 dp，详情未联动 | 订阅使用[真实 Rust 进程](../examples/workbench/relay/examples/live.rs)，以浏览器测试桥替代 Tauri Channel，四端实时帧分别 115、115、3、3。切身份和离开页面共取消 2 次，回到前台保持第 3 次订阅。独立的 100 轮销毁见上 |
| A3-12 / A3-13 · 晚到父级和发布 | 同一轮切换至 yu，离页期间到达的新帖在返回时补齐。用发布按钮新建讨论，查宿主正文、作者、根与编号。延迟四份真实父帖的传输，先收子评论，孤立项从 1 恢复为 0，正文可读到对应父项。A 掉线再恢复，最终 119 个唯一事件，页面错误 0 | 本机文字与故障恢复 L4。修复了最后一个根帖原本不足一屏时，前插后滚回被列表底部钳制的问题。自动化另修正了滚轮尚未稳定、输入法后备字段处在 Shadow DOM、测试传输按行分帧的问题 |
| A3-11 / A3-13 · 身份入口与恢复 | [浏览器 `--identity` 模式](../tests/workbench-live.mjs)使用键盘切换访客和只读，分别点击新建和回复，均进入身份选择而非编辑器。选回可签名身份，在第二个父项下回复。四端一成保留待发和草稿，切换两次核对另一个身份的两项计数归零。恢复 B 后点重试 | 队列变空且从真实宿主只读回 4 项，原父级与正文不变。失败和恢复由测试桥设定中继写入策略，选择身份和重试使用页面交互 |

**最终应用前端复测**　更新新帖提示和讨论头像去重后，针对本机应用最终构建的 Wasm 前端再次从空资料目录运行实时整轮。四个源分别收到 115、115、3、3 个实时帧，119 个唯一事件，延迟四路父级，偏差 0 dp，页面错误 0。画面复核同一人两条回复只显示一个头像，计数仍为两条。身份专项、旧稿、首次原生 IPC 的结果对应此前同版本构建，独立分列。

**剩余边界**　四个本机中继只接收既定身份的签名文字，测试作者需主动点击触发。没有公网订阅、大规模分页、转发和撤销语义、工具外部签名、视频附件上传及第二端播放，不能关闭 W11、W12 或 W30 整项。原版不可直接验证的行为仍以源码依据为限。此页没有跨平台结论。
