# KtPane 桌面 SDK

生成的应用通过本地模块 `ktpane-sdk` 调用 Tauri。界面代码导入 `dev.ktpane.sdk.KtPane` 和 `dev.ktpane.sdk.DesktopResult`。SDK 的命令是挂起函数，可从 Compose 的 `rememberCoroutineScope().launch { … }` 调用。事件与快捷键订阅则立即返回一个取消函数。

## 先试一个窗口

```sh
ktpane new journal
cd journal
ktpane dev
```

给按钮的点击回调传入以下挂起函数，或从协程调用它。标题变化发生在系统窗口上。

```kotlin
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane

suspend fun updateTitle(name: String, dirty: Boolean): DesktopResult<Unit> {
    val suffix = if (dirty) " *" else ""
    return KtPane.window.setTitle(name + suffix)
}
```

`KtPane.isDesktop` 表示检测到 Tauri 连接。具体命令能否使用取决于宿主权限。在 `ktpane preview` 的普通浏览器中，桌面命令返回 `Unavailable`，原生事件订阅返回可安全调用的空函数。页面快捷键仍可用。

| 返回值 | 应用处理 |
| --- | --- |
| `DesktopResult.Ok(value)` | 操作成功，读取 `value`。无返回数据的操作使用 `Unit` |
| `DesktopResult.Cancelled` | 用户取消了对话框，保留草稿 |
| `DesktopResult.Unavailable` | 当前页面没有桌面连接，提供浏览器替代功能或隐藏操作 |
| `DesktopResult.Denied` | 宿主拒绝访问，或系统拒绝文件操作 |
| `DesktopResult.Failed(message)` | 展示错误，允许重试。避免把文档或剪贴板内容写入日志 |

## 权限

`minimal` 和 `desktop` 默认允许本地 `main` 窗口进行窗口操作和事件监听。`editor` 还启用了 `documents`。在项目根目录运行 `add`，并重新构建宿主。可以先用 `--dry-run` 预览变更。

```sh
ktpane add documents --dry-run
ktpane add documents
ktpane add clipboard
ktpane add dialog
```

| 功能 | 加入 `src-tauri/capabilities/main.json` 的权限 |
| --- | --- |
| `documents` | `allow-ktpane-open-text`、`allow-ktpane-save-text-as` |
| `clipboard` | `allow-ktpane-read-text`、`allow-ktpane-write-text` |
| `dialog` | `allow-ktpane-message`、`allow-ktpane-confirm` |

