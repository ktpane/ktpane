package dev.ktpane.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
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
    PaneEditor(state, modifier, textStyle, cursorColor, onCaret = onCaret)
}

// The browser may already be composing before CMP publishes state.composition.
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
internal fun composingInBrowser(): Boolean = js("!!window.ktpaneInput?.composing")

/** Check this again at submission time, even if the button looked enabled.
 * The WebView can begin composition before CMP has delivered the first preedit. */
val TextFieldState.isPaneComposing: Boolean get() = composition != null || composingInBrowser()

internal fun TextFieldState.isComposing(): Boolean = isPaneComposing

// During an active IME session arrows, Esc and Enter belong to the candidate window.
internal fun KeyEvent.isPaneKeyDown(): Boolean = type == KeyEventType.KeyDown && !composingInBrowser()

internal fun KeyEvent.isPaneEnter(): Boolean = key == Key.Enter || key == Key.NumPadEnter

internal fun KeyEvent.isPaneEscape(): Boolean = isPaneKeyDown() && key == Key.Escape

internal fun TextFieldState.applyReplacement(start: Int, end: Int, insert: String): TextRange {
    val safeStart = start.coerceIn(0, text.length)
    val safeEnd = end.coerceIn(safeStart, text.length)
    val caret = safeStart + insert.length
    edit {
        replace(safeStart, safeEnd, insert)
        selection = TextRange(caret)
    }
    return TextRange(caret)
}

/**
 * Replace the current selection (or insert at the caret) and collapse the caret after the
 * inserted text. Offsets are UTF-16 code units, matching TextFieldState and IME units.
 * Returns the new collapsed caret range.
 */
fun TextFieldState.replaceSelection(text: String): TextRange =
    applyReplacement(selection.min, selection.max, text)

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun enterSequence(): Int = js("window.ktpaneInput?.enterSequence ?? 0")

/** The editing surface stays mounted while the prompt grows or a suggestion popup opens. */
@Composable
internal fun PaneEditor(
    state: TextFieldState,
    modifier: Modifier,
    textStyle: TextStyle = LocalTextStyle.current.copy(color = LocalPaneColors.current.ink),
    cursorColor: Color = LocalPaneColors.current.accent,
    enabled: Boolean = true,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    interactionSource: MutableInteractionSource? = null,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    onCaret: ((CaretInfo) -> Unit)? = null,
    onEditorKey: (KeyEvent) -> Boolean = { false },
    submitOnEnter: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    decorator: TextFieldDecorator? = null,
) {
    val scroll = rememberScrollState()
    var origin by remember(state) { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var layout by remember(state) { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    var enterHeld by remember(state, enabled) { mutableStateOf<Int?>(null) }
    val report by rememberUpdatedState(onCaret)

    if (onCaret != null) LaunchedEffect(state, scroll) {
        snapshotFlow {
            val base = origin ?: return@snapshotFlow null
            val result = layout?.invoke() ?: return@snapshotFlow null
            val offset = state.selection.end
            if (result.layoutInput.text.length != state.text.length) return@snapshotFlow null
            val rect = result.getCursorRect(offset).translate(base.x, base.y - scroll.value)
            CaretInfo(rect, offset, result.lineCount)
        }.collect { info -> if (info != null) report?.invoke(info) }
    }
    BasicTextField(
        state = state,
        enabled = enabled,
        modifier = modifier.onGloballyPositioned { if (onCaret != null) origin = it.positionInRoot() }
            .onFocusChanged { if (!it.isFocused) enterHeld = null }
            .onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && event.type == KeyEventType.KeyUp) {
                    val consumed = enterHeld != null
                    enterHeld = null
                    return@onPreviewKeyEvent consumed
                }
                if (!enabled || event.type != KeyEventType.KeyDown || state.isComposing()) {
                    return@onPreviewKeyEvent false
                }
                // Holding Enter after choosing a candidate must never send the completed draft.
                if (enter && enterHeld == enterSequence()) return@onPreviewKeyEvent true
                if (onEditorKey(event)) {
                    if (enter) enterHeld = enterSequence()
                    return@onPreviewKeyEvent true
                }
                if (!enter || onSubmit == null || !(event.isCtrlPressed || event.isMetaPressed ||
                        (submitOnEnter && !event.isShiftPressed && !event.isAltPressed))) {
                    return@onPreviewKeyEvent false
                }
                enterHeld = enterSequence()
                onSubmit()
                true
            },
        textStyle = textStyle,
        lineLimits = lineLimits,
        interactionSource = interactionSource,
        inputTransformation = inputTransformation,
        outputTransformation = outputTransformation,
        cursorBrush = SolidColor(cursorColor),
        scrollState = scroll,
        onTextLayout = { read -> if (onCaret != null) layout = read },
        decorator = decorator,
    )
}

/** Restore the backing input after a pointer drag focused the WebView canvas. */
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
fun restorePaneCaret() {
    js("window.ktpaneRestoreCaret?.()")
}
