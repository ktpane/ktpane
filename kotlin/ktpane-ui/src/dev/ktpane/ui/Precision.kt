package dev.ktpane.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Non-negative amounts in integer minor units. No binary floating point in parsing or conversion. */
object PaneMoney {
    fun parse(text: String, digits: Int = 2): Long? {
        require(digits in 0..6)
        val amount = text.trim()
        val split = amount.indexOf('.')
        if (split >= 0 && digits == 0) return null
        val whole = amount.substringBefore('.')
        val fraction = amount.substringAfter('.', "")
        if (whole.isEmpty() || whole.any { it !in '0'..'9' } ||
            fraction.length > digits || fraction.any { it !in '0'..'9' }) return null
        return (whole + fraction.padEnd(digits, '0')).toLongOrNull()
    }

    fun format(minor: Long, digits: Int = 2): String {
        require(digits in 0..6 && minor >= 0)
        val text = minor.toString().padStart(digits + 1, '0')
        return if (digits == 0) text else text.dropLast(digits) + "." + text.takeLast(digits)
    }

    /** Round half up. The product of the remainder and the numerator fits in a signed Long. */
    fun convert(minor: Long, numerator: Int, denominator: Int): Long? {
        require(minor >= 0 && numerator > 0 && denominator > 0)
        val quotient = minor / denominator
        val fractional = ((minor % denominator) * numerator + denominator / 2) / denominator
        if (quotient > (Long.MAX_VALUE - fractional) / numerator) return null
        return quotient * numerator + fractional
    }
}

@Composable
fun PaneCurrencyInput(
    state: TextFieldState,
    currency: String,
    modifier: Modifier = Modifier,
    digits: Int = 2,
    currencies: List<String> = listOf(currency),
    onCurrencyChange: (String) -> Unit = {},
    enabled: Boolean = true,
    invalidText: String = "请输入有效金额",
    onValueChange: (Long?) -> Unit,
) {
    require(currency in currencies && digits in 0..6)
    val text = state.text.toString()
    val composing = state.composition != null
    val amount = PaneMoney.parse(text, digits)
    val latest by rememberUpdatedState(onValueChange)
    LaunchedEffect(amount, currency, composing, digits) { if (!composing) latest(amount) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneTextField(state, Modifier.weight(1f), placeholder = PaneMoney.format(0L, digits),
                enabled = enabled, label = currency)
            if (currencies.size == 1) PaneBadge(currency)
            else PaneSelect(currencies, currencies.indexOf(currency), Modifier.width(94.dp), enabled && !composing) {
                onCurrencyChange(currencies[it])
            }
        }
        if (!composing && text.isNotBlank() && amount == null) {
            PaneText(invalidText, color = LocalPaneColors.current.danger, size = LocalPaneMetrics.current.caption)
        }
    }
}

/** Static ratio in minor units. Switching direction preserves the editable amount. */
@Composable
fun PaneExchange(
    state: TextFieldState,
    from: String,
    to: String,
    numerator: Int,
    denominator: Int,
    reversed: Boolean,
    modifier: Modifier = Modifier,
    digits: Int = 2,
    enabled: Boolean = true,
    swapLabel: String = "交换方向",
    invalidText: String = "金额无效或超出范围",
    onReversedChange: (Boolean) -> Unit,
) {
    require(numerator > 0 && denominator > 0)
    val source = if (reversed) to else from
    val target = if (reversed) from else to
    val n = if (reversed) denominator else numerator
    val d = if (reversed) numerator else denominator
    val amount = PaneMoney.parse(state.text.toString(), digits)
    val result = if (state.composition == null && amount != null) PaneMoney.convert(amount, n, d) else null
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneCurrencyInput(state, source, digits = digits, enabled = enabled, invalidText = invalidText) {}
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneButton(swapLabel, enabled = enabled && state.composition == null, style = PaneButtonStyle.Secondary) {
                onReversedChange(!reversed)
            }
            PaneText("× $n / $d", Modifier.padding(top = 7.dp), color = LocalPaneColors.current.muted)
        }
        PaneCard(Modifier.fillMaxWidth(), padding = 12.dp) {
            val display = result?.let { PaneMoney.format(it, digits) }
                ?: if (amount != null && state.composition == null) invalidText else "—"
            PaneText("$target   $display", weight = FontWeight.Medium)
        }
    }
}

