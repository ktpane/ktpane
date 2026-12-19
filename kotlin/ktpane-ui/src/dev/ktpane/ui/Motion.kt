@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

private fun prefersReducedMotion(): Boolean =
    js("typeof window === 'undefined' || !window.matchMedia || window.matchMedia('(prefers-reduced-motion: reduce)').matches")

internal val LocalMotionPreference = staticCompositionLocalOf<State<Boolean>?> { null }

@Composable
internal fun rememberMotionPreference(): State<Boolean> {
    LocalMotionPreference.current?.let { return it }
    val reduced = remember { mutableStateOf(prefersReducedMotion()) }
    DisposableEffect(Unit) {
        val remove = watchMotionPreference { reduced.value = it }
        onDispose { stopMotionWatch(remove) }
    }
    return reduced
}

/** Observe the user's system preference, sharing one listener within a themed subtree. */
@Composable
fun paneReduceMotion(): Boolean = rememberMotionPreference().value

/** Shared transition times in milliseconds. Use zero for reduced motion and direct manipulation. */
object PaneMotion {
    const val Press = 85
    const val Hover = 130
    const val Selection = 155
    const val Expand = 205
    const val Overlay = 235
    const val Navigation = 310
    const val Spatial = 540
    const val Morph = 620
}

@Composable
internal fun selectionProgress(active: Boolean, duration: Int = PaneMotion.Selection): Float {
    val target = if (active) 1f else 0f
    if (paneReduceMotion()) return target
    return animateFloatAsState(target, tween(duration)).value
}

@Composable
private fun motionEnabled(requested: Boolean): Boolean = requested && !paneReduceMotion()

/** Return a state so that drawing code can observe time without recomposing its parent. */
@Composable
private fun motionPhase(playing: Boolean, periodMs: Int, reverse: Boolean = false): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val running = motionEnabled(playing)
    LaunchedEffect(running, periodMs, reverse) {
        if (!running) return@LaunchedEffect
        // Pausing keeps the current frame. Reversing changes velocity without
        // mirroring the current angle, even after the browser tab was idle.
        var last = withFrameNanos { it }
        val period = periodMs * 1_000_000f
        while (true) {
            val now = withFrameNanos { it }
            val delta = (now - last).coerceIn(0, 80_000_000L) / period
            last = now
            phase.floatValue = (phase.floatValue + (if (reverse) -delta else delta) + 1f) % 1f
        }
    }
    return phase
}

