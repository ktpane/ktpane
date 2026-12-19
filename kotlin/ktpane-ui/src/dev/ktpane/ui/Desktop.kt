package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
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
    val Refresh by lazy {
        symbol("Refresh") {
            moveTo(20f, 9f)
            arcTo(8.5f, 8.5f, 0f, true, false, 20f, 15f)
            moveTo(20f, 4f)
            lineTo(20f, 9f)
            lineTo(15f, 9f)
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
    require(label.isNotBlank())
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val available = enabled && !busy
    val dimension = maxOf(metrics.controlHeight, 36.dp)
    val status = if (busy) "$label · $busyLabel" else label
    PaneTooltip(status) {
        Box(modifier.size(dimension).controlFrame(source, enabled = available || busy)
            .alpha(if (pressed) .68f else 1f)
            .semantics {
                contentDescription = label
                if (busy) {
                    stateDescription = busyLabel
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                }
            }
            .clickable(source, null, enabled = available, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(
                Modifier.size(18.dp).clearAndSetSemantics {}, color = colors.accent, strokeWidth = 2.dp
            ) else PaneIcon(icon)
        }
    }
}
