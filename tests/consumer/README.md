# 空白工程复用检查

在仓库根目录用当前源码构建的 CLI 生成最小工程，仅替换模板的 `App.kt`。用未占用的本机端口启动静态预览。下例假定 `target/a2/consumer` 尚不存在。

```sh
cargo build
target/debug/ktpane new target/a2/consumer
cp tests/consumer/App.kt target/a2/consumer/webApp/src/App.kt
target/debug/ktpane --project target/a2/consumer web
python3 -m http.server 57864 --bind 127.0.0.1 --directory target/a2/consumer/build/ktpane/web
```

另开终端以能加载 `playwright` 与 Chromium 的环境运行 `node tests/consumer/check.mjs http://127.0.0.1:57864`。它读取真实的 Compose 无障碍树及控件尺寸，交替收起与打开右栏，按下方向键后立即确认同名的第二条库位，继续选择另一来源的同 ID 样品。在含组合表情的文档中反向选择两个字，保存，再替换正文并清空同名附件。恢复时逐项核对选区方向、引用来源、偏移以及附件顺序和失败状态。

本例只使用模板依赖与公开 API。库位与检验清单由两个本地提供方返回，附件只有元数据。检查不涉及宿主权限、真实文件或重启持久化。

## 阅读锚点

另用一个空工程单独将 [Reading.kt](Reading.kt) 放到 `webApp/src/App.kt`，两个样例各有 `App()` 入口。构建并在至少 921 dp 宽的窗口打开页面后，观察顶部的 `PASS` 或 `FAIL`。此样例独立检查前插、增高、12 次重排、原锚点删除后的回退和空列表。上面的 `check.mjs` 只测试编辑器样例。

## alpha.3 新增的三个独立工程

每个工程只有一个 `App()`，无需工作台的任何私有 Kotlin 或 Rust 文件。以下命令在仓库根目录执行，生成目录应尚不存在。

```sh
cargo build --locked
for sample in Channels Content Media; do
  slug=$(echo "$sample" | tr '[:upper:]' '[:lower:]')
  project="target/a3-public/$slug"
  target/debug/ktpane new "$project" --id "dev.ktpane.samples.$slug"
  cp "tests/consumer/$sample.kt" "$project/webApp/src/App.kt"
  if [ "$sample" = Media ]; then
    cp -R templates/showcase/web-static/media "$project/web-static/"
  fi
  target/debug/ktpane --project "$project" web
done
python3 -m http.server 57865 --bind 127.0.0.1 --directory target/a3-public
```

在能解析 Playwright 的终端打开本机隔离浏览器。媒体检查需要本机安装的 Chrome 和 H.264 支持。

```sh
node tests/consumer/channels.mjs http://127.0.0.1:57865/channels/build/ktpane/web/
node tests/consumer/content.mjs http://127.0.0.1:57865/content/build/ktpane/web/
node tests/consumer/media.mjs http://127.0.0.1:57865/media/build/ktpane/web/
```

通道脚本注入两个传感器来源，用真实 SDK 处理同步事件、异步注册、拒绝与关停。内容脚本核对不同输入分块下的像素、复制值、表情与链接身份。媒体脚本在实际播放画面上点模态框，再滚出视口、反复换源及卸载。桌面权限和 CSP 另见[媒体说明](../../docs/a3-media.md)与[迁移说明](../../docs/compatibility.md)。

## 延迟展示与图片查看器

将上文空白工程的唯一入口替换成 [Gallery.kt](Gallery.kt)，执行 `ktpane web` 并启动静态服务。另开终端运行 `node tests/consumer/gallery.mjs http://127.0.0.1:57864`。测试拦截两个保留域名，返回可解码 PNG，验证隐藏分支零请求、主动重试、取消、引用偏移、双图排列、指示点、跨段索引和返回焦点。另在同一查看器分别核对默认有限导航与可选循环、放大后平移及缩小边界。公网 CORS 与系统 WebView 见[应用回归](../../docs/replication/jumble-media.md)。

## 信息流视频和失败恢复

