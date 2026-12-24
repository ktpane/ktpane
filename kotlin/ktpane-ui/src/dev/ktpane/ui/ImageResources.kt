@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.io.encoding.Base64
import kotlin.js.*
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.skia.Image as SkImage

private external interface Raster : JsAny {
    val ready: Promise<JsString>
    val naturalWidth: Int
    val naturalHeight: Int
    fun dispose()
}
private external interface Images : JsAny {
    fun acquire(source: String, width: Int, origins: JsArray<JsString>): Raster
}
private fun images(): Promise<Images> = js("window.ktpaneMedia()")

internal class LoadedPicture(val bitmap: ImageBitmap, val naturalSize: IntSize)

// Preview, inline and full-screen rendering all use the same policy and lease.
// The original dimensions come from the same decode, without a second probe.
internal suspend fun loadPicture(source: String, width: Int, allowedOrigins: List<String>): LoadedPicture {
    val origins = JsArray<JsString>()
    allowedOrigins.forEachIndexed { index, origin -> origins[index] = origin.toJsString() }
    val bridge = images().await()
    currentCoroutineContext().ensureActive()
    try {
        val lease = bridge.acquire(source, width, origins)
        try {
            val result = lease.ready.await()
            currentCoroutineContext().ensureActive()
            val bitmap = SkImage.makeFromEncoded(Base64.decode(result.toString())).toComposeImageBitmap()
            return LoadedPicture(bitmap, IntSize(lease.naturalWidth, lease.naturalHeight))
        } finally {
            lease.dispose()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // A JS error can be thrown synchronously by the policy or reject ready.
        throw IllegalStateException("图片加载失败", e)
    }
}

/** By default only app resources and live file leases can load. Each remote
 * HTTPS origin must be in [allowedOrigins] and permitted by the host CSP. */
@Composable
fun PaneResourceImage(
    source: String,
    description: String,
    modifier: Modifier = Modifier,
    ratio: Float = 1f,
    scale: ContentScale = ContentScale.Fit,
    allowedOrigins: List<String> = emptyList(),
) {
    ResourceImage(source, description, modifier, ratio, scale, allowedOrigins)
}

@Composable
private fun ResourceImage(
    source: String,
    description: String,
    modifier: Modifier,
    ratio: Float,
    scale: ContentScale,
    allowedOrigins: List<String>,
    onBitmap: ((IntSize) -> Unit)? = null,
) {
    val scope = allowedOrigins.toList()
    PaneAsyncImage(source to scope, ratio, load = { size ->
        loadPicture(source, size.width, scope)
    }, modifier = modifier, placeholder = {
        if (description.isNotBlank()) PaneText(description, color = LocalPaneColors.current.muted, maxLines = 1)
    }) { image ->
        if (onBitmap != null) SideEffect { onBitmap(IntSize(image.bitmap.width, image.bitmap.height)) }
        Image(image.bitmap, description, Modifier.fillMaxSize(), contentScale = scale)
    }
}

/**
 * A circular portrait with the same origin checks and cancellable leases as
 * [PaneResourceImage]. Use a stable [identity] independent of the visible [name].
 * A null or blank [source] skips the loader. Missing, denied and broken images
 * all use [fallback], by default a gradient seeded by the identity.
 *
 * [placeholder] is displayed only while the image loads. Both slots are clipped
 * to the circle and share the avatar's accessible name. To hide the entire slot,
 * including its layout space, omit the avatar from composition.
 */
@Composable
fun PaneResourceAvatar(
    identity: String,
    name: String,
    source: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    allowedOrigins: List<String> = emptyList(),
    placeholder: (@Composable BoxScope.() -> Unit)? = null,
    fallback: (@Composable BoxScope.() -> Unit)? = null,
) {
    require(identity.isNotBlank())
    require(size.value.isFinite())
    PaneAvatar(name, modifier, size) {
        if (source.isNullOrBlank()) {
            key(identity) { AvatarFallback(identity, fallback) }
        } else {
            val origins = allowedOrigins.toList()
            PaneAsyncImage(
                resourceKey = Triple(identity, source, origins),
                ratio = 1f,
                load = { loadPicture(source, it.width, origins) },
                modifier = Modifier.fillMaxSize(),
                placeholder = {
                    if (placeholder != null) placeholder()
                    else Spacer(Modifier.matchParentSize().background(LocalPaneColors.current.line))
                },
                failure = { _, _ -> AvatarFallback(identity, fallback) },
            ) { image ->
                Image(image.bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
private fun BoxScope.AvatarFallback(identity: String, content: (@Composable BoxScope.() -> Unit)?) {
    if (content != null) {
        content()
        return
    }
    Spacer(Modifier.matchParentSize().drawWithCache {
        val random = Random(identity.hashCode())
        val hue = random.nextFloat() * 360f
        val base = Color.hsl(hue, .62f, .45f)
        val spots = List(3) { i ->
            val tint = Color.hsl((hue + 60f + i * 110f) % 360f, .75f, .68f)
            Brush.radialGradient(
                listOf(tint, tint.copy(alpha = 0f)),
                center = Offset(size.width * random.nextFloat(), size.height * random.nextFloat()),
                radius = size.minDimension.coerceAtLeast(1f) * .72f,
            )
        }
        onDrawBehind {
            drawRect(base)
            spots.forEach { drawRect(it) }
        }
    })
}

/** Supply a width/height ratio when metadata is available. A picture without
 * metadata reserves a square in a viewer until its natural size is known. */
data class PanePicture(
    val source: String,
    val description: String,
    val ratio: Float,
    val hasRatio: Boolean = true,
) {
    constructor(source: String, description: String) : this(source, description, 1f, false)
    init { require(source.isNotBlank() && ratio.isFinite() && ratio > 0) }
}

private class PictureTransform {
    var zoom by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set
    private var viewport = IntSize.Zero
    private var bitmap = IntSize.Zero

    fun fit(viewport: IntSize, bitmap: IntSize) {
        this.viewport = viewport
        this.bitmap = bitmap
        adjust()
    }

    // Bound pan by the actual fitted image, excluding its letterbox margins.
    // Recompute after a zoom-out, resize or decode as well as after a drag.
    fun adjust(scale: Float = zoom, delta: Offset = Offset.Zero) {
        zoom = scale.coerceIn(1f, 5f)
        if (zoom == 1f || bitmap.width == 0 || bitmap.height == 0) {
            pan = Offset.Zero
            return
        }
        val fit = minOf(viewport.width.toFloat() / bitmap.width, viewport.height.toFloat() / bitmap.height)
        val x = ((bitmap.width * fit * zoom - viewport.width) / 2f).coerceAtLeast(0f)
        val y = ((bitmap.height * fit * zoom - viewport.height) / 2f).coerceAtLeast(0f)
        pan = Offset((pan.x + delta.x).coerceIn(-x, x), (pan.y + delta.y).coerceIn(-y, y))
    }
}

/** Hoisted selection. Each selection starts centered at 100%. [loop] wraps
 * buttons and keyboard navigation. With [panOnZoom] enabled, arrow keys pan
 * the zoomed image instead, even when the requested axis is already at its limit.
 * Keep the trigger composed for focus restoration on dismissal. */
@Composable
fun PaneImageViewer(
    items: List<PanePicture>,
    index: Int,
    onIndexChange: (Int) -> Unit,
    onDismissRequest: () -> Unit,
    returnFocus: FocusRequester? = null,
    allowedOrigins: List<String> = emptyList(),
    loop: Boolean = false,
    panOnZoom: Boolean = false,
) {
    val item = items.getOrNull(index)
    if (item == null) {
        // Never silently return with an out-of-range or emptied list: the caller
        // still holds its open state. Ask it to close instead.
        LaunchedEffect(items.size, index) { onDismissRequest() }
        return
    }
    val focus = remember { FocusRequester() }
    val transform = remember(item.source, index) { PictureTransform() }
    val step = with(LocalDensity.current) { 50.dp.toPx() }
    val wrap = loop && items.size > 1
    fun move(delta: Int) {
        val target = index + delta
        if (target in items.indices) onIndexChange(target)
        else if (wrap) onIndexChange(if (delta > 0) 0 else items.lastIndex)
    }
    val trigger by rememberUpdatedState(returnFocus)
    DisposableEffect(Unit) {
        onDispose {
            // An enclosing list or policy update may also remove the origin.
            try { trigger?.requestFocus() } catch (_: IllegalStateException) { }
        }
    }
    Dialog(onDismissRequest = onDismissRequest, properties = panelDialogProperties()) {
        val colors = LocalPaneColors.current
        Column(Modifier.fillMaxSize().background(colors.surface)
            .onPreviewKeyEvent {
                if (!it.isPaneKeyDown()) return@onPreviewKeyEvent false
                if (panOnZoom && transform.zoom > 1f) {
                    val delta = when (it.key) {
                        Key.DirectionLeft -> Offset(step, 0f)
                        Key.DirectionRight -> Offset(-step, 0f)
                        Key.DirectionUp -> Offset(0f, step)
                        Key.DirectionDown -> Offset(0f, -step)
                        else -> null
                    }
                    if (delta != null) {
                        transform.adjust(delta = delta)
                        return@onPreviewKeyEvent true
                    }
                }
                when (it.key) {
                    Key.DirectionLeft -> move(-1)
                    Key.DirectionRight -> move(1)
                    Key.Escape -> onDismissRequest()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }.focusRequester(focus).focusable().padding(12.dp)) {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText(item.description, Modifier.weight(1f), maxLines = 1)
                PaneText("${index + 1} / ${items.size}", color = colors.muted)
                PaneIconButton(PaneIcons.Close, "关闭图片", onClick = onDismissRequest)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(colors.canvas)
                .pointerInput(transform) {
                    detectTransformGestures { _, delta, factor, _ ->
                        transform.adjust(transform.zoom * factor, delta)
                    }
                }, contentAlignment = Alignment.Center) {
                // This is a fixed viewport. Let ContentScale.Fit place the
                // natural bitmap inside it, even when metadata is unavailable.
                if (constraints.maxWidth < 1 || constraints.maxHeight < 1) return@BoxWithConstraints
                val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
                ResourceImage(item.source, item.description, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = transform.zoom
                    scaleY = transform.zoom
                    translationX = transform.pan.x
                    translationY = transform.pan.y
                }, viewport.width.toFloat() / viewport.height, ContentScale.Fit, allowedOrigins) {
                    transform.fit(viewport, it)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                val zoom = transform.zoom
                PaneIconButton(PaneIcons.Back, "上一张", enabled = wrap || index > 0) { move(-1) }
                PaneButton("缩小", enabled = zoom > 1f, style = PaneButtonStyle.Quiet) { transform.adjust(zoom / 1.5f) }
                PaneButton("${(zoom * 100).toInt()}%", style = PaneButtonStyle.Secondary) { transform.adjust(1f) }
                PaneButton("放大", enabled = zoom < 5f, style = PaneButtonStyle.Quiet) { transform.adjust(zoom * 1.5f) }
                PaneIconButton(PaneIcons.Forward, "下一张", enabled = wrap || index < items.lastIndex) { move(1) }
            }
        }
    }
}