权限由 [Tauri 的能力配置](https://v2.tauri.app/security/capabilities/) 和 [宿主命令清单](../templates/base/src-tauri/build.rs) 一同控制。模板限定本地 `main` 窗口，未向远端页面开放权限。若只需要读取或写入其中一项，可手动在能力文件中保留所需的单项权限。再次执行对应的 `add` 会尝试补齐整组权限。

## 窗口

以下方法均属于 `KtPane.window`。

| 方法 | 成功时的值与行为 |
| --- | --- |
| `setTitle(title)` | `Unit`。更新标题，拒绝含控制字符的字符串 |
| `setSize(width, height)` | `Unit`。使用正整数逻辑像素，仍受窗口最小尺寸和系统限制 |
| `center()` | `Unit`。窗口居中 |
| `minimize()`、`unminimize()` | `Unit`。最小化、恢复 |
| `maximize()`、`unmaximize()`、`toggleMaximize()` | `Unit`。最大化、恢复、切换 |
| `isMaximized()`、`isFullscreen()` | `Boolean`。查询当前状态 |
| `setFullscreen(enabled)` | `Unit`。进入或退出全屏 |
| `close()` | `Unit`。请求关闭，允许监听器拦截 |
| `destroy()` | `Unit`。直接销毁窗口，只在完成保存或用户确认放弃后调用 |

## 事件与取消订阅

在 `DisposableEffect` 中订阅，用 `onDispose` 清理。SDK 立即停止已取消的回调，即使 Tauri 尚未返回注册结果。多次调用同一个取消函数是安全的。订阅只接收后续变化，没有初始值和历史重放。宿主安装监听器是异步操作。

```kotlin
import androidx.compose.runtime.*
import dev.ktpane.sdk.KtPane

@Composable
fun ObserveWindow(report: (String) -> Unit) {
    val latest by rememberUpdatedState(report)
    DisposableEffect(Unit) {
        val stopSize = KtPane.window.onResized { widthPx, heightPx ->
            latest("$widthPx × $heightPx")
        }
        val stopFocus = KtPane.window.onFocusChanged { focused ->
            latest(if (focused) "窗口已激活" else "窗口失焦")
        }
        val stopTitle = KtPane.events.onMessage("ktpane:title-changed") { latest(it) }
        onDispose {
            stopTitle()
            stopFocus()
            stopSize()
        }
    }
}
```

`onResized` 返回内容区域的**物理像素**，高分屏上会与 `setSize` 的逻辑像素不同。组件响应式布局应使用实际的 Compose 约束。`onFocusChanged` 跟踪系统窗口是否激活，输入框之间切换焦点不会触发此事件。

<a id="close-status"></a>

### 观察关闭保护是否生效

新项目可在 Compose 的 `DisposableEffect` 中使用下面的监听。将状态展示给用户，尤其要在注册失败时保留“另存为”入口。

```kotlin
DisposableEffect(note) {
    val stop = KtPane.window.watchCloseRequests(onStatus = { result ->
        note.closeWarning = when (result) {
            is DesktopResult.Ok, DesktopResult.Unavailable -> null
            DesktopResult.Denied -> "无权监听关闭事件，退出前请另存文稿。"
            else -> "关闭保护未启用，退出前请另存文稿。"
        }
    }) { note.request(Action.Close) }
    onDispose { stop() }
}
```

这里的 `note` 和 `Action` 来自 [Notes](../templates/editor/webApp/src/App.kt)。浏览器预览收到 `Unavailable`。原生注册异步完成，成功只代表已经订阅，窗口销毁仍可能被拒绝。请检查 `destroy()` 的结果并保留原文。取消函数可重复调用。运行 `ktpane doctor` 可检查主窗口显式声明的 `core:event:allow-listen`、`core:event:allow-unlisten`、`core:window:allow-destroy`。自定义权限集须结合真实事件判断。

注册 `KtPane.window.onCloseRequested { … }` 后，收到关闭请求时窗口会先保持打开。回调中根据草稿状态决定继续编辑或调用 `destroy()`。在回调里再次调用 `close()` 会重新触发关闭请求。可参考 [Editor 示例](../templates/editor/webApp/src/App.kt)。应用退出、强制结束进程和开发时的页面重载不一定会产生窗口关闭事件。

### Rust 向 Kotlin 发送自定义消息

[模板宿主](../templates/base/src-tauri/src/main.rs) 已提供完整的 `ktpane:title-changed` 示例。每次 `ktpane_set_title` 成功，Rust 向调用方的窗口发送新标题。应用可在自己的 Rust 命令中用相同方式发送 UTF-8 字符串。

```rust
use tauri::Emitter;

fn report_progress(window: &tauri::WebviewWindow, summary: &str) -> tauri::Result<()> {
    window.emit_to(window.label(), "notes:progress", summary)
}
```

```kotlin
val stop = KtPane.events.onMessage("notes:progress") { summary ->
    println(summary)
}
// 离开页面时调用 stop()
```

事件名可用英文字母、数字和 `_ : / -`。SDK 保留 `tauri://` 前缀。当前 `onMessage` 只交付字符串，其他类型的载荷会被忽略。监听事件用于接收通知，命令本身的返回值仍是判断操作是否成功的依据。自定义 Tauri 命令需在 Rust 的 `generate_handler!` 和 `build.rs` 命令清单里注册，并为所需窗口添加对应权限。详见 [Tauri 事件说明](https://v2.tauri.app/develop/calling-frontend/)。

## 应用内快捷键

```kotlin
@Composable
fun SaveShortcut(onSave: () -> Unit) {
    val latest by rememberUpdatedState(onSave)
    DisposableEffect(Unit) {
        val stop = KtPane.shortcuts.register("s", shift = true) { latest() }
        onDispose { stop() }
    }
}
```

这个示例匹配 macOS 的 ⌘⇧S 和其他平台的 Ctrl+Shift+S。`key` 使用单个 `KeyboardEvent.key`，例如 `"s"` 或 `"Enter"`。`shift`、`alt` 默认均为 `false`，要求修饰键完全匹配。按键名称忽略大小写，字符随键盘布局变化。

快捷键仅在当前页面接收键盘输入时生效。匹配后会阻止默认行为和后续按键处理，长按只触发一次。系统保留的组合键可能无法传到页面。组词期间、带 `isComposing` 标记或键码为 229 的事件会留给输入法。Editor 模板已有 Compose 局部快捷键，同一操作只选择一种方式注册。

## 文档、剪贴板与原生对话框

| 调用 | 成功值 |
| --- | --- |
| `KtPane.documents.openText()` | `TextDocument(name, text)`，用户选择的文件名与内容 |
| `KtPane.documents.saveTextAs(name, text)` | `SavedDocument(name)`，实际保存的文件名 |
| `KtPane.clipboard.readText()` | `String`，剪贴板中没有文本时返回 `Failed` |
| `KtPane.clipboard.writeText(text)` | `Unit`，替换系统剪贴板内容 |
| `KtPane.dialog.message(title, message)` | `Unit`，确认提示 |
| `KtPane.dialog.confirm(title, message)` | `Boolean`，是为 `true`，否为 `false`。选择取消返回 `Cancelled` |

文件路径由原生对话框选择。另存为只接收建议文件名，不能包含路径分隔符、冒号或控制字符。结果中的 `name` 只包含文件名，不暴露完整路径。再次另存为时仍需用户选择目标。

打开和保存支持普通 UTF-8 文本文件，保留原有换行符，拒绝符号链接。上限按 UTF-8 编码后的字节数计算，正好 8 MiB 可以保存。建议名无效或内容超过上限时，宿主直接返回 `Failed`，不会弹出保存对话框。

保存已有文件时，宿主先检查实际写入权限，再将内容写到同目录临时文件并同步。写入或同步失败时，原文件不会被截断。替换前发现目标已删除、不可写或文件信息有变化时会停止保存。新建文件时也会拒绝覆盖写入期间出现的同名文件。

替换使用文件系统的重命名操作。成功后文件权限和扩展属性可能变化。文件信息检查只能发现部分并发修改，无法防止检查结束后其他进程再次改写。需要协作编辑、文件锁或断电恢复时，应用还需自行提供相应机制。

剪贴板限 8 MiB 以内的文本，拒绝 NUL 字符。应用应在用户明确执行复制或粘贴操作时调用。对话框标题最长 512 字节，消息最长 64 KiB。文件选择与普通对话框共用同一并发限制，已有操作进行时新请求返回 `Failed`。

```kotlin
suspend fun saveDraft(text: String): String =
    when (val result = KtPane.documents.saveTextAs("草稿.txt", text)) {
        is DesktopResult.Ok -> "已保存到 ${result.value.name}"
        DesktopResult.Cancelled -> "保留草稿"
        DesktopResult.Unavailable -> "请在桌面窗口打开"
        DesktopResult.Denied -> "无写入权限"
        is DesktopResult.Failed -> result.message
    }
```

保存期间用户可能继续编辑。只有返回 `Ok` 且当前内容与写入的快照一致时才能清除未保存标记。出错或取消后保留原文。桥接调用异常或文档响应缺少必要字段时，SDK 返回 `Failed`。

## 复现验证

在生成的应用目录运行，建议使用支持 Wasm GC 的 Node.js 24 或更新版本。测试脚本使用临时工程编译 SDK，首次运行 Kotlin Toolchain 可能需要下载依赖。

```sh
node ktpane-sdk/tests/bridge.mjs
ktpane web
cargo test --locked --manifest-path src-tauri/Cargo.toml --features custom-protocol
```

在 KtPane 仓库根目录可直接执行 `node kotlin/ktpane-sdk/tests/bridge.mjs`。测试会运行实际 Kotlin/Wasm，用模拟的 Tauri 事件、键盘和结果验证两种修饰键映射、组词保护、取消订阅和浏览器回退。Rust 测试使用 Tauri 模拟窗口检查权限隔离与标题消息，并用临时文件测试文档操作。两者均不会打开系统对话框或访问系统剪贴板。真实桌面输入法、窗口管理器和系统授权仍需各平台单独验收。

要验证生成工程中的文档命令，在仓库根目录执行以下命令。

```sh
cargo build --locked
node tests/native_documents/run.mjs
```

脚本生成临时 Editor 工程，通过编译后的 Kotlin/Wasm SDK 调用 Tauri 模拟窗口。测试用选择器只返回临时文档，实际命令注册、权限检查、参数序列化和文件读写均来自生成的宿主。测试覆盖中文和 emoji、取消、只读、编码错误、文件名、大小上限及非授权窗口和来源。

## 持续事件与关闭

`PaneHostStream<T>` 为每次订阅创建一个 Tauri Channel。调用方选择唯一的 owner 与不会在旧订阅结束前复用的 generation。宿主 watch 命令接收这两项、payload 字符串和 `Channel<String>`，unwatch 命令必须按同一对值移除注册。两个命令均需在该应用注册并按窗口授权。生成模板没有默认授予这些业务权限。

```kotlin
@Composable
fun Sensor(owner: String, epoch: Int, sample: (Long) -> Unit, error: (String) -> Unit) {
    val onSample by rememberUpdatedState(sample)
    val onError by rememberUpdatedState(error)
    DisposableEffect(owner, epoch) {
        val stream = PaneHostStream(owner, epoch, String::toLong,
            { onSample(it) }, { onError(it) })
        stream.open("listen_sensor", "stop_sensor")
        onDispose { stream.cancel() }
    }
}
```

订阅只开放一次。事件可能早于注册回执到达。关闭立即屏蔽迟到事件，已在途的成功注册随后解除。失败回调区分缺少桌面桥、注册失败以及无效事件。宿主仍需回收关窗时的资源。取消观察不会终止后台任务。若执行需要停止，另行定义受限指令并等到服务端确认。

有连续序号的协议可以在解码之后交给 `PaneSubscription`。构造时填已应用的最后序号，第一条是 0 时填 -1，第一条是 1 时填 0。缺口回调应向服务重新请求，权威快照成功写入后才能调用 `resume`。没有连续序号的协议可自行按完整事件 ID 合并。不要把不同会话共用的消息序号当作单会话的连续序号。

[独立工程](../tests/consumer/Channels.kt)演示双源乱序及取消。[Fieldnotes](a3-fieldnotes.md)与 [Studio](a3-studio.md)提供真实宿主注册和清理。临时媒体文件使用 [PaneFileZone 与 PaneFileRef](a3-media.md)，不会获取本机路径。

## 受控 HTTPS 图片

将 [PaneImageAccess](../kotlin/ktpane-sdk/src/dev/ktpane/sdk/Resources.kt) 的来源列表交给 UI，或在协程中单独读取缩放后的 PNG。每次读取仍需满足 WebView 的 CSP 和图片站点的 CORS。应用只为确实要访问的站点扩展 `connect-src`，图片本身通过 `blob:` 解码。不要把来自正文的主机名自动添加到允许列表中。

```kotlin
import dev.ktpane.sdk.PaneImageAccess

private val access = PaneImageAccess(listOf("https://media.example.org"))

suspend fun thumbnail(url: String, visible: Boolean): ByteArray? {
    if (!visible || !access.permits(url)) return null
    return access.load(url, pixels = 320)
}
```

- 默认列表为空。使用规范的 HTTPS 源，包含非默认端口，不带路径、尾斜线、通配符或登录信息。`permits` 只解析 URL，不发请求。传入未授权地址或非正数宽度调用 `load` 时抛出 `IllegalArgumentException`。网络或解码失败会抛出异常，取消调用协程会释放租约。
- `access.origins` 可传给 `PaneResourceImage`、`PaneResourceAvatar`、`PaneMediaGallery` 和 `PaneImageViewer` 的 `allowedOrigins`。UI 仍支持同源资源及本机文件票据。用户选择手动显示时，在允许之前不要创建加载组件、预取、探测尺寸或调用 `load`。使用 `PaneDeferredContent` 控制这段内容的组合时机。
- 每次跨源取图先核对来源，再查缓存。请求不发送 Cookie、凭据和引用页，不追随重定向。远程图片要求 PNG、JPEG、WebP 或 GIF 的明确 MIME 类型，GIF 取单帧。源文件上限 12 MiB，下载上限 15 秒。目标宽度向上取整到 128 的倍数，宽高各不超过 1536 像素，不放大原图。
- 同一页面、同一公开地址的并发下载在不同宽度间共享。压缩源文件缓存最多保留 12 项、12 MiB 的空闲内容，分档输出缓存最多保留 24 项、8 MiB 编码数据。仍在使用的任务可暂时超过上限。最后一个使用者取消后会中止在途请求。应用应使用带版本的公开 URL，不把身份凭据放入查询字符串。会话内缓存不表示跨进程持久化。
- 在仓库根目录运行 `node tests/media-policy.mjs`。需要 OpenSSL、Playwright 和 Chromium。脚本用临时证书在两个本机端口校验真实 GET 次数、缓存隔离、CORS、CSP、取消、超时和坏图恢复。证书只供本次测试浏览器使用。

## 延迟加载与短视频播放

将用户是否允许加载、是否自动播放、是否循环分开处理。应用持有偏好和每条内容的展开状态。用 [PaneDeferredContent](../kotlin/ktpane-ui/src/dev/ktpane/ui/MediaGallery.kt) 包住 [PaneVideoPreview](../kotlin/ktpane-ui/src/dev/ktpane/ui/VideoPreview.kt)，折叠时不会挂载播放器或探测元数据。关闭自动播放后，展开仍会读取短片并显示首帧。

```kotlin
import androidx.compose.runtime.Composable
import dev.ktpane.ui.PaneDeferredContent
import dev.ktpane.ui.PaneVideoPreview

@Composable
fun ShortVideo(
    source: String,
    visible: Boolean,
    onReveal: () -> Unit,
    autoplay: Boolean = false,
    loop: Boolean = false,
) {
    PaneDeferredContent(visible, onReveal, "点击加载视频") {
        PaneVideoPreview(
            source, "短片画面",
            allowedOrigins = listOf("https://media.example.org"),
            autoplay = autoplay,
            loop = loop,
        )
    }
}
```

播放时，普通尺寸播放器在指针静止约 2.5 秒后淡出控制条。真实移动或按下重新显示。键盘焦点位于控件、速度菜单打开或采用紧凑布局时保留控件。可选的 `failure = { message, retry -> … }` 用调用方的界面替换错误面板，同时释放失败的播放会话。调用 `retry()` 重新创建播放器。[Fieldnotes](../examples/workbench/src/FeedMedia.kt) 在这里保留原链接和「重新载入」，[独立用例](../tests/consumer/Clips.kt) 同时展示默认错误面板和自定义恢复操作。

默认仅允许同源资源和有效的本机文件票据，静音开始，自动播放和循环均关闭。跨源短片要求显式 HTTPS 精确来源、宿主 `connect-src` 和站点 CORS 同时允许，解码需要 `media-src blob:`。请求不带凭据或引用页，拒绝重定向。远端仅接收 `video/mp4` 和 `video/webm`，按声明长度和实际读取字节双重限制为每条 64 MiB，下载限时 15 秒。实际编码还需 WebView 支持。当前会读完整个文件再解码，不支持 Range 点播或直播。画面在 Compose 内合成，采样最长边 480 像素，播放时约每秒最多 15 次，音频和进度使用媒体时钟。

| 操作 | 结果 |
| --- | --- |
| 仅部分进入视口 | 页面可见并相交才请求资源。可手动播放 |
| 完整进入视口 | 首帧可用且完整可见持续 200 毫秒后，若启用自动播放则申请播放。已有播放器占用时只保留最新候选，轮到它时再核对资格 |
| 手动播放另一条 | 暂停上一条并保留进度。手动暂停后，普通重排或循环设置变化不会触发重播 |
| 从完整变为部分可见 | 暂停一次。此时仍可手动继续播放，重复报告部分可见不会再次暂停 |
| 完全滚出或页面隐藏 | 取消等待和在途读取，已载入的短片暂停并保留位置。卸载组件或撤销文件票据时释放对应实例 |
| 自动播放被浏览器权限策略拒绝 | 保留首帧，可手动播放。切源或重新挂载后，旧实例的迟到结果不能接管播放 |

自定义控件可通过 [Runtime](../runtime/web/media.mjs) 的 `openVideo(source, frame, status, failure, origins)` 创建独立实例。布局变化时调用 `update(fullyVisible, intersects, autoplay, loop)`，卸载时调用 `dispose()`。元数据就绪后可读 `naturalWidth` 和 `naturalHeight`。旧的四参 `decoder` 保留单个可替换预览槽，创建新的旧式预览会释放上一条旧式预览。

**对照口径**　[Jumble 播放器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/components/VideoPlayer/index.tsx#L74)和[播放管理器](https://github.com/CodyTseng/jumble/blob/55c7d26753fc2b0e5940cc462358016179b557e1/src/services/media-manager.service.ts#L65)提供延时复查、候选排队和手动切换的源码依据。桌面原版实测用 5.055 秒 MP4，观察到完整进入后续播，部分滚出暂停，部分可见时仍可手动播放，关闭自动播放后手动循环并滚出，返回时保持暂停。

**独立复验**　运行 `node tests/media-playback.mjs`，需要 Chrome、Playwright、OpenSSL 和 FFmpeg。脚本使用临时回环 HTTPS 服务、带帧号的 MP4 和竖版 WebM，验证多实例、自动播放、循环、失效请求与资源释放。拒播、迟到响应和页面隐藏由测试注入，解码与播放时钟来自 Chrome。此脚本不验证音频输出、打包 WebView 或完整应用操作。
