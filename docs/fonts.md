# 字体方案与多语言回退

2026-12-23 · KtPane 1.2.0-alpha.5 · Apple M4 · macOS arm64（Darwin 27）· Kotlin 2.5.0 工具链 Compose Multiplatform Web/Wasm · Chromium（Playwright，无头，DPR=1）。历史天城文离线基线见 [A2-09](a2-fonts.md)，逐包哈希与上游文件来源见 [fonts-provenance.json](fonts-provenance.json)。

本页记录 1.2.0-alpha.5 落地的字体方案：桌面优先读取系统字体、随包字体与本地 `fonts/` 目录包兜底、统一彩色 Emoji、用户通过标准 Compose 字体类型自补字体，以及多文字缺字的按需加载与原地重排。下述「实测」均在上述机器与无头 Chromium 中完成；真实桌面窗口内的目视对照与 Windows/Linux 实机结果未包含在本轮实测内，分别在末节标出。

## 1. 组成与分发

字体分两层存放，互不混淆：

1. **随包 Compose 资源**（`composeResources/files/`，随 Wasm 资源请求加载，各带原 OFL 文本）：
   - `noto-sc.woff2`（简体中文，OFL.txt）
   - `noto-emoji.woff2`（Noto Color Emoji，OFL-emoji.txt）
   - `noto-symbols.woff2`（常用符号，OFL-symbols.txt）
   - `noto-devanagari.woff2`（天城文，OFL-devanagari.txt）
   - 共 4 个字体 + 4 份许可，位于 [examples/ime-lab/webApp/composeResources/files](../examples/ime-lab/webApp/composeResources/files)。`PaneBundledFonts` 的默认实例由模板入口 [Main.kt](../templates/base/webApp/src/Main.kt) 并发读入并通过 `LocalPaneBundledFonts` 传给 `PaneTheme`。
2. **本地静态目录包**（`web-static/fonts/`，按需 HTTP 获取，**绝不嵌入 Wasm**，也不自动预载全部包）：
   - `catalog.json`（version=1，`baseUrl="fonts/"`）：156 个包的 `id`、`file`、`bytes`、`sha256`、`family`、`role`、`scripts`、`ranges`，CJK 包另带 `region`。
   - 156 个 `.woff2`（合计约 20.09 MiB）与 156 份逐包 OFL 文本（`licenses/<id>-OFL.txt`），共 313 个文件。
   - 角色分布：`latin` 1 个（`noto-sans-latin.woff2`，`scripts=["Latn","Grek","Cyrl"]`，**希腊文与西里尔文并入此包**）、`cjk` 5 个（`cjk-sc`/`cjk-tc`/`cjk-hk`/`cjk-jp`/`cjk-kr`）、`emoji` 1 个、`symbols` 1 个、`script` 148 个独立文字子集。
   - `cjk-sc`、`emoji`、`symbols` 三个包是上述随包字体的逐字节副本，保留原 family 名与原 OFL 文件名对应文本，使未提供 `PaneBundledFonts` 的应用也能只靠 `fonts/` 目录完成兜底。
   - `ktpane new` 生成工程时 156 个 `.woff2` 全部写入 `web-static/fonts/`；`ktpane build` / `ktpane web` 原样带进 `build/ktpane/web/fonts/`。

## 2. 上游来源、子集参数与许可合规

- 固定上游：`https://github.com/google/fonts`，提交 `ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9`。维护工具 [build_font_packs.py](../tools/fonts/build_font_packs.py) 从 GitHub git tree API 取目录树，对每个下载文件校验 git blob SHA-1 后才缓存与使用。
- 实例化与子集：`instantiateVariableFont` 固定 `wght=400`（有 `wdth` 轴时固定 `wdth=100`）；`layout_features=["*"]` 保留全部排版特性（GSUB/GPOS/GDEF 不裁剪特性列表），`name_IDs=["*"]`、`name_languages=["*"]`，`USE_HARFBUZZ_REPACKER=False`，输出 WOFF2。
- 过滤规则：`latin` 只保留 `Latn`/`Grek`/`Cyrl`（含相关 `Zinh` 组合记号与标点/货币区间）；CJK 包按 `region` 保留汉字、部首及对应假名/注音/谚文区间；`script` 包只保留自身 `u.script` 命中的码点（排除 `Latn`/`Grek`/`Cyrl`/`Hang` 与 ASCII 字母数字，防止目录包反向抢占基础西文）。
- 构建自检（任一包不过则脚本非零退出，不写不完整目录）：内部 family 名（name ID 1）等于预期值、name ID 0 版权行非空、OFL 文本含 `SIL OPEN FONT LICENSE`、非拉丁/CJK 包不含 ASCII 字母数字、HarfBuzz 对样本字符串的输出字形与 `(cluster, x_advance, y_advance, x_offset, y_offset)` 与未子集化原字体完全一致。
- **改名与许可政策**：除 `cjk-sc`/`emoji`/`symbols` 三份随包原样副本外，其余目录包 family 统一改为 `KtPane Sans <Script>`（同步改写 name IDs 1/2/3/4/6/16，字重类 400），**完整保留 name ID 0 版权行与逐包完整 OFL.txt**。实测固定提交中这批 `OFL.txt` 头部只有 `Copyright 2022 The Noto Project Authors` 与标准 SIL OFL 1.1 文本（未单独填写 Reserved Font Name），统一改名是为了运行时 family 查找确定性和避免与上游保留名策略冲突。
- **三处特殊来源（如实披露的有意差异）**：
  - `tibetan`（`KtPane Sans Tibetan`）与 `yezidi`（`KtPane Sans Yezidi`）：固定提交中没有 `ofl/notosanstibetan` 或 `ofl/notosansyezidi` 目录，分别取自同提交的 `ofl/notoseriftibetan` 与 `ofl/notoserifyezidi`（均为 SIL OFL 1.1）。因此这两个包的骨架为 **Serif 风格**，与其它 Sans 目录包并列时风格不同属预期行为。
  - `mendekikakui`（`KtPane Sans Mende Kikakui`）：来自 `ofl/notosansmendekikakui`。目录名以 `Kikakui` 结尾，旧构建脚本 `endswith("ui")` 后缀排除曾把它误当成 UI 变体剔除；本轮加入显式豁免 `KEEP_UI_SUFFIX_DIRS` 补回。
- **维护脚本与打包同步**：`python3 tools/fonts/build_font_packs.py [id1,id2,...]` 支持部分构建并把结果合并回 `catalog.json` 与 `docs/fonts-provenance.json`（不会把目录缩成子集）。脚本末尾的 `sync_cargo_include()` 会把 `templates/base/web-static/fonts/` 下全部文件同步进根 [Cargo.toml](../Cargo.toml) 的 `package.include`。这一步不可省略：根 [build.rs](../build.rs) 只按 `package.include` 列表生成 `include_bytes!` 嵌入表（`src/scaffold.rs` 的 `FILES`），不在列表里的新字体即使存在于工作区也不会被打进 CLI 或 `ktpane new` 工程。

