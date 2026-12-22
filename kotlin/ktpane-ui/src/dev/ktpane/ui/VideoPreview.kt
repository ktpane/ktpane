@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.io.encoding.Base64
import kotlin.js.*
import kotlinx.coroutines.*
import org.jetbrains.skia.Image as SkImage

private external interface VideoBridge : JsAny {
    fun openVideo(
        source: String, frame: (String) -> Unit,
        status: (Double, Double, Boolean, Boolean, Double) -> Unit, failure: (String) -> Unit,
        origins: JsArray<JsString>,
    ): Control
}

private external interface Control : JsAny {
    val naturalWidth: Int
    val naturalHeight: Int
    fun update(fullyVisible: Boolean, intersects: Boolean, autoplay: Boolean, loop: Boolean)
    fun pause()
    fun play()
    fun seek(seconds: Double)
    fun mute(value: Boolean)
    fun rate(value: Double)
    fun dispose()
}
private fun media(): Promise<VideoBridge> = js("window.ktpaneMedia()")

@Stable
private class ClipSession {
    var control: Control? by mutableStateOf(null)
        private set
    var error by mutableStateOf<String?>(null)
    var frame by mutableStateOf<ImageBitmap?>(null)
    var dimensions by mutableStateOf(IntSize.Zero)
    var playing by mutableStateOf(false)
    var muted by mutableStateOf(true)
    var speed by mutableDoubleStateOf(1.0)
    var position by mutableDoubleStateOf(0.0)
    var duration by mutableDoubleStateOf(0.0)
    val ready get() = duration > 0 && error == null

    fun toggle() {
        if (ready) {
            if (playing) control?.pause() else control?.play()
        }
    }

    private fun status(time: Double, length: Double, running: Boolean, silent: Boolean, rate: Double) {
        position = time.takeIf { it.isFinite() } ?: 0.0
        duration = length.takeIf { it.isFinite() } ?: 0.0
        playing = running
        muted = silent
        speed = rate
        val player = control ?: return
        if (player.naturalWidth > 0 && player.naturalHeight > 0) {
            dimensions = IntSize(player.naturalWidth, player.naturalHeight)
        }
    }

    suspend fun open(source: String, origins: List<String>) {
        try {
            val raw = JsArray<JsString>()
            origins.forEachIndexed { i, origin -> raw[i] = origin.toJsString() }
            val bridge = media().await()
            currentCoroutineContext().ensureActive()
            val player = bridge.openVideo(source, { data ->
                frame = SkImage.makeFromEncoded(Base64.decode(data)).toComposeImageBitmap()
            }, ::status, { error = it }, raw)
            control = player
            try { awaitCancellation() } finally {
                control = null
                player.dispose()
                frame = null
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) { error = "无法打开视频" }
    }
}

private data class ClipBounds(val size: IntSize, val full: Boolean, val intersects: Boolean)

private fun LayoutCoordinates.clipBounds(window: IntSize): ClipBounds {
    // boundsInWindow includes clipping from nested scroll containers. Also
    // intersect the real window in case the root itself is taller than it.
    val bounds = boundsInWindow()
    val w = minOf(bounds.right, window.width.toFloat()) - maxOf(bounds.left, 0f)
    val h = minOf(bounds.bottom, window.height.toFloat()) - maxOf(bounds.top, 0f)
    val visible = w > 0 && h > 0
    return ClipBounds(size, visible && w >= size.width - .5f && h >= size.height - .5f, visible)
}

/**
 * Short-clip preview drawn inside Compose, including controls and focus targets.
 * [allowedOrigins] authorizes explicit HTTPS origins subject to the host CSP.
 * Muted by default. [autoplay] requests playback only after full visibility,
 * and [loop] repeats the clip. Neither option remounts the decoder.
 * [failure] replaces the failed player with caller-owned recovery UI.
 * Its retry starts a new session and retires callbacks from the old one.
 * Hidden clips pause, removal releases the decoder and its object URL.
 */
@Composable
fun PaneVideoPreview(
    source: String,
    description: String,
    modifier: Modifier = Modifier,
    allowedOrigins: List<String> = emptyList(),
    autoplay: Boolean = false,
    loop: Boolean = false,
    failure: (@Composable (message: String, retry: () -> Unit) -> Unit)? = null,
) {
    val origins = allowedOrigins.toList()
    var attempt by remember(source, origins) { mutableIntStateOf(0) }
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    key(source, origins, attempt) {
        val session = remember { ClipSession() }
        var bounds by remember { mutableStateOf<ClipBounds?>(null) }
        val error = session.error
        if (failure != null && error != null) {
            Box(modifier) { failure(error) { attempt++ } }
        } else {
            LaunchedEffect(session) { session.open(source, origins) }
            BoxWithConstraints(modifier) {
                val dims = session.dimensions
                val aspect = if (dims == IntSize.Zero) 16f / 9f else dims.width.toFloat() / dims.height
                val cap = with(density) { window.height.toDp() } * if (aspect < 1f) .7f else .6f
                val height = minOf(maxWidth / aspect, cap, maxHeight).coerceAtLeast(1.dp)
                val width = (height * aspect).coerceAtLeast(1.dp)
                val size = with(density) { IntSize(width.roundToPx(), height.roundToPx()) }
                // Keep the first layout even if the bridge is still loading.
                // A portrait clip must not autoplay using its old 16:9 placeholder.
                val current = bounds
                val full = current?.full == true && dims != IntSize.Zero && current.size == size
                val attached = session.control != null
                val auto = autoplay && session.error == null
                LaunchedEffect(attached, full, current?.intersects, auto, loop) {
                    if (attached && current != null) session.control?.update(full, current.intersects, auto, loop)
                }
                ClipView(session, description, Modifier.size(width, height)
                    .onGloballyPositioned { bounds = it.clipBounds(window) },
                    compact = width < 185.dp || height < 120.dp,
                    retry = { attempt++ })
            }
        }
    }
}

private val videoPlay by lazy {
    ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) { moveTo(6f, 3f); lineTo(21f, 12f); lineTo(6f, 21f); close() }
    }.build()
}
private val videoPause by lazy {
    ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            for (left in listOf(5f, 14f)) {
                moveTo(left, 4f); lineTo(left + 5f, 4f); lineTo(left + 5f, 20f); lineTo(left, 20f); close()
            }
        }
    }.build()
}
private fun speaker(muted: Boolean) = ImageVector.Builder("Speaker", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round,
        strokeLineCap = StrokeCap.Round) {
        moveTo(2f, 9f); lineTo(6f, 9f); lineTo(12f, 4f); lineTo(12f, 20f)
        lineTo(6f, 15f); lineTo(2f, 15f); close()
        if (muted) {
            moveTo(16f, 9f); lineTo(22f, 15f); moveTo(22f, 9f); lineTo(16f, 15f)
        } else {
            moveTo(16f, 8f); curveTo(18f, 10f, 18f, 14f, 16f, 16f)
            moveTo(19f, 5f); curveTo(23f, 9f, 23f, 15f, 19f, 19f)
        }
    }
}.build()

