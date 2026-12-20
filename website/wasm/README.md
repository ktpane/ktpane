# 官网的 Compose Wasm 示例

在仓库根目录运行。需要 Python 3.11+、支持 Wasm GC 的 Node.js（建议 22+）和 Kotlin 包装脚本所需环境。首次构建会下载工具链和依赖。

```sh
python3 website/wasm/build.py
```

构建器从 Cargo 文件清单中选取模板、UI、SDK 和字体，在 `target/website-wasm/project/` 生成独立 Kotlin 工程。它只编译 Wasm Release，随后验证两个 Wasm 模块、筛选前端依赖并保留项目、字体和 js-joda 许可。临时工程与输出目录都由脚本管理。构建失败时保留上一次成功生成的静态包。

把 `target/website-wasm/showcase/` 整个目录复制到网站根目录的 `showcase/`。应通过 HTTP 提供文件，保留路径结尾的斜线，检查 Wasm 的 MIME 类型为 `application/wasm`。本地独立验证可执行以下命令。

```sh
python3 -m http.server 8098 --bind 127.0.0.1 --directory target/website-wasm/showcase
```

| 链接 | 内容 |
| --- | --- |
| `/showcase/` | 兼容入口，保留离线示例所用的组件工作台 |
| `/showcase/?embed=1&component=PaneButton` | 原有综合示例 |
| `/showcase/?embed=1&component=PaneButton&sample=usage` | 文档的最小用法 |
| `/showcase/?embed=1&component=PaneButton&sample=0&theme=dark&accent=7adebf&padding=0` | 文档中的第一个独立示例 |

独立服务器测试时，把链接中的 `/showcase/` 换成 `http://127.0.0.1:8098/`。组件名需要和模板中的名称完全一致。嵌入模式仅在 `sample` 为空时展示综合示例。未知组件、非空无效样例、未知配方以及同时指定组件和配方都会显示错误并设置 `window.ktpanePreviewError`。

## 验证示例来源

`website/wasm/catalog.py` 读取 Cargo 清单里的 Showcase 示例、`App.kt` 的实际入口和网站 JSON，统一生成 Wasm 分发代码、文档代码块与含导入的源码摘要。公开示例和同文件私有辅助函数都采用独占一行的 `@Composable`、下一行的函数名以及顶格结束的右花括号。辅助函数按 `函数名(` 的调用形式收集，递归纳入且只复制一次。修改示例后按顺序执行下列命令。若想隔离构建，给这几个命令统一设置 `KTPANE_SITE_WASM` 指定中间目录，同时用 `KTPANE_SITE_OUTPUT` 指定另一个静态站点输出目录。

```sh
python3 -B tests/catalog.py
python3 -B website/wasm/build.py
python3 -B website/build.py
python3 -B website/check.py
```

