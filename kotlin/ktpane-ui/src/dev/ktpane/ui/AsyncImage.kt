package dev.ktpane.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

/**
 * Reserve [ratio] before a local or remote resource is available. The loader runs
 * in the composition's scope and receives the target pixel size. Include the
 * resource version and access scope in [resourceKey]. No network or file access
 * is implied. Only visible content should hold decoded resources.
 */
@Composable
fun <T : Any> PaneAsyncImage(
    resourceKey: Any,
    ratio: Float,
    load: suspend (IntSize) -> T,
    modifier: Modifier = Modifier,
    placeholder: @Composable BoxScope.() -> Unit = {},
    failure: @Composable BoxScope.(Throwable, retry: () -> Unit) -> Unit = { _, retry ->
        PaneButton("重新加载", style = PaneButtonStyle.Secondary, onClick = retry)
    },
    content: @Composable BoxScope.(T) -> Unit,
) {
    require(ratio.isFinite() && ratio > 0f)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val loader by rememberUpdatedState(load)
    val reduced = paneReduceMotion()
    Box(modifier.aspectRatio(ratio).onSizeChanged { size = it }.clipToBounds()
        .background(LocalPaneColors.current.canvas), contentAlignment = Alignment.Center) {
        // A resize may keep the old resolution, but a list-row reuse must
        // immediately drop the previous image, even if its load completes late.
        key(resourceKey) {
            var image by remember { mutableStateOf<T?>(null) }
            var error by remember { mutableStateOf<Throwable?>(null) }
            var attempt by remember { mutableIntStateOf(0) }
            val opacity = remember { Animatable(0f) }
            // Measurement can change size after composition but before this
            // effect starts. Always use the snapshot that actually keyed it.
            val target = size
            LaunchedEffect(target, attempt) {
                if (target.width <= 0 || target.height <= 0) return@LaunchedEffect
                error = null
                try {
                    val ready = loader(target)
                    ensureActive()
                    image = ready
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    ensureActive()
                    error = e
                }
            }
            val loaded = image
            val failed = error
            if (loaded == null) {
                // A failed request must retire its loading slot, including any
                // animation or effects owned by a custom placeholder.
                if (failed == null) placeholder()
            } else {
                LaunchedEffect(reduced) {
                    if (reduced) opacity.snapTo(1f)
                    else opacity.animateTo(1f, tween(PaneMotion.Selection))
                }
                Box(Modifier.matchParentSize().graphicsLayer { alpha = opacity.value },
                    contentAlignment = Alignment.Center) { content(loaded) }
            }
            if (failed != null) failure(failed) { error = null; attempt++ }
        }
    }
}
