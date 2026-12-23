package dev.ktpane.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Optional font family for emoji drawn inside [PaneEmojiPicker], [PaneEmojiSphere] and
 * [PaneEmojiReactions]. Templates set this to their bundled color emoji font so COLR ligatures do
 * not depend on the platform fallback chain. Defaults to null, which uses the surrounding text font.
 */
val LocalPaneEmojiFontFamily = staticCompositionLocalOf<FontFamily?> { null }

/** A deduplicated base emoji and the exact sequences for skin tone indexes 0..5 (0 = default). */
@Immutable
class PaneEmojiItem internal constructor(
    val base: String,
    val zhName: String,
    val enName: String,
    val group: String,
    val supportsTone: Boolean,
    private val variants: List<String>,
    internal val extraTerms: List<String> = emptyList(),
) {
    init {
        require(variants.size == 6) { "Expected six tone slots" }
    }

    /** Real font sequence for [toneIndex] (0 default, 1..5 light to dark). Never synthesizes strings. */
    fun glyph(toneIndex: Int = 0): String {
        require(toneIndex in 0..5) { "Skin tone index must be in 0..5: $toneIndex" }
        return variants[toneIndex]
    }

    fun displayName(english: Boolean = false): String = if (english) enName else zhName
}

/** Main layout of the full-index [PaneEmojiPicker]: grid [Panel] or rotatable [Sphere]. */
enum class PaneEmojiLayout { Panel, Sphere }

internal val DefaultPaneToneLabelsZh =
    listOf("默认肤色", "较浅肤色", "中等偏浅肤色", "中等肤色", "中等偏深肤色", "较深肤色")
internal val DefaultPaneToneLabelsEn = listOf(
    "Default tone", "Light skin tone", "Medium-light skin tone",
    "Medium skin tone", "Medium-dark skin tone", "Dark skin tone",
)
private val EmojiGroupIcons = listOf("😊", "👋", "🐻", "🍔", "✈️", "⚽", "💡", "🔣", "🏁")
private val EmojiGroupsEn = listOf(
    "Smileys & Emotion", "People & Body", "Animals & Nature", "Food & Drink",
    "Travel & Places", "Activities", "Objects", "Symbols", "Flags",
)
private val PopularEmojiBases = listOf(
    "🙂", "🙌", "👩‍💻", "❤️", "✨", "🥳", "🌙", "🔥", "👍", "🇨🇳", "🐦‍🔥", "#️⃣", "☕", "🐈", "🌿", "🎉",
)
private val ToneColors = listOf(
    Color(0xFFFFC83D), Color(0xFFF7DECE), Color(0xFFF3D2A2),
    Color(0xFFD5AB88), Color(0xFFAF7E57), Color(0xFF7C533E),
)

private val SmileVector: ImageVector by lazy {
    ImageVector.Builder("PaneEmojiSmile", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(12f, 3.5f)
            arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, true, true, 12f, 20.5f)
            arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, true, true, 12f, 3.5f)
            close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(9f, 10f); lineTo(9f, 10.01f)
            moveTo(15f, 10f); lineTo(15f, 10.01f)
            moveTo(8.5f, 14f)
            arcTo(5f, 5f, 0f, false, true, 15.5f, 14f)
        }
    }.build()
}

private fun codePoints(vararg codes: Int): String {
    val sb = StringBuilder()
    for (cp in codes) {
        if (cp <= 0xFFFF) sb.append(cp.toChar())
        else {
            val v = cp - 0x10000
            sb.append(((v shr 10) + 0xD800).toChar()).append(((v and 0x3FF) + 0xDC00).toChar())
        }
    }
    return sb.toString()
}

/** Strips skin-tone modifiers without touching ZWJ, VS16, keycap or gender/role codepoints. */
internal fun paneStripToneModifiers(value: String): String = buildString(value.length) {
    var i = 0
    while (i < value.length) {
        val c = value[i]
        val code = if (c.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate()) {
            0x10000 + ((c.code - 0xD800) shl 10) + (value[i + 1].code - 0xDC00)
        } else c.code
        if (code !in 0x1F3FB..0x1F3FF) {
            if (code <= 0xFFFF) append(code.toChar())
            else {
                val v = code - 0x10000
                append(((v shr 10) + 0xD800).toChar())
                append(((v and 0x3FF) + 0xDC00).toChar())
            }
        }
        i += if (code > 0xFFFF) 2 else 1
    }
}

private fun toneSequence(chars: String): List<Int> = buildList {
    var i = 0
    while (i < chars.length) {
        val c = chars[i]
        if (c.isHighSurrogate() && i + 1 < chars.length && chars[i + 1].isLowSurrogate()) {
            val code = 0x10000 + ((c.code - 0xD800) shl 10) + (chars[i + 1].code - 0xDC00)
            if (code in 0x1F3FB..0x1F3FF) add(code - 0x1F3FB + 1)
            i += 2
        } else {
            i += 1
        }
    }
}

private val MergeSources = listOf(
    "handshake" to codePoints(0x1FAF1, 0x200D, 0x1FAF2),
    "people with bunny ears" to codePoints(0x1F9D1, 0x200D, 0x1F430, 0x200D, 0x1F9D1),
    "men with bunny ears" to codePoints(0x1F468, 0x200D, 0x1F430, 0x200D, 0x1F468),
    "women with bunny ears" to codePoints(0x1F469, 0x200D, 0x1F430, 0x200D, 0x1F469),
    "people wrestling" to codePoints(0x1F9D1, 0x200D, 0x1FAEF, 0x200D, 0x1F9D1),
    "men wrestling" to codePoints(0x1F468, 0x200D, 0x1FAEF, 0x200D, 0x1F468),
    "women wrestling" to codePoints(0x1F469, 0x200D, 0x1FAEF, 0x200D, 0x1F469),
    "women holding hands" to codePoints(0x1F469, 0x200D, 0x1F91D, 0x200D, 0x1F469),
    "woman and man holding hands" to codePoints(0x1F469, 0x200D, 0x1F91D, 0x200D, 0x1F468),
    "men holding hands" to codePoints(0x1F468, 0x200D, 0x1F91D, 0x200D, 0x1F468),
    "kiss" to codePoints(0x1F9D1, 0x200D, 0x2764, 0xFE0F, 0x200D, 0x1F48B, 0x200D, 0x1F9D1),
    "couple with heart" to codePoints(0x1F9D1, 0x200D, 0x2764, 0xFE0F, 0x200D, 0x1F9D1),
)

internal class PaneEmojiBaseData(
    val items: List<PaneEmojiItem>,
    private val byStripped: Map<String, PaneEmojiItem>,
    private val extraLower: Map<String, String>,
) {
    fun entryFor(glyph: String): PaneEmojiItem? = byStripped[paneStripToneModifiers(glyph)]
    fun extraLowerFor(base: String): String = extraLower[base].orEmpty()
}

/**
 * Builds the deduplicated base index from generated rows.
 *
 * Twelve 20-row groups are mixed-tone ZWJ spellings whose uniform spellings live under compact
 * fully-qualified codepoints (for example `🤝` vs `🫱🏻‍🫲🏼`). Merging them keeps one grid entry
 * per concept and guarantees every selected string is a real single COLR glyph in the bundled font.
 * All tone slots come from real group rows; tone 0 uses the stripped base (all 1,931 verified as
 * single COLR glyphs with HarfBuzz).
 */
internal fun paneBuildEmojiBaseData(rows: List<String>, groupNames: List<String>): PaneEmojiBaseData {
    val grouped = LinkedHashMap<String, MutableList<List<String>>>()
    val order = ArrayList<String>()
    for (row in rows) {
        val parts = row.split('|')
        if (parts.size < 4) continue
        val groupIndex = parts[0].toIntOrNull() ?: continue
        val glyph = parts[1]
        val base = paneStripToneModifiers(glyph)
        if (base !in grouped) {
            grouped[base] = ArrayList()
            order.add(base)
        }
        grouped.getValue(base).add(listOf(glyph, parts[2], parts[3], groupIndex.toString()))
    }

    val sixByEn = HashMap<String, String>()
    for (b in order) {
        val list = grouped.getValue(b)
        if (list.size == 6) {
            val clean = list.firstOrNull { toneSequence(it[0]).isEmpty() } ?: list.first()
            if (clean[2].lowercase() !in sixByEn) sixByEn[clean[2].lowercase()] = b
        }
    }
    val mergeMap = HashMap<String, String>()
    for ((enKey, from) in MergeSources) {
        val target = sixByEn[enKey]
        if (target != null && grouped.containsKey(from)) mergeMap[from] = target
    }

    val mergedAliases = HashMap<String, MutableList<String>>()
    for ((from, to) in mergeMap) {
        val sample = grouped.getValue(from).first()
        mergedAliases.getOrPut(to) { ArrayList() }.add(sample[1].substringBefore(": "))
        mergedAliases.getOrPut(to) { ArrayList() }.add(sample[2].substringBefore(": "))
    }

    val result = ArrayList<PaneEmojiItem>(order.size)
    for (b in order) {
        if (b in mergeMap) continue
        val rowsInGroup = grouped.getValue(b)
        val cleanRows = rowsInGroup.filter { toneSequence(it[0]).isEmpty() }
        val titleRow = cleanRows.firstOrNull() ?: rowsInGroup.first()
        val zh = if (cleanRows.isNotEmpty()) titleRow[1] else titleRow[1].substringBefore(": ")
        val en = if (cleanRows.isNotEmpty()) titleRow[2] else titleRow[2].substringBefore(": ")
        val groupIndex = rowsInGroup.first()[3].toInt()
        val group = groupNames.getOrElse(groupIndex) { groupNames.firstOrNull().orEmpty() }
        val raw = rowsInGroup.map { it[0] }
        val supports = raw.any { toneSequence(it).isNotEmpty() }
        val variants = ArrayList<String>(6)
        variants.add(b)
        if (supports) {
            for (t in 1..5) {
                val uniform = raw.firstOrNull { seq ->
                    val tones = toneSequence(seq)
                    tones.isNotEmpty() && tones.all { it == t }
                } ?: b
                variants.add(uniform)
            }
        } else {
            repeat(5) { variants.add(b) }
        }
        result.add(
            PaneEmojiItem(
                base = b, zhName = zh, enName = en, group = group,
                supportsTone = supports, variants = variants,
                extraTerms = mergedAliases[b]?.distinct().orEmpty(),
            )
        )
    }

    val lookup = HashMap<String, PaneEmojiItem>()
    for (item in result) lookup[item.base] = item
    for ((from, to) in mergeMap) {
        val target = result.firstOrNull { it.base == to }
        if (target != null) lookup[from] = target
    }
    val extraLower = result.associate { it.base to it.extraTerms.joinToString(" ").lowercase() }
    return PaneEmojiBaseData(result, lookup, extraLower)
}

