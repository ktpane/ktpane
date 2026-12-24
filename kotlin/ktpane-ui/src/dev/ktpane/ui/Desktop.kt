package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** In a narrow panel the actions move below the heading and wrap independently. */
@Composable
fun PanePageHeader(
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    compactAt: Dp = 440.dp,
    actions: @Composable () -> Unit = {},
) {
    require(compactAt > 0.dp)
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val heading: @Composable (Modifier) -> Unit = { layout ->
        Column(layout, verticalArrangement = Arrangement.spacedBy(metrics.gap / 2)) {
            PaneText(title, Modifier.semantics { heading() }, size = metrics.title, weight = FontWeight.Bold)
            if (subtitle.isNotBlank()) PaneText(subtitle, color = colors.muted)
        }
    }
    val tools: @Composable (Modifier) -> Unit = { layout ->
        FlowRow(layout, horizontalArrangement = Arrangement.spacedBy(metrics.gap),
            verticalArrangement = Arrangement.spacedBy(metrics.gap)) { actions() }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        if (width < compactAt || !constraints.hasBoundedWidth) {
            Column(verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
                heading(Modifier)
                tools(Modifier)
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.gap * 2)) {
                heading(Modifier.weight(1f))
                tools(Modifier.widthIn(max = width * .52f))
            }
        }
    }
}

/** The leading and trailing groups follow the layout direction. Unknown progress is omitted. */
@Composable
fun PaneStatusBar(
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    trailing: @Composable () -> Unit = {},
) {
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    Column(modifier.fillMaxWidth().background(colors.surface)) {
        PaneSeparator()
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = metrics.gap + 4.dp, vertical = metrics.gap),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
            FlowRow(Modifier.padding(end = metrics.gap), horizontalArrangement = Arrangement.spacedBy(metrics.gap),
                verticalArrangement = Arrangement.spacedBy(metrics.gap)) { leading() }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(metrics.gap),
                verticalArrangement = Arrangement.spacedBy(metrics.gap)) { trailing() }
        }
        if (progress != null && progress.isFinite()) PaneProgress(progress.coerceIn(0f, 1f))
    }
}