## 3. 分层与责任边界

| 层 | 位置 | 职责 |
| --- | --- | --- |
| Host / Runtime（Rust Tauri 宿主） | [src-tauri/src/fonts.rs](../templates/base/src-tauri/src/fonts.rs)、`main.rs`、`build.rs`、`capabilities/main.json` | `ktpane_font_system_manifest(locale)` 与 `ktpane_font_system_face(id)` 两条命令。macOS 用 CoreText 枚举并按 locale 选 CJK；Windows 与类 Unix 有字体目录扫描实现（`ttf`/`otf`/`ttc`，深度与文件数有上限）。拆 TTC 为单 face 且保留 `OTTO`/`0x00010000` 魔数与表校验。对 JS 只暴露不透明 `id`（非文件路径，长度 1..64），拒绝未签发或畸形 `id`；单张字节数有上限。命令需 `allow-ktpane-font-system-manifest`、`allow-ktpane-font-system-face` 权限，默认只授予本地 `main` 窗口。 |
| SDK（类型化桥与包目录） | [sdk/Fonts.kt](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Fonts.kt) | `KtPaneFonts.isAvailable`（仅当 `globalThis.__TAURI__.core.invoke` 为函数时为真）、`systemManifest(locale)`、`systemFaceBytes(id)`，返回 `DesktopResult`（`Ok`/`Denied`/`Unavailable`/`Failed`）。识别 Tauri ACL 拒绝（`not allowed` 等）为 `Denied`。`FontPackCatalog` 解析与 `candidatePacks(codePoints, locale)`：非 CJK 包按覆盖码点数打分排序；汉字只放行 `localeCjkRegion(locale)` 对应 CJK 包，谚文额外放行 `kr` 包（非韩语 locale 缺谚文时可用韩文字体兜底）。包字节下载校验同源、HTTP 200、SFNT 魔数、长度 `expectedBytes` 与 `sha256`（内置 FIPS 180-4 SHA-256 实现 `sha256Hex`）。 |
| UI（组装、优先级、缺字监听与重排） | [ui/Fonts.kt](../kotlin/ktpane-ui/src/dev/ktpane/ui/Fonts.kt)、[Theme.kt](../kotlin/ktpane-ui/src/dev/ktpane/ui/Theme.kt) | `PaneFontMode`、`PaneBundledFonts`、`LocalPaneBundledFonts`、`LocalPaneEmojiFontFamily`、`PaneTheme` 参数、`rememberPaneCjkFontFamily(regionTag)`、`LocalPaneFontStatus`。用公开 `WebUnresolvedSymbolsRegistry` 监听未解析码点，按当前 `locale` 取候选包，下载校验后装入当前 `FontFamily.Resolver` 并触发 `WebUnresolvedSymbolsRegistry.onNewFontInstalled()` 原地重排。组装时设 `fontFallbackUrl = null`，绝不请求 `fonts.gstatic.com`。 |

## 4. 公开 API 与行为规则

### 4.1 `PaneTheme` 新增参数（均在 `content` 之前，原有用法源码兼容）

```kotlin
@Composable
fun PaneTheme(
    dark: Boolean = isSystemInDarkTheme(),
    colors: PaneColors = if (dark) DarkPaneColors else LightPaneColors,
    fontMode: PaneFontMode = PaneFontMode.Default,
    locale: String? = null,
    fontFamily: FontFamily? = null,
    extraFonts: List<Font> = emptyList(),
    emojiFontFamily: FontFamily? = null,
    content: @Composable () -> Unit,
)
```

- **`fontMode: PaneFontMode`**（`Default` / `Bundled`）：
  - `Default`：若 `KtPaneFonts.isAvailable`（Tauri 桌面宿主且桥已注入），先请求 `systemManifest(locale)`，读取系统 UI 字体（`ui` 角色）与匹配当前 locale 的系统 CJK 字体（`cjk` 角色），字体字节封装为标准 `Font` 预装；系统字体加载成功时 `LocalPaneFontStatus.systemFontsLoaded = true`，`loadedPackages` 中出现 `system-ui` / `system-cjk`。
  - 系统字体不可用（纯 Web 无 `__TAURI__`）、读取失败或 ACL 被拒（`Denied`）时，自动回退到随包 `noto-sc` 或 `fonts/` 的 `cjk-<region>` 包，不会阻塞应用启动，`ready` 照常变为 `true`，也不把 `Denied` 误报为 `failedPackages` 中的包失败。
  - `Bundled`：完全不调用系统字体 IPC（`invoke` 次数为 0），`systemFontsLoaded` 恒为 `false`，直接使用随包字体与本地包。
- **`locale: String?`**：默认 `null` 时取 `browserLocaleTag()`（`navigator.languages[0] || navigator.language`）。它决定全局默认汉字走哪个 CJK 地区字形：CJK locale 按 `sc`/`tw`/`hk`/`jp`/`kr` 选包（如 `zh-TW` 与 `zh-Hant` 归 `tw`，`ja` 归 `jp`，`ko` 归 `kr`）；非 CJK locale 默认归 `sc`。
- **`fontFamily: FontFamily?`**：非空时作为默认 `LocalTextStyle.fontFamily` 覆盖主文字 `FontFamily`（`textFamily = fontFamily ?: controller.primaryFontFamily`）。优先级高于系统 UI 与默认主字体；未被该字体覆盖的码点仍按解析器的回退链补齐。
- **`extraFonts: List<Font>`**：标准 `androidx.compose.ui.text.font.Font` 列表（只用公开 `Font` 构造器，不碰任何 Internal API）。全部先预装到当前 resolver，并排在主字体链最前面；命中这些字体的字符直接出字形，不再触发对应 `fonts/` 包下载。
- **`emojiFontFamily: FontFamily?`**：覆盖整套 Emoji 来源。非空时不再预装默认彩色 emoji，也不请求 `fonts/emoji.woff2`；`LocalPaneEmojiFontFamily` 提供 `(emojiFamily ?: currentEmoji)`（未传覆盖时指向统一装配的 Emoji 字体；嵌套 `PaneTheme` 若自身无 emoji 字体则继承外层），因此默认与显式覆盖时正文和 `PaneEmojiPicker` 都使用**同一套** Emoji 字体。`PaneEmojiPicker` 自身仍可用参数显式覆盖。

### 4.2 地区字形、显式 Span 与可观察状态