@Immutable
data class PanePlanetPoint(val label: String, val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

private data class PlanetAngle(val yaw: Double, val pitch: Double) {
    fun turn(dx: Double, dy: Double) = PlanetAngle((yaw + dx) % 360.0, (pitch + dy).coerceIn(-90.0, 90.0))
}

// Changing a destination never recreates the current orientation. A pointer down
// cancels both keyboard travel and inertia at the last drawn position.
private class PlanetOrbit(initial: PlanetAngle, private val scope: CoroutineScope) {
    var angle by mutableStateOf(initial)
        private set
    private var destination: PlanetAngle? = null
    private var travel: Job? = null
    private var reduced = false
    private var home = initial
    private var selected: Int? = null

    fun sync(target: PlanetAngle, index: Int?, reduce: Boolean) {
        if (reduce && !reduced) {
            destination?.let { angle = it }
            stop()
        }
        reduced = reduce
        if (target == home && selected == index) return
        home = target
        selected = index
        moveTo(target)
    }

    fun stop() {
        travel?.cancel()
        travel = null
        destination = null
    }

    fun drag(dx: Double, dy: Double) {
        stop()
        angle = angle.turn(dx, dy)
    }

    fun nudge(dx: Double, dy: Double) =
        moveTo((destination ?: angle).turn(dx, dy), PaneMotion.Overlay)

    fun coast(dx: Double, dy: Double) {
        if (reduced || !dx.isFinite() || !dy.isFinite() || hypot(dx, dy) < 15.0) return
        // Velocity in degrees/second. Bound the travel of a fast flick.
        val t = min(.16, 78.0 / hypot(dx, dy))
        moveTo(angle.turn(dx * t, dy * t), PaneMotion.Spatial, inertia = true)
    }

    fun moveTo(target: PlanetAngle, duration: Int = PaneMotion.Spatial, inertia: Boolean = false) {
        stop()
        val start = angle
        val delta = target.yaw - start.yaw
        val dx = delta - 360.0 * floor((delta + 180.0) / 360.0)
        val dy = target.pitch - start.pitch
        if (reduced || abs(dx) + abs(dy) < .001) {
            angle = target
            return
        }
        if (!inertia) destination = target
        travel = scope.launch {
            val easing = if (inertia) LinearOutSlowInEasing else FastOutSlowInEasing
            animate(0f, 1f, animationSpec = tween(duration, easing = easing)) { amount, _ ->
                angle = start.turn(dx * amount, dy * amount)
            }
            angle = target
            destination = null
        }
    }
}

// Precompute unit vectors for both the decorative dots and the exact markers.
// A frame needs four trigonometric calls regardless of the mesh density.
private class PlanetPoint(latitude: Double, longitude: Double) {
    private val lat = latitude * PI / 180.0
    private val lon = longitude * PI / 180.0
    val x = cos(lat) * sin(lon)
    val y = sin(lat)
    val z = cos(lat) * cos(lon)
}

private class PlanetView(angle: PlanetAngle, val center: Offset, val radius: Float) {
    private val sinYaw = sin(angle.yaw * PI / 180.0)
    private val cosYaw = cos(angle.yaw * PI / 180.0)
    private val sinPitch = sin(angle.pitch * PI / 180.0)
    private val cosPitch = cos(angle.pitch * PI / 180.0)

    fun depth(p: PlanetPoint): Float =
        ((p.z * cosYaw + p.x * sinYaw) * cosPitch + p.y * sinPitch).toFloat()

    fun position(p: PlanetPoint): Offset {
        val x = p.x * cosYaw - p.z * sinYaw
        val y = (p.z * cosYaw + p.x * sinYaw) * sinPitch - p.y * cosPitch
        return center + Offset(x.toFloat(), y.toFloat()) * radius
    }

    fun nearest(markers: List<PlanetPoint>, press: Offset, threshold: Float): Int? {
        var best: Int? = null
        var distance = threshold
        markers.forEachIndexed { index, p ->
            if (depth(p) <= 0f) return@forEachIndexed
            val d = (position(p) - press).getDistance()
            if (d < distance) {
                best = index
                distance = d
            }
        }
        return best
    }
}

private object PlanetSurface {
    // Coarse, hand-drawn silhouettes in (longitude, latitude) pairs. These are
    // decorative, not a basemap. Only the caller's markers carry exact positions.
    val dots: List<PlanetPoint> = buildList {
        fun patch(vararg xy: Int) {
            // Stagger the rows and reduce their column count towards the poles.
            for (row in -30..30) {
                val latitude = row * 2.8
                val intersections = mutableListOf<Double>()
                var j = xy.size - 2
                for (i in xy.indices step 2) {
                    val a = xy[j+1]
                    val b = xy[i+1]
                    if ((a > latitude) != (b > latitude)) {
                        intersections += xy[j] + (latitude - a) * (xy[i] - xy[j]) / (b - a)
                    }
                    j = i
                }
                intersections.sort()
                val step = 360.0 / (126 * cos(latitude * PI / 180.0)).roundToInt()
                val shift = if (row % 2 == 0) 0.0 else .5
                for (i in intersections.indices step 2) {
                    var longitude = (ceil(intersections[i] / step - shift) + shift) * step
                    while (longitude < intersections[i+1]) {
                        add(PlanetPoint(latitude, longitude))
                        longitude += step
                    }
                }
            }
        }
        patch(-10,36,-9,44,2,44,-4,49,8,54,9,59,26,71,42,67,64,69,96,76,117,72,
            139,72,178,66,170,60,157,51,155,60,137,54,130,42,128,35,123,40,120,26,
            110,21,109,11,104,10,101,5,97,16,90,22,80,8,76,8,67,25,56,26,58,20,
            44,12,35,30,26,37,22,42,12,45,2,42,-4,36)
        patch(-17,17,-8,32,8,37,31,31,43,11,52,10,42,-2,39,-15,29,-33,18,-35,11,-13,
            12,5,-5,5,-16,10)
        patch(-171,64,-149,72,-130,68,-103,73,-80,76,-75,64,-61,57,-53,47,-77,39,
            -81,26,-88,30,-98,27,-95,17,-85,16,-78,8,-88,11,-106,20,-114,30,-126,49,-132,57,-152,61)
        patch(-81,8,-72,12,-57,7,-47,-1,-35,-6,-41,-21,-56,-35,-69,-55,-75,-49,-73,-20,-81,-5)
        patch(-73,77,-43,84,-18,79,-26,67,-46,60,-53,70)
        patch(112,-22,122,-16,134,-12,140,-17,143,-11,154,-25,149,-38,136,-34,126,-32,114,-35)
        patch(141,-42,148,-40,147,-44)
        patch(167,-47,174,-39,177,-35,178,-40,168,-48)
        patch(95,6,105,-3,115,-7,107,-8,100,-4)
        patch(108,2,117,7,120,1,114,-5,109,-3)
        patch(120,19,126,8,124,5,119,12)
        patch(130,-2,140,-3,153,-8,148,-11,137,-7)
        patch(130,33,139,38,143,46,146,43,141,35,131,30)
        patch(44,-25,45,-16,50,-12,49,-21)
        patch(-8,51,-4,59,1,54,0,50)
        patch(-24,65,-19,67,-13,64)
        patch(-180,-72,-90,-75,-65,-65,-55,-75,0,-70,90,-68,180,-74,180,-90,-180,-90)
    }

    val grid = buildList {
        for (lon in -180 until 180 step 30) {
            add((-90..90 step 4).map { PlanetPoint(it.toDouble(), lon.toDouble()) })
        }
        for (lat in -60..60 step 30) {
            add((-180..180 step 4).map { PlanetPoint(lat.toDouble(), it.toDouble()) })
        }
    }
}

private fun DrawScope.drawPlanet(view: PlanetView, colors: PaneColors, markers: List<PlanetPoint>, selected: Int?) {
    val radius = view.radius
    drawCircle(Brush.radialGradient(
        listOf(colors.tint.copy(alpha = .25f), colors.accent.copy(alpha = .15f), colors.accent.copy(alpha = 0f)),
        center, radius * 1.12f), radius * 1.12f)
    drawCircle(Brush.radialGradient(
        listOf(colors.surface, colors.tint, colors.accent.copy(alpha = .23f)),
        center - Offset(radius * .32f, radius * .39f), radius * 1.53f), radius)

    val path = Path()
    for (line in PlanetSurface.grid) {
        var pen = false
        for (point in line) {
            if (view.depth(point) <= 0f) {
                pen = false
                continue
            }
            val at = view.position(point)
            if (pen) path.lineTo(at.x, at.y) else path.moveTo(at.x, at.y)
            pen = true
        }
    }
    drawPath(path, colors.accent.copy(alpha = .16f), style = Stroke(.72.dp.toPx()))

    // Batch points by depth so the hemisphere needs only a few draw calls.
    val layers = List(8) { mutableListOf<Offset>() }
    for (point in PlanetSurface.dots) {
        val z = view.depth(point)
        if (z <= 0f) continue
        layers[(z * layers.size).toInt().coerceAtMost(layers.lastIndex)].add(view.position(point))
    }
    layers.forEachIndexed { index, layer ->
        val t = (index + .5f) / layers.size
        val width = radius * (.013f + .017f * t)
        drawPoints(layer, PointMode.Points, colors.accent.copy(alpha = .12f + t * .58f), width, StrokeCap.Round)
    }
    drawCircle(colors.accent.copy(alpha = .32f), radius, style = Stroke(1.dp.toPx()))

    fun pin(index: Int, active: Boolean) {
        val marker = markers[index]
        val alpha = (view.depth(marker) * 8f).coerceIn(0f, 1f)
        if (alpha == 0f) return
        val at = view.position(marker)
        val unit = min(1.dp.toPx(), radius / 52f)
        val r = (if (active) 6f else 3.8f) * unit
        if (active) {
            drawCircle(colors.accent.copy(alpha = .22f * alpha), r * 2.15f, at)
            drawCircle(colors.accent.copy(alpha = .52f * alpha), r * 2.15f, at, style = Stroke(unit))
        }
        drawCircle(colors.surface.copy(alpha = alpha), r + 2f * unit, at)
        drawCircle((if (active) colors.ink else colors.accent).copy(alpha = alpha), r, at)
    }
    for (index in markers.indices) if (index != selected) pin(index, false)
    if (selected != null && selected in markers.indices) pin(selected, true)
}

/** Offline, orthographic coordinate viewer. The dotted land is illustrative. */
@Composable
fun PanePlanet(
    points: List<PanePlanetPoint>,
    modifier: Modifier = Modifier,
    diameter: Dp = 188.dp,
    selected: Int? = null,
    label: String = "经纬网",
    onSelect: ((Int) -> Unit)? = null,
) {
    require(diameter >= 48.dp && diameter.value.isFinite())
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val focus = remember { FocusRequester() }
    val markers = remember(points) { points.map { PlanetPoint(it.latitude, it.longitude) } }
    val centerPoint = points.getOrNull(selected ?: 0)
    val home = PlanetAngle(centerPoint?.longitude ?: 0.0, centerPoint?.latitude ?: 10.0)
    val scope = rememberCoroutineScope()
    val orbit = remember { PlanetOrbit(home, scope) }
    val reduced = paneReduceMotion()
    // Commit a reduced-motion selection before drawing its marker. Deferring
    // this to a launched effect can show the new pin on the old view for a frame.
    SideEffect { orbit.sync(home, selected, reduced) }
    val select by rememberUpdatedState(onSelect)
    fun choose(index: Int) {
        if (selected == index) orbit.moveTo(home)
        select?.invoke(index)
    }

    Canvas(modifier.size(diameter).controlFrame(source)
        .semantics {
            contentDescription = label + " · " + points.joinToString { it.label }
            stateDescription = points.getOrNull(selected ?: -1)?.label.orEmpty()
        }.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> orbit.nudge(-12.0, 0.0)
                Key.DirectionRight -> orbit.nudge(12.0, 0.0)
                Key.DirectionUp -> orbit.nudge(0.0, 10.0)
                Key.DirectionDown -> orbit.nudge(0.0, -10.0)
                Key.MoveHome -> orbit.moveTo(home)
                Key.Enter, Key.NumPadEnter -> {
                    if (select == null) return@onPreviewKeyEvent false
                    val nearest = PlanetView(orbit.angle, Offset.Zero, 1f)
                        .nearest(markers, Offset.Zero, Float.POSITIVE_INFINITY) ?: return@onPreviewKeyEvent false
                    choose(nearest)
                }
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusRequester(focus).focusable(interactionSource = source)
        .pointerInput(markers, selected) {
            val velocity = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                focus.requestFocus()
                orbit.stop()
                velocity.resetTracking()
                velocity.addPosition(down.uptimeMillis, down.position)
                val scale = 150.0 / min(size.width, size.height).coerceAtLeast(1)
                val slop = if (down.type == PointerType.Mouse) 2.dp.toPx() else viewConfiguration.touchSlop
                var previous = down
                var dragging = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    if (!change.pressed) {
                        if (dragging) {
                            if (change.uptimeMillis - previous.uptimeMillis < 80) {
                                val speed = velocity.calculateVelocity()
                                orbit.coast(-speed.x * scale, speed.y * scale)
                            }
                        } else {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val view = PlanetView(orbit.angle, center, min(size.width, size.height) * .44f)
                            view.nearest(markers, change.position, 14.dp.toPx())?.let(::choose)
                        }
                        change.consume()
                        break
                    }
                    if (!dragging && (change.position - down.position).getDistance() < slop) continue
                    dragging = true
                    val delta = change.position - previous.position
                    orbit.drag(-delta.x * scale, delta.y * scale)
                    velocity.addPosition(change.uptimeMillis, change.position)
                    previous = change
                    change.consume()
                }
            }
        }) {
        drawPlanet(PlanetView(orbit.angle, center, size.minDimension * .44f), colors, markers, selected)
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
    val x = animateFloatAsState(if (tilt) point.x else 0f, tween(if (tilt) PaneMotion.Hover else 0))
    val y = animateFloatAsState(if (tilt) point.y else 0f, tween(if (tilt) PaneMotion.Hover else 0))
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
        val reduced = paneReduceMotion()
        AnimatedVisibility(expanded,
            enter = if (reduced) EnterTransition.None else expandVertically(tween(PaneMotion.Expand), Alignment.Top) + fadeIn(tween(PaneMotion.Hover)),
            exit = if (reduced) ExitTransition.None else shrinkVertically(tween(PaneMotion.Selection), Alignment.Top) + fadeOut(tween(110))) {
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
            PaneText(value, Modifier.align(Alignment.CenterVertically), size = metrics.title, weight = FontWeight.Bold)
            if (change != null) {
                val sign = if (change > 0f) "+" else ""
                val digits = if (change == 0f) "0" else change.toString().removeSuffix(".0")
                PaneText(sign + digits + "%", Modifier.align(Alignment.CenterVertically)
                    .background(ink.copy(alpha = .10f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = ink, size = metrics.caption, weight = FontWeight.Medium)
            }
        }
        if (history.size >= 2) {
            val low = history.min().toDouble()
            val span = history.max().toDouble() - low
            val reduced = paneReduceMotion()
            val progress = remember(history, reduced) { Animatable(if (reduced) 1f else 0f) }
            LaunchedEffect(progress) { if (!reduced) progress.animateTo(1f, tween(260)) }
            Canvas(Modifier.fillMaxWidth().height(60.dp).padding(6.dp)) {
                fun point(i: Int): Offset {
                    val ratio = if (span == 0.0) .5f else ((history[i].toDouble() - low) / span).toFloat()
                    return Offset(size.width * (i.toFloat() / history.lastIndex), size.height * (1f - ratio))
                }
                val line = Path().apply {
                    moveTo(0f, point(0).y)
                    for (i in 1..history.lastIndex) {
                        val at = point(i)
                        lineTo(at.x, at.y)
                    }
                }
                clipRect(right = size.width * progress.value + 6.dp.toPx()) {
                    drawPath(line, ink, style = Stroke(2.dp.toPx()))
                    line.lineTo(size.width, size.height)
                    line.lineTo(0f, size.height)
                    line.close()
                    drawPath(line, Brush.verticalGradient(listOf(ink.copy(alpha = .18f), ink.copy(alpha = 0f))))
                    drawCircle(ink, 3.dp.toPx(), point(history.lastIndex))
                }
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
                    (slideOutVertically(tween(220)) { -it } + fadeOut(tween(PaneMotion.Selection)))
            }) { badge(it) }
        } else badge(state)
    }
}

