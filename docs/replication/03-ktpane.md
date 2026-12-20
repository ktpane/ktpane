# 03　KtPane 全库组件审查

2026-12-20　·　基线 `6e3db8c` 加本机尚未提交的 1.2.0-alpha.1。仅检阅源码、既有本地站产物和测试记录。此轮没有修改组件、启动新的 KtPane 进程或重跑桌面测试。

[逐组件判断与反例](03-components.md) · [参数签名和调用位置 TSV](03-signatures.tsv) · [逐文件声明与摘要](03-sources.md) · [上一轮离线测试](../alpha-1.2.md)

**优先修复信息跨层传递时的丢失。** 两个应用已经能用同一个编辑器分别选中同名账号或文件。发送时，Fieldnotes 丢掉了提及 ID 和直接父评论，Studio 的文件路径留在正文，模型与权限选择也留在本地，但轮次没有提交结构化引用和当次模型、权限快照。界面可以正常显示高亮、头像和工具卡，接收端仍缺少还原业务意图的字段。这里先补两组同名对象的收发回读，再决定哪些外观需要继续抽象。

## 1　计数边界和可追溯材料

| 核查对象 | 本次结果 | 能证明的范围 |
| --- | --- | --- |
| 公共 UI 源码 | 36 个 Kotlin 文件，12,657 行。167 个顶层公共 `@Composable` 名称，180 条参数签名。另有 61 项顶层类型、对象、属性或普通函数 | 包括状态记忆和偏好读取函数。不能将 167 解释成独立可见控件数。文件、行号和摘要见[源码表](03-sources.md) |
| 官网与离线 Showcase | 23 个目录组，159 个条目，172 条参数签名，13 个名称各有两套签名 | 本机详情页的 API 表与工作树的每个参数表相同。目录存在不能证明每条重载均在客户工程中实际调用 |
| 预览来源 | 本机详情页的 662 段复制文本含导入，逐项对应源码。各自摘要也在 Wasm 预览分发源码中找到 | 证明构建输入和静态复制版本一致。实际画布、键鼠、动画和宿主必须分别验收 |
| 既有本机站点 | 309 个被索引的文件摘要匹配，包括页面、缩略图和预览运行资源 | 只说明本地构建的一致性，不代表线上站点或平台运行效果 |
| 逐项处置 | 复用 43、保留 28、约束 44、兼容 10、收敛 16、扩展 14、优先复测 12 | 每个公共名称一项主要判断和一条能揭示误判的复测。各类不表示质量分数 |