- **`rememberPaneCjkFontFamily(regionTag: String): FontFamily`**（[Fonts.kt](../kotlin/ktpane-ui/src/dev/ktpane/ui/Fonts.kt)）：用于 `Text(text, fontFamily = rememberPaneCjkFontFamily("zh-TW"))` 或 `SpanStyle(fontFamily = rememberPaneCjkFontFamily("ja"))`。按显式传入的地区标签解析（不随外层全局 `locale` 改变），并在当前 `LocalFontFamilyResolver` 上预装对应的 CJK 包。需要在同一行混排多种地区字形时，用多个 `SpanStyle` 分别指定即可。
- **`LocalPaneFontStatus: PaneFontStatus`**：
  - `loadedPackages: Set<String>`：已就绪并装入解析器的包标识（含 `bundled-sc`/`bundled-emoji`/`bundled-symbols`/`bundled-devanagari`、`system-ui`/`system-cjk`、`latin` 或目录包 `id`）。
  - `loadingPackages: Set<String>`：正在加载的包标识。
  - `failedPackages: Set<String>`：多次尝试仍失败、当前未就绪的包标识。
  - `unsupportedCodepoints: Set<Int>`：当前目录没有任何包覆盖的码点（如私用区 `U+E000`）。这些码点进入 `unsupportedCodepoints` 后**不会**反复触发包下载。
  - `systemFontsLoaded: Boolean`：本次初始化是否成功装入宿主系统字体。
  - `ready: Boolean`：首轮字体初始化是否完成。首次初始化未完成前 `PaneTheme` 只画背景色占位，避免未回退字形闪现；首轮完成后的 `locale` 切换保持原内容显示，不闪白、不重挂载。
  - `retry: () -> Unit`：手动重试入口（也可调 `LocalPaneFontStatus.current.retry()`）。清除失败计数与 `failedPackages` 后重新走包选择与加载流程。

### 4.3 失败、重试与本地包兜底规则

1. **随包 4 资源读取失败或超时**（模板 `Main.kt` 单个资源 12s `withTimeoutOrNull`）：对应字节为 `null` 时，UI 层自动改用 `fonts/` 下对应包（`cjk-sc`、`emoji`、`symbols`、`devanagari`）兜底，无需重启或点按钮。
2. **目录包下载/校验失败**：单个包失败计数 `< 3` 时允许在后续缺字扫描中重试；累计 **3 次失败**后停止自动拉取并进入 `failedPackages`，不再空转请求。手动调用 `status.retry()` 清零失败计数后可立即恢复。
3. **Emoji 404**：随包 `noto-emoji.woff2` 404 时回退到 `fonts/emoji.woff2`（随包未损坏时 `/fonts/emoji.woff2` 请求数为 0）。
4. **纯目录包模式**：业务不预装随包字节（如传 `PaneBundledFonts()` 空值）时，`latin`、`cjk-sc`、`emoji`、`symbols`、`devanagari` 等全部从 `fonts/` 目录按需加载并正常渲染。

### 4.4 为什么全局汉字随 locale 切换需要每次重建 `createFontFamilyResolver()`

这是本方案在 Compose/Skia Web 上最关键的机制点（已对照 CMP/Skiko 源码确认，非猜测）：

1. `ParagraphBuilder` 强制把 `FontFamily.Resolver` 转为 `FontFamilyResolverImpl` 并取其内部 Skia `SkiaFontLoader`（因此**不能**给 `LocalFontFamilyResolver` 传自定义实现的 `FontFamily.Resolver` 类，会 `ClassCastException`；公开工厂 `createFontFamilyResolver()` 返回的正是该实现，且自带全新的 `FontCache` 与字体提供器）。
2. Skia 段落 shaping 对每个 `FontListFontFamily` 只解析出**一个主 typeface**（列表里放多个 `Font` 不会让它们依次参与 `findTypefaces`）。主字体没覆盖的汉字落入 `FontCollection` 默认回退 `fallbackForChar`，它按 `TypefaceFontProvider.registeredTypefaces` 的**首次注册先后顺序**挑第一个有字形的 typeface，**不可删除、不可前移**。
3. 因此，如果只在同一个解析器里先注册了 `bundled-sc` 再注册 `cjk-tc`，切到 `zh-TW` 后汉字仍然命中排在最前的 `bundled-sc`——早期实测正是卡在这里。
4. **修复方式（纯公开 API）**：每次 `PaneFontController.initialize` 用公开 `androidx.compose.ui.text.font.createFontFamilyResolver()` 新建一个解析器（新 `FontCache`、新 `fontProvider`、空 `registeredTypefaces` 与全新内部缓存），按序预装 `extraFonts` → `orderedUi`（桌面 `systemUiFonts`；纯 Web SC/默认 locale 为当前 `localeCjkFont` 单字体；其它 locale 为 `latinFont`）→ 统一 Emoji → 宿主系统 CJK → 当前 locale CJK → `symbols` → `devanagari` →（若尚未预装）`latin` → 已缓存的非他区 CJK 脚本包（`cjk-*` 中跳过非当前地区者），最后通过公开 `CompositionLocalProvider(LocalFontFamilyResolver provides controller.fontResolver)` 提供给子树。主文字族 `primaryFontFamily` 取 `extras + orderedUi + emoji + 系统 CJK + 当前 locale CJK + symbols + devanagari`；纯 Web SC/默认 locale 下 `latin` 只预装进解析器作全局回退（提供希腊/西里尔等随包 SC 子集未含的字符），不进入 `orderedUi` 与 `primaryFontFamily` 列表，避免改变拉丁字母/数字/空格的默认度量。`PaneTheme` 的 `LocalTextStyle` 从干净的 `TextStyle(fontFamily = textFamily ?: baseTextStyle.fontFamily)` 构造再设置颜色、字号与行高，不沿用 `LocalTextStyle.current` 的平台默认排版字段（实测沿用会使官网 `14.sp` 行相对随包基线偏移 0.5 CSS px）。
5. `BasicText`/`Text` 把 `fontFamilyResolver` 作为 Modifier 节点参数，`rememberTextMeasurer` 也以 `fontFamilyResolver` 为 remember 键，因此更换 `LocalFontFamilyResolver` 会**原地更新、重新测量与绘制**，而不是销毁重建 Composition。实测 `locale-switch` 连续切换 `zh-CN → zh-TW → ja → ko → zh-CN` 四次后汉字像素哈希依次精确等于四种静态地区基线，且 `mountToken` 不变、`__disposedCount == 0`。

## 5. CLI、升级与权限合并

