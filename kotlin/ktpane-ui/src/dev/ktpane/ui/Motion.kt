@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.*

private fun watchMotionPreference(update: (Boolean) -> Unit): JsAny? = js("""
    (() => {
        if (typeof window === 'undefined' || !window.matchMedia) return null
        const rule = window.matchMedia('(prefers-reduced-motion: reduce)')
        const read = () => update(rule.matches)
        read()
        rule.addEventListener?.('change', read)
        return () => rule.removeEventListener?.('change', read)
    })()
""")

private fun stopMotionWatch(remove: JsAny?): Unit = js("remove?.()")

/** A local opt-out always wins. Observe preference changes while the preview is mounted. */
@Composable
private fun motionEnabled(requested: Boolean): Boolean {
    if (!requested) return false
    var reduced by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        val remove = watchMotionPreference { reduced = it }
        onDispose { stopMotionWatch(remove) }
    }
    return !reduced
}

/** Return a state so that drawing code can observe time without recomposing its parent. */
@Composable
private fun motionPhase(playing: Boolean, periodMs: Int): State<Float> {
    if (!motionEnabled(playing)) return remember { mutableFloatStateOf(0f) }
    val transition = rememberInfiniteTransition()
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)))
}

@Immutable
data class PanePlanetPoint(val label: String, val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

/** Orthographic projection centered at [yaw], [pitch]. Omit points behind the horizon. */
private fun projectPoint(
    latitude: Double, longitude: Double, yaw: Double, pitch: Double, center: Offset, radius: Float,
): Offset? {
    val lat = latitude * PI / 180
    val angle = (longitude - yaw) * PI / 180
    val tilt = pitch * PI / 180
    val x = cos(lat) * sin(angle)
    val y = sin(lat)
    val z = cos(lat) * cos(angle)
    if (z * cos(tilt) + y * sin(tilt) < 0) return null
    return center + Offset(x.toFloat(), (z * sin(tilt) - y * cos(tilt)).toFloat()) * radius
}

/** Offline coordinate viewer. The graticule and the supplied markers are the only geography. */
@Composable
fun PanePlanet(
    points: List<PanePlanetPoint>,
    modifier: Modifier = Modifier,
    diameter: Dp = 188.dp,
    selected: Int? = null,
    label: String = "经纬网",
    onSelect: ((Int) -> Unit)? = null,
) {
    require(diameter >= 48.dp)
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val centerPoint = points.getOrNull(selected ?: 0)
    var yaw by remember(centerPoint) { mutableDoubleStateOf(centerPoint?.longitude ?: 0.0) }
    var pitch by remember(centerPoint) { mutableDoubleStateOf(centerPoint?.latitude ?: 10.0) }
    val select by rememberUpdatedState(onSelect)
    fun turn(x: Double, y: Double) {
        yaw = (yaw + x) % 360
        pitch = (pitch + y).coerceIn(-90.0, 90.0)
    }
    Canvas(modifier.size(diameter).controlFrame(source)
        .semantics {
            contentDescription = label + " · " + points.joinToString { it.label }
            stateDescription = points.getOrNull(selected ?: -1)?.label.orEmpty()
        }.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> turn(-12.0, 0.0)
                Key.DirectionRight -> turn(12.0, 0.0)
                Key.DirectionUp -> turn(0.0, 10.0)
                Key.DirectionDown -> turn(0.0, -10.0)
                Key.MoveHome -> {
                    yaw = centerPoint?.longitude ?: 0.0
                    pitch = centerPoint?.latitude ?: 10.0
                }
                Key.Enter, Key.NumPadEnter -> {
                    val index = points.indices.minByOrNull { i ->
                        val point = points[i]
                        projectPoint(point.latitude, point.longitude, yaw, pitch, Offset.Zero, 1f)
                            ?.getDistance() ?: Float.POSITIVE_INFINITY
                    } ?: return@onPreviewKeyEvent false
                    val point = points[index]
                    if (select == null || projectPoint(point.latitude, point.longitude, yaw, pitch,
                            Offset.Zero, 1f) == null) return@onPreviewKeyEvent false
                    select?.invoke(index)
                }
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusable(interactionSource = source)
        .pointerInput(Unit) {
            detectDragGestures { change, delta ->
                change.consume()
                val scale = 150.0 / min(size.width, size.height).coerceAtLeast(1)
                turn(-delta.x * scale, delta.y * scale)
            }
        }.pointerInput(points) {
            detectTapGestures { press ->
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = min(size.width, size.height) * .44f
                var closest = 14.dp.toPx()
                var hit: Int? = null
                points.forEachIndexed { i, p ->
                    projectPoint(p.latitude, p.longitude, yaw, pitch, center, radius)?.let { projected ->
                        val distance = (press - projected).getDistance()
                        if (distance < closest) {
                            hit = i
                            closest = distance
                        }
                    }
                }
                hit?.let { select?.invoke(it) }
            }
        }) {
        val radius = size.minDimension * .44f
        drawCircle(colors.tint, radius)
        drawCircle(colors.accent.copy(alpha = .55f), radius, style = Stroke(1.dp.toPx()))
        val line = colors.accent.copy(alpha = .32f)
        for (lon in -180 until 180 step 30) {
            var last: Offset? = null
            for (lat in -90..90 step 5) {
                val p = projectPoint(lat.toDouble(), lon.toDouble(), yaw, pitch, center, radius)
                if (p != null && last != null) drawLine(line, last, p, 1.dp.toPx())
                last = p
            }
        }
        for (lat in -60..60 step 30) {
            var last: Offset? = null
            for (lon in -180..180 step 5) {
                val p = projectPoint(lat.toDouble(), lon.toDouble(), yaw, pitch, center, radius)
                if (p != null && last != null) drawLine(line, last, p, 1.dp.toPx())
                last = p
            }
        }
        points.forEachIndexed { i, point ->
            projectPoint(point.latitude, point.longitude, yaw, pitch, center, radius)?.let { at ->
                val r = if (i == selected) 6.dp.toPx() else 4.dp.toPx()
                drawCircle(colors.surface, r + 2.dp.toPx(), at)
                drawCircle(if (i == selected) colors.ink else colors.accent, r, at)
            }
        }
    }
}

/** Animate individual digit columns keyed from the units place. */
@Composable
fun PaneRollingNumber(
    value: Long,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    animated: Boolean = true,
) {
    val animate = motionEnabled(animated)
    val size = LocalPaneMetrics.current.title
    val digits = value.toString().removePrefix("-")
    val text = prefix + value + suffix
    Row(modifier.clearAndSetSemantics {
        contentDescription = text
        liveRegion = LiveRegionMode.Polite
    }, verticalAlignment = Alignment.CenterVertically) {
        if (prefix.isNotEmpty()) PaneText(prefix, size = size, maxLines = 1)
        if (value < 0) PaneText("−", size = size)
        digits.forEachIndexed { i, digit ->
            key(digits.lastIndex - i) {
                if (!animate) PaneText(digit.toString(), size = size, weight = FontWeight.Bold)
                else AnimatedContent(digit, Modifier.clipToBounds(), transitionSpec = {
                    slideInVertically(tween(240)) { it } togetherWith slideOutVertically(tween(240)) { -it }
                }) { ch ->
                    PaneText(ch.toString(), size = size, weight = FontWeight.Bold)
                }
            }
        }
        if (suffix.isNotEmpty()) PaneText(suffix, size = size, maxLines = 1)
    }
}

/** Visualize a caller-provided scalar. No audio is recorded. */
@Composable
fun PaneSoundwave(
    level: Float,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    bars: Int = 28,
    label: String = "音量",
) {
    require(level.isFinite() && bars in 3..96)
    val value = level.coerceIn(0f, 1f)
    val phase = motionPhase(playing && value > 0f, 1600)
    val colors = LocalPaneColors.current
    Canvas(modifier.fillMaxWidth().height(68.dp).semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
    }) {
        val step = size.width / bars
        val time = phase.value * 2f * PI.toFloat()
        for (i in 0 until bars) {
            val x = (i + .5f) * step
            val envelope = sin((i + .5f) * PI.toFloat() / bars)
            val sample = .62f + .25f * sin(time + i * .85f) + .13f * cos(2f * time - i * 1.2f)
            val extent = size.height * .45f * value * sample * envelope
            drawLine(colors.accent, Offset(x, center.y - extent), Offset(x, center.y + extent),
                min(step * .58f, 6.dp.toPx()), StrokeCap.Round)
        }
    }
}

