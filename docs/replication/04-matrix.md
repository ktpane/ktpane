# 04　Jumble、DeepSeek Harness 与 KtPane 的能力差距

2026-12-24　[组件复用治理记录（G0–G9）](reuse.md) · [184 个公共入口](reuse-components.tsv) · [G0–G9 工单](reuse.tsv)

2026-12-23　D23、D33 的[本机签名关注](jumble-follow.md)按 L3 记录，覆盖同名作者和双向互动。

2026-12-23　D27 的[真实肤色变体、三形态与浮层连续插入](../a3-content.md#emoji-picker-2026)已在本地 Chromium Web/Wasm 按 L4 记录（含两套纯公开 API 独立工程与 Studio 本机隔离签名中继闭环）；未重跑在线 Jumble 同条件对照、未测打包 WebView，以下 alpha.1 冻结基线保持不变。

2026-12-23　D26 的[签名屏蔽词](jumble-words.md)可在本机独立验签，公开组与私密组分别增删。

2026-12-22　D26 的[作者屏蔽](jumble-mutes.md)按本机 L3 记录，原版与复刻重开时的媒体请求存在差异。

2026-12-22　D26 的[中继收藏](jumble-bookmarks.md)可独立读回签名列表，离线示例另计。

2026-12-22　D26 的[敏感内容显示](jumble-warnings.md)按 L3 记录，屏蔽作者仍独立。

2026-12-22　D34、D35 的[链接预览](jumble-links.md)有真实摘要读回。外部讨论限于本机匹配。

2026-12-21　D23、D35 的[头像与本机资料](jumble-avatars.md)按显示、隐藏、访问、编辑分开核对。D08 包含提及候选的回归。以下原始等级保留为历史基线。

D05、D06、D26 增量见[自动加载与图库](jumble-media.md)。D18、D19、D26 增量见[短片与播放权](jumble-video.md)。其中 D26 验证正文图片和短片可见性偏好。屏蔽作者仍需独立核验。

当前变更详见 [alpha.3 增量对照](../alpha3-1.2.md#scope)。原始编号和能力分级保留。

[索引](README.md) · [可筛选 TSV](04-matrix.tsv) · [实机证据](observations.md) · [组件台账](03-components.md) · [验证顺序](06-tickets.md)

以下为 alpha.1 的冻结基线。[alpha.2 各动作的回读及反例](../alpha2-1.2.md)单独记录，其中 [D08、D10、D17、D31 本机文字](../a2-fieldnotes.md)、[D43、D44 宿主收件及 D66 协议试验](../a2-studio.md)、[D18 媒体合成](../a2-media.md)、[A2-09 离线字形回退](../a2-fonts.md)适用的依赖范围不同。

54 个任务组拆为 67 个动作。J 行由 Jumble 提出，H 行由 Harness 提出。第二个应用有同类需求时并列展示。原版一列写动作与已核实的边界，点编号看固定提交、具体条件、缺口与反例。组件列是可复用或待评估的入口，点名称看公开实现、限制与直接引用。出现组件名不保证应用已接入。W 编号均为拟议工单。

**读数规则**　「本」指[当次原版运行](observations.md)，「前」指前轮同版本走查，「源」为已定位原版实现、该动作未实测。「待证」表示版本、启用或证据不足，不作缺失判断。破折号表示此行未对另一产品提出同一目标。一次看到入口、历史或控件无法替后续动作背书。F 与 S 的层级根据本机工作树和[既有离线验收](../alpha-1.2.md)判断，当前未重跑两套 KtPane 应用。没有把原版界面读数当成 KtPane 测量。

| 层级 | 该项达到的证据 | 升级时还缺什么 |
| --- | --- | --- |
| L0 | 目标动作在该应用缺失或没有接线 | 可识别的入口及数据契约 |
| L1 | 文字、静态卡片、样例展示 | 用户动作可改变正确对象并有反馈 |
| L2 | 本地交互、合成数据或确定性回放 | 接上真实依赖后由独立一侧读回 |
| L3 | 指定子能力有真实输入、存储、资源或服务证据 | 全链成功、异常与恢复，逐字段核对 |
| L4 | 在真实目标环境，业务结果、失败、重试及恢复均有证据 | 对照原版并在独立消费工程证明公开接口足够 |
| L5 | L4 成立，原版关键行为对照通过，框架部分独立复用，已记录有意差异和平台 | 按版本和环境持续回归 |

同格包含两个动作时分别标明限制。L3 只适用于列明的子能力。例如恢复本地文本不能证明服务端恢复。层级描述证据深度，不作平均、不按组件数算完成率，静态核查也不能提升运行层级。当前没有将任何整条产品链列作 L4 或 L5。

## 实机证据覆盖

逐行读取[差距 TSV](04-matrix.tsv)的「原版实测范围」，同时存在本轮和前轮记录时只计本轮。一个观察可支持多行，某些只确认菜单项或历史值出现。下表统计证据来自哪里，不能解读为通过率。「仅前轮」包括此前尝试触发审批但未出现待决卡的记录。

| 原版 | 本轮有相关读数 | 仅前轮有相关记录 | 仅源码 | 版本待证 | 合计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Jumble | 16 | 6 | 13 | 1 | 36 |
| DeepSeek Harness | 18 | 8 | 5 | 0 | 31 |
| 合计 | 34 | 14 | 18 | 1 | 67 |

每行的 JR / HR 编号对应 [Jumble 运行记录](observations.md#j-run)和 [Harness 运行记录](observations.md#h-run)。对照示例可先看 [D17](#D17) 的直接父评论、[D18](#D18) 的视频、[D27](#D27) 的表情、[D53](#D53) 的审批和 [D58](#D58) 的上下文。

## Jumble 与 Fieldnotes

| 行与原版 | 原版动作及证据 | Fieldnotes | Studio | KtPane 候选 | 责任与差距 | 工单 |
| --- | --- | --- | --- | --- | --- | --- |
| <a id="D01"></a>D01 [J01](01-jumble.md#J01) | 双栏下钻、作者返回 · 前 JR7–8 | L2 帖子、作者槽和锚点 | L2 对话与轨迹往返 | [PaneWorkspace](03-components.md#C160)、[PaneList](03-components.md#C013) | UI 保存页面键和分栏状态，应用补多级路由、淘汰及重建 | [W02](06-tickets.md#W02) |
| <a id="D02"></a>D02 [J02](01-jumble.md#J02) | 历史分页与实时归并 · 源 | L2 整数去重，无历史游标 | L2 回放前插 | [PaneList](03-components.md#C013)、[PaneMessageScroller](03-components.md#C092) | 协议层分来源、修订与转发，UI 保锚 | [W11](06-tickets.md#W11) |
| <a id="D03"></a>D03 [J03](01-jumble.md#J03) | 新帖头像与提示 · 源 | L2 显示 100，原版为 99+ | — | [PaneAvatarGroup](03-components.md#C068)、[PaneBadge](03-components.md#C003) | 应用先过滤再计数，组件单测四人、百条、窄屏 | [W11](06-tickets.md#W11) |
| <a id="D04"></a>D04 [J04](01-jumble.md#J04) | 正文内实体及嵌套引用 · 本 JR2、前 JR8 | L2 正则着色及样本引用 | L1 文字与固定代码 | [PaneText](03-components.md#C002)、[PaneMessage](03-components.md#C091) | 内容层解析为可寻址区间，路由分发点击 | [W05](06-tickets.md#W05) |
| <a id="D05"></a>D05 [J05](01-jumble.md#J05) | 异步占位、重试 · 前 JR8 | L2 延迟绘画与失败注入 | — | [PaneAsyncImage](03-components.md#C162)、[PaneAspectRatio](03-components.md#C069) | UI 接入真实图片解码、取消和缓存 | [W06](06-tickets.md#W06) |
| <a id="D06"></a>D06 [J06](01-jumble.md#J06) | 大图、图库导航 · 源 | L2 本地图浮层 | — | [PaneDialog](03-components.md#C018)、[PaneCarousel](03-components.md#C070) | 媒体层验证顺序、变焦、拖拽、返回焦点 | [W06](06-tickets.md#W06) |
| <a id="D07"></a>D07 [J07](01-jumble.md#J07) | 中文组词、候选、预览 · 前 JR9、本 JR4 | L2 提及和预览 | L3 系统拼音限已测入口 | [PaneTextArea](03-components.md#C007)、[PaneComposer](03-components.md#C161) | 输入层复用组合区保护，跨入口补系统候选位置 | [W03](06-tickets.md#W03) |
| <a id="D08"></a>D08 [J07](01-jumble.md#J07) | 同名提及发送后能点对人 · 前 JR9 仅编辑 | L0 发送未存目标 ID | L0 仅留路径等正文 | [PaneComposer](03-components.md#C161) | 应用保留结构化实体，第二端按身份解析 | [W12](06-tickets.md#W12) |
| <a id="D09"></a>D09 [J08](01-jumble.md#J08) | 提及机器人后的命令 · 待证 | 待证 | — | [PaneComposer](03-components.md#C161) | 原版当前提交未定位，先核版本和触发条件 | [W01](06-tickets.md#W01) |
| <a id="D10"></a>D10 [J09](01-jumble.md#J09) | 查看讨论分类与父子关系 · 本 JR2、前 JR8 | L2 合成评论 | — | [PaneTabs](03-components.md#C012)、[PaneList](03-components.md#C013) | 业务层按根和直接父建图，区分未知、删除和屏蔽 | [W11](06-tickets.md#W11) |
| <a id="D11"></a>D11 [J10](01-jumble.md#J10) | 长文创作与阅读定位 · 本 JR4 入口 | L0 长文本无专用文档 | L0 无长文路由 | [PaneTableOfContents](03-components.md#C112)、[PaneTextArea](03-components.md#C007) | 内容层补文档块，应用处理目录、修订和草稿 | [W16](06-tickets.md#W16) |
| <a id="D12"></a>D12 [J11](01-jumble.md#J11) | 中继配置、观测和会员 · 源 | L0 | — | [PaneDataTable](03-components.md#C030)、[PaneStatusBar](03-components.md#C102) | 中继适配器提供连接状态和资格，UI 不推断权限 | [W10](06-tickets.md#W10) |
| <a id="D13"></a>D13 [J12](01-jumble.md#J12) | 订阅、取消和重连 · 源 | L0 本地注入 | — | [PaneList](03-components.md#C013) | 协议适配器区分断线、历史结束、取消及重放 | [W10](06-tickets.md#W10) |
| <a id="D14"></a>D14 [J13](01-jumble.md#J13) | 私信与跨设备已读 · 源 | L0 | — | [PaneMessage](03-components.md#C091)、[PaneMessageScroller](03-components.md#C092) | 应用另设身份边界、消息存储和已读同步 | [W15](06-tickets.md#W15) |
| <a id="D15"></a>D15 [J14](01-jumble.md#J14) | 侧栏折叠、单双栏和吸顶 · 前 JR7–8 | L2 偏好与窄窗切换 | L2 抽屉与检查器 | [PaneWorkspace](03-components.md#C160)、[PaneScrollHeader](03-components.md#C111) | 布局层提供约束，应用记录 680 与原版断点差异 | [W02](06-tickets.md#W02) |
| <a id="D16"></a>D16 [J15](01-jumble.md#J15) | 草稿保存、重开、退出 · 前 JR9、本 JR6 | L3 本地存储及选区 | L3 本地草稿 | [PaneComposer](03-components.md#C161)、[PaneAlertDialog](03-components.md#C083) | 文档层保版本，已存草稿与新修改分别处理 | [W03](06-tickets.md#W03) |
| <a id="D17"></a>D17 [J15](01-jumble.md#J15) | 同根不同父回复发送后能追溯 · 源 | L0 草稿保留父 ID，发出时丢失 | — | [PaneComposer](03-components.md#C161) | 应用把已有草稿的父 ID 传至发送记录，接收端核对目标 | [W12](06-tickets.md#W12) |
| <a id="D18"></a>D18 [J16](01-jumble.md#J16) | 时钟、解码、播放及倍速 · 本 JR3 仅控件 | L0 | L0 | [PaneAspectRatio](03-components.md#C069)、[PaneSlider](03-components.md#C035) | Runtime 比较 DOM 与画布，UI 订阅真实事件 | [W07](06-tickets.md#W07) |
| <a id="D19"></a>D19 [J16](01-jumble.md#J16) | 滚出、焦点、画中画和音频互斥 · 源 | L0 | — | [PaneList](03-components.md#C013)、[PaneWorkspace](03-components.md#C160) | 应用协调器按媒体实例移交所有权 | [W07](06-tickets.md#W07) |
| <a id="D20"></a>D20 [J17](01-jumble.md#J17) | 点赞、转发、互动及撤销 · 本 JR2 仅展示 | L2 本地喜欢，转发 L0 | — | [PaneToggle](03-components.md#C080)、[PaneMenu](03-components.md#C027) | 业务层关联原事件、撤销与服务回执 | [W13](06-tickets.md#W13) |
| <a id="D21"></a>D21 [J18](01-jumble.md#J18) | 访客拦截和身份切换 · 前 JR7 | L2 切换样本用户 | — | [PaneDialog](03-components.md#C018)、[PaneAvatar](03-components.md#C067) | 应用分身份隔离草稿、关注与互动 | [W09](06-tickets.md#W09) |
| <a id="D22"></a>D22 [J18](01-jumble.md#J18) | 签名、拒绝与只读身份 · 源 | L0 | — | [PaneAlertDialog](03-components.md#C083) | 宿主限定签名意图，拒绝后保留草稿 | [W09](06-tickets.md#W09) |
| <a id="D23"></a>D23 [J19](01-jumble.md#J19) | 资料、关注和关注包 · 前 JR8 仅作者返回 | L2 作者页和本地关注 | — | [PaneAvatar](03-components.md#C067)、[PaneAvatarGroup](03-components.md#C068) | 业务层验证资料版本、真实关系和部分导入 | [W13](06-tickets.md#W13) |
| <a id="D24"></a>D24 [J20](01-jumble.md#J20) | 多源搜索与探索 · 本 JR1 | L2 本地关键词 | L2 固定引用候选 | [PaneSearchField](03-components.md#C041)、[PaneTabs](03-components.md#C012) | 应用索引区分查询代次、来源和空结果 | [W14](06-tickets.md#W14) |
| <a id="D25"></a>D25 [J21](01-jumble.md#J21) | 通知、未读与系统跳转 · 源 | L0 | — | [PaneNotification](03-components.md#C100)、[PaneBadge](03-components.md#C003) | 应用聚合与宿主通知权限分别验证 | [W15](06-tickets.md#W15) |
| <a id="D26"></a>D26 [J22](01-jumble.md#J22) | 收藏与内容可见性 · 本 JR2 仅入口 | L2 收藏，屏蔽 L0 | — | [PaneToggle](03-components.md#C080)、[PaneAlert](03-components.md#C049) | 阅读策略先于媒体加载，收藏按身份隔离 | [W13](06-tickets.md#W13) |
| <a id="D27"></a>D27 [J23](01-jumble.md#J23) | Unicode 选择、搜索、变体 · 本 JR5 | L2 自绘八项，无完整数据 | L0 无专用选择器 | [PaneEmojiPicker](03-components.md#C128)、[PaneComposer](03-components.md#C161) | UI 扩展数据源，Runtime 分别核对字体和字素 | [W04](06-tickets.md#W04) |
| <a id="D28"></a>D28 [J23](01-jumble.md#J23) | 短码集合和行内图片 · 本 JR2 仅展示 | L0 | L0 | [PaneEmojiPicker](03-components.md#C128)、[PaneAsyncImage](03-components.md#C162) | 应用保存集合与地址，内容层提供替代文本 | [W04](06-tickets.md#W04) |
| <a id="D29"></a>D29 [J23](01-jumble.md#J23) | GIF 检索、分页、插入 · 本 JR5 入口 | L0 | — | [PaneEmojiPicker](03-components.md#C128)、[PaneAsyncImage](03-components.md#C162) | 提供方处理取消，旧页不追加到新查询 | [W04](06-tickets.md#W04) |
| <a id="D30"></a>D30 [J24](01-jumble.md#J24) | 粘贴、拖放、上传和取消 · 本 JR4 入口 | L2 文件名，上传 L0 | L2 文件名引用 | [PaneAttachment](03-components.md#C089)、[PaneProgress](03-components.md#C016) | SDK 发资源票据，上传适配器记录真实字节、错误和重试 | [W08](06-tickets.md#W08) |
| <a id="D31"></a>D31 [J25](01-jumble.md#J25) | 发布目标、签收和重启重试 · 本 JR4 仅入口 | L2 本地追加，远端 L0 | — | [PaneProgressButton](03-components.md#C087)、[PaneAlert](03-components.md#C049) | 持久队列保留每端结果，重试核对原事件 | [W12](06-tickets.md#W12) |
| <a id="D32"></a>D32 [J26](01-jumble.md#J26) | 钱包、打闪及收据 · 本 JR2 仅计数 | L0 | — | [PaneCurrencyInput](03-components.md#C124)、[PaneAlertDialog](03-components.md#C083) | 独立业务适配，仅隔离无价值测试，不能由按钮推断结算 | [W17](06-tickets.md#W17) |
| <a id="D33"></a>D33 [J27](01-jumble.md#J27) | 切换动态源、摘要与作者聚合 · 源 | L2 固定标签，摘要 L0 | — | [PaneTabs](03-components.md#C012)、[PaneAvatarGroup](03-components.md#C068) | 业务层按来源和策略建立独立游标 | [W14](06-tickets.md#W14) |
| <a id="D34"></a>D34 [J28](01-jumble.md#J28) | 翻译、链接预览、外部讨论 · 源 | L0 | — | [PaneHoverCard](03-components.md#C055)、[PaneMessage](03-components.md#C091) | 应用按来源授权、取消和缓存，失败保原文 | [W14](06-tickets.md#W14) |
| <a id="D35"></a>D35 [J29](01-jumble.md#J29) | 偏好、外观与更新 · 源 | L0 无完整设置 | L0 无产品更新 | [PaneTheme](03-components.md#C005)、[paneReduceMotion](03-components.md#C164) | 主题与系统能力分开，升级策略归应用 | [W18](06-tickets.md#W18) |
| <a id="D36"></a>D36 [J30](01-jumble.md#J30) | 投票和特殊事件 · 本 JR4 入口 | L0 | — | [PaneQuestionnaire](03-components.md#C094)、[PaneRadioGroup](03-components.md#C010) | 应用分别处理可投、过期、重复与未知事件 | [W16](06-tickets.md#W16) |

## DeepSeek Harness 与 Studio

| 行与原版 | 原版动作及证据 | Fieldnotes | Studio | KtPane 候选 | 责任与差距 | 工单 |
| --- | --- | --- | --- | --- | --- | --- |
| <a id="D37"></a>D37 [H01](02-harness.md#H01) | 启动、账户、更新检查 · 本 HR1 仅已启动 | — | L0 无对应账户流程 | [PaneScaffold](03-components.md#C022)、[PaneAlert](03-components.md#C049) | 应用分开首启、认证失效、更新与离线启动 | [W18](06-tickets.md#W18) |
| <a id="D38"></a>D38 [H02](02-harness.md#H02) | 新建工作区、选择目录和远程 · 前 HR5 仅工作区 | — | L0 无目录连接 | [PaneTree](03-components.md#C046)、[PaneMenu](03-components.md#C027) | 宿主限定工作目录，远程身份和连接另验 | [W19](06-tickets.md#W19) |
| <a id="D39"></a>D39 [H03](02-harness.md#H03) | 会话列表、新建、切换 · 本 HR1 | — | L2 样本会话 | [PaneSidebar](03-components.md#C058)、[PaneDrawer](03-components.md#C023) | UI 恢复键盘焦点，业务层按工作区分组 | [W02](06-tickets.md#W02) |
| <a id="D40"></a>D40 [H03](02-harness.md#H03) | 退出后恢复真实历史 · 本 HR1 仅历史可读 | — | L0 仅草稿真实落盘 | [PaneList](03-components.md#C013)、[PaneMessageScroller](03-components.md#C092) | 应用持久历史与连接状态分开，不能依赖 resume 重播 | [W20](06-tickets.md#W20) |
| <a id="D41"></a>D41 [H04](02-harness.md#H04) | 窗口适配、主题与键盘 · 前 HR5 | L2 侧栏与双栏 | L2 固定输入和抽屉 | [PaneWorkspace](03-components.md#C160)、[PaneDrawer](03-components.md#C023)、[paneReduceMotion](03-components.md#C164) | 布局层按高度与宽度降级，验焦点、快捷键、动效 | [W02](06-tickets.md#W02) |
| <a id="D42"></a>D42 [H05](02-harness.md#H05) | 空白到第一轮、编辑草稿 · 前 HR5–6 | L3 本地草稿 | L3 文本重启恢复 | [PaneComposer](03-components.md#C161)、[PaneAutoTextArea](03-components.md#C098) | UI 保留选区、附件、组合和变更版本 | [W03](06-tickets.md#W03) |
| <a id="D43"></a>D43 [H05](02-harness.md#H05) | 提交与拒收恢复 · 前 HR6 仅成功 | L2 本地发送 | L2 调用后即清空 | [PaneComposer](03-components.md#C161)、[PaneProgressButton](03-components.md#C087) | 应用取得受理回执再清对应版本，重试不重复入队 | [W20](06-tickets.md#W20) |
| <a id="D44"></a>D44 [H06](02-harness.md#H06) | 斜杠、技能、文件和会话 · 前 HR5、本 HR8 | L2 同名提及 | L2 候选和插入路径 | [PaneComposer](03-components.md#C161)、[PaneCommand](03-components.md#C028) | 候选按来源分键，执行层核验目录、指令和引用解析 | [W20](06-tickets.md#W20) |
| <a id="D45"></a>D45 [H07](02-harness.md#H07) | 文件、粘贴与拖放 · 本 HR8 仅入口 | L2 样本附件 | L2 仅路径引用 | [PaneAttachment](03-components.md#C089)、[PaneProgress](03-components.md#C016) | SDK 验证大小、权限和正文顺序，适配器传输真实内容 | [W08](06-tickets.md#W08) |
| <a id="D46"></a>D46 [H08](02-harness.md#H08) | 模型、推理与预设 · 本 HR8 仅菜单 | — | L2 菜单选择 | [PaneModelPicker](03-components.md#C129)、[PaneMenu](03-components.md#C027) | 读取真实可选项，回读当轮生效值和不可用原因 | [W20](06-tickets.md#W20) |
| <a id="D47"></a>D47 [H09](02-harness.md#H09) | 访问模式与工作区隔离 · 前 HR5、本 HR8 | — | L2 只改本地菜单 | [PaneMenu](03-components.md#C027)、[PaneAlertDialog](03-components.md#C083) | 宿主读取有效策略，菜单与单次决策分离 | [W19](06-tickets.md#W19) |
| <a id="D48"></a>D48 [H10](02-harness.md#H10) | 长回答、阅读、回底 · 前 HR6 | L2 新帖缓冲 | L2 样本文本分批追加 | [PaneMessageScroller](03-components.md#C092)、[PaneList](03-components.md#C013) | UI 区分追随意图、选择中、历史阅读和未读 | [W02](06-tickets.md#W02) |
| <a id="D49"></a>D49 [H10](02-harness.md#H10) | 实时增量、排队、停止和重试 · 前 HR6 局部 | — | L2 本地回放 | [PaneMessageScroller](03-components.md#C092)、[PaneSpinner](03-components.md#C052) | 适配器区分请求超时、停止订阅和真实执行终止 | [W20](06-tickets.md#W20) |
| <a id="D50"></a>D50 [H11](02-harness.md#H11) | Markdown、代码、图片与选区 · 前 HR6 仅长正文 | L1 正则片段 | L1 固定文本和代码 | [PaneCodeBlock](03-components.md#C071)、[PaneMessage](03-components.md#C091)、[PaneAsyncImage](03-components.md#C162) | 内容层保证流尾未闭合、跨段复制和整篇一致 | [W05](06-tickets.md#W05) |
| <a id="D51"></a>D51 [H12](02-harness.md#H12) | 摘要、步骤、工具详情 · 前 HR6、本 HR4 | — | L2 固定结构和参数 | [PaneTrace](03-components.md#C095)、[PaneCollapsible](03-components.md#C056) | UI 按调用键建树，未知工具也可查看安全字段 | [W21](06-tickets.md#W21) |
| <a id="D52"></a>D52 [H12](02-harness.md#H12) | 并发工具结果及重试 · 源 | — | L0 未接执行器 | [PaneTrace](03-components.md#C095)、[PaneInspector](03-components.md#C060) | 适配器追踪尝试、子调用、退出码和迟到结果 | [W21](06-tickets.md#W21) |
| <a id="D53"></a>D53 [H13](02-harness.md#H13) | 审批、拒绝、取消 · 前 HR7 未触发 | — | L2 本地计数 | [PaneAlertDialog](03-components.md#C083)、[PaneQuestionnaire](03-components.md#C094) | SDK 按请求关联，宿主回执和动作日志独立验证 | [W22](06-tickets.md#W22) |
| <a id="D54"></a>D54 [H13](02-harness.md#H13) | 结构化提问与失效 · 源 | — | L0 | [PaneQuestionnaire](03-components.md#C094)、[PaneFormField](03-components.md#C029) | 保留问题 ID 和答案，关闭与停止不能批准工具 | [W22](06-tickets.md#W22) |
| <a id="D55"></a>D55 [H14](02-harness.md#H14) | 轨迹定位、检查器、返回 · 本 HR4、前 HR6 | — | L2 耗时条和固定详情 | [PaneTrace](03-components.md#C095)、[PaneInspector](03-components.md#C060)、[PaneTabs](03-components.md#C012) | 按调用定位，检查器复用同一事实记录 | [W23](06-tickets.md#W23) |
| <a id="D56"></a>D56 [H14](02-harness.md#H14) | 缩放、搜索与时标 · 本 HR4 仅开关 | — | L0 | [PaneCanvas](03-components.md#C117)、[PaneSearchField](03-components.md#C041) | UI 对照比例尺、折叠、焦点与筛选命中 | [W23](06-tickets.md#W23) |
| <a id="D57"></a>D57 [H15](02-harness.md#H15) | 用量、缓存比例、成本 · 本 HR2–3、HR9 | — | L1 样本与未知 | [PaneUsage](03-components.md#C130)、[PaneStat](03-components.md#C074) | 适配器保留精度、来源与缺失值，禁止反推真实账单 | [W24](06-tickets.md#W24) |
| <a id="D58"></a>D58 [H15](02-harness.md#H15) | 上下文占用和压缩 · 本 HR3 仅占用 | — | L0 | [PaneUsage](03-components.md#C130)、[PaneProgress](03-components.md#C016) | 业务层单独处理容量、近似分项与压缩边界 | [W24](06-tickets.md#W24) |
| <a id="D59"></a>D59 [H16](02-harness.md#H16) | 文件树、差异与产物 · 源 | — | L0 | [PaneTree](03-components.md#C046)、[PaneCodeBlock](03-components.md#C071)、[PaneDocumentTabs](03-components.md#C061) | 宿主读取授权版本，差异视图可核行号、冲突和截断 | [W25](06-tickets.md#W25) |
| <a id="D60"></a>D60 [H17](02-harness.md#H17) | 终端、浏览器与文档预览 · 源 | — | L0 只有固定日志 | [PaneInspector](03-components.md#C060)、[PaneDocumentTabs](03-components.md#C061) | 区分只读预览和可执行会话，限定资源与生命周期 | [W25](06-tickets.md#W25) |
| <a id="D61"></a>D61 [H18](02-harness.md#H18) | 目标、计划、Todo 和工作流 · 本 HR8 仅菜单 | — | L0 只有命令名 | [PaneSteps](03-components.md#C076)、[PaneCheckbox](03-components.md#C008) | 任务层建立运行状态，重开后核对步骤与产物 | [W26](06-tickets.md#W26) |
| <a id="D62"></a>D62 [H19](02-harness.md#H19) | 子代理与团队 · 本 HR8 仅开关 | — | L0 子行无真实子会话 | [PaneTrace](03-components.md#C095)、[PaneAvatarGroup](03-components.md#C068) | 适配器按父子会话和提供方映射，不推断远端结束 | [W26](06-tickets.md#W26) |
| <a id="D63"></a>D63 [H20](02-harness.md#H20) | 后台任务与调度 · 本 HR1 仅入口 | — | L0 | [PaneDateTimePicker](03-components.md#C131)、[PaneStatusBar](03-components.md#C102) | 应用持久化调度，核对重复触发和取消 | [W26](06-tickets.md#W26) |
| <a id="D64"></a>D64 [H21](02-harness.md#H21) | 插件、市场与 MCP · 本 HR1 仅入口 | — | L0 | [PaneMenu](03-components.md#C027)、[PaneAlert](03-components.md#C049) | 按能力注册视图、权限、错误和卸载清理 | [W27](06-tickets.md#W27) |
| <a id="D65"></a>D65 [H22](02-harness.md#H22) | 设置、反馈和隐私 · 本 HR8 仅反馈入口 | — | L0 | [PaneForm](03-components.md#C099)、[PaneFeedback](03-components.md#C113) | 应用区分本机与工作区设置，外发前核对数据范围 | [W18](06-tickets.md#W18) |
| <a id="D66"></a>D66 [H23](02-harness.md#H23) | SDK 连接、恢复、重连 · 本 HR1 仅历史 | — | L2 IPC 回放序号 | [PaneStatusBar](03-components.md#C102)、[PaneAlert](03-components.md#C049) | 宿主校验版本、游标、代次、历史来源与重连清理 | [W19](06-tickets.md#W19) |
| <a id="D67"></a>D67 [H24](02-harness.md#H24) | 实验扩展和平台差异 · 源 | — | 待证 | [PaneAlert](03-components.md#C049)、[paneReduceMotion](03-components.md#C164) | 区分编译、注册、启用、实际可操作四步 | [W27](06-tickets.md#W27) |
