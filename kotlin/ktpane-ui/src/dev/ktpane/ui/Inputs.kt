package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

@Composable
fun PaneSlider(
    value: Float,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    label: String = "调整数值",
    onValueChange: (Float) -> Unit,
) {
    val span = range.endInclusive - range.start
    require(span.isFinite() && span > 0 && value.isFinite() && steps >= 0)
    val colors = LocalPaneColors.current
    val current = value.coerceIn(range.start, range.endInclusive)
    val parts = if (steps == 0) 100f else steps + 1f
    val delta = span / parts
    val slider = remember(range, steps) { SliderState(value = current, steps = steps, trackRange = range) }
    val focus = remember { FocusRequester() }
    SideEffect { slider.value = current }
    Slider(state = slider, enabled = enabled,
        onValueChange = onValueChange,
        modifier = modifier.focusRequester(focus).pointerInput(enabled) {
            if (enabled) awaitPointerEventScope {
                while (true) {
                    if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) focus.requestFocus()
                }
            }
        }.semantics { contentDescription = label }.onPreviewKeyEvent { event ->
            if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val next = when (event.key) {
                Key.DirectionRight, Key.DirectionUp -> current + delta
                Key.DirectionLeft, Key.DirectionDown -> current - delta
                Key.MoveHome -> range.start
                Key.MoveEnd -> range.endInclusive
                else -> return@onPreviewKeyEvent false
            }
            val target = if (steps == 0) next else range.start + ((next - range.start) / delta).roundToInt() * delta
            onValueChange(target.coerceIn(range.start, range.endInclusive))
            true
        },
        colors = SliderDefaults.colors(
            thumbColor = colors.accent, activeTrackColor = colors.accent,
            activeTickColor = colors.onAccent, inactiveTrackColor = colors.tint,
            inactiveTickColor = colors.muted, disabledThumbColor = colors.muted,
            disabledActiveTrackColor = colors.muted, disabledInactiveTrackColor = colors.line
        ))
}

@Composable
fun PaneStepper(
    value: Int,
    modifier: Modifier = Modifier,
    range: IntRange = 0..100,
    step: Int = 1,
    enabled: Boolean = true,
    label: String = "数量",
    onValueChange: (Int) -> Unit,
) {
    require(!range.isEmpty() && step > 0)
    val current = value.coerceIn(range)
    fun move(delta: Int) {
        val next = (current.toLong() + delta).coerceIn(range.first.toLong(), range.last.toLong()).toInt()
        if (next != current) onValueChange(next)
    }
    val source = remember { MutableInteractionSource() }
    val metrics = LocalPaneMetrics.current
    Row(modifier.onPreviewKeyEvent { event ->
        if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionLeft, Key.DirectionDown -> move(-step)
            Key.DirectionRight, Key.DirectionUp -> move(step)
            Key.MoveHome -> onValueChange(range.first)
            Key.MoveEnd -> onValueChange(range.last)
            else -> return@onPreviewKeyEvent false
        }
        true
    }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
        PaneButton("−", enabled = enabled && current > range.first,
            style = PaneButtonStyle.Secondary) { move(-step) }
        Box(Modifier.widthIn(min = 52.dp).heightIn(min = metrics.controlHeight)
            .controlFrame(source, enabled = enabled).semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), range.first.toFloat()..range.last.toFloat())
                if (enabled) setProgress { next ->
                    onValueChange(next.roundToInt().coerceIn(range))
                    true
                } else disabled()
            }.focusable(enabled, source).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            PaneText(current.toString(), weight = FontWeight.Medium)
        }
        PaneButton("+", enabled = enabled && current < range.last,
            style = PaneButtonStyle.Secondary) { move(step) }
    }
}

