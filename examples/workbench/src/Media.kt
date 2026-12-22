package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.*
import dev.ktpane.ui.*
import kotlinx.coroutines.awaitCancellation

private val album = listOf(
    PanePicture("media/0.jpg", "暮光", 820f / 480f),
    PanePicture("media/1.jpg", "潮汐", 480f / 720f),
    PanePicture("media/2.jpg", "暖沙"),
)

@Composable
internal fun PaneMediaShelf(modifier: Modifier = Modifier) {
    val files = remember { mutableStateListOf<PaneFileRef>() }
    var error by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf<PaneFileZone?>(null) }
    var focused by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf<String?>(null) }
    var returning by remember { mutableStateOf<FocusRequester?>(null) }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val density = rememberUpdatedState(LocalDensity.current.density)
    val pictures = album + files.filter { it.mime.startsWith("image/") }.map { PanePicture(it.source, it.name) }
    val colors = LocalPaneColors.current
    LaunchedEffect(Unit) {
        val receiver = PaneFileZone.attach({ x,y ->
            if (x < 0) focused && preview == null && image == null
            else preview == null && image == null && bounds.value.contains(
                androidx.compose.ui.geometry.Offset(x.toFloat() * density.value, y.toFloat() * density.value))
        }, { error = it }) { file ->
            if (files.size >= 6) { file.close(); error = "最多预览六个本机文件" }
            else { files += file; error = "" }
        }
        zone = receiver
        try { awaitCancellation() } finally {
            receiver.close()
            files.forEach { it.close() }
        }
    }
    Column(modifier.fillMaxWidth().onGloballyPositioned { bounds.value = it.boundsInWindow() }
        .onFocusChanged { focused = it.hasFocus }.focusGroup().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (item in album) {
                val focus = remember { FocusRequester() }
                Box(Modifier.weight(1f).aspectRatio(1.28f).clip(RoundedCornerShape(8.dp))
                    .focusRequester(focus).clickable { returning = focus; image = item.source }) {
                    PaneResourceImage(item.source, item.description, Modifier.fillMaxSize(), 1.28f, ContentScale.Crop)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton("播放样片", style = PaneButtonStyle.Secondary) { preview = "media/clock.mp4" }
            PaneButton("选择文件", enabled = zone != null, style = PaneButtonStyle.Quiet) { zone?.pick() }
        }
        PaneText("可拖入图片或视频，聚焦后可粘贴文件。仅本机预览，不发布。", color = colors.muted, size = 12.sp)
        for (file in files) key(file.id) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val focus = remember { FocusRequester() }
                PaneButton(file.name, Modifier.weight(1f).focusRequester(focus), style = PaneButtonStyle.Quiet) {
                    if (file.mime.startsWith("image/")) { returning = focus; image = file.source }
                    else preview = file.source
                }
                PaneText("${file.size} B", color = colors.muted, size = 11.sp)
                PaneIconButton(PaneIcons.Close, "移除 ${file.name}") { files.remove(file); file.close() }
            }
        }
        if (error.isNotEmpty()) PaneText(error, color = colors.danger, size = 12.sp)
    }
    PaneImageViewer(pictures, pictures.indexOfFirst { it.source == image }, { image = pictures[it].source },
        { image = null }, returning)
    preview?.let { url ->
        PaneDialog("本机视频", { preview = null }, actions = { PaneButton("关闭视频") { preview = null } }) {
            PaneVideoPreview(url, "视频画面", Modifier.fillMaxWidth())
        }
    }
}