- **tracked files**：`ktpane.lock` 格式 `format=2`，`files` 映射只跟踪框架与资源文件（`ktpane-sdk/`、`ktpane-ui/`、`src-tauri/`、`web-static/fonts/`、`licenses/` 等），**不包含用户入口 `webApp/src/Main.kt`**（入口由独立指纹机制处理）。`src/upgrade/ktpane-1.2.0-alpha.4.json` 保持冻结，含 **76** 个 tracked files；`tests/fixtures/ktpane-1.2.0-alpha.5.json` 含 **392** 个 tracked files（其中 `web-static/fonts/` 313 个）。
- **从 1.2.0-alpha.4 升级**：两版锁相比新增 316 个 tracked 路径（313 个 `web-static/fonts/` 文件，加 `ktpane-sdk/src/dev/ktpane/sdk/Fonts.kt`、`ktpane-ui/src/dev/ktpane/ui/Fonts.kt`、`src-tauri/src/fonts.rs`），非字体内容变化 6 个（`ktpane-ui/module.yaml`、`Theme.kt`、`licenses/ktpane/NOTICE`、`src-tauri/build.rs`、`src-tauri/src/main.rs`、`src-tauri/tests/acl.rs`）。`src/upgrade.rs` 把 `base.is_none()` 且属于字体资源或 `web-static/fonts/` 的路径放入 `new_fonts`：直接作为新增文件写入；本地原本缺失这些路径时（`local.is_none()`）也不判冲突。升级完成后 392 个 tracked files 与同一 CLI 全新 `new` 的工程逐字节一致，`ktpane.lock` 等于目标快照。
- **冲突与 `--dry-run`**：`src-tauri/src/main.rs` 与 `src-tauri/build.rs` 不参与普通逐字节冲突比较（改走下面的增量合并）；其余 tracked 文件若与升级前快照不同且与目标不同则报 `conflict` 并拒绝写入。`upgrade --dry-run` 不写任何文件。重复 `upgrade` 输出 `No changes`；用 alpha.4 CLI 对 alpha.5 工程执行 `upgrade` 报错且含 `downgrade`。
- **`Main.kt` 入口迁移**：`Main.kt` 属于用户文件。只在其内容（归一化换行后）的 SHA-256 精确命中 `src/fonts.rs` 的 5 种历史模板入口常量（`ORIGINAL`、`EXPANDED`、`SERIAL_ENTRY`、`PARALLEL_ENTRY`、`ALPHA4_ENTRY`）之一时才替换为新版模板入口，并保留原 CRLF 行尾；自定义入口（哪怕只在末尾追加一行 `// my startup`）**逐字节原样保留**。
- **宿主 ACL 与 Rust 挂载点**：对 `src-tauri/build.rs`（`AppManifest::commands`）与 `src-tauri/src/main.rs`（`mod fonts;` 与 `tauri::generate_handler![...]`）分别用 `merge_build_rs` / `merge_main_rs` 做幂等增量合并，已存在的条目不会重复插入；`capabilities/main.json` 保留原有 `permissions` 顺序作为前缀，追加缺失的 `allow-ktpane-font-system-manifest`、`allow-ktpane-font-system-face`（`tests/upgrade.py` 断言 `new_perms[:len(old_perms)] == old_perms` 且新增部分为这两个权限的子集）。

## 6. 验收记录（L0–L5 分级，2026-12-23 实测）

分级口径：L0 缺失，L1 静态，L2 样本交互，L3 真实子能力，L4 真实闭环含失败恢复，L5 加原版对照和独立复用。本方案不对应单一原版应用界面，「原版来源及观察」列记录 Compose/Skia 源码机制定位与改动前观察，与实测观察分开列写。下表「独立证据」中的路径均相对仓库根目录；临时构建产物路径在每次复测时由命令参数传入。

