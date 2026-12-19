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

首页组件墙使用 HTML、CSS、JavaScript。目录中 159 张卡片全部由对应的 Compose 示例生成。页面按滚动位置加载静态缩略图，点图片或「试用」启动同一个示例，点标题进入详情页。任务、统计、文件、日历与通知使用本地演示数据，操作不会发布内容或改动真实文件。主题使用浏览器本地存储。

工作区、目录试用和详情页预览由 Compose Wasm 绘制。滚动到示例附近时按需启动，切换主题时保留当前实例的状态。滚动到较远位置或重置示例后，实例会被释放，内存状态也会清空。

## 更新方式

- 修改站点样式、脚本或页面结构后，执行 `python3 website/build.py` 和 `python3 website/check.py`，刷新页面即可。
- `data/*.json` 按 Kotlin 组件名存储使用说明、参数、最简用法和场景示例。修改示例代码或顺序时先重新执行 `python3 website/wasm/build.py`，再生成和检查页面。新增组件时还要更新 `build.py` 的分类、目录数量检查和对应的缩略图。
- 完整交互示例读取 `templates/showcase/webApp/src` 的 Kotlin 源码，API 读取 `kotlin/ktpane-ui` 的函数声明。网站专用的示例路由和主题适配只作用于构建副本。
- `target/website-wasm/` 存放临时工程和 Wasm 产物。完整静态目录位于 `target/website/`。使用根目录的 404 页面避免无效的脚本或 Wasm 地址回退到首页。
- `website/check.py` 检查站内链接、搜索索引、页面锚点、示例参数、脚本语法和 Wasm 文件头。浏览器交互、真实输入法和平台行为需要另外验证。

### 更新真实组件缩略图

修改组件或示例后先重新构建 Wasm 和静态站。使用 Playwright CLI、Chromium 和本机的 `cwebp` 生成无损 WebP。在仓库根目录运行以下命令，保持本地站点开启。仅浏览或构建官网时不需要安装这些截图工具。

```sh
playwright-cli open http://127.0.0.1:60605/blocks/
playwright-cli run-code --filename website/wasm/catalog-sheets.mjs
python3 website/catalog_images.py output/playwright/previews
python3 website/build.py
python3 website/check.py
playwright-cli goto 'http://127.0.0.1:60605/blocks/?verify'
playwright-cli run-code --filename website/wasm/catalog-sheets.mjs
playwright-cli run-code --filename tests/website-catalog.mjs
playwright-cli close
```

每张图片按搜索索引的组件顺序排六行，左右两列分别为浅色和深色。159 个组件、五个强调色共 135 张图，包含 1,590 种外观。脚本先测量真实内容高度，对较高示例加宽视口后等比缩放，再以两倍分辨率采集。拍摄时启用减少动效，实时曲线保持初值。点击试用后按可用空间重新布局并恢复正常交互。

`/blocks/?verify` 会检查空白、裁切和重新渲染结果与站内图片的像素差异，临时截图保留在 `output/playwright/previews/`。只更新部分图片可用 `/blocks/?sheets=0,3` 配合打包参数 `--sheets 0 3`，编号从零开始。如果修改了目录顺序，需重拍受影响的所有图片。

## 本地回归

使用 Playwright CLI 打开上面的本地预览地址，在同一浏览器会话中以 `playwright-cli run-code --filename <路径>` 运行测试。