private val speakerOff by lazy { speaker(true) }
private val speakerOn by lazy { speaker(false) }

@Composable
private fun ClipView(
    session: ClipSession, description: String, modifier: Modifier, compact: Boolean, retry: () -> Unit,
) {
    var interaction by remember { mutableIntStateOf(0) }
    var keyboard by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var idle by remember { mutableStateOf(false) }
    val playing = session.playing
    LaunchedEffect(playing, interaction, keyboard, menu) {
        idle = false
        if (playing && !keyboard && !menu) {
            delay(2500)
            idle = true
        }
    }
    val show = !idle || !playing || keyboard || menu || compact
    val opacity = selectionProgress(show, PaneMotion.Hover)
    val error = session.error
    val shape = RoundedCornerShape(12.dp)
    val colors = DarkPaneColors.copy(ink = Color.White, surface = Color(0xff192125))
    CompositionLocalProvider(LocalPaneColors provides colors, LocalPaneMetrics provides CompactPaneMetrics) {
        Column(Modifier.onFocusChanged { keyboard = it.hasFocus }.focusGroup()) {
            Box(modifier.clip(shape).background(Color.Black).border(1.dp, Color.White.copy(alpha = .16f), shape)
                .pointerInput(session) {
                    // Compose may re-dispatch a motionless pointer on every repaint.
                    awaitPointerEventScope {
                        var last: Offset? = null
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val position = event.changes.firstOrNull()?.position
                            when (event.type) {
                                PointerEventType.Enter, PointerEventType.Move, PointerEventType.Press -> {
                                    if (position != last || event.type == PointerEventType.Press) {
                                        last = position
                                        idle = false
                                        interaction++
                                    }
                                }
                                PointerEventType.Exit -> {
                                    last = null
                                    if (session.playing && !keyboard && !menu) idle = true
                                }
                            }
                        }
                    }
                }
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyUp && (it.key == Key.Spacebar || it.key == Key.Enter)) {
                        session.toggle()
                        true
                    } else false
                }
                .focusable(enabled = session.ready)
                .pointerHoverIcon(PointerIcon.Hand).pointerInput(session) {
                    detectTapGestures { session.toggle() }
                }, contentAlignment = Alignment.Center) {
                val frame = session.frame
                when {
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaneText(error, color = Color.White, size = 12.sp, maxLines = 2)
                        PaneButton("重新载入", onClick = retry)
                    }
                    frame == null -> PaneText("正在读取视频…", color = Color.White, size = 12.sp)
                    else -> Image(frame, null, Modifier.fillMaxSize().semantics(mergeDescendants = true) {
                        role = Role.Image
                        contentDescription = description
                    }, contentScale = ContentScale.Fit)
                }
                if (error == null && !compact && show) {
                    Box(Modifier.matchParentSize().graphicsLayer { alpha = opacity }) {
                        ClipSpeed(session, Modifier.align(Alignment.TopEnd).padding(8.dp)) { menu = it }
                        ClipTransport(session, Modifier.align(Alignment.BottomCenter).background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .84f)))))
                    }
                }
            }
            if (compact && error == null) {
                // A very short or narrow frame cannot fit both rows as overlays.
                Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().background(colors.canvas, shape)) {
                    ClipSpeed(session, Modifier.align(Alignment.End)) { menu = it }
                    ClipTransport(session)
                }
            }
        }
    }
}

