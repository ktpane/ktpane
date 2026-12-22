package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

data class PaneLinkMetadata(val title: String? = null, val description: String? = null, val image: String? = null)

@Composable
private fun LinkGlobe() {
    val color = LocalPaneColors.current.muted.copy(alpha = .7f)
    Canvas(Modifier.size(26.dp)) {
        val stroke = Stroke(1.6.dp.toPx())
        drawCircle(color, style = stroke)
        drawOval(color, topLeft = center.copy(y = 0f, x = size.width * .29f),
            size = size.copy(width = size.width * .42f), style = stroke)
        drawLine(color, center.copy(x = 0f), center.copy(x = size.width), stroke.width)
    }
}

/**
 * Fetch once on approaching the viewport. Remove the call when previews
 * are forbidden. Change [providerKey] whenever the provider or scope changes.
 * The app owns metadata access and navigation. A null [onOpen] is read-only.
 */
@Composable
fun PaneLinkPreview(
    url: String,
    modifier: Modifier = Modifier,
    providerKey: Any = Unit,
    allowedOrigins: List<String> = emptyList(),
    preload: Dp = 400.dp,
    onOpen: ((String) -> Unit)? = null,
    load: suspend (String) -> PaneLinkMetadata,
) {
    require(paneWebLink(url))
    require(preload.value.isFinite() && preload >= 0.dp)
    key(url, providerKey) {
        val c = LocalPaneColors.current
        val shape = RoundedCornerShape(12.dp)
        val height = LocalWindowInfo.current.containerSize.height
        val margin = with(LocalDensity.current) { preload.toPx() }
        var top by remember { mutableStateOf<Float?>(null) }
        var bottom by remember { mutableFloatStateOf(0f) }
        var near by remember { mutableStateOf(false) }
        var info by remember { mutableStateOf<PaneLinkMetadata?>(null) }
        val loader by rememberUpdatedState(load)
        if (!near && height > 0 && (top ?: Float.MAX_VALUE) < height + margin && bottom > -margin) {
            SideEffect { near = true }
        }
        if (near) LaunchedEffect(Unit) {
            val result = try { loader(url) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { PaneLinkMetadata() }
            ensureActive()
            info = result
        }
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val hover by source.collectIsHoveredAsState()
        val bg = if (hover && onOpen != null) c.tint else c.surface
        val fill = if (paneReduceMotion()) bg else animateColorAsState(bg, tween(PaneMotion.Hover)).value
        val host = url.substringAfter("://").takeWhile { it !in "/?#" }.removePrefix("www.")
        val display = url.substringAfter("://").take(72)
        val metadata = info
        val title = metadata?.title?.takeIf { it.isNotBlank() } ?: host
        BoxWithConstraints(modifier.fillMaxWidth().then(if (near) Modifier else Modifier.onGloballyPositioned {
            val y = it.positionInWindow().y
            top = y
            bottom = y + it.size.height
        }).clip(shape).background(fill).border(if (focused) 2.dp else 1.dp,
            if (focused) c.accent else c.line, shape)
            .then(if (onOpen == null) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand)
                .clickable(source, null, role = Role.Button, onClickLabel = url) { onOpen(url) })) {
            val wide = maxWidth >= 448.dp
            val thumbnail = maxWidth >= 240.dp
            val h = if (wide) 128.dp else if (thumbnail) 112.dp else 96.dp
            val ratio = if (wide) 1.91f else 1f
            Row(Modifier.fillMaxWidth().height(h), verticalAlignment = Alignment.CenterVertically) {
                if (thumbnail) Box(Modifier.width(h * ratio).fillMaxHeight().background(c.canvas),
                    contentAlignment = Alignment.Center) {
                    val image = metadata?.image
                    when {
                        metadata == null -> PaneSkeleton(Modifier.padding(12.dp), 1, animated = near)
                        image.isNullOrBlank() -> LinkGlobe()
                        else -> PaneAsyncImage(image to allowedOrigins, ratio,
                            load = { loadPicture(image, it.width, allowedOrigins) },
                            modifier = Modifier.fillMaxSize(), failure = { _, _ -> LinkGlobe() }) {
                            Image(it.bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = if (thumbnail) 12.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaneText(host, Modifier.weight(1f, fill = false), c.muted, 12.sp, maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        PaneIcon(PaneIcons.ArrowUpRight, size = 13.dp, tint = c.muted)
                    }
                    if (metadata == null) PaneSkeleton(lines = 2, animated = near)
                    else {
                        PaneText(title, weight = FontWeight.SemiBold, size = 14.sp, maxLines = if (wide) 2 else 1)
                        PaneText(metadata.description?.takeIf { it.isNotBlank() } ?: display,
                            color = c.muted, size = 12.sp, maxLines = 2)
                    }
                }
            }
        }
    }
}
