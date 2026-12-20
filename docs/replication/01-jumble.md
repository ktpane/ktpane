# 01　Jumble 桌面端研究与 Fieldnotes 复核

[运行记录](observations.md#j-run) · [45 个路由声明](01-jumble-routes.md) · [814 个 TypeScript 文件](01-jumble-source.tsv) · [KtPane 全库审查](03-ktpane.md)

如果下一轮只允许用一条操作验证复刻深度，建议让身份甲在一条二级评论下提及两个同名用户中的第二位，插入自定义表情并附上视频。模拟一次发布失败，重启后重试，再由身份乙独立接收、播放和点击提及。比较原事件、直接父评论、目标用户、表情资源和视频地址。Fieldnotes 目前能展示回复框、保存草稿、绘制媒体占位。[发送](../../examples/workbench/src/FeedEditor.kt#L143)只构造含正文、文件名和讨论根 ID 的本地记录，提及 ID 和直接父评论在这一步丢失。仅修视觉无法让这条任务通过。

## 范围与证据

- 2026-12-20 对照 [26.11.2 发布记录](https://github.com/CodyTseng/jumble/releases/tag/v26.11.2)对应的 [55c7d267](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1) 与 macOS ARM64 桌面客户端。文件链接固定到提交。未做二进制可复现构建核对。Fieldnotes 取 KtPane 的 1.2.0-alpha.1 当前工作树，界面名称为「暮光」。
- **源码**说明版本内实现的分支与意图。**前轮**来自同版本隔离身份和访客的桌面走查。**本轮**只列本次实机看到的行为。本轮 AX 指 macOS 辅助功能树，部分窗口画面与 AX 不同步，不能以此评价像素、动效或声音。**未测**保留具体复测条件。引用原版规格文件只表示读过断言，未执行其测试套件。文中的反例均为拟验收，涉及写入的动作限定在后续隔离服务和测试身份上。
- 功能编号延续早期工作表 J01～J17 的主要主题，下文按实际实现重新界定，另增 J18～J30。这些编号独立于 1.2.0-alpha.1 的 01～17 工作项与 A01～A17 用例。J08 保留版本争议。场景和页面为多对多，门槛中的新设计按建议处理。此次逐项核查以桌面路由、作用域和状态为边界。第三方服务内部实现、移动原生集成和原作者的全量自动化测试执行不在本次记录中。

## 源码盘点

| 统计对象 | 数量 | 口径 |
|---|---:|---|
| 提交内文件 | 997 | 压缩包解包后普通文件 |
| 主页面 / 次级模式 | 11 / 34 | [主页面](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/routes/primary.tsx#L16) 和 [次级路由](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/routes/secondary.tsx#L42)。次级映射到 32 个页面组件，另有错误回退页 |
| 应用源码 | 798 | `src` 下 .ts 和 .tsx，含 112 个 .spec.ts |
| 组件 | 378 | `src/components` 排除规格后的 TS 文件，按一级条目归并为 165 组，含 ui 目录及独立文件 |
| 数据与交互 | 42 / 34 / 31 / 82 | services、providers、hooks、lib 的非规格 TS 文件数 |
| 桌面宿主 | 16 | electron 的主进程、预加载与共享 TS 文件 |

[源码清单](01-jumble-source.tsv)可按 J 编号、区段、种类或路径筛选。每个文件按目录和职责给出一个主要检索入口，共享模块和通用控件另列。导入统计扫描静态 from、import 和字面量 import() 中的相对路径及 `@/`，将 .js 引用与同名 TS 源关联后按目标文件去重。省略动态拼接、其他别名、包外调用与非 TS 资源。导入者举例包括测试。计数为 0 不能据此删文件。规格文件也保留在清单中，便于从错误案例倒查实现。

### 三个运行边界

1. **宿主与网络。** [Electron 启动](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/electron/main/index.ts#L191)准备页面协议、IPC、窗口和媒体服务。[Preload](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/electron/preload/index.ts#L1)把宿主接口交给渲染端，[RelayManager](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/electron/main/relay-manager.ts#L38)在主进程持有连接池。[客户端](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/client.service.ts#L438)处理订阅、分页、缓存和发布。KtPane 可以提供可取消的请求与事件传输，应用负责中继选择和事件归并。
2. **身份与业务。** [App](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/App.tsx#L42)在页面之上组织偏好、内容策略、身份、草稿、钱包、关注、屏蔽、收藏、表情、时间线与上传服务。[账号切换](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/NostrProvider/index.tsx#L556)处理异步登录代次。切换身份影响多个订阅和数据集合。测试切身份时同时观察旧请求、未读、点赞、上传与草稿。
3. **页面与浮层。** [PageManager](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/PageManager.tsx#L334)保持主页面实例，次级页按历史索引叠放，另有跨页编辑器、后台音频和草稿宿主。[窗口级挂载点](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/App.tsx#L64)还包含通知授权、表情详情、签名提示、对话框和轻提示。键盘操作需先判断输入法和最顶层浮层，再处理导航。

### 依赖如何影响框架设计

[直接依赖](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/package.json#L1)显示 UI 由 React、Radix、Tailwind 与 Jotai 等协作，页面路径使用 path-to-regexp。编辑器组合 Tiptap、ProseMirror、Mention、Emoji 和历史记录，长文另用 React Markdown 与 remark-gfm。表情数据来自 Emojibase，搜索使用 FlexSearch。图片预览涉及 BlurHash、ThumbHash、Embla 和 Lightbox。Nostr 事件与媒体上传使用 nostr-tools 和 Blossom SDK，钱包有独立连接库。

建议先规定 KtPane 可替换的接口，包括带 ID 的行内节点、媒体加载任务、可观测播放器、按身份分区的存储和订阅。临时弹层的焦点、选区、滚动和图标语义归公共 UI。事件种类、签名、发布策略、私信及资金操作留在应用适配层。依赖清单用于界定行为，尚未做 Kotlin 库选型。

### 七类必须保留下来的身份与状态

| 原版模型 | 需要往返保留的字段 | 最早可能出错的地方 |
|---|---|---|
| [账号与签名类型](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/index.d.ts#L110) | 账号指针包含公钥和签名类型。可选项包括只读、扩展、本地与远端方式，具体可用性取决于平台 | 相同昵称或公钥有多个登录入口时，签名能力不能靠显示名决定 |
| [请求和中继清单](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/index.d.ts#L12) | 来源 URL 集合、过滤条件、读写范围、各来源分页位置 | 只保存最后一条时间会跳过同秒事件，混用读写集合可能使发布目标错误 |
| [表情及表情包](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/index.d.ts#L188) | 普通字素序列，或短码、URL 和可选集合地址。包另有作者、ID 和标题 | 用户同名、表情短码同名和资源同名是三种不同的冲突 |
| [短帖草稿](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/post-draft.ts#L13) | 账号、文档树、文本、提及、父对象、媒体信息、表情、投票和发布约束 | 从预览的纯文本还原编辑器会丢节点与目标，复查发送前的实际结构 |
| [待发与失败](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/post-draft.ts#L37) | 同一份已签事件、确定的中继目标、失败时间和原因 | 重试时重新构造正文可能改变事件 ID，造成重复内容 |
| [长文](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/long-form-draft.ts#L3) | 文章标识、原版本、首次发布时间、源内容、发布目标与当前修改 | 仅以标题判断同一篇会错误合并两篇稿件 |
| [私信](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/index.d.ts#L278) | 会话键、未读、消息 ID、回复对象、验证状态和发送状态 | 缺验证结果、验证失败和验证成功需要分别呈现。发送状态缺省还可能是收件，不能直接推断对方已读 |

### 动效和操作时机

前轮看到了回复层、二次确认的遮罩与分层退场。没有足够连续画面证明整页转场时长。下面是源码给出的可复测条件，均未量测帧耗时。

- [浮层](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ui/modal.tsx#L106)按方位选效果。居中淡变并缩放至 95%，底部滑动，侧边考虑左右书写方向。打开途中按 Esc，再快速重开，检查遮罩、滚动锁和焦点是否与最上层一致。
- [互动表情条](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/StuffStats/Likes.tsx#L80)约 800 ms 进入长按完成态，释放才提交，移出可撤销。[填充动画](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/StuffStats/Likes.tsx#L159)声明 1000 ms。两个时间不一致，应分别在 750、900、1100 ms 释放，按事件数检查。若跟随视觉进度判断能否提交，会留下误触窗口。
- [肤色选择](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/SkinTonePicker.tsx#L50)在 200 ms 内改变间距、宽度和透明度，收起后隐藏选项须退出 Tab 顺序。[倍速控制](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/VideoPlayer/index.tsx#L48)在播放且菜单关闭时约 2500 ms 后隐藏，另有键盘焦点样式。用键盘重新唤出并收起，核对焦点与播放是否连续。

## 导航、信息流与正文

<a id="J01"></a>
### J01　主次页面与返回栈

[历史与弹层](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/PageManager.tsx#L153)先处理尚未退出的浮层。[入栈](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/PageManager.tsx#L507)默认最多保留五个次级页的组件实例，较早项保留路由元数据，回退时可重建。前轮只滚动右栏，打开作者再返回，同一个头像中心约 y=330，左侧未动。另一组对照记录在[上一版验收表](../alpha-1.2.md)中，使用不同内容和坐标。

[暮光](../../examples/workbench/src/FeedState.kt#L118)维护当前帖子和作者两个槽。反例用 A → 引用 B → 作者 → B → A，再超过五层返回。逐层核对 ID、焦点及主列表首个完整可见项，分别记录缓存命中与重建。

<a id="J02"></a>
### J02　未测 · 时间线分页、重复与迟到事件

[时间线](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteList/index.tsx#L174)合并本地和实时事件，过滤置顶、已删除及被屏蔽项，对转发目标归并转发人。[分流与安全显示范围](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/event-feed.ts#L99)比较动态展示时间和头部时间，另保留中继分页游标。更新一篇旧文章可以改变版本而不把它变成一篇新文章。

[样例队列](../../examples/workbench/src/FeedState.kt#L138)按整数 ID 去重并排序。复测时让两台本地中继返回同一条内容、一个新修订、两个独立转发和一条迟到旧帖。核列表键、转发人、排序、下一页和提示数，不能只比较总数。

<a id="J03"></a>
### J03　未测 · 新帖提示

[提示](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NewNotesButton/index.tsx#L24)取前三位不同作者，数字按过滤后的事件数显示，超过 99 显示 `99+`。小屏位置避让后台音频。[合并](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteList/index.tsx#L565)清空缓冲后滚向顶部。

[暮光](../../examples/workbench/src/Feed.kt#L287)顶部显示实际数量并提供返回阅读位置，后一项属于样例增强。以 2 人 12 条、4 人 100 条以及全部被屏蔽的三批事件核头像去重、显示上限、可访问名称和点头像是否只执行合并。

<a id="J04"></a>
### J04　正文、实体、引用和链接

[正文解析器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/content-parser.ts#L229)在未识别文本片段上继续匹配，合并相邻图片并处理多余换行。[渲染入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Content/index.tsx#L82)将引用、提及、外链与媒体分成可分别交互的节点。前轮打开含引用的正文，右栏先有原帖和占位，统计与回应陆续填充。

[暮光正文](../../examples/workbench/src/Feed.kt#L414)对正则命中的文本着色，引用另靠字段传入。将提及、中文标点、同一链接两次、失效引用和长 URL 混排。核真实目标、复制内容、点击不穿透、引用失败后其余正文可读。可参考 [只读内容规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Content/ReadOnly.spec.ts#L1)。

<a id="J05"></a>
### J05　图片和异步占位

[图片](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Image/index.tsx#L96)用已知尺寸预留占位，加载完成切换图像，失败走错误反馈。[规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Image/index.spec.ts#L34)特意检查图像先于效果钩子完成及换源时旧定时器迟到。前轮头像、媒体先出现占位，观察到一个媒体矩形约 774 × 435，切双栏后约 366 × 206。这个样本只能说明尺寸变化。

[暮光](../../examples/workbench/src/FeedArt.kt#L101)定时生成 Canvas 山景。应使用真实图片，横、竖、未知比例各一组。让 A 的迟到回执追上复用为 B 的行，逐帧核资源身份。[原测试](../../tests/workbench-feed.mjs#L124)需另计进入高度断言的卡片数，零个有效样本应报未测。

<a id="J06"></a>
### J06　未测 · 图库和大图

[图集](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ImageGallery/index.tsx#L43)维护选中位置和候选源。[大图](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Lightbox/index.tsx#L93)按资源保存实测尺寸。[滚动锁规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Lightbox/scroll-lock.spec.ts#L1)覆盖对话框叠加时的间距与滚动锁。

[样例大图](../../examples/workbench/src/FeedEditor.kt#L211)使用单张插画弹窗。验收从嵌套回复的第三张图进入，缩放、切换、收窄、Esc。验证只关大图、外层仍锁滚动、选图与焦点准确恢复。

## 编辑、讨论与长文

<a id="J07"></a>
### J07　中文输入、提及和预览

[编辑器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/index.tsx#L109)注册撤销、硬换行、组词保护、提及、表情与粘贴拖入。[组词保护](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/PreserveComposition.ts#L8)过滤组词期间没有文档和选择变化的空交易，防止重绘覆盖删除中的拼音。前轮回复层约 672 × 670 px，三行文字中的提及出现头像候选，选中显示短名，预览保留提及与标签强调。未验证系统输入法候选窗边缘定位。

**本轮 AX**　空白新笔记提供「编辑 / 预览」、受保护、最佳中继器与工具栏。空时提及和发布禁用。插入两次组合表情后发布按钮启用，切换预览内容一致。输入法与提及身份仍需单测。

[按钮是否启用](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostContent.tsx#L176)同时看身份、正文或摘录、上传是否全部结束、投票是否至少有两个非空选项，以及受保护事件是否有额外中继。[退出提示](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostContent.tsx#L301)另按正文、设置、提及和目标变化判断。正文在启用条件按真值判断，脏内容判断会去空白。[提交时](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostContent.tsx#L343-L357)还要检查目标账号及签名器。特别留意只输入空格、删光旧稿、只修改发布目标和只切换选区。按钮状态、脏标记和落盘内容需要分别验证，不能共用一个「有文字」条件。

[暮光输入](../../examples/workbench/src/FeedEditor.kt#L267)已复用 PaneComposer。用同名不同 ID 的人、句中选区、拼音退格与换行、预览后撤销检验原文及 ID，再到另一客户端实际点开提及。参考 [拼音回归](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/PreserveComposition.spec.ts#L54)。

<a id="J08"></a>
### J08　机器人命令的版本核对

早期开发分支需求写有「提及机器人后用斜杠选命令」。核对当前提交 [扩展注册](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/index.tsx#L109)及 src 内 bot、botCommand、slashCommand 等标识，未定位对应提供者或命令列表。候选接口里的 command 回调只表明可接受选中项。

保留为版本待证项，暂不列作原版已支持能力。若后续证实需专门身份或来自其他分支，先记版本、身份、原始候选来源，再核编码与反向编辑。Studio 的斜杠菜单与此需求分开。

<a id="J09"></a>
### J09　讨论串与父子关系

[讨论服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/thread.service.ts#L44)分开缓存拓扑与事件正文，按根共享订阅。[回复构造](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.ts#L316)区分短帖和评论分支，根、直接父项、提及分别生成。前轮右栏互动数字和表情到达后，回复标签下移约 95 px。可读区域上沿发生变化，应同步更新阅读位置的量尺。

**本轮 AX**　发现页动态带有回复、打闪、转发、互动和引用计数。是否能可靠还原深层回复关系仍未测。

[暮光](../../examples/workbench/src/FeedState.kt#L164)按根产生 54 条回复，发送后只留根 ID。将 A→B→C 的 C 先送达，再补 A 和 B，另把一个可寻址内容通过两种 ID 引入，核祖先、父项、后代数及重复订阅释放。对应 [线程规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/thread.service.spec.ts#L52) 与 [回复规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.spec.ts#L44)。

<a id="J10"></a>
### J10　长文阅读与编辑

[内容分发](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/index.tsx#L76)区分长文预览与全文。[编辑路由](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/ArticleEditorPage/index.tsx#L13)固定进入时的版本，检查作者和事件类型。[编辑器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/primary/LongFormEditorPage/index.tsx#L1)另有 Markdown 文本、提及、预览滚动、发布设置和文章草稿。

**本轮 AX**　存在长文入口。尚未创建、打开或修改长文。

暮光没有对应页面。让原作者与旁观者分别打开编辑入口，在原稿外部被更新时恢复草稿，核首次发布时间、地址、代码块位置和文章版本。[发布规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.spec.ts#L321)与 [链接规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/markdown.spec.ts#L6)应纳入兼容用例。

## 连接、消息与媒体

<a id="J11"></a>
### J11　未测 · 中继配置、观测和会员

[中继设置](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/RelaySettingsPage/index.tsx#L12)区分收藏、读写信箱和连接质量。社区模式会改变可见入口。[观测规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/relay-observation.service.spec.ts#L24)覆盖边加载边展示、持久化失败保留增量和配置项保护。[会员规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/relay-membership.service.spec.ts#L44)要求空查询可以重试，等价地址不丢已加入状态。

[会员服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/relay-membership.service.ts#L39)以规范化地址查询成员，查不到本用户会清除缓存以便再次查询。失败与实际无会员都可能给出 false，验收时还需服务日志。暮光没有中继页面。用两个地址拼写指向同一服务，分别制造关闭、零事件成功、拒绝和超时，核表格、单项活动页及重启后计数。加入和退出需在隔离环境验证。

<a id="J12"></a>
### J12　未测 · 订阅与断线恢复

[生命周期](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/relay-pool-lifecycle.ts#L20)在恢复网络时先更新在线状态再检查连接，另处理页面可见和唤醒。[订阅规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/relay-subscription.spec.ts#L1)分开首条数据、初始批结束信号 EOSE、连接等待、超时和主动取消。[客户端订阅](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/client.service.ts#L535)把请求交给连接池。

KtPane 的[顺序恢复](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Streams.kt#L26)接收有序号的数据，Nostr 时间线有多个中继、重复事件和迟到事件。建议按订阅代次、多源事件键和重取范围处理，不能把事件时间当严格连续序号。断网、切换订阅、恢复旧连接，核旧代次无增量，空 EOSE 与未返回区分显示。

<a id="J13"></a>
### J13　未测 · 私信及跨设备状态

[私信入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/primary/DmPage/index.tsx#L45)先判登录、本地设备和远端支持。[私信服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/dm.service.ts#L222)按消息 ID 重试，持久化发送状态并处理多种投递结果。[引用规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/dm.service.spec.ts#L1)要求图片晚到可补齐，老查询不可覆盖新结果或串到其他会话。[顺序规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/__tests__/dm-message-order.spec.ts#L1)另测同秒突发。

无本地配置时，未登录、等待、缺私信中继、需要设备同步、需发布密钥与已就绪有不同的界面。[检查失败](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/primary/DmPage/index.tsx#L77)与确实未配置中继都可能显示配置入口。本地配置存在时也可能先进入就绪，异步核对后转为待同步。暮光没有私信页面。后续仅在专用两端进行，出现设备同步或发布设置请求时单列。核同秒三条消息、引用媒体迟到、切换会话、发送失败重试、未读和本地历史隔离。测试日志使用临时别名，不记录正文或凭据。

<a id="J14"></a>
### J14　侧栏折叠、顶部和窗口变化

[导航](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Sidebar/index.tsx#L34)在小屏退场，宽屏侧栏可独立滚动，折叠与内容列数是两个偏好。[尺寸分类](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/responsive-screen.ts#L29)对桌面使用小屏 ≤768、宽屏 ≥1280 的逻辑宽度，处理页面缩放与全屏冻结。[双栏网格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/PageManager.tsx#L370)在普通主题下有列间距、右留白和上下内距，纯黑分支不同。前轮截图约 1024 × 820 px， 收起前约 208 + 400 + 8 + 400 + 8，收起后约 64 + 472 + 8 + 472 + 8。拉宽再还原曾因吸顶栏新增一行出现约 25 px 偏移，需记录此偏差。

[暮光](../../examples/workbench/src/Feed.kt#L104)采用 420、680 和 920 dp，双栏默认选中第二帖。原版允许右侧为空。要分别验证 767/768/769、1279/1280/1281 的原版行为与 KtPane 自有断点，独立记录偏好、实际列数、标题栏高度、未读标记和返回后的偏移。

<a id="J15"></a>
### J15　回复草稿与退出顺序

[编辑器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/index.tsx#L75)共享退出判断。[草稿服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/post-draft.service.ts#L124)按身份、目标和类型查找可编辑草稿，排除高亮摘录。[草稿数据](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/types/post-draft.ts#L4)区分可编辑原文、已签待投递和失败。前轮 15 行编辑器内可单独滚动，表情层、编辑器和保存确认逐层退出。保存后从草稿箱恢复引用、正文和提及，未改动再退无需确认。未验证原版进程重启时精确选区。

**本轮 AX**　新建笔记中草稿入口显示 1。本轮新输入触发退出提示，可读到继续编辑、丢弃、保存。没有用这条记录验证本轮重启恢复。

[暮光草稿](../../examples/workbench/src/FeedEditor.kt#L26)保留直接父 ID、根关系、正文、引用和选区。[草稿键](../../examples/workbench/src/FeedEditor.kt#L86)取直接父 ID。丢失发生在[发送后构造记录](../../examples/workbench/src/FeedEditor.kt#L143-L149)时。增加两个同名用户、同主题不同父评论和失败队列。存储失败后应继续编辑，迟到的成功只清除对应版本，重启后逐字段核对。另测上传中和组词中的关闭，避免误发或直接丢弃。

<a id="J16"></a>
### J16　视频、音频与播放权

[播放器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/VideoPlayer/index.tsx#L147)使用原生 video 控件及自定倍速菜单。播放、暂停、结束和速率变化接收媒体事件，元数据补齐固有尺寸。[可见区域](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/VideoPlayer/index.tsx#L81)使用阈值 1 的观察器，实际分支还判断是否相交、自动播放策略、是否预览，等待 200 ms 后复核可见。离开时取消等待并通知暂停。不能推断「只露出部分一定停播」。

**本轮 AX**　搜索的发现区域有视频节点，可读到音量 0、取消静音、全屏、进度和 0.25× 至 2× 共八档倍速，1× 选中。仅凭这些控件仍不能确认实际解码、输出或滚出后停止。

[播放管理](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-manager.service.ts#L30)维护当前媒体、待播放请求和排队的自动播放。画中画和后台音频有例外。[媒体规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/__tests__/media-manager.service.spec.ts#L1)覆盖旧播放失败迟到、元素被移除、手动播放重复派发。暮光暂无可解码的视频或音频。将播放器渲染、媒体控制与信息流可见性分开验证。

| 原版可追溯机制 | KtPane 待验操作 | 可以推翻通过判定的证据 |
|---|---|---|
| 实际媒体事件及原生控制条 | 本机已知时长含声音短片，验证封面、首帧、暂停、跳转、倍速和结束 | 只有时间文本变化、帧完全不变，或暂停后仍有输出 |
| 可见性与播放权 | 快速滚过 A，停在 B，A 的请求最后返回。分别在自动播放开关两种条件下测试 | 过期资源出声，B 被 A 的迟到错误停止 |
| 背景播放与全屏 | 进入画中画或后台音频后滚动，再退出并还原尺寸 | 两路意外混音、切回后画面覆盖弹窗、失去滚动锚点 |
| 慢源与失败 | 停止本地媒体服务，恢复后重试，另用不支持的格式 | 静默黑屏、无限重试、旧错误覆盖新视频 |
| 资源释放 | 连续滚动多个媒体卡，收起详情再打开 | 旧实例仍播放，解码器、监听器或内存随轮次持续增长 |

<a id="J17"></a>
### J17　反应、转发和操作菜单

[反应](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/StuffStats/LikeButton.tsx#L83)检查身份、选择普通或自定义表情并向服务发布。[统计](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/stuff-stats.service.ts#L20)分开记录反应事件 ID、转发人和打闪数据。[菜单](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteOptions/useMenuActions.tsx#L67)按作者与当前状态组合置顶、书签、屏蔽、报告和查看原事件等操作。

**本轮 AX**　能读到反应、引用和转发计数，以及行内自定义图片表情。未执行互动或检查回执。

[暮光赞数](../../examples/workbench/src/Feed.kt#L514)按帖子 ID 取模后加本机标记。测试短按与长按只能触发一次，换身份后旧反应不得沿用，两个中继重复投递不重复计数。核对另一端回读、取消互动及原事件归属。[原版规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/StuffStats/LikeButton.spec.ts#L345)覆盖同一时间的反应、图片失败和换号。

## 身份、发现与通知

<a id="J18"></a>
### J18　登录、身份和签名

[身份提供者](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/NostrProvider/index.tsx#L49)分离登录、账号列表、各类签名适配和账号级数据。[编辑器发布身份](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostContent.tsx#L92)允许全局账号与本次发布身份不同。前轮访客点回复先见添加账号，隔离身份首次进入关注列表为空，有探索及搜索入口。

[暮光换号](../../examples/workbench/src/Feed.kt#L171)只切换两个样本并同步草稿，[点赞、关注与收藏](../../examples/workbench/src/FeedState.kt#L84)仍共用集合。[私信的独立生命周期](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/dm.service.ts#L86)还会在切换账号时重置状态，再开实时订阅和历史回填。复测登录取消、只读身份、全局切换时的临时发帖身份和旧回执迟到。按账号核对所有集合，不触碰个人身份。

<a id="J19"></a>
### J19　个人资料、关注与关注包

[本人主页](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/primary/ProfilePage/index.tsx#L10)绑定当前账号，[用户详情](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/ProfilePage/index.tsx#L1)使用路由指定的对象。[关注包](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/FollowPackPage/index.tsx#L16)有加载骨架、缺失分支及成员和动态两种视图。前轮从评论点击头像可进入作者页并后退，未编辑资料或发送关注。

暮光作者是本地样本。用同名不同身份、无头像、已关注和已屏蔽组合测试。返回原评论时核目标 ID 及焦点，换号后关注与分享对象不得随原会话泄漏。

<a id="J20"></a>
### J20　搜索与探索

[主搜索](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/primary/SearchPage/index.tsx#L29)分发现、中继探索、中继评价和关注用户的收藏，各有上下文。搜索词与历史分开保存。[桌面入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/PageManager.tsx#L93)支持 Ctrl 或 Cmd 加 K。前轮临时身份从搜索的发现页读到了真实图文，与空关注流并存。

**本轮 AX**　在搜索的发现区域读到带视频的动态。未测多源关键字检索。

[暮光](../../examples/workbench/src/Feed.kt#L40)只是本地字符串过滤。按用户、标签、动态 ID 和中继地址验证目的地。输入 A 后改 B，故意让 A 晚返回，核结果、历史与返回位置。区分未请求、无匹配、部分中继失败与全部不可用。

<a id="J21"></a>
### J21　未测 · 通知中心与系统通知

[通知服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/notification.service.ts#L14)管理分页、订阅和加载状态。[未读提供者](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/NotificationProvider.tsx#L224)在进入时更新已见边界，将过滤后的新通知与私信未读合并处理。[设置](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/NotificationSettingsPage/index.tsx#L16)区分同步、系统通知、普通和私信开关。

暮光无对应入口。用本地服务生成两条同类通知、一个重复和一条私信。核未读、已见、逐条已读、系统权限拒绝后站内提示，以及点击通知后落到正确身份和事件。系统权限变更另行确认。

<a id="J22"></a>
### J22　收藏、屏蔽与媒体策略

**本轮 AX**　详情存在「临时显示此笔记」入口，未激活。未实测收藏同步、屏蔽写入或敏感媒体解锁。

[收藏](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/BookmarksProvider.tsx#L28)区分事件 ID 和可替换地址，去重后发布更新。[内容策略](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/ContentPolicyProvider.tsx#L6)管理自动加载、头像、自动播放、循环和敏感内容显示。[正文入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/index.tsx#L56)对被屏蔽作者和敏感内容保留不同的局部展开状态。

[信誉数据](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/fayan.service.ts#L13)分批请求用户分位值，返回类型允许空值。服务不可用时应单测未知与零分是否被混同。暮光仅内存收藏。让同一篇文章出两个版本，核收藏指向最新可读对象。禁用自动加载时在本机记录媒体请求数，展开一张后检查其他卡片不被连带解锁。用户切换和重启后再次核对。

## 表情、附件与发布

<a id="J23"></a>
### J23　Emoji、自定义表情与 GIF

前轮点击表情后浮层有 Emoji 和 GIF 两页，按 Esc 先关面板并归还焦点。前轮记录只覆盖入口和退出层级。

**本轮 AX**　可读到九个分类、搜索框与 Emoji、GIF 两页。在空白笔记用 woman technologist 找到并两次选择同一项，正文依次从空变为 👩‍💻、👩‍💻👩‍💻，预览读回两个，发布按钮启用。未对外发布。此证据可验证插入数量与组合序列，无法核实字形是否完整、是否分段绘制或光标移动步长。

| 处理环节 | 原版依据 | 建议验收 |
|---|---|---|
| 数据和字形 | [原生数据](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/native-emoji-data.ts#L83)懒加载英文 Emojibase compact，归到九类并建搜索索引。肤色控件有默认和五种肤色，资源最多取前五个变体 | 记录词库版本、字体来源、字号、密度。对肤色、国旗、组合家庭、变体选择符分别核编码与实际字形。中文关键词属于待验证增强 |
| 搜索与最近使用 | [表情内容](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/EmojiContent.tsx#L20)同时搜原生和自定义项，取消过期结果。一次打开取最近 24 项快照，表情包与单个自定义表情分开 | 搜索中删包、图片坏链、点选后排序变化。当前指针下的格子不能移动，下一次打开更新 |
| 命中与键盘 | [指针选择](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiPick.ts#L3)检查按钮身份、指针及几何变化，按下至释放允许小幅抖动。移动超过 8 CSS px 或元素几何变化超过 2 CSS px 会取消，键盘激活单独处理 | 按住后滚动再回原点、滚动中换源、格子复用、键盘确认。一次有效激活只能插一项。阈值是源码参考，需在不同密度下复核 |
| 行内节点与发送 | [行内表情](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/Emoji/index.tsx#L7)处理节点选区。[编码](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.ts#L973)把自定义表情转换到事件中，[同码规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/draft-event.spec.ts#L248)区分同名不同 URL，规格直接覆盖的是反应事件。正文往返还需独立验证 | 拿两个同短码资源，选第二个，撤销、重做、预览、保存、重载、发布，另一端核 URL 与渲染结果。再核普通 Emoji 整个字素移动与删除 |
| GIF | [GIF 内容](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/GifContent.tsx#L12)按尺寸设置列数，区分最近、收藏和远端热门。服务启用时远端按页 24 项，搜索等待 300 ms 并忽略首批过期结果。[续页](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/GifContent.tsx#L101)直接追加结果，切搜索词后存在串页风险，尚未复现 | 禁用服务、无结果、失败、滚动续页、切标签后旧响应迟到。插入后核资源能动、可删、可恢复，避免只验一张首帧 |

[PaneEmojiPicker](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L394)接受外部字符和分组，按字符唯一。自定义图像需要额外资源 ID 和绘制插槽。[暮光手写弹层](../../examples/workbench/src/FeedEditor.kt#L296)只提供八个固定符号。[现有用例](../../tests/workbench-feed.mjs#L158)只查语义树中有一个符号并关闭菜单。优先将两者归并，原生字符和自定义资源分开定义身份，供应商与用户表情包协议留在应用层。回归起点可取 [手势规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiPick.spec.ts#L56) 和 [近期记录规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/EmojiContent.spec.ts#L1)。

<a id="J24"></a>
### J24　粘贴、拖入与上传

[编辑器附件处理](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/ClipboardAndDropHandler.ts#L1)与 [上传服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-upload.service.ts#L67)分离。后者先处理图片元数据，按服务配置走 NIP-96 或 Blossom。[Blossom 分支](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-upload.service.ts#L144)可显示估算进度，按优先顺序尝试，主动取消会停止重试。[测试](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-upload.service.spec.ts#L1)还检查后备服务、镜像与元数据补全。

**本轮 AX**　工具栏有上传入口。未提交文件或读取上传回执。

[暮光](../../examples/workbench/src/FeedEditor.kt#L273)的示例附件失败后从 invalid 列表移除即可，不产生上传。[添加时标为失败的 PDF](../../examples/workbench/src/FeedEditor.kt#L289-L292)也在样本名单中。[保存和重读](../../examples/workbench/src/FeedEditor.kt#L83-L99)只留文件名并按名单重建无效项，推断重开后可能未经重试就清掉失败，待实测。验收要检查本地测试服务器收到的文件和顺序、取消时剩余请求数、返回 URL 和元数据、重试后的最终事件。区分进度动画和已传字节。

<a id="J25"></a>
### J25　发布、签收与重启

[发布入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostContent.tsx#L346)准备本次身份、稿件和发布偏好。[队列](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/post-draft.service.ts#L171)并行查询目标和签名，待二者就绪后保存待投递事件。[接收判据](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/client.service.ts#L292)对去重后的非空中继集合等待成功数达到总数三分之一，上限 4 个，即 N=1、3、4、13 时至少分别为 1、1、2、4。[失败处理](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/post-draft.service.ts#L278)对空目标直接报错。

**本轮 AX**　可读到发布设置与最佳中继器，发布按钮随正文变化。未触发签名或发布。

| 事件与前置条件 | 应核对的状态 | 可复测的反例 |
|---|---|---|
| 查询或签名未完成 | 已保存的可编辑草稿仍在 | 用户取消签名，迟到的目标列表不得继续投递 |
| 目标与签名均完成 | 先持久化 pending 和目标，再发布 | 刚落盘进程退出，另一身份登录不得恢复此项 |
| 发布未达阈值 | 记录 failed 和失败原因 | 三个地址中仅一台成功与四个地址中仅一台成功结果不同 |
| 重试或重启 | 按待处理记录复用同一事件 ID | 模拟客户端没收到上次响应，另一端仍只见一条 |
| 客户端确认 | 清理相应草稿、更新讨论 | 另端重新订阅，按 ID 回读目标、提及与媒体。客户端成功与另端已见分别记录 |

[队列恢复](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/post-draft.service.ts#L78)和 [并发规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/post-draft.service.spec.ts#L105)给出了时序。暮光的延迟成功路径只保存在进程内。已有的「发送后又编辑」回归仍可用，需在真正有回执时重测。

## 可选业务与系统服务

<a id="J26"></a>
### J26　钱包与打闪

[钱包提供者](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/ZapProvider.tsx#L29)区分服务连接、钱包信息、默认金额与快捷打闪。[打闪校验入口](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/hooks/useZapReceiptValidation.ts#L1)与展示分离。[Rizful](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/RizfulPage/index.tsx#L45)的接入还可能更新用户资料。

**本轮 AX**　动态显示打闪计数。钱包连接、发起付款和支付结果均未测。

暮光暂无钱包能力。只用无资金测试适配器验证取消、过期、重复凭据和未收到凭据，按事件核对聚合去重。真实资金、钱包接入、个人资料写入均不能从页面可见性推断。

<a id="J27"></a>
### J27　未测 · 动态来源、摘要与作者聚合

[来源](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/FeedProvider.tsx#L41)处理关注、置顶用户、单中继与中继组。[首页摘要](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/FeedSummary/index.tsx#L54)受页面激活、单栏、桌面宽度至少 1200 CSS px 及显示偏好共同影响。[作者聚合](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/UserAggregationDetailPage/index.tsx#L23)按来源和公钥下钻。

暮光仅有发现、关注、收藏三个本地筛选。对同一作者同时引用和转发去重，两位不同作者参与后才另测摘要。单独关闭话题和热门，验证对应查询是否停止。参见 [摘要规格](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/FeedSummary/index.spec.ts#L178)。

<a id="J28"></a>
### J28　未测 · 翻译、链接预览和外部讨论

[翻译提供者](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/TranslationServiceProvider.tsx#L77)路由至 Jumble 服务或 LibreTranslate，分别缓存文本与事件。[外部内容](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/ExternalContentPage/index.tsx#L10)读取参数定位讨论对象。[链接预览](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Content/link-previews.ts#L1)有单独的判定逻辑。

[翻译交易](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/transaction.service.ts#L13)另区分等待、失败与结算。本轮未创建交易。暮光仅给链接着色。用合成公开文本验证服务不可用、目标语言切换、原文恢复、同一 URL 多次出现和外部对象回复。禁用预览后核实际请求数，测试不发送私人文本。

<a id="J29"></a>
### J29　未测 · 偏好、外观与更新

[外观](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/AppearanceSettingsPage/index.tsx#L14)区分跟随系统、亮、暗、纯黑，另有列数、通知样式及头像加载策略。[系统设置](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/SystemSettingsPage/index.tsx#L26)管理缓存和中继过滤。[宿主更新](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/electron/main/updater.ts#L1)与页面展示分工。

[暮光设置](../../examples/workbench/src/App.kt#L56)是外观及混合表单试验。后续需区分应用级和身份级偏好，改主题后重启并切换身份，检查订阅、字号、布局与未提交正文。更新只在隔离环境验证失败、取消与恢复。

<a id="J30"></a>
### J30　投票与特殊事件

[类型分发](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/index.tsx#L54)还覆盖长文、直播、群消息、社区、代码托管事件、转发、图片、音视频、回应、打闪、关注包、表情集和未知类型。[投票](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/NoteContent/Poll.tsx#L20)区分预览、已投、过期、作者身份和单多选，并在进入可见范围后取结果。

**本轮 AX**　新建笔记工具栏暴露 Create Poll 入口。未创建或参与投票。

暮光仅有统一记录结构。建议按事件类型注册展示适配器，保留未知类型降级。用过期多选、结果延迟、作者视角、重复投票和未知类型逐个核选择、按钮禁用、统计及旁边帖子不受影响。

## 可交付证据

- **阅读**留同一条内容从列表进入详情、用户、返回、冷启动的记录。注明窗口内容区尺寸、缩放、身份代号、来源、内容 ID、首个可读锚点与焦点，区分改宽重排和同宽返回。
- **编辑和媒体**同时保留真实 WebView 的画面与正文、实体 ID、资源键、播放器时间和状态。媒体重试需记录请求到达及结果。单张截图无法证明播放、暂停或异步操作正确。
- **跨端**以两个独立存储和一个隔离中继环境核对，记录请求、签收、失败、重试、接收端事件和重启结果。公网发布、真实钱包及个人资料操作不属于这组验证。
- **框架复用**用空白工程从公共库接入带 ID 的编辑节点、表情选择、媒体播放与导航。更换内容来源后重复验证。若还需复制暮光的业务状态或帖子组件才能使用，应把依赖和未抽出的交互列为缺口。
