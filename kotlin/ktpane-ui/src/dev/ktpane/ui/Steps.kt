package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Auto completes the steps before the current one. Pending keeps a skipped step unfilled. */
enum class PaneStepStatus { Auto, Complete, Pending, Error, Loading }

@Immutable
data class PaneStep(
    val title: String,
    val description: String? = null,
    val icon: ImageVector? = null,
    val status: PaneStepStatus = PaneStepStatus.Auto,
    val enabled: Boolean = true,
)

@Composable
fun PaneSteps(
    labels: List<String>,
    current: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) = PaneSteps(steps = labels.map { PaneStep(it) }, current = current, modifier = modifier, onSelect = onSelect)

/** A controlled flow. Set enabled on each step to restrict jumps, or validate in onSelect. */
@Composable
fun PaneSteps(
    steps: List<PaneStep>,
    current: Int,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    english: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    require(current in steps.indices)
    val focus = remember(steps.size) { List(steps.size) { FocusRequester() } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val enabled = steps.indices.filter { steps[it].enabled }
    val metrics = LocalPaneMetrics.current
    val diameter = (metrics.controlHeight - 4.dp).coerceAtLeast(28.dp)
    BoxWithConstraints(modifier) {
        // A wrapped row would suggest a broken or reordered path. Keep one continuous axis.
        val minCell = maxOf(diameter + 32.dp, if (steps.any { it.description != null }) 96.dp else 72.dp)
        val stacked = vertical || maxWidth < minCell * steps.size
        val items: @Composable (Modifier) -> Unit = { cell ->
            steps.forEachIndexed { index, step ->
                val active = index == current
                val status = when {
                    step.status == PaneStepStatus.Auto || step.status == PaneStepStatus.Loading && !active ->
                        if (index < current) PaneStepStatus.Complete else PaneStepStatus.Pending
                    else -> step.status
                }
                val source = remember { MutableInteractionSource() }
                val position = enabled.indexOf(index)
                val state = when {
                    status == PaneStepStatus.Error -> if (english) "Error" else "错误"
                    status == PaneStepStatus.Loading -> if (english) "Loading" else "处理中"
                    status == PaneStepStatus.Complete -> if (english) "Completed" else "已完成"
                    active -> if (english) "Current" else "当前步骤"
                    else -> if (english) "Pending" else "待完成"
                }
                val action = cell.focusRequester(focus[index])
                    .onPreviewKeyEvent { e ->
                        if (!step.enabled || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val previous = if (stacked) Key.DirectionUp else if (rtl) Key.DirectionRight else Key.DirectionLeft
                        val next = if (stacked) Key.DirectionDown else if (rtl) Key.DirectionLeft else Key.DirectionRight
                        val destination = when (e.key) {
                            previous -> enabled.getOrNull(position - 1)
                            next -> enabled.getOrNull(position + 1)
                            Key.MoveHome -> enabled.first()
                            Key.MoveEnd -> enabled.last()
                            else -> return@onPreviewKeyEvent false
                        }
                        if (destination != null && destination != index && focus[destination].requestFocus()) {
                            onSelect(destination)
                        }
                        true
                    }
                    .semantics {
                        contentDescription = "${index + 1} ${step.title}"
                        stateDescription = listOfNotNull("${index + 1} / ${steps.size}", state, step.description)
                            .joinToString(" · ")
                    }
                    .pointerHoverIcon(if (step.enabled) PointerIcon.Hand else PointerIcon.Default)
                    .selectable(active, source, null, step.enabled, Role.Button) { onSelect(index) }
                StepCell(step, index, active, status, source, diameter, stacked, index == steps.lastIndex, action)
            }
        }
        if (stacked) Column { items(Modifier.fillMaxWidth()) }
        else Row(if (constraints.hasBoundedWidth) Modifier.fillMaxWidth() else Modifier.width(minCell * steps.size)) {
            items(Modifier.weight(1f))
        }
    }
}

@Composable
private fun StepCell(
    step: PaneStep, index: Int, active: Boolean, status: PaneStepStatus,
    source: MutableInteractionSource, diameter: Dp, vertical: Boolean, last: Boolean, modifier: Modifier,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val complete = status == PaneStepStatus.Complete
    val error = status == PaneStepStatus.Error
    val reduced = paneReduceMotion()
    val finished = if (complete) 1f else 0f
    val progress = if (reduced || last) null else animateFloatAsState(finished, tween(PaneMotion.Navigation))
    val hovered by source.collectIsHoveredAsState()
    val accent = if (error) colors.danger else colors.accent
    // Measured cells include their own space before the next marker, even with multiline descriptions.
    val path = if (last) modifier else modifier.drawBehind {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val center = (diameter / 2 + 6.dp).toPx()
        val gap = center + 1.dp.toPx()
        val start = if (vertical) Offset(if (rtl) size.width - center else center, center + gap)
            else Offset(size.width / 2 + (if (rtl) -gap else gap), center)
        val length = (if (vertical) size.height else size.width) - gap * 2
        if (length <= 0f) return@drawBehind
        val delta = if (vertical) Offset(0f, length) else Offset(if (rtl) -length else length, 0f)
        val fill = progress?.value ?: finished
        drawLine(colors.line, start, start + delta, 2.dp.toPx(), StrokeCap.Round)
        if (fill > 0f) drawLine(colors.accent, start, start + delta * fill, 2.dp.toPx(), StrokeCap.Round)
    }
    val trigger = path.alpha(if (step.enabled) 1f else .45f).padding(2.dp)
    val indicator: @Composable () -> Unit = {
        StepIndicator(step.icon, index, active, status, source, diameter, hovered && step.enabled)
    }
    val labels: @Composable (Modifier) -> Unit = { slot ->
        Column(slot.clearAndSetSemantics {}, horizontalAlignment = if (vertical) Alignment.Start else Alignment.CenterHorizontally) {
            PaneText(step.title, color = when {
                active || error -> accent
                complete || hovered -> colors.ink
                else -> colors.muted
            }, weight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = if (vertical) Int.MAX_VALUE else 1)
            step.description?.let {
                PaneText(it, color = if (error) colors.danger else colors.muted,
                    size = metrics.caption, maxLines = if (vertical) Int.MAX_VALUE else 2)
            }
        }
    }
    if (vertical) {
        Row(trigger.padding(bottom = if (last) 0.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            indicator()
            labels(Modifier.weight(1f).heightIn(min = diameter + 8.dp).wrapContentHeight())
        }
    } else {
        Column(trigger, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            indicator()
            labels(Modifier.padding(horizontal = 2.dp))
        }
    }
}

@Composable
private fun StepIndicator(
    icon: ImageVector?, index: Int, active: Boolean, status: PaneStepStatus,
    source: MutableInteractionSource, diameter: Dp, hovered: Boolean,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val complete = status == PaneStepStatus.Complete
    val error = status == PaneStepStatus.Error
    val reduced = paneReduceMotion()
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val emphasis = selectionProgress(hovered || focused, PaneMotion.Hover)
    val press = selectionProgress(pressed, PaneMotion.Press)
    val accent = if (error) colors.danger else colors.accent
    val target = when {
        complete -> colors.accent
        error -> lerp(colors.surface, colors.danger, .12f)
        active -> colors.tint
        focused || hovered -> lerp(colors.surface, colors.tint, .55f)
        else -> colors.surface
    }
    val background = if (reduced) target else animateColorAsState(target, tween(PaneMotion.Selection)).value
    val outline = if (complete || active || error) accent else lerp(colors.line, colors.accent, emphasis)
    val shape = RoundedCornerShape(metrics.radius)
    val frame = if (focused) Modifier.border(2.dp, accent, RoundedCornerShape(metrics.radius + 4.dp)) else Modifier
    Box(frame.clearAndSetSemantics {}.padding(4.dp)) {
        Box(Modifier.size(diameter).graphicsLayer {
            val scale = if (reduced) 1f else 1f + .045f * emphasis - .1f * press
            scaleX = scale
            scaleY = scale
        }.background(background, shape).border(1.dp, outline, shape), contentAlignment = Alignment.Center) {
            val tint = if (active || error || hovered) accent else colors.muted
            val done = selectionProgress(complete)
            if (done < 1f) Box(Modifier.alpha(1f - done)) {
                when {
                    error -> PaneIcon(PaneIcons.Alert, size = 18.dp, tint = accent)
                    status == PaneStepStatus.Loading && reduced -> CircularProgressIndicator(
                        progress = { .65f }, modifier = Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                    status == PaneStepStatus.Loading -> CircularProgressIndicator(
                        Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                    icon != null -> PaneIcon(icon, size = 18.dp, tint = tint)
                    else -> PaneText((index + 1).toString(), color = tint, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            if (done > 0f) PaneIcon(PaneIcons.Check, Modifier.graphicsLayer {
                alpha = done
                scaleX = .65f + .35f * done
                scaleY = scaleX
            }, size = 18.dp, tint = colors.onAccent)
        }
    }
}