静态生成器会检查生成的 Kotlin 工程、九份配方、UI、SDK、运行时和 CLI 版本是否对应同一份 Wasm 静态包。验证覆盖打包后的脚本、资源和两个 Wasm 模块。缩略图使用浏览器比较真实渲染与现有 WebP，源码或版本变化后按[缩略图检查流程](../README.md#更新真实组件缩略图)重新核验。`website/check.py` 重新读取页面的源码文本并校验 SHA-256。实际执行的组件或配方分支通过 `window.ktpanePreview` 返回 `component`、`sample`、`digest`、`version` 和 `source`。配方使用入口函数名作为 component，sample 为空。文档页发现不匹配时明确提示。用 `tests/catalog-preview.mjs` 对本地站点抽查真实运行、未知编号和离线工作台的复制结果。

交付前还可传入本次编译的 CLI。第一条命令运行官网列出的四个模板创建命令，对照版本、锁文件快照、各模板的应用入口和 Showcase 预览输入。它还会从模板概览里的命令生成 Fieldnotes 和 Studio 两个离线工程，检查默认页面、主窗口权限与工作台源码，不启动桌面窗口。第二条将生成网页中的综合示例、用法、场景和配方提取到新建的 minimal 工程中运行 `ktpane web`。该测试共用一个项目，验证这些代码不依赖 Showcase 未展示的实现。

```sh
python3 -B website/check.py --cli target/debug/ktpane
python3 -B tests/catalog-project.py --cli target/debug/ktpane
```

## 本地示例索引

运行 `python3 -B website/build.py` 会在 `target/website-wasm/catalog-index.json` 生成本地索引。设置 `KTPANE_SITE_WASM` 后，索引跟随该中间目录。它独立于静态网站，没有新增公开路由。检查时使用和生成时相同的中间目录，`website/check.py` 会从当前源文件和站点产物重新计算索引，拒绝缺失或过期的记录。

- `version` 对应 CLI 版本，`previewSourceSha256` 对应 Kotlin 分支回传的 source。模块依赖来自 `webApp` 下标记的模板配置。
- `components` 按名称和样例 ID 查找。空 ID 代表综合示例，`usage` 是最小用法，数字是场景下标。每项记录源文件与函数或 JSON 指针、导入、含导入的代码摘要、使用的 KtPane 模块及额外宿主权限。页面快捷键用到 SDK，不需要额外 Tauri 权限。
- `blocks` 指向 `recipes` 中的 Kotlin 入口及对应页面，`templates` 包含四套工程的原始与渲染后入口摘要和主窗口授权。传入 `--cli` 时会对照实际生成的权限清单。
- `thumbnail` 指明组件默认示例对应的主题图和从零开始的行号。图中左列为浅色，右列为深色。产物路径在 `artifactsSha256` 中指向对应的页面、WebP、脚本或 Wasm 内容摘要。

## 调整预览

- `theme` 接受 `light` 或 `dark`，默认跟随系统。完整工作台仍可自行切换。
- `accent` 为六位 RGB 十六进制值，省略井号。按主题选择有足够对比度的颜色。示例自行指定的局部主题会优先生效。
- `padding` 只用于嵌入模式，默认 18 dp，范围为 0 到 64 dp。布局、图表、工具和独立区块可用到 2560 dp，普通控件最多使用 560 dp。
- `sample` 的数字对应 各个 `website/data/*.json` 中的 `examples` 下标，从 0 开始。每段用法和示例都编译为独立的 `@Composable` 函数。修改 JSON 代码后请重新构建。仅使用可信的仓库源文件作为编译输入。
- `recipe` 选择单独的工作区或区块，例如 `/showcase/?embed=1&recipe=EditorPreview`。源码位于 `website/recipes/`，文件名与入口函数同名。
- 网站内嵌实例通过 `ktpanePreviewWidth` 报告实际 Compose 宽度，通过 `ktpanePreviewHeight` 和 `ktpane-content-resize` 事件报告含内边距的内容高度。测量对象为可滚动区域内的内容，避免把外框高度重复计入。布局实验室按缩放比例换算，弹层另留显示空间。
- 官网专用的 `boot.mjs` 在嵌入模式下合并占满视口的根元素与窗口的重复尺寸通知，保留 Compose 的窗口尺寸监听。切到代码时暂时忽略零尺寸，切回预览时转发第一次有效尺寸，即使视口宽高与切换前相同也能恢复。升级 CMP 时用 `tests/website-resize.mjs` 和 `tests/website-journeys.mjs` 复查 Wasm 导入名称、自动高度、空白帧和隐藏后恢复。桌面模板保持自己的启动入口。
- 页面可以通过 `ktpanePreviewTheme` 切换模式、强调色、完整色板和度量，保留当前实例的状态。此桥接仅用于官网构建。

静态包包含供工作台展示的全部 Kotlin 示例源码。发布时仅拷贝 `showcase/`，请勿将临时 Kotlin 工程、原始编译目录或构建日志一起复制到网站。
