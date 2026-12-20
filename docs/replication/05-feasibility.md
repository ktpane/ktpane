# 05　KtPane 关键技术可行性与验证顺序

[研究索引](README.md) · [差距矩阵](04-matrix.md) · [验收工单](06-tickets.md) · [实机记录](observations.md)

本次只做研究和资源测量。下面的接口、依赖和阈值均为建议，未给产品新增权限、模块、依赖或协议。固定对照版本、应用状态与未测边界见索引。优先解决三个可能改变架构的决策。

| 决策 | 当前依据 | 建议 | 什么结果会改变决定 |
| --- | --- | --- | --- |
| Emoji 是否换字体 | 现有字体单独塑形覆盖下文 3,944 条样本，应用选择器只给 8 项 | 先定位数据、回退、行内布局和编辑环节 | 在目标 WebView 中指定该字族仍缺字或失去彩色，且对照字体正常 |
| 视频如何进入 CMP | 模板只有 ComposeViewport，静态策略未允许媒体，原版播放器依赖 DOM 生命周期 | 先比较定位同步的原生视频和单画布绘制，保留可替换播放接口 | 层叠、裁剪、帧成本或全屏行为有任一硬失败，切换方案复测 |
| 能否直接用 Harness SDK | SDK 有会话和审批，桌面临时流与持久事件分别建模 | 先验证独立子进程协议，再决定是否需要额外的流适配器 | 逐段文本或单会话停止无法安全实现，就收窄已支持能力并单列替代方案 |

<a id="T01"></a>
## T01　先定位表情在何处丢失

