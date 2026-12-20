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
