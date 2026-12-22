package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

private const val host = "https://clips.invalid"

// A video separates two pictures, even with no intervening prose. Keep the
// trailing reference local to its UTF-16 text run and skip the linked URL.
private fun clips(): List<PaneContentBlock.Video> {
    val head = "录像"
    val tail = "👩🏽‍🔬 @乙 $host/link.mp4"
    val source = "$head $host/1.jpg $host/a.mp4 $host/2.jpg $host/3.jpg\n$host/b.mp4 $host/c.mp4 $tail"
    val refs = listOf(
        PaneReference("7", "@乙", source.indexOf("@乙"), "people"),
        PaneReference("link", "$host/link.mp4", source.indexOf("$host/link.mp4"), "references"),
    )
    val blocks = paneContentBlocks(source, refs, videoFor = { url ->
        if (url.endsWith(".mp4")) PaneContentBlock.Video(url, url.substringAfterLast('/')) else null
    }, pictureFor = { url ->
        if (url.endsWith(".jpg")) PanePicture(url, url.substringAfterLast('/')) else null
    })
    check(blocks.size == 7 && blocks[0] == PaneContentBlock.Text(head, emptyList()))
    check((blocks[1] as PaneContentBlock.Pictures).items.single().description == "1.jpg")
    check((blocks[3] as PaneContentBlock.Pictures).items.map { it.description } == listOf("2.jpg", "3.jpg"))
    check(blocks[6] == PaneContentBlock.Text(tail, refs.map { it.copy(start = tail.indexOf(it.text)) }))
    val videos = blocks.filterIsInstance<PaneContentBlock.Video>()
    check(videos.map { it.description } == listOf("a.mp4", "b.mp4", "c.mp4"))
    return videos
}

@Composable
fun App() {
    val clips = remember { clips() }
    var mounted by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(true) }
    var parent by remember { mutableIntStateOf(0) }
    PaneTheme {
        Column(Modifier.fillMaxSize().background(LocalPaneColors.current.surface).padding(12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneButton(if (mounted) "卸载" else "挂载") { mounted = !mounted }
                PaneButton(if (auto) "手动" else "自动") { auto = !auto }
                PaneButton(if (loop) "单次" else "循环") { loop = !loop }
                PaneButton(if (allowed) "撤权" else "授权") { allowed = !allowed }
            }
            PaneText("视频 ${clips.size} · 父级 $parent")
            // The scroll region deliberately ends above the window's bottom.
            // Clip B can fit in the window without fitting in this region.
            if (mounted) Column(Modifier.fillMaxWidth().heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                clips.forEach { clip ->
                    key(clip.source) {
                        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().clickable { parent++ }) {
                            PaneVideoPreview(clip.source, clip.description,
                                allowedOrigins = if (allowed) listOf(host) else emptyList(),
                                autoplay = auto, loop = loop,
                                // Only the first, authorized landscape clip uses a
                                // custom recovery panel. Keep its position in the feed.
                                failure = if (!allowed || clip !== clips.first()) null else { message, retry ->
                                    Column(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                        .background(LocalPaneColors.current.canvas).padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        PaneText(message)
                                        PaneButton("重试 ${clip.description}", onClick = retry)
                                    }
                                })
                        }
                    }
                }
                Spacer(Modifier.height(660.dp))
            }
        }
    }
}