| 编号与动作 | 版本、环境与数据 | 原版来源及观察 | KtPane 调用与责任层 | 步骤、预期、实际及反例 | 独立证据与命中数 | 结论、层级、未测边界 |
| --- | --- | --- | --- | --- | --- | --- |
| F-01 纯 Web 随包与 404 兜底 | alpha.5 stock 工程 `web` 构建，Chromium 无头 1250×850 | 模板 `Main.kt` 读 4 个 `files/` 资源；`ComposeViewport(fontFallbackUrl = null)` | `Main.kt` → `PaneBundledFonts` → `PaneTheme` → `PaneFontController`（UI） | 正常加载：`noto-sc` 等 4 文件各命中 200，彩色 emoji 像素 120；再拦 `noto-emoji.woff2` 404 重开：预期用 `fonts/emoji.woff2` 兜底仍彩色，实际 120。反例：若仍请求远端回退则失败，实测跨源 0 | `tests/offline-fonts.mjs`（经 `tests/font-pipeline.mjs` 调用）；彩色像素正常/缺失均 120 | **L4**（纯 Web 真实闭环含资源 404 恢复）。未含桌面 WebView 窗口内重测 |
| F-02 随包 SC 404 本地包兜底 | alpha.5 stock 与 `custom-font`（模块 `webClient`）工程 | 旧逻辑随包失败仅回退引擎默认字体 | `PaneBundledFonts.sc == null` → 本地包 `cjk-sc`（UI + SDK 校验） | 拦 `/noto-sc.woff2`（custom-font 拦 `/app-sc.woff2`）返 404：预期请求 `fonts/cjk-sc.woff2` 且中文有墨迹。实际两者均请求 `fonts/cjk-sc.woff2` 200 共 1 次，中文 input 原文保留，输入框墨迹 stock 436 / custom 397（阈值 >200）。反例对照：正常模式不请求 `fonts/cjk-sc.woff2`（请求 0） | `tests/font-pipeline.mjs` 中 `stock-sc-resource-404-uses-local-cjk-sc-pack` 与 `custom-font-app-sc-preserved-and-missing-sc-fallback` | **L4**。本地静态 HTTP 环境验证 |
| F-03 桌面 `Default` 系统字体优先（模拟 IPC） | 真实 SF 苹方样本 `ui-400.otf`/`cjk-sc.otf` 字节；页面内注入模拟 `window.__TAURI__.core.invoke`（**模拟桥，非真实桌面进程**） | 浏览器本身不暴露系统字体文件路径；Tauri 宿主 CoreText 可拆 TTC | SDK `KtPaneFonts` 发 `invoke("ktpane_font_system_manifest"/"ktpane_font_system_face")`；UI 预装系统 `Font` | 桥正常返回 manifest 数组与字体 ArrayBuffer：预期 `systemFontsLoaded=true`、`loadedPackages` 含 `system-ui`/`system-cjk` 且两个命令都被调到。实际全部成立，中文预览墨迹 6866。`mode=bundled` 下 `invoke` 调用 0 次、`systemLoaded=false`。桥 reject `"… not allowed …"`（ACL 拒绝串）时 `ready=true`、`systemLoaded=false`、回退 `bundled-sc` 等，中文墨迹 5301，`failedPackages` 空 | `tests/font-pipeline.mjs` 3 个 `simulated-tauri-ipc-*` 用例，全 PASS | **L3**（真实 SDK/UI 代码跑在模拟传输上，未升级为真实桌面进程 L4）。真实桌面窗口内系统字体优先目视对照未测 |
| F-04 宿主 CoreText 与 TTC 拆分（真实原生代码） | macOS arm64，`my-app/src-tauri`（由最终 CLI `new` 生成） | CoreText 字体描述符与 TTC face 索引 | `src-tauri/src/fonts.rs` 单测 + `tests/acl.rs` | 真实 CoreText 枚举发现并提取苹方 SC face（`OTTO` magic 保留），同一苹方 TTC 拆出 SC 与 TC 不同 face 且表名/校验和正确；未签发/畸形 id 拒绝；locale→CJK 候选顺序匹配预期；ACL 要求本地 main 窗口与显式权限 | `cargo test --offline --bins fonts`：**6 passed / 0 failed**；`cargo test --offline --test acl`：**1 passed / 0 failed** | **L3**（真实 CoreText 子能力）。未在真实 WebView 里消费这些字节（F-03 的 `sysbytes` 浏览器渲染覆盖了字节渲染） |
| F-05 字节作标准 `Font` 渲染与字重 | harness `?scene=sysbytes&need=sys`（真实拆出的 SF 400/700 实例与苹方 CFF `OTTO` 字节） | Skia `Font` 支持 OpenType CFF `OTTO` 与字重 | 宿主字节构造成公开 `Font`（`sysUi400`/`sysUi700`/`sysCjk`）传给 `FontFamily` | 4 行 `sys-row-0..3`（西文 400、西文 700、苹方 CJK 字节、默认字体对照）全出字形；700 字重墨迹 / 400 字重墨迹 = 10574 / 6602 ≈ 1.60（断言阈值 > 1.3）；苹方字节行（`sys-row-2`）与默认回退行（`sys-row-3`）像素哈希不同：`eef18fa9` vs `dd57fbcc` | `tests/font-pipeline.mjs` `sysbytes-real-host-font-bytes-as-font`（ink `[6602, 10574, 7671, 7664]`，hashes `["61e59a5c","2b95716f","eef18fa9","dd57fbcc"]`） | **L3**。仅证明宿主提取的字节流在 Compose Web 正常 shaping，不单独证明桌面已选用 |
| F-06 CJK 四地区字形与 locale 联动 | `?scene=cjk&locale=...` 与 `?scene=locale-switch`，`locale=zh-CN/zh-TW/ja/ko`，`SAMPLE_LINE="骨直海真"` | 旧单解析器按注册顺序回退，`bundled-sc` 永远压过后加的 `cjk-tc`（早期实测失败已定位） | `createFontFamilyResolver()`（公开）+ `LocalFontFamilyResolver` + `rememberPaneCjkFontFamily` | 静态四 locale 下 `row0..3`（显式 sc/tc/jp/kr）哈希恒为 `ca0ec079`/`b8889821`/`9da1a00a`/`d53725fa`（两两不同、不随外层 locale 变）；`row4`（全局默认）哈希精确等于当前 locale 对应行。`locale-switch` 依次点 `To zh-TW`/`To ja`/`To ko`/`To zh-CN`：4 次哈希依次精确命中静态基线，`mountToken` 不变，`disposed=0`，`errors=[]` | `tests/font-pipeline.mjs` `cjk-four-locales-and-global-locale-match`、`cjk-locale-switch-no-remount`；各 4 locale 命中 | **L3**（浏览器端真实重排闭环；因核心机制与 Compose/Skia 原版代码对照一致记至 L3+，未在独立非 KtPane 消费工程另跑 locale 切换，故不记 L5） |
| F-07 单行混排地区字形与显式 `fontFamily` | `zh-TW` locale 下 `cjk-row-5`（sc/tc/jp 三个「骨」Span）；`?fontFamily=jp`/`kr`/默认 | `SpanStyle(fontFamily=...)` 标准分段 | `rememberPaneCjkFontFamily` 用于 `SpanStyle`；`PaneTheme.fontFamily` | 三段「骨」像素哈希 `4ae9f582`/`b2b70ae4`/`10dcd0ab` 两两不同（ink 1033/1041/989）；`zh-TW` 下全局加载 CJK 仅 `cjk-tc`。`fontFamily` 默认/`jp`/`kr` 三态 `row4` 哈希 `ca0ec079`/`9da1a00a`/`d53725fa` 三者不同 | `tests/font-pipeline.mjs` `cjk-mixed-spans-single-line`、`font-family-explicit-priority` | **L3** |
| F-08 统一 Emoji 与覆盖不混默认彩色 | `?scene=emoji` 默认、`emojiFont=partial`（只含 `😀` 的覆盖字体）、`emojiFont=latin`（非彩色字体覆盖）。9 行依次为 `😀`、`❤`、`❤️`、`👩🏽‍💻`、`👨‍👩‍👧‍👦`、`🇨🇳`、`1️⃣`、`123`、`✓↔★` | 若同时注册默认彩色 emoji，覆盖后未覆盖 emoji 仍会彩色（用户明确排除的行为） | `PaneTheme.emojiFontFamily` + `LocalPaneEmojiFontFamily` + `PaneEmojiPicker` | 默认 `rowSat`（`max-min>70`）为 `[1164, 1246, 1246, 262, 0, 1457, 0, 0, 0]`（断言 row 0/1/2 > 500、row 3 > 50、row 5 > 200），`rowSat25`（阈值 >25）为 `[1387, 1265, 1265, 718, 0, 1503, 1810, 0, 0]`；picker 默认 `😀` 按钮 `sat=365, ink=439`。`partial`：`rowSat=[1164,0,0,0,0,0,0,0,0]` 且 `rowSat25` 其余 8 行也全 0（`😀` 行精确等于默认 1164/1387），picker 按钮 `sat=365, ink=439` 与默认完全相等，`loadedEmoji=["custom-emoji"]` 不含 `bundled-emoji`。`latin` 覆盖：9 行 `rowSat` 与 `rowSat25` 全 0，picker 按钮 `sat=0, ink=0`。三种情况 `/fonts/emoji.woff2` 请求均为 0，跨源与 JS 错误均为 0 | `tests/font-pipeline.mjs` `emoji-unified-default-and-override`（3 场景 × 9 行双阈值采样 + 3 次 picker 按钮采样） | **L3**。注意 `1️⃣`（row 6）键帽是低饱和青蓝色（`sat=0`、`sat25=1810`），`👨‍👩‍👧‍👦`（row 4）家庭 ZWJ 为黑白剪影（两阈值均 0，见第 7 节），`✓↔★`（row 8）普通符号对照现由随包 SC 渲染黑白字形（两阈值均 0） |
| F-09 多文字按需加载与原地重排 | 20 个子项：`noBundled=1` 下 14 个独立脚本 + 希腊/西里尔 + 藏文/Mende/Yezidi + `extraFonts`/`noBundled` | 缺字只上报码点，需确认装包后无需重挂载即可重排 | `WebUnresolvedSymbolsRegistry` listener + `candidatePacks` + 预装新字体 + `onNewFontInstalled()` | 阿拉伯(1009)、希伯来(1016)、天城文(1307)、孟加拉(743)、泰米尔(1372)、泰卢固(1126)、卡纳达(1098)、马拉雅拉姆(1358)、泰文(1304)、老挝(783)、缅甸(939)、高棉(615)、格鲁吉亚(1392)、亚美尼亚(1099) 14 个脚本（括号内为 ink，区间 **615–1392**，断言 > 80）全部满足：`loadedPackages` 含对应包 id、`failedPackages` 空、文本原文保留、`disposed=0`、跨源 0、JS 错误 0。希腊/西里尔（ink 6937）由初始预装的 `latin` 包在解析器回退链中兜底渲染（随包 SC 子集不含这些字形），总包请求恰为初始 5 个（`packRequests=5`）、无额外下载。藏文（`tibetan`）、Mende（`mendekikakui`）、Yezidi（`yezidi`）均加载对应包并出字形（ink 5188 / 1012 / 594）。`extraFonts=arabic` 时输入阿拉伯文请求 `noto-sans-arabic.woff2` **0** 次（ink 985）。`noBundled=1` 纯目录包默认预览 loaded 为 `["latin","cjk-sc","emoji","symbols","devanagari"]`，ink 2488、彩色像素 749 | `tests/font-pipeline.mjs` `scripts-14-dynamic-packs-and-extra-priority`（`count=20` 子项全 PASS，跨源请求合计 0） | **L3**（真实加载与原地重排闭环；本组无网络故障注入故不记 L4） |
| F-10 键盘输入与按钮追加组合 | `?scene=scripts&noBundled=1&initial=مرحبا`，`mouse.click` 聚焦 + `End` + `keyboard.insertText(" নমস্কার")` + 点 `"Add batch two"` | 需区分文本模型更新与字形回退重排 | `PaneTextField` + `LocalPaneFontStatus` | 断言并实测 `__harnessText="مرحبا নমস্কার العربية ελληνικά русский हिन्दी ไทย"`（含 `مرحبا`/`নমস্কার`/`ελληνικά`），`loadedPackages` 含 `arabic` 与 `bengali`（完整列表 `["latin","cjk-sc","emoji","symbols","devanagari","arabic","indicsiyaqnumbers","bengali","thai"]`），`failedPackages` 空，ink 4764（断言 > 300），`disposed=0`，JS 错误 0 | `tests/font-pipeline.mjs` `scripts-keyboard-and-button-interaction` | **L3**。合成键盘事件 `insertText`，非系统拼音 IME 组词窗测试（拼音组词不在本字体用例范围） |
| F-11 失败收敛、PUA 防风暴与手动 `retry()` 恢复 | `?scene=status`，拦截 `/fonts/noto-sans-arabic.woff2` 首次阶段返回 HTTP 500；另输入 `U+E000` | 无上限重试会打满网络；PUA 无包可覆盖 | `PaneFontStatus.failedPackages` / `unsupportedCodepoints` / `retry()` | 阿拉伯包持续 500：自动请求次数到 **3** 后停止，再等 5s 仍为 3，`failedPackages=["arabic"]`，输入文本 `مرحبا بالعالم` 不变。解除 500 后点击 UI 内 `status.retry()` 按钮：`failedPackages` 清空、`loadedPackages` 含 `arabic`，预览墨迹 **450 → 2924**，像素哈希变化（证明真实阿拉伯字形替换掉占位），`unhandledrejection` 0，`disposed=0`。PUA `U+E000`：进入 `unsupportedCodepoints=[57344]`，随后 4.5s `/fonts/*.woff2` 请求数 **1 → 1** 零增长 | `tests/font-pipeline.mjs` `status-pua-and-arabic-500-retry-recovery` | **L4**（浏览器真实闭环含网络 500 故障注入与手动恢复） |
| F-12 工作台三模式天城文与独立模块自定义字体 | `examples/workbench` 生成的工程（`?page=feed` 与 `?page=chat`）+ `alpha_builds.py` `custom-font`（模块 `webClient`，自有 `app-sc` 字体与许可） | 工作台与自定义入口均依赖 `PaneTheme` 默认回退链 | `PaneTheme` 默认参数（`fontMode=Default`）+ 本地包兜底 | 工作台 feed/chat × `loaded`/`files-missing`/`all-missing` 共 6 组：每次输入后文本框 `textContent` 与目标字符串精确相等。实测 `base/syllable/vowel`（裁去光标区后绿色通道差 >35 的像素数）三组模式分别为：feed `174/319/307`、`174/319/307`、`0/0/0`；chat 同为 `174/319/307`、`174/319/307`、`0/0/0`（用留存的 18 张 PNG 离线重算复核一致）。测试断言阈值：`loaded` 时 `filesRequests==1`；非 `all-missing` 时 `base>60 && syllable>90 && vowel>40`；`all-missing` 时 `syllable<15`（`packRequests` 只记录进返回值，无硬断言数值）。`custom-font`：`custom-font PASS webClient, preserved entry and 10 packaged resources`（保留自定义入口与 10 个打包资源） | `tests/workbench.mjs ... fonts`（经 `tests/workbench-fonts.mjs`）exit 0，6 组全 PASS；`tests/alpha_builds.py` 输出 `custom-font PASS` | **L3**（真实工作台前端渲染闭环；未启动工作台原生桌面窗口与 relay） |
| F-13 官网本地构建与线上正式站部署字体 | 2026-12-23，macOS arm64，Chromium（playwright-cli / Playwright）；Cloudflare Pages Direct Upload 项目 `ktpane`（生产分支 `main`），正式站 `https://ktpane.aporia.top` 与 `https://ktpane.pages.dev`；提交 `59c6450`（字体方案）与 `bd27552`（验收链路修复）；Site SHA-256 `f28afea702847a224ad5f464dddb9e055c43a7ee824beff0fedbb6dde03ff9d7`（774 文件，77,561,633 字节） | `website/wasm/boot.mjs` 预拉 4MB SC 字体（12s `AbortSignal.timeout`），失败写「无法启动」并给「重新加载」按钮（有意保留，未改）；原父页 viewer 上限 25s、发布测试全量 `context.route` 拦截（本轮实测暴露问题后最小调整） | 官网 `boot.mjs`（未改）+ `website/assets/live.js`（viewer 上限 25s→60s，启动/预览校验失败仍立即恢复按钮）+ `tests/website-published.mjs`（全量 route 改为 `request` 事件被动监听，跨源与非 GET/HEAD 仍记 `errors`）+ `PaneTheme` + 156 包目录 | 部署链：`deploy.py build`、`deploy.py preview` 均 rc=0（预览 `https://9cf6f8e1.ktpane.pages.dev`，`preview.json` 由官方脚本写入匹配 sha256）。`production` 多次上传 `main` 成功且正式域名 HTML sha256 与本地一致，但单命令要求一次调用内连过两个独立缓存 context 的 `browser_checks` 且全程 HTTP 不耗尽 SSL EOF 重试；本机代理（FlClash TUN 出口）链路在 175–800+ KB/s 剧烈抖动并伴 `SSL: UNEXPECTED_EOF_WHILE_READING`，`production` 未单次全连过（其中 `773be354` 那次部署 URL 完整 `verify`、`ktpane.pages.dev` 与 `aporia.top` 的 HTTP `verify` 均 PASS，末次 `aporia.top` 浏览器验收卡在 `radio-group` 首次字体 12s 预拉超时，`errors:[]`）。改用同一 `verify()` 的官方 `deploy.py verify --url https://ktpane.aporia.top` 第 1 次即 rc=0；`check_all_pages` 245/245 页通过。线上直连（不经本地代理）：catalog 156 包，woff2 156/156 字节数与 sha256 匹配、OFL 156/156 含许可文本；直连 `/components/radio-group/` 与 `/showcase/?component=PaneCard&theme=light&padding=8&embed=1` 均第 1 次 `ktpaneReady=true`，各 5 个 woff2 全来自正式站且 200、无 >=400、无 pageerror。线上 `/showcase/` 364/364 文件证明与本地逐字节一致后，在与线上字节等价的本地磁盘产物上用官方 CLI 跑未改动测试：`website-fonts.mjs` `normal`/`slow` `requests=1,retry=false`，`503`/`truncated`/`timeout` `requests=2,retry=true`，`embedded` `{"denied":true,"recovered":true}`；`offline-fonts.mjs` `fonts=4,emojiPixels=120,missingEmojiPixels=120,missingFontBooted=true`。反例自测：被动监听下注入跨源 GET 或同源 POST 均使 `website-published.mjs` 以 `Browser errors` 失败。另实测「现场跨国拉完再一次性下发」的回源代理跑上述 16s/20s 超时测试会因代理冷拉 20MB wasm 导致超时（2 项 FAIL），改用与线上字节等价的本地磁盘服务后通过 | `deploy.py build`/`preview`/`verify --url https://ktpane.aporia.top` 退出码均 0；正式站 `verify` 浏览器回执 `passed` 6 项全过、`components=169`、`emojiPixels=339`、`resources` 8/8；`check_all_pages` 输出 `Verified all 245 sitemap pages`；线上字体命中 `woff2=156/156`、`licenses=156/156`、直连两页字体响应各 5/5 200；线上与本地字节等价 `52/52` 静态文件 + `156/156` woff2 sha256 + `156/156` OFL = `364/364`；字节等价产物上 `website-fonts.mjs` 6 模式与 `offline-fonts.mjs` 全 PASS | **L4**（正式站真实上传生效、线上回读、直连浏览器 Wasm/字体渲染与故障恢复契约闭环）。边界：`production` 单命令未拿到一次调用内全连过的 rc=0（上传已成功生效，正式站已用同一 `verify` 函数独立验收通过）；慢链路分给字体的带宽 <330 KB/s 时首载预览仍可能触发 `boot.mjs` 12s 预拉超时，需用户手动点「运行示例」/「重新加载」（不自动重试为既有契约） |
| F-14 升级、回滚、打包与 Rust 全量 | 最终 CLI `1.2.0-alpha.5`（fixture 392 tracked files）与冻结 `1.2.0-alpha.4` CLI | `src/upgrade/*.json` 历史快照机制 | `src/upgrade.rs`、`src/fonts.rs`、ACL 合并、Cargo 源码归档 | 根 `cargo test --offline` rc=0（各 test target 均 `0 failed`；存在既有 `ignored` 用例，如要求本机安装 Harness 的 `studio_desktop_sdk`）。`upgrade.py` rc=0：四模板 `1.2.0-alpha.4 -> 1.2.0-alpha.5`，输出 `4 updated framework files`（排除增量合并的 `main.rs`/`build.rs` 后的变更 tracked 文件数）；断言 `custom` 入口逐字节保留、`crlf` 入口迁移且保留 CRLF、`--dry-run` 零写入、冲突拒绝写入且不破坏本地修改、升级后 392 tracked files 与 `new` 逐字节一致、重复 `No changes`、降级报 `downgrade`。`upgrade_rc.py` rc=0：四模板冲突保护、断点恢复、回滚后文件哈希与备份一致。`alpha_builds.py` rc=0：四模板 fresh 与 upgraded 共 8 个原生 release 构建 PASS 且 snapshot 同为 `41fc08a4389b65b92724c65c34aa0ad060b5b361b50bda505cb3b819d0598e09`，`custom-font` PASS。`packaging.py` rc=0：归档 `Packaged 473 files`、`Verified 473 source files`，模板安装文件清单 `Verified minimal (408 files)`、`desktop (408 files)`、`editor (408 files)`、`showcase (459 files)`，并从源码归档离线安装 CLI 构建验证 | 命令见第 8 节；日志均为对应脚本 rc=0；fixture 与 `catalog.json` 的 156 包 id 集合一致 | **L4**（工具链与文件契约闭环含冲突与回滚）。`alpha_builds` 构建的是可执行宿主文件，未启动 GUI 窗口 |