**八个没有独立目录页的入口**　C160 `PaneWorkspace`、C161 `PaneComposer`、C162 `PaneAsyncImage`、C163 `PaneStyle`、C164 `paneReduceMotion`、C165 `rememberPaneWidths`、C166 `rememberPaneToastState`、C167 `rememberDevSnapshot`。C161 和 C162 分别挂在 [Prompt 的第三例](../../website/data/messages.json#L148) 和 [AspectRatio 的第三例](../../website/data/display.json#L80)。优先为前三者提供可搜索的独立参数、状态责任和错误示例。其余五个按主题、布局、通知和开发模式交叉链接即可。新增独立页前要先修 [签名扫描](../../website/build.py#L321) 对泛型声明的限定，当前规则识别 `<T>`，会漏掉 [PaneAsyncImage 的 `<T : Any>`](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AsyncImage.kt#L24)。

**重载按合同分组**　TextField 的字符串版和状态版、Dialog 的条件挂载和外部开关版、Message 的文字和自定义内容、MessageScroller 的两种跟随、Trace 的索引和稳定键都需要单列行为。Drawer、MultiSelect、NavRail、Carousel、Chip、Stat、Steps、CommandDock 需要保留旧位置参数调用或独立展示方式。检查导出 API 时逐条编译旧调用、新调用、命名参数和尾随 lambda。现有 [目录测试](../../tests/catalog.py#L29) 核对了重载列表和参数说明，无法单独回答旧源码行为兼容性。

## 2　应用如何使用公共库

按源码直接调用位置统计。去除 Kotlin 注释、字面量和导入，识别名称后接括号、类型实参或尾随代码块的位置。一个调用点即使位于循环内也只计一次。未解析别名、间接调用、函数引用或分支可达性。统计口径可由 [TSV](03-signatures.tsv) 的路径与行号复查，同一名称的重载共享一组引用，汇总时按名称去重。

| 范围 | 不同名称 | 其中有目录页 | 直接调用点 |
| --- | ---: | ---: | ---: |
| Fieldnotes 的四个 Feed 文件 | 18 | 14 | 80 |
| Studio 的四个 Chat 文件 | 19 | 15 | 68 |
| App、ComposerDemo、Replay 三个公共和试验文件 | 16 | 14 | 28 |
| Hello | 4 | 4 | 5 |
| Desktop | 8 | 7 | 21 |
| Notes | 10 | 9 | 42 |
| 官网九份独立配方 | 27 | 25 | 138 |

两个业务目录直接共用十个名称，共用部分为 Button、Text、Card、List、Dialog、Icon、IconButton、Workspace、Composer 和减少动效偏好。两端合计 27 个名称，加上工作台公共及试验文件共 35 个。上述表格所有范围相并后，有目录页的 159 个名称中有 119 个未发现直接调用。图表和专门控件本就不一定适用于这两个产品，不能据此建议删除或判定未测试。Showcase、官网目录示例、库内组合和维护一份旧版代码的 [IME 实验](../../examples/ime-lab/ktpane-ui/src/dev/ktpane/ui/SplitPane.kt#L21) 独立于此统计。

## 3　先处理能造成错误提交的差距

| 场景 | 事实与可复查的位置 | 修复责任和反例 |
| --- | --- | --- |
| 同名成员与二级回复 | [草稿](../../examples/workbench/src/FeedEditor.kt#L23)保留提及，[发送](../../examples/workbench/src/FeedEditor.kt#L143)只写正文、附件名和主题根 ID。[Entry](../../examples/workbench/src/FeedState.kt#L34)没有直接父 ID 或实体集合。[正文](../../examples/workbench/src/Feed.kt#L414)对匹配片段着色 | 应用层负责结构化发帖与回复关系，编辑器导出文本、范围、稳定 ID。回复 B 的子评论，提及同名的第二人，另一端重开逐项比对根、父、作者和可点击目标 |
| 切换身份 | [切换动作](../../examples/workbench/src/Feed.kt#L171)重读草稿。[关注、收藏、点赞](../../examples/workbench/src/FeedState.kt#L84)共用列表，[计数](../../examples/workbench/src/Feed.kt#L514)由 ID 推算 | 按身份与内容来源隔离个人状态。A 点赞，切 B 检查自己的点赞态，断线重连再切 A。共享的公共总数与个人状态分开断言 |
| 选中文件和模型 | [Studio](../../examples/workbench/src/ChatInput.kt#L55)提交纯文本后清空引用，[模型和权限](../../examples/workbench/src/ChatInput.kt#L93)只改索引。库中已有按 ID 选模型的 [C129](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L453) | 适配层创建不可变请求快照并等候宿主入队结果。选择两个同名文件中的第二个，切换同名模型的供应商，拒绝入队时原草稿和选区仍可编辑 |
| 跨组候选 | [C161](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Suggestions.kt#L385)把多组结果展平后按 ID 找首项，方向键也只保存 ID。相同标签可以区分，同 ID 不同来源有歧义 | 约定跨来源唯一键或用来源与 ID 组成复合键。两组给出同 ID 后在第二项回车，核对选区、来源和请求。此项是静态风险，未在窗口复现 |
| 工具身份和轨迹 | [每轮固定四项](../../examples/workbench/src/ChatModel.kt#L80)、[三层折叠](../../examples/workbench/src/ChatTools.kt#L42)、[重试定时完成](../../examples/workbench/src/ChatTools.kt#L94)、[相对耗时条](../../examples/workbench/src/ChatTools.kt#L129)与固定 Schema 均由示例生成 | Agent 适配层维护会话、轮次、调用、父调用、尝试号和起止时刻。UI 按工具类型选择视图，未知类型展示原始摘要。并发同名工具先结束 B，再失败 A，检查 B 的详情不会切回 A |
| 审批提交 | [Rust 回放](../../examples/workbench/replay.rs#L3)只返回序号。[Kotlin](../../examples/workbench/src/Replay.kt#L17)整理后取消订阅，[选择](../../examples/workbench/src/ChatModel.kt#L211)只作本地决定 | SDK 保持取消与代次保护。适配层处理等待、提交中、拒绝、确认、撤销和过期。用无副作用测试宿主核对旧请求不影响新请求、拒绝后的执行次数为零、宿主不可达时不显示已批准 |

## 4　哪些行为应收回公共库

| 能力和组件编号 | 边界判断及优先处置 |
| --- | --- |
| 工作区 C020–025、C118、C160、C165 | [Scaffold](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L50)按断点及最小主栏宽度分配，[Workspace](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L110)接受受控宽度并为侧栏退场保留绘制。后者在侧栏占满空间时可能不给主栏留宽。共享约束测算和全高边界，页面持有导航历史、窄屏退路及每条路由的焦点。用 679/680/681、919/920/921 dp 以及宽高同时变化验证 |
| 导航 C012、C058–061 | [Studio 自画页签](../../examples/workbench/src/Chat.kt#L197)和[另写检查器](../../examples/workbench/src/ChatTools.kt#L138)。先给 [Tabs](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L131) 补外观插槽，复用方向键和语义。检查器把标题、关闭与滚动容器交给 [Inspector](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L480)，业务内容独立提供 |
| 阅读 C013、C092、C111 | [旧路径](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L141)观察尾键并限制高度，[新路径](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L448)读实际末尾尺寸和用户跟随意图。分离滚动策略、键盘和布局外壳。保留旧尺寸与显式跟随参数。[阅读锚点](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L97)在条目丢失时退回原下标，多个前置条目同时删除会有偏移风险。补相邻存活键、超长正文段落以及吸顶遮挡测试 |
| 展开 C043、C056、C095、C137 | [索引版](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L272)和[稳定键版](../../kotlin/ktpane-ui/src/dev/ktpane/ui/TraceTree.kt#L35)均处理点击、语义、展开和退场。合并行为实现，保留旧回调索引。按对象键恢复展开状态。调用配对、重试和审批由运行时负责 |
| 输入 C006、C007、C093、C098、C106、C113、C116、C161 | [PaneEditor](../../kotlin/ktpane-ui/src/dev/ktpane/ui/PaneTextArea.kt#L38)已经联合检查浏览器和 CMP 组词。TagInput、Feedback 和 CommandDock 仍有直接读取 composition 的分支。统一提交和快捷键优先级。Prompt 和 Feedback 用字符串长度计数，需明确按字素、UTF-16 或协议字节计费的选择，不能直接复用光标索引作产品字数 |
| 表情 C067、C128、C140 | [原选择器](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L394)要求 glyph 唯一，[Fieldnotes](../../examples/workbench/src/FeedEditor.kt#L296)手写 Popup 和八个按钮。优先给选择器加入稳定键、文本或资源插槽、分组数据来源与最近记录接口。自定义表情包和远端标识保留在适配层。头像和环形文字已有 [字素分段](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L674)，缺 Segmenter 时仅按码点拆分。需单测肤色、旗帜、组合符和 ZWJ |
| 内容与媒体 C002、C069、C071、C089、C091、C110、C162 | [C162](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AsyncImage.kt#L24)能保留尺寸、取消和重试，资源解码、缓存与播放尚待实现。[Fieldnotes](../../examples/workbench/src/FeedArt.kt#L101)绘制本地风景，[文档重试](../../examples/workbench/src/FeedEditor.kt#L273)仅清状态。[原生下拉框](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L135)已有 HtmlElementView 先例，视频需要单独验证叠层、焦点、裁剪、滚动和释放。正文及代码块需要结构化解析、实体跳转和系统剪贴板验证 |
| 表单与浮层 C018、C023、C083、C085、C099、C100 | [PaneForm](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L47)依赖文本字段列表，保留按修订失效的校验策略。让日期和开关注册类型化值及焦点。回复使用[自建 Dialog](../../examples/workbench/src/FeedEditor.kt#L220)，先明确大编辑器与普通弹窗各自的滚动和关闭责任，再共享遮罩、Esc、焦点栈 |
| 图表与动效 C031–034、C132–159 | [图表](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L195)、[进阶绘图](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L334)与[自定义图层](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L711)有不同数据域。共享命中、键盘和表格替代判据，保留各图的数值校验。优先复查实时图用重复标签恢复选择和粒子终态停止。轨迹需实际时间与调用嵌套数据 |

## 5　SDK、运行时与宿主的边界

| 层 | 现有实现 | 下次复查或补齐 |
| --- | --- | --- |
| 启动与字体 | [启动器](../../runtime/web/ktpane.mjs#L96)区分开发加载和正式入口，[模板字体](../../templates/base/webApp/src/Main.kt#L35)并发读取主字体、Emoji 和符号，按顺序预载。离线字体失败允许继续进入应用 | [字体测试](../../tests/offline-fonts.mjs#L49)对一个样本观察了黄色像素。加中、日、英混排、VS16、肤色、旗帜和 ZWJ 样本，逐个核对最终画面、测量宽度和光标范围 |
| IME | [compose-ime.mjs](../../runtime/web/compose-ime.mjs#L71)保护组词，[换行处理](../../runtime/web/compose-ime.mjs#L146)介入浏览器选区。模板已有[独立分隔条用例](../../kotlin/ktpane-ui/tests/App.kt#L28) | 版本变化要回归实际导入符号。模拟 composition、系统按键和候选窗边缘位置分别记录。拖动后还焦、首字、回车提交不能合并成单一断言 |
| 窗口与权限 | [KtPane.kt](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/KtPane.kt#L10)区分取消、不可用、被拒与失败。窗口尺寸设置接收逻辑单位，尺寸事件返回物理像素。关闭请求有注册状态回调 | [主窗授权](../../templates/base/src-tauri/capabilities/main.json)按模板或新增能力分配。拒绝注册后不得承诺关闭保护。高密度窗口跨显示器时检查尺寸换算、草稿保存失败和取消关闭 |
| 文件与剪贴板 | [Documents](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/KtPane.kt#L102)经系统对话框读写文本，返回基本文件名。[文件宿主](../../templates/base/src-tauri/src/documents.rs#L12)上限 8 MiB，含冲突检查。SDK 剪贴板只提供文字。[代码块](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L121)另走浏览器剪贴板 | 大文件、二进制流、目录身份、媒体拖放和目标平台回调是独立需求。设计可注入的复制操作，分别测浏览器、授权和拒绝，禁止因示例需要扩大所有模板权限 |
| 事件与快捷键 | [Interactions.kt](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Interactions.kt#L36)支持文本载荷、异步注册前撤销与本页快捷键。[Streams.kt](../../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Streams.kt#L29)用有限缓冲处理去重、缺口和快照恢复 | SDK 不持有真实网络和进程。停订、取消执行、收到宿主确认是三个检查点。订阅超容量、重连代次、另一会话未中断、应用退出前的回执丢失要分开复现 |
| 存储与恢复 | [开发快照](../../kotlin/ktpane-ui/src/dev/ktpane/ui/DevSnapshot.kt#L16)仅跨本标签一次开发刷新。[工作台草稿](../../examples/workbench/src/Replay.kt#L33)使用 WebView 站点存储 | 分开检查热更新、正常重启、强制退出和旧格式迁移。身份和工作区隔离由应用管理。历史、多设备同步和密钥管理没有在此得到验证 |

## 6　怎样检验本轮判断

本轮重新做了源码及产物静态核对。先前的[组件走查](../component-audit.md)记录过目录默认示例的多视口和动效表现，[alpha.1](../alpha-1.2.md)记录了两套离线页面的浏览器、系统输入与桌面观察。原生鼠标激活、完整读屏、系统候选窗、实际视频播放和跨客户端结果仍须实证。引用次数、预览构建和合成帧数均不折算为业务完成率。

| 原有测试能发现什么 | 会漏掉的错误 | 增强判据 |
| --- | --- | --- |
| [Feed 表情](../../tests/workbench-feed.mjs#L158)能找到菜单项，Esc 可关闭 | 选中后插错位置、字符拆开或重开变方框 | 在中文选区插入组合表情，检查内容、像素、删除与撤销，重开核对资源 ID |
| [媒体用例](../../tests/workbench-feed.mjs#L124)检查完全可见的绘图卡片比例 | 若所有卡片部分可见，比例分支可能一次也没进入。没有检查真实解码 | 断言受检卡片数量大于零。实际短片的时钟、帧差、离屏静音和重新挂载各有读数 |
| [工具详情](../../tests/workbench-chat.mjs#L93)验证展开数量和固定命令 | 两轮有相同命令时可能选错工具仍通过 | 两轮发同名工具并用不同参数与结果，比较调用 ID、轮次、父调用和记录原文 |
| [审批测试](../../tests/workbench-chat.mjs#L123)验证页面决定计数 | 宿主没收到决定、迟到回执归错任务 | 从独立宿主日志回读请求标识、收到的决定、确认和动作次数。断开时不得形成允许结果 |

**复核顺序**

1. 以 [36 个文件摘要](03-sources.md) 锁定快照。按文件名排序，对每个文件依次拼接 UTF-8 文件名、零字节、原始字节、零字节。本次 UI 合计 SHA-256 为 `ee52708bea9c461426c86b1bab2c990d0362e5a0657284de65de3fc74a62cf6c`。
2. 枚举上述目录中列首的公共声明，核对 `@Composable` 及平衡括号，按声明顺序和[官网重载参数表](../../website/build.py#L319)比对。按名称汇总，返回类型以原文件为准。这是本版本源码约定的静态核对，无法替代 ABI 检查。
3. 用 [catalog.read](../../website/wasm/catalog.py#L78) 对比默认示例、JSON 和分发入口，用 [Page](../../website/check.py#L23) 提取 HTML 片段，按 [catalog_index](../../website/catalog_index.py#L31) 逐个比对清单内文件摘要。持有同次构建产物时可从仓库根目录复查目录和静态站。下列命令供复核，未在本轮重新构建站点。

```sh
python3 -B tests/catalog.py
KTPANE_SITE_WASM=target/a12/catalog-wasm KTPANE_SITE_OUTPUT=target/a12/catalog-site python3 -B website/check.py
```

**验收建议**　用新建工程仅依赖公开模块，从业务应用外导入真实资料或可控服务。先做一次同名提及和双来源引用，再换一种数据来源重做。若必须复制 Feed 或 Chat 的私有状态才能编辑、导航或关联工具，逐项记录缺失的公共插槽和数据契约。原版专有协议、执行策略、授权与账户管理始终由应用及适配层决定。