internal fun paneMatchesItem(
    item: PaneEmojiItem, words: List<String>, wholeTerm: String, extraLower: String,
): Int {
    if (words.isEmpty()) return 0
    val zh = item.zhName
    val en = item.enName.lowercase()
    for (w in words) {
        val hit = w in zh || w in en || w in extraLower || item.base == w
        if (!hit) return -1
    }
    return when {
        item.base == wholeTerm -> 0
        en == wholeTerm || zh == wholeTerm -> 1
        en.startsWith(wholeTerm) || zh.startsWith(wholeTerm) -> 2
        else -> {
            val enWords = en.split(' ', '-', ',')
            when {
                words.all { w -> enWords.any { it.startsWith(w) } || w in zh } -> 5
                words.all { w -> w in zh } -> 6
                else -> 12
            }
        }
    }
}

@Composable
private fun rememberEmojiFontFamily(override: FontFamily?): FontFamily? {
    val local = LocalPaneEmojiFontFamily.current
    val fallback = LocalTextStyle.current.fontFamily
    return override ?: local ?: fallback
}

private class PanelCell(
    val key: Any,
    val glyph: String,
    val label: String,
    val detail: String,
    val bitmap: ImageBitmap?,
    val entry: PaneEmojiItem?,
    val resource: PaneEmojiResource?,
)

/** Accessible name; custom resources include their source so equal shortcodes stay distinguishable. */
private val PanelCell.spokenLabel: String
    get() = resource?.let { "${it.source} $label" } ?: label

private class PanelSection(
    val key: String,
    val label: String,
    val iconGlyph: String?,
    val startGridIndex: Int,
    val cells: List<PanelCell>,
)

private class PanelLayoutModel(
    val sections: List<PanelSection>,
    val flatCells: List<PanelCell>,
    val cellFlatIndex: Map<Any, Int>,
    val cellGridIndex: Map<Any, Int>,
    val tabSections: List<PanelSection>,
)

private fun buildPanelModel(
    term: String,
    basePool: List<PaneEmojiItem>,
    snapshotRecent: List<String>,
    resources: List<PaneEmojiResource>,
    toneIndex: Int,
    english: Boolean,
    showRecent: Boolean,
    recentLabel: String,
    popularLabel: String,
    customLabel: String,
    resultsLabel: String,
    extraLower: (String) -> String,
): PanelLayoutModel {
    val searching = term.isNotEmpty()
    val sections = ArrayList<PanelSection>()
    val flat = ArrayList<PanelCell>()
    val cellFlat = HashMap<Any, Int>()
    val cellGrid = HashMap<Any, Int>()
    val tabs = ArrayList<PanelSection>()
    var gridIndex = 0

    fun appendSection(key: String, label: String, iconGlyph: String?, cells: List<PanelCell>, isTab: Boolean) {
        val section = PanelSection(key, label, iconGlyph, gridIndex, cells)
        sections.add(section)
        if (isTab) tabs.add(section)
        gridIndex += 1
        for (cell in cells) {
            cellFlat[cell.key] = flat.size
            cellGrid[cell.key] = gridIndex
            flat.add(cell)
            gridIndex += 1
        }
    }

    fun entryCell(entry: PaneEmojiItem, prefix: String = "e"): PanelCell = PanelCell(
        key = "$prefix:${entry.base}",
        glyph = entry.glyph(toneIndex),
        label = entry.displayName(english),
        detail = entry.group,
        bitmap = null, entry = entry, resource = null,
    )

    fun resourceCells(list: List<PaneEmojiResource>): List<PanelCell> = list.map {
        PanelCell(
            key = "res:${it.source}:${it.shortcode}",
            glyph = it.code,
            label = it.code,
            detail = it.source,
            bitmap = it.bitmap, entry = null, resource = it,
        )
    }

    if (searching) {
        val lower = term.lowercase()
        val words = lower.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val rankMap = HashMap<String, Int>(basePool.size)
        for ((i, e) in basePool.withIndex()) rankMap[e.base] = i
        val scored = ArrayList<Pair<Int, PaneEmojiItem>>()
        for (entry in basePool) {
            val score = paneMatchesItem(entry, words, lower, extraLower(entry.base))
            if (score >= 0) scored.add(score to entry)
        }
        scored.sortWith(compareBy<Pair<Int, PaneEmojiItem>> { it.first }.thenBy { rankMap[it.second.base] ?: 0 })
        val matchedEntries = scored.map { it.second }
        val matchedResources = resources.filter {
            it.shortcode.contains(term, true) || it.source.contains(term, true)
        }
        if (matchedEntries.isNotEmpty()) {
            appendSection("results", resultsLabel, null, matchedEntries.map { entryCell(it) }, false)
        }
        if (matchedResources.isNotEmpty()) {
            appendSection("results-custom", customLabel, null, resourceCells(matchedResources), false)
        }
        appendBrowseTabPlaceholders(
            tabs, basePool, snapshotRecent, resources, toneIndex, english,
            showRecent, recentLabel, popularLabel, customLabel,
        )
    } else {
        val recentCells = if (showRecent && snapshotRecent.isNotEmpty()) {
            snapshotRecent.take(24).map { glyph ->
                val entry = PaneEmojiIndex.entryFor(glyph)
                PanelCell(
                    key = "recent:$glyph", glyph = glyph,
                    label = entry?.displayName(english) ?: glyph,
                    detail = recentLabel, bitmap = null, entry = entry, resource = null,
                )
            }
        } else emptyList()
        if (recentCells.isNotEmpty()) {
            appendSection("recent", recentLabel, "🕘", recentCells, true)
        } else {
            val popular = PopularEmojiBases.mapNotNull { b -> PaneEmojiIndex.entryFor(b) }.map { entryCell(it, "pop") }
            if (popular.isNotEmpty()) appendSection("popular", popularLabel, null, popular, true)
        }
        for (gi in PaneEmojiIndex.groups.indices) {
            val group = PaneEmojiIndex.groups[gi]
            val cells = basePool.filter { it.group == group }.map { entryCell(it) }
            if (cells.isNotEmpty()) {
                appendSection(
                    "group:$gi", if (english) EmojiGroupsEn.getOrElse(gi) { group } else group,
                    EmojiGroupIcons[gi], cells, true,
                )
            }
        }
        if (resources.isNotEmpty()) {
            appendSection("custom", customLabel, null, resourceCells(resources), true)
        }
    }
    return PanelLayoutModel(sections, flat, cellFlat, cellGrid, tabs)
}

private fun appendBrowseTabPlaceholders(
    tabs: MutableList<PanelSection>,
    basePool: List<PaneEmojiItem>,
    snapshotRecent: List<String>,
    resources: List<PaneEmojiResource>,
    toneIndex: Int,
    english: Boolean,
    showRecent: Boolean,
    recentLabel: String,
    popularLabel: String,
    customLabel: String,
) {
    if (showRecent && snapshotRecent.isNotEmpty()) {
        tabs.add(PanelSection("recent", recentLabel, "🕘", 0, emptyList()))
    } else {
        tabs.add(PanelSection("popular", popularLabel, null, 0, emptyList()))
    }
    for (gi in PaneEmojiIndex.groups.indices) {
        tabs.add(
            PanelSection(
                "group:$gi", if (english) EmojiGroupsEn[gi] else PaneEmojiIndex.groups[gi],
                EmojiGroupIcons[gi], 0, emptyList(),
            )
        )
    }
    if (resources.isNotEmpty()) tabs.add(PanelSection("custom", customLabel, null, 0, emptyList()))
}