## 7. 已知边界、有意差异与未测项

- **纯 Web 浏览器读不到系统字体文件**：`KtPaneFonts.isAvailable` 为 false 时 `Default` 与 `Bundled` 都不发宿主 IPC，差别在于目录包回退链一致走随包 + `fonts/`。在浏览器里想要完全固定字形请显式传 `fontMode = PaneFontMode.Bundled` 或传 `fontFamily`/`emojiFontFamily`。
- **Windows 与 Linux 系统字体发现未实机运行**：`src-tauri/src/fonts.rs` 为 Windows（目录扫描 + `ttf`/`otf`/`ttc` 拆 face）与 Linux 等（`/usr/share/fonts`、`~/.local/share/fonts` 等目录扫描）写了平台分支，但本轮只在 macOS arm64 上运行过真实宿主单测；Windows/Linux 上需自行验证 `systemFontsLoaded` 与回退行为（失败会自动回退随包字体，不会卡住启动）。
- **未启动真实 Tauri 桌面窗口做端到端字体目视对照**：本轮验证了宿主 CoreText 真实提取与 ACL（Rust 测试）、提取出的真实系统字体字节在 Wasm 画布上的渲染、以及模拟 `__TAURI__.core.invoke` 桥下的完整 SDK/UI 流程（明确标注 `simulated-tauri-ipc`），但没有启动打包后的 `.app` 窗口去比对系统苹方/SF 与随包字体的实际选用。
- **Emoji 边界**：
  - `emojiFontFamily` 一旦覆盖，未覆盖的 emoji **不会**再偷偷回退到随包彩色 emoji（这是明确的有意行为，防止同一界面出现两套 emoji 风格）。用户若只覆盖部分 emoji，需要自行在 `FontFamily` 列表中把备用字体一并组入。
  - `👨‍👩‍👧‍👦` 家庭 ZWJ 序列在随包 `noto-emoji.woff2` 下呈黑白家庭剪影（`sat=0`，`sat25=0`），与 `PaneEmojiPicker` 默认 `includeFamilySequences = false` 的设计一致；它不是彩色家庭 emoji。`1️⃣` 键帽是低饱和青蓝色，用高色度阈值（>70）检测会误报为黑白，自动化请用参考像素对比或阈值 >25 配合基线。
