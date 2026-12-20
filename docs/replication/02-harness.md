# 02　DeepSeek Harness 桌面版与 Studio 功能审查

[本轮原版运行记录](observations.md#h-run) · [397 个工作区成员](02-packages.tsv) · [242 处界面注册](02-slots.tsv) · [Studio 上一轮本机验证](../alpha-1.2.md) · [KtPane 全库审查](03-ktpane.md)

2026-12-20，macOS ARM64。对照应用包 **0.2.2-rc.5** 与官方 [dsh-v0.2.2-rc.5](https://github.com/deepseek-ai/deepseek-harness/tree/9c2670d3bce5275e0d1610272958121af87787bb) 的源码，比较 KtPane 1.2.0-alpha.1 工作树。版本与源码标签匹配，未对已安装二进制做可复现构建验证。

**优先修正两个会造成误判的地方。** 目前点击发送会立即清空 Studio 的输入和引用。所有会话轮次又预置了相同的命令。用户既无法知道宿主是否收到指定的文件，也无法从工具卡判断自己看的是哪次调用。首先保留结构化草稿直到收到入队回执，然后用一对同名、参数不同、完成顺序颠倒的调用贯穿对话、工具详情、审批和轨迹。这两项能同时检验协议、组件复用与视觉表达。

## 范围与证据

本报告重新用 **H01 至 H24** 标识用户任务组。旧规划里的 H01 流式回复、H02 候选、H05 工具卡、H06 审批、H08 轨迹、H10 侧栏在这里分别查 H10、H06、H12、H13、H14、H03/H04。旧号与新号不通用。A01–A17 仍指 KtPane 旧测试。

- **本轮**指当前对原版桌面客户端的操作，步骤和现象见[运行记录](observations.md#h-run)。**前轮**指同一台 Mac 同版本的首轮走查。前轮只在一个独立空目录做了两次请求，工具记录均为只读列目录。第二轮要求先请求许可，无法申请则不要运行，未出现待决卡，最终记录了目录列举。模型文字里的批准描述不能作为授权凭证。
- **源码**指固定提交的注册、模型或条件分支。**上游用例**提供反例设计，未在本轮执行。**未测**表示还缺原版对应操作或结果，不从源码推断该机器的已启用插件、账号资格和平台行为。下文的验证动作都是后续验收建议。
- **Studio**来自当前 [Chat.kt](../../examples/workbench/src/Chat.kt#L99)、[ChatInput.kt](../../examples/workbench/src/ChatInput.kt#L29)、[ChatModel.kt](../../examples/workbench/src/ChatModel.kt#L71)、[ChatTools.kt](../../examples/workbench/src/ChatTools.kt#L30)、[离线宿主](../../examples/workbench/replay.rs#L1) 和已有本机记录。本文范围是 Studio 交付面，未出现某入口不能直接推定整个 KtPane 缺少相关基础组件。

| 要复核的任务 | 页面与证据 |
| --- | --- |
| 从启动到进入工作区 | [H01 账号](#H01) · [H02 目录](#H02) · [H03 历史](#H03) · [H04 布局](#H04) |
| 构造并发出一次请求 | [H05 草稿](#H05) · [H06 候选](#H06) · [H07 附件](#H07) · [H08 模型](#H08) · [H09 权限](#H09) |
| 阅读并干预执行 | [H10 跟随与停止](#H10) · [H11 正文](#H11) · [H12 工具](#H12) · [H13 审批](#H13) · [H14 轨迹](#H14) · [H15 用量](#H15) |
| 查看产物及并行工作 | [H16 文件](#H16) · [H17 预览](#H17) · [H18 计划](#H18) · [H19 团队](#H19) · [H20 调度](#H20) |
| 扩展与部署 | [H21 插件](#H21) · [H22 设置](#H22) · [H23 协议](#H23) · [H24 平台](#H24) |

## 从安装包追到每个界面

桌面端的页面树随当前会话、权限、服务及扩展而变。按用户可执行的任务给包分组，同时检查插件挂载点和可用条件，可以区分页面、可选页签、通用渲染器与后台服务。

| 范围 | 固定提交中的可枚举对象 | 审查方式 |
| --- | --- | --- |
| 工作区 | [pnpm 成员模式](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/pnpm-workspace.yaml#L1-L15) 展开后有 397 个子项目，含 5 个 apps、374 个 packages、其余 18 个工具或支持项目 | 排除根 manifest。见 [TSV](02-packages.tsv) 的相对路径、原始 manifest、优先入口及测试文件数。 |
| 产品包 | 53 个 packages 一级分组，374 个二级包。71 个在 client 下，其中 61 个以 ui- 开头 | 每包分给一个主要任务组，交叉依赖回到本报告查。例如工具卡依赖通用代码块、文件导航和宿主事件。H24 还收录平台、测试和工具支持，不能按包数计算产品覆盖率。 |
| 声明与装配 | 374 包中有 92 个声明 dsh.client，24 个声明 dsh.bundle，二者交集 2 个 | 附表的基础装配列逐行查 [base](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/base/cordis.patch.yml#L1)、[web-app](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/web-app/cordis.patch.yml#L266-L352) 中同名 name 条目。未命中可能是依赖库、其它装配或条件注册。即使命中，配置也可能禁用。注入项数读取 dsh.client.inject 顶层长度。 |
| 插槽注册 | [242 条调用记录](02-slots.tsv)，覆盖 51 个 UI 包、81 个不同的目标插槽名 | 检查 packages/client/ui-*/src/client 下的 ts 和 tsx，按字面调用 `ctx.slots.register(` 定位，排除 4 行注释，记录首层静态名称、显式 key 或 id 表达式、渲染入口和源码行。遗漏别名、非该目录扩展及动态生成的运行时实例。一个插槽可有多个入口，入口也可能有条件地生效。 |
| 反例来源 | 上述 374 包各自 tests 下共 2,407 个文件符合 *.spec、*.test 或 *.e2e 加 ts/tsx 后缀 | 含不同目标的测试文件，数量不代表用例数或成功数。附表为源码盘点，主文重点分析每组关键路径。 |

### 运行时分层

1. [桌面主程序](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/main.ts) 管理 Electron 窗口与本地进程。[核心包清单](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/core-package-set.ts#L7-L24) 指向 dsh 与私有 Desktop Host。[Host 入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop-host/src/index.ts#L20-L49) 装配 desktop profile，使用回环地址及动态端口。产品界面可随 profile 演变。
2. [服务装配](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/web-app/cordis.patch.yml#L349-L495) 将对话、审批、工具、消息引用、工作区和轨迹等模块组合起来。[渲染器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-renderer/src/client/registry.ts#L165-L185) 管理注册，[布局入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-layout/src/client/index.ts#L1-L24) 组装外壳并提供根与会话级插槽。插件销毁时需要一并解除订阅、焦点和临时视图。
3. [会话控制器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/client/sessions/session.ts#L704-L723) 维护历史窗口、打开代次与事件流。[Agent 循环](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/core/agent-loop/src/agent.ts#L162-L213) 接收输入、干预或取消。[模型调用](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/core/agent-loop/src/agent.ts#L662) 形成请求。工具、审批和持久会话在宿主参与下改变状态。
4. [会话事件目录](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/core/session/src/known-event-types.ts#L8-L87) 列出当前构建认识的 63 类持久事件。处理更高版本日志要辨识允许忽略的标记，未知必需事件应停止解释并提示兼容问题。[对话组装](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/conversation/assembler.ts) 与[轨迹投影](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-trajectory/src/client/trajectory-event-projection.ts) 可以对同一记录产生不同的阅读结构。事件、可见节点、树中行和平台控件各有不同的标识范围。

### 插槽如何决定界面

[注册清单](02-slots.tsv)可按第二列筛选。以下数字是源码中的调用位置数。一个入口可能处于循环中或依赖其他插件提供的插槽，不代表同时可见数量。

| 插槽 | 注册点 | 对 Studio 的影响 |
| --- | --- | --- |
| `conversation.chat.node` | 19 | [主列表渲染](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/register-node-renderers.ts#L39-L98)将 user 和 steering 交给同一视图但使用不同注入。另有工具、问答、目标、工作流等贡献者。重试、压缩、失败、超出 token 上限、未知类型都有入口。应先保留节点类型，再决定哪些共用外观。 |
| `tool.call.toolview` | 57 | 57 个不同的工具键指向 12 个具名渲染入口。其中 40 个复用 [DetailsRow](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/toolviews/details-row.tsx)，3 个文件修改工具共用 FileMutationRow，3 个 Office 工具共用 OfficeRow，搜索与网页各自覆盖 2 个工具键，余下 7 个各有入口。未知类型另有兜底。 |
| `sidebar.right.pane.tab` 与 `sidebar.right.tab.document` | 各 8 | 右栏先决定哪种页签持有资源，文档页签内部再按内容匹配查看器。两层分别决定导航身份与内容重载。 |
| `shell.overlay`、`settings.general.item`、`workspace.toast` | 15、11、10 | 全局弹层、设置项和工作区通知由不同插件贡献。测试需覆盖同一时刻多个来源出现、撤回和焦点回还。 |

这给组件封装一个可核对的尺度。保留稳定的类型键、身份和最小公共属性，先复用详情行与文件变化行，按具体数据和交互选择专用呈现。每加一个工具只需证明它能把正确的数据交给合适的入口，且插件撤走后旧会话仍能阅读。

## 页面、动作与反例

<a id="H01"></a>

### H01 桌面启动、账号和更新

**源码。** [欢迎页](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/welcome-window.ts)、[应用后端](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/backend-controller.ts)、[更新协调](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/update-coordinator.ts) 和[账户页](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings-account/src/client/AccountSection.tsx) 分开处理初始化、登录状态、后端可用性和更新。需要分别记录桌面程序版本、实际加载的运行时、可选插件和账户状态。前轮能进入工作区，登录过期、更新失败与关闭时仍有任务均未测。

**Studio。** 直接进入本地示例。建议分别注入无服务、服务延迟就绪和会话失效，检查可重试入口、未发输入、原会话与主动登出逻辑。宿主控制进程，页面不读取或保存凭据。

<a id="H02"></a>

### H02 工作区、目录和远程

**源码。** [工作区选择器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workspace/src/client/WorkspacePicker.tsx) 与 [导航](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workspace/src/client/navigation.ts) 关联新会话工作目录。目录选择器有原生和应用内浏览两种实现，SSH 另有[远程文件适配](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/ssh/fs-ssh/src/index.ts)。[运行目录契约](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L136-L146) 区分有效路径、会话来源与权限。前轮在空目录看到该工作区并实际收到空结果。未测远程目录和丢失目录恢复。

**Studio。** [空会话](../../examples/workbench/src/Chat.kt#L254-L262) 固定显示 Notes 和本地助手。准备两个同名项目，分别包含不同内容的同名文件。切换工作区后校验文件 ID、实际工作目录与工具读到的字节。拒绝或取消目录选择时，原草稿和原工作区均应保留。

<a id="H03"></a>

### H03 侧栏、历史和恢复

**源码。** [工作区树](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workspace/src/client/tree.ts#L35-L112) 区分会话、分组、搜索结果、挂起交互与排序。[行操作](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workspace/src/client/session-actions/SessionMenu.tsx) 提供独立入口。[历史窗口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/client/sessions/session.ts#L440-L489) 同时检查代次和请求对应的前向边界。本轮能进入已有会话并读到工具记录，未测归档并发写入。

**Studio。** [最近会话与加载历史](../../examples/workbench/src/Chat.kt#L103-L158) 由固定样本和内存行组成。检查 A 会话拉取更早历史时切到 B、A 迟到、B 已归档、同名会话再打开四种情况。核对页面 ID、历史游标、首个可读段落、草稿和未决状态。重启时从存储读回会话，另测只有草稿可恢复的情况。

<a id="H04"></a>

### H04 布局、主题、键盘和焦点

**前轮。** 原生窗口 1280 × 820，侧栏约 280 像素。关闭左栏后编辑器宽约 852，调整至约 1720 × 672 后宽约 954。当前行仍然可见。截图尺寸仅用于同机对照。

**源码。** [列宽求解](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-layout/src/client/columns.ts#L9-L64) 设定左栏默认 280、拖动范围 264–420、自动折叠分界 1024、抽屉分界 768。默认折叠宽 56，macOS 桌面可传 0。中栏约束 400，正常右栏不足 300 时移除其轨道。这个右栏与轨迹里的详情区各有布局逻辑。[侧栏样式](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar/src/client/SidebarRoot.module.css#L126-L169) 保留滚动条占位，先淡出宽栏内容 150 ms，展开时进入 200 ms。时间取自源码，实机未计帧。

**Studio。** [标题页签](../../examples/workbench/src/Chat.kt#L195-L213) 手工绘制选中下划线并处理焦点。应与 [PaneTabs](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L131) 共用方向键、选中语义和焦点策略。检查断点两侧 1 px、关闭右侧标签后还焦、主题切换及减少动效。不要将一个平台的折叠宽度硬编码到所有平台。

<a id="H05"></a>

### H05 新会话、提交与草稿

**前轮。** 新会话的工作区、助手选择器在居中编辑器上方，编辑器约 714 × 116。首条消息发送后出现对话/轨迹和标题栏，输入区移到底部，约 714 × 99。空输入禁用发送。用户气泡靠右，约 477 像素宽，助手正文左对齐，阅读区约 680 像素宽。移动前后要检查同一份编辑文档与焦点。

**源码。** [草稿契约](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/draft.ts#L7-L45) 保存文本、引用来源与标识、区间、剪贴板文本、指令和引用摘录。Lexical 的[坐标映射](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/input/editor/span-map.ts#L27-L46) 把行内标签视作原子。[提交状态机](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/input/machine.ts#L1-L48) 将消息保留为只读，宿主接受后才清空，拒收或失败回到编辑态。上游的[草稿重试测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/tests/draft-document.client.spec.ts#L726)要求结构化正文和已存草稿都能重试。

**Studio。** [submit](../../examples/workbench/src/ChatInput.kt#L55-L60) 传一个字符串后立即清空文本与引用。模拟服务延迟拒绝一次，重新打开应用时核对原始 ID、选区、引文、附件和命令。若未来允许发送中继续编辑，旧回执只清掉对应修订。模型回复结束、用户消息入队成功是不同事件。

<a id="H06"></a>

### H06 指令、技能与引用

**本轮 AX。** 通过加号展开，读到文件、目标、计划、反馈、压缩、权限、模型、下载日志。按钮入口和键入斜杠的候选分别记录。未调用或导出。

**前轮。** 键入斜杠后出现与输入区等宽的上方候选，分添加、指令、技能。前轮 714 × 317 的候选面板在窗口变宽变矮后约 954 × 402，仍贴住输入框上缘。两次下移再 Esc，正文和输入焦点保留。键入 @ 时出现文件与会话候选和 Tab 进入目录提示。未选择用户文件。

**源码。** [触发器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-input-trigger/src/client/controller.ts#L34-L78) 协调查询与关闭状态。[引用源](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-reference/src/client/index.ts#L49-L129) 在有效会话中并行取文件及会话，带引号时跳过会话，过期请求检查取消信号，子会话有单独分组。另有 [命令解析](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-commands/src/client/resolution.ts)、[技能源](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-skill/src/client/index.ts) 和渲染后可点击的路径。上游[菜单测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-input-trigger/tests/core-menu.client.spec.ts#L72-L116)覆盖慢组到达时保留高亮、过期结果、部分空与全部为空。

**Studio。** [候选源](../../examples/workbench/src/ChatInput.kt#L24-L43) 的文件列表只有三个路径，目录浏览与技能执行未接。准备两个同名文件和一个同名会话，触发慢查询、切目录、回退、中文组词、键盘选择，再让宿主返回所用对象的身份。仅搜索外观和可见文本无法证明提交正确。

<a id="H07"></a>

### H07 附件、粘贴与原生拖放

**源码。** [文件入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/input/file-intake.ts#L17-L76) 识别剪贴板文件和目录。[拖放](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-attachment/src/client/drop-events.ts#L1-L55) 协调嵌套进入、离开、页面与应用内部文件令牌。[原版用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-attachment/tests/composer-attachments.client.spec.tsx#L174-L334) 包含禁止拖入、保持混合顺序、上传进度、失败重试、宿主拒绝和移除时关闭预览。前轮未实测文件传输。

**Studio。** [加号](../../examples/workbench/src/ChatInput.kt#L85-L92) 只插入 @。将路径引用、实际传输的图片字节和有独立生命周期的上传项分别建模。用图 A、文档 B、图 C 做拖放与粘贴。B 失败时保顺序，重试只生成一次 B 的有效记录。切换会话后注入 A 的晚到进度，检查另一会话和当前焦点。

<a id="H08"></a>

### H08 模型、推理强度与预设

**本轮 AX。** 菜单分列模型 deepseek-flash 与推理等级 High，另有关于智能体团队协作的说明按钮和处于关闭状态的开关。只读当前值，未切换配置或发起新请求。

**源码。** [选择器入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-model-selection/src/client/index.ts#L124-L180) 让命令弹窗与输入栏读取同一个会话目录，按提供方分组。不可用的子会话与失败的提供方有独立处理。[菜单](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-model-selection/src/client/ModelSelect.tsx#L564-L646) 区分选中与待确认值。预设由[单独的来源](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-agent-preset/src/client/seat-store.ts) 提供。[模型与强度说明](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-model-selection/README.zh.md#L9-L14) 规定已在运行的步骤保持原始配置。前轮看到入口，未更改配置。

**Studio。** [下拉选择](../../examples/workbench/src/ChatInput.kt#L93-L100) 只写本地索引。需用同名模型、不同提供方和不相交的强度集，记录选择前后实际请求路由。检查正在运行的步骤、下一次请求、切换失败回滚和模型目录失效。模型目录测试可使用隔离提供方，涉及实际费用时单独标注。

<a id="H09"></a>

### H09 权限模式与隔离

**前轮与本轮 AX。** 菜单显示仅可查看、工作区内修改、完全权限。保持原选择，未做权限切换。工作区内一次只读命令结束并不证明人工允许。

**源码。** [权限预设](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/interaction/permission-presets/src/index.ts#L47-L100) 记录用户意图，实际组合还涉及沙箱模式和审批策略。当前组合若不在预设中，可展示自定义状态。[审批服务](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/interaction/user-approval/src/index.ts#L55-L76) 还区分等待答复和无答复者。工具可执行范围、是否需要询问和某个请求的决定各自留证。

**Studio。** 菜单不会更改宿主。未来应用在隔离目录验证只读允许、写入拒绝、越界拒绝与请求失效，按操作记录宿主结果和文件变化。选择器不能扩大 Tauri 窗口能力，示例的默认权限不应因演示而扩大。

<a id="H10"></a>

### H10 流式会话、停止、排队与阅读

**前轮。** 首次请求发送后操作变停止，有进度摘要和计时。完成时能看到第 36 行和用量。上翻出现回底，点击可以回到末尾。右侧轮次指示器可定位到对应轮次。未在原版生成途中完整做停止和恢复测试。

**源码。** [忙碌时提交策略](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/input/submission-policy.ts#L7-L30) 依据偏好、运行状态与能力选择排队或中途引导，普通 Enter 与主操作共享规则。运行时的 [cancel](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/core/agent-loop/src/agent.ts#L171-L225) 负责中止。与此独立的[阅读控制器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/use-scroll-follow.ts#L85-L159) 采样滚动来源，在内容继续增长时重新定位目标。[动效协调](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/flow-motion.ts#L9-L70) 的淡出为 70 ms，收起延后 50 ms 启动并持续 110 ms。视口与高度共享进度。检查[折叠上方行和删除首行的测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/tests/chat-scroll.client.spec.tsx#L196-L252)。

**Studio。** [回放和停止](../../examples/workbench/src/ChatModel.kt#L151-L179) 只取消定时协程，未取消服务端任务。除长文本外，需注入工具组收起、前插历史、图片迟到、输入框增高，同时保留首个完整段落的 ID 与偏移。用户上翻应停止追随。主动停止需同时看到服务端任务终态、已生成片段的最终状态和队列归属。

<a id="H11"></a>

### H11 Markdown、代码、图片与选区

**源码。** [助手内容分发](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/AssistantMarkdown.tsx#L56-L100) 区分正文、推理、图片与工具。纯工具消息可跳过空正文。[解析器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/src/markdown/parse.ts#L1-L47) 在流式阶段使用 GFM、中文加粗及本地图片处理，完成后补数学语法。[围栏](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/src/markdown/FenceBlocks.tsx#L18-L40) 处理语言、差异、复制和尾行。上游[增量测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/tests/markdown-incremental.client.spec.tsx#L61-L177) 包含每个输入前缀、已固定的块、文本分叉、切到最终数学排版和跨块定义的收敛。前轮已见普通长回答，未测完整语法集。

**Studio。** [正文渲染](../../examples/workbench/src/Chat.kt#L295-L309) 直接绘制文本，另用布尔值插入示例代码块。用同一数据同时包含中文链接、表格、公式、未闭合围栏、横向超长行、代码尾空行和失效图片。比较每批次与同一阶段完整解析的结果，检查选择复制、横向偏移及停止时的截断内容。对有意延迟解析的语法单列最终状态。

<a id="H12"></a>

### H12 工具调用树与类型化视图

**前轮。** 展开首轮耗时约 10 秒的摘要后，回答顶部由约 y=329 移到 369。再展开步骤和命令，显示工作区、命令、输出、复制、查看，编辑区留在底部。实测仅为只读工具，其余视图见源码。

[注册表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/apply.ts#L30-L57) 在对话节点中注册工具，按工具名选择渲染器。[ToolCallTree](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/ToolCallTree.tsx#L9-L98) 依据准备、开始、结果阶段派发，按 callId 递归处理子调用。工具名称决定视图，调用 ID 决定身份。参数解析失败和未知调用需要可读[通用详情](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/toolviews/GenericToolCard.tsx#L37-L76)。下表各项是不同工具的数据要求。

| 场景与来源 | 折叠时优先信息 | 展开后要检查的证据与误判 |
| --- | --- | --- |
| [终端](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/terminal-card-model.ts#L40-L62) | 动作、命令摘要、前台执行失败 | 工作目录、原始输出、退出码或信号。退出码未知和零分开。运行中、结束无输出、后台进行中需要区分。 |
| [文件读取](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/read-card-model.ts#L8-L24) | 文件名和读取范围 | 行号、语言、总行数和完整路径。聊天默认摘要 8 行，详情使用独立的上限。 |
| [文件修改](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/diff-card-model.ts#L6-L22) | 路径及变更摘要 | 按实际修改块展示上下文。聊天默认上限 9 行。工具提出的修改与已落盘变更分别检查。 |
| [搜索](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/search-card-model.ts#L1-L22) | 条件和文件分组 | 命中行与文件关联、截断和取回完整结果的位置。无结果与搜索失败分开。 |
| [图片](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/image-card-model.ts) 与 [Office](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/office-card-model.ts) | 资源类型和对象 | 预览失败仍可检查原始结果。重开会话后校验资源归属。 |
| [网页](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/web-card-model.ts) 与 [任务](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/todo-diff-model.ts) | 目标 URL 或变化摘要 | 地址操作不得触发整行执行。任务的前后版本按时序关联。 |
| [提问](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/ask-question-card-model.ts) 及 [通用详情](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/src/client/tool/models/details-card-model.ts) | 问题摘要或工具名、状态 | 等待用户、已回答、已取消、未知结果分别处理。历史只读内容不应重发请求。 |

**Studio。** [三层折叠行](../../examples/workbench/src/ChatTools.kt#L30-L62) 在摘要中固定显示对勾，连生成和停止也用同一图标。子项仅用箭头修饰。[重试](../../examples/workbench/src/ChatTools.kt#L94-L106) 在 720 ms 后写入固定成功信息。对话摘要必须从真实状态派生图标、可执行操作和耗时。保留 [PaneTrace](../../kotlin/ktpane-ui/src/dev/ktpane/ui/TraceTree.kt#L35) 的稳定键能力，把工具视图注册、状态投影和回退放到可选扩展。上游测试覆盖 [100 个兄弟调用只更新受影响分支](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/tests/tool-call-tree.client.spec.tsx#L85-L110) 和[退出信号](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-tool/tests/terminal-card.client.spec.tsx#L77-L130)。用同名工具在两个轮次并发，按会话、轮次、父调用、调用 ID 和尝试次数核对详情与结果。当前 [Studio 用例](../../tests/workbench-chat.mjs#L93-L115) 查重名命令文字，可漏报串轮次。

<a id="H13"></a>

### H13 审批与需要用户回答的问题

**前轮。** 两次真实请求均未触发可操作的待审卡。第二次的工具记录显示执行了 `ls -A`，参数含 workspace-write 和理由，结果为空，概述耗时 34 ms。未点击允许或拒绝，实际策略判断过程未知。审批的接管、拒绝效果和超时仍缺原版实机对照。

**源码。** [审批消费者](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-approval/src/client/index.ts#L35-L110) 获取会话作用域和可选的调用 ID、理由与取消信号，注册未决交互，借用编辑器区域并等待决定。在请求完成或委派时释放注册。[按键处理](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-approval/src/client/ApprovalCard.tsx#L36-L56) 跳过可编辑元素、组词及长按。聚焦拒绝按钮时 Enter 保留按钮原义。[结构化问答](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-user-questions/src/client/QuestionComposer.tsx) 还需逐题管理选择、文本和草稿，计划审阅另有[预览面板](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-user-questions/src/client/PlanReviewPanel.tsx)。

**Studio。** [replayDecision](../../examples/workbench/src/Replay.kt#L17-L30) 校验 5 个整数、创建本地决定后立即停订。[resolve](../../examples/workbench/src/ChatModel.kt#L211-L227) 更新计数，缺等待中的宿主及回执。用无副作用的隔离宿主挂起 A、撤销 A、替换为 B、注入 A 的迟到失败。B 不得被解锁或答复。拒绝后检查同一请求收到一次决定且执行计数为零。继续覆盖 [键鼠竞争及提交失败](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-approval/tests/ui-approval.client.spec.tsx#L419-L514)、[断连及并发](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/server/tests/approval.spec.ts#L81-L103)、[问答保留](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-user-questions/tests/pending-question.client.spec.ts)。

<a id="H14"></a>

### H14 轨迹、详情与轮次

**本轮。** 在原测试会话从对话切入轨迹。辅助功能树中有四次请求、两条描述各异的 bash，概览提示横向拖动聚焦，工具栏分别提供轮次、调用、子调用的折叠和搜索。「实际时长」开关经操作从 0 变为 1 再恢复 0。确认了动作和开关状态，窗口截图停帧，未据此判断图形缩放、拖动流畅度或帧间动效。

**前轮。** 第二轮命令点「查看」跳到同一调用。右侧约 381 像素，有概述、参数、结果、Schema、计时。返回后轮次与外层展开保留，深层命令收起。另一次在回答第 25 行切轨迹往返，行位置保持在 y≈90。若 Studio 选择保留深层展开，应标作有意差异。

**源码。** [时间投影](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-trajectory/src/client/timeline.ts#L62-L134) 将记录顺序和实际时间分开，支持压缩空闲时段。[虚拟行](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-trajectory/src/client/trajectory-virtual-rows.ts#L26-L61) 给折叠摘要独立身份，并将零高边界附入相邻行。[测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-trajectory/tests/views.client.spec.tsx#L714-L826) 涵盖拖动窗口聚焦重叠记录、选中时间块、无计时数据及首字等待与生成时间。

**Studio。** [进度条和检查器](../../examples/workbench/src/ChatTools.kt#L114-L161) 使用同轮最大耗时作为分母，Schema 固定。用两个起止时间交叉但总耗时相同的调用和一个无计时调用验收。检查图形确实重叠、无时间项不显示零、查询与折叠不改变所选 ID，缺 Schema 时给出明确状态。

<a id="H15"></a>

### H15 用量、上下文与压缩

**本轮。** 同一会话读到两轮分别 24.7K、29.5K tok，底部为 2 轮 4 步、175 tok/s、54.2K tok、缓存命中 75%、上下文 1%。打开总量浮层，12,585 未缓存输入 + 37,760 缓存读取 + 3,858 输出 = 54,203。用输入作分母得到 37,760 ÷ 50,345 ≈ 75%。这组数可以发现拿总量当命中率分母、把上下文百分比当缓存率、逐轮取整后再加总的错误。新增请求数为零。

**本轮 AX。** 会话统计浮层单列模型用时 26.7 秒、工具用时 0.1 秒、平均首 token 1.2 秒、输出速度 175 tok/s。另开上下文浮层，显示约 14.8K / 1M。系统提示词、工具定义和对话消息分项约 1.5K、7.8K 和 5.3K。保留各自近似精度，不能由分项补出一个精确总量。当前占用和累计用量应独立取数。

**前轮。** 原版会话结束时显示 2 轮、4 步、约 54.2K tok、缓存命中 75%。属于客户端读数，无法推算实际扣费。

**源码。** [轮次用量](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/TurnUsagePanel.tsx#L26-L85) 可显示模型路由、精确用量及可用的缓存指标。[上下文占用](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/context-occupancy.ts) 和[压缩展示](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/CompactionItem.tsx) 有各自的数据和时序。Studio [显示逻辑](../../examples/workbench/src/Chat.kt#L310-L315) 能区分零和未知，缺路由、分项、压缩事件及跨轮汇总。准备多个提供方、重试、缺失用量和压缩跨轮样本，检查每条记录的来源、是否重复累计、分母是否存在和明细是否与汇总一致。

## 工作区中的辅助页面

以下 H16–H22 的独立页面操作均未测。前轮看过聊天内工具命令和参数详情，尚无法据此认定有可交互终端或真实文件树。Studio 当前没有这些页面的业务接线，表明需要补齐的契约，具体取舍取决于目标产品范围。

<a id="H16"></a>

### H16 文件树、差异与交付物

**源码。** [工作区文件树](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-files/src/client/workspace-tree.ts)、[命中树](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-files/src/client/search-tree.ts) 和[交付物](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-deliverables/src/client/PresentedFileCard.tsx) 各自有选择和导航语义。[改动列表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-deliverables/src/client/ChangedFiles.tsx) 引用[差异数据](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-deliverables/src/client/changes-diff.ts)。[右栏服务](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-right/src/client/service.ts#L1-L32) 的全局命令作用在屏幕当前会话，页签自己的回调作用在该页签所属会话。Studio [附件候选](../../examples/workbench/src/ChatInput.kt#L29-L42) 的几个固定名称无法证明文件存在，更无法证明已交付。

**验收。** 在 A 中展开目录并搜索，打开命中，再打开同名文件的两个改动版本。比较基线、路径、行号和内容，覆盖删除文件。切到 B 再让 A 的请求返回，B 的页签和滚动不能移动。参考[树结构用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-files/tests/workspace-tree.client.spec.ts)和[差异缓存的命中、缺失、失败重试与释放](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-deliverables/tests/changes-diff.client.spec.ts)。

<a id="H17"></a>

### H17 终端、浏览器与文档预览

**源码。** [终端](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-terminal/src/client/terminal.tsx) 和[恢复入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-terminal/src/client/TerminalRecovery.tsx) 处理交互会话。[浏览器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-browser/src/client/definition.tsx) 依赖桌面宿主，见[装配条件](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/web-app/cordis.patch.yml#L309-L327)。[文档预览入口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-documentpreview/src/client/index.ts) 区分 HTML、PDF、Office、Markdown、代码与文本。Studio 命令输出只是卡片内的阅读内容。

**验收。** 三类面板各打开两页，拖窄、切换、关闭当前页再重开，检查[焦点回落](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-right/tests/close-focus.client.spec.ts)和[浏览器资源销毁](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-browser/tests/electron-lifecycle.client.spec.ts)。终端断开后检查会话标识和恢复入口。文档中混用损坏的 [frontmatter](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-sidebar-documentpreview/tests/markdown-frontmatter-fallback.client.spec.tsx)、大文件、外部引用，检查降级、内存释放和宿主访问边界。

<a id="H18"></a>

### H18 目标、计划、待办与工作流

**源码。** [GoalBar](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-goal/src/client/GoalBar.tsx) 显示会话目标，[PlanCard](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-plan/src/client/PlanCard.tsx) 表示计划，[审阅面板](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-user-questions/src/client/PlanReviewPanel.tsx) 处理用户反馈。[TodoPanel](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-conversation/src/client/skeleton/TodoPanel.tsx) 表示当前工作项，[工作流定义](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workflow-run/src/client/workflow-definition.ts) 支撑执行视图。Studio 的展示进度和一次性批准仅能表达少数状态。

**验收。** 在一个会话放入修订前后的两版计划，拒绝旧版，打开新版审阅，返回历史。检查版本对应、焦点、草稿和已经答复的只读状态。工作流中检查失败节点、尚未执行的步骤、目标状态与待办完成数分别可追溯。参考[审阅](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-user-questions/tests/plan-review-panel.client.spec.tsx)和[工作流](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-workflow-run/tests/workflow-run.client.spec.tsx)用例。

<a id="H19"></a>

### H19 子代理与团队

**源码。** [子代理视图](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-subagent/src/client/index.ts)、[团队看板](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-agent-team/src/client/TeamBoard.tsx) 和 [SDK 通知](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L161-L190) 使用不同层面的身份。父子会话关系、任务所属和工具调用的嵌套需要分开存储。Studio 的缩进只证明层级可视，当前无法从子项跳到独立历史。

**验收。** 两个同名子代理分别阻塞和结束，父会话仍活跃。检查跳转后再返回的选中项。加入删除标记、重排和迟到的完成通知，参照[看板用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-agent-team/tests/team-board.client.spec.tsx#L112-L209)检查单项展开、顺序、过滤和阻塞标识。缺少终态通知时需查询状态，不得直接显示完成。

<a id="H20"></a>

### H20 后台任务、调度与投递

**源码。** [活动任务](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-jobs/src/client/JobListAction.tsx#L332) 以会话为范围，另有[计划任务管理](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-schedule/src/client/TaskManagerPage.tsx)与[投递记录](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-schedule/src/client/DeliveryHistory.tsx)。Studio 只能停止当前模拟回复。停止生成、停止指定后台进程、暂停下一次定时触发属于不同操作。

**验收。** [任务浮层用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-jobs/tests/job-list-action.client.spec.tsx)给出可移植细节。宽屏悬停时跨越触发器与浮层间隙应保持展开，点击固定后离开仍可确认停止，紧凑模式用点按，键盘下箭头进入，Esc 关闭并释放输出订阅。另测[定时规则](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-schedule/tests/task-cron.client.spec.ts)、[任务列表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-schedule/tests/task-manager-page.client.spec.tsx)和[投递](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-schedule/tests/delivery-history.client.spec.tsx)。同一任务两次运行只让一次投递失败，核对执行 ID、投递 ID 和各自错误。

<a id="H21"></a>

### H21 插件、市场与 MCP

**源码。** [宿主插件管理器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/boot/plugin-manager/src/index.ts) 与[管理页](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-plugin-manager/src/client/index.ts#L146-L175)、[安装清单](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings-plugin-inventory/src/client/index.ts)、[入口定制](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-entry-customization/src/client/index.ts)各有职责。[发现页](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-plugin-market/src/client/DiscoverSection.tsx)需查[当前装配](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/web-app/cordis.patch.yml#L339-L347)及[实验市场包](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/experimental/plugin-market-bundle/package.json)。[MCP 管理器](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/mcp/mcp-manager/src/index.ts) 又有远端工具发现与连接生命周期。不能从仓库有市场代码推断用户可以安装任意插件。

**验收。** Studio 先用两个受控、同名不同来源的工具验证扩展注册。关闭一个来源后，未发草稿提示引用失效，旧记录保留可读结果，新请求无法使用已撤回的工具。启动失败、配置保存失败、服务离线分别提示。检查重复装载、版本冲突及卸载释放，参考[配置记录测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-plugin-manager/tests/config-ledger.client.spec.ts)。通用 UI 仅暴露渲染扩展点，插件执行权限由宿主管理。

<a id="H22"></a>

### H22 设置、反馈与隐私

**源码。** [配置镜像](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings/src/client/settings-mirror.ts)和[配置表单](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings/src/client/config-form.ts)服务于[常规](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings-general/src/client/index.ts)、[模型](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings-models/src/client/index.ts)、[会话日志](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings-session-log/src/client/index.ts)等设置。另查[装配表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/bundle/web-app/cordis.patch.yml#L464-L486)、[敏感信息遮盖](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-secret-mask/src/client/index.ts)及[消息反馈](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-message-feedback/src/client/index.ts)。Studio [本地页面设置](../../examples/workbench/src/App.kt#L73)无法验证配置被后端实际采用。

**验收。** 写入无敏感性的测试配置，在另一个页面修改，再令原提交失败，检查脏值、冲突与回读，参考[镜像](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings/tests/settings-mirror.client.spec.ts)和[表单](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-settings/tests/config-form.client.spec.ts)。用虚构标记检查展示、复制、日志、反馈预览四条路径是否泄漏。测试不实际外发反馈。


## 协议、可移植性与验证边界

<a id="H23"></a>

### H23 连接、持久化、重连与 SDK

**实机。** 本轮能从原有会话进入轨迹并查用量。未测强制断开、进程崩溃及并发恢复。界面能重开历史只证明历史可读，无法证明每个增量已落盘。

**源码。** 原版桌面会话控制器和公开 SDK 是两套入口，不能假定它们的事件粒度相同。

| 数据通道 | 关键行为 | Studio 需要能发现的错误 |
| --- | --- | --- |
| [连接层](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/connection/src/client/connection.ts#L185-L254)与[历史窗口](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/client/sessions/session.ts#L440-L489) | 连接重试与会话打开代次分别管理。分页结果还要匹配历史边界 | 先读 A，断开后切至 B，A 的快照迟到。不得覆盖 B 的草稿、未读数或当前工具详情 |
| [暂态模型帧](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/assistant-stream.ts#L36-L91) | 连续 revision 代表该流的帧顺序。start 把 attemptId 及起点 startedAfterSeq 关联起来，chunk 还要匹配递增 index。缺口会使当前累积失效 | 在重试的相同轮次中混入旧尝试末尾，或漏一段中文。不可直接拼接，回到可验证的基线 |
| [客户端合并](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/src/client/sessions/assistant-stream.ts#L24-L46) | 历史与实时覆盖层分开。结束、持久记录到达、步骤结束各有时机。[上游用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/api/session-controller/tests/assistant-stream.client.spec.ts#L108-L232) 包含成功、放弃、重复结算和索引错位 | 同一回复先实时再历史仍只出现一份。失败的预览不能在重连后成为成功回复 |
| [JSONL 存储实现](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/session/session-persistence-jsonl/src/storage.ts#L1-L36) | 每个会话在进程中只有一个活动写入者。写入有顺序与缓冲。该实现只是可选存储之一 | 明确分别记录 UI 已显示、宿主已接收、可从历史读回三种证据。模拟存储失败与进程重启，复核最终序列和未保存状态 |

**公开 SDK 接入可行性。** [协议声明](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L1-L116) 使用标准输入输出上的逐行 JSON-RPC。初始化指定工作目录、提供方、模型与可选推理强度等参数，显式协商审批与结构化提问。SDK 的图片输入可带编码数据和类型，展示名称不构成文件授权。

1. 普通消息走 `session/prompt`，入队回执含 messageId。要通过原生指令入口则看 `session/query`。指令通知可以先于响应到达，按 commandId 等待 `session.query.completed`。不能用一次调用返回推断整轮结束。
2. [方法表](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/protocol/src/types.ts#L138-L242)另列恢复、等待、工作目录读写和关闭。通知中的 `session.event` 可能属于运行时内其他会话。按 sessionId 分流，并校验子会话关系。子代理远程运行没有同等的 finished 通知保证。
3. 宿主反向收到审批时，callId 可能缺失。用 RPC 请求标识区分同时出现的同名工具。问答另有 requestId 及取消通知。审批一次生效，关闭问答不能转成批准。参考[审批并发用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/server/tests/approval.spec.ts#L81-L103)。
4. 此版本的方法和通知表未声明桌面控制器那套逐块模型帧或独立的 `session/cancel`。[SDK 客户端的生命周期说明](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/client/src/client.ts#L180-L194)明确指出，客户端请求超时后服务端仍可继续运行。单独结束等待不能作为停止成功的证据。若以此 SDK 起步，先交付可核验的消息、历史与回执，实时帧和中断须独立验证可用通道及其兼容成本。

**协议复核。** [恢复用例](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/sdk/server/tests/resume.spec.ts#L179-L195)中恢复返回空对象，旧事件不会随之重发。冷启动还需要独立的历史来源。持久序号可从零开始，显示层临时序号可含小数，二者均需在进入 KtPane 有序缓冲前确定映射。审批的取消与拒绝需单独表示。具体对照见 [T06](05-feasibility.md#T06)。

**Studio。** 当前 [replay.rs](../../examples/workbench/replay.rs#L1) 和 [Replay.kt](../../examples/workbench/src/Replay.kt#L17-L30) 能检查本机消息往返。下一次验收至少记录会话、消息、尝试、步骤、事件序号、调用及回执关联，回放时保留原始次序和缺失字段。以最终历史、实时投影和重开投影是否一致判定。纯计时器演示无法覆盖这一层。

<a id="H24"></a>

### H24 实验扩展与平台差异

**源码，未测。** [语音输入](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/experimental/client-ui-voice-input/src/client/VoiceInput.tsx) 涉及[系统麦克风许可](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/microphone-permissions.ts)。[Forge](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/experimental/forge/src/index.ts) 组合代码托管提供方和变更请求状态，[LiveShare](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/experimental/liveshare/package.json) 区分查看、限定写入、分叉和附件开关。[浏览器操作](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/browser-use/browser-use/package.json)和[计算机操作](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/computer-use/computer-use/package.json)需要区分展示、连接、授权和实际执行。平台还涉及 [Windows 窗口布局](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/apps/desktop/src/windows-layout.ts)。

Studio 暂无这些集成。先检查扩展关闭时没有悬空入口，拒绝系统权限时草稿与焦点保留，失效连接可撤销，平台不支持时明确说明范围。macOS 走查无法验证 Windows 或 Linux 的输入法、标题栏、原生视图叠放和权限。平台、提供方、插件及测试支持项目在附表单列，实验能力不计入默认桌面能力。

## 如何用一次任务验证多个组件

将原版空目录的两轮会话作为最小参照，另建可重复的隔离样本。参照保存公开可核对的数值和动作，样本使用合成数据。两类证据分开记录。可借鉴上游的[模拟模型服务](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/test-support/llm-mock-server/package.json)、[模型回放](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/test-support/llm-replay/package.json)与[会话快照](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/test-support/session-snapshot/package.json)。

| 顺序 | 检查面 | 何时判失败 |
| --- | --- | --- |
| 1 | H02、H03、H05–H09 选择目录，引用同名文件之一，添加一张图，先拒绝入队再重试 | 丢草稿，引用只有名称，图文重排，模型或权限只改了菜单 |
| 2 | H10–H13、H23 两次同名调用，中间插入审批，上滚并断连，恢复后拒绝 | 阅读位置跳底，提交两次，请求错配，已拒绝仍执行，丢帧被静默拼接 |
| 3 | H04、H14–H17 从工具定位到轨迹再回到原行，检查原始参数、结果、文件版本和用量 | 仅同名匹配，焦点或层级错误，虚构时间和用量，文件版本串会话 |
| 4 | H01、H18–H24 重开，检查项目启用的扩展、任务状态与退化路径 | 使用静态成功替代未知状态，插件退出后仍可越权触发，重启后状态错误 |

通用 KtPane UI 适合承担焦点、浮层、锚定滚动、可访问树、富文本和有选择状态的时间轴。AI 扩展负责将同一事件记录投影为对话、工具、待审和轨迹。Studio 处理路由、草稿与任务编排。宿主适配器对进程、权限、文件、持久化和协议版本负责。四层都要能独立注入失败，才能分辨控件错位、事件错配、宿主拒绝和上游不支持。
