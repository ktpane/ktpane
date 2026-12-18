package dev.ktpane.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle

/** Internal text layout measurements in root pixels, not the system IME's window. */
data class CaretInfo(val rect: Rect, val offset: Int, val lines: Int)

/** Multiline text without visual transformations. The editor owns scrolling, the caller owns the text. */
@Composable
fun PaneTextArea(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = LocalTextStyle.current,
    cursorColor: Color = LocalPaneColors.current.accent,
    onCaret: (CaretInfo) -> Unit = {},
) {
    val scroll = rememberScrollState()
    var origin by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    val report by rememberUpdatedState(onCaret)

    LaunchedEffect(state, scroll) {
        snapshotFlow {
            val base = origin ?: return@snapshotFlow null
            val result = layout?.invoke() ?: return@snapshotFlow null
            val offset = state.selection.max
            if (offset > result.layoutInput.text.length) return@snapshotFlow null
            val rect = result.getCursorRect(offset).translate(base.x, base.y - scroll.value)
            CaretInfo(rect, offset, result.lineCount)
        }.collect { it?.let(report) }
    }
    BasicTextField(
        state = state,
        modifier = modifier.onGloballyPositioned { origin = it.positionInRoot() },
        textStyle = textStyle,
        cursorBrush = SolidColor(cursorColor),
        scrollState = scroll,
        onTextLayout = { read -> layout = read }
    )
}

/** Restore the backing input after a pointer drag focused the WebView canvas. */
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
fun restorePaneCaret() {
    js("window.ktpaneRestoreCaret?.()")
}
