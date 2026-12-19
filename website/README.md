# KtPane 官网

在仓库根目录执行以下命令。使用 Python 3.11+、支持 Wasm GC 的 Node.js 和项目的 Kotlin Toolchain。首次运行会准备工具链与依赖。

```sh
python3 website/wasm/build.py
python3 website/build.py
python3 website/check.py
npx wrangler@4.156.0 pages dev target/website --ip 127.0.0.1 --port 60605
```

打开 [本地首页](http://127.0.0.1:60605/)。预览服务仅绑定回环地址，整个站点由静态文件组成，无需 Cloudflare 账号、Tauri 宿主或线上部署。

## 八个栏目

| 路径 | 二级页面 | 可以尝试 |
| --- | ---: | --- |
| `/docs/` | 11 | 按系统查看环境与创建命令、浏览项目结构、比较中文输入、查询组件对照表 |
| `/components/` | 159 | 检索中英文名称、目录试用、切换场景、查看 Kotlin 源码及参数默认值 |
| `/layouts/` | 7 | 输入容器宽度、检查临界值、调整预览比例、拖动分栏和复制实验链接 |
| `/blocks/` | 6 | 操作文件工作区、编辑与预览、设置、退出确认、命令中心和数据看板，复制合并的 App.kt |
| `/charts/` | 23 | 浏览数据状态、交互图形和自定义图层，核对读数与数据表 |
| `/themes/` | 6 | 配色、明暗对照、字号、密度和圆角，复制 Kotlin 主题或分享参数 |
| `/templates/` | 4 | 比较模板、填写项目名称与应用标识、检查创建命令 |
| `/sdk/` | 10 | 预览 Tauri 权限变化、对照浏览器行为和桌面调用、检查快捷键 |

`/docs/component-map/` 以 [PanelUI Web](https://panelui.dev/docs/web/components) 的 72 个通用组件、21 个图表，以及 [shadcn/ui](https://ui.shadcn.com/docs/components) 的 66 个目录条目为参照。重叠项合并后指向 126 个 KtPane 组件。其余 33 个覆盖更多桌面编辑、布局和展示场景。这里只按用途建立索引，组件的可用参数和状态见 Kotlin 详情。移动端专用目录不计入桌面 Web 的覆盖范围。

## 页面与数据

| 路径 | 主要用途 |
| --- | --- |
| `/` | 选择主题、操作网页中的示例数据、改变真实 Compose 工作区的容器宽度 |
| `/components/` | 按用途浏览和筛选组件，用「试用」在目录中打开真实的 Kotlin 示例 |
| `/components/button/` 等 | 运行综合示例、查看最简用法与分场景代码、检查 API 类型与默认值 |
| `/showcase/` | 单独打开完整 Compose 工作台。嵌入参数见 [Wasm 说明](wasm/README.md) |
| `/examples/` | 旧链接跳转到 `/templates/` |

首页组件墙和目录小样使用 HTML、CSS、JavaScript。任务、统计、文件、日历与通知使用本地演示数据，操作不会发布内容或改动真实文件。主题使用浏览器本地存储。

工作区、目录试用和详情页预览由 Compose Wasm 绘制。滚动到示例附近时按需启动，切换主题时保留当前实例的状态。滚动到较远位置或重置示例后，实例会被释放，内存状态也会清空。

## 更新方式

- 修改站点样式、脚本或页面结构后，执行 `python3 website/build.py` 和 `python3 website/check.py`，刷新页面即可。
- `data/*.json` 按 Kotlin 组件名存储使用说明、参数、最简用法和场景示例。修改示例代码或顺序时先重新执行 `python3 website/wasm/build.py`，再生成和检查页面。新增组件时还要更新 `build.py` 的分类和 `previews.py` 的小样。
- 完整交互示例读取 `templates/showcase/webApp/src` 的 Kotlin 源码，API 读取 `kotlin/ktpane-ui` 的函数声明。网站专用的示例路由和主题适配只作用于构建副本。
- `target/website-wasm/` 存放临时工程和 Wasm 产物。完整静态目录位于 `target/website/`。使用根目录的 404 页面避免无效的脚本或 Wasm 地址回退到首页。
- `website/check.py` 检查站内链接、搜索索引、页面锚点、示例参数、脚本语法和 Wasm 文件头。浏览器交互、真实输入法和平台行为需要另外验证。

## 本地回归

使用 Playwright CLI 打开上面的本地预览地址，在同一浏览器会话中以 `playwright-cli run-code --filename <路径>` 运行测试。

| 测试脚本 | 范围 |
| --- | --- |
| `tests/website-journeys.mjs` | 八栏导航、对照表筛选与跳转、模板命令、主题导出、SDK、输入对照、布局断点和移动菜单 |
| `tests/website-controls.mjs` | 键鼠、原生选择、表单校验、列表、操作通知与图表等交互 |
| `tests/website-previews.mjs` | 按搜索索引逐个打开综合示例、基本用法和场景，检查两种宽度和外观。入口 URL 可加 `?batch=0` 仅检查前 32 个示例 |
| `tests/website-layouts.mjs` | 宽屏、窄屏和平板的导航、资源请求与溢出检查。入口 URL 可加 `?screenshots` 生成抽样截图 |
| `tests/showcase-smoke.mjs` | 先打开 `/showcase/`，验证工作台的原始组件、源码复制、筛选和分栏调整 |

Wasm 预览与桌面模板使用相同的 Kotlin 实现。浏览器测试无法覆盖不同系统输入法的候选窗位置、原生权限弹窗和桌面打包。需要在目标系统上运行桌面模板补充验证。