enum class PaneThinkingState { Searching, Reading, Writing, Done }

@Composable
fun PaneThinkingOrbs(
    state: PaneThinkingState,
    label: String,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    diameter: Dp = 72.dp,
) {
    require(diameter >= 16.dp)
    val colors = LocalPaneColors.current
    val phase = motionPhase(playing && state != PaneThinkingState.Done, 3000)
    Row(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        Canvas(Modifier.size(diameter)) {
            val time = phase.value * 2f * PI.toFloat()
            val radius = size.minDimension * .43f
            val dot = radius * .05f
            when (state) {
                PaneThinkingState.Searching -> for (line in -3..3) {
                    val band = sqrt(1f - (line / 3.5f).pow(2))
                    for (n in 0..11) {
                        val a = n * PI.toFloat() / 6 + time
                        val depth = .6f + cos(a) * .4f
                        val offset = Offset(sin(a) * band, line / 3.5f) * radius
                        drawCircle(colors.accent.copy(alpha = depth), dot * (1f + depth), center + offset)
                    }
                }
                PaneThinkingState.Reading -> for (line in 0..4) {
                    val lit = (phase.value * 5).toInt() == line
                    for (n in 0..7) {
                        val at = center + Offset((n - 3.5f) * .24f, (line - 2) * .32f) * radius
                        drawCircle(if (lit) colors.accent else colors.muted.copy(alpha = .45f), dot * 1.55f, at)
                    }
                }
                PaneThinkingState.Writing -> for (n in 0..16) {
                    val x = (n - 8) / 8f
                    val y = sin(x * 4 + time) * .58f
                    drawCircle(colors.accent, dot * 1.5f, center + Offset(x, y) * radius)
                    drawCircle(colors.muted, dot, center + Offset(x, -y) * radius)
                }
                PaneThinkingState.Done -> {
                    drawCircle(colors.tint, radius)
                    val joint = center + Offset(-.19f, .42f) * radius
                    drawLine(colors.accent, center + Offset(-.5f, 0f) * radius, joint, dot * 3, StrokeCap.Round)
                    drawLine(colors.accent, joint, center + Offset(.56f, -.42f) * radius, dot * 3, StrokeCap.Round)
                }
            }
        }
        PaneText(label)
    }
}