/** A small, offline collection of stroke icons. Callers can also supply their own ImageVector. */
object PaneIcons {
    private fun symbol(name: String, rtl: Boolean = false, draw: PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = rtl).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
        }.build()

    val Back by lazy {
        symbol("Back", rtl = true) {
            moveTo(20f, 12f)
            lineTo(4f, 12f)
            moveTo(11f, 5f)
            lineTo(4f, 12f)
            lineTo(11f, 19f)
        }
    }
    val Forward by lazy {
        symbol("Forward", rtl = true) {
            moveTo(4f, 12f)
            lineTo(20f, 12f)
            moveTo(13f, 5f)
            lineTo(20f, 12f)
            lineTo(13f, 19f)
        }
    }
    val Add by lazy {
        symbol("Add") {
            moveTo(5f, 12f)
            lineTo(19f, 12f)
            moveTo(12f, 5f)
            lineTo(12f, 19f)
        }
    }
    val Close by lazy {
        symbol("Close") {
            moveTo(5f, 5f)
            lineTo(19f, 19f)
            moveTo(5f, 19f)
            lineTo(19f, 5f)
        }
    }
    val Check by lazy {
        symbol("Check") {
            moveTo(4f, 12f)
            lineTo(10f, 18f)
            lineTo(20f, 6f)
        }
    }
    val Search by lazy {
        symbol("Search") {
            moveTo(17f, 10f)
            arcTo(7f, 7f, 0f, true, true, 3f, 10f)
            arcTo(7f, 7f, 0f, true, true, 17f, 10f)
            moveTo(15f, 15f)
            lineTo(21f, 21f)
        }
    }
    val Smile by lazy {
        symbol("Smile") {
            moveTo(21f, 12f)
            arcTo(9f, 9f, 0f, true, true, 3f, 12f)
            arcTo(9f, 9f, 0f, true, true, 21f, 12f)
            moveTo(9f, 9.5f)
            lineTo(9f, 9.6f)
            moveTo(15f, 9.5f)
            lineTo(15f, 9.6f)
            moveTo(8.5f, 14f)
            curveTo(10f, 16.5f, 14f, 16.5f, 15.5f, 14f)
        }
    }
    val Refresh by lazy {
        symbol("Refresh") {
            moveTo(20f, 9f)
            arcTo(8.5f, 8.5f, 0f, true, false, 20f, 15f)
            moveTo(20f, 4f)
            lineTo(20f, 9f)
            lineTo(15f, 9f)
        }
    }
    val Up by lazy {
        symbol("Up") {
            moveTo(12f, 20f)
            lineTo(12f, 4f)
            moveTo(5f, 11f)
            lineTo(12f, 4f)
            lineTo(19f, 11f)
        }
    }
    val Down by lazy {
        symbol("Down") {
            moveTo(12f, 4f)
            lineTo(12f, 20f)
            moveTo(5f, 13f)
            lineTo(12f, 20f)
            lineTo(19f, 13f)
        }
    }
    val Alert by lazy {
        symbol("Alert") {
            moveTo(10.3f, 4f)
            curveTo(11.1f, 2.6f, 12.9f, 2.6f, 13.7f, 4f)
            lineTo(22f, 18f)
            curveTo(22.8f, 19.4f, 21.9f, 21f, 20.2f, 21f)
            lineTo(3.8f, 21f)
            curveTo(2.1f, 21f, 1.2f, 19.4f, 2f, 18f)
            close()
            moveTo(12f, 9f)
            lineTo(12f, 13f)
            moveTo(12f, 17f)
            lineTo(12f, 17.1f)
        }
    }
    val ArrowUpRight by lazy {
        symbol("ArrowUpRight") {
            moveTo(5f, 19f)
            lineTo(19f, 5f)
            moveTo(6f, 5f)
            lineTo(19f, 5f)
            lineTo(19f, 18f)
        }
    }
    val ArrowDownRight by lazy {
        symbol("ArrowDownRight") {
            moveTo(5f, 5f)
            lineTo(19f, 19f)
            moveTo(6f, 19f)
            lineTo(19f, 19f)
            lineTo(19f, 6f)
        }
    }
    val Sparkles by lazy {
        symbol("Sparkles") {
            moveTo(10f, 3f)
            curveTo(11.5f, 10f, 12f, 11f, 19f, 12.5f)
            curveTo(12f, 14f, 11.5f, 15f, 10f, 22f)
            curveTo(8.5f, 15f, 8f, 14f, 1.5f, 12.5f)
            curveTo(8f, 11f, 8.5f, 10f, 10f, 3f)
            close()
            moveTo(19f, 2f)
            lineTo(19f, 8f)
            moveTo(16f, 5f)
            lineTo(22f, 5f)
        }
    }
    val Document by lazy {
        symbol("Document") {
            moveTo(5f, 2f)
            lineTo(14f, 2f)
            lineTo(19f, 7f)
            lineTo(19f, 22f)
            lineTo(5f, 22f)
            close()
            moveTo(14f, 2f)
            lineTo(14f, 7f)
            lineTo(19f, 7f)
            moveTo(9f, 12f)
            lineTo(15f, 12f)
            moveTo(9f, 16f)
            lineTo(13f, 16f)
        }
    }
    val People by lazy {
        symbol("People") {
            moveTo(5.5f, 8f)
            curveTo(5.5f, 3.3f, 12.5f, 3.3f, 12.5f, 8f)
            curveTo(12.5f, 12.7f, 5.5f, 12.7f, 5.5f, 8f)
            close()
            moveTo(2f, 19.5f)
            curveTo(2.5f, 12f, 15.5f, 12f, 16f, 19.5f)
            moveTo(16f, 5f)
            curveTo(20f, 5.4f, 20f, 11f, 16f, 11.5f)
            moveTo(18f, 14.8f)
            curveTo(20.6f, 15.6f, 21.7f, 17f, 22f, 19.5f)
        }
    }
    val Inbox by lazy {
        symbol("Inbox") {
            moveTo(3f, 13f)
            lineTo(7f, 5f)
            lineTo(17f, 5f)
            lineTo(21f, 13f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            moveTo(3f, 13f)
            lineTo(9f, 13f)
            curveTo(9f, 17f, 15f, 17f, 15f, 13f)
            lineTo(21f, 13f)
        }
    }
    val Star by lazy {
        symbol("Star") {
            moveTo(12f, 2.5f)
            lineTo(15f, 8.7f)
            lineTo(22f, 9.6f)
            lineTo(17f, 14.5f)
            lineTo(18.2f, 21.4f)
            lineTo(12f, 18f)
            lineTo(5.8f, 21.4f)
            lineTo(7f, 14.5f)
            lineTo(2f, 9.6f)
            lineTo(9f, 8.7f)
            close()
        }
    }
    val PanelLeft by lazy {
        symbol("PanelLeft", rtl = true) {
            moveTo(5f, 4f)
            lineTo(19f, 4f)
            curveTo(20.2f, 4f, 21f, 4.8f, 21f, 6f)
            lineTo(21f, 18f)
            curveTo(21f, 19.2f, 20.2f, 20f, 19f, 20f)
            lineTo(5f, 20f)
            curveTo(3.8f, 20f, 3f, 19.2f, 3f, 18f)
            lineTo(3f, 6f)
            curveTo(3f, 4.8f, 3.8f, 4f, 5f, 4f)
            close()
            moveTo(9f, 4f)
            lineTo(9f, 20f)
        }
    }
    val Filter by lazy {
        symbol("Filter") {
            moveTo(3f, 5f)
            lineTo(21f, 5f)
            lineTo(14f, 13f)
            lineTo(14f, 18f)
            lineTo(10f, 20f)
            lineTo(10f, 13f)
            close()
        }
    }
    val Edit by lazy {
        symbol("Edit") {
            moveTo(4f, 16f)
            lineTo(16f, 4f)
            lineTo(20f, 8f)
            lineTo(8f, 20f)
            lineTo(4f, 20f)
            close()
            moveTo(13f, 7f)
            lineTo(17f, 11f)
        }
    }
}

