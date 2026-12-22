# 1.2.0-alpha.3 · 表情与可选择正文

2026-12-21 · 对应 A3-08、09、10 与 A3-17 的内容目录。基线为 07438385。[W04、W05](replication/06-tickets.md#W04) 中仍未覆盖第三方 GIF 服务、所有序列在各系统的实际画布像素、富文本图片跨应用传输及与原版每种语法的逐帧一致性。

## 数据与组件边界

[表情索引与选择器](../kotlin/ktpane-ui/src/dev/ktpane/ui/Precision.kt#L393)提供两种用法。旧的 `PaneEmojiPicker(items, selected)` 继续接受应用自己的小型列表。新的重载从离线 Unicode 17.0 索引读取 3,944 条 fully-qualified 序列，英文名称来自 [emoji-test.txt](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)，中文名称来自 [CLDR 48](https://github.com/unicode-org/cldr-json/tree/48.0.0/cldr-json)。[生成器](../tests/emoji-index.py)锁定三份输入摘要，数据随源码分发，许可见 [NOTICE](../NOTICE)。没有第三方运行时请求。

```kotlin
val state = rememberPaneEmojiState()
var glyph by remember { mutableStateOf<String?>(null) }
PaneEmojiPicker(state, glyph) { glyph = it }
```

按账户保存最近选择时，在弹层外用 `remember(account) { PaneEmojiState(saved) }` 持有状态。`recent` 最近优先，去重并最多保留 32 项。搜索和分类属于这一轮弹层，应用自行决定是否持久化最近选择。肤色过滤保留包含目标修饰符的所有序列，包括多人组合。允许以字面符号、简中名称或英文 Unicode 名称查找，未收录拼音与全部 CLDR 同义词。

[行内内容](../kotlin/ktpane-ui/src/dev/ktpane/ui/RichText.kt)使用 `PaneReference` 的来源、编号、原文和 UTF-16 位置定位。两个来源可以同时使用 `:pin:`。调用方提供已授权的位图，资源未到或失败时传 null，正文保留可复制的短码。切换来源或异步完成时，用新的不可变资源列表替换旧值。应用持有文件票据和图片缓存。重开时重新解析资源，不把整个解码位图写进草稿。

```kotlin
val a = PaneEmojiResource("route-a", "pin", firstBitmap)
val b = PaneEmojiResource("route-b", "pin", secondBitmap)
PaneRichText(":pin: :pin:",
    references = listOf(a.reference(0), b.reference(6)),
    resources = listOf(a, b))
```

`PaneRichText(String)` 提供结构化引用和 HTTP、HTTPS 文字链接，默认不执行导航。`PaneRichText(AnnotatedString)` 则直接使用调用方的样式和交互。字符串重载只提供基础链接识别，打开之前仍由应用验证允许的来源。没有自动打开网址、运行 HTML 或读取本机文件。

[Markdown](../kotlin/ktpane-ui/src/dev/ktpane/ui/Markdown.kt)只支持标题、行首列表、引用、行内强调、行内代码、普通链接、后置定义、基础表格和围栏代码等子集。每次传入当前完整文本。`documentKey` 在追加时保持稳定，替换消息时应改变。每个连续正文段用同一个可选择文本对象渲染，复制保留格式化后的换行。表格、代码块各有独立选区。整行图片只在显式提供 image 插槽时交给应用解析。原始 Markdown 由应用保存。未实现 CommonMark 全部规则、按 token 增量解析、语法高亮或跨越代码块的一次拖选。

## 实测方法

Jumble 26.11.2 的 [原版表情入口与资源](replication/01-jumble.md#J23) 及 [useEmojiPick](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ExpressionPicker/useEmojiPick.ts) 用短码和来源定位。DeepSeek Harness 0.2.2-rc.5 的 [AssistantMarkdown](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-chat/src/client/chat/AssistantMarkdown.tsx) 与 [分块测试](https://github.com/deepseek-ai/deepseek-harness/blob/9c2670d3bce5275e0d1610272958121af87787bb/packages/client/ui-primitives/tests/markdown-incremental.client.spec.tsx) 用于确定反例。历史原版运行观察见 [JR 记录](replication/observations.md)，与以下独立消费工程的浏览器读数分开。

在一个空目录通过 CLI 生成 minimal 模板后，用 [Content.kt](../tests/consumer/Content.kt) 作为唯一 App.kt。该工程只使用公开 API，不依赖工作台代码。最早的本机迭代用 alpha.2 CLI 生成工程，再覆盖这次的 UI 源文件。Chrome 浏览器测试独立于打包 WebView。仓库根目录复测命令如下。

```sh
target/debug/ktpane new target/a3/content-test
cp tests/consumer/Content.kt target/a3/content-test/webApp/src/App.kt
target/debug/ktpane --project target/a3/content-test web
python3 -m http.server 57941 --bind 127.0.0.1 --directory target/a3/content-test/build/ktpane/web
```

另一终端以能加载 Playwright 的环境运行 `node tests/consumer/content.mjs http://127.0.0.1:57941`。所有鼠标和键盘操作进入实际画布，剪贴板在测试页内拦截，外部网络请求全部拒绝。可通过 `SNAPSHOTS` 指定已存在的本地截图目录。

把 [生成器](../tests/emoji-index.py) 列出的三份固定版本输入放入本地目录，使用包含 FontTools、Brotli 和 uharfbuzz 的 Python 环境执行以下命令。结果文件 `shaping.tsv` 逐项保留原始字符和字形编号。

```sh
python3 tests/emoji-index.py target/a3/rich-data --check \
    --font examples/ime-lab/webApp/composeResources/files/noto-emoji.woff2
```

## 结果与反例

| 编号 | 条件与动作 | 观察 |
| --- | --- | --- |
| A3-08 索引 | Emoji 17.0 与两份 CLDR 48 输入，代码点回读、名称、唯一性、离线 Noto Emoji、HarfBuzz 15.0 | 3,944 序列均有英文和中文名称，分别得到 3,944 个互异非零 COLR 字形。浏览器首屏实际画布抽查程序员、红心、国旗、键帽、家庭组合。家庭组合依旧呈黑白框状 |
| A3-09 同短码 | 同时显示 3 个 `:pin:`，两个来源给出红蓝位图，第三个返回 null。交换前两项 | 两色各 176 像素，最左 x 从 18 和 40 变为 40 和 18。第三个保留短码 |
| A3-09 引用命中 | 在两个图片占位之后点击第二位作者、第二个网址和后置定义链接 | 初验发现两个用户名的点击区域都是 0，点击进入父卡片。SkParagraph 对每个占位只计算一个 UTF-16 单元。将首单元交给占位、其余原文以透明微小字保留后，同一坐标命中 `origin/b`，父卡片次数保持 0 |
| A3-10 复制 | 从标题拖选到引用段并复制，水平滚动长代码，点击复制代码 | 保留标题、段落、列表与换行，代码与独立期待值逐字一致。拦截测试页写入的剪贴板值，不检查系统级粘贴 |
| A3-10 流式分块 | 完整、逐字追加、种子 23 的随机分块，输入 646 个 UTF-16 单元。中途无闭合围栏，文末出现链接定义 | 最终正文区域像素哈希相同，第二个链接触发正确目标，缺失定义和危险链接保留原文。围栏内的伪定义无效。先前一次像素比较保留了不一致的选区高亮，统一鼠标和选区后重测 |
| A3-08 选择器 | 中文搜索“中国”、英文搜索“woman technologist”、向下键和回车、最近、肤色及自定义来源 | 最近选择保留两项。过滤中等肤色后只保留匹配的程序员序列。切至自定义包后点击自绘标记，回调精确到 `route-b:pin:` |
| A3-09～10 独立工程 | macOS arm64，Playwright Chromium 156，1120 × 820，实际 Compose canvas | [脚本](../tests/consumer/content.mjs)通过。7 个链接均来自已授权的标识或 HTTP、HTTPS。正文区域最终像素 SHA-256 为 `425343fa7709a3e8c0d66ef557d791dc02d267cbfac36d85dbd3384684d458ac`，代码 378 个 UTF-16 单元。父级误触、外部请求和页面异常均为 0 |

上述结论限于本地数据、浏览器真实交互与所列反例。字体测试只证明塑形可得到有颜色记录的字形。复制验证覆盖连续正文块以及独立代码块，不覆盖跨越独立表格和图片的一次拖选。逐字追加使用本地输入，不能推断 Harness 向客户端逐字推送。

## 官网与独立交付

- [公开调用例子](../templates/showcase/webApp/src/WorkbenchExamples.kt)从 [Showcase 静态资源](../templates/showcase/web-static/media/) 读取 3 份图片和 1 份测试短片。工作台、CLI 和站点均检查来源。网站内嵌页只允许 blob 媒体，资源桥只读取同源样本。minimal、desktop、editor 模板均未附带这些样本。
- [官网专项](../tests/website-content.mjs)在本地 Chrome 串行操作，7 组通过。命中第二个同名作者、补齐后置定义、图片切换、第二图放大切换与 Esc、MP4 实际时钟推进与暂停、无效源切回正常源、完整离线表情库检索。初测用搜索前已存在的标签作等待条件，可能点中旧帧。改用仅在过滤后可见的搜索结果再点击。只在用户点播放后取样，未在这里验收音频。
- [目录检查](../tests/website-catalog.mjs)核对 167 张目录卡的 334 组裁切与详情链接，另打开并关闭 7 个旧控件。[真实缩略图](../website/wasm/thumbnail-manifest.json)逐个运行 28 组 × 5 色 × 明暗模式，对照 140 张 WebP 中实际使用的 1,670 格。这里的 167 个目录项与研究阶段 167 个公开入口统计范围不同。
- `python3 -B website/check.py --cli target/debug/ktpane` 先查出旧版中继权限清单不一致。按实际宿主能力更新并单独验证后，四个模板、两个工作台、媒体样本、权限和 CLI 快照 `2d498713` 一致。官网源码摘要 `c6d7e326`，244 条 HTML 路由加 Showcase，695 份可编译 Kotlin 示例，9 个配方和 602 条搜索数据。本地静态包审计覆盖 454 个文件、23 份公开 Kotlin 源例。9 个目录回归和 11 个发布审计用例均通过。
- 按 [本地复验步骤](../website/README.md#更新真实组件缩略图) 构建。`tests/website-content.mjs` 与 `tests/website-catalog.mjs` 均在本地站点运行。未触发 CI、推送或官网发布。

### 候选框退场修复后的官网复测

2026-12-21，macOS arm64，本机 Chrome，框架快照 `612a7494`，官网 Kotlin 源码摘要 `e2ba9ca6`。重建 Wasm 与静态站，使用原始像素差阈值重新生成 28 份比对报告，核对 140 张 WebP 的 1,670 格后更新[清单](../website/wasm/thumbnail-manifest.json)。复测 4 个模板命令、2 个工作台、244 个 HTML 路由和 Showcase、695 份示例、9 个配方和 602 条搜索数据。7 组内容交互、167 张目录卡的 334 项检查、7 个旧组件的开合均通过。静态审计核对 454 个文件和 23 份公开源码。目录 9 项、发布审计 11 项本机测试通过。

**修复前的中文缺字反例。** 首轮两组并发采集时，组 0 的 PaneCard 和组 9 的 PaneHoverCard 在明暗两种模式中均出现中文方框，英数正常。两组改为串行后全部通过。未用失败画面替换任何 WebP。另开单个 PaneCard 预览，分别让同一份 `noto-sc.woff2` 正常响应和人为延迟 3.6 秒。前者读回中文。后者在字体响应返回前 95 ms 已把预览标为就绪，等待 2.7 秒后画面仍为方框。[模板入口](../templates/base/webApp/src/Main.kt)读取主字体的时限为 3 秒，超时后改用默认字体。这个单独的反例表明慢响应也可触发故障。并发失败当时没有逐请求计时，无法判定具体原因。

### A3-17 · 官网主字体慢响应复测

[官网加载入口](../website/wasm/boot.mjs)现将合成模块导入与主字体读取并行执行。读取完整的本地 WOFF2，核对文件头和长度后再启动 Compose。只有生成的资源加载器首次请求同一主字体时会读取这份数据，之后恢复原函数。等待主字体超过 12 秒、收到失败响应或字库头损坏时，展示错误与重试入口。该改动只用于官网 Showcase。桌面模板的默认超时、全局 fetch、Emoji 等其他字体的回退策略均未改动。

在本机站点进入任一路由，通过 Playwright 的 `run-code --filename tests/website-fonts.mjs` 运行[慢响应与重试测试](../tests/website-fonts.mjs)。本机 Chrome 使用 320 × 192 CSS 像素、2 倍像素密度，在相同的 PaneCard 检查以下六项。HTTP 失败和慢请求均为本机故障注入。

| 条件 | 独立证据 |
| --- | --- |
| 正常、延迟 3.6 秒 | 禁用主字体缓存，两个场景各只发起一次请求。慢场景在响应前没有标记就绪。截图中的中文标题与按钮区域逐字节相同 |
| HTTP 503、截断资源、无响应直至超时 | 三次均先显示重试按钮，不提前标记就绪。每次点击一次后恢复并通过相同的截图检查，主字体总请求各两次 |
| 详情页父容器 | 打开 `/components/card/`，让主示例的首次字体请求失败。页面移除失败的 iframe，点击「运行示例」后重新加载并读回实际 PaneCard 标识和就绪状态 |

这些检查只验证本地 Chrome 与本次字库。文件头检查不等同于全面验证字体内部结构，弱网下的真实分布和其他浏览器仍待验证。

另外独立抓取整张 640 × 384 像素的 PaneCard。人为延迟 3.6 秒时，修复后就绪时间比主字库响应返回晚 1,247 ms。修复前的慢响应截图摘要为 `94d690ab`，修复前正常加载、修复后正常加载及修复后慢响应的三张 PNG 均为 `605aa782d9a24410af9443042542dde95c703caf78e659998d9c097ae4bd9bbc`。单次时差仅用于确认动作先后。

**最终本地构建。** 官网源码摘要 `8907564c`，框架快照 `612a7494`。两组并发重新核对全部 28 组，原始阈值下 140 张 WebP、1,670 格首轮全部通过。没有重绘任何底图。核对新[校验清单](../website/wasm/thumbnail-manifest.json)、四模板和两工作台，复跑内容交互 7 组、目录定位与链接 334 项和七个旧组件开合，均通过。静态包审计覆盖 454 份文件、23 个公开源码，目录和发布审计分别通过 9 项、11 项测试。仅在本机验证，未发布。
