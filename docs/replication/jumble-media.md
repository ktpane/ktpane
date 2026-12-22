# Jumble 的「自动加载媒体文件」与 Fieldnotes 图片阅读

2026-12-21 · [J05、J06](01-jumble.md#J05) · [D05、D06](04-matrix.md#D05) · [W06](06-tickets.md#W06)

## 亲手复验

打开 Fieldnotes，左下角「工作台设置」→「常规 · 媒体」，把「自动加载媒体文件」切换为「从不」。到「本机中继」→「发布动态」，粘贴下文。图片来自 Jumble 公开仓库的固定提交。**点击预览会向该图片站点发请求**。文本和签名仅写入四个本机中继，本地文件不会上传。

```text
Gallery D · 多段
https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/ren.png
https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/aya.png
中间的文字
https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/theo.png
文末
```

预览应能看到两组图片。发布后，详情只显示正文和一个「显示 3 项媒体内容」。关闭详情，在时间线展开，点击紫猫，按右方向键到第三张狐狸，再按一次回到第一张。放大后方向键平移，按 Esc 关闭，再按 Enter 应重开紫猫。最后将偏好恢复为「始终」。

## 代码预期

依据 [Jumble 26.11.2 的源码](https://github.com/CodyTseng/jumble/tree/55c7d26753fc2b0e5940cc462358016179b557e1)。原版与 Fieldnotes 均在 Apple M4、macOS 27.2.1、1024 × 820、默认缩放、深色下操作。Jumble 为隔离访客，经仅回环地址的中继读取临时身份的签名 kind 1 帖。A～C 为简体中文，D～F 先英文后简体中文，已恢复语言与偏好。Fieldnotes 为中文、本机隔离身份。时间线对照用单栏。两者共享可核对的正文和图片，作者与事件 ID 不同。

1. [常规页](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/pages/secondary/GeneralSettingsPage/index.tsx#L82)切换偏好。[存储服务](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/local-storage.service.ts#L354)从 `mediaAutoLoadPolicy` 恢复合法值，初始值与写入分别见第 70、1261 行。[内容策略](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/providers/ContentPolicyProvider.tsx#L48)根据连接类型决定是否自动加载。本机只出现「始终」「从不」。头像、链接预览、视频播放分别有其他开关。
2. [解析器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/lib/content-parser.ts#L310)合并相邻且只隔空白的图片。[正文](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/Content/index.tsx#L198)按媒体项数计数，用本次手动展开或显式预览覆盖偏好。隐藏时去掉媒体节点，[折叠条](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/HiddenMediaBar/index.tsx#L22)阻止父卡片处理点击。若展开一个帖子同时请求邻帖，或进入详情继承展开状态，这条理解就不成立。
3. [图库](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ImageGallery/index.tsx#L103)按片段渲染，查看器使用整篇图片序号。[横向图带](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/ImageGallery/ImageStrip.tsx#L141)依据尺寸信息和视口确定高度，解码后更新每张宽度。[编辑器预览](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/PostEditor/PostTextarea/Preview.tsx#L56)显式请求媒体。若 D 的紫猫只能看到 2/2，说明查看器只拿到当前段。

## M01～M14 的实测对照

A 为标志图与横版封面，B 为 ren 和 aya，C 为 theo 和 nia。实际标题、固定文件名及 16 条滚动定位文字见[测试](../../tests/workbench-images.mjs)。改动前，Fieldnotes 的 B 原文 261 字符、3 行，在四份中继事件文件都能读到。最早差异出现在预览，列表和详情也只识别成链接，点击打开复制链接对话框。以下保留[原版网络观测](evidence/jumble-image-requests.tsv)。浏览器列通过本机 Rust 宿主和四个真实 WebSocket 收发，替换 Tauri 传输。桌面列使用临时 WebView 数据仓库和 Tauri IPC。

| 动作 | Jumble 实际观察 | Fieldnotes 改后观察 |
| --- | --- | --- |
| M01 初开设置 | 始终，可选从不 | 浏览器、WKWebView 默认始终，菜单可切换 |
| M02 默认看 A | 两次 HTTP 200 | 两图完成，WKWebView 解码 512×512、2560×1280 |
| M03 切换从不 | A 重新折叠 | 已显示的 A 收起，偏好读回 never |
| M04 新 B、C 进入视口 | 四图请求均为 0 | 同条件零请求。桌面重开另断言加载器调用为 0 |
| M05 检查数量 | 两个独立的「显示 2 项媒体内容」 | 每帖各一条，文字仍可读 |
| M06 只点 B | 仅 B 两次 200，先占位再成图 | B 两图各一次，桌面均 1254×1254，浏览器独立取两块画面像素排除空白 |
| M07 检查父级和邻帖 | 父帖未打开，C 保持折叠 | 选中事件未变，C 没有请求 |
| M08 滚远再返回 | 滚约 1.25 屏，再到底，B 保留 | 浏览器滚 1040 和 12000 像素后反向到底，B 仍展开，原锚点和偏移一致 |
| M09 进 B 详情 | 同一事件重新折叠 | 单栏详情一条折叠条，未显示已缓存的 B |
| M10 返回列表 | B 仍展开，C 仍折叠 | 事件键与偏移一致，未增加请求 |
| M11 完全退出并重开 | 偏好保留，B、C 恢复折叠 | WKWebView 两个进程共用临时资料，三帖折叠，零加载。浏览器另做刷新 |
| M12 改回始终 | B 两张命中缓存，C 两次 HTTP 200 | 桌面三帖六张均显示，六次 fetch 200。浏览器拦截禁用 HTTP 缓存，可见 B、C 四次 200。没有据此认定缓存命中方式相同 |
| M13 反例 | 不允许不安全媒体时，HTTP 占位失败，本机仍收到两次 GET。图库另有图片预取路径 | 拦截 HTTP 和未授权 HTTPS，退回链接并提示，冷暖缓存均不绕开校验。主动保留这一差异 |
| M14 正文回读 | 以相同双图正文为输入 | 退出和重开后，分别读四份事件日志，A、B、C 的正文和签名事件 ID 跨中继一致 |

## G01～G06 的实测对照

Jumble 使用第一组实验之外的独立临时目录。只读中继从 Fieldnotes 的测试库取得 D、E、F 三条真实签名事件并按条件返回。Fieldnotes Chromium 使用同样的文件和文字，D 另经编辑器实际提交和独立读回。

| 操作 | Jumble 原版 | Fieldnotes |
| --- | --- | --- |
| G01 从不，三帖同时在场 | D 两组共三张、E 四张、F 一张，分别显示 3、4、1；D 中间文字和文末均可读 | 三项计数一致，单图为「显示 1 项媒体内容」，列表与详情分别展开 |
| G02 展开 D | 双图、文字、单图、文末。E、F 不变 | 同序。两图从共同高度更新至自然宽度。此窗口原版双图约 342 高，单图约 395，Fieldnotes 分别约 330、410。原版使用含横向外扩的内容宽度与扣除标题栏的视口，保留两端应用各自的版心 |
| G03 点第二张，连续按右 | 查看器 2/3 → 3/3 → 1/3 | 跨段到狐狸，再循环回到首图，没有打开详情 |
| G04 放大后按右，Esc | 仍在第一张，关闭后原先的第二张获焦 | 同页平移，Esc 后 Enter 重开 2/3。独立消费者另以像素验证缩放平移和缩小边界 |
| G05 E 点最后一个圆点，F 单图 | E 横移到末尾、第四个点激活，父帖未打开。F 查看器为 1/1 | E 末项进入视口，打开为 4/4。F 实测独立展开。拖动后指示点另在独立工程按像素断言 |
| G06 预览、发布、回读 | 预览强制加载来自源码，未在本轮 Jumble 访客下登录或提交 | 编辑状态零请求，显式预览加载三图，点发布后原文逐字符读回，详情仍折叠。预览不授权其他页面 |

**程度与限制**　M01～M14 普通图片路径可在隔离中继复测。加载故障与恢复在独立工程中检验，应用的网络断开重试、打包版多段缩放和其他平台仍需单列，保守按 L3 记载。G01～G05 的对应动作有真实桌面原版与 Chromium 对照。G06 仅 Fieldnotes 端完成输入和发送回读。本机打包版随后用键盘从 D 的 2/3 到 3/3、1/3，Esc 退出，Enter 重开为 2/3。未验证 Jumble 保存原图、拖动关闭、逐帧动效一致性、Blossom 来源切换、真实公网中继、链接预览、头像以及敏感内容策略。[正文视频](jumble-video.md)另列。

## 责任和回归入口

- [正文分块](../../kotlin/ktpane-ui/src/dev/ktpane/ui/RichText.kt)按 UTF-16 保留引用，调用者识别图片。相邻图片归组，原正文用于编辑和发布。公开 [PaneDeferredContent 与 PaneMediaGallery](../../kotlin/ktpane-ui/src/dev/ktpane/ui/MediaGallery.kt)依调用者状态决定是否组合子树。图库可内部查看，也能把局部索引和触发焦点交给外部。[PaneImageViewer](../../kotlin/ktpane-ui/src/dev/ktpane/ui/ImageResources.kt)默认保持原来的有限导航，Fieldnotes 启用循环和缩放后平移。
- [Fieldnotes](../../examples/workbench/src/FeedMedia.kt)按设备存偏好，按当前页及签名事件 ID 持有展开状态。根据受信任来源为可查看的图片分配全帖序号，重复 URL 仍保留各自的位置。被拒绝的图片只留提示与原始链接，不能在大图模式下越过限制。
- [生成器](../../examples/workbench/create.py)仅对 Fieldnotes 同步声明正文图片来源与 Tauri 的 connect-src。默认允许 raw.githubusercontent.com、image.nostr.build、nostr.build、blossom.primal.net 的 HTTPS 来源。此次公开样本只访问第一项。[SDK 与运行时限制](../sdk.md)仍要求允许跨域、有图片类型且不跳转。通用模板没有增加默认远程权限。
- 首次回归在 Chrome 发现 B 的两次请求发出约 17 ms 后取消重发，WKWebView 也复现首次取消。[PaneAsyncImage](../../kotlin/ktpane-ui/src/dev/ktpane/ui/AsyncImage.kt)之前用尺寸作为协程键，协程执行时又读了已经改变的尺寸。现用同一个尺寸快照作键和加载参数。修改后 B 只有两次请求。独立回归另涵盖坏图重试一次、隐藏后 3 个在途请求全部取消、36 次租约全部释放和拒绝跨权限读缓存。
- 图片阶段对应未发布开发快照 `0f9a1e5d`，调试 WebView 所用 webApp.wasm 前缀 `e96c80d9`。前者来自框架托管文件，后者来自实际编译产物。两个值各自比较。后续快照 `c702eb4e` 连同图片重启的[复验结果](jumble-video.md#桌面包复核)单列。本机测试未申请外部账户，未运行 CI。

在仓库根目录用本地 CLI 生成 [Fieldnotes](../../examples/workbench/README.md)。下例的 `$app` 为生成路径，`$live` 为示例 Rust 可执行文件。需可加载 Playwright 与 Chromium，图片回归只允许六个固定的公开 PNG。桌面探针要求 macOS 14 以上，复制工程、应用标识及本地数据均隔离。其设置操作使用发送给实际控件的合成指针，发布走 Tauri IPC。浏览器的 D 另走编辑器。

```sh
cargo build --locked --manifest-path examples/workbench/relay/Cargo.toml --example live
target/debug/ktpane --project "$app" web
python3 -m http.server 58431 --bind 127.0.0.1 --directory "$app/build/ktpane/web"
```

另开终端执行以下命令。未设置 Cargo 目标目录时，`$live` 通常是 `examples/workbench/relay/target/debug/examples/live`。

```sh
mkdir -p target/fieldnotes-images target/fieldnotes-gallery
node tests/workbench-live.mjs http://127.0.0.1:58431/ "$live" target/fieldnotes-images --media
node tests/workbench-live.mjs http://127.0.0.1:58431/ "$live" target/fieldnotes-gallery --gallery
python3 -B tests/fieldnotes_images_native.py "$app"
node tests/media-policy.mjs
```

[独立消费者](../../tests/consumer/README.md)无需复制工作台文件。用两个保留域名和受控 PNG 响应验证接口，公网原图和签名消息的结论来自上述应用回归。