/** The hit target owns the origin. Draw the vector about that same centre at any density. */
@Composable
internal fun CenteredGlyph(
    icon: ImageVector, tint: Color, diameter: Dp, modifier: Modifier, scale: Float = 1f,
) {
    val painter = rememberVectorPainter(icon)
    val filter = remember(tint) { ColorFilter.tint(tint) }
    Canvas(modifier) {
        val side = minOf(size.minDimension, diameter.toPx()) * scale
        if (side > 0f) translate(center.x - side / 2, center.y - side / 2) {
            with(painter) { draw(Size(side, side), colorFilter = filter) }
        }
    }
}

@Composable
fun PaneIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    description: String? = null,
    size: Dp = 20.dp,
    tint: Color = LocalPaneColors.current.ink,
) {
    require(size > 0.dp && size.value.isFinite())
    Icon(icon, contentDescription = description, modifier = modifier.size(size), tint = tint)
}

/** A named button with one focus target. Decorative glyphs never duplicate the accessible label. */
@Composable
fun PaneIconButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    busyLabel: String = "处理中",
    onClick: () -> Unit,
) {
    IconControl(icon, label, modifier, enabled, busy, busyLabel, null, Color.Unspecified, onClick)
}

/** The caller owns the committed value. Pending work disables input without changing [checked]. */
@Composable
fun PaneIconToggle(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    checkedIcon: ImageVector = icon,
    checkedLabel: String = label,
    checkedTint: Color = LocalPaneColors.current.accent,
    enabled: Boolean = true,
    busy: Boolean = false,
    busyLabel: String = "处理中",
    onCheckedChange: (Boolean) -> Unit,
) {
    require(label.isNotBlank() && checkedLabel.isNotBlank())
    IconControl(if (checked) checkedIcon else icon, if (checked) checkedLabel else label,
        modifier, enabled, busy, busyLabel, checked, checkedTint) { onCheckedChange(!checked) }
}

@Composable
private fun IconControl(
    icon: ImageVector, label: String, modifier: Modifier, enabled: Boolean, busy: Boolean,
    busyLabel: String, checked: Boolean?, checkedTint: Color, onClick: () -> Unit,
) {
    require(label.isNotBlank())
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val available = enabled && !busy
    val push = selectionProgress(pressed && available, PaneMotion.Press)
    val dimension = maxOf(metrics.controlHeight, 36.dp)
    val status = if (busy) "$label · $busyLabel" else label
    val action = if (checked == null) {
        Modifier.clickable(source, null, enabled = available, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(checked, source, null, enabled = available, role = Role.Button) { onClick() }
    }
    PaneTooltip(status) {
        Box(modifier.size(dimension).controlFrame(source, enabled = available || busy)
            .pointerHoverIcon(if (available) PointerIcon.Hand else PointerIcon.Default)
            .alpha(1f - .24f * push)
            .semantics {
                contentDescription = label
                if (busy) {
                    stateDescription = busyLabel
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }
            }
            .then(action),
            contentAlignment = Alignment.Center) {
            when {
                busy && paneReduceMotion() -> CircularProgressIndicator(
                    progress = { .65f }, modifier = Modifier.size(18.dp).clearAndSetSemantics {},
                    color = colors.accent, strokeWidth = 2.dp
                )
                busy -> CircularProgressIndicator(
                    Modifier.size(18.dp).clearAndSetSemantics {}, color = colors.accent, strokeWidth = 2.dp
                )
                else -> CenteredGlyph(icon, if (checked == true) checkedTint else colors.ink, 20.dp, Modifier.matchParentSize(), 1f - .10f * push)
            }
        }
    }
}
