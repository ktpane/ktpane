# KtPane 组件差距与参考案例

2026-12-19 · [版本路线与验收](roadmap.md) · [架构审查](architecture-review.md) · [逐组件历史走查](component-audit.md)

**下一批优先补齐现有交互，先验证五个新增控件候选。** 每个候选都要在两个场景复用，证明值得加入核心库。只服务单个流程的先交付可复制区块。文中的新名称仅用于标识候选，不代表已实现或已确定公开接口。

## 目录到底覆盖了什么

| 本次核对范围 | 结果 | 代表的含义 |
| --- | ---: | --- |
| [PanelUI Web](https://panelui.dev/docs/web/components) 的通用控件和图表 | 72 + 21 | 与[现有映射](../website/comparison.py#L5)逐项比对，去掉 Updated、Alpha 等状态标记后，目录名都能找到映射 |
| [shadcn/ui 主目录](https://ui.shadcn.com/docs/components) | 66 | 主目录名全部有映射，独立的 AI Elements、Blocks 和接入工具另算 |
| 合并两个来源 | 159 条映射 → 126 个不同本地 ID | 同一 Kotlin 控件可承担两套目录的相近任务。`PaneMarker` 等还存在语义差异 |
| KtPane 本地目录 | 159 个 ID，官网 23 个展示分组，Showcase 源码 22 个示例组 | 另 33 项没有上面两张表的直接引用，例如 `PaneScaffold`、`PaneDocumentTabs`、`PaneMultiSplit`、`PaneTree`。不能据此断言它们都是独有能力 |
| 官网预览 | 159 默认 + 159 用法 + 340 场景 = 658 | 同一控件可有多个场景。此数不表示通过了 658 次操作回归 |

统计来自官网公开目录、[Showcase 控件清单](../templates/showcase/webApp/src/App.kt)、[网站数据](../website/data)和 [check.py](../website/check.py#L99)。本次比对名称、文档和关键实现。交互证据来自已有[走查](component-audit.md)，未在同一环境重测全部竞品。PanelUI App 与 shadcn/ui AI Elements 只选取对桌面开发有价值的样例，不计入上表。

## 哪些优秀案例值得移植

| 案例 | 值得学习的具体做法 | 在 KtPane 的落点 |
| --- | --- | --- |
| PanelUI Web 的 [Composition](https://panelui.dev/docs/web/composition)、[Command](https://panelui.dev/docs/web/components/command) 与 [Combobox](https://panelui.dev/docs/web/components/combobox) | 行为与外观分离，触发器可组合。搜索命令和选值列表的任务不同 | 焦点、关闭、可见项和键盘游标在内部共用。Compose 用内容插槽、状态对象和 Modifier，保留命令执行与选择的不同语义 |
| PanelUI 的 [Field](https://panelui.dev/docs/web/components/field)、[主题](https://panelui.dev/docs/web/theme) | 标签、描述、校验消息有明确关联，主题包含语义色 | 在现有 `PaneColors` 和 `PaneMetrics` 上补成功、警告、信息、聚焦和禁用状态。保留调用方主题，错误提示对读屏可见 |
| PanelUI 的 [App ScrollHeader](https://panelui.dev/docs/components/scroll-header) 和 [Web ScrollHeader](https://panelui.dev/docs/web/components/scroll-header) | 在容器内组合标题和滚动内容，App 版本明确可用高度和滚动子项 | 为工作区定义谁拥有垂直滚动。普通正文和虚拟列表各演示一次，侧栏分隔线按父容器高度绘制 |
| shadcn/ui 的 [Data Table](https://ui.shadcn.com/docs/components/base/data-table)、[Sidebar](https://ui.shadcn.com/docs/components/base/sidebar) 与 [Blocks](https://ui.shadcn.com/blocks) | 由基础部件组织出带列管理、导航和操作的页面，可从成品追到源码 | 控件只承担可复用交互。筛选条件、批量操作与页面布局留在 Dashboard、文件浏览等区块 |
| shadcn/ui 的 [Registry Item](https://ui.shadcn.com/docs/registry/registry-item-json) 和 [CLI](https://ui.shadcn.com/docs/cli) | 区块声明文件和依赖，安装前可查看差异 | 优先将已有配方编进离线清单，复用升级的写入计划。保留 `ktpane add clipboard` 的权限语义。复制区块不自动扩大权限 |
| Compose 的 [状态提升](https://developer.android.com/develop/ui/compose/state-hoisting)、[惰性集合](https://developer.android.com/develop/ui/compose/lists)和 [CMP 自适应布局](https://kotlinlang.org/docs/multiplatform/compose-adaptive-layouts.html) | 状态放在最近的共同使用者，按可见区渲染，随可用宽度调布局 | 查询和选中项由调用方持有，拖动瞬态留在控件。按局部宽度重排，分栏切换后草稿和选区仍属于原文稿 |
| [Reply 邮件应用](https://github.com/android/compose-samples/tree/main/Reply) 和 [KotlinConf App](https://github.com/JetBrains/kotlinconf-app) | 前者展示列表详情与自适应导航，后者提供真实 Kotlin 应用及 Web/Wasm 运行入口 | 用 Notes 验证完整编辑流程，用日程列表验证同一工作区能服务另一种业务。参考交互和工程拆分，继续使用现有工具链。Android 专用能力需在 Wasm 验证 |
| Tauri [原生菜单](https://v2.tauri.app/learn/window-menu/)、[窗口恢复](https://v2.tauri.app/plugin/window-state/)、[全局快捷键](https://v2.tauri.app/plugin/global-shortcut/)与[官方插件仓库](https://github.com/tauri-apps/plugins-workspace) | 菜单事件、窗口状态和系统热键由宿主提供。原生菜单有平台差异 | 命令由应用定义，页面显示和宿主菜单都转交同一命令。默认仅页面快捷键，系统注册按需启用。窗口大小及位置与应用草稿分开持久化 |
| shadcn/ui 的 [AI Elements](https://ui.shadcn.com/docs/ai-elements) | 用消息、滚动区和步骤记录组合工具调用、引用和确认 | 先验证连续流式内容、工具确认与来源定位，再决定哪些行为值得成为独立控件。网络和模型协议留给应用 |

## 五个真正缺少的控件候选

当前 159 项中没有下列独立入口。按用户任务判断缺口，并列出能够复用的现有能力。

| 候选及优先版 | 现有基础和差距 | 两个使用场景 | 最小验收 |
| --- | --- | --- | --- |
| `PaneNumberField` · 1.2 | [Stepper](../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L90) 是整数步进，[CurrencyInput](../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L66) 有金额语义。缺一般数值的编辑与提交。参照 [PanelUI NumberInput](https://panelui.dev/docs/components/number-input) | 设置字号、检查器坐标 | 能暂存负号和小数，粘贴、精度、步长、边界、失焦提交、Esc 还原均明确。只有合法提交改变业务值 |
| `PaneShortcutRecorder` · 1.3 | `PaneKbd` 用于展示，[AppShortcuts](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Interactions.kt#L72) 在页面内注册。缺按键录制及冲突提示 | Notes 命令、自定义工具栏 | 区分 Ctrl 与 Cmd，冲突时不静默覆盖，支持取消、重置、组词过滤。控件本身不注册系统热键 |
| `PaneMarkdownView` · 1.4 | `PaneText`、`PaneCodeBlock` 可组合，缺共享的富文本阅读与选择。参照 [PanelUI MarkdownEditor](https://panelui.dev/docs/components/markdown-editor) | Notes 阅读、消息正文 | 先覆盖标题、段落、代码、列表、链接、复制。原始 HTML 不执行，远程资源和开链接由应用决定。长文本可选择，跨块滚动稳定 |
| `PaneDiffView` · 1.4 候选 | 有代码块和分栏，缺行级对照、变更定位和窄窗单栏。先在 Notes 做只读配方 | 文稿冲突、升级内容预览 | 中文、长行、插入删除、空文件与换行风格均可辨。可跳转上下一处，颜色之外有符号和文字。差异计算独立，控件不写文件 |
| `PaneFileDropZone` · 1.6 | `PaneAttachment` 负责显示，`PaneSortable` 负责应用内排序。缺外部文件拖入和键盘替代。参照 [PanelUI FileUpload](https://panelui.dev/docs/components/file-upload) | 打开文稿、添加消息附件 | 区分悬停、拒绝、取消、重复和部分失败。浏览器可降级为选择按钮。真实文件由 SDK 授权，不把任意路径交给页面，上传由应用完成 |

## 已有控件需要补到什么程度

| 里程碑 | 当前能力 | 具体缺口与验收 |
| --- | --- | --- |
| M1 | `PaneNoticeQueue` 与 `PaneNotification` | 同文案通知保留独立撤销。短时提示 `PaneToastHost` 保持独立。两个文件删除后分别撤销，不能恢复错文件。见[审查 A5](architecture-review.md) |
| M1–M2 | `SplitPane`、`PaneScaffold`、`PaneMultiSplit`、`PaneDrawer` | 统一分隔条输入和还焦。短侧栏、长正文、反向内容和父容器动态增高均测整高边线。拖后输入中文、Esc、重开与减少动效可验证 |
| M2 | `PaneMenu`、`PaneContextMenu`、`PaneMenubar`、`PaneSelect`、`PaneCombobox` | 覆盖全禁用、空结果、RTL、输入法、嵌套 Esc、退出时中断及触发器被移除。键盘行为参考 [组合框](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/)和[模态对话框](https://www.w3.org/WAI/ARIA/apg/patterns/dialog-modal/) |
| M2 | [PaneForm](../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L50) 已有异步校验和提交保护，字段使用 TextFieldState | 扩展成文本、日期、开关、选择器混排。字段用稳定标识，错误跳转到首个无效项。异步结果不能覆盖后来修改的值。旧文本表单继续编译 |
| M2 | `PaneTheme`、`PaneIcon`、`PaneChip`、`PaneRadioGroup`、`PaneAvatarGroup` | 建立语义颜色和可复用图标按钮的尺寸、点击、焦点、危险态、读屏名称。保留现有头像重叠和居中回归，不为每一种圆形控件新建实现 |
| M3 | [PaneTree](../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L185) 有层级导航，[PaneSelectionMode](../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt#L52) 负责选择 | 加有界虚拟行、惰性加载、稳定 ID、区间选择与焦点祖先回退。1 万节点时组合行数随视口变化。参考 [Tree View](https://www.w3.org/WAI/ARIA/apg/patterns/treeview/) |
| M3 | `PaneDocumentTabs`、`PaneCommand`、`PaneCommandDock`、`PaneToolbar` | 保留已有脏标记，补同名区分、关闭其他、重新打开、溢出和重排。菜单、键盘、面板共享命令 ID、可用状态与执行回调。一次动作只能执行一次 |
| M3 | `PaneList`、`PaneGrid`、`PaneScrollHeader`、`PaneBreadcrumb` | 列表和网格已有外部滚动状态，补按文稿恢复锚点、折叠层级和按稳定键回到当前项。滚动标题可跟随调用方的惰性列表，避免套两层同方向滚动 |
| M4 | [PaneDataTable](../kotlin/ktpane-ui/src/dev/ktpane/ui/DataTable.kt#L29) 有本地筛选、排序、单选和 LazyColumn | 提供受控查询、列宽和可见性、内容插槽、分页、多选、批量操作与单元格提交。十万行数据先测渲染规模，再单测筛选和排序。`PaneTable` 保持简单 |
| M4 | 22 项本地图表入口含 `PanePlot` 与 `PaneDonutChart` | 统一明细表、读数、空态、缺失值与高亮索引。窄窗退回表格也要惰性加载。验证 1 万点悬停、缩放和键盘定位，再决定是否加新图种 |
| M4–M6 | [PaneMessageScroller](../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L117) 有显式跟随和跳转，当前用尾项键触发，容器写有 274 dp 高度上限 | 新增正文插槽和可配置视口。同一消息 ID 连续增长时底部用户跟随，上翻阅读时保持锚点，加载历史保持视野。测试中文分段和长代码块 |
| M5–M6 | `PaneTrace`、`PanePrompt`、`PaneCitations`、`PaneQuestionnaire` | 用同一事件顺序还原请求确认、执行、失败、重试和引用。先交付组合区块。`PaneMarker` 是[文字匹配高亮](../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L198)，[shadcn Marker](https://ui.shadcn.com/docs/components/marker)承担对话状态，适合用图标和文字另组一行 |

## 哪些先做成区块或宿主能力

| 任务 | 首选落点 | 何时再提为公共控件 |
| --- | --- | --- |
| 偏好设置、筛选与属性编辑 | 扩展现有 [Preferences](../website/recipes/Preferences.kt)、[Dashboard](../website/recipes/Dashboard.kt) 和 `PaneInspector` | 两个页面出现相同的字段分组、错误跳转或筛选条件编辑时，提取对应行为 |
| 完整文件管理、最近打开、冲突对照 | 扩展 [FileExplorer](../website/recipes/FileExplorer.kt) 与 [EditorPreview](../website/recipes/EditorPreview.kt) | 文件模型、保存冲突归应用。复用稳定的树、标签、差异视图 |
| 图像查看、头像裁切、首次引导 | [ImageViewer](https://panelui.dev/docs/components/image-viewer)、[Tour](https://panelui.dev/docs/components/tour) 作为候选参考，先写只读示例 | 有两处真实用途，再处理缩放、旋转、锚点滚动和失焦。相机、地图和移动手势先不排入主线 |
| 系统菜单、托盘、标题栏拖动、窗口恢复、系统分享、全局快捷键 | Tauri 插件和 SDK，UI 只提供入口、状态与降级 | 原生授权、事件取消、窗口隔离都通过后才扩展。`PaneShareSheet` 的回调不等于系统分享 |
| 区块安装和更新 | CLI 与官网先共用离线索引，声明源文件、依赖、许可、兼容范围和写入目的 | 先发三份区块，确认使用者有独立更新需求后再评估远程索引。下载的代码不自动执行，权限变更单列 |

## 每个控件何时算完成

1. **能运行**　目录、详情、Showcase 使用同一个稳定 ID 和示例版本。预览回报真实场景 ID。复制出的完整示例带依赖和导入，在干净工程编译。所有公开重载的参数和版本可查。
2. **能操作**　逐项注明适用的正常、禁用、空、加载、失败、取消、恢复和快速重复操作。记录键鼠、Tab 顺序、键盘退出和焦点归还。输入类另测拼音逐字、换行首字、选区替换与候选定位。
3. **能适应尺寸**　保留 320 × 568、768 × 480、1280 × 800 三档，另测各自断点前后 1 dp、横向及纵向拖动、短内容和长内容互换、内嵌容器与 RTL。检查分隔线和容器的上下边界，不能靠固定高度遮盖。关键图标保留 1、1.25、1.5、2 倍缩放下的中心测量。
4. **能解释交互**　校验焦点角色、选中、名称、错误、动态状态及禁用原因。动效需要中间帧、快速反向、焦点变化、减少动效及稳定结束帧。现有[测量方法](component-audit.md#检查方法)与真实 WebView 验证分列。
5. **能长期维护**　每项标出适用平台、最小版本、依赖、受控状态及降级。复杂集合记录数据规模、渲染行数与性能。每次曾经修过的可复现错误都留一个失败样本。官网当前 101 项复用同一段通用键盘说明，优先补树、菜单、分栏和表格各自真实操作。

每轮对外报告分别列目录项、可运行示例、具备专项行为回归的组件和各真实平台已通过项。未知记为未验证，不以目录数量推断质量。
