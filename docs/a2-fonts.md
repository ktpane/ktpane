# A2-09　离线天城文显示与回归

2026-12-20 · KtPane 1.2.0-alpha.2 · Apple M4 · macOS arm64。对应[输入验收](alpha2-1.2.md)和 [W04 的分层检查](replication/06-tickets.md#W04)。此处只给两个应用的离线天城文显示记 L3。完整 Emoji 索引、彩色字形、自定义表情与 GIF 需要各自验证。

## 原因与改动

修复前的三份随包字体的 cmap 都没有 क（U+0915）或 ि（U+093F）。编辑状态能保留两个码点，Skiko 在画布上找不到可用字形。模板的 ComposeViewport 关闭网络字体回退，宿主安装其他字体也不能保证画布能读取。

[模板入口](../templates/base/webApp/src/Main.kt)现在并发加载四份本地资源。保持简体中文主字体和 Emoji、符号的后备顺序，最后预载天城文。失败或超时仍可进入应用。[开发模式](../runtime/web/ktpane.mjs)将预取结果交给 Compose 使用。无需增加 Tauri 权限或联网。两款工作台的发布前端与官网 Showcase 均逐字节核对过字体和许可。

[升级流程](compatibility.md)先检查历史锁和入口摘要。四个模板升级、重复升级、原始入口 CRLF、自定义入口保留与降级拒绝通过 [upgrade.py](../tests/upgrade.py)。[doctor 回归](../tests/projects.rs)验证旧版本没有新资源时显示待新增项。新版锁下缺失文件、已带标准字体却缺少许可仍会报错。新资源路径与自有文件冲突时，[升级矩阵](../tests/upgrade_rc.py)要求预览和实际写入同时拒绝。

## 画布像素对照

用 [workbench-fonts.mjs](../tests/workbench-fonts.mjs) 在隔离的无头 Chrome 中打开同一份 Release Wasm 的 Fieldnotes 回复框和 Studio 输入框。测试不调用桌面服务。每个应用分别在局部拦截字体请求使其返回 404 和正常取回本地文件的条件下重载。两组都能启动，天城文字体每次只请求一次。每次输入后将光标置于行首，读取原文，拍摄同一输入框。排除光标区域，统计绿色通道相差超过 35 的像素数。

| 应用 | 天城文字体 | 空白与 ककक | 空白与 किकिकि | ककक 与 किकिकि |
| --- | --- | ---: | ---: | ---: |
| Fieldnotes | 404 | 0 | 0 | 0 |
| Fieldnotes | 已加载 | 174 | 319 | 307 |
| Studio | 404 | 0 | 0 | 0 |
| Studio | 已加载 | 174 | 319 | 307 |

像素数依赖浏览器与缩放。回归检查缺字时的空白和正常时的可见差异，拍摄 12 张局部图供检查。字符簇和排版位置由下面的 HarfBuzz 试验单独核对。浏览器结果不代替系统输入法和原生 WebView 验收。

运行[工作台浏览器预览](../examples/workbench/README.md)后，在仓库根目录执行。结果默认写入 `target/output/playwright/workbench/`。

```sh
WORKBENCH_CHROME=1 node tests/workbench.mjs http://127.0.0.1:57841 fonts
```

## 字库来源与复现

[Google Fonts 的 Noto Sans Devanagari 2.007](https://github.com/google/fonts/tree/2bc5d431b584d89e646214bf6cfa75494e76ceea/ofl/notosansdevanagari) 由 The Noto Project Authors 提供。[原许可](https://github.com/google/fonts/blob/2bc5d431b584d89e646214bf6cfa75494e76ceea/ofl/notosansdevanagari/OFL.txt)与[随包许可](../examples/ime-lab/webApp/composeResources/files/OFL-devanagari.txt)逐字节相同。字重 400、宽度 100，保留天城文及相关扩展，移除不需要的拉丁字母和可变轴。字形替换、定位与分类表 GSUB、GPOS、GDEF 保留。WOFF2 有 227 个字符映射，覆盖 U+0900 至 U+097F。随包增量为字体 47,456 字节及许可 4,386 字节。

[font_coverage.py](../tests/font_coverage.py) 使用 FontTools 4.60.1、Brotli 1.2.0、uharfbuzz 0.57.0（HarfBuzz 15.0.0）验证 10 个样本。对 कि 要求两个字形落在同一簇，左侧元音符先于 क 排出。对含连接符的样本排版后排除不可见控制符，再与原始字体比较每个字形的字符簇、步进量与偏移。10 组一致。子集重编码与仓库文件逐字节相同。固定工具版本用于复现历史压缩结果，正常应用构建无需这些 Python 依赖。

```sh
python3 -B tests/font_coverage.py
# 可选。传入上述 Google Fonts 提交的本地 TTF 原文件，再比对完整字库与 WOFF2。
python3 -B tests/font_coverage.py 'NotoSansDevanagari[wdth,wght].ttf'
```

| 文件 | SHA-256 |
| --- | --- |
| 原始 TTF | `14ec4af41f27482216d1c2229f417ff9b1425e1babb014e57d1d40d03229853e` |
| 随包 WOFF2 | `bfd67216a7b161e89365898f1b34be3388f9942a5dec5597cc1c06c3990354ab` |
| OFL | `a216f6f8d85c7228093e0ee5e258d9d377e6671f68acb4db1930b29583d0f331` |

## 2026-12-23 · 1.2.0-alpha.5 三模式复测

上面表格与原因分析保留 2026-12-20 alpha.2 的原始基线，不改写历史数值。alpha.2 时没有 `web-static/fonts/` 目录包，随包 `noto-devanagari.woff2` 404 就会缺字；alpha.5 起行为已改变：

- 模板 [Main.kt](../templates/base/webApp/src/Main.kt) 并发读取 4 个随包文件（单个 12 秒超时）组装 `PaneBundledFonts` 并经 `LocalPaneBundledFonts` 传给 `PaneTheme`，`PaneTheme` 负责统一装配 `FontFamily`、系统字体优先与回退（完整方案见[字体方案](fonts.md)）。
- 随包 `files/noto-devanagari.woff2` 单独 404 时，UI 自动改用本地目录包 `fonts/noto-sans-devanagari.woff2`（`catalog.json` 中的 `devanagari` 包），天城文照常成形，不再走 alpha.2 的「双缺才显示、单缺也缺字」路径。
- 只有随包文件与对应本地包**同时**不可用（`all-missing`）时天城文才失去字形，且文本内容仍然保留。

同一台机器（Apple M4 · macOS arm64 · 无头 Chromium）重跑 [workbench-fonts.mjs](../tests/workbench-fonts.mjs)。Fieldnotes（`?page=feed`）与 Studio（`?page=chat`）各测 `loaded`（正常）、`files-missing`（仅随包天城文 404）、`all-missing`（随包与本地目录包天城文均 404）三种模式。像素差统计口径与 alpha.2 相同（裁去左侧 10px 光标区、取宽 `min(width-10, 120)`、绿色通道差 > 35 的像素数）：

| 页面 | 模式 | 空白与 ककक | 空白与 किकिकि | ककक 与 किकिकि | 测试断言结果 |
| --- | --- | ---: | ---: | ---: | --- |
| Fieldnotes（输入框 632×63） | `loaded` | 174 | 319 | 307 | PASS（`filesRequests=1`；`base>60, syllable>90, vowel>40`） |
| Fieldnotes（输入框 632×63） | `files-missing` | 174 | 319 | 307 | PASS（本地包兜底后像素差与健康加载完全一致） |
| Fieldnotes（输入框 632×63） | `all-missing` | 0 | 0 | 0 | PASS（`syllable<15`，文本框内容逐次等于输入原文） |
| Studio（输入框 570×42） | `loaded` | 174 | 319 | 307 | PASS（`filesRequests=1`；`base>60, syllable>90, vowel>40`） |
| Studio（输入框 570×42） | `files-missing` | 174 | 319 | 307 | PASS（本地包兜底后像素差与健康加载完全一致） |
| Studio（输入框 570×42） | `all-missing` | 0 | 0 | 0 | PASS（`syllable<15`，文本框内容逐次等于输入原文） |

测试脚本对像素差的断言是阈值（非健康模式 `base>60 && syllable>90 && vowel>40`，双缺模式 `syllable<15`）以及每次 `textContent` 等于输入字符串，`loaded` 模式另断言随包天城文请求次数恰为 1；`packRequests` 只记入返回结果不作硬编码断言。上表数值为实测返回值，并用本次留存的 18 张输入框 PNG 离线重算复核一致。同日字体主链与 `Theme.kt` 文本基底最终定稿后（框架 lock snapshot `41fc08a4389b65b92724c65c34aa0ad060b5b361b50bda505cb3b819d0598e09`，在全新 `minimal` 工程中原样装入工作台 `webApp` 源码与静态资源重新构建，同样无 `__TAURI__`）复跑同一脚本，六组 `base/syllable/vowel` 仍为 `174/319/307` 与 `0/0/0`，测试退出码 0。

本次在隔离构建的工作台前端产物上通过本地静态 HTTP 服务执行（无 `__TAURI__`，不触发系统字体桥），命令形式不变；截图目录可用环境变量 `WORKBENCH_OUT` 指到仓库外目录，避免写入 `target/`：

```sh
WORKBENCH_OUT=<仓库外临时目录> WORKBENCH_CHROME=1 node tests/workbench.mjs http://127.0.0.1:<端口> fonts
```

分级说明：以上为天城文离线渲染在浏览器中的真实子能力与单资源故障回退结果，仍记 **L3**；不代替系统拼音输入法、原生 WebView 窗口内验收或宿主系统字体优先的桌面窗口对照。
