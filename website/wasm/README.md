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
| `/showcase/` | 完整组件工作台 |
| `/showcase/?embed=1&component=PaneButton` | 原有综合示例 |
| `/showcase/?embed=1&component=PaneButton&sample=usage` | 文档的最小用法 |
| `/showcase/?embed=1&component=PaneButton&sample=0&theme=dark&accent=7adebf&padding=0` | 文档中的第一个独立示例 |

独立服务器测试时，把链接中的 `/showcase/` 换成 `http://127.0.0.1:8098/`。组件名需要和模板中的名称完全一致。未知组件回到完整工作台，未知样例回到该组件的综合示例。

- `theme` 接受 `light` 或 `dark`，默认跟随系统。完整工作台仍可自行切换。
- `accent` 为六位 RGB 十六进制值，省略井号。按主题选择有足够对比度的颜色。示例自行指定的局部主题会优先生效。
- `padding` 只用于嵌入模式，默认 18 dp，范围为 0 到 64 dp。布局、图表、工具和独立区块可用到 2560 dp，普通控件最多使用 560 dp。
- `sample` 的数字对应 各个 `website/data/*.json` 中的 `examples` 下标，从 0 开始。每段用法和示例都编译为独立的 `@Composable` 函数。修改 JSON 代码后请重新构建。仅使用可信的仓库源文件作为编译输入。
- `recipe` 选择单独的工作区或区块，例如 `/showcase/?embed=1&recipe=EditorPreview`。源码位于 `website/recipes/`，文件名与入口函数同名。
- 网站内嵌实例通过 `ktpanePreviewWidth` 报告实际 Compose 宽度，通过 `ktpanePreviewHeight` 和 `ktpane-content-resize` 事件报告含内边距的内容高度。测量对象为可滚动区域内的内容，避免把外框高度重复计入。布局实验室按缩放比例换算，弹层另留显示空间。
- 官网专用的 `boot.mjs` 在嵌入模式下合并占满视口的根元素与窗口的重复尺寸通知，保留 Compose 的窗口尺寸监听。切到代码时暂时忽略零尺寸，切回预览时转发第一次有效尺寸，即使视口宽高与切换前相同也能恢复。升级 CMP 时用 `tests/website-resize.mjs` 和 `tests/website-journeys.mjs` 复查 Wasm 导入名称、自动高度、空白帧和隐藏后恢复。桌面模板保持自己的启动入口。
- 页面可以通过 `ktpanePreviewTheme` 切换模式、强调色、完整色板和度量，保留当前实例的状态。此桥接仅用于官网构建。

静态包包含供工作台展示的全部 Kotlin 示例源码。发布时仅拷贝 `showcase/`，请勿将临时 Kotlin 工程、原始编译目录或构建日志一起复制到网站。