- **Serif 骨架的藏文与 Yezidi**：`tibetan` 与 `yezidi` 来自 `Noto Serif Tibetan` / `Noto Serif Yezidi`（同提交无对应 Sans 目录），族名虽统一为 `KtPane Sans Tibetan` / `KtPane Sans Yezidi`，但字形风格是 Serif。
- **希腊文与西里尔文没有独立包 id**：它们位于 `latin` 包（`noto-sans-latin.woff2`）的 `ranges` 与 `scripts` 中，随初始 `latin` 预装，不会也不应出现 `greek`/`cyrillic` 包请求。
- **未覆盖的文字区块与排版差异**：目录共 156 包，其中 `script` 包覆盖 **143** 个 OpenType script 标签（另有 `latin` 覆盖 `Latn`/`Grek`/`Cyrl`，CJK 5 包覆盖汉字、假名、注音与谚文，加 `emoji`/`symbols`），不等于覆盖 Unicode 全部文字区块。当缺字码点在 `catalog.json` 的所有包 `ranges` 中都找不到候选包时，UI 会将其计入 `unsupportedCodepoints` 并停止为它重复拉包；此时字符只能依赖解析器中已预装的字体（桌面系统字体或用户自补字体），若已装字体也不含该字形就会缺字。蒙古文传统竖排方向、复杂文字竖排与输入法候选窗位置不属于本次验收范围。
- **官网预览重载与模板本地兜底的差异**：普通生成工程在随包字体 503/404 时由 UI 层自动换本地 `fonts/` 包兜底；官网 `showcase` 的预览启动器 `website/wasm/boot.mjs` 仍保留 JS 层预拉 SC 字体并在失败时提供「重新加载」按钮（文档页内嵌 iframe 则由父页 viewer 提供重试）。这是保留的预览隔离策略，不是缺陷。
- **官网慢链路首载与 viewer 60s 上限**：本轮将 `website/assets/live.js` 内嵌预览等待上限由 25s（250×100ms）提到 60s（600×100ms），避免慢链路上 Wasm 与预装字体包仍在正常下载时被父页误杀；`boot.mjs` 的 12s SC 字体预拉超时与「不自动重试、手动点按钮恢复」契约保持不变（由 `tests/website-fonts.mjs` 锁定并实测 6 模式通过）。在首载并发约 26MB（4MB 字体 + 13.3MB `webApp.wasm` + 7.4MB `skiko.wasm` + JS）共享窄带代理链路时，分给字体的带宽低于约 330 KB/s 即可能触发 12s 预拉超时，首次预览提示失败后手动点击「运行示例」或「重新加载」可恢复（`max-age=300` 内已缓存字体不再重复下载）。`tests/website-published.mjs` 将全量 `context.route` 改为 `context.on("request")` 被动监听以消除 Fetch 拦截管道阻塞，跨源与非 GET/HEAD 请求仍会记入 `errors` 判失败（已做正反例验证）。