private val playbackRates = (1..8).map { it / 4.0 }
private fun speedLabel(rate: Double) = rate.toString().removeSuffix(".0") + "×"

@Composable
private fun ClipSpeed(session: ClipSession, modifier: Modifier, menu: (Boolean) -> Unit) {
    Box(modifier) {
        ActionPopup(speedLabel(session.speed), Modifier, session.ready, 148.dp, 4.dp) { _, close ->
            DisposableEffect(Unit) {
                menu(true)
                onDispose { menu(false) }
            }
            val focus = remember { playbackRates.map { FocusRequester() } }
            LaunchedEffect(Unit) { focus[playbackRates.indexOf(session.speed).coerceAtLeast(0)].requestFocus() }
            PaneText("播放速度", Modifier.padding(10.dp), color = LocalPaneColors.current.muted, size = 12.sp)
            playbackRates.forEachIndexed { i, rate ->
                PaneListItem(speedLabel(rate), session.speed == rate,
                    Modifier.focusRequester(focus[i]).onPreviewKeyEvent { key ->
                        if (key.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (key.key) {
                            Key.DirectionDown -> focus[(i + 1) % focus.size].requestFocus()
                            Key.DirectionUp -> focus[(i + focus.lastIndex) % focus.size].requestFocus()
                            Key.MoveHome -> focus.first().requestFocus()
                            Key.MoveEnd -> focus.last().requestFocus()
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    }) {
                    session.control?.rate(rate)
                    close()
                }
            }
        }
    }
}

@Composable
private fun ClipTransport(session: ClipSession, modifier: Modifier = Modifier) {
    val enabled = session.ready
    val playing = session.playing
    val muted = session.muted
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        // Keep the slider's full hit area, keyboard handling and seek semantics
        // while drawing a compact track over the frame.
        var focused by remember { mutableStateOf(false) }
        val progress = if (enabled) (session.position / session.duration).toFloat().coerceIn(0f, 1f) else 0f
        val track = Modifier.fillMaxWidth().height(28.dp).onFocusChanged { focused = it.isFocused }
            .drawWithContent {
                val inset = minOf(10.dp.toPx(), size.width / 2f)
                val left = Offset(inset, center.y)
                val right = Offset(size.width - inset, center.y)
                val start = if (layoutDirection == LayoutDirection.Ltr) left else right
                val end = if (layoutDirection == LayoutDirection.Ltr) right else left
                val handle = start + (end - start) * progress
                val thickness = 3.dp.toPx()
                drawLine(Color.White.copy(alpha = .38f), left, right, thickness, StrokeCap.Round)
                if (enabled) {
                    drawLine(Color.White, start, handle, thickness, StrokeCap.Round)
                    if (focused) drawCircle(DarkPaneColors.accent, 8.dp.toPx(), handle)
                    drawCircle(Color.White, 5.dp.toPx(), handle)
                }
            }
        PaneSlider(session.position.toFloat(), track,
            0f..session.duration.toFloat().coerceAtLeast(.01f), enabled = enabled, label = "视频进度") {
            session.control?.seek(it.toDouble())
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneIconButton(if (playing) videoPause else videoPlay, if (playing) "暂停" else "播放",
                enabled = enabled, onClick = session::toggle)
            PaneText("${(session.position * 10).toInt() / 10.0} / ${session.duration.toInt()}s",
                Modifier.weight(1f).padding(horizontal = 4.dp), size = 12.sp, maxLines = 1)
            PaneIconButton(if (muted) speakerOff else speakerOn, if (muted) "开启声音" else "静音",
                enabled = enabled) { session.control?.mute(!muted) }
        }
    }
}