/** Keep the insertion point in the search field while arrows move the active option. */
@Composable
private fun SearchOptions(
    options: List<String>,
    selected: Set<Int>,
    multiple: Boolean,
    placeholder: String,
    emptyText: String,
    fromEnd: Boolean,
    choose: (Int) -> Unit,
) {
    val field = remember { TextFieldState() }
    val focus = remember { FocusRequester() }
    val search = field.text.toString().trim()
    val indices = remember(search, options) {
        options.indices.filter { options[it].contains(search, ignoreCase = true) }
    }
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    // Active option identity is the original option index so filtering never highlights a neighbour.
    var currentId by remember(options) {
        val initial = if (fromEnd && search.isEmpty()) indices.lastOrNull()
            else indices.firstOrNull { it in selected } ?: indices.firstOrNull()
        mutableIntStateOf(initial ?: -1)
    }
    val activeId = if (currentId in indices) currentId
        else (indices.firstOrNull { it in selected } ?: indices.firstOrNull() ?: -1)
    val scroll = rememberLazyListState()
    PaneTextField(field, Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
        if (!event.isPaneKeyDown() || field.isPaneComposing || indices.isEmpty()) {
            return@onPreviewKeyEvent false
        }
        val activeNow = if (currentId in indices) currentId
            else (indices.firstOrNull { it in selected } ?: indices.firstOrNull() ?: -1)
        val pos = indices.indexOf(activeNow).coerceAtLeast(0)
        when (event.key) {
            Key.DirectionUp -> currentId = indices[(pos + indices.size - 1) % indices.size]
            Key.DirectionDown -> currentId = indices[(pos + 1) % indices.size]
            Key.Enter, Key.NumPadEnter -> indices.getOrNull(pos)?.let { choose(it) }
            else -> return@onPreviewKeyEvent false
        }
        true
    }, placeholder = placeholder)
    Spacer(Modifier.height(metrics.gap))
    if (indices.isEmpty()) {
        PaneText(emptyText, Modifier.padding(metrics.gap), color = colors.muted)
    } else {
        PaneList(indices, key = { it }, modifier = Modifier.fillMaxWidth().heightIn(max = 174.dp),
            spacing = 2.dp, state = scroll) { index ->
            val active = activeId == index
            val mark = if (index in selected) "✓ " else ""
            PaneListItem(mark + options[index], active, Modifier.focusProperties { canFocus = false }) {
                if (!field.isPaneComposing) {
                    currentId = index
                    choose(index)
                    if (multiple) focus.requestFocus()
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(indices, activeId) {
        if (currentId != activeId) currentId = activeId
        if (activeId in indices) {
            val activePos = indices.indexOf(activeId)
            val info = scroll.layoutInfo
            val item = info.visibleItemsInfo.find { it.index == activePos }
            if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
                scroll.scrollToItem(activePos)
            }
        }
    }
}

@Composable
fun PaneCombobox(
    options: List<String>,
    selected: Int?,
    modifier: Modifier = Modifier,
    placeholder: String = "选择一项",
    searchPlaceholder: String = "搜索选项",
    emptyText: String = "无匹配选项",
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val label = selected?.let { options.getOrNull(it) } ?: placeholder
    ActionPopup(label, modifier, enabled, 280.dp, LocalPaneMetrics.current.gap) { fromEnd, close ->
        SearchOptions(options, setOfNotNull(selected), false, searchPlaceholder, emptyText, fromEnd) { index ->
            close()
            onSelect(index)
        }
    }
}

@Composable
fun PaneMultiSelect(
    options: List<String>,
    selected: Set<Int>,
    modifier: Modifier = Modifier,
    label: String = "添加选项",
    searchPlaceholder: String = "搜索选项",
    emptyText: String = "无匹配选项",
    enabled: Boolean = true,
    removeLabel: (String) -> String = { "移除$it" },
    onSelectionChange: (Set<Int>) -> Unit,
) {
    val indices = selected.filterTo(mutableSetOf()) { it in options.indices }
    val gap = LocalPaneMetrics.current.gap
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap)) {
        indices.sorted().forEach { index ->
            key(index) {
                PaneChip(options[index], modifier = Modifier.align(Alignment.CenterVertically),
                    enabled = enabled, removeLabel = removeLabel(options[index]),
                    onRemove = { onSelectionChange(indices - index) })
            }
        }
        ActionPopup(label, Modifier, enabled, 280.dp, gap) { fromEnd, _ ->
            SearchOptions(options, indices, true, searchPlaceholder, emptyText, fromEnd) { index ->
                onSelectionChange(if (index in indices) indices - index else indices + index)
            }
        }
    }
}

