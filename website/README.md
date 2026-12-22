# KtPane 官网

[正式站](https://ktpane.aporia.top/) · [组件目录](https://ktpane.aporia.top/components/) · [区块](https://ktpane.aporia.top/blocks/) · [发布与回滚](#发布与回滚)

官网组件目录是浏览和复制示例的主要入口。Showcase 保留为可选桌面离线示例与 WebView 回归工具。旧的 `/showcase/` 链接和嵌入参数继续可用。

## 本地运行

在仓库根目录执行以下命令。使用 Python 3.11+、支持 Wasm GC 的 Node.js 和项目的 Kotlin Toolchain。首次运行会准备工具链与依赖。

```sh
python3 -B website/deploy.py build
python3 -B website/deploy.py dev --port 60605
```

打开 [本地首页](http://127.0.0.1:60605/)。预览服务仅绑定回环地址，整个站点由静态文件组成，无需 Cloudflare 账号、Tauri 宿主或线上部署。

## 发布与回滚

Cloudflare Pages 项目 `ktpane` 使用 [Direct Upload](https://developers.cloudflare.com/pages/get-started/direct-upload/)。仅上传 `target/website/` 内通过检查的站点。项目没有连接 GitHub，推送仓库不会发布网站。**预览链接和正式站均可公开访问**，包括 Showcase 展示的 Kotlin 示例。发布前检查工作区内尚未提交的改动。

本地安装 Playwright CLI 及 Chromium。脚本默认通过 npx 运行 Wrangler 4.156.0。可用 `KTPANE_WRANGLER` 和 `PLAYWRIGHT_CLI` 指定本机的可执行文件。如果使用 Codex 的 Playwright 包装脚本，运行 `export PLAYWRIGHT_CLI="$HOME/.codex/skills/playwright/scripts/playwright_cli.sh"`。首次登录或授权过期时用以下命令授权。

```sh
npx --yes wrangler@4.156.0 login --scopes account:read user:read pages:write zone:read
```

### 更新官网

按顺序执行。运行 `preview` 后先打开输出的版本链接，检查本次改动。确认后运行 `production`。

```sh
python3 -B website/deploy.py doctor
python3 -B website/deploy.py build
python3 -B website/deploy.py preview
python3 -B website/deploy.py production
```

1. `doctor` 检查工具、Cloudflare 账号、`aporia.top` 的归属、项目类型和生产分支。
2. `build` 编译 Wasm，在空目录生成页面，检查链接、SEO、文件清单、体积、许可及示例源码。成功后才替换上一次构建。
3. `preview` 上传到 `preview` 分支，在版本专属网址上核对文件、响应头、跳转、404 和浏览器交互。通过后在 `target/ktpane-deploy/preview.json` 记录地址与 SHA-256。
4. `production` 只接受与已验收预览完全相同的构建，上传到 `main`，再检查版本网址、[Pages 默认地址](https://ktpane.pages.dev/)和正式域名。若上传后验收失败，先检查历史与线上版本，线上内容可能已更新。

单独复验以当前 `target/website/` 为基准。默认检查正式站，也可以传入指定的 Pages 预览地址，或在另一个终端运行本地检查。

```sh
python3 -B website/deploy.py history
python3 -B website/deploy.py verify
python3 -B website/deploy.py verify --all-pages
python3 -B website/deploy.py verify --url http://127.0.0.1:60605
```

`--all-pages` 会逐一比对站点地图中所有页面的 HTML 与响应头，可发现 CDN 对特定示例代码的改写。常规验收只抽查代表性页面与资源，再运行浏览器交互测试。

### 域名与缓存

- [自定义域](https://developers.cloudflare.com/pages/configuration/custom-domains/) `ktpane.aporia.top` 已在 Pages 激活。代理 CNAME `ktpane` 指向 `ktpane.pages.dev`，保留原有通配符记录。后续发布不需要改 DNS。
- `website/headers.py` 生成 `_headers`。HTML、JS、CSS、Wasm 和搜索索引每次复用前重新验证，字体与目录缩略图的浏览器缓存为 300 秒。Showcase 支持同源嵌入，单独页面设为 `noindex`。
- 为防止默认浏览器 TTL 延长静态文件缓存，Cloudflare [Cache Rules](https://developers.cloudflare.com/cache/how-to/cache-rules/settings/#browser-ttl) 中有一条专用规则。缓存资格为「符合缓存条件」，浏览器 TTL 选「接受源服务器 TTL」。匹配表达式为 `(http.host eq "ktpane.aporia.top" and http.request.uri.path.extension in {"css" "js" "png" "svg" "webp" "woff2" "txt"})`。
- 正式域名的 [robots.txt](https://ktpane.aporia.top/robots.txt) 保留 Cloudflare [托管的爬虫策略](https://developers.cloudflare.com/bots/additional-configurations/managed-robots-txt/)，其后是站点自己的规则和 [sitemap.xml](https://ktpane.aporia.top/sitemap.xml)。

### 恢复上一版

先运行 `history`，在 Cloudflare 控制台进入 Workers 和 Pages → ktpane → 部署，找到要恢复的成功生产部署，在操作菜单选择回滚并核对版本。只有仍然存在的[生产部署可以回滚](https://developers.cloudflare.com/pages/configuration/rollbacks/)。首次上线没有更早的生产版本。恢复后用对应版本的本地产物运行 `verify`，并复查本次出问题的页面。

## 八个栏目

| 路径 | 二级页面 | 可以尝试 |
| --- | ---: | --- |
| `/docs/` | 11 | 按系统查看环境与创建命令、浏览项目结构、比较中文输入、查询组件对照表 |
| `/components/` | 169 | 检索中英文名称、目录试用、切换场景、查看 Kotlin 源码及参数默认值 |
| `/layouts/` | 7 | 输入容器宽度、检查临界值、调整预览比例、拖动分栏和复制实验链接 |
| `/blocks/` | 6 | 操作文件工作区、编辑与预览、设置、退出确认、命令中心和数据看板，复制合并的 App.kt |
| `/charts/` | 23 | 浏览数据状态、交互图形和自定义图层，核对读数与数据表 |
| `/themes/` | 6 | 配色、明暗对照、字号、密度和圆角，复制 Kotlin 主题或分享参数 |
| `/templates/` | 4 | 比较三种应用模板、创建离线 Showcase、检查项目名称与应用标识 |
| `/sdk/` | 10 | 预览 Tauri 权限变化、对照浏览器行为和桌面调用、检查快捷键 |

`/docs/component-map/` 以 [PanelUI Web](https://panelui.dev/docs/web/components) 的 72 个通用组件、21 个图表，以及 [shadcn/ui](https://ui.shadcn.com/docs/components) 的 66 个目录条目为参照。这 159 条映射去重后指向 126 个 KtPane 组件。KtPane 目录另有 43 个组件，覆盖更多桌面编辑、布局和展示场景。这里只按用途建立索引，组件的可用参数和状态见 Kotlin 详情。移动端专用目录不计入桌面 Web 的覆盖范围。

## 页面与数据

| 路径 | 主要用途 |
| --- | --- |
| `/` | 选择主题、操作网页中的示例数据、改变真实 Compose 工作区的容器宽度 |
| `/components/` | 按用途浏览和筛选组件，用「试用」在目录中打开真实的 Kotlin 示例 |
| `/components/button/` 等 | 运行综合示例、查看最简用法与分场景代码、检查 API 类型与默认值 |
| `/showcase/` | 兼容原有工作台和官网内嵌预览。嵌入参数见 [Wasm 说明](wasm/README.md) |
| `/examples/` | 旧链接跳转到 `/templates/` |

首页组件墙使用 HTML、CSS、JavaScript。目录中 169 张卡片全部由对应的 Compose 示例生成。页面按滚动位置加载静态缩略图，点图片或「试用」启动同一个示例，点标题进入详情页。任务、统计、文件、日历与通知使用本地演示数据，操作不会发布内容或改动真实文件。主题使用浏览器本地存储。

工作区、目录试用和详情页预览由 Compose Wasm 绘制。滚动到示例附近时按需启动，切换主题时保留当前实例的状态。滚动到较远位置或重置示例后，实例会被释放，内存状态也会清空。

## 更新方式

- 修改站点样式、脚本或页面结构后，执行 `python3 website/build.py` 和 `python3 website/check.py`，刷新页面即可。
- `data/*.json` 按 Kotlin 组件名存储使用说明、参数、最简用法和场景示例。修改示例代码或顺序时先重新执行 `python3 website/wasm/build.py`，再生成和检查页面。新增组件时还要更新 `build.py` 的分类、目录数量检查和对应的缩略图。
- 完整交互示例读取 `templates/showcase/webApp/src` 的 Kotlin 源码。修改示例或框架版本后先重建 Wasm，旧产物与新代码不一致会中止页面生成。API 从 `kotlin/ktpane-ui` 读取函数声明，每个重载单列参数表。网站专用的示例路由和主题适配只作用于构建副本。
- 同一页中的独立变体用 `variantParams` 登记各自的函数名和参数说明。比如在头像页搜索 `PaneResourceAvatar` 可找到同名成员示例，API 区单列其 Kotlin 签名和默认值。
- `target/website-wasm/` 存放临时工程和 Wasm 产物。完整静态目录位于 `target/website/`。使用根目录的 404 页面避免无效的脚本或 Wasm 地址回退到首页。
- `website/check.py` 检查站内链接、搜索索引、页面锚点、示例编号、完整展示源码摘要、脚本语法和 Wasm 文件头。参见[示例来源与浏览器抽查](wasm/README.md#验证示例来源)。真实输入法和平台行为需要另外验证。

### 更新真实组件缩略图

CLI 版本、Kotlin 输入、运行时、基础样式或目录顺序发生变化后，需要重新验证缩略图。先运行 `python3 -B website/wasm/build.py`、`python3 -B website/build.py`，再在另一个终端运行 `python3 -m http.server 60605 --bind 127.0.0.1 --directory target/website`。在仓库根目录用 Playwright CLI 和 Chrome 对照当前 WebP 与实际 Wasm。

```sh
mkdir -p output/playwright/previews
playwright-cli open http://127.0.0.1:60605/blocks/
for i in {0..28}
do
  playwright-cli goto "http://127.0.0.1:60605/blocks/?verify&sheets=$i"
  playwright-cli run-code --raw --filename website/wasm/catalog-sheets.mjs > "output/playwright/verify-$i.json"
done
python3 -B website/catalog_images.py --record output/playwright/verify-*.json
python3 -B website/check.py
playwright-cli run-code --filename tests/website-catalog.mjs
playwright-cli close
```

每张图片按搜索索引的组件顺序排六行，左右两列分别为浅色和深色。169 个组件、五个强调色共 145 张图，包含 1,690 种外观。脚本先测量真实内容高度，对较高示例加宽视口后等比缩放，再以两倍分辨率采集。拍摄时启用减少动效，实时曲线保持初值。点击试用后按可用空间重新布局并恢复正常交互。

若像素差异集中在等比缩放后的文字或线条边缘，先核对浏览器。macOS 上用 Playwright 自带的 Chromium Headless Shell 与本机 Chrome 采集同一个 Wasm 示例时，部分缩放结果的像素不同。请先用 Chrome 复核对应分组，保留原比较阈值。

`/blocks/?verify` 会检查空白、裁切和重新渲染结果与站内图片的像素差异，临时截图保留在 `output/playwright/previews/`。发现差异时，先检查渲染结果和字体。确认示例变动后，才用本机的 `cwebp` 编码对应分组。例如 `python3 -B website/catalog_images.py output/playwright/previews --sheets 0 3` 只更新编号为 0 和 3 的两组。重新生成静态站，复验这两组并替换对应 JSON，再对全部报告运行 `--record`。只有完整覆盖且与当前实际字节匹配，才会更新仓库内的 `website/wasm/thumbnail-manifest.json`。截图、报告和清单均不上传至官网。

## 本地回归

使用 Playwright CLI 打开上面的本地预览地址，在同一浏览器会话中以 `playwright-cli run-code --filename <路径>` 运行测试。

| 测试脚本 | 范围 |
| --- | --- |
| `tests/catalog-preview.mjs` | 对照官网和离线示例的复制结果，检查九个配方、源码摘要、版本不匹配与无效组合 |
| `tests/website-content.mjs` | 操作同名引用、后置定义、逐条显示媒体、图片集翻页和失败恢复、图片切换和放大、MP4 播放与失败恢复、双片循环与切换播放、完整 Emoji 索引。浏览器需支持随包 MP4。 |
| `tests/website-catalog.mjs` | 逐一核对 169 张图片的定位、明暗主题、宽窄屏布局和详情链接，打开九个组件的真实试用并关闭 |
| `tests/website-alignment.mjs` | 在 1、1.25、1.5、2 倍像素密度下测量标签关闭图标和单选圆点的像素中心 |
| `tests/website-overlays.mjs` | 左右抽屉进出与中断、减少动效、长列表与固定操作栏、键盘焦点恢复和其他弹层 |
| `tests/website-spatial.mjs` | 采集画布高亮的离开、重新进入与衰减，以及地球跨经线旋转、拖动和中断 |
| `tests/website-orbs.mjs` | 检查粒子形态、渲染样式、切换过程、暂停和减少动效 |
| `tests/website-resize.mjs` | Chromium 合成帧检查。在普通动效和减少动效下反复展开和收起数据表，核对画布像素高度并检查标题区域的空白帧 |
| `tests/website-display.mjs` | 头像组成员选择、筛选标签禁用、指标单位与变化、分步导出与错误恢复、循环和竖向轮播、自动播放及从右向左阅读 |
| `tests/website-avatars.mjs` | 同名头像、缺图和坏图回退、隐藏与恢复、提及候选的加载与引用、悬停预览和独立点击、横向单选卡片 |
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