// A canvas has a single tab stop and supports press, drag, and keyboard adjustment.
// Updated callbacks let a drag survive recomposition when the caller writes the value back.
@Composable
private fun PrecisionSurface(
    label: String,
    description: String,
    enabled: Boolean,
    modifier: Modifier,
    onPoint: (Float, Float) -> Unit,
    onKey: (Key) -> Boolean,
    semantics: SemanticsPropertyReceiver.() -> Unit = {},
    draw: DrawScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focus = remember { FocusRequester() }
    val applyPoint by rememberUpdatedState(onPoint)
    Canvas(modifier.controlFrame(source, enabled)
        .semantics {
            contentDescription = label
            stateDescription = description
            // Keep the labelled range in the accessibility tree while locked.
            semantics()
            if (!enabled) disabled()
        }
        .focusRequester(focus).onPreviewKeyEvent { enabled && it.type == KeyEventType.KeyDown && onKey(it.key) }
        .focusable(enabled, source)
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                fun move(point: Offset) {
                    applyPoint((point.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        (point.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
                val press = awaitFirstDown()
                focus.requestFocus()
                press.consume()
                move(press.position)
                drag(press.id) { change ->
                    move(change.position)
                    change.consume()
                }
            }
        }, onDraw = draw)
}

private fun Int.nudge(key: Key, range: IntRange, horizontal: Int = 1, vertical: Int = -1): Int? {
    val delta = when (key) {
        Key.DirectionLeft -> -horizontal
        Key.DirectionRight -> horizontal
        Key.DirectionUp -> -vertical
        Key.DirectionDown -> vertical
        Key.MoveHome -> return range.first
        Key.MoveEnd -> return range.last
        else -> return null
    }
    return (toLong() + delta).coerceIn(range.first.toLong(), range.last.toLong()).toInt()
}

@Composable
fun PaneBarPicker(
    values: List<Int>,
    selected: Int,
    modifier: Modifier = Modifier,
    labels: List<String> = emptyList(),
    label: String = "柱状选择",
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    require(selected in values.indices && values.all { it >= 0 })
    require(labels.isEmpty() || labels.size == values.size)
    val colors = LocalPaneColors.current
    val max = values.max().coerceAtLeast(1)
    val description = (labels.getOrNull(selected) ?: "#${selected + 1}") + " · " + values[selected]
    val position = if (paneReduceMotion()) selected.toFloat() else
        animateFloatAsState(selected.toFloat(), tween(115)).value
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(description, weight = FontWeight.Medium)
        PrecisionSurface(label, description, enabled, Modifier.fillMaxWidth().height(116.dp),
            onPoint = { x, _ -> onSelect((x * values.size).toInt().coerceIn(values.indices)) },
            onKey = { key -> selected.nudge(key, values.indices)?.let { onSelect(it); true } ?: false },
            semantics = {
                if (values.size > 1) {
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..values.lastIndex.toFloat(), values.size - 2)
                    setProgress {
                        if (enabled) onSelect(it.roundToInt().coerceIn(values.indices))
                        enabled
                    }
                }
            }) {
            val step = size.width / values.size
            val height = size.height / 12f
            values.forEachIndexed { i, value ->
                val count = (value.toFloat() / max * 12).roundToInt().coerceAtLeast(if (value > 0) 1 else 0)
                for (j in 0 until 12) {
                    val base = if (j < count) colors.muted.copy(alpha = .62f) else colors.line
                    val picked = if (j < count) colors.accent else colors.accent.copy(alpha = .22f)
                    val color = lerp(base, picked, (1f - abs(position - i)).coerceAtLeast(0f))
                    drawRect(color, Offset((i + .1f) * step, size.height - (j + .86f) * height),
                        Size(step * .8f, height * .72f))
                }
            }
        }
    }
}