[Clips.kt](Clips.kt) 用 `paneContentBlocks` 拆分混合正文，核对图片分组、三段视频的顺序和文字引用偏移，再在可点击卡片中挂载三个 `PaneVideoPreview`。只需替换最小模板的入口。下面的命令在仓库根目录运行，示例工程目录应尚不存在。

```sh
cargo build --locked
project=target/a3-public/clips
target/debug/ktpane new "$project" --id dev.ktpane.samples.clips
cp tests/consumer/Clips.kt "$project/webApp/src/App.kt"
target/debug/ktpane --project "$project" web
python3 -m http.server 57879 --bind 127.0.0.1 --directory "$project/build/ktpane/web"
```

另开终端运行 `node tests/consumer/clips.mjs http://127.0.0.1:57879`。需要 Node 能加载 Playwright、本机 Chrome 支持 H.264 和 AAC、命令行可用带 `libx264` 的 FFmpeg。[脚本](clips.mjs) 拦截 `clips.invalid`，使用仓库里的 [clock.mp4](../../templates/showcase/web-static/media/clock.mp4) 和现场转出的竖片，不向公网发送请求。直接打开页面时不会有样片服务。

- 初次挂载时只有 A 和 B 进入滚动区域，C 不应发起请求。完整可见的 A 可以自动播放，滚出 48 像素后应暂停。部分可见时仍可主动播放，切换循环设置不应重置进度。手动播放 B 后，A 保留进度。
- 自动播放被拒时应保留首帧，允许点播。模拟手动播放被拒时，A 通过 `failure` 插槽显示运行时错误和「重试 a.mp4」。脚本在点击前确认旧会话已释放，再点击并回读新会话的播放时钟。撤销来源授权后检查默认「重新载入」界面和零新增请求。
- 还会检查速度菜单、静音、进度跳转、循环、空闲隐藏和恢复、横竖尺寸、父级误触及卸载后的对象 URL 余额。结果和截图默认写入 `target/jvideo/consumer/checks`，可用 `WORKBENCH_OUT` 指定其他目录。

拒播异常由脚本注入，播放和解码由 Chrome 实际执行。旧签名兼容、20 次挂载和弹层遮挡仍由上面的 [media.mjs](media.mjs) 验证。原版与应用的走查另见[正文视频](../../docs/replication/jumble-video.md)。

## 头像、悬浮卡与提及候选

将最小工程的唯一入口替换为 [Avatars.kt](Avatars.kt)。示例只依赖公开 API，两家供应方各有一名叫「林」、编号为 7 的库管员。

```sh
cargo build --locked
project=target/a3-public/avatars
target/debug/ktpane new "$project" --id dev.ktpane.samples.avatars
cp tests/consumer/Avatars.kt "$project/webApp/src/App.kt"
target/debug/ktpane --project "$project" web
python3 -m http.server 58441 --bind 127.0.0.1 --directory "$project/build/ktpane/web"
```

另开终端运行以下命令。

```sh
node tests/consumer/avatars.mjs http://127.0.0.1:58441/
```

[测试](avatars.mjs)通过 Playwright 在 Chromium 里拦截 `east.invalid` 与 `west.invalid`，用本地生成的横图、竖图及破损字节回复，其他外站请求一律拦截并判失败。直接打开页面没有图片服务，头像会回退到身份渐变。

- 检查两张实图的中心、四边和圆外像素。撤销已有缓存的来源权限和拒绝新来源都不得新增图片请求。损坏头像应与同一身份被拒绝时显示的渐变一致。
- 悬停库管员应打开预览，移开后关闭，单击才更新选择。两条慢请求分别在切换供应方和隐藏头像时检查实际 `AbortSignal`。隐藏后姓名仍能打开对应的库管员。
- 关闭头像后在输入框中键入 `@`，直接确认第一位。打开头像，全选刚才的 `@林`，直接键入 `@` 覆盖，预期重新弹出候选。按向下方向键确认第二位，再追加第一位。分别核对来源、ID 和正文，并从截图测量两行姓名各自收回的 24 像素头像和 8 像素间距。

截图和 `result.json` 默认保存在 `target/javatar/consumer/checks`，可通过 `WORKBENCH_OUT` 更换目录。本项验证浏览器中的组件交互与资源生命周期，未覆盖桌面宿主、真实资料事件或公网连通性。

