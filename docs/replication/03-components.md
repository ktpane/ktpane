# 03 附表 · 167 个公共 UI 入口的逐项审查

[审查结论与边界](03-ktpane.md) · [180 个签名与调用点](03-signatures.tsv) · [文件与辅助声明](03-sources.md)

编号 C001–C159 对应本次官网目录顺序。C160–C167 是其他公共组合函数。每行给出本次源码判断和下一次需要故意尝试的边界条件。末列均为待执行的验收设计，不代表已通过。

**如何读表**　点击函数旁的文件和行号查看实现。预览数字链接到目录的 JSON 来源，数字包括默认示例、基础用法和额外样例。引用列展示两套工作台对应源码文件中的直接调用点数。F 是 Feed 系列，S 是 Chat 系列，X 是共享与测试入口，短横线表示这三组中没有检出直接调用。模板、配方的调用位置与重载全文见签名表。

**处理意见**　「复用」优先接入现有能力。「保留」沿用独立职责。「约束」在调用侧显式处理输入或作用域限制。「优先复测」表示先复现高风险情形。「兼容」保留旧调用的同时检查新旧语义。「收敛」提取公共行为，保留不同交互策略。「扩展」补齐入口或配套模块。分类不表示严重度。

## 基础与主题

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C001"></a>C001 `PaneButton` [Controls·60](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Controls.kt#L60) | [7](../../website/data/controls.json#L2) | F12 S3 X2 | 保留 | 四种按钮样式，只有文字主体 | 禁用时按空格及点击均无回调，危险动作与普通动作有清晰差别 |
| <a id="C002"></a>C002 `PaneText` [Controls·29](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Controls.kt#L29) | [4](../../website/data/controls.json#L46) | F30 S29 X12 | 扩展 | 纯字符串、按行省略，缺实体目标和跨块复制 | 相同昵称关联不同对象，复制跨提及和链接时保留原文 |
| <a id="C003"></a>C003 `PaneBadge` [Collections·88](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L88) | [4](../../website/data/controls.json#L103) | F1 | 保留 | 短标签，未定义动态计数播报 | 计数从 9 变 100 时相邻操作仍可点 |
| <a id="C004"></a>C004 `PaneCard` [Controls·46](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Controls.kt#L46) | [4](../../website/data/controls.json#L76) | F1 S2 | 保留 | 统一圆角、裁剪与内边距，内容自己负责交互 | 内外层同时可点时只触发内层动作 |
| <a id="C005"></a>C005 `PaneTheme` [Theme·69](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Theme.kt#L69) | [4](../../website/data/controls.json#L129) | F1 X1 | 复用 | 颜色和动效环境已共享，示例仍有硬编码状态色 | 切主题后错误、禁用和选中三态均可辨 |

## 输入与选择

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C006"></a>C006 `PaneTextField` [Controls·113](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Controls.kt#L113) [Controls·136](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Controls.kt#L136) | [4](../../website/data/controls.json#L156) | X1 | 兼容 | 状态版与字符串版并存，优先状态版保留组词 | 外部同步发生在组词末尾，核对选区和撤销 |
| <a id="C007"></a>C007 `PaneTextArea` [PaneTextArea·24](../../kotlin/ktpane-ui/src/dev/ktpane/ui/PaneTextArea.kt#L24) | [4](../../website/data/controls.json#L187) | X1 | 复用 | 暴露根坐标系光标，系统候选窗需单测 | 拖动分隔条后在新行逐键拼音，在右下角观察原生候选 |
| <a id="C008"></a>C008 `PaneCheckbox` [Selection·60](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L60) | [4](../../website/data/controls.json#L216) | — | 保留 | 布尔选择，没有部分选中态 | 点标签和方框各切换一次，禁用不变 |
| <a id="C009"></a>C009 `PaneSwitch` [Selection·91](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L91) | [4](../../website/data/controls.json#L245) | X1 | 复用 | 受控布尔开关，偏好持久化由调用方负责 | 切主题后焦点不丢，按键与指针得到一致结果 |
| <a id="C010"></a>C010 `PaneRadioGroup` [Selection·139](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L139) | [4](../../website/data/controls.json#L274) | — | 优先复测 | 标签按索引选中，数据重排须重新映射 | 分数密度采样内外圆同心，方向键后焦点与选择一致 |
| <a id="C011"></a>C011 `PaneSelect` [Overlays·170](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L170) | [4](../../website/data/controls.json#L302) | — | 约束 | 要求选中索引有效，仅适合小集合 | 清空选项时调用层提供空态，恢复后不误选第一项 |

## 导航与集合

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C012"></a>C012 `PaneTabs` [Selection·131](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Selection.kt#L131) | [4](../../website/data/patterns.json#L2) | — | 复用 | 已有方向键选择，Studio 重写了标签逻辑 | 对话切轨迹用方向键可达，返回保持工具与滚动 |
| <a id="C013"></a>C013 `PaneList` [Collections·24](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L24) | [4](../../website/data/patterns.json#L30) | F3 S1 | 复用 | 惰性可见行，调用方提供稳定键和状态 | 头插与媒体迟到一起发生，原条目键及偏移不变 |
| <a id="C014"></a>C014 `PaneListItem` [Collections·58](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L58) | [4](../../website/data/patterns.json#L60) | F1 | 保留 | 标签和可选副标题，动作绑定整行 | 同名不同行点第二项，检查业务 ID |
| <a id="C015"></a>C015 `PaneGrid` [Collections·39](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L39) | [4](../../website/data/patterns.json#L89) | — | 复用 | 自适应列数和外部滚动状态 | 由四列改两列再还原，选中图片不能串位 |

## 提示与反馈

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C016"></a>C016 `PaneProgress` [Collections·76](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Collections.kt#L76) | [4](../../website/data/patterns.json#L120) | — | 约束 | 非有限值按零处理，未知进度宜单列 | 未知值用等待指示，实际 0 与 100% 可区分 |
| <a id="C017"></a>C017 `PaneTooltip` [Overlays·243](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L243) | [4](../../website/data/patterns.json#L146) | — | 优先复测 | 悬停说明需配合菜单层级处理 | 提示出现后点击下层按钮，关弹层不残留提示 |
| <a id="C018"></a>C018 `PaneDialog` [Overlays·298](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L298) [Overlays·312](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L312) | [4](../../website/data/patterns.json#L173) | F3 S1 X1 | 兼容 | 布尔开关版提供还焦，条件挂载版本生命周期不同 | 编辑器上叠二次确认，Esc 只关一层，焦点回原入口 |
| <a id="C019"></a>C019 `PaneToastHost` [Overlays·396](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L396) | [4](../../website/data/patterns.json#L203) | F1 | 保留 | 单条消息超时重置，需要队列时看 C100 | 连续同文提示按最后一次重新计时 |

## 自适应布局

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C020"></a>C020 `SplitPane` [SplitPane·82](../../kotlin/ktpane-ui/src/dev/ktpane/ui/SplitPane.kt#L82) | [5](../../website/data/patterns.json#L230) | X1 | 复用 | 两栏受控比例，拖动与 IME 共用恢复入口 | 拖动中收窄后还原宽度，不覆盖偏好或吞首字 |
| <a id="C021"></a>C021 `AdaptivePane` [AdaptivePane·17](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L17) | [5](../../website/data/patterns.json#L267) | — | 约束 | 按有界容器分档，默认 600 与 960 dp | 嵌套在分栏中跨过两个断点各 1 dp |
| <a id="C022"></a>C022 `PaneScaffold` [AdaptivePane·50](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L50) | [5](../../website/data/patterns.json#L300) | — | 收敛 | 可拖三栏，内置 680 与 920 dp，和 C160 共用分配规则可减重复 | 导航展开再缩窄，主栏仍有可读宽度且旧偏好保留 |

## 多面板布局

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C023"></a>C023 `PaneDrawer` [Panels·28](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Panels.kt#L28) [Panels·96](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Panels.kt#L96) | [6](../../website/data/panels.json#L2) | S1 | 兼容 | 页眉、说明、正文滚动、底栏及旧位置参数 | 动画中途反向，短窗仍能触及关闭和最后动作 |
| <a id="C024"></a>C024 `PaneMasterDetail` [Panels·104](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Panels.kt#L104) | [4](../../website/data/panels.json#L48) | — | 约束 | 紧凑模式选择及后退由页面负责 | 窄屏详情返回同一条，放宽后列表位置未变 |
| <a id="C025"></a>C025 `PaneMultiSplit` [Panels·128](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Panels.kt#L128) | [4](../../website/data/panels.json#L78) | — | 复用 | 三段比例和最小尺寸限制，要求双向有界 | 横竖两种拖动后继续组词，最小尺寸不挤没中心 |

## 操作与表格

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C026"></a>C026 `PanePopover` [Actions·22](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L22) | [4](../../website/data/actions.json#L2) | — | 复用 | 锚点式可聚焦内容，持久编辑值须外置 | 贴近窗口底边弹出，输入后点外部再开保留草稿 |
| <a id="C027"></a>C027 `PaneMenu` [Actions·82](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L82) | [4](../../website/data/actions.json#L31) | S2 | 复用 | 组、危险操作、快捷键提示，命令需单独注册 | 禁用项不可触发，过滤后回调映射原下标 |
| <a id="C028"></a>C028 `PaneCommand` [Actions·151](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L151) | [4](../../website/data/actions.json#L64) | — | 收敛 | 外控开关与内置命令过滤，和 C116 共享键盘行为可减重复 | 中文候选确认不执行命令，二次回车仅触发一项 |
| <a id="C029"></a>C029 `PaneFormField` [Actions·269](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L269) | [4](../../website/data/actions.json#L96) | — | 保留 | 调用方提供错误与帮助文字，验证在外层 | 从错误恢复后帮助文字可见，必填说明能读出 |
| <a id="C030"></a>C030 `PaneDataTable` [DataTable·41](../../kotlin/ktpane-ui/src/dev/ktpane/ui/DataTable.kt#L41) | [4](../../website/data/actions.json#L128) | — | 复用 | 行键、过滤、列比较器，默认按显示文本排序 | 2 与 10 数值排序正确，筛选后选中仍指原记录 |

## 可视化

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C031"></a>C031 `PaneLineChart` [Charts·33](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L33) | [5](../../website/data/charts.json#L2) | — | 复用 | 按输入次序等距绘制，空值断线 | 缺值两侧不能连线，键盘与指针读数一致 |
| <a id="C032"></a>C032 `PaneAreaChart` [Charts·51](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L51) | [4](../../website/data/charts.json#L41) | — | 保留 | 分段填充到基准值，允许非零基线 | 跨基线且中间缺值时填色不跨缺口 |
| <a id="C033"></a>C033 `PaneBarChart` [Charts·70](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L70) | [4](../../website/data/charts.json#L76) | — | 保留 | 同标签分系列，正负从零展开 | 隐藏一个系列后点另一系列仍回报原下标 |
| <a id="C034"></a>C034 `PaneDonutChart` [Charts·89](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L89) | [4](../../website/data/charts.json#L111) | — | 保留 | 非负值，隐藏扇区会改变分母 | 隐藏最大扇区后重算占比，零合计有明确反馈 |

## 高级输入

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C035"></a>C035 `PaneSlider` [Inputs·42](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L42) | [4](../../website/data/inputs.json#L2) | — | 约束 | 要求有限值和正跨度，支持离散步长 | 两端拖过边界后键盘反向一步落在正确刻度 |
| <a id="C036"></a>C036 `PaneStepper` [Inputs·90](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L90) | [4](../../website/data/inputs.json#L33) | X1 | 复用 | 正步长及范围，需兼顾手动输入 | 粘贴越界数再失焦，显示和提交值一致 |
| <a id="C037"></a>C037 `PaneCombobox` [Inputs·203](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L203) | [4](../../website/data/inputs.json#L64) | — | 收敛 | 搜索候选和多选共用 SearchOptions，返回索引 | 无匹配再恢复候选，方向键不移走搜索焦点 |
| <a id="C038"></a>C038 `PaneMultiSelect` [Inputs·223](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L223) [Inputs·255](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L255) | [4](../../website/data/inputs.json#L96) | — | 兼容 | 可移除多选和旧位置参数，搜索状态独立 | 筛选后删一个选中标签，隐藏选项不被清空 |
| <a id="C039"></a>C039 `PaneToggleGroup` [Inputs·262](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L262) | [4](../../website/data/inputs.json#L129) | — | 约束 | 多选可切换，单选最多一个索引 | 禁用状态或清空选项时不提交旧索引 |
| <a id="C040"></a>C040 `PaneInputOTP` [Inputs·345](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L345) | [4](../../website/data/inputs.json#L159) | — | 约束 | 单个编辑面，长度 1 到 12 | 粘贴带前导零的完整码，完成回调只触发一次 |
| <a id="C041"></a>C041 `PaneSearchField` [Inputs·312](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L312) | [4](../../website/data/inputs.json#L189) | — | 复用 | 单行搜索、清除和提交，查询失效由调用方处理 | 拼音选词不提交，清空后旧结果晚到不得回填 |
| <a id="C042"></a>C042 `PanePasswordField` [Inputs·424](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L424) | [4](../../website/data/inputs.json#L219) | — | 优先复测 | 明密文切换，输入状态需由调用方保护 | 切换可见性不丢选区，检查隐藏状态朗读与截图 |

## 导航与状态

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C043"></a>C043 `PaneAccordion` [Navigation·71](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L71) | [4](../../website/data/navigation.json#L2) | — | 收敛 | 按索引保存展开集合，数据插队可能改指另一项 | 在展开项前插入一行，仍展开同一业务对象 |
| <a id="C044"></a>C044 `PaneBreadcrumb` [Navigation·113](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L113) | [4](../../website/data/navigation.json#L32) | — | 保留 | 祖先可导航，当前位置只展示 | 同名祖先点击后回到准确层级 |
| <a id="C045"></a>C045 `PanePagination` [Navigation·137](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L137) | [4](../../website/data/navigation.json#L59) | — | 约束 | 页码从 1 开始且必须在范围内 | 删除最后一页数据后先校正页码，空数据有入口 |
| <a id="C046"></a>C046 `PaneTree` [Navigation·191](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L191) | [4](../../website/data/navigation.json#L89) | — | 复用 | 整棵树 ID 唯一，键盘按可见行导航 | 两个分支有同名文件，折叠后焦点落在仍可见节点 |
| <a id="C047"></a>C047 `PaneToolbar` [Navigation·252](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L252) | [4](../../website/data/navigation.json#L119) | — | 保留 | 方向键跳过禁用操作，选择与执行分开 | 横移焦点不触发，Enter 只执行当前项 |
| <a id="C048"></a>C048 `PaneSeparator` [Navigation·276](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L276) | [4](../../website/data/navigation.json#L148) | S3 X1 | 复用 | 支持方向与标签，全高仍依赖父约束 | 空侧栏与超长侧栏的分隔线都延伸到可用底边 |
| <a id="C049"></a>C049 `PaneAlert` [Navigation·297](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L297) | [4](../../website/data/navigation.json#L175) | — | 保留 | 标题、说明、危险色与操作，生命周期外置 | 长错误文本换行后重试按钮仍可达 |
| <a id="C050"></a>C050 `PaneSkeleton` [Navigation·337](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L337) | [4](../../website/data/navigation.json#L204) | — | 优先复测 | 可调行数及动画，缺少真实内容尺寸契约 | 骨架切成图片时记录相邻行位移与减少动效表现 |
| <a id="C051"></a>C051 `PaneEmpty` [Navigation·319](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L319) | [4](../../website/data/navigation.json#L232) | — | 复用 | 空态和操作插槽，状态原因由调用方提供 | 游客、无关注、无搜索结果三种入口互不混用 |
| <a id="C052"></a>C052 `PaneSpinner` [Navigation·372](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L372) | [4](../../website/data/navigation.json#L260) | — | 保留 | 动画等待和尺寸下限，结束由外层撤下 | 切到减少动效仍有可读等待说明，结束后移除 |

## 桌面工作区

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C053"></a>C053 `PaneContextMenu` [Workspace·108](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L108) | [4](../../website/data/workspace.json#L2) | — | 复用 | 右键与 Shift+F10 可触发 | 在第二个同名项目上右击删除，核对目标 ID |
| <a id="C054"></a>C054 `PaneMenubar` [Workspace·160](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L160) | [4](../../website/data/workspace.json#L31) | — | 保留 | 菜单标题和命令集合，宿主级菜单另计 | 键盘跨顶层菜单且 Esc 逐层归焦 |
| <a id="C055"></a>C055 `PaneHoverCard` [Workspace·205](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L205) | [4](../../website/data/workspace.json#L58) | — | 约束 | 悬停或焦点补充内容，复杂表单用 C026 | 从触发器移至浮层并复制文字，离开后按策略关闭 |
| <a id="C056"></a>C056 `PaneCollapsible` [Workspace·251](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L251) | [4](../../website/data/workspace.json#L87) | — | 收敛 | 外控布尔展开，适合共享折叠外壳 | 动画中途反向，关闭后子控件退出 Tab 序列 |
| <a id="C057"></a>C057 `PaneScrollArea` [Workspace·264](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L264) | [4](../../website/data/workspace.json#L116) | — | 复用 | 有界垂直滚动和可拖滑块，内容全部组合 | 长文滚动再改变容器高度，底部及滑块位置同步 |
| <a id="C058"></a>C058 `PaneSidebar` [Workspace·344](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L344) | [4](../../website/data/workspace.json#L144) | — | 扩展 | 标签、选中、徽标由调用方提供，应用侧栏有自绘逻辑 | 长标题和未读数并存时菜单底部可达 |
| <a id="C059"></a>C059 `PaneNavRail` [Workspace·357](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L357) [Workspace·371](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L371) | [4](../../website/data/workspace.json#L174) | — | 兼容 | 图标优先于文字符号，保留旧位置参数 | 收起文本后读屏仍有名称，激活与宽侧栏目标相同 |
| <a id="C060"></a>C060 `PaneInspector` [Workspace·480](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L480) | [4](../../website/data/workspace.json#L205) | — | 复用 | 非模态属性面板，Studio 另写检查器 | 切换两个同名工具，旧标签偏好和当前调用内容分离 |
| <a id="C061"></a>C061 `PaneDocumentTabs` [Workspace·507](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L507) | [4](../../website/data/workspace.json#L234) | — | 复用 | 文档唯一 ID，关闭交由调用方确认 | 关闭脏文档后取消，焦点和当前文档均未丢 |

## 日期与颜色

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C062"></a>C062 `PaneCalendar` [Pickers·105](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Pickers.kt#L105) | [4](../../website/data/pickers.json#L2) | — | 约束 | 公历日期，无时区，受最小和最大日限制 | 2 月 29 日及跨年边界方向键不越界 |
| <a id="C063"></a>C063 `PaneDatePicker` [Pickers·118](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Pickers.kt#L118) | [4](../../website/data/pickers.json#L33) | X1 | 复用 | 浮层使用同一日期模型，当前值须合法 | Esc 后原值不变且焦点归还 |
| <a id="C064"></a>C064 `PaneDateRangePicker` [Pickers·138](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Pickers.kt#L138) | [4](../../website/data/pickers.json#L64) | — | 复用 | 空结束日表示等待第二次选择 | 先选较晚日期再选较早日期，顺序和高亮一致 |
| <a id="C065"></a>C065 `PaneTimePicker` [Pickers·287](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Pickers.kt#L287) | [4](../../website/data/pickers.json#L96) | — | 约束 | 分钟步长须整除 60，外部分钟值也要对齐 | 步长由 1 改 15 前校验旧分钟值 |
| <a id="C066"></a>C066 `PaneColorPicker` [Pickers·356](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Pickers.kt#L356) | [4](../../website/data/pickers.json#L125) | — | 约束 | 限不透明 sRGB，十六进制与滑块并存 | 逐通道调到边界后十六进制往返无误差 |

## 内容展示

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C067"></a>C067 `PaneAvatar` [Display·36](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L36) | [4](../../website/data/display.json#L2) | F1 | 复用 | 姓名按字素取首字，自定义内容裁圆 | 组合表情姓名与空白姓名都有可辨回退 |
| <a id="C068"></a>C068 `PaneAvatarGroup` [AvatarGroup·28](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AvatarGroup.kt#L28) | [4](../../website/data/display.json#L30) | F1 | 优先复测 | 回调以原数组下标为准，支持重叠和名单 | 点 +3，分别按 Esc、点空白、点关闭，检查重叠和还焦 |
| <a id="C069"></a>C069 `PaneAspectRatio` [Display·56](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L56) | [5](../../website/data/display.json#L63) | — | 约束 | 固定宽高比容器，另见 C162 加载插槽 | 改变内容尺寸时同宽不跳高，真实播放另验 |
| <a id="C070"></a>C070 `PaneCarousel` [Carousel·51](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Carousel.kt#L51) [Carousel·67](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Carousel.kt#L67) | [6](../../website/data/display.json#L95) | — | 兼容 | 受控分页，可预组合相邻页，纵向有界 | 拖动打断自动翻页，邻页预组合不应触发媒体播放 |
| <a id="C071"></a>C071 `PaneCodeBlock` [Display·73](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L73) | [4](../../website/data/display.json#L138) | S2 | 扩展 | 纯文字块和浏览器文本复制，滚动键默认随代码变化 | 同键追加 100 行保留横向位置，读系统剪贴板再验拒绝 |
| <a id="C072"></a>C072 `PaneKbd` [Display·133](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L133) | [4](../../website/data/display.json#L172) | — | 约束 | 只呈现按键提示，绑定由 SDK 完成 | Mac 与其他系统的展示和实际快捷键匹配 |
| <a id="C073"></a>C073 `PaneChip` [Chip·27](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Chip.kt#L27) [Chip·108](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Chip.kt#L108) | [5](../../website/data/display.json#L199) | — | 兼容 | 选择与移除各自可聚焦，兼容旧回调位置 | 分数密度检查关闭图标中心和命中范围，删除不触发选择 |
| <a id="C074"></a>C074 `PaneStat` [Display·155](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L155) [Display·188](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L188) | [5](../../website/data/display.json#L236) | — | 兼容 | 值与自定义插槽两条路径，方向和好坏独立 | 成本下降显示有利，长单位不遮挡变化标记 |
| <a id="C075"></a>C075 `PaneTimeline` [Display·241](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L241) | [4](../../website/data/display.json#L274) | — | 约束 | 短历史、调用方排序、单项展开 | 新增更早记录后仍展开原事件，不能据此声称并发时间轴可用 |
| <a id="C076"></a>C076 `PaneSteps` [Steps·46](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Steps.kt#L46) [Steps·55](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Steps.kt#L55) | [5](../../website/data/display.json#L302) | — | 兼容 | 字符串版及带状态版支持跳过和受控选择 | 跳过项与出错项分别显示，禁用步骤不能跳转 |

## 界面组合

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C077"></a>C077 `PaneButtonGroup` [Essentials·79](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L79) | [4](../../website/data/essentials.json#L2) | — | 复用 | 分组操作，方向键只移动焦点 | 切换左右阅读方向时焦点路线和禁用项正确 |
| <a id="C078"></a>C078 `PaneInputGroup` [Essentials·125](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L125) | [4](../../website/data/essentials.json#L32) | — | 保留 | 前后装饰不进入可编辑值 | 复制内容不包含单位，窄窗仍能编辑末尾 |
| <a id="C079"></a>C079 `PaneLabel` [Essentials·157](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L157) | [4](../../website/data/essentials.json#L63) | — | 保留 | 和目标共享焦点请求器，含必填提示 | 点击标签只将焦点转给目标，禁用时无动作 |
| <a id="C080"></a>C080 `PaneToggle` [Essentials·175](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L175) | [4](../../website/data/essentials.json#L92) | — | 保留 | 按下态和动态文案，受控回调 | 读屏状态与选中颜色一致，长按不多次切换 |
| <a id="C081"></a>C081 `PaneMarker` [Essentials·198](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L198) | [4](../../website/data/essentials.json#L122) | — | 约束 | 字面非重叠高亮，缺少实体目标 | 相同文本多次命中正确，选择复制保留原文 |
| <a id="C082"></a>C082 `PaneDirection` [Essentials·224](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L224) | [4](../../website/data/essentials.json#L150) | — | 复用 | 子树局部阅读方向，与宿主语言分开 | 右至左环境的方向键、布局和混合数字读序一致 |
| <a id="C083"></a>C083 `PaneAlertDialog` [Essentials·239](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L239) | [4](../../website/data/essentials.json#L176) | — | 复用 | 确认、取消、危险操作与焦点归还 | 文本组词和 Escape 不触发确认，双击只提交一次 |
| <a id="C084"></a>C084 `PaneNavigationMenu` [Essentials·268](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L268) | [4](../../website/data/essentials.json#L210) | — | 保留 | 先展开分组再选目标，当前项由外部标记 | 展开第二组后按 Esc 回到正确的触发器 |
| <a id="C085"></a>C085 `PaneSheet` [Essentials·344](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L344) | [4](../../website/data/essentials.json#L238) | — | 复用 | 底部浮层，固定标题和滚动正文 | 极矮窗口仍能关面板且遮罩下不可点击 |
| <a id="C086"></a>C086 `PaneChoiceCards` [Essentials·389](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L389) | [4](../../website/data/essentials.json#L269) | — | 约束 | 按索引映射描述、选中与禁用 | 列表排序后禁用状态仍对应正确选项 |
| <a id="C087"></a>C087 `PaneProgressButton` [Essentials·426](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L426) | [4](../../website/data/essentials.json#L299) | — | 复用 | 忙碌与进度由调用方控制 | 任务中长按和双击不重复提交，失败后可再试 |
| <a id="C088"></a>C088 `PaneShare` [Essentials·490](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Essentials.kt#L490) | [4](../../website/data/essentials.json#L330) | — | 约束 | 邀请、角色和移除仅交付回调 | 权限被服务端拒绝时保留旧角色，锁定成员不可移除 |

## 消息与反馈

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C089"></a>C089 `PaneAttachment` [Messages·38](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L38) | [4](../../website/data/messages.json#L2) | F1 | 扩展 | 文件名、说明和操作插槽，没有读取或传输 | 真实失败后重试读取字节并核对内容，移除不可同时打开 |
| <a id="C090"></a>C090 `PaneBubble` [Messages·69](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L69) | [4](../../website/data/messages.json#L33) | S1 | 保留 | 纯文本气泡支持选择，复杂正文走 C091 | 复制多行表情与长链接，选区不得触发父操作 |
| <a id="C091"></a>C091 `PaneMessage` [Messages·94](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L94) [TraceTree·14](../../kotlin/ktpane-ui/src/dev/ktpane/ui/TraceTree.kt#L14) | [4](../../website/data/messages.json#L61) | S1 | 兼容 | 文本版和稳定键内容版，正文由调用方构造 | 同 ID 更新动态图文，代码块位置保持，换 ID 不串状态 |
| <a id="C092"></a>C092 `PaneMessageScroller` [Messages·117](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L117) [Messages·423](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L423) | [5](../../website/data/messages.json#L93) | S1 | 收敛 | 末项键追随和实测高度追随是两种策略 | 同条增高、头插、换尾，上翻后保持停跟，主动回底才恢复 |
| <a id="C093"></a>C093 `PanePrompt` [Messages·171](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L171) | [5](../../website/data/messages.json#L131) | X1 | 收敛 | 受控草稿用字符串长度限额，提及靠 C161 | 组合表情接近上限时，显示计数和提交判据一致 |
| <a id="C094"></a>C094 `PaneQuestionnaire` [Messages·218](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L218) | [4](../../website/data/messages.json#L167) | — | 扩展 | 选项索引受最少最多回答数限制 | 替换过期问题后，旧选择不得提交给新问题 |
| <a id="C095"></a>C095 `PaneTrace` [Messages·272](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L272) [TraceTree·35](../../kotlin/ktpane-ui/src/dev/ktpane/ui/TraceTree.kt#L35) | [5](../../website/data/messages.json#L201) | S3 | 收敛 | 索引版和稳定键版各自折叠，尚无调用配对 | 同名两轮乱序回执，按调用 ID 验参、归属和展开 |
| <a id="C096"></a>C096 `PaneCitations` [Messages·312](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L312) | [4](../../website/data/messages.json#L237) | — | 扩展 | 本地摘录与索引展开，不含来源获取 | 更新来源顺序后点击仍定位原文，缺来源有明确反馈 |
| <a id="C097"></a>C097 `PaneRating` [Messages·351](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Messages.kt#L351) | [4](../../website/data/messages.json#L265) | — | 约束 | 零表示未评，范围上限 10 | Home、End、方向键均能到达边界，禁用时无回调 |

## 编辑与提交

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C098"></a>C098 `PaneAutoTextArea` [Forms·26](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L26) | [4](../../website/data/forms.json#L2) | X1 | 复用 | 多行编辑面保持挂载，限定最小和最大行数 | 输入越过最大行时只滚正文，输入焦点仍在末行 |
| <a id="C099"></a>C099 `PaneForm` [Forms·56](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L56) | [4](../../website/data/forms.json#L34) | — | 扩展 | 字段仅接收文本，异步按快照校验 | 日期、开关、文本组合提交时旧校验回调不能覆盖新版 |
| <a id="C100"></a>C100 `PaneNotification` [Forms·191](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L191) | [4](../../website/data/forms.json#L67) | — | 复用 | 无动作通知合并次数，有动作通知独立排队 | 过期通知点击不能错误关闭下一条 |

## 桌面操作

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C101"></a>C101 `PanePageHeader` [Desktop·26](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt#L26) | [4](../../website/data/desktop.json#L2) | — | 复用 | 紧凑模式动作换行，按容器宽度判断 | 极长标题加三个动作，跨断点后末动作可达 |
| <a id="C102"></a>C102 `PaneStatusBar` [Desktop·65](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt#L65) | [4](../../website/data/desktop.json#L31) | — | 约束 | 两端内容和可选进度，未知进度省略 | 左右反向及超长文案时真实进度仍可读 |
| <a id="C103"></a>C103 `PaneIcon` [Desktop·337](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt#L337) | [5](../../website/data/desktop.json#L59) | F7 S8 | 复用 | 离线矢量图标和自定义向量，描述可选 | 装饰图不重复朗读，独立图标有名称，分数密度无偏移 |
| <a id="C104"></a>C104 `PaneIconButton` [Desktop·350](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Desktop.kt#L350) | [4](../../website/data/desktop.json#L93) | F10 S5 X1 | 复用 | 图标、名称与忙态共享点击目标 | 忙态再按键无二次执行，图标在不同密度居中 |

## 列表编辑

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C105"></a>C105 `PaneSelectionMode` [Editing·43](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt#L43) | [4](../../website/data/editing.json#L2) | — | 约束 | 要求唯一可见键，筛选改变区间锚点 | 按 Shift 跨项后筛选，隐藏项选择按约定保留 |
| <a id="C106"></a>C106 `PaneTagInput` [Editing·136](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt#L136) | [4](../../website/data/editing.json#L34) | — | 收敛 | 分隔符粘贴、去重及上限，另有组词判断 | 中文输入含逗号时不提前拆分，超限草稿不丢 |
| <a id="C107"></a>C107 `PaneSortable` [Editing·231](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt#L231) | [4](../../website/data/editing.json#L71) | — | 约束 | 适用于短且唯一的列表，释放时提交排序 | 拖动中撤销不提交，键盘上移与拖拽结果一致 |

## 工作台与工具

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C108"></a>C108 `PaneFrame` [Tools·51](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L51) | [4](../../website/data/tools.json#L2) | — | 保留 | 标题及操作容器，内容控高 | 窄列标题和动作未重叠，正文滚动时标题可用 |
| <a id="C109"></a>C109 `PaneTable` [Tools·71](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L71) | [5](../../website/data/tools.json#L30) | — | 约束 | 矩形字符串表格，交互排序看 C030 | 长命令和小列宽下表头与正文水平位置一致 |
| <a id="C110"></a>C110 `PaneNativeSelect` [Tools·135](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L135) | [4](../../website/data/tools.json#L64) | — | 优先复测 | 原生 select 通过 HtmlElementView 叠加，重建依赖选项列表 | 缩放、祖先裁剪、遮罩、Tab 和卸载后核对原生元素 |
| <a id="C111"></a>C111 `PaneScrollHeader` [Tools·179](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L179) | [4](../../website/data/tools.json#L94) | — | 扩展 | 折叠高度依赖 ScrollState，长惰性列表另需适配 | 手动上翻后标题高度变化仍能读到相同段落 |
| <a id="C112"></a>C112 `PaneTableOfContents` [Tools·208](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L208) | [4](../../website/data/tools.json#L123) | — | 约束 | 目录按索引导航，需外部维护当前项 | 标题重复或新增上级后定位正确章节 |
| <a id="C113"></a>C113 `PaneFeedback` [Tools·229](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L229) | [4](../../website/data/tools.json#L151) | — | 收敛 | 内部判断草稿和长度，条件挂载对话框 | 组词期按 Enter 不提交，关闭再开仍能恢复原草稿 |
| <a id="C114"></a>C114 `PaneTapMenu` [Tools·255](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L255) | [4](../../website/data/tools.json#L184) | — | 复用 | 底部操作面板复用 C085 | 密集按钮换行，点击一个选项只触发一次 |
| <a id="C115"></a>C115 `PaneShareSheet` [Tools·276](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L276) | [4](../../website/data/tools.json#L212) | — | 约束 | 仅展示目标并发出选择回调 | 目标不可用时由宿主明确反馈，不把选择视为分享成功 |
| <a id="C116"></a>C116 `PaneCommandDock` [Tools·293](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L293) [Tools·357](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L357) | [4](../../website/data/tools.json#L242) | — | 收敛 | 外部结果与内部游标，兼容旧回调，和 C028 交互相近 | 同一查询乱序返回，光标不指向旧指令且组合键不误触 |
| <a id="C117"></a>C117 `PaneCanvas` [Tools·413](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L413) | [5](../../website/data/tools.json#L272) | — | 复用 | 背景网格和光斑，内容绘制独立 | 移出再进入时观察位置和透明度连续，减少动效另验 |
| <a id="C118"></a>C118 `PaneWorkbench` [Tools·504](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L504) | [4](../../website/data/tools.json#L306) | — | 收敛 | 工具栏、检查器、底栏与 C022 和 C160 需划清布局职责 | 矮窗口开检查器，底栏可达且画布可操作 |
| <a id="C119"></a>C119 `PaneFlow` [Tools·569](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L569) | [4](../../website/data/tools.json#L337) | — | 约束 | 图节点逻辑坐标与视图平移缩放分离 | 缩放后拖动再还原，节点落点及边端点同源 |
| <a id="C120"></a>C120 `PaneLaneBoard` [Tools·740](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L740) | [5](../../website/data/tools.json#L367) | — | 扩展 | 跨列移动要求卡片 ID 全局唯一 | 拖动期间收到别处插入，释放后只移动原卡一次 |
| <a id="C121"></a>C121 `PaneNotFound` [Tools·962](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L962) | [4](../../website/data/tools.json#L401) | — | 保留 | 带动作的错误页，路由恢复由上层完成 | 失效深链能返回上一个有效页面，避免重复错误循环 |

## 数值与选择

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C122"></a>C122 `PaneBarPicker` [Precision·197](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L197) | [4](../../website/data/precision.json#L2) | — | 约束 | 非负序列和有效下标 | 极高柱与零值并存，键盘可读零值且命中准确 |
| <a id="C123"></a>C123 `PaneRangeMeter` [Precision·244](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L244) | [4](../../website/data/precision.json#L33) | — | 约束 | 有序区间内的数值调整 | 拖出端点后回到有效值，显示、朗读和回调相同 |
| <a id="C124"></a>C124 `PaneCurrencyInput` [Precision·66](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L66) | [4](../../website/data/precision.json#L63) | — | 优先复测 | 整数小单位解析，精度由调用方提供 | 粘贴过长金额或非法小数时不提交截断值 |
| <a id="C125"></a>C125 `PaneExchange` [Precision·101](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L101) | [4](../../website/data/precision.json#L96) | — | 约束 | 静态有理数比例，反向时保留输入 | 切换方向两次回到原输入，极值换算不溢出 |
| <a id="C126"></a>C126 `PaneDayGrid` [Precision·288](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L288) | [4](../../website/data/precision.json#L132) | — | 约束 | 星期起点 1 到 7，非负日期热度 | 起始周偏移后点首尾格，回调仍指向原日期 |
| <a id="C127"></a>C127 `PaneXYPad` [Precision·340](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L340) | [4](../../website/data/precision.json#L164) | — | 复用 | 左上为原点的归一化坐标 | 逐角拖动后调整尺寸，坐标保持且键盘可微调 |
| <a id="C128"></a>C128 `PaneEmojiPicker` [Precision·394](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L394) | [4](../../website/data/precision.json#L194) | — | 扩展 | 按 glyph 去重与分类检索，当前应用另写八项 | 同名自定义图、旗帜、肤色和 ZWJ 选择后插入、整删、恢复 |
| <a id="C129"></a>C129 `PaneModelPicker` [Precision·453](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L453) | [4](../../website/data/precision.json#L225) | — | 复用 | 供应商过滤、收藏与 ID 选择，未连接请求 | 两供应商同名模型选第二个，对照请求中实际模型 ID |
| <a id="C130"></a>C130 `PaneUsage` [Precision·500](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L500) | [4](../../website/data/precision.json#L259) | — | 扩展 | 需要已知限额与非负用量，缺失值需单独处理 | 未知、零、接近及超过限额四种表现明确区分 |
| <a id="C131"></a>C131 `PaneDateTimePicker` [Precision·538](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L538) | [4](../../website/data/precision.json#L290) | — | 约束 | 组合本地日期和分钟精度时间，不含时区 | 跨午夜修改任一项不覆盖另一项，时区换算另验 |

## 动态呈现

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C132"></a>C132 `PanePlanet` [Motion·350](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L350) | [5](../../website/data/motion.json#L2) | — | 优先复测 | 离线正投影坐标示意，含选择与旋转 | 跨日期线中途改选，采样球体连续转动和停止落点 |
| <a id="C133"></a>C133 `PaneRollingNumber` [Motion·445](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L445) | [4](../../website/data/motion.json#L37) | — | 复用 | 个位起按位匹配数字，前后缀独立 | 99 到 100 再回 99，核对增加的一列和辅助文字 |
| <a id="C134"></a>C134 `PaneSoundwave` [Motion·478](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L478) | [4](../../website/data/motion.json#L66) | — | 约束 | 消费外部幅度值，无音频录放 | 静音、暂停与连续幅值变化分开显示 |
| <a id="C135"></a>C135 `PaneThinkingOrbs` [ThinkingOrbs·35](../../kotlin/ktpane-ui/src/dev/ktpane/ui/ThinkingOrbs.kt#L35) | [6](../../website/data/motion.json#L95) | — | 优先复测 | 十种状态、四种绘制风格，终态应停下 | 由等待跳错误并中途暂停，检查转场连续且终态无持续漂移 |
| <a id="C136"></a>C136 `PaneTiltCard` [Motion·507](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L507) | [4](../../website/data/motion.json#L135) | — | 保留 | 倾斜角度有上限，使用受控开关 | 指针离开或按中途禁用后卡片回正，命中位置不偏离 |
| <a id="C137"></a>C137 `PaneMicro` [Motion·540](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L540) | [4](../../website/data/motion.json#L163) | — | 收敛 | 持久任务摘要，展开状态和进度由调用方维护 | 收起后任务进度继续，重开只恢复原任务 |
| <a id="C138"></a>C138 `PaneKpi` [Motion·576](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L576) | [4](../../website/data/motion.json#L193) | — | 收敛 | 带变化和历史曲线的指标，与 C074 共享变化语义 | 数值下降但业务更好时方向、文案和色彩一致 |
| <a id="C139"></a>C139 `PaneAnimatedBadge` [Motion·638](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L638) | [4](../../website/data/motion.json#L223) | — | 复用 | 语气与文本共同触发转场，语义整块替换 | 快速从失败切到成功，无旧状态残影及重复播报 |
| <a id="C140"></a>C140 `PaneCircularText` [Motion·685](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L685) | [4](../../website/data/motion.json#L251) | — | 约束 | 按字素分段，Segmenter 缺失时退回码点 | 组合表情在小直径下可读，回退路径无破碎字符 |
| <a id="C141"></a>C141 `PaneMarquee` [Motion·720](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L720) | [4](../../website/data/motion.json#L281) | — | 优先复测 | 悬停暂停，聚焦或减少动效时重排 | 停在半程后悬停和离开，阅读位置连续且无高度振荡 |

## 比较与流向

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C142"></a>C142 `PaneBumpChart` [Visuals·27](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L27) | [4](../../website/data/visuals.json#L2) | — | 约束 | 同系列同一期只有一个正整数排名 | 并列名次仍能选到各系列，重复记录给出明确错误 |
| <a id="C143"></a>C143 `PaneCandlestickChart` [Visuals·44](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L44) | [4](../../website/data/visuals.json#L36) | — | 约束 | 最低最高需包住开盘收盘 | 四价相等仍可命中，非法范围不进入绘图 |
| <a id="C144"></a>C144 `PaneHexChart` [Visuals·61](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L61) | [4](../../website/data/visuals.json#L70) | — | 保留 | 按最大余数分配有限格数 | 多项极小份额合计仍等于指定格数 |
| <a id="C145"></a>C145 `PaneMirrorAreaChart` [Visuals·79](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L79) | [4](../../website/data/visuals.json#L105) | — | 保留 | 成对非负值共用尺度 | 一侧全零后左右标签、比例和辅助数据一致 |
| <a id="C146"></a>C146 `PanePolarAreaChart` [Visuals·98](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L98) | [4](../../website/data/visuals.json#L141) | — | 优先复测 | 极区按分类绘制，非负数检查由共享层处理 | 零值扇区与临界角度命中正确，文本替代可用 |
| <a id="C147"></a>C147 `PanePyramidChart` [Visuals·115](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L115) | [4](../../website/data/visuals.json#L175) | — | 保留 | 左右成对比较，短高度有紧凑判据 | 最短高度下两侧顺序及数据表和原序列一致 |
| <a id="C148"></a>C148 `PaneRingChart` [Visuals·134](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L134) | [4](../../website/data/visuals.json#L211) | — | 约束 | 目标值必须为正，完成率须有限 | 达到和超出目标的文字可区分，零目标拒绝 |
| <a id="C149"></a>C149 `PaneSankeyChart` [Visuals·151](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L151) | [4](../../website/data/visuals.json#L245) | — | 约束 | 按有向无环图分层，环路有错误反馈 | 多来源汇入后各连线可追踪，循环输入不挂起 |
| <a id="C150"></a>C150 `PaneTreemapChart` [Visuals·168](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L168) | [4](../../website/data/visuals.json#L279) | — | 约束 | 切换紧凑模式的阈值为 200 项以上 | 200 与 201 项间切换不丢数据表或当前选中项 |
| <a id="C151"></a>C151 `PanePlot` [Visuals·762](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L762) | [5](../../website/data/visuals.json#L313) | — | 扩展 | 多个图层使用共同坐标域和声明顺序 | 区间线和点重叠时命中与共享坐标一致 |

## 进阶图形

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C152"></a>C152 `PaneScatterChart` [Plots·31](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L31) | [4](../../website/data/plots.json#L2) | — | 约束 | 散点保留数值 X 和可空 Y | 重复坐标与缺失 Y 仍能从数据表区分 |
| <a id="C153"></a>C153 `PaneBubbleChart` [Plots·49](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L49) | [4](../../website/data/plots.json#L37) | — | 保留 | 面积对应规模，过滤非法规模 | 面积比校对原值，零值仍可从表格读到 |
| <a id="C154"></a>C154 `PaneHeatmapChart` [Plots·68](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L68) | [4](../../website/data/plots.json#L73) | — | 约束 | 行列组合必须唯一 | 重复坐标报错，缺格与零值在读数中可区分 |
| <a id="C155"></a>C155 `PaneWaterfallChart` [Plots·85](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L85) | [4](../../website/data/plots.json#L107) | — | 保留 | 按序累加，检查非有限结果 | 区间跨零后累积前后值一致，溢出能明确反馈 |
| <a id="C156"></a>C156 `PanePieChart` [Plots·102](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L102) | [4](../../website/data/plots.json#L141) | — | 收敛 | 非负分片与 C034 共享占比边界规则可减重复 | 全零有空态，极小非零分片不会显示为真实零 |
| <a id="C157"></a>C157 `PaneRadarChart` [Plots·119](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L119) | [4](../../website/data/plots.json#L175) | — | 约束 | 至少三轴，上限必须涵盖所有值 | 超上限与不足三轴分别显示反馈，顶点可键盘读出 |
| <a id="C158"></a>C158 `PaneFunnelChart` [Plots·137](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L137) | [4](../../website/data/plots.json#L210) | — | 约束 | 阶段值不增且非负 | 新增比前一步大的数值给出解释，零转换不会产生无效读数 |
| <a id="C159"></a>C159 `PaneLiveLineChart` [Plots·154](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L154) | [4](../../website/data/plots.json#L244) | — | 优先复测 | 冻结数据时按标记保留，未外控时用标签恢复选择 | 重复标签、滑窗头淘汰、暂停后恢复都核对原记录 ID |

## 目录外的组合函数

| 编号与实现 | 预览 | 引用 | 处理 | 已有能力与限制 | 复测动作和判据 |
| --- | --- | --- | --- | --- | --- |
| <a id="C160"></a>C160 `PaneWorkspace` [AdaptivePane·110](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L110) | — | F1 S1 | 收敛 | 受控宽度与面板退场，页面本身负责状态和断点 | 侧栏和检查器的总宽度超过窗口时仍应能回到主操作 |
| <a id="C161"></a>C161 `PaneComposer` [Suggestions·331](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Suggestions.kt#L331) | — | F1 S1 X1 | 扩展 | 支持双锚点和多来源，选中值在展平结果中按 ID 搜索 | 文件与会话来源同时给出相同 ID，方向键确认仍指向正确来源 |
| <a id="C162"></a>C162 `PaneAsyncImage` [AsyncImage·24](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AsyncImage.kt#L24) | — | F1 | 扩展 | 按资源键及尺寸启动加载，结果、重试和绘制由调用方组合 | 同键新尺寸返回更早，迟到旧结果不得覆盖，离屏释放解码资源 |
| <a id="C163"></a>C163 `PaneStyle` [Theme·59](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Theme.kt#L59) | — | S1 X1 | 复用 | 度量和文本样式在子树共享，部分示例固定字号 | 切成紧凑主题再回默认，外部邻栏不受污染 |
| <a id="C164"></a>C164 `paneReduceMotion` [Motion·66](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Motion.kt#L66) | — | F4 S2 | 复用 | 订阅系统减少动效偏好，主题内共享状态 | 反复挂载和卸载后监听回到起点，运行中切换立即收敛 |
| <a id="C165"></a>C165 `rememberPaneWidths` [AdaptivePane·41](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L41) | — | — | 约束 | remember 持有偏好宽度，初值变化不会强制重设 | 切换工作区后按各自记录恢复，拖动不影响其他工作区 |
| <a id="C166"></a>C166 `rememberPaneToastState` [Overlays·392](../../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L392) | — | — | 复用 | 保存 Toast 状态，业务决定生命周期 | 页面卸载重建时核对新消息没有被旧定时器提前关闭 |
| <a id="C167"></a>C167 `rememberDevSnapshot` [DevSnapshot·16](../../kotlin/ktpane-ui/src/dev/ktpane/ui/DevSnapshot.kt#L16) | — | — | 约束 | 开发期一次页面刷新快照，生产环境走普通创建 | 组词时延迟刷新，存储不可写时页面保留，避免持久化私密字段 |