原版把[原生数据与自定义集合](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiCollections.ts)、[手势有效性](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiPick.ts)和[行内节点](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/Emoji/index.tsx)分开处理。Fieldnotes [自建的八个按钮](../../examples/workbench/src/FeedEditor.kt#L296)绕过 [C128](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L390)。C128 由调用方传数据，以 glyph 唯一，缺少图片资源和重名短码的身份。更换字体不能补齐这些功能。

### 本轮离线测量

从[仓库字体](../../examples/ime-lab/webApp/composeResources/files/noto-emoji.woff2)取 WOFF2，和 Fieldnotes 发行资源逐字节摘要相同。用 FontTools 4.69.1 解压为内存 SFNT，uharfbuzz 0.57.0 搭配 HarfBuzz 15.0.0。按 [Unicode Emoji 17.0 数据](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)筛选 fully-qualified，逐序列使用一个新缓冲，猜测脚本与方向，移除未参与塑形的默认可忽略字符。核对 glyph ID 及 COLR 对应记录。

| 项目 | 结果 |
| --- | --- |
| 字体 | 2,001,840 字节，版本 2.055，cmap 1,508 项，COLR 基础绘制记录 4,012 项 |
| WOFF2 SHA-256 | `5cafcad89bffb2cf7b18da5be41fe17ee9d963b24c61d1efd112928e23a6d6b8` |
| 数据 SHA-256 | `1d8a944f88d7952f7ef7c5167fef3c67995bcae24543949710231b03a201acda` |
| 样本 | 情感 171、人物 2,418、动物 160、食物 131、旅行 219、活动 85、物品 266、符号 224、旗帜 270 |
| 结果 | 3,944 条各映射到一个非零字形，3,944 个 ID 互异且均有 COLR 记录。👩🏽‍💻 为 503，🇨🇳 为 2561，❤️ 为 2656 |
| 未测 | 没有执行 Skiko 光栅化、字体回退或逐像素美术正确性验证。非完整序列、私有图片、混排与系统输入另测 |

复测时将 Unicode 文件保存到临时目录，使用隔离 Python 环境安装上述版本和 Brotli，传入原字体和数据路径。记录运行时库版本。下面是只读检测核心，不需要重新编译 KtPane。

```python
import io, sys
from fontTools.ttLib import TTFont
import uharfbuzz as hb
tt = TTFont(sys.argv[1])
tt.flavor = None
buf = io.BytesIO()
tt.save(buf)
font = hb.Font(hb.Face(buf.getvalue()))
color = {tt.getGlyphID(r.BaseGlyph) for r in tt["COLR"].table.BaseGlyphList.BaseGlyphPaintRecord}
ids = []
for line in open(sys.argv[2], encoding="utf-8"):
    row = line.partition("#")[0].strip()
    if not row:
        continue
    code, form = row.split(";")
    if form.strip() != "fully-qualified":
        continue
    b = hb.Buffer()
    b.add_codepoints([int(v, 16) for v in code.split()])
    b.guess_segment_properties()
    b.flags = hb.BufferFlags.REMOVE_DEFAULT_IGNORABLES
    hb.shape(font, b)
    glyphs = [i.codepoint for i in b.glyph_infos]
    assert len(glyphs) == 1 and glyphs[0] != 0 and glyphs[0] in color, (code, glyphs)
    ids.extend(glyphs)
print(hb.version_string(), len(ids), len(set(ids)))
```

**定位顺序**　同一串文字分别在显式 Emoji 字族、[默认回退](../../templates/base/webApp/src/Main.kt#L35)、输入中、预览、重启后的正文中比较。统一用中英文字夹住样本，添加 VS15 与 VS16、肤色、ZWJ、旗帜、组合重音和从右到左的文字。逐项记原始标量、UTF-16 边界、实际选区、基线与截图。显式字体正常而默认路径异常时先查字体回退和分段。两者都正常而输入后异常时查编辑事件。只在选择器缺失时查数据、索引和渲染范围。[现有黄色像素测试](../../tests/offline-fonts.mjs#L49)适合作为开机冒烟测试。

**候选设计**　C128 保留当前便捷入口，给可扩展的数据源增加稳定 ID、显示名、关键词、类别、变体及内容槽。原生序列用码点序列标识，图片用集合、短码和资源地址区分。最近记录按身份独立。GIF 搜索需要取消、分页与失败态。Nostr 的自定义表情标签由应用序列化，参考 [NIP-30](https://github.com/nostr-protocol/nips/blob/master/30.md)。不让主题、字体或普通文字 API 认识 Nostr。删除、左右移动和撤销按[扩展字素簇](https://www.unicode.org/reports/tr29/)核对，输入法组词期间让系统持有组合区。字号和色彩需要实机验证。

<a id="T02"></a>
## T02　视频播放与 WebView 合成

[原版](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/VideoPlayer/index.tsx#L76-L132)在进入视口时延后复查可见性，离屏交给[媒体管理器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-manager.service.ts)处理。KtPane [现有演示](../../examples/workbench/src/FeedArt.kt#L101)异步生成绘图参数。占位高度可以复用，解码、时钟、音轨和错误都要新增。

**先检查宿主。** [模板策略](../../templates/base/src-tauri/tauri.conf.json#L22)声明 default-src 'none'，没有显式 media-src。按 [CSP 的回退规则](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Content-Security-Policy/media-src)，不能从允许 img-src 或 connect-src 推出允许视频。开发服务器和[发行策略](https://v2.tauri.app/security/csp/)都要检查最终响应与实际播放。为独立媒体验证工程按资源最小范围显式声明来源，实测同源、受控 Blob 和本地授权文件。不要放宽全部模板、关闭 CSP 或开放任意路径。记录重定向、MIME、Range/206、跨源策略、授权失效和资源回收。

| 候选 | 组合方式 | 收益 | 终止条件 |
| --- | --- | --- | --- |
| A　DOM video | 运行时挂载受控视频节点，CMP 上报根坐标、可见裁剪区和层级。统一转换 dp、物理像素、CSS 像素 | 可直接验证原生播放、音轨和全屏 | 遮罩被视频盖住、圆角泄漏、滚动错位、键盘或滚轮被抢占且无法修正 |
| B　视频帧入画布 | video 负责解码，按[帧回调](https://developer.mozilla.org/en-US/docs/Web/API/HTMLVideoElement/requestVideoFrameCallback)驱动更新。先用 [drawImage](https://developer.mozilla.org/en-US/docs/Web/API/CanvasRenderingContext2D/drawImage)作浏览器对照，另验可用的 Skiko 导入路径 | 可以比较同层裁剪、缩放和动效 | 浏览器 2D 画布能画不等于 Skiko 可用。CPU 回读、纹理复制、跨源限制或内存超标时淘汰 |
| C　宿主播放器 | 由受限 Tauri 扩展管理原生表面和句柄，UI 只订阅状态 | 为 A/B 无法覆盖的格式或宿主提供备选 | 需逐平台维护窗口层级、输入、生命周期和安装包。无明确收益时不引入 |

播放器实例按媒体 ID 和代次管理。区分空闲、加载元数据、可播放、播放、缓冲、定位、暂停、结束、失败和释放。`play()` 的 [Promise 可能被拒绝](https://developer.mozilla.org/en-US/docs/Web/API/HTMLMediaElement/play)，按钮要跟随真实事件。预览禁播、自动播放、声音互斥和画中画例外归应用播放协调器。退出列表释放观察器、定时器和资源，在详情页接管时先转移所有权。迟到的旧事件不能更新复用后的新行。

**实验**　在同一台机器的浏览器和打包 WebView 使用带帧号、进度和可识别音轨的横版、竖版、损坏样本。固定视频时长、编码、分辨率及窗口。在 1、1.25、1.5、2 倍缩放对照拖窗、双栏、遮罩、全屏与输入法。静音下核对画面与时钟，声音测试另行取得合适条件。连续往返 20 次检查残留，记录 CPU、RSS、掉帧、首帧、最长冻结、离屏活动实例数。建议同宽几何偏差 ≤1 dp，容器销毁后活动实例归零，遮罩穿透和错误音轨为零。比较完整用例见 [V01–V15](06-tickets.md#video)。本轮没有在 KtPane 实现播放原型。

<a id="T03"></a>
## T03　富文本、编辑器与输入法

**当前断点**　[PaneComposer](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Suggestions.kt#L385)有候选和区间引用，[输入内核](../../kotlin/ktpane-ui/src/dev/ktpane/ui/PaneTextArea.kt)已有组词处理。问题能发生在选择之后。对照 [Fieldnotes](../../examples/workbench/src/FeedEditor.kt#L143) 和 [Studio](../../examples/workbench/src/ChatInput.kt#L55)，即使草稿能准确重开，发送端仍会丢字段。投入复杂排版前，先让发送端能精确恢复选中的第二个同名对象。

| 层 | 最小契约 | 冲突时的处理 |
| --- | --- | --- |
| 编辑 | 一份文本与选区，显式约定 UTF-16 半开区间，来源、稳定 ID、显示名分开。IME 组合区只属于当前编辑会话 | 输入法确认优先。候选键、发送键均等确认结束，测试一次按键只发生一种动作 |
| 操作 | 一次插入、粘贴、拖入或撤销同时修改文字、引用和附件次序。选择键含候选来源 | 跨区改写时更新或解除受损引用。禁止凭同名文字猜 ID。过期检索不得覆盖当前组 |
| 草稿 | 所有者、目标、版本、正文、选区、引用、附件票据分开存。业务补根与直接父、工作区、模型、模式 | 存储失败不关编辑器。重启时校验区间、附件可读性和版本。损坏数据保留可恢复正文并提示 |
| 发送 | 截取不可变快照并生成客户端操作 ID。入队回执和远端结果区分 | 只清理被接收的草稿版本。等待期间新输入保留，拒收可修正，重试先核对状态 |
| 回读 | 从第二个消费者读取事件或会话记录，映射至同一语义文档 | 缺失属性逐个列出。显示名、摘要与正文相同无法替代 ID 断言 |

建议先扩展当前文本内核和独立文档模型，保留现有字符串 API。选区、剪贴板、跨段撤销、无障碍朗读或系统候选定位若无法在同一内核稳定实现，再比较独立 DOM 编辑器。后者需单测与画布焦点切换、滚动裁剪、主题、屏幕阅读器、撤销以及热重载时未提交文本的去向。同一时刻只允许一个输入所有者。普通回复、提示词、长文编辑共享数据模型的可用子集，长文的块级操作另验。

**系统回归**　浏览器组合事件可验证事件顺序。目标 WebView 再用系统拼音逐键跨行 30 次，分别在首行末、软折行、底部、弹层边缘和拒绝审批后输入。每个前缀、选择后的正文和选区需回读，另录候选窗与插入点关系。包含连续退格、左右移动、Esc、Enter、Shift+Enter、粘贴和焦点离开。[前轮 A05](../alpha-1.2.md)没有证明系统候选窗边缘避让。

<a id="T04"></a>
## T04　增量 Markdown、代码与差异

[原版助手正文](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/AssistantMarkdown.tsx#L56-L100)和[增量测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/tests/markdown-incremental.client.spec.tsx#L61-L177)给出可重复的对照。KtPane 可以复用 C091 内容槽、C071 代码显示、C092 跟随和阅读锚点。另建可选解析层输出稳定块、行内样式、来源区间和纯文本选区映射。帖子实体、Markdown、工具输出和差异视图分别解析，共用排版和选择。原始字符串始终可取回。

1. 固定 [CommonMark 0.31.2](https://spec.commonmark.org/0.31.2/) 的基础用例并单列目标扩展。先做完整解析作为比较基准。流中遇到未闭合围栏、列表、链接定义、表格或分段换行，允许先呈现可读原文，完成时与整篇解析比较。后置定义可能改变前文，不能永久冻结所有旧块。
2. 以消息与块的稳定身份保留滚动、折叠和选区。按帧合并显示更新，原始事件逐条记录，解析结果带输入版本。跨块复制必须与原文或明确标识的格式化结果一致。默认禁用可执行 HTML，外链和远端图片走显式处理策略。
3. 分开验证超长单行水平滚动、代码语法、复制、行号与折叠。差异需要文件、块、旧行号、新行号、增删类型、二进制和截断提示，任何操作都要绑定版本及目标文件。颜色以外另给增删标记。
4. 对相同内容跑按字符、随机分块、跨多字节边界、晚到及中断再接续。比对最终块、复制内容、工具插入位置和阅读位置。以 1,000 次增量为基线，再测 10 倍文本与长代码。记录首个可读字、解析耗时分布、重排块数、输入至回显、峰值内存及无任务时的占用。失败时保留完整原文与可重试入口。

**路线选择**　优先评估可编译到当前 Kotlin/Wasm 目标的解析器和真实发行体积。其次在明确边界内评估 JS 解析后传结构化块的编解码与复制成本。不能同时满足正确性和输入响应时再比较受限 DOM 展示。尚未选定第三方包，也没有声称 JVM 依赖能直接在 Wasm 工作。


<a id="T05"></a>
## T05　Fieldnotes 的数据与会话

[原版订阅](01-jumble.md#J12)、[回复](01-jumble.md#J09)、[发布](01-jumble.md#J25)与 [Fieldnotes 样本](../../examples/workbench/src/FeedState.kt#L67)存在三种不同的顺序。中继到达的次序、事件自身的时间和用户当前的阅读位置需要分别保存。原始事件、按账号派生的索引、UI 列表的稳定键分开维护。跨两个中继合并使用事件身份去重，保留各来源和回执。历史查询结束、后续订阅关闭、连接失效分别处理，参照 [NIP-01](https://github.com/nostr-protocol/nips/blob/master/01.md)。不要给离散的网络事件套一个臆造的无缺口全局序号。

**建议试验**　在本机两个隔离中继与两个临时客户端间，用已知父子关系的小型事件集测试。只允许回环地址，禁用真实发现、外部上传和公开资料发布。成熟协议库处理签名与验证，宿主只向应用提供受限操作。先读，再限定写入测试服务。测试节点不能访问个人凭证。公开网络兼容性单独记录。

- **只读**　先回放重复 ID、同秒不同事件、迟到的父帖、屏蔽作者和断线补页。核对收取、校验、去重、策略过滤、待提示与可见的各段计数。只显示一个条目仍需保留多个来源。稳定键按展示位置区分同一事件在不同引用分支的实例。
- **写入**　保存目标、直接父、根、提及的身份、短码资源、附件顺序与幂等操作 ID。用 [NIP-10](https://github.com/nostr-protocol/nips/blob/master/10.md) 对照帖子关系，特殊事件按各自规则分流。模拟两个中继一成一败、回执晚到和进程退出。保留原事件与每端状态，明确哪些条件允许重试。第二个客户端按 ID 查询并点击提及，再核对发布端历史。
- **恢复**　可先比较 WebView 存储和由 Rust 管理的本地事务队列。前者复用当前草稿路径，先测容量、清理和应用切换。需要跨窗口一致、崩溃后可核对的待发队列时优先试宿主事务。保留原有草稿读取和迁移失败退路，撤销权限后重新取附件授权。私信、钱包和身份秘密不纳入公开事件缓存。

<a id="T06"></a>
## T06　Studio 能从 Harness 取得什么

先选一条可维护的协议边界。首选单独的应用适配层，由受限 Rust 宿主连接固定版本的 dsh 进程，按[官方 SDK](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/README.zh.md)及[启动约定](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/client/src/launch.ts#L54)验证逐行 JSON-RPC。可先用同版本官方客户端当对照，免去立即重写协议。对比外部安装与 [Tauri sidecar](https://v2.tauri.app/develop/sidecar/) 的发现、版本、签名、启动、终止及包体。未选定捆绑方式或取得打包结论。通用 UI 不启动 shell，不托管凭据，也不向标准模板新增执行权限。

| 必须区分的对象 | 上游约束 | 接入与失败判据 |
| --- | --- | --- |
| 请求和轮次 | [方法表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L193-L242)区分普通 prompt、命令 query、等待和结束通知 | 创建本地待接收消息，处理早到通知，用 session、message 或 command 对应。无确认保留草稿。完成一条命令不代表所有工具已完成 |
| 可恢复会话与可见历史 | [恢复测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/server/tests/resume.spec.ts#L179-L195)显示 resume 返回空对象，恢复的旧事件不重播，后续变化仍通知 | 单独验证历史读取入口或自有有序日志。新实例只收到最新通知时显示历史缺口，禁止凭空拼一份完整对话 |
| 持久游标 | [首条可为 0](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/tests/history-controller.host.spec.ts#L38)，[PaneSubscription](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Streams.kt#L23-L70)只收大于当前非负游标的整数 | 对从零连续的完整日志可用显式加一映射，保留原值并检查上限。过滤、分页和多会话先重建各自范围。测试第一条、重复、超容量缺口、快照覆盖、换代迟到 |
| 暂态文本 | [进程内累积器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/assistant-stream.ts#L36-L94)核对 revision、attemptId、startedAfterSeq 和 chunk index。[显示层](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/client/sessions/assistant-stream.ts#L77-L90)可用小数排序 | 持久事件和暂态覆盖层分别更新，不截断小数当游标。遇缺口清理本次预览并重新取得基线，正式消息只结算一次。先记录 SDK 实际通知粒度，若只有整段则标整段，禁止定时拆字冒充实时输出 |
| 审批与问答 | [初始化协商](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L17-L48)与反向请求分开。审批的 callId 和 reason 可缺，结果有 allowed-once、rejected、cancelled。问答另有 requestId | 用连接代次、会话与 RPC 标识区分审批，调用关联可空。[PaneDecision](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Streams.kt#L3-L21)要求非空 call 且为布尔决定，仅可复用一次性互斥思路。不得借用同名调用、伪造参数或把断开记录成拒绝。显示待决、提交中、宿主确认和执行结果 |
| 超时、停订和停止执行 | [官方客户端](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/client/src/client.ts#L181-L189)说明请求超时后服务端仍可继续运行，协议没有逐请求取消 | 收到可验证终止前只显示已停止等待或正在请求停止。保留清理日志。不得为停止单会话而关闭共用进程。两个并发会话必须独立验证 |

**替代路线**　若产品确需逐段模型帧或单会话取消而公开 SDK 不提供，单独评估桌面控制器的受支持入口，列出版本锁定、额外依赖、升级测试与分发限制。先用同一空工作区、同一确定性测试提供方逐条比对原始通知和最终历史，再判断能否承诺实时能力。离线捕获可做回归。活的执行器、真实模型、真实审批和模拟提供方分别出结果。

<a id="T07"></a>
## T07　技术试验的共同退出条件

1. 保留空白消费工程，只依赖拟交付的公开模块。对照 Hello 的冷启动、发行体积、资源清单与默认权限。Wasm、字体、媒体资源、宿主二进制分别报差值。任何新增可选能力均须有未启用的对照组。
2. 在 Mac 打包 WebView 和浏览器按同输入对照。拟称支持 Windows 或 Linux 的部分，分别验证对应宿主、媒体、IME、文件路径和进程清理。每组记录版本、窗口、缩放、前后台、样本、冷暖状态及原始耗时。至少 30 次的延迟样本报告中位数、P95、最大值和失败次数，不能用平均数掩盖漏输入或白帧。
3. 建议同一输入、内容不重排时锚点和几何漂移 ≤1 dp。宽度导致重排则看相同语义段、插入点和选区是否可见。数据丢失、错误目标、错误批准、重复执行、关闭后仍播放均为失败。视觉性能尚无统一实机基线的项先保留原始对照，门槛在试验前写定。
4. [工单](06-tickets.md)每项保留通过证据、失败样本与备选路线。一个方案失败可以保留后续研究，不能把未验证的能力直接列入框架已支持清单。