@Composable
private fun EmojiCellContent(
    cell: PanelCell,
    highlighted: Boolean,
    chosen: Boolean,
    enabled: Boolean,
    emojiFont: FontFamily?,
    onClick: () -> Unit,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics {
                contentDescription = cell.spokenLabel
                this.selected = chosen
            }
            .controlFrame(source, enabled, highlighted)
            .then(if (chosen && !highlighted) Modifier.border(1.dp, colors.accent.copy(alpha = 0.65f), shape) else Modifier)
            .selectable(highlighted, source, null, enabled, Role.Button, onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (cell.bitmap != null) {
            Image(cell.bitmap, null, Modifier.size(26.dp))
        } else {
            BasicText(
                text = cell.glyph,
                style = LocalTextStyle.current.copy(
                    color = colors.ink, fontSize = 22.sp, lineHeight = 24.sp,
                    fontFamily = emojiFont, textAlign = TextAlign.Center,
                ),
                maxLines = 1, softWrap = false,
            )
        }
    }
}

@Composable
private fun SearchBar(
    state: TextFieldState,
    placeholder: String,
    clearLabel: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(metrics.radius)
    Row(
        modifier
            .height(38.dp)
            .background(colors.surface, shape)
            .border(1.dp, if (focused) colors.accent else colors.line, shape)
            .padding(start = 10.dp, end = if (state.text.isNotEmpty()) 2.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaneIcon(PaneIcons.Search, size = 16.dp, tint = colors.muted)
        Spacer(Modifier.width(7.dp))
        Box(Modifier.weight(1f)) {
            BasicTextField(
                state = state,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .semantics { contentDescription = placeholder },
                interactionSource = source,
                enabled = enabled,
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(colors.accent),
                textStyle = LocalTextStyle.current.copy(color = colors.ink, fontSize = metrics.body),
                decorator = { input -> FieldContents(state.text.isEmpty(), placeholder, input) },
            )
        }
        if (state.text.isNotEmpty()) {
            val clearSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(28.dp)
                    .semantics { contentDescription = clearLabel }
                    .controlFrame(clearSource, enabled)
                    .clickable(clearSource, indication = null, enabled = enabled, role = Role.Button) {
                        state.edit { replace(0, length, "") }
                        // The clear button removes itself once the query is empty.
                        focusRequester?.requestFocus()
                    },
                contentAlignment = Alignment.Center,
            ) {
                PaneIcon(PaneIcons.Close, size = 14.dp, tint = colors.muted)
            }
        }
    }
}

@Composable
private fun ToneDotsRow(
    toneIndex: Int,
    toneLabels: List<String>,
    enabled: Boolean = true,
    onSelectTone: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (t in 0..5) {
            val active = toneIndex == t
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(22.dp)
                    .semantics {
                        contentDescription = toneLabels[t]
                        this.selected = active
                    }
                    .selectable(active, source, null, enabled, Role.RadioButton) { onSelectTone(t) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (active) 15.dp else 12.dp)
                        .clip(CircleShape)
                        .background(ToneColors[t])
                        .then(
                            when {
                                active -> Modifier.border(2.dp, LocalPaneColors.current.accent, CircleShape)
                                else -> Modifier.border(1.dp, LocalPaneColors.current.line, CircleShape)
                            }
                        ),
                )
            }
        }
    }
}

/**
 * Full offline emoji index with deduplicated base items, skin-tone substitution, grouped square grid,
 * bottom category bar, cursor preview bar and keyboard navigation.
 *
 * [state] owns the selected skin tone and recent glyphs. Recent entries shown at open are snapshotted
 * for that session so selecting never reorders items under the pointer. Selecting an item does not
 * close a surrounding popup; use [PaneEmojiPickerPopup] for a popover and [dismissOnSelect] to opt in.
 */