/** Preserve callers passing all eight original arguments positionally. */
@Composable
fun PaneMultiSelect(
    options: List<String>, selected: Set<Int>, modifier: Modifier, label: String, searchPlaceholder: String,
    emptyText: String, enabled: Boolean, onSelectionChange: (Set<Int>) -> Unit,
) = PaneMultiSelect(options, selected, modifier, label, searchPlaceholder, emptyText, enabled,
    removeLabel = { "移除$it" }, onSelectionChange = onSelectionChange)

@Composable
fun PaneToggleGroup(
    options: List<String>,
    selected: Set<Int>,
    modifier: Modifier = Modifier,
    multiple: Boolean = false,
    enabled: Boolean = true,
    onSelectionChange: (Set<Int>) -> Unit,
) {
    require(multiple || selected.size <= 1)
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val scope = rememberGroupFocusScope()
    val allKeys = remember(options) { itemKeys(options) }
    val navigable = remember(options, allKeys, enabled) {
        if (enabled) options.indices.map { allKeys[it] } else emptyList()
    }
    val shape = RoundedCornerShape(metrics.radius)
    val row = if (multiple) modifier else modifier.selectableGroup()
    Row(row.horizontalScroll(rememberScrollState()).background(colors.canvas, shape)
        .border(1.dp, colors.line, shape).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        options.forEachIndexed { index, option ->
            val itemKey = allKeys[index]
            key(itemKey) {
                val source = remember { MutableInteractionSource() }
                val chosen = index in selected
                val action = if (multiple) {
                    Modifier.toggleable(chosen, source, null, enabled, Role.Checkbox) { check ->
                        onSelectionChange(if (check) selected + index else selected - index)
                    }
                } else {
                    Modifier.selectable(chosen, source, null, enabled, Role.RadioButton) {
                        onSelectionChange(setOf(index))
                    }
                }
                Box(Modifier.groupItemFocus(scope, itemKey)
                    .moveInGroup(scope, navigable, itemKey, vertical = false,
                        onMove = if (multiple) null else { next ->
                            allKeys.indexOf(next).takeIf { it >= 0 }?.let { onSelectionChange(setOf(it)) }
                        })
                    .controlFrame(source, enabled, chosen)
                    .then(action).padding(horizontal = 12.dp, vertical = metrics.gap)) {
                    PaneText(option, color = if (chosen) colors.accent else colors.ink,
                        weight = if (chosen) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
fun PaneSearchField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索",
    clearLabel: String = "清空",
    enabled: Boolean = true,
    label: String = placeholder,
    pill: Boolean = false,
    iconClear: Boolean = false,
    leadingIcon: Boolean = pill,
    trailing: @Composable RowScope.() -> Unit = {},
    onSearch: (String) -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val fieldShape = if (pill) CircleShape else null
    fun clear() {
        if (state.isPaneComposing) return
        state.edit { replace(0, length, "") }
        focus.requestFocus()
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        PaneEditor(
            state = state,
            modifier = Modifier.weight(1f).focusRequester(focus)
                .fieldStyle(source, enabled, label, shape = fieldShape)
                .onPreviewKeyEvent { event ->
                    if (!enabled || state.isPaneComposing || event.type != KeyEventType.KeyDown) {
                        return@onPreviewKeyEvent false
                    }
                    when {
                        event.isPaneEnter() -> {
                            onSearch(state.text.toString().trim())
                            true
                        }
                        event.key == Key.Escape -> {
                            if (state.text.isNotEmpty()) {
                                clear()
                                true
                            } else false
                        }
                        else -> false
                    }
                },
            enabled = enabled,
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = source,
            decorator = { input ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (leadingIcon) {
                        PaneIcon(PaneIcons.Search, size = 16.dp, tint = LocalPaneColors.current.muted)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.text.isEmpty()) {
                            PaneText(placeholder, color = LocalPaneColors.current.muted, maxLines = 1)
                        }
                        input()
                    }
                }
            },
        )
        val canClear = enabled && state.text.isNotEmpty() && !state.isPaneComposing
        if (iconClear) {
            if (state.text.isNotEmpty()) {
                PaneIconButton(PaneIcons.Close, clearLabel, enabled = canClear, onClick = ::clear)
            }
        } else {
            PaneButton(clearLabel, enabled = canClear, style = PaneButtonStyle.Quiet, onClick = ::clear)
        }
        trailing()
    }
}

/** A single editable code supports ordinary paste, selection, Backspace and leading zeros. */
@Composable
fun PaneInputOTP(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    length: Int = 6,
    label: String = "验证码",
    enabled: Boolean = true,
    onComplete: (String) -> Unit = {},
) {
    require(length in 1..12)
    val limit = length
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val latest by rememberUpdatedState(onComplete)
    val focused by source.collectIsFocusedAsState()
    val metrics = LocalPaneMetrics.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val style = LocalTextStyle.current.copy(color = Color.Transparent, fontSize = metrics.body,
        letterSpacing = 0.sp, textDirection = TextDirection.Ltr)
    val digit = rememberTextMeasurer().measure("0", style).size.width
    val shape = RoundedCornerShape(metrics.radius)
    // Keep a single native editing surface for selection, paste and backspace.
    // The decorative slots share the same digit pitch and never create tab stops.
    BoxWithConstraints(modifier.alpha(if (enabled) 1f else .45f)) {
        val width = minOf(maxWidth, 48.dp * limit)
        val pitch = width / limit
        val spacing = with(density) { (pitch - digit.toDp()).coerceAtLeast(0.dp).toSp() }
        BasicTextField(
            state = state, modifier = Modifier.width(width).semantics { contentDescription = label },
            enabled = enabled, interactionSource = source, lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            inputTransformation = InputTransformation {
                val original = asCharSequence().toString()
                val digits = original.filter { it in '0'..'9' }.take(limit)
                if (original != digits) replace(0, original.length, digits)
            },
            textStyle = style.copy(letterSpacing = spacing),
            cursorBrush = SolidColor(Color.Transparent),
            decorator = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    inner()
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                        repeat(limit) { index ->
                            val position = if (layoutDirection == LayoutDirection.Rtl) limit - index - 1 else index
                            val active = focused && state.selection.collapsed &&
                                state.selection.end.coerceAtMost(limit - 1) == position
                            val selected = position in state.selection.min until state.selection.max
                            val emphasis = selectionProgress(active || selected)
                            Box(Modifier.weight(1f).heightIn(min = metrics.controlHeight + 6.dp)
                                .padding(horizontal = minOf(2.dp, pitch / 12))
                                .clip(shape)
                                .background(if (selected) colors.tint else colors.surface)
                                .border(1.dp, lerp(colors.line, colors.accent, emphasis), shape)
                                .focusRing(active, colors.accent, shape, 2.dp),
                                contentAlignment = Alignment.Center) {
                                val value = state.text.getOrNull(position)
                                if (value != null) {
                                    PaneText(value.toString(), weight = FontWeight.SemiBold, maxLines = 1)
                                } else {
                                    Canvas(Modifier.matchParentSize()) {
                                        val half = Offset(minOf(3.dp.toPx(), size.width * .19f), 0f)
                                        drawLine(colors.muted.copy(alpha = .5f), center - half, center + half,
                                            strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
    }
    LaunchedEffect(state, length, enabled) {
        if (enabled) snapshotFlow { if (!state.isPaneComposing) state.text.toString() else null }
            .drop(1).collect { code ->
                if (code != null && code.length == length && code.all { it in '0'..'9' }) latest(code)
            }
    }
}

@Composable
fun PanePasswordField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String = "密码",
    placeholder: String = label,
    showLabel: String = "显示",
    hideLabel: String = "隐藏",
    enabled: Boolean = true,
) {
    var visible by remember(enabled) { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val colors = LocalPaneColors.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        BasicSecureTextField(
            state = state, modifier = Modifier.weight(1f).fieldStyle(source, enabled, label),
            enabled = enabled, interactionSource = source,
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            textStyle = LocalTextStyle.current.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            decorator = { inner -> FieldContents(state.text.isEmpty(), placeholder, inner) }
        )
        PaneButton(if (visible) hideLabel else showLabel, enabled = enabled,
            style = PaneButtonStyle.Secondary) { visible = !visible }
    }
}