@Composable
fun PaneTiltCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    maxAngle: Float = 8f,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(maxAngle in 0f..20f)
    val tilt = motionEnabled(enabled && maxAngle > 0f)
    var point by remember(tilt) { mutableStateOf(Offset.Zero) }
    val x = animateFloatAsState(if (tilt) point.x else 0f, tween(120))
    val y = animateFloatAsState(if (tilt) point.y else 0f, tween(120))
    Box(modifier.pointerInput(tilt) {
        if (tilt) awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val at = event.changes.firstOrNull()?.position
                point = if (at == null || event.type == PointerEventType.Exit) Offset.Zero else {
                    Offset((2f * at.x / size.width.coerceAtLeast(1) - 1f).coerceIn(-1f, 1f),
                        (2f * at.y / size.height.coerceAtLeast(1) - 1f).coerceIn(-1f, 1f))
                }
            }
        }
    }) {
        PaneCard(Modifier.graphicsLayer {
            rotationX = if (tilt) -y.value * maxAngle else 0f
            rotationY = if (tilt) x.value * maxAngle else 0f
            cameraDistance = 16 * density
        }, content = content)
    }
}

/** A persistent task summary. Expanding the card reveals actions without dismissing the task. */
@Composable
fun PaneMicro(
    label: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(progress == null || progress.isFinite())
    val source = remember { MutableInteractionSource() }
    val gap = LocalPaneMetrics.current.gap
    val value = progress?.coerceIn(0f, 1f)
    PaneCard(modifier, padding = gap) {
        Row(Modifier.fillMaxWidth().controlFrame(source, selected = expanded)
            .semantics {
                if (expanded) collapse { onExpandedChange(false); true }
                else expand { onExpandedChange(true); true }
            }.clickable(source, null, role = Role.Button) { onExpandedChange(!expanded) }.padding(gap),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            PaneText(label, Modifier.weight(1f), weight = FontWeight.Medium)
            if (value != null) PaneBadge((value * 100).toInt().toString() + "%")
            PaneText(if (expanded) "−" else "+", color = LocalPaneColors.current.accent)
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                if (value != null) PaneProgress(value)
                content()
            }
        }
    }
}

