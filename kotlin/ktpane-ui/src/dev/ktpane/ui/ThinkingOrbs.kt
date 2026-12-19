package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.*
import kotlin.math.*

enum class PaneThinkingState {
    Searching, Reading, Writing, Done, Thinking, Listening, Waiting, Solving, Error, Idle
}

enum class PaneOrbFinish { Dots, Links, Trails, Glyphs }

private val PaneThinkingState.resting: Boolean
    get() = this == PaneThinkingState.Done || this == PaneThinkingState.Error || this == PaneThinkingState.Idle

/**
 * A task indicator with a persistent particle cloud. [playing] pauses the clock.
 * Changing [state] while paused or in reduced motion shows the new shape immediately.
 * Terminal shapes come to rest after the particles arrive.
 */
@Composable
fun PaneThinkingOrbs(
    state: PaneThinkingState,
    label: String,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    diameter: Dp = 72.dp,
    finish: PaneOrbFinish = PaneOrbFinish.Dots,
) {
    require(diameter.value.isFinite() && diameter >= 16.dp)
    val colors = LocalPaneColors.current
    val animate = playing && !paneReduceMotion()
    val rows = (diameter.value / 18f).roundToInt().coerceIn(3, 11)
    val swarm = remember(rows) { OrbSwarm(rows, state) }
    // Read this counter only in the drawing phase. No per-particle state observers,
    // layout passes or recomposition of the caller on animation frames.
    val frame = remember(swarm) { mutableIntStateOf(0) }
    LaunchedEffect(swarm, state, animate) {
        swarm.retarget(state, animate)
        frame.intValue++
        if (!animate || !swarm.moving) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (swarm.moving) {
            val now = withFrameNanos { it }
            swarm.advance((now - previous).coerceIn(0L, 64_000_000L) / 1_000_000f)
            previous = now
            frame.intValue++
        }
    }
    Row(modifier.clearAndSetSemantics {
        liveRegion = LiveRegionMode.Polite
        text = AnnotatedString(label)
    }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        Canvas(Modifier.size(diameter)) {
            frame.intValue
            val tone = lerp(colors.accent, colors.danger, swarm.alarm)
            drawSwarm(swarm, tone, finish)
        }
        if (label.isNotEmpty()) {
            val labelSpace = Modifier.weight(1f, fill = false)
            if (!animate) PaneText(label, labelSpace)
            else AnimatedContent(label, labelSpace.clipToBounds(), transitionSpec = {
                (slideInVertically(tween(PaneMotion.Navigation)) { it } + fadeIn(tween(PaneMotion.Expand)))
                    .togetherWith(slideOutVertically(tween(PaneMotion.Navigation)) { -it } + fadeOut(tween(PaneMotion.Expand)))
            }) { caption ->
                val light = if (state.resting) Modifier else Modifier.graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }.drawWithContent {
                    drawContent()
                    frame.intValue
                    val x = ((swarm.seconds / 2.65f) % 1f * 1.8f - .4f) * size.width
                    val spread = size.width * .38f
                    if (spread > 0f && x >= -spread && x < size.width + spread) {
                        drawRect(Brush.horizontalGradient(
                            listOf(Color.Transparent, colors.accent, Color.Transparent),
                            x - spread, x + spread
                        ), blendMode = BlendMode.SrcAtop)
                    }
                }
                PaneText(caption, light)
            }
        }
    }
}

private const val ORBIT = 6.2831855f

