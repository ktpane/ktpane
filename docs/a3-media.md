# A3-04～07 · 本地媒体与 Compose 合成

后续正文图片的作用域授权、预览、图库和真实请求见[自动加载媒体文件](replication/jumble-media.md)。[短片对照](replication/jumble-video.md)另记录多解码器、单播放权和远程 MP4。以下记录保留最初仅同源的试验边界。

2026-12-21，macOS 27.2.1，Apple M4。参照 [J16](replication/01-jumble.md#J16)、[原版观测](replication/observations.md)及 [W06、W07、W08](replication/06-tickets.md#W06)。本轮选择检测“按钮显示在播放，但视频在画布上挡住弹窗或只有一张静态图”这个反例。原版没有注入同一测试短片，不能比较同一素材的延迟、音轨或播放策略。

## 复用与资源所有权

- [SDK](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Resources.kt) 的 `PaneFileZone.attach` 挂接一个明确的接收区域，使用 CSS 像素。坐标 -1、-1 询问当前焦点是否接受文件粘贴。普通文本粘贴不受影响。离开页面关闭 zone，每个已接收的 `PaneFileRef` 则由调用方单独 close。名称相同的两份文件拥有不同票据。票据只在当前页面有效，不能写入持久草稿充当附件。
- [Runtime](../runtime/web/media.mjs) 按需加载。只接受同源 URL、当前页面颁发的票据，以及长度不超过 1 MiB 的受限图片 data URL。拒绝重定向。图片限 12 MiB，支持 PNG、JPEG、WebP 和 GIF 单帧。短片限 64 MiB，容器限 MP4、WebM，解码还依赖宿主。不会打开原生任意路径。桌面需要单独为播放应用设置媒体 CSP，见[迁移说明](compatibility.md)。
- [PaneResourceImage、PaneImageViewer](../kotlin/ktpane-ui/src/dev/ktpane/ui/ImageResources.kt) 共享同源同尺寸档的在途结果。目标宽度按 128 px 向上分档，上限 1536 px。最后一个使用者移除才会取消加载。缓存按编码字符串长度 8 MiB 和 24 项淘汰空闲结果，这两个数不代表解码峰值内存上限。调用者保留稳定键、替代文字、初始比例和退出焦点。查看器支持 1～5 倍缩放与平移。
- [PaneVideoPreview](../kotlin/ktpane-ui/src/dev/ktpane/ui/VideoPreview.kt) 使用脱离 DOM 的 video 解码。音轨和时钟属于 WebView。短片整段载入，采样帧经 JPEG 和 Skia 进入同一 Compose 树，常规播放长边最多 480 px，采样约 15 Hz 上限。每个页面只保留一个解码器。离屏或隐藏时暂停，销毁时清理监听、动画回调、媒体源与对象 URL。当前定位为短片预览。编码、跨桥与位图解码有额外开销，不能外推到长视频、高清或多路直播。
- 在 Fieldnotes 中打开[图集](../examples/workbench/src/Media.kt)。浏览样片、选择文件与中继签名文字是分开的操作。文件不会自动发布。空白工程另见[独立入口](../tests/consumer/README.md)。

## 行为与反例

[文件输入回归](../tests/media-files.mjs)使用真实文件控件选入同名的 19,447 和 14,500 字节 JPEG。PDF 拒绝一次，区域内拖放一次、聚焦后粘贴一次，边界外和非聚焦操作没有多收。移除 4 个条目，页面异常 0。拖放与粘贴为浏览器合成 DataTransfer，未验证 Finder、系统剪贴板和跨重启授权。

[图片与视频用例](../tests/media-preview.mjs)实际检查两个使用者持有同一 Promise、取消其中一个仍有图、同名异图不同像素数据、释放后重读失败、跨源和损坏图拒绝。[相册](../tests/media-viewer.mjs)在 Chrome 960 × 680 依次打开第二张，放大到 150%，鼠标拖动，方向键到第三张，Esc 退出。播放器控件的首次测试发现无障碍文字与画面切换存在时差。后续同时观察实际播放器时钟、页面交互和释放，未将无障碍文字的即时刷新签收。

样片 [clock.mp4](../templates/showcase/web-static/media/clock.mp4) 为 480 × 270、H.264、12 fps、6 秒、最大 GOP 6 帧、AAC 640 Hz，左上角帧号 00～71。SHA-256 为 `5f49bffaaa4ce45a57c0a522b647a44514ea6d8cccab3f5290a773e303d4ce61`。首帧计时从创建解码器到收到首个压缩帧，单次观测，未包含 Compose 呈现延迟。

| 运行边界 | 命中和回读 |
| --- | --- |
| 本机 Chrome · HTTP | 加入帧号识别后首帧 368 ms。17 次回调中 11 个不同画面，开始读到 0、0、0、1、2，暂停在 0.247 秒。四次顺逆跳转到 0.5、3.25、1.5、5.25 秒，帧号依次 6、39、18、63，允许误差 1 帧。另用 Compose 进度条点到 70%，时钟回读 4.273 秒 |
| macOS WKWebView · Tauri 自定义协议、临时测试标识 | 首轮首帧 262 ms，17 次回调，12 个不同画面。暂停在 0.237 秒，四次跳转各不超过 90 ms 误差且画面不同。该轮尚未自动识别帧号。两票据撤销、20 次播放器销毁、迟到回调 0、解码器异常 0。该测试运行在具备观察脚本的独立工程 |
| 独立 Compose 工程 · Chrome | [遮挡回归](../tests/consumer/media.mjs)在 960 × 680 中测得播放器区域 (120,76,720,405)，上层按钮 (290,329,380,36)。播放中点击重叠点 (480,347)，模态动作只执行一次，媒体时钟继续推进，DOM 命中栈无 video。滚出后暂停在 2.677 秒。换图 20 次，实测 20 个播放器，卸载后对象 URL 余额 0，页面错误 0 |

在 `612a7494` 的 Fieldnotes Web 资源上再次运行 [WKWebView 观察器](../tests/media_native.py)。第一次重测链接失败，原因是 Cargo 共用目标目录保留了上一轮系统拼音的临时 probe.o 路径。现在[复制测试工程](../tests/workbench_native.py)时更新时间戳，让 Cargo 为当前临时目录重新执行构建脚本。复测命中首帧 482 ms，16 次回调，12 个不同画面。起步帧号 0、0、0、1、2，暂停位置 0.234 秒。逆序跳转依次读回帧号 6、39、18、63，与浏览器一致。旧回调 0，释放 20 次，错误 0。单次首帧时间有负载差异，不能据此比较宿主速度。

## 对照 W07 的 15 个条件

| 项目 | 有证据的动作 | 仍缺的证据 |
| --- | --- | --- |
| V01 | 预留比例、三张横图 | 竖图、元数据晚到后的锚点误差 |
| V02 | 解码帧号与时钟前进 | 最终包完整掉帧曲线 |
| V03 | 暂停 260 ms 漂移小于 25 ms，续播到终点再从头播放 | 音轨输出与精确结算次数 |
| V04 | 四次定位和真实进度条 | Range、慢源和连续反向拖动 |
| V05 | 0.25～2 倍八档读回 | 墙钟时间比值 |
| V06 | 默认静音，切换两次核对事件 | 未采集系统声音，未调整系统音量 |
| V07 | 完全离屏暂停 | 部分曝光、200 ms 复查与自动播放偏好 |
| V08 | 快速释放的 20 个旧播放器无迟到更新 | 双音轨及竞争时序全组合 |
| V09 | 隐藏时暂停的代码路径 | 详情交接、画中画与系统后台 |
| V10 | 模态重叠点击未穿透 | 全套粘性标题、圆角及抽屉组合 |
| V11 | 相册键盘、缩放、退出 | 视频四档缩放、全屏与分栏变动 |
| V12 | 拒绝外域、PDF、已撤销资源 | 系统权限拒绝和浏览器自动播放限制 |
| V13 | 损坏图片、损坏 MP4 明确失败，随后有效源正常 | 远程断流恢复 |
| V14 | 换源、重挂、离屏和 URL 回收 | 长期多播放器的原生 RSS、GPU 和音轨 |
| V15 | Chrome 与独立 WKWebView 同素材 | Windows、Linux 及各平台正式分发包 |

## 复验入口

在 [Fieldnotes 工程](../examples/workbench/README.md)执行本机构建后，先对其 `build/ktpane/web` 启动本机静态服务，再运行以下命令。Chrome 浏览器测试需要 Node 能加载 Playwright。原生测试需要 macOS、Cargo 和可用图形会话。

```sh
node tests/media-files.mjs http://127.0.0.1:58321/
node tests/media-viewer.mjs http://127.0.0.1:58321/
node tests/media-soak.mjs http://127.0.0.1:58321/ 1800
python3 -B tests/media_native.py target/my-fieldnotes
```
