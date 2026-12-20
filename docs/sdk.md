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