private fun easeOrb(fraction: Float): Float {
    val u = fraction.coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/** Coordinates are normalized to the radius, independent of density and layout. */
private class OrbParticle(index: Int, count: Int) {
    val unit = (index + .5f) / count
    val angle = 2.3999631f * index
    val seed = (index * .61803399f) % 1f
    val scatter = sin((index + 73f) * 72.73f) * cos(index * 53.78f)
    var x = 0f
    var y = 0f
    var opacity = 0f
    var scale = 1f
    var tailX = 0f
    var tailY = 0f
    private var fromX = 0f
    private var fromY = 0f
    private var fromOpacity = 0f
    private var fromScale = 1f

    fun capture() {
        fromX = x
        fromY = y
        fromOpacity = opacity
        fromScale = scale
    }

    fun project(px: Float, py: Float, alpha: Float, radius: Float) {
        x = px
        y = py
        opacity = alpha.coerceIn(0f, 1f)
        scale = radius
    }

    fun morph(progress: Float) {
        // The stagger leaves some points on the old silhouette as others arrive.
        val t = easeOrb((progress - .19f * seed) / .81f)
        val dx = x - fromX
        val dy = y - fromY
        val bend = (seed - .5f) * 1.55f * t * (1f - t)
        x = fromX + dx * t - dy * bend
        y = fromY + dy * t + dx * bend
        opacity = fromOpacity + (opacity - fromOpacity) * t
        scale = fromScale + (scale - fromScale) * t
    }
}

private class OrbSwarm(val rows: Int, initial: PaneThinkingState) {
    // Multiples of six keep the writing strands, crossbars and terminal glyphs even.
    private val columns = 6 * (rows / 2 + 3)
    private val count = rows * columns
    val dots = Array(count) { OrbParticle(it, count) }
    private var state = initial
    private var progress = 1f
    private var initialAlarm = 0f
    var alarm = if (initial == PaneThinkingState.Error) 1f else 0f
        private set
    var seconds = 0f
        private set
    val moving: Boolean get() = progress < 1f || !state.resting

    init { project(1f) }

    fun retarget(next: PaneThinkingState, animate: Boolean) {
        if (next != state) {
            // Snapshot the displayed points, including an unfinished transition.
            dots.forEach { it.capture() }
            initialAlarm = alarm
            progress = 0f
            state = next
        }
        if (!animate && progress < 1f) {
            progress = 1f
            project(1f)
        }
    }

    fun advance(milliseconds: Float) {
        seconds += milliseconds * .001f
        progress = (progress + milliseconds / PaneMotion.Morph).coerceAtMost(1f)
        project(if (moving) 1f - exp(-milliseconds / 77f) else 1f)
    }

    private fun project(follow: Float) {
        val goal = if (state == PaneThinkingState.Error) 1f else 0f
        alarm = initialAlarm + (goal - initialAlarm) * easeOrb(progress)
        val t = seconds
        for (i in dots.indices) {
            val p = dots[i]
            when (state) {
                PaneThinkingState.Searching, PaneThinkingState.Thinking -> {
                    // Equal-area spiral on a sphere, softly lit from the upper left.
                    val y = p.unit * 2f - 1f
                    val belt = sqrt(1f - y * y)
                    val thinking = state == PaneThinkingState.Thinking
                    val a = p.angle + t * .54f + if (thinking) y * sin(t * 1.2f) else 0f
                    val x = sin(a) * belt
                    val z = cos(a) * belt
                    val light = (.5f + z * .46f - (x + y) * .11f).coerceIn(0f, 1f)
                    if (thinking) {
                        val wave = sin(3f * a + t * 1.6f + 3f * y) * belt
                        val r = .85f + .16f * wave + .035f * sin(t * 2f)
                        p.project(x * r, y * (r + .08f), .15f + light * .84f, .68f + light * .72f)
                    } else {
                        val scan = easeOrb((cos(a - t * 1.95f - y * .78f - .69f) - .68f) / .32f)
                        p.project(x, y, .13f + light * .56f + scan * .53f,
                            .68f + light * .48f + scan * .45f)
                    }
                }
                PaneThinkingState.Reading, PaneThinkingState.Listening -> {
                    val row = i / columns
                    val height = 2f * row / (rows - 1) - 1f
                    val a = ORBIT * (i % columns) / columns + .58f * t + row * .085f
                    val depth = cos(a)
                    val listening = state == PaneThinkingState.Listening
                    val pulse = .5f + .5f * cos(height * 2.6f - t * 2.4f)
                    val r = if (listening) (.57f + pulse * .29f + .1f * sin(5f * t + height)) *
                        (1f - height * height * .55f) else .8f
                    val gain = if (listening) pulse else easeOrb(
                        (cos(height * 2.3f - t * 2.65f) - .23f) / .77f)
                    p.project(sin(a) * r, height * .8f + depth * r * .17f,
                        (.33f + .2f * depth) * (.86f + gain * 1.1f), .87f + .21f * depth + .23f * gain)
                }
                PaneThinkingState.Writing -> {
                    val part = count / 3
                    val lane = i / part
                    val rung = i % part
                    val bands = (part / 6f).roundToInt()
                    val step = (rung + .5f) / part
                    val h = if (lane == 2) (floor(step * bands) + .5f) / bands else step
                    val a = h * ORBIT * 1.37f + t * 1.83f - .54f
                    val across = when (lane) {
                        0 -> 1f
                        1 -> -1f
                        else -> (step * bands % 1f - .5f) * 1.73f
                    }
                    val z = cos(a) * across
                    p.project(sin(a) * .63f * across, (h - .5f) * 1.88f,
                        if (lane == 2) .26f else .53f + z * .43f,
                        if (lane == 2) .58f else .92f + z * .22f)
                }
                PaneThinkingState.Solving -> {
                    // Turn the layers of a cube in succession, viewed from above.
                    val row = i / columns
                    val h = 2f * row / (rows - 1) - 1f
                    val edge = (i % columns) * 4f / columns
                    val u = 2f * (edge % 1f) - 1f
                    val x = when (edge.toInt()) { 0 -> u; 1 -> 1f; 2 -> -u; else -> -1f }
                    val z = when (edge.toInt()) { 0 -> 1f; 1 -> -u; 2 -> -1f; else -> u }
                    val cycle = t * .52f - h * .2f + .31f
                    val a = .51f + (floor(cycle) + easeOrb((cycle % 1f - .35f) * 2f)) * ORBIT / 4f
                    val depth = z * cos(a) - x * sin(a)
                    p.project((x * cos(a) + z * sin(a)) * .55f, (h * .89f + depth * .42f) * .55f,
                        .55f + depth * .3f, .96f + depth * .17f)
                }
                PaneThinkingState.Waiting -> {
                    val a = p.angle + .28f * t
                    val head = (.5f + .5f * cos(a - 2.5f * t)).pow(4)
                    val r = .82f + (.065f + head * .105f) * sin(3.9f * t + p.scatter * 17f)
                    p.project(cos(a) * r, sin(a) * r, .24f + .69f * head, .7f + .54f * head)
                }
                PaneThinkingState.Idle -> {
                    val r = sqrt(p.unit)
                    p.project(cos(p.angle) * r, sin(p.angle) * r, .7f - .56f * p.unit, 1.12f - p.unit * .51f)
                }
                PaneThinkingState.Error, PaneThinkingState.Done -> terminal(p, i)
            }
            if (progress < 1f) p.morph(progress)
            p.tailX += (p.x - p.tailX) * follow
            p.tailY += (p.y - p.tailY) * follow
        }
    }

    private fun terminal(p: OrbParticle, i: Int) {
        val mark = count / 3
        val error = state == PaneThinkingState.Error
        if (i >= mark) {
            val rings = (rows / 3).coerceAtLeast(1)
            val band = ((i - mark) * rings) / (count - mark)
            val a = if (error) p.angle else (i - mark) * ORBIT * rings / (count - mark)
            val r = if (error) .76f + .24f * p.scatter else 1f - band * .11f
            p.project(sin(a) * r, cos(a) * r, .26f + band * .12f, .71f)
        } else {
            val width = ((rows + 1) / 2).coerceAtLeast(2)
            val u = (i / width + .5f) / ceil(mark.toFloat() / width)
            val offset = ((i % width) / (width - 1f) - .5f)
            if (error) {
                p.project(offset * .115f, if (u < .78f) u - .58f else u - .43f, 1f, 1.17f)
            } else {
                val thickness = if (width == 2) .115f else .2f
                p.project(u * 1.12f - .56f, .38f - abs(u * 1.12f - .37f) + offset * thickness, 1f, 1.09f)
            }
        }
    }
}

// A few local neighbours suffice on the spiral and the cylinder. Avoid an all-pairs
// search and attenuate links by distance so they never snap at the cutoff.
private val orbNeighbours = intArrayOf(1, 3, 5, 8, 13, 21, 34)

private fun DrawScope.drawSwarm(swarm: OrbSwarm, tone: Color, finish: PaneOrbFinish) {
    val radius = size.minDimension * .445f
    val points = swarm.dots
    val dot = max(.54.dp.toPx(), radius * .4f / sqrt(points.size.toFloat()))
    if (finish == PaneOrbFinish.Links) {
        val limit = .34f * .34f
        for (i in points.indices) {
            val p = points[i]
            for (gap in orbNeighbours) {
                if (i + gap >= points.size) break
                val q = points[i + gap]
                val dx = p.x - q.x
                val dy = p.y - q.y
                val distance = dx * dx + dy * dy
                if (distance < limit) {
                    val strength = (1f - distance / limit) * min(p.opacity, q.opacity)
                    drawLine(tone, center + Offset(p.x, p.y) * radius,
                        center + Offset(q.x, q.y) * radius, dot * .55f, alpha = strength * .55f)
                }
            }
        }
    }
    for (i in points.indices) {
        val p = points[i]
        val at = center + Offset(p.x, p.y) * radius
        val r = dot * p.scale
        if (finish == PaneOrbFinish.Trails) {
            val delta = Offset(p.tailX - p.x, p.tailY - p.y) * radius
            for (part in 1..4) {
                drawCircle(tone, r * (1f - .12f * part), at + delta * (part * .28f),
                    alpha = p.opacity * (.43f - .09f * part))
            }
        }
        if (finish == PaneOrbFinish.Glyphs) {
            val v = Offset(r * 1.3f, 0f)
            val h = Offset(0f, r * 1.3f)
            drawLine(tone, at - v, at + v, r * .78f, alpha = p.opacity)
            if (i % 3 != 0) drawLine(tone, at - h, at + h, r * .78f, alpha = p.opacity)
        } else {
            drawCircle(tone, r, at, alpha = p.opacity)
        }
    }
}