@Composable
fun PaneRangeMeter(
    value: Int,
    range: IntRange,
    modifier: Modifier = Modifier,
    label: String = "数值",
    enabled: Boolean = true,
    onChange: (Int) -> Unit,
) {
    require(range.first < range.last && value in range)
    val colors = LocalPaneColors.current
    val span = range.last.toLong() - range.first
    val ratio = (value.toLong() - range.first).toDouble() / span
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaneText("$label · $value", weight = FontWeight.Medium)
        PrecisionSurface(label, value.toString(), enabled, Modifier.fillMaxWidth().height(72.dp),
            onPoint = { x, _ -> onChange((range.first + (x.toDouble() * span).roundToLong()).toInt()) },
            onKey = { key -> value.nudge(key, range)?.let { onChange(it); true } ?: false },
            semantics = {
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
                setProgress {
                    if (enabled) onChange(it.roundToInt().coerceIn(range))
                    enabled
                }
            }) {
            val bottom = size.height - 6.dp.toPx()
            val pad = minOf(2.dp.toPx(), size.width / 2)
            val cursor = pad + ratio.toFloat() * (size.width - 2 * pad)
            for (tick in 0..40) {
                val x = pad + tick * (size.width - 2 * pad) / 40f
                val near = (1f - abs(cursor - x) / (size.width * .2f).coerceAtLeast(1f)).coerceAtLeast(0f)
                val height = (if (tick % 5 == 0) 24f else 12f) + 24f * near
                drawLine(if (x <= cursor) colors.accent else colors.line, Offset(x, bottom),
                    Offset(x, bottom - height.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            }
            drawLine(colors.ink, Offset(cursor, 5.dp.toPx()), Offset(cursor, bottom), 3.dp.toPx())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PaneText(range.first.toString(), color = colors.muted)
            PaneText(range.last.toString(), color = colors.muted)
        }
    }
}

@Composable
fun PaneDayGrid(
    values: List<Int>,
    selected: Int,
    modifier: Modifier = Modifier,
    labels: List<String> = emptyList(),
    firstWeekday: Int = 1,
    label: String = "每日记录",
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    require(selected in values.indices && values.all { it >= 0 } && firstWeekday in 1..7)
    require(labels.isEmpty() || labels.size == values.size)
    val colors = LocalPaneColors.current
    val offset = firstWeekday - 1
    val columns = (offset + values.size + 6) / 7
    val max = values.max().coerceAtLeast(1)
    val text = (labels.getOrNull(selected) ?: "#${selected + 1}") + " · " + values[selected]
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("$label   $text")
        PrecisionSurface(label, text, enabled, Modifier.fillMaxWidth().height(168.dp),
            onPoint = { x, y ->
                val col = (x * columns).toInt().coerceAtMost(columns - 1)
                val row = (y * 7).toInt().coerceAtMost(6)
                val index = col * 7 + row - offset
                if (index in values.indices) onSelect(index)
            },
            onKey = { key -> selected.nudge(key, values.indices, 7, 1)?.let { onSelect(it); true } ?: false },
            semantics = {
                if (values.size > 1) {
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..values.lastIndex.toFloat(), values.size - 2)
                    setProgress {
                        if (enabled) onSelect(it.roundToInt().coerceIn(values.indices))
                        enabled
                    }
                }
            }) {
            val w = size.width / columns
            val h = size.height / 7
            val r = minOf(w, h) * .37f
            values.forEachIndexed { i, v ->
                val slot = i + offset
                val center = Offset((slot / 7 + .5f) * w, (slot % 7 + .5f) * h)
                drawCircle(if (v == 0) colors.line else colors.accent,
                    r * (.26f + .65f * sqrt(v.toFloat() / max)), center)
                if (selected == i) drawCircle(colors.ink, r * 1.14f, center, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** Normalized coordinates with (0, 0) at the top left and (1, 1) at the bottom right. */
@Composable
fun PaneXYPad(
    x: Float,
    y: Float,
    modifier: Modifier = Modifier,
    label: String = "二维坐标",
    enabled: Boolean = true,
    onChange: (Float, Float) -> Unit,
) {
    require(x in 0f..1f && y in 0f..1f)
    val colors = LocalPaneColors.current
    val text = "X ${(x * 100).roundToInt()}%   Y ${(y * 100).roundToInt()}%"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText(text)
        PrecisionSurface(label, text, enabled, Modifier.fillMaxWidth().height(166.dp),
            onPoint = onChange,
            onKey = { key ->
                val horizontal = when (key) {
                    Key.DirectionLeft -> -.01f
                    Key.DirectionRight -> .01f
                    else -> 0f
                }
                val vertical = when (key) {
                    Key.DirectionUp -> -.01f
                    Key.DirectionDown -> .01f
                    else -> 0f
                }
                if (horizontal == 0f && vertical == 0f) false else {
                    onChange((x + horizontal).coerceIn(0f, 1f), (y + vertical).coerceIn(0f, 1f))
                    true
                }
            }) {
            drawRect(colors.tint)
            for (i in 1..9) {
                val part = i / 10f
                drawLine(colors.line, Offset(size.width * part, 0f), Offset(size.width * part, size.height))
                drawLine(colors.line, Offset(0f, size.height * part), Offset(size.width, size.height * part))
            }
            // Keep the thumb fully inside the surface at 0% and 100%.
            val pad = minOf(8.dp.toPx(), size.minDimension / 2)
            val p = Offset((size.width * x).coerceIn(pad, size.width - pad),
                (size.height * y).coerceIn(pad, size.height - pad))
            drawLine(colors.accent, Offset(0f, p.y), Offset(size.width, p.y), 1.5.dp.toPx())
            drawLine(colors.accent, Offset(p.x, 0f), Offset(p.x, size.height), 1.5.dp.toPx())
            drawCircle(colors.surface, 8.dp.toPx(), p)
            drawCircle(colors.accent, 5.dp.toPx(), p)
        }
    }
}

@Immutable
data class PaneEmoji(val glyph: String, val name: String, val group: String = "")

/** Lazily loaded Emoji 17 index. Applications supplying their own [PaneEmoji] never need it. */
object PaneEmojiIndex {
    val groups = listOf("表情与情感", "人物与身体", "动物与自然", "食物与饮料", "旅行与地点", "活动", "物品", "符号", "旗帜")
    val tones = listOf("🏻", "🏼", "🏽", "🏾", "🏿")
    private val names = mutableMapOf<String, String>()
    val items: List<PaneEmoji> = emojiRows().map {
        val (group, glyph, zh, en) = it.split('|')
        names[glyph] = en
        PaneEmoji(glyph, zh, groups[group.toInt()])
    }.toList()
    private val index = items.associateBy { it.glyph }

    private val baseData: PaneEmojiBaseData by lazy { paneBuildEmojiBaseData(emojiRows().toList(), groups) }

    /**
     * Deduplicated base entries (1,931) in Unicode group order. Each entry holds real sequences for
     * tone indexes 0..5 via [PaneEmojiItem.glyph]; non-tone items return their base unchanged.
     */
    val baseItems: List<PaneEmojiItem> by lazy { baseData.items }

    /**
     * Thirty `family` base entries whose glyphs in the bundled `noto-emoji.woff2` are grey-card
     * silhouette placeholder artwork. Both Skiko and browser Canvas 2D draw those exact grey cards
     * from the font's own CPAL palette (audited 2026-12-23, pixel IoU = 1.0); the Unicode sequences
     * themselves are valid and stay in [PaneEmojiIndex.items] and [PaneEmojiIndex.search].
     */
    internal val familySilhouetteBases: Set<String> by lazy {
        baseItems.filter { it.enName == "family" || it.enName.startsWith("family:") }.map { it.base }.toSet()
    }

    /** Finds the base entry for any member glyph (default, toned or merged mixed-tone spelling). */
    fun entryFor(glyph: String): PaneEmojiItem? = baseData.entryFor(glyph)

    internal fun extraTermsLowerFor(base: String): String = baseData.extraLowerFor(base)

    private val popularBases = listOf(
        "🙂", "🙌", "👩‍💻", "❤️", "✨", "🥳", "🌙", "🔥", "👍", "🇨🇳", "🐦‍🔥", "#️⃣", "☕", "🐈", "🌿",
    )

    private val baseRanked: List<PaneEmojiItem> by lazy {
        val pop = popularBases.mapNotNull { entryFor(it) }
        pop + baseItems.filterNot { item -> pop.any { it.base == item.base } }
    }

    /**
     * Match literal sequence, localized name or English name at base-entry granularity.
     * [tone] substitutes the matching skin-tone variant instead of filtering out non-toned items.
     * When [recent] is supplied, its order is kept (glyphs preserved as recorded unless [tone] is set).
     */
    fun search(query: String = "", group: String? = null, tone: String? = null,
               recent: List<String>? = null): List<PaneEmoji> {
        val term = query.trim().lowercase()
        val toneIndex = tones.indexOf(tone) + 1
        if (recent != null) {
            val source = recent.distinct().mapNotNull(index::get)
            return source.filter {
                (group == null || it.group == group) &&
                    (term.isEmpty() || term in it.glyph || term in it.name || names.getValue(it.glyph).contains(term, true))
            }.map { item ->
                if (toneIndex == 0) item
                else {
                    val base = entryFor(item.glyph)
                    if (base != null && base.supportsTone) PaneEmoji(base.glyph(toneIndex), item.name, item.group)
                    else item
                }
            }
        }
        if (group == null && term.isEmpty()) {
            return baseRanked.map { PaneEmoji(it.glyph(toneIndex), it.zhName, it.group) }
        }
        val words = term.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return baseRanked.mapNotNull { entry ->
            if (group != null && entry.group != group) return@mapNotNull null
            val hit = words.isEmpty() || words.all { w ->
                w in entry.zhName.lowercase() || w in entry.enName.lowercase() ||
                    w in extraTermsLowerFor(entry.base) || w in entry.glyph(toneIndex).lowercase() || w in entry.base.lowercase()
            }
            if (hit) PaneEmoji(entry.glyph(toneIndex), entry.zhName, entry.group) else null
        }
    }
}

/** Hoist above a popup and scope by account. Persistence of [recent] is opt-in. */
@Stable
class PaneEmojiState(initialRecent: List<String> = emptyList(), initialTone: Int = 0) {
    init {
        require(initialTone in 0..5) { "Skin tone index must be in 0..5: $initialTone" }
    }

    var recent by mutableStateOf(initialRecent.distinct().take(32))
        private set
    var tone by mutableStateOf<String?>(PaneEmojiIndex.tones.getOrNull(initialTone - 1))
        private set

    /** Skin-tone index in 0..5 (0 = default, 1..5 = [PaneEmojiIndex.tones] positions). */
    val toneIndex: Int get() = PaneEmojiIndex.tones.indexOf(tone) + 1

    fun setSkinTone(value: String?) {
        require(value == null || value in PaneEmojiIndex.tones)
        tone = value
    }

    /** Sets tone by index 0..5 (0 restores the default tone). */
    fun setTone(index: Int) {
        require(index in 0..5) { "Skin tone index must be in 0..5: $index" }
        tone = PaneEmojiIndex.tones.getOrNull(index - 1)
    }

    fun record(glyph: String) {
        recent = (listOf(glyph) + recent.filterNot { it == glyph }).take(32)
    }

    fun clearRecent() { recent = emptyList() }
}

@Composable
fun rememberPaneEmojiState(initialRecent: List<String> = emptyList(), initialTone: Int = 0): PaneEmojiState =
    remember { PaneEmojiState(initialRecent, initialTone) }

@Immutable
data class PaneModel(val id: String, val name: String, val provider: String, val detail: String = "")

/** Filters and favorites stay on the client. The component does not contact any provider. */
@Composable
fun PaneModelPicker(
    models: List<PaneModel>,
    selected: String?,
    favorites: Set<String>,
    onFavoritesChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索模型",
    allLabel: String = "全部",
    favoriteLabel: String = "收藏",
    emptyText: String = "无匹配模型",
    onSelect: (String) -> Unit,
) {
    require(models.map { it.id }.toSet().size == models.size)
    val providers = models.map { it.provider }.distinct()
    var group by remember(providers) { mutableIntStateOf(0) }
    val search = remember { TextFieldState() }
    val term = search.text.toString().trim()
    val visible = models.filter {
        val member = when (group) {
            0 -> true
            1 -> it.id in favorites
            else -> it.provider == providers[group - 2]
        }
        member && (it.name.contains(term, true) || it.provider.contains(term, true) || it.id.contains(term, true))
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTextField(search, Modifier.fillMaxWidth(), placeholder)
        PaneTabs(listOf(allLabel, favoriteLabel) + providers, group) { group = it }
        if (visible.isEmpty()) PaneText(emptyText, color = LocalPaneColors.current.muted)
        else key(group, term) {
            PaneList(visible, key = { it.id }, modifier = Modifier.fillMaxWidth().heightIn(max = 188.dp)) { model ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val marked = model.id in favorites
                    PaneListItem(model.name, model.id == selected, Modifier.weight(1f),
                        listOf(model.provider, model.detail).filter { it.isNotBlank() }.joinToString(" · ")) {
                        if (search.composition == null) onSelect(model.id)
                    }
                    PaneCheckbox(marked, favoriteLabel, enabled = search.composition == null) {
                        onFavoritesChange(if (it) favorites + model.id else favorites - model.id)
                    }
                }
            }
        }
    }
}

@Composable
fun PaneUsage(
    used: Long,
    limit: Long,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    label: String = "用量",
    detail: String = "",
    onExpandedChange: (Boolean) -> Unit,
) {
    require(used >= 0 && limit > 0)
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val ratio = used.toDouble() / limit
    val percent = (ratio * 100).roundToLong()
    val display = "$used / $limit"
    val pct = if (ratio > 1 && percent == 100L) ">100%" else if (ratio < 1 && percent == 100L) "<100%" else "$percent%"
    val reduce = paneReduceMotion()
    val fraction = ratio.toFloat().coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth().controlFrame(source).semantics {
        stateDescription = display
        if (expanded) collapse { onExpandedChange(false); true } else expand { onExpandedChange(true); true }
    }.clickable(source, indication = null, role = Role.Button) { onExpandedChange(!expanded) }
        .then(if (reduce) Modifier else Modifier.animateContentSize(tween(160)))
        .padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText(label, Modifier.weight(1f), weight = FontWeight.Medium)
            PaneText(pct, color = if (used > limit) colors.danger else colors.accent)
            PaneText(if (expanded) "−" else "+", Modifier.padding(start = 10.dp))
        }
        PaneProgress(fraction, Modifier.clearAndSetSemantics {})
        if (expanded) {
            PaneText(display)
            if (detail.isNotEmpty()) PaneText(detail, color = colors.muted, size = LocalPaneMetrics.current.caption)
        }
    }
}

@Composable
fun PaneDateTimePicker(
    date: PaneDate,
    time: PaneTime,
    modifier: Modifier = Modifier,
    minuteStep: Int = 1,
    minDate: PaneDate = PaneDate.Min,
    maxDate: PaneDate = PaneDate.Max,
    enabled: Boolean = true,
    weekdays: List<String> = listOf("一", "二", "三", "四", "五", "六", "日"),
    onChange: (PaneDate, PaneTime) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneDatePicker(date, minDate = minDate, maxDate = maxDate, enabled = enabled, weekdays = weekdays) {
            onChange(it, time)
        }
        PaneTimePicker(time, minuteStep = minuteStep, enabled = enabled) { onChange(date, it) }
    }
}