@Composable
fun PaneEmojiPicker(
    state: PaneEmojiState,
    selected: String?,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索表情",
    emptyText: String = "无匹配表情",
    resources: List<PaneEmojiResource> = emptyList(),
    onCustomSelect: ((PaneEmojiResource) -> Unit)? = null,
    layout: PaneEmojiLayout = PaneEmojiLayout.Panel,
    english: Boolean = false,
    columns: Int = 8,
    height: Dp = 392.dp,
    sphereSize: Dp = 228.dp,
    showRecent: Boolean = true,
    includeFamilySequences: Boolean = false,
    autoFocusSearch: Boolean = true,
    emojiFontFamily: FontFamily? = null,
    recent: List<String>? = null,
    recentLabel: String = "最近使用",
    popularLabel: String = "常用",
    customLabel: String = "自定义",
    resultsLabel: String = "搜索结果",
    clearLabel: String = "清除搜索",
    toneLabels: List<String> = if (english) DefaultPaneToneLabelsEn else DefaultPaneToneLabelsZh,
    onRequestClose: (() -> Unit)? = null,
    onSelect: (String) -> Unit,
) {
    require(resources.isEmpty() || onCustomSelect != null) { "Missing custom emoji callback" }
    require(resources.map { it.key }.toSet().size == resources.size) { "Duplicate emoji source and shortcode" }
    require(columns >= 1) { "columns must be >= 1" }
    require(toneLabels.size == 6) { "toneLabels must have six entries" }

    val basePool = remember(includeFamilySequences) {
        PaneEmojiIndex.baseItems.filter {
            includeFamilySequences || it.base !in PaneEmojiIndex.familySilhouetteBases
        }
    }
    val snapshotRecent = remember(state, recent) { (recent ?: state.recent).distinct() }
    val search = remember { TextFieldState() }
    val emojiFont = rememberEmojiFontFamily(emojiFontFamily)

    if (layout == PaneEmojiLayout.Sphere) {
        Box(modifier) {
            PaneEmojiSphereContent(
                state = state, selected = selected, search = search, basePool = basePool,
                snapshotRecent = snapshotRecent, resources = resources, onCustomSelect = onCustomSelect,
                placeholder = placeholder, emptyText = emptyText, clearLabel = clearLabel,
                english = english, sphereSize = sphereSize, showRecent = showRecent,
                recentLabel = recentLabel, customLabel = customLabel, popularLabel = popularLabel,
                toneLabels = toneLabels, autoFocusSearch = autoFocusSearch,
                emojiFont = emojiFont, modifier = Modifier.fillMaxWidth(), onRequestClose = onRequestClose,
                onSelect = onSelect,
            )
        }
        return
    }

    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val searchFocus = remember { FocusRequester() }
    val term = search.text.toString().trim()
    val searching = term.isNotEmpty()
    val toneIndex = state.toneIndex
    val reduced = paneReduceMotion()
    var activeKey by remember { mutableStateOf<Any?>(null) }
    var pendingTabKey by remember { mutableStateOf<String?>(null) }
    var clickedTabKey by remember { mutableStateOf<String?>(null) }

    val model = remember(
        term, basePool, snapshotRecent, resources, toneIndex, english,
        showRecent, recentLabel, popularLabel, customLabel, resultsLabel,
    ) {
        buildPanelModel(
            term, basePool, snapshotRecent, resources, toneIndex, english,
            showRecent, recentLabel, popularLabel, customLabel, resultsLabel,
        ) { PaneEmojiIndex.extraTermsLowerFor(it) }
    }

    val currentActive: PanelCell? = model.flatCells.firstOrNull { it.key == activeKey } ?: model.flatCells.firstOrNull()
    SideEffect {
        if (currentActive != null && activeKey != currentActive.key) activeKey = currentActive.key
    }

    LaunchedEffect(term) {
        activeKey = model.flatCells.firstOrNull()?.key
        if (gridState.firstVisibleItemIndex != 0) gridState.scrollToItem(0)
    }

    fun chooseCell(cell: PanelCell) {
        if (search.isPaneComposing) return
        activeKey = cell.key
        // Cells are focusable and take focus on pointer down; return focus to search before delivering
        // the selection so typing keeps working and clearing the query cannot strand focus on a recycled cell.
        if (autoFocusSearch) searchFocus.requestFocus()
        if (cell.resource != null) onCustomSelect?.invoke(cell.resource)
        else {
            state.record(cell.glyph)
            onSelect(cell.glyph)
        }
    }

    fun openTab(section: PanelSection) {
        clickedTabKey = section.key
        if (searching) {
            pendingTabKey = section.key
            search.edit { replace(0, length, "") }
        } else {
            val targetIdx = section.startGridIndex
            scope.launch {
                if (reduced) gridState.scrollToItem(targetIdx) else gridState.animateScrollToItem(targetIdx)
                clickedTabKey = null
            }
        }
    }

    LaunchedEffect(term, pendingTabKey, model) {
        val key = pendingTabKey ?: return@LaunchedEffect
        if (term.isNotEmpty()) return@LaunchedEffect
        val section = model.sections.firstOrNull { it.key == key }
        if (section != null) {
            gridState.scrollToItem(section.startGridIndex)
            activeKey = section.cells.firstOrNull()?.key
        }
        pendingTabKey = null
        clickedTabKey = null
    }

    val visibleTabKey by remember(model, gridState) {
        derivedStateOf {
            val first = gridState.firstVisibleItemIndex
            var best: String? = null
            var bestStart = -1
            for (tab in model.tabSections) {
                val st = model.sections.firstOrNull { it.key == tab.key }?.startGridIndex ?: continue
                if (st <= first + 1 && st >= bestStart) {
                    bestStart = st
                    best = tab.key
                }
            }
            best
        }
    }

    LaunchedEffect(autoFocusSearch) {
        if (autoFocusSearch) {
            withFrameNanos { }
            searchFocus.requestFocus()
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .height(height)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || search.isPaneComposing) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        when {
                            search.text.isNotEmpty() -> {
                                search.edit { replace(0, length, "") }
                                true
                            }
                            onRequestClose != null -> {
                                onRequestClose()
                                true
                            }
                            else -> false
                        }
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        val target = currentActive
                        if (target != null) chooseCell(target)
                        true
                    }
                    Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight -> {
                        if (model.flatCells.isEmpty()) return@onPreviewKeyEvent false
                        val current = currentActive?.let { c -> model.cellFlatIndex[c.key] } ?: 0
                        val last = model.flatCells.lastIndex
                        val next = when (event.key) {
                            Key.DirectionDown -> (current + columns).coerceAtMost(last)
                            Key.DirectionUp -> (current - columns).coerceAtLeast(0)
                            Key.DirectionRight -> (current + 1).coerceAtMost(last)
                            else -> (current - 1).coerceAtLeast(0)
                        }
                        val targetCell = model.flatCells[next]
                        activeKey = targetCell.key
                        val targetGrid = model.cellGridIndex[targetCell.key] ?: 0
                        val firstVisible = gridState.firstVisibleItemIndex
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: firstVisible
                        if (targetGrid !in (firstVisible + 1)..(lastVisible - 1)) {
                            scope.launch {
                                if (reduced) gridState.scrollToItem(targetGrid)
                                else gridState.animateScrollToItem(targetGrid)
                            }
                        }
                        true
                    }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        SearchBar(
            state = search, placeholder = placeholder, clearLabel = clearLabel,
            focusRequester = searchFocus,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (model.flatCells.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PaneText(emptyText, color = colors.muted, size = metrics.body)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (section in model.sections) {
                        item(key = "header:${section.key}", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
                            if (!searching || model.sections.size > 1) {
                                PaneText(
                                    text = section.label,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        .semantics { heading() },
                                    color = colors.muted, size = metrics.caption,
                                )
                            } else {
                                Spacer(Modifier.height(3.dp))
                            }
                        }
                        items(section.cells.size, key = { i -> "${section.key}|${section.cells[i].key}" }) { i ->
                            val cell = section.cells[i]
                            val active = currentActive?.key == cell.key
                            val chosen = selected != null && (cell.glyph == selected || cell.entry?.glyph(toneIndex) == selected)
                            EmojiCellContent(
                                cell = cell,
                                highlighted = active,
                                chosen = chosen,
                                enabled = !search.isPaneComposing,
                                emojiFont = emojiFont,
                            ) { chooseCell(cell) }
                        }
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(10.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, colors.surface))),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        if (model.tabSections.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().height(34.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val highlightedTab = clickedTabKey ?: if (!searching) visibleTabKey else null
                for (tab in model.tabSections) {
                    val active = highlightedTab == tab.key
                    val source = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = tab.label
                                this.selected = active
                            }
                            .controlFrame(source, true, active)
                            .selectable(active, source, null, true, Role.Tab) { openTab(tab) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (tab.iconGlyph != null) {
                            BasicText(
                                text = tab.iconGlyph,
                                style = LocalTextStyle.current.copy(
                                    fontSize = 17.sp, lineHeight = 20.sp, fontFamily = emojiFont,
                                    color = colors.ink, textAlign = TextAlign.Center,
                                ),
                                maxLines = 1,
                            )
                        } else {
                            PaneIcon(
                                PaneIcons.Star, size = 16.dp,
                                tint = if (active) colors.accent else colors.muted,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (currentActive != null) {
                    if (currentActive.bitmap != null) {
                        Image(currentActive.bitmap, null, Modifier.size(26.dp))
                    } else {
                        BasicText(
                            text = currentActive.glyph,
                            style = LocalTextStyle.current.copy(
                                fontSize = 25.sp, lineHeight = 28.sp, fontFamily = emojiFont, color = colors.ink,
                            ),
                            maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = currentActive?.label ?: emptyText,
                    style = LocalTextStyle.current.copy(
                        color = if (currentActive != null) colors.ink else colors.muted,
                        fontSize = 12.5.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp,
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (currentActive?.resource != null) {
                    BasicText(
                        text = currentActive.detail,
                        style = LocalTextStyle.current.copy(color = colors.muted, fontSize = 10.sp, lineHeight = 12.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            ToneDotsRow(
                toneIndex = state.toneIndex, toneLabels = toneLabels,
                onSelectTone = { t -> state.setTone(t) },
            )
        }
    }
}

/** Legacy caller-supplied list overload. Kept source-compatible with square cells and preview bar. */
@Composable
fun PaneEmojiPicker(
    items: List<PaneEmoji>,
    selected: String?,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索表情",
    allLabel: String = "全部",
    emptyText: String = "无匹配表情",
    onSelect: (String) -> Unit,
) {
    require(items.map { it.glyph }.toSet().size == items.size)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val emojiFont = rememberEmojiFontFamily(null)
    val groups = remember(items) { items.map { it.group }.filter { it.isNotBlank() }.distinct() }
    var filter by remember(groups) { mutableIntStateOf(0) }
    val search = remember { TextFieldState() }
    val term = search.text.toString().trim()
    val options = items.filter {
        (filter == 0 || it.group == groups.getOrNull(filter - 1)) &&
            (it.glyph.contains(term) || it.name.contains(term, ignoreCase = true))
    }
    var activeGlyph by remember { mutableStateOf<String?>(null) }
    val activeItem = options.firstOrNull { it.glyph == activeGlyph } ?: options.firstOrNull()
    SideEffect { if (activeItem != null && activeGlyph != activeItem.glyph) activeGlyph = activeItem.glyph }

    Column(
        modifier.fillMaxWidth().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || search.isPaneComposing || options.isEmpty()) false
            else when (event.key) {
                Key.Enter, Key.NumPadEnter -> {
                    activeItem?.let { onSelect(it.glyph) }
                    true
                }
                Key.DirectionDown, Key.DirectionUp, Key.DirectionRight, Key.DirectionLeft -> {
                    val idx = options.indexOfFirst { it.glyph == activeItem?.glyph }.coerceAtLeast(0)
                    val next = when (event.key) {
                        Key.DirectionDown -> (idx + 8).coerceAtMost(options.lastIndex)
                        Key.DirectionUp -> (idx - 8).coerceAtLeast(0)
                        Key.DirectionRight -> (idx + 1).coerceAtMost(options.lastIndex)
                        else -> (idx - 1).coerceAtLeast(0)
                    }
                    activeGlyph = options[next].glyph
                    true
                }
                else -> false
            }
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchBar(search, placeholder, clearLabel = "清除搜索", modifier = Modifier.fillMaxWidth())
        if (groups.isNotEmpty()) PaneTabs(listOf(allLabel) + groups, filter) { filter = it }
        if (options.isEmpty()) {
            PaneText(emptyText, color = colors.muted)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(40.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(options, key = { it.glyph }) { item ->
                    val active = item.glyph == activeItem?.glyph
                    val source = remember { MutableInteractionSource() }
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f)
                            .semantics {
                                contentDescription = item.name
                                this.selected = item.glyph == selected
                            }
                            .controlFrame(source, true, active)
                            .selectable(active, source, null, true, Role.Button) {
                                activeGlyph = item.glyph
                                if (!search.isPaneComposing) onSelect(item.glyph)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = item.glyph,
                            style = LocalTextStyle.current.copy(fontSize = 22.sp, fontFamily = emojiFont),
                            maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText(activeItem?.name ?: "", Modifier.weight(1f), size = metrics.caption, maxLines = 1)
            activeItem?.let {
                BasicText(it.glyph, style = LocalTextStyle.current.copy(fontSize = 20.sp, fontFamily = emojiFont))
            }
        }
    }
}

/* ------------------------------------------------------------------------ */
/* Sphere                                                                   */
/* ------------------------------------------------------------------------ */

private const val SphereRows = 9
private val SphereStep = (17.5 * kotlin.math.PI / 180.0).toFloat()
private const val SphereReach = 5
private const val SphereSlots = SphereReach * 2 + 1
private val SphereRowOrder = intArrayOf(4, 3, 5, 2, 6, 1, 7, 0, 8)
private val SphereRank = IntArray(SphereRows).also { ranks ->
    for (r in SphereRowOrder.indices) ranks[SphereRowOrder[r]] = r
}

internal fun sphereColumnsFor(count: Int): Int = maxOf(1, ceil(count / SphereRows.toDouble()).toInt())
private fun wrapMod(value: Int, mod: Int): Int = ((value % mod) + mod) % mod

private fun sphereIndexAt(column: Int, row: Int, count: Int): Int {
    val idx = wrapMod(column, sphereColumnsFor(count)) * SphereRows + SphereRank[row]
    return if (idx < count) idx else -1
}

private fun sphereCellOf(index: Int): Pair<Int, Int> = (index / SphereRows) to SphereRowOrder[index % SphereRows]

private fun nearestSphereColumn(column: Int, columns: Int, turned: Float): Int {
    val laps = round((turned - column) / columns).toInt()
    return column + laps * columns
}

private class SpherePlace(val x: Float, val y: Float, val z: Float)

private fun spherePlaceOf(column: Int, row: Int, turned: Float, tip: Float): SpherePlace {
    val lon = (column - turned) * SphereStep
    val lat = (row - (SphereRows - 1) / 2f) * SphereStep
    val x = cos(lat) * sin(lon)
    val y = sin(lat)
    val z = cos(lat) * cos(lon)
    return SpherePlace(x, y * cos(tip) - z * sin(tip), y * sin(tip) + z * cos(tip))
}

private fun followSpring(value: Float, velocity: Float, goal: Float, stiffness: Float, seconds: Float): Pair<Float, Float> {
    val damping = 2f * sqrt(stiffness)
    val steps = maxOf(1, ceil(seconds / 0.008f).toInt())
    val dt = seconds / steps
    var v = velocity
    var x = value
    repeat(steps) {
        v += (stiffness * (goal - x) - damping * v) * dt
        x += v * dt
    }
    return x to v
}

@Stable
private class SphereMotion(initialTurned: Float) {
    var turned by mutableFloatStateOf(initialTurned)
    var spin by mutableFloatStateOf(0f)
    var tip by mutableFloatStateOf(0f)
    var goal: Float? = initialTurned
    var tipSpeed = 0f
    var tipGoal: Float? = 0f
    var dragging = false
    var lens by mutableFloatStateOf(0f)
    var pointerX by mutableFloatStateOf(0f)
    var pointerY by mutableFloatStateOf(0f)
    var pointerInside by mutableStateOf(false)

    /** Advances inertial/spring physics; returns true while still moving. */
    fun step(seconds: Float, still: Boolean): Boolean {
        val lensTarget = if (pointerInside) 1f else 0f
        if (dragging) {
            lens = if (still) lensTarget else lens + (lensTarget - lens) * minOf(1f, seconds * 12f)
            return !still
        }
        var active = false
        val g = goal
        if (g != null) {
            if (still) {
                turned = g
                spin = 0f
                goal = null
            } else {
                val next = followSpring(turned, spin, g, 70f, seconds)
                turned = next.first
                spin = next.second
                if (abs(g - turned) < 0.001f && abs(spin) < 0.01f) {
                    turned = g
                    spin = 0f
                    goal = null
                } else active = true
            }
        } else if (abs(spin) > 0.005f) {
            if (still) {
                spin = 0f
            } else {
                turned += spin * seconds
                spin *= exp(-2.4f * seconds)
                active = true
            }
        } else {
            spin = 0f
        }
        val tg = tipGoal
        if (tg != null) {
            if (still) {
                tip = tg
                tipSpeed = 0f
                tipGoal = null
            } else {
                val next = followSpring(tip, tipSpeed, tg, 70f, seconds)
                tip = next.first
                tipSpeed = next.second
                if (abs(tg - tip) < 0.001f && abs(tipSpeed) < 0.01f) {
                    tip = tg
                    tipSpeed = 0f
                    tipGoal = null
                } else active = true
            }
        }
        if (still) {
            lens = lensTarget
        } else {
            lens += (lensTarget - lens) * minOf(1f, seconds * 12f)
            if (abs(lensTarget - lens) > 0.01f) active = true
        }
        return active
    }

    fun turnTo(index: Int, count: Int, still: Boolean, tipScale: Float = 0.86f) {
        if (count <= 0 || index !in 0 until count) return
        val columns = sphereColumnsFor(count)
        val (col, row) = sphereCellOf(index)
        val g = nearestSphereColumn(col, columns, turned).toFloat()
        val tg = ((row - (SphereRows - 1) / 2f) * SphereStep * tipScale).coerceIn(-1.05f, 1.05f)
        spin = 0f
        goal = g
        tipGoal = tg
        if (still) {
            turned = g
            tip = tg
            goal = null
            tipGoal = null
        }
    }
}

private class SphereCategory(val key: String, val label: String, val icon: String?, val startIndex: Int)

/**
 * Standalone sphere form of the picker. Drag, wheel or arrow keys turn it; searching dims non-matches
 * (and ignores clicks on them), turns to the first match, and Up/Down steps between matches.
 */
@Composable
fun PaneEmojiSphere(
    state: PaneEmojiState,
    selected: String?,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索表情",
    emptyText: String = "无匹配表情",
    clearLabel: String = "清除搜索",
    english: Boolean = false,
    sphereSize: Dp = 228.dp,
    showRecent: Boolean = true,
    includeFamilySequences: Boolean = false,
    autoFocusSearch: Boolean = true,
    emojiFontFamily: FontFamily? = null,
    recent: List<String>? = null,
    recentLabel: String = "最近使用",
    popularLabel: String = "常用",
    customLabel: String = "自定义",
    toneLabels: List<String> = if (english) DefaultPaneToneLabelsEn else DefaultPaneToneLabelsZh,
    onRequestClose: (() -> Unit)? = null,
    onSelect: (String) -> Unit,
) {
    val basePool = remember(includeFamilySequences) {
        PaneEmojiIndex.baseItems.filter {
            includeFamilySequences || it.base !in PaneEmojiIndex.familySilhouetteBases
        }
    }
    PaneEmojiSphereContent(
        state = state, selected = selected, search = remember { TextFieldState() }, basePool = basePool,
        snapshotRecent = remember(state, recent) { (recent ?: state.recent).distinct() },
        resources = emptyList(), onCustomSelect = null,
        placeholder = placeholder, emptyText = emptyText, clearLabel = clearLabel,
        english = english, sphereSize = sphereSize, showRecent = showRecent,
        recentLabel = recentLabel, customLabel = customLabel, popularLabel = popularLabel,
        toneLabels = toneLabels, autoFocusSearch = autoFocusSearch,
        emojiFont = rememberEmojiFontFamily(emojiFontFamily), modifier = modifier,
        onRequestClose = onRequestClose, onSelect = onSelect,
    )
}

@Composable
private fun PaneEmojiSphereContent(
    state: PaneEmojiState,
    selected: String?,
    search: TextFieldState,
    basePool: List<PaneEmojiItem>,
    snapshotRecent: List<String>,
    resources: List<PaneEmojiResource>,
    onCustomSelect: ((PaneEmojiResource) -> Unit)?,
    placeholder: String,
    emptyText: String,
    clearLabel: String,
    english: Boolean,
    sphereSize: Dp,
    showRecent: Boolean,
    recentLabel: String,
    customLabel: String,
    popularLabel: String,
    toneLabels: List<String>,
    autoFocusSearch: Boolean,
    emojiFont: FontFamily?,
    modifier: Modifier,
    onRequestClose: (() -> Unit)?,
    onSelect: (String) -> Unit,
) {
    val colors = LocalPaneColors.current
    val reduced = paneReduceMotion()
    val density = LocalDensity.current
    val toneIndex = state.toneIndex
    val term = search.text.toString().trim()
    val searching = term.isNotEmpty()

    val data = remember(basePool, snapshotRecent, resources, toneIndex, english, showRecent, recentLabel, customLabel, popularLabel) {
        val cells = ArrayList<PanelCell>()
        val cats = ArrayList<SphereCategory>()
        if (showRecent && snapshotRecent.isNotEmpty()) {
            val start = cells.size
            for (glyph in snapshotRecent.take(24)) {
                val entry = PaneEmojiIndex.entryFor(glyph)
                cells.add(
                    PanelCell("recent:$glyph", glyph, entry?.displayName(english) ?: glyph, recentLabel, null, entry, null)
                )
            }
            cats.add(SphereCategory("recent", recentLabel, "🕘", start))
        } else {
            val start = cells.size
            for (b in PopularEmojiBases) {
                PaneEmojiIndex.entryFor(b)?.let { entry ->
                    cells.add(PanelCell("pop:${entry.base}", entry.glyph(toneIndex), entry.displayName(english), popularLabel, null, entry, null))
                }
            }
            if (cells.size > start) cats.add(SphereCategory("popular", popularLabel, null, start))
        }
        for (gi in PaneEmojiIndex.groups.indices) {
            val group = PaneEmojiIndex.groups[gi]
            val label = if (english) EmojiGroupsEn[gi] else group
            val start = cells.size
            for (entry in basePool) {
                if (entry.group == group) {
                    cells.add(PanelCell("e:${entry.base}", entry.glyph(toneIndex), entry.displayName(english), label, null, entry, null))
                }
            }
            if (cells.size > start) cats.add(SphereCategory("group:$gi", label, EmojiGroupIcons[gi], start))
        }
        if (resources.isNotEmpty()) {
            val start = cells.size
            for (res in resources) {
                cells.add(PanelCell("res:${res.source}:${res.shortcode}", res.code, res.code, res.source, res.bitmap, null, res))
            }
            cats.add(SphereCategory("custom", customLabel, null, start))
        }
        Pair(cells, cats)
    }
    val cells = data.first
    val categories = data.second
    val count = cells.size

    val matches = remember(term, cells) {
        if (term.isEmpty()) emptyList()
        else {
            val lower = term.lowercase()
            val words = lower.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val scored = ArrayList<Pair<Int, Int>>()
            for ((i, cell) in cells.withIndex()) {
                val entry = cell.entry
                val score = if (entry != null) {
                    paneMatchesItem(entry, words, lower, PaneEmojiIndex.extraTermsLowerFor(entry.base))
                } else {
                    val label = cell.label.lowercase()
                    if (words.all { w -> w in label || w in cell.glyph.lowercase() }) 6 else -1
                }
                if (score >= 0) scored.add(score to i)
            }
            scored.sortWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
            scored.map { it.second }
        }
    }
    val matchedSet = remember(matches) { matches.toSet() }

    val opensOn = (categories.firstOrNull()?.startIndex ?: 0) + 1
    val motion = remember { SphereMotion(initialTurned = (opensOn - 4).coerceAtLeast(0).toFloat()).also { it.goal = opensOn.toFloat() } }
    var activeIndex by remember { mutableIntStateOf(if (count > 0) (opensOn % count) else 0) }
    var matchCursor by remember { mutableIntStateOf(0) }
    val currentMatchList by rememberUpdatedState(matches)
    val activeCell: PanelCell? = cells.getOrNull(activeIndex)

    LaunchedEffect(term, count) {
        matchCursor = 0
        if (term.isEmpty()) {
            if (reduced) motion.tip = 0f else motion.tipGoal = 0f
        } else {
            val first = currentMatchList.firstOrNull()
            if (first != null) {
                activeIndex = first
                motion.turnTo(first, count, reduced)
            }
        }
    }

    LaunchedEffect(searching, count, reduced) {
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val seconds = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            val busy = motion.step(seconds, reduced)
            // Direct manipulation (drag/wheel/inertia) has goal == null: keep the highlight,
            // caption and Enter target on whichever entry now faces the reader. Programmatic
            // turnTo keeps goal non-null until settled, and search keeps its match cursor.
            if (!searching && motion.goal == null && count > 0) {
                val baseCol = round(motion.turned).toInt()
                val curTip = motion.tip
                var bestIdx = -1
                var bestScore = Float.MAX_VALUE
                for (off in -2..2) {
                    val col = baseCol + off
                    for (row in 0 until SphereRows) {
                        val p = spherePlaceOf(col, row, motion.turned, curTip)
                        if (p.z < 0.5f) continue
                        val score = p.x * p.x + p.y * p.y
                        val idx = sphereIndexAt(col, row, count)
                        if (idx >= 0 && score < bestScore) {
                            bestScore = score
                            bestIdx = idx
                        }
                    }
                }
                if (bestIdx >= 0 && bestIdx != activeIndex) activeIndex = bestIdx
            }
            if (!busy) {
                delay(50)
                last = 0L
            }
        }
    }

    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(autoFocusSearch) {
        if (autoFocusSearch) {
            withFrameNanos { }
            searchFocus.requestFocus()
        }
    }

    fun pickCell(index: Int) {
        val cell = cells.getOrNull(index) ?: return
        if (search.isPaneComposing) return
        if (searching && index !in matchedSet) return
        activeIndex = index
        if (cell.resource != null) onCustomSelect?.invoke(cell.resource)
        else {
            state.record(cell.glyph)
            onSelect(cell.glyph)
        }
    }

    fun stepMatches(by: Int) {
        val list = currentMatchList
        if (list.isEmpty()) return
        val next = wrapMod(matchCursor + by, list.size)
        matchCursor = next
        val target = list[next]
        activeIndex = target
        motion.turnTo(target, count, reduced)
    }

    val activeCategoryKey by remember(categories, count) {
        derivedStateOf {
            val facing = wrapMod(round(motion.turned).toInt(), sphereColumnsFor(maxOf(count, 1))) * SphereRows
            var current = categories.firstOrNull()?.key
            for (c in categories) if (c.startIndex <= facing + SphereRows - 1) current = c.key
            current
        }
    }
    val radiusDp = sphereSize / 2
    val orbitDp = 44.dp
    val boxDp = sphereSize + orbitDp * 2
    val glyphSp = (radiusDp.value * 0.25f).sp
    val glyphPx = with(density) { glyphSp.toPx() }
    val boxPx = with(density) { boxDp.toPx() }
    val radiusPx = with(density) { radiusDp.toPx() }
    val orbitPx = with(density) { orbitDp.toPx() }

    // Precomputed layout of visible sphere slots for both drawing and hit-testing.
    class VisibleSlot(val index: Int, val px: Float, val py: Float, val z: Float, val scale: Float, val alpha: Float)

    fun computeVisibleSlots(): List<VisibleSlot> {
        if (count == 0) return emptyList()
        val turned = motion.turned
        val tip = motion.tip
        val base = round(turned).toInt()
        val lens = motion.lens
        val pointerX = motion.pointerX
        val pointerY = motion.pointerY
        val out = ArrayList<VisibleSlot>(SphereSlots * SphereRows)
        for (off in -SphereReach..SphereReach) {
            val column = base + off
            for (row in 0 until SphereRows) {
                val index = sphereIndexAt(column, row, count)
                if (index < 0) continue
                val p = spherePlaceOf(column, row, turned, tip)
                if (p.z < 0.1f) continue
                val px = p.x * radiusPx
                val py = p.y * radiusPx
                var scale = (0.44f + 0.66f * p.z)
                if (lens > 0.01f) {
                    val away = hypot(px - pointerX, py - pointerY)
                    scale += 0.3f * exp(-((away / (radiusPx * 0.3f)).pow(2))).toFloat() * lens
                }
                val edge = minOf(1f, (p.z - 0.1f) / 0.4f)
                val foot = if (searching && index in matchedSet) 1f
                    else 1f - 0.45f * minOf(1f, maxOf(0f, (p.y - 0.42f) / 0.55f)).pow(1.4f)
                val dim = if (searching && index !in matchedSet) 0.12f else 1f
                out.add(VisibleSlot(index, radiusPx + px, radiusPx + py, p.z, scale, edge * foot * dim))
            }
        }
        out.sortBy { it.z }
        return out
    }

    val measurer = rememberTextMeasurer()
    val textCache = remember { HashMap<String, TextLayoutResult>() }

    Column(
        modifier.fillMaxWidth().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || search.isPaneComposing) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Escape -> when {
                    search.text.isNotEmpty() -> { search.edit { replace(0, length, "") }; true }
                    onRequestClose != null -> { onRequestClose(); true }
                    else -> false
                }
                Key.Enter, Key.NumPadEnter -> {
                    if (!searching || matches.isNotEmpty()) {
                        val target = if (searching) (activeIndex.takeIf { it in matchedSet } ?: matches.firstOrNull()) else activeIndex
                        if (target != null) pickCell(target)
                    }
                    true
                }
                Key.DirectionUp, Key.DirectionDown -> {
                    if (searching) {
                        stepMatches(if (event.key == Key.DirectionDown) 1 else -1)
                        true
                    } else {
                        if (count == 0) return@onPreviewKeyEvent false
                        val (col, row) = sphereCellOf(activeIndex.coerceIn(0, count - 1))
                        val nextRow = if (event.key == Key.DirectionDown) row + 1 else row - 1
                        if (nextRow !in 0 until SphereRows) true
                        else {
                            val next = sphereIndexAt(col, nextRow, count)
                            if (next < 0) true
                            else {
                                activeIndex = next
                                motion.turnTo(next, count, reduced)
                                true
                            }
                        }
                    }
                }
                Key.DirectionLeft, Key.DirectionRight -> {
                    if (searching || count == 0) false
                    else {
                        val (col, row) = sphereCellOf(activeIndex.coerceIn(0, count - 1))
                        val nextCol = if (event.key == Key.DirectionRight) col + 1 else col - 1
                        val next = sphereIndexAt(nextCol, row, count)
                        if (next < 0) true
                        else {
                            activeIndex = next
                            motion.turnTo(next, count, reduced)
                            true
                        }
                    }
                }
                else -> false
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Horizontal search bar keeps IME candidate window coordinates exact (no rotated text field).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SearchBar(
                state = search, placeholder = placeholder, clearLabel = clearLabel,
                focusRequester = searchFocus, modifier = Modifier.weight(1f),
            )
            if (searching) {
                Spacer(Modifier.width(8.dp))
                val tally = if (matches.isEmpty()) emptyText else "${matchCursor + 1} / ${matches.size}"
                PaneText(tally, color = if (matches.isEmpty()) colors.danger else colors.muted, size = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))

        Box(
            Modifier
                .size(boxDp)
                .semantics { contentDescription = if (english) "Emoji sphere" else "表情球面" },
            contentAlignment = Alignment.TopStart,
        ) {
            // Ball canvas + gesture surface (kept below orbit buttons in z-order).
            Box(
                Modifier
                    .offset(orbitDp, orbitDp)
                    .size(sphereSize)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .pointerInput(count, radiusPx, searching, matchedSet, cells, reduced) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitPointerEventScope {
                            var dragId: PointerId? = null
                            var dragging = false
                            var moved = false
                            var startX = 0f
                            var startY = 0f
                            var startTurned = 0f
                            var startTip = 0f
                            var lastMoveTime = 0L
                            var speed = 0f

                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        val change = event.changes.firstOrNull() ?: continue
                                        if (dragId == null) {
                                            dragId = change.id
                                            dragging = true
                                            moved = false
                                            motion.dragging = true
                                            motion.pointerInside = true
                                            motion.pointerX = change.position.x - radiusPx
                                            motion.pointerY = change.position.y - radiusPx
                                            startX = change.position.x
                                            startY = change.position.y
                                            startTurned = motion.turned
                                            startTip = motion.tip
                                            lastMoveTime = change.uptimeMillis
                                            speed = 0f
                                        }
                                    }
                                    PointerEventType.Move -> {
                                        val change = event.changes.firstOrNull { it.id == dragId || dragId == null } ?: continue
                                        if (dragging && change.id == dragId) {
                                            val dx = change.position.x - startX
                                            val dy = change.position.y - startY
                                            val threshold = touchSlop.coerceAtLeast(with(density) { 4.dp.toPx() })
                                            if (!moved && hypot(dx, dy) >= threshold) {
                                                moved = true
                                                motion.goal = null
                                                motion.tipGoal = null
                                            }
                                            if (moved) {
                                                val before = motion.turned
                                                motion.turned = startTurned - dx / (radiusPx * SphereStep)
                                                motion.tip = (startTip - dy / radiusPx).coerceIn(-0.75f, 0.75f)
                                                motion.pointerX = change.position.x - radiusPx
                                                motion.pointerY = change.position.y - radiusPx
                                                val nowMs = change.uptimeMillis
                                                val seconds = ((nowMs - lastMoveTime) / 1000f).coerceAtLeast(0.004f)
                                                lastMoveTime = nowMs
                                                speed = speed * 0.6f + ((motion.turned - before) / seconds) * 0.4f
                                                change.consume()
                                            }
                                        } else {
                                            val anyPressed = event.changes.any { it.pressed }
                                            if (!anyPressed) {
                                                val pos = event.changes.firstOrNull()?.position
                                                if (pos != null) {
                                                    motion.pointerX = pos.x - radiusPx
                                                    motion.pointerY = pos.y - radiusPx
                                                    motion.pointerInside = true
                                                }
                                            }
                                        }
                                    }
                                    PointerEventType.Release -> {
                                        if (dragging) {
                                            dragging = false
                                            motion.dragging = false
                                            val dtIdle = (event.changes.firstOrNull()?.uptimeMillis ?: lastMoveTime) - lastMoveTime
                                            if (moved) {
                                                motion.spin = if (reduced || dtIdle > 80) 0f else speed.coerceIn(-16f, 16f)
                                                motion.tipSpeed = 0f
                                            } else {
                                                motion.spin = 0f
                                                val pos = event.changes.firstOrNull { it.id == dragId }
                                                    ?.position ?: Offset(radiusPx, radiusPx)
                                                val px = pos.x - radiusPx
                                                val py = pos.y - radiusPx
                                                val slots = computeVisibleSlots()
                                                var best = -1
                                                var bestDist = 26.dp.toPx().let { d -> d * d }
                                                for (s in slots) {
                                                    if (s.z < 0.3f || (searching && s.index !in matchedSet)) continue
                                                    val d = (s.px - radiusPx - px).let { dx -> dx * dx } + (s.py - radiusPx - py).let { dy -> dy * dy }
                                                    if (d < bestDist) {
                                                        bestDist = d
                                                        best = s.index
                                                    }
                                                }
                                                if (best >= 0) {
                                                    motion.pointerX = px
                                                    motion.pointerY = py
                                                    pickCell(best)
                                                    if (autoFocusSearch) searchFocus.requestFocus()
                                                }
                                            }
                                            dragId = null
                                        }
                                    }
                                    PointerEventType.Scroll -> {
                                        val change = event.changes.firstOrNull()
                                        if (change != null) {
                                            val dy = change.scrollDelta.y
                                            val dx = change.scrollDelta.x
                                            val by = if (abs(dx) > abs(dy)) dx else dy
                                            if (by != 0f) {
                                                motion.goal = null
                                                motion.tipGoal = null
                                                motion.turned += by * 0.011f
                                                motion.spin = if (reduced) 0f else (by * 0.12f).coerceIn(-14f, 14f)
                                                change.consume()
                                            }
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        if (!dragging) motion.pointerInside = false
                                    }
                                    else -> {}
                                }
                            }
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // Subtle inner atmosphere circle for depth.
                    drawCircle(colors.muted.copy(alpha = 0.05f), radius = size.minDimension * 0.47f, center = center)
                    val slots = computeVisibleSlots()
                    for (s in slots) {
                        val cell = cells[s.index]
                        val bitmap = cell.bitmap
                        if (bitmap != null) {
                            val side = (glyphPx * 1.3f * s.scale).roundToInt().coerceAtLeast(1)
                            drawImage(
                                bitmap,
                                IntOffset.Zero,
                                IntSize(bitmap.width, bitmap.height),
                                IntOffset((s.px - side / 2f).roundToInt(), (s.py - side / 2f).roundToInt()),
                                IntSize(side, side),
                                alpha = s.alpha,
                            )
                            continue
                        }
                        val layout = textCache.getOrPut(cell.glyph) {
                            measurer.measure(
                                text = cell.glyph,
                                style = TextStyle(
                                    fontSize = glyphSp, fontFamily = emojiFont,
                                    color = colors.ink, textAlign = TextAlign.Center,
                                ),
                                softWrap = false, maxLines = 1,
                            )
                        }
                        val scale = s.scale
                        withTransform({
                            translate(s.px, s.py)
                            scale(scale, scale, pivot = Offset.Zero)
                        }) {
                            drawText(
                                layout,
                                topLeft = Offset(-layout.size.width / 2f, -layout.size.height / 2f),
                                alpha = s.alpha,
                            )
                        }
                    }
                    // Active highlight halo follows the active entry on the sphere surface.
                    val activeSlots = slots.filter { it.index == activeIndex }
                    val chosenSlot = activeSlots.maxByOrNull { it.z }
                    if (chosenSlot != null) {
                        val ringAlpha = minOf(1f, (chosenSlot.z - 0.25f) * 4f) * if (searching) 1f else 0.75f
                        drawCircle(
                            color = colors.accent.copy(alpha = 0.9f * ringAlpha),
                            radius = glyphPx * (0.72f + 0.38f * chosenSlot.z),
                            center = Offset(chosenSlot.px, chosenSlot.py),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                    }
                }
                // Accessibility hook for current active cell: exposes name & click without covering drag area.
                if (activeCell != null) {
                    Box(
                        Modifier
                            .offset(
                                x = with(density) { (radiusPx - glyphPx * 0.7f).toDp() },
                                y = with(density) { (radiusPx - glyphPx * 0.7f).toDp() },
                            )
                            .size(with(density) { (glyphPx * 1.4f).toDp() })
                            .semantics {
                                contentDescription = activeCell.spokenLabel
                                role = Role.Button
                                onClick(label = activeCell.spokenLabel) {
                                    pickCell(activeIndex)
                                    true
                                }
                            },
                    )
                }
            }

            // Category icons along right orbit arc.
            val catCount = categories.size
            val spread = minOf(104f, catCount * 10.5f)
            val catOrbitPx = radiusPx + orbitPx * 0.56f
            for ((i, cat) in categories.withIndex()) {
                val deg = if (catCount > 1) -spread / 2f + spread / (catCount - 1) * i else 0f
                val rad = (deg * kotlin.math.PI / 180.0).toFloat()
                val cxPx = boxPx / 2f + catOrbitPx * cos(rad)
                val cyPx = boxPx / 2f + catOrbitPx * sin(rad)
                val activeCat = activeCategoryKey == cat.key
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .offset(
                            x = with(density) { (cxPx - 13.dp.toPx()).toDp() },
                            y = with(density) { (cyPx - 13.dp.toPx()).toDp() },
                        )
                        .size(26.dp)
                        .background(if (activeCat) colors.tint else colors.surface, CircleShape)
                        .semantics {
                            contentDescription = cat.label
                            this.selected = activeCat
                        }
                        .controlFrame(source, true, activeCat)
                        .selectable(activeCat, source, null, true, Role.Button) {
                            if (term.isNotEmpty()) search.edit { replace(0, length, "") }
                            val target = cat.startIndex
                            activeIndex = target
                            motion.turnTo(target, count, reduced, tipScale = 0.86f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (cat.icon != null) {
                        BasicText(
                            text = cat.icon,
                            style = LocalTextStyle.current.copy(fontSize = 14.sp, fontFamily = emojiFont, color = colors.ink),
                            maxLines = 1,
                        )
                    } else {
                        PaneIcon(PaneIcons.Star, size = 13.dp, tint = if (activeCat) colors.accent else colors.muted)
                    }
                }
            }

            // Skin-tone dots along lower-left orbit arc.
            val toneOrbitPx = radiusPx + orbitPx * 0.5f
            for (t in 0..5) {
                val deg = 186f - t * 10.5f
                val rad = (deg * kotlin.math.PI / 180.0).toFloat()
                val cxPx = boxPx / 2f + toneOrbitPx * cos(rad)
                val cyPx = boxPx / 2f + toneOrbitPx * sin(rad)
                val isActive = toneIndex == t
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .offset(
                            x = with(density) { (cxPx - 10.dp.toPx()).toDp() },
                            y = with(density) { (cyPx - 10.dp.toPx()).toDp() },
                        )
                        .size(20.dp)
                        .semantics {
                            contentDescription = toneLabels[t]
                            this.selected = isActive
                        }
                        .selectable(isActive, source, null, true, Role.RadioButton) { state.setTone(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(if (isActive) 14.dp else 10.dp)
                            .clip(CircleShape)
                            .background(ToneColors[t])
                            .then(if (isActive) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier),
                    )
                }
            }

            // Bottom name caption below the ball.
            val caption = activeCell?.label ?: emptyText
            Box(
                Modifier.fillMaxWidth().offset(y = boxDp - 22.dp).height(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (searching && matches.isEmpty()) emptyText else caption.take(28),
                    style = LocalTextStyle.current.copy(
                        color = if (activeCell != null) colors.ink else colors.muted,
                        fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = boxDp - 24.dp),
                )
            }
        }
    }
}

/**
 * Controlled non-modal popover wrapper around [PaneEmojiPicker] using entrance motion and focus
 * restoration. Selects repeatedly by default ([dismissOnSelect] = false): selection inserts through
 * [onSelect] without moving focus into the host field, so keyboard Enter keeps search focused for the
 * next query and pointer clicks never race an asynchronous focus grab. Closing (Esc or outside
 * pointer) returns focus to [returnFocus]. When [dismissOnSelect] is true, selecting closes the popup
 * and restores focus to [returnFocusOnSelect] (or [returnFocus] if unset).
 */
@Composable
fun PaneEmojiPickerPopup(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    state: PaneEmojiState,
    selected: String? = null,
    modifier: Modifier = Modifier,
    width: Dp = 352.dp,
    dismissOnSelect: Boolean = false,
    layout: PaneEmojiLayout = PaneEmojiLayout.Panel,
    english: Boolean = false,
    returnFocus: FocusRequester? = null,
    returnFocusOnSelect: FocusRequester? = null,
    resources: List<PaneEmojiResource> = emptyList(),
    onCustomSelect: ((PaneEmojiResource) -> Unit)? = null,
    placeholder: String = "搜索表情",
    emptyText: String = "无匹配表情",
    onSelect: (String) -> Unit,
    anchor: @Composable () -> Unit,
) {
    val hostFocusManager = LocalFocusManager.current
    Box(modifier) {
        anchor()
        var closeFocus by remember { mutableStateOf<FocusRequester?>(null) }
        var wasOpen by remember { mutableStateOf(open) }
        LaunchedEffect(open) {
            if (open) {
                closeFocus = returnFocus ?: returnFocusOnSelect
                // Layers have separate FocusOwners and text-input session mutexes on Web, yet share
                // one backing DOM input. Release host text focus before picker search takes focus so
                // a hidden host session cannot later write its state into the search backing element.
                hostFocusManager.clearFocus(force = false)
            } else if (wasOpen) {
                val target = closeFocus
                closeFocus = null
                if (target != null) {
                    // The focusable Popup layer detaches in this recomposition. Restore focus only
                    // after detachment so scene key routing (focusedLayer) returns to the caller.
                    withFrameNanos { }
                    target.requestFocus()
                }
            }
            wasOpen = open
        }
        // Close the layer immediately on open=false. Keeping a focusable Popup alive for an exit
        // tween holds scene keyboard routing (focusedLayer) and delays semantics removal on Web;
        // draw-only entrance keeps first-frame focus and IME intact without trapping later keys.
        if (open) {
            Popup(
                popupPositionProvider = nextToAnchor(),
                onDismissRequest = {
                    // Outside pointer press: leave focus where the user directed it, never yank back to trigger.
                    closeFocus = null
                    onOpenChange(false)
                },
                properties = PopupProperties(focusable = true, dismissOnBackPress = false, dismissOnClickOutside = true),
            ) {
                PaneCard(
                    Modifier
                        .width(width)
                        .overlayEntrance(6.dp),
                    padding = 10.dp,
                ) {
                    PaneEmojiPicker(
                        state = state,
                        selected = selected,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = placeholder,
                        emptyText = emptyText,
                        resources = resources,
                        onCustomSelect = onCustomSelect,
                        layout = layout,
                        english = english,
                        height = if (layout == PaneEmojiLayout.Sphere) 424.dp else 392.dp,
                        autoFocusSearch = true,
                        onRequestClose = {
                            closeFocus = returnFocus ?: returnFocusOnSelect
                            onOpenChange(false)
                        },
                    ) { glyph ->
                        onSelect(glyph)
                        if (dismissOnSelect) {
                            closeFocus = returnFocusOnSelect ?: returnFocus
                            onOpenChange(false)
                        }
                    }
                }
            }
        }
    }
}

/** Self-contained trigger button and [PaneEmojiPickerPopup]. */
@Composable
fun PaneEmojiPickerButton(
    state: PaneEmojiState,
    modifier: Modifier = Modifier,
    label: String = "表情",
    enabled: Boolean = true,
    layout: PaneEmojiLayout = PaneEmojiLayout.Panel,
    dismissOnSelect: Boolean = false,
    english: Boolean = false,
    returnFocusOnSelect: FocusRequester? = null,
    selected: String? = null,
    onSelect: (String) -> Unit,
) {
    val trigger = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    PaneEmojiPickerPopup(
        open = open,
        onOpenChange = { open = it },
        state = state,
        selected = selected,
        dismissOnSelect = dismissOnSelect,
        layout = layout,
        english = english,
        returnFocus = trigger,
        returnFocusOnSelect = returnFocusOnSelect,
        onSelect = onSelect,
        anchor = {
            PaneIconButton(
                icon = SmileVector,
                label = label,
                modifier = modifier.focusRequester(trigger),
                enabled = enabled,
            ) { open = !open }
        },
    )
}

/**
 * Quick reaction capsule row with a `+` button expanding the full picker.
 * [value] marks active reactions; clicking a reaction invokes [onToggle].
 */
@Composable
fun PaneEmojiReactions(
    value: Set<String> = emptySet(),
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    emojis: List<String> = listOf("👍", "❤️", "😂", "🎉", "😮"),
    moreLabel: String = "更多表情",
    state: PaneEmojiState? = null,
    showMore: Boolean = true,
    english: Boolean = false,
    emojiFontFamily: FontFamily? = null,
    onMoreSelect: ((String) -> Unit)? = null,
) {
    val colors = LocalPaneColors.current
    val emojiFont = rememberEmojiFontFamily(emojiFontFamily)
    val ownState = rememberPaneEmojiState()
    val pickerState = state ?: ownState
    val reduced = paneReduceMotion()
    val moreTrigger = remember { FocusRequester() }
    var moreOpen by remember { mutableStateOf(false) }

    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (glyph in emojis) {
            val active = glyph in value
            val emphasis = selectionProgress(active && !reduced)
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            Box(
                Modifier
                    .height(32.dp)
                    .widthIn(min = 38.dp)
                    .semantics {
                        contentDescription = glyph
                        this.selected = active
                    }
                    .controlFrame(source, true, active || hovered)
                    .then(if (active) Modifier.border(1.dp, colors.accent, RoundedCornerShape(16.dp)) else Modifier)
                    .selectable(active, source, null, true, Role.Button) { onToggle(glyph) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = glyph,
                    modifier = Modifier.graphicsLayer { val sc = if (reduced) 1f else 1f + 0.12f * emphasis; scaleX = sc; scaleY = sc },
                    style = LocalTextStyle.current.copy(fontSize = 18.sp, fontFamily = emojiFont, color = colors.ink),
                    maxLines = 1, softWrap = false,
                )
            }
        }
        if (showMore) {
            PaneEmojiPickerPopup(
                open = moreOpen,
                onOpenChange = { moreOpen = it },
                state = pickerState,
                english = english,
                dismissOnSelect = true,
                returnFocus = moreTrigger,
                onSelect = { glyph -> (onMoreSelect ?: onToggle)(glyph) },
                anchor = {
                    val source = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .size(32.dp)
                            .focusRequester(moreTrigger)
                            .semantics { contentDescription = moreLabel }
                            .controlFrame(source)
                            .clickable(source, indication = null, role = Role.Button) { moreOpen = !moreOpen },
                        contentAlignment = Alignment.Center,
                    ) {
                        PaneIcon(PaneIcons.Add, size = 16.dp, tint = colors.muted)
                    }
                },
            )
        }
    }
}

