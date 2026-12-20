# KtPane 源码审查与封装顺序

2026-12-19 · [版本路线](roadmap.md) · [组件差距](component-gaps.md) · [原有兼容约定](compatibility.md)

以下为变更前的问题记录。A1～A7 的实际修复范围与复测结果见 [1.1.0-alpha.1 验收](alpha-1.md)。表中的 1.0.0 二进制路径是当时的路径，历史锁文件已保存在 [src/upgrade](../src/upgrade/)。

范围包括 `dd51dec`、本地快速编译改动、Kotlin UI 的 33 份源码、SDK、Runtime、模板、官网与相关测试。结论按风险排序。**实测**指这次在独立临时项目复现，**源码**指从实现可见的行为或风险，**设计**指改法和待测目标。本轮没有重跑 159 项视觉回归，也没有给整个框架做安全认证。

## 首先保护用户的工程

### A1 · P0 · 同版本可以把新框架写回旧内容 · 实测

[升级器](../src/upgrade.rs#L67)对版本使用 `previous <= current`。它能保护用户改过的文件，但两个 CLI 的版本号相同时，不能判断哪个框架更新。[旧升级测试](../tests/upgrade.py#L36)要求输入版本号不同，排除了这个情况。

| 本机二进制 | 版本 | SHA-256 | 新建工程受管文件 |
| --- | --- | --- | ---: |
| `target/ktpane-1.0.0/bin/ktpane` | 1.0.0 | `dab34b54e5cfb1864aff2b6dfe9b5422c0f52e4f3b61487d8c55aac70f9ab793` | 29 |
| `target/release/ktpane` | 1.0.0 | `ed2634fa22051dcccd2db550720d1f6cb3893d9d1bf3904999117468646ae706` | 53 |

在 `minimal`、`desktop`、`editor`、`showcase` 分别用两个二进制创建同名工程并做双向升级。结果完全相同。

- 旧 CLI 预览新版工程时没有写文件。正式执行返回成功，覆回 7 个 UI 文件、`web-static/compose-ime.mjs` 和 `licenses/ktpane/NOTICE`，另写回锁文件。其余 24 个新增受管文件仍存在，锁文件已不再管理它们。风险是同一工程混用两套实现。
- 旧工程用当前 CLI 升级，受管文件增至 53 个。四模板重复执行均没有再次改动文件，但框架未管理的资源还有 A2 所述差异。
- 两次都在新建临时目录中完成。没有对实际业务工程执行升级，也没有声称每个用户项目都会丢失业务代码。

**临时措施**　同号 CLI 只凭 `--version` 无法区分。保留创建工程的二进制，先备份整个工程，在副本上核对 `upgrade --dry-run` 与锁文件清单。不对同号未知来源执行正式升级。已经混合的工程先对照备份恢复，不能仅编辑锁文件。

**改法**　保留现有三方比较和 [Changes](../src/changes.rs) 写入机制。用一个升级规划模块处理框架版本、清单格式、规范化的受管模板摘要、迁移方向和冲突。已知 1.0 历史样本按模板规则及参数化路径识别，不能仅靠 29 或 53 这个数量。对缺失身份、非预期内容给出只读差异和人工确认路径。新工程必须记录严格大于 1.0.0 的版本，已有旧二进制才能利用它已有的降级保护。单加摘要字段无法约束已发出的旧 CLI。

**验收**　四模板逐一跑旧→新、新→旧、同号同内容、同号异内容、业务文件改动、受管文件双边冲突、重复执行和中断恢复。预览与正式写入采用同一计划。拒绝时目录内容摘要不变。

### A2 · P0 · 升级完成后字体和预载入口可能仍旧缺失 · 实测

[打包清单](../Cargo.toml#L34)从 IME 实验工程取部分字体。[模板入口](../templates/base/webApp/src/Main.kt#L20)负责字体预载。[受管文件选择](../src/upgrade.rs#L35)不覆盖 `webApp`，[接入已有工程](../src/init.rs#L222)也主动保留该目录。

与各自新建工程逐一比较，四模板升级后均缺少 `noto-emoji.woff2`、`noto-symbols.woff2` 及相应的两份 OFL 文件，`Main.kt` 也保持旧内容。四个模板入口均与新版有差异。这里验证的是文件与接入路径，实际缺哪些字形仍需离线渲染验证。

**改法**　把字体、许可、资源路径和预载行为作为一项完整的框架资源管理。先验证 Kotlin Toolchain 的模块资源打包。若当前组合不能从 UI 模块读取，沿用应用内的受管资源目录。应用入口只负责选用字体方案。已有自定义入口提供可预览的最小接入步骤，不能整文件覆盖。`doctor` 区分缺文件、缺许可、未接入和自定义替代。

**验收**　四模板、非默认模块、旧项目和带自定义字体的入口，分别测试离线中文、emoji、符号、编辑框选区和许可随包。升级后加载不得无限等待。

### A3 · P0 · 权限声明与有效配置的判定分叉 · 实测

在新建 minimal 的临时副本里，仅把 `src-tauri/tauri.conf.json` 的 `app.security.capabilities` 设为 `["secondary"]`。`add clipboard --dry-run` 和 `add clipboard` 都返回 0，后者向 `main.json` 写入读写声明。紧接着 `doctor` 返回 1，提示主能力未被选用。**这是 CLI 两处检查不一致，未证明获得了额外系统权限。**

[add](../src/scaffold.rs#L229)核对本地主窗口清单并搜寻宿主命令字符串。[doctor](../src/doctor.rs#L345)另行检查启用列表。[宿主构建](../templates/base/src-tauri/build.rs#L5)、[命令注册](../templates/base/src-tauri/src/main.rs#L38)、[SDK](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/KtPane.kt#L32)和 [ACL 测试](../templates/base/src-tauri/tests/acl.rs#L66)分别维护命令信息。

**改法**　第一步只统一读取和判断当前宿主配置。`init`、`add` 与 `doctor` 使用同一份判断结果，写入前检查有效目标、范围、显式拒绝和命令可用性。第二步为 7 个自有命令建立受管清单以生成或比对声明。保留 Rust 实现、Kotlin 类型和独立黑盒 ACL 预期。不要让测试从被测清单自动生成所有正确答案。参考 [Tauri Capabilities](https://v2.tauri.app/security/capabilities/) 对窗口与 WebView 的区分。

**验收**　单主窗口通过。主能力缺失、远程来源、第二窗口、显式拒绝、作用域冲突和只声明未注册分别验证。失败时预览及写入必须一致，浏览器降级不触发原生命令。

## 保存、编辑与输入

### A4 · P1 · 快速与标准产物校验不一致 · 源码

[标准快照](../src/watch.rs#L155)按内容复核。仅静态资源变化时，[复用决策](../src/watch.rs#L579)检查标准基线与 [Fast::intact](../src/fast.rs#L86)，但[快速输出校验](../src/fast.rs#L332)只核对数量、非空和 Wasm 头等结构，随后[再次从磁盘复制](../src/assets.rs#L120)。若外部进程替换私有 JS，静态刷新存在带入不同内容的风险。该条件本轮未注入。

**改法**　让一次成功的前端版本持有不可变的已验证模块产物，标准与快速编译只负责提供候选文件。复用已保留的内存数据，避免再读临时目录。如果选择磁盘复用，则按内容校验且把校验过的字节用于发布。源码变更或编译失败时维持原有失效规则。扩展[现有测试](../tests/watch.rs#L233)，覆盖快速成功→同长度换掉 mjs→只改 CSS，验证窗口保持正确版本或安全重编。

[工具链解析](../src/fast/plan.rs#L137)和[专用缓存](../src/fast.rs#L155)另有版本耦合。先保留严格的参数白名单，把日志解析、支持组合和拒绝原因收在同一个模块。缓存身份应包含工具链、插件、模块图及影响链接的选项，用完成标记区别预热中断与有效缓存。额外本地模块或未知记录仍走标准构建。第二种工具链实测后再拆独立适配器。

### A5 · P0 · 相同提示可能吞掉一次撤销 · 源码

[PaneNoticeQueue](../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L164)依据文案、类型和操作标签合并，更新时替换整条记录。[按钮](../kotlin/ktpane-ui/src/dev/ktpane/ui/Forms.kt#L216)只调用当前记录的回调。归档 A、B 时若两条都显示“已归档 / 撤销”，很可能显示 ×2 却只剩 B 的撤销。现有[示例](../templates/showcase/webApp/src/FormExamples.kt#L44)不能分辨两份不同数据。

**改法**　纯提示可以计数合并。含操作的记录默认独立，业务明确标识同一动作时才允许去重。批量撤销由调用方显式提供一次覆盖全组的事务。保留短时 Toast 和可操作通知的不同生命周期。

**验收**　同文案不同对象、同一对象重复事件、回调中再次入队、退出过程中重复点击，每个操作的执行对象和次数都有断言。

### A6 · P1 · 分栏与输入法重复处理焦点 · 源码

[SplitPane](../kotlin/ktpane-ui/src/dev/ktpane/ui/SplitPane.kt#L47)、[PaneScaffold](../kotlin/ktpane-ui/src/dev/ktpane/ui/AdaptivePane.kt#L95)、[PaneMultiSplit](../kotlin/ktpane-ui/src/dev/ktpane/ui/Panels.kt#L181)分别实现拖动、键盘与焦点。拖动结束时有的自行恢复，有的依赖 [Notes](../templates/editor/webApp/src/App.kt#L179)、[Desktop](../templates/desktop/webApp/src/App.kt#L39)、[官网配方](../website/recipes/EditorPreview.kt#L167)补回调。[Runtime](../runtime/web/ktpane.mjs#L15)使用第一个 backing field，无法单靠选择器证明它就是拖动前的编辑目标。

[开发刷新](../src/watch.rs#L38)、[快捷键](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Interactions.kt#L90)、[输入兼容补丁](../runtime/web/compose-ime.mjs#L15)各自观察组词。每次注册快捷键还会增加四个 DOM 监听。

**改法**　先让分隔条共用指针、方向键、语义与结束回调。保留两栏比例、固定宽度、三栏和垂直布局的不同计算。Runtime 按目标追踪组词和最近一次有效焦点，页面快捷键与开发刷新只读该状态。SDK 未加载开发脚本时照常可用，WebKit 和 Blink 专用修复保持局部。单击聚焦分隔条后不得强行夺回焦点。

**验收**　三种容器各放两个可编辑框。拖动后继续逐字输入拼音、换行、跨框、组词中保存、无 compositionend 的失焦、折叠和反向选区都需验证。先跑 [IME 单测](../tests/compose-ime.test.mjs)与[官网输入回归](../tests/website-ime.mjs)，再在真实系统输入法检查候选窗。

## 官网与公开用法

### A7 · P1 · 示例、签名、预览有多个来源 · 实测与源码

- [CLI 构建](../build.rs#L48)复制示例为离线文本。[使用文档](ui.md#L26)要求改完示例再手动复制。[Showcase](../templates/showcase/webApp/src/ExamplePage.kt#L86)和[网站生成器](../website/build.py#L91)各自截取函数并特判 `CoastalCover`。新建时内容一致，编辑后的同步依赖人工。
- 实际读取 20 个 JSON 文件和 Kotlin 目录得到 159 个唯一项、159 个用法和 340 个附加场景，加上 159 个默认演示共 658 个预览。[未发行记录](../CHANGELOG.md#L9)仍写 647。[数量断言](../tests/projects.rs#L258)只适合作为固定版本的快照。
- 实际枚举出 10 个有重载的目录入口。`PaneTextField`、`PaneCarousel`、`PaneChip`、`PaneStat`、`PaneSteps`、`PaneMultiSelect`、`PaneDrawer`、`PaneDialog`、`PaneCommandDock`、`PaneNavRail`。[完整签名被收集](../website/build.py#L334)，但参数表只解析第一个重载。例如 `PaneTextField` 的值回调版与 `PaneCarousel` 的 options 版。
- [预览调度](../website/wasm/build.py#L105)对未知 ID 回到默认示例。[测试](../tests/website-previews.mjs#L30)能发现空画布等问题，无法据此证明实际执行了请求的场景。这是潜在漏检，不能推断现有 658 项均有错。

**改法**　把稳定 ID、别名、分组、最低版本、依赖和平台能力放在一份目录里。源码各有明确作者，默认示例用 Kotlin 文件，附加场景沿用原作者数据。构建阶段生成可执行分发、源码片段和可追踪摘要，CLI 开发模式增量更新生成文本，不改用户手写资源。官网、离线代码页及复制按钮读取同一份结果。空 ID 表示默认，非法非空 ID 显式失败。保留上一版独立 ID 快照，防止目录和测试一起漏项。

**验收**　删除、重命名、加入重载、示例依赖辅助函数、同名冲突和故意错误 ID 均有用例。逐次回传实际运行的组件 ID、场景 ID、源摘要和构建版本。默认截图、交互预览、展示与复制的源码可追溯。术语和键盘说明从交互类别继承，特殊操作逐项覆盖。

## 哪些实现值得合并

下表为源码审查。判断依据是一次缺陷修复要同时改几处，以及两个调用方能否共享行为测试。先在两个调用点迁移，看调用方是否真正删掉重复状态和事件处理。只有更换了文件位置、却需要传入更多回调的抽取应当撤销。

| 候选与证据 | 共享的行为 | 各自保留的差异 | 第一条回归 |
| --- | --- | --- | --- |
| A8a · P1 · [菜单](../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L42)、[桌面菜单](../kotlin/ktpane-ui/src/dev/ktpane/ui/Workspace.kt#L53)、[选择器](../kotlin/ktpane-ui/src/dev/ktpane/ui/Overlays.kt#L168) | 开启、退出动画、退出期间屏蔽输入、还焦一次，复用已有 `overlayProgress` | 右键锚点、选择器值、菜单横向跳转、模态焦点圈 | 关到一半重开，再按 Esc。不能重复执行或把焦点还给已卸载节点 |
| A8b · P1 · [命令](../kotlin/ktpane-ui/src/dev/ktpane/ui/Actions.kt#L149)、[组合框](../kotlin/ktpane-ui/src/dev/ktpane/ui/Inputs.kt#L137)、[命令栏](../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L293)、[表格](../kotlin/ktpane-ui/src/dev/ktpane/ui/DataTable.kt#L95) | 按稳定键定位当前项、跳过禁用行、可见区判定和滚入视口 | 输入法优先级、执行命令、单选与多选的提交规则。表格只复用可见区部分 | 中文候选中按上下键和回车不执行命令。清空和重排后游标仍合法 |
| A9a · P1 · [树](../kotlin/ktpane-ui/src/dev/ktpane/ui/Navigation.kt#L185)、[选择列表](../kotlin/ktpane-ui/src/dev/ktpane/ui/Editing.kt#L52)、[滚动标题](../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L179) | 有界视口、稳定键、焦点锚点、滚动所有权。借鉴 [DataTable 的惰性列表](../kotlin/ktpane-ui/src/dev/ktpane/ui/DataTable.kt#L168) | 树层级、区间选择和标题折叠。已有小集合可继续使用普通布局 | 1 万节点展开到末行后折叠父节点，焦点落在可见祖先。高度约束改变时无嵌套同向滚动冲突 |
| A9b · P2 · [只读表](../kotlin/ktpane-ui/src/dev/ktpane/ui/Tools.kt#L71)与[数据表](../kotlin/ktpane-ui/src/dev/ktpane/ui/DataTable.kt#L29) | 列信息与数值对齐。两处都有前 16 行的数值推断 | 简单文本表不承担排序、搜索和编辑状态 | 金额、空值与本地化数字可显式对齐，切页时列宽不跳 |
| A10 · P2 · [基础图表](../kotlin/ktpane-ui/src/dev/ktpane/ui/Charts.kt#L257)、[Plot](../kotlin/ktpane-ui/src/dev/ktpane/ui/Plots.kt#L336)、[高级图表](../kotlin/ktpane-ui/src/dev/ktpane/ui/Visuals.kt#L340) | 复用已有 `PlotContent`，统一读数、空态、说明表与键鼠选中。先试折线和面积 | 饼图角度、柱图分组、坐标域、缺失点、源索引。不要把所有绘图算法塞进一个开关 | 先悬停再用键盘，筛选或缩窄后明细仍指向正确源值。零与缺失必须可区分 |
| A11 · P2 · [代码块](../kotlin/ktpane-ui/src/dev/ktpane/ui/Display.kt#L69)和[示例页](../templates/showcase/webApp/src/ExamplePage.kt#L102) | 浏览器复制、成功和失败反馈、选中复制降级 | 高亮和导入开关归示例页。SDK 原生剪贴板仍走权限检查 | 拒绝剪贴板时能手动复制，含导入和不含导入的文本逐字节核对 |

### 明确保留的设计

- 单仓库、本地源码、四种模板、三方升级、不可变开发页面、显式注册的草稿恢复都值得保留。组件安装、模板生成与工程升级有共同的文件计划，但用户代码与框架受管文件必须有不同的所有权。
- `AdaptivePane` 的默认断点 600/960 dp、`PaneScaffold` 的 680/920 dp 和 `PaneWorkbench` 的 620 dp 服务不同布局。共享尺寸测量、可覆盖策略和边界测试，不能机械替换成同一对数字。
- `PaneToastHost` 与 `PaneNotification`、`PaneDialog` 与 `PanePopover`、`PaneSelect` 与 `PaneNativeSelect` 有不同的生命周期、语义或宿主。共享可证明相同的规则，保留入口。图表函数参数相似也不足以证明重复实现。
- `ktpane-ui` 负责可组合的交互与渲染，不直接读磁盘或申请系统权限。`ktpane-sdk` 描述受控能力与取消，Runtime 负责浏览器和 WebView 差异，Tauri 执行原生操作。应用决定文件授权、未保存策略和业务数据。

## 复验路径

在有上述两份 CLI 的机器上，仅用临时工程复现。运行前比对二进制摘要，避免重新构建后仍以为是同一版本。

1. 为两份 CLI 各建一个空父目录，用相同工程名和相同模板运行 `new`。记录两份 `ktpane.lock` 的版本、路径及摘要。对四模板循环。
2. 在临时新工程中运行旧 CLI 的 `upgrade --dry-run`，比对所有文件摘要。仅在一次性副本中执行正式升级，分别统计实际内容变化、锁文件失管项和物理删除。再用另一份副本做正向升级，单独对照字体、许可及入口。
3. 在全新 minimal 副本中将主窗口启用清单切换为仅 `secondary`，按 A3 顺序记录退出码与文件变化。此例只验证 CLI 预检，原生拒绝行为由独立 ACL 测试核实。
4. UI 验收以[组件走查](component-audit.md)为起点。所有新用例先在改动前失败，修复后通过，再在至少第二个调用方重放。通过静态检查、真实浏览器和原生 WebView 分列记录。