| 测试脚本 | 范围 |
| --- | --- |
| `tests/website-catalog.mjs` | 逐一核对 159 张图片的定位、明暗主题、宽窄屏布局和详情链接，打开七个组件的真实试用并关闭 |
| `tests/website-alignment.mjs` | 在 1、1.25、1.5、2 倍像素密度下测量标签关闭图标和单选圆点的像素中心 |
| `tests/website-overlays.mjs` | 左右抽屉进出与中断、减少动效、长列表与固定操作栏、键盘焦点恢复和其他弹层 |
| `tests/website-spatial.mjs` | 采集画布高亮的离开、重新进入与衰减，以及地球跨经线旋转、拖动和中断 |
| `tests/website-orbs.mjs` | 检查粒子形态、渲染样式、切换过程、暂停和减少动效 |
| `tests/website-resize.mjs` | Chromium 合成帧检查。在普通动效和减少动效下反复展开和收起数据表，核对画布像素高度并检查标题区域的空白帧 |
| `tests/website-display.mjs` | 头像组成员选择、筛选标签禁用、指标单位与变化、分步导出与错误恢复、循环和竖向轮播、自动播放及从右向左阅读 |
| `tests/website-journeys.mjs` | 八栏导航、对照表、模板命令、主题导出、SDK、输入对照、断点和移动菜单。在编辑器中连续十次切换代码和预览，检查实例保留与画布尺寸 |
| `tests/website-controls.mjs` | 键鼠、原生选择、表单校验、列表、操作通知与图表等交互 |
| `tests/website-blocks.mjs` | 六个区块的编辑、撤销、保存失败处理、导航、图表联动与断点切换 |
| `tests/website-preview-quality.mjs` | 在嵌入预览中检查彩色表情像素、缩窄换行、侧栏吸顶、图表展开与收起、看板拖放和连续归档 |
| `tests/website-ime.mjs` | 使用 Chromium 的输入法模拟接口逐字组词，检查多行输入框的行尾光标、取消重试、连续回车、英文和表情混排、选区及删除 |
| `tests/website-previews.mjs` | 按搜索索引逐个打开综合示例、基本用法和场景，检查两种宽度、外观及内容高度。入口 URL 可加 `?batch=0` 仅检查前 32 个示例 |
| `tests/website-layouts.mjs` | 宽屏、窄屏和平板的导航、侧栏分割线高度、资源请求与溢出检查。入口 URL 可加 `?screenshots` 生成抽样截图 |
| `tests/showcase-smoke.mjs` | 先打开 `/showcase/`，验证工作台的原始组件、源码复制、筛选和分栏调整 |

### 逐组件走查

[走查记录](../docs/component-audit.md)按目录列出 159 个组件的操作和观察结果。以下脚本从本地站点的 `/blocks/` 打开，用同一个浏览器会话运行。使用这个入口可以保留筛选参数。截图写入当前工作目录下的 `output/playwright/audit/`。

| 脚本 | 覆盖及可选参数 |
| --- | --- |
| `tests/website-audit-views.mjs` | 每个组件切换 320、768、1280 三档宽度，保存截图、内容高度与可访问性树。用 `?phase=before` 或 `?phase=after` 分开保存两次结果。 |
| `tests/website-audit-embedded.mjs` | 每个详情页在三个窗口大小间切换，记录 iframe 宽高和内容高度。与上一项都可用 `?names=PaneButton,PaneCard` 筛选。两项的返回结果中 `errors` 应为空。 |
| `tests/website-audit-core.mjs` | 44 个基础、布局、浮层和工作台示例。可用 `?motion=reduce` 和 `?names=PaneDrawer`。 |
| `tests/website-audit-input.mjs` | 41 个输入、日期、数值、排序和编辑示例。可用 `?auditWidth=1280&motion=reduce`。 |
| `tests/website-audit-desktop.mjs` | 42 个导航、桌面、内容展示和消息示例。默认逐一操作三档宽度，可用 `?width=320&component=PaneNavRail`。 |
| `tests/website-audit-charts.mjs` | 32 个图表和动画示例，检查读数、展开、暂停和减少动效。可用 `?only=PaneLineChart`。 |
| `tests/website-audit-motion.mjs` | 逐帧比较卡片、手风琴、折叠面板、气泡和时间线的内容高度，检查常规动效的中间帧与减少动效的最终尺寸。 |

Wasm 预览与桌面模板使用相同的 Kotlin 实现。浏览器测试无法覆盖不同系统输入法的候选窗位置、原生权限弹窗和桌面打包。需要在目标系统上运行桌面模板补充验证。