## 8. 复现入口

前置：已用当前源码构建 CLI（`cargo build --offline`），并准备一个空目录生成 stock 工程、一个带字体场景 harness 的工程（测试工程里的场景与参数名称见 `tests/font-pipeline.mjs` 中的查询串与 `aria-label`）。

```sh
# 1. CLI 与升级矩阵（用临时输出目录，勿写入仓库 target）
cargo build --offline
CARGO_TARGET_DIR=<临时目录>/cargo-test cargo test --offline -- --test-threads=4
python3 -B tests/upgrade.py <alpha4-cli路径> <alpha5-cli路径>
python3 -B tests/upgrade_rc.py <alpha4-cli路径> <alpha5-cli路径> <全新空目录>
CARGO_TARGET_DIR=<临时目录>/alpha-builds-cargo python3 -B tests/alpha_builds.py <alpha4-cli路径> <alpha5-cli路径> <另一全新空目录>

# 2. 浏览器字体管线（Playwright 路径可用环境变量 KTPANE_PLAYWRIGHT 或 --playwright 指定）
KTPANE_PLAYWRIGHT=<playwright 模块目录> node tests/font-pipeline.mjs \
  --stock <stock工程>/build/ktpane/web \
  --harness <harness工程>/build/ktpane/web \
  --custom-font <alpha_builds输出目录>/custom-font/build/ktpane/web \
  --ui-font <系统西文样本.otf> --cjk-font <系统CJK样本.otf> \
  --out <临时报告路径.json>

# 3. 工作台字体三模式（先由 examples/workbench/create.py 生成工程并执行 ktpane web）
WORKBENCH_OUT=<临时截图目录> node tests/workbench.mjs http://127.0.0.1:<端口> fonts

# 4. 官网 showcase 隔离构建（不部署；KTPANE_SITE_WASM 必须指向全新空目录）
KTPANE_SITE_WASM=<全新目录> python3 -B website/wasm/build.py
KTPANE_SITE_WASM=<同一目录> KTPANE_SITE_OUTPUT=<另一全新目录> python3 -B website/build.py

# 5. 官网正式站只读验收（需设置 PLAYWRIGHT_CLI 指向可执行的 playwright-cli）
python3 -u -B website/deploy.py verify --url https://ktpane.aporia.top
# --all-pages 会先再跑一遍上面的完整 verify，再逐字节比对 245 个 sitemap 页面
python3 -u -B website/deploy.py verify --url https://ktpane.aporia.top --all-pages
# 本地等价产物的字体契约（127.0.0.1 静态服务指向 target/website 后）
playwright-cli --session=kt-fonts open http://127.0.0.1:<端口>/showcase/
playwright-cli --session=kt-fonts run-code --filename tests/website-fonts.mjs
playwright-cli --session=kt-fonts run-code --filename tests/offline-fonts.mjs
playwright-cli --session=kt-fonts close
```

维护字体包本身（仅维护者执行，会访问 `raw.githubusercontent.com` 拉取固定提交字体并校验 git blob SHA-1；普通构建和使用完全离线）：

```sh
python3 tools/fonts/build_font_packs.py                  # 全量重建并同步 catalog/provenance/Cargo.toml include
python3 tools/fonts/build_font_packs.py tibetan          # 只重建指定 id 并合并回完整目录（自动同步 Cargo.toml include）
```