## 按段预览链接

按上节步骤新建独立工程，将入口换成 [Links.kt](Links.kt)，重新构建并启动静态服务。用下列命令检查取址、引用偏移、宽度、取消、失败回退和远端段落的延迟加载。此用例拦截外站请求。

```sh
node tests/consumer/links.mjs http://127.0.0.1:58441/
```

## 图标的选中与异步确认

按头像工程步骤用 [IconToggle.kt](IconToggle.kt) 替换唯一入口。运行 `node tests/consumer/icon-toggle.mjs http://127.0.0.1:58441/`。通过显式焦点和 Enter 开始保存，确认前再次点击不可增加计数。拒绝后允许再试，禁用时不能切换。最后确认移除，计数为 3。

## 图标菜单

按上文生成空白工程，仅替换 [IconMenu.kt](IconMenu.kt) 并重新构建，运行 `node tests/consumer/icon-menu.mjs http://127.0.0.1:58441/`。焦点在触发按钮时按下方向键，跳过中间的禁用项。Esc 后按 Enter 应重新展开。鼠标点击禁用项应保持菜单打开，全部禁用后不能展开。最后用原文字菜单选择另一项，记录应为 `History 2 0 0 text1`。

## 单项标签和批量粘贴

用 [Tags.kt](Tags.kt) 作为空白工程入口，构建后运行 `node tests/consumer/tags.mjs http://127.0.0.1:58441/`。输入带中文逗号的词组，退回后不重新输入直接确认。测试同时检查等待期间的重复操作、空草稿退格、组内重复、浏览器先于 Compose 开始组词，以及旧批量粘贴的去重。模拟组词事件不等于系统拼音测试。

## 受控切换与撤销提示

用 [Toggle.kt](Toggle.kt) 作为空白工程唯一入口，构建后运行 `node tests/consumer/toggle.mjs http://127.0.0.1:58441/`。按 Enter 后重复点等待中的按钮，退回后再提交。禁用、悬停和键盘聚焦均不应修改已确认状态，撤销动作与原按钮应占用相同的点击区域。

## EmojiPicker 全家族公开 API 空白工程

用当前源码构建的 CLI 生成最小工程，只把 [PickerPublic.kt](PickerPublic.kt) 作为唯一 `webApp/src/App.kt`。文件只引用 `dev.ktpane.ui` 公开符号（不使用内部构造器、默认肤色标签常量或工作台私有代码），分六个独立页签验证索引与 `PaneEmojiState`、全索引 `Panel`、显式 `returnFocus`/`dismissOnSelect` 的 `PaneEmojiPickerPopup` 与 `PaneEmojiPickerButton`、`PaneEmojiPicker(layout = Sphere)` 与独立 `PaneEmojiSphere`、`PaneEmojiReactions`（含自定义 `emojis`、`onMoreSelect`、`showMore = false`）以及旧 `items` 七参重载与 `includeFamilySequences`。

```sh
cargo build --locked
project=target/a3-public/pickerpublic
target/debug/ktpane new "$project" --id dev.ktpane.samples.pickerpublic
cp tests/consumer/PickerPublic.kt "$project/webApp/src/App.kt"
target/debug/ktpane --project "$project" web
python3 -m http.server 58451 --bind 127.0.0.1 --directory "$project/build/ktpane/web"
```

另开终端以能加载 Playwright 的环境运行 `node tests/consumer/picker-public.mjs http://127.0.0.1:58451/`。脚本核对精确肤色序列替换与非肤色反例、受控 `recent` 覆盖与快照不重排、弹层内鼠标点选后紧接着按 Enter 继续插入、分层 Esc 与焦点归还后用 Enter 激活目标按钮（而非误开触发器）、球面搜索计数与上下步进及零匹配 Enter 反例、胶囊像素高亮变化、窄屏 375px/暗色/减少动效下的命中，以及默认隐藏 family 灰牌序列而开关打开后可按原序列选中。脚本拦截一切非本机来源请求，要求页面异常和外部请求均为 0。