// Use the WebView's grapheme boundaries for combining marks and joined emoji.
internal fun splitGlyphs(input: String): String = js("""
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
    val phase = motionPhase(playing && glyphs.isNotEmpty(), 18000, reverse = !clockwise)
    BoxWithConstraints(modifier.size(diameter), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val type = minOf(LocalPaneMetrics.current.body.value, side.value * .19f,
            side.value * 2.4f / glyphs.size.coerceAtLeast(1))
        if (type < 8f) {
            PaneText(text, color = colors.accent)
        } else {
            Box(Modifier.size(side).clearAndSetSemantics { contentDescription = text }.graphicsLayer {
                rotationZ = phase.value * 360f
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
    val reduced = paneReduceMotion()
    val singleLine = playing && !reduced && !focused
    val scroll = rememberScrollState()
    val pixelsPerSecond = with(LocalDensity.current) { speed.toPx() }
    // Suspend at the current offset on hover. Reflowing under a stationary
    // pointer would move the controls and could repeatedly enter/exit.
    LaunchedEffect(singleLine, hovered, pixelsPerSecond, text, scroll.maxValue) {
        if (!singleLine || hovered || scroll.maxValue !in 1 until Int.MAX_VALUE) return@LaunchedEffect
        while (true) {
            if (scroll.value == 0) delay(450)
            val duration = (1000f * (scroll.maxValue - scroll.value) / pixelsPerSecond).roundToInt()
            if (duration > 0) scroll.animateScrollTo(scroll.maxValue, tween(duration, easing = LinearEasing))
            delay(800)
            scroll.scrollTo(0)
        }
    }
    val shape = if (reduced) Modifier else Modifier.animateContentSize(tween(PaneMotion.Hover))
    PaneText(text, modifier.fillMaxWidth().hoverable(source).focusable(interactionSource = source)
        .then(shape).then(if (singleLine) Modifier.horizontalScroll(scroll) else Modifier),
        maxLines = if (singleLine) 1 else Int.MAX_VALUE)
}