@Composable
fun PaneKpi(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    change: Float? = null,
    lowerIsBetter: Boolean = false,
    history: List<Float> = emptyList(),
) {
    require((change == null || change.isFinite()) && history.all { it.isFinite() })
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val ink = when {
        change == null || change == 0f -> colors.muted
        (change < 0f) == lowerIsBetter -> colors.accent
        else -> colors.danger
    }
    PaneCard(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        PaneText(label, color = colors.muted)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
            PaneText(value, size = metrics.title, weight = FontWeight.Bold)
            if (change != null) {
                val sign = if (change > 0f) "+" else ""
                val digits = if (change == 0f) "0" else change.toString().removeSuffix(".0")
                PaneText(sign + digits + "%", color = ink, weight = FontWeight.Medium)
            }
        }
        if (history.size >= 2) {
            val low = history.min().toDouble()
            val span = history.max().toDouble() - low
            Canvas(Modifier.fillMaxWidth().height(52.dp).padding(vertical = 6.dp)) {
                fun point(i: Int): Offset {
                    val ratio = if (span == 0.0) .5f else ((history[i].toDouble() - low) / span).toFloat()
                    return Offset(size.width * (i.toFloat() / history.lastIndex), size.height * (1f - ratio))
                }
                var last = point(0)
                for (i in 1..history.lastIndex) {
                    val at = point(i)
                    drawLine(ink, last, at, 2.dp.toPx(), StrokeCap.Round)
                    last = at
                }
                drawCircle(ink, 3.dp.toPx(), last)
            }
        }
    }
}

enum class PaneBadgeTone { Neutral, Success, Danger }

@Composable
fun PaneAnimatedBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: PaneBadgeTone = PaneBadgeTone.Neutral,
    animated: Boolean = true,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val state = text to tone
    val badge: @Composable (Pair<String, PaneBadgeTone>) -> Unit = { (label, status) ->
        val ink = when (status) {
            PaneBadgeTone.Success -> colors.accent
            PaneBadgeTone.Danger -> colors.danger
            PaneBadgeTone.Neutral -> colors.muted
        }
        Row(Modifier.background(ink.copy(alpha = .10f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(7.dp).background(ink, CircleShape))
            PaneText(label, color = ink, size = metrics.caption, weight = FontWeight.Medium, maxLines = 1)
        }
    }
    Box(modifier.clearAndSetSemantics {
        contentDescription = text
        liveRegion = LiveRegionMode.Polite
    }) {
        if (motionEnabled(animated)) {
            AnimatedContent(state, Modifier.clipToBounds(), transitionSpec = {
                (slideInVertically(tween(220)) { it } + fadeIn(tween(180))) togetherWith
                    (slideOutVertically(tween(220)) { -it } + fadeOut(tween(150)))
            }) { badge(it) }
        } else badge(state)
    }
}

// Use the WebView's grapheme boundaries for combining marks and joined emoji.
private fun splitGlyphs(input: String): String = js("""
    (() => {
        if (typeof Intl.Segmenter === 'function') {
            const segments = new Intl.Segmenter(undefined, {granularity: 'grapheme'}).segment(input)
            return Array.from(segments, part => part.segment).join('\u0000')
        }
        return Array.from(input).join('\u0000')
    })()
""")

@Composable
fun PaneCircularText(
    text: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 142.dp,
    playing: Boolean = true,
    clockwise: Boolean = true,
    content: (@Composable BoxScope.() -> Unit)? = null,
) {
    require(diameter >= 48.dp)
    val glyphs = remember(text) { if (text.isEmpty()) emptyList() else splitGlyphs(text).split('\u0000') }
    val colors = LocalPaneColors.current
    val phase = motionPhase(playing && glyphs.isNotEmpty(), 18000)
    BoxWithConstraints(modifier.size(diameter), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val type = minOf(LocalPaneMetrics.current.body.value, side.value * .19f,
            side.value * 2.4f / glyphs.size.coerceAtLeast(1))
        if (type < 8f) {
            PaneText(text, color = colors.accent)
        } else {
            Box(Modifier.size(side).clearAndSetSemantics { contentDescription = text }.graphicsLayer {
                rotationZ = phase.value * if (clockwise) 360f else -360f
            }) {
                glyphs.forEachIndexed { i, glyph ->
                    Box(Modifier.matchParentSize().graphicsLayer { rotationZ = i * 360f / glyphs.size },
                        contentAlignment = Alignment.TopCenter) {
                        PaneText(glyph, size = type.sp, weight = FontWeight.Medium, color = colors.accent)
                    }
                }
            }
            if (content != null) Box(Modifier.size(side * .5f), contentAlignment = Alignment.Center, content = content)
        }
    }
}

@Composable
fun PaneMarquee(
    text: String,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    speed: Dp = 36.dp,
) {
    require(speed.value.isFinite() && speed > 0.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val animate = motionEnabled(playing) && !hovered && !focused
    val marquee = if (animate) Modifier.basicMarquee(iterations = Int.MAX_VALUE, velocity = speed) else Modifier
    PaneText(text, modifier.fillMaxWidth().hoverable(source).focusable(interactionSource = source).then(marquee),
        maxLines = if (animate) 1 else Int.MAX_VALUE)
}
