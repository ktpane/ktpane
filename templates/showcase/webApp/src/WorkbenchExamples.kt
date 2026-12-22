package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun PaneWorkspaceExample(english: Boolean = false) {
    var nav by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    val colors = LocalPaneColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(if (english) "Files" else "目录", style = PaneButtonStyle.Secondary) { nav = !nav }
            PaneButton(if (english) "Details" else "详情", style = PaneButtonStyle.Secondary) { info = !info }
        }
        PaneWorkspace(Modifier.fillMaxWidth().height(150.dp), if (nav) 92.dp else 0.dp, if (info) 88.dp else 0.dp,
            navigation = { PaneText(if (english) "Drafts" else "草稿", Modifier.padding(8.dp)) },
            details = { PaneText("2 KB", Modifier.padding(8.dp), color = colors.muted) }) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneText(if (english) "Night train" else "夜行列车", weight = FontWeight.Bold)
                PaneText(if (english) "We left at dusk." else "出发时，山间刚亮起了灯。", color = colors.muted)
            }
        }
    }
}

@Composable
fun PaneComposerExample(english: Boolean = false) {
    val editor = remember { TextFieldState() }
    val refs = remember { PaneReferences() }
    val sources = remember(english) {
        val label = if (english) "Lin" else "林"
        listOf(PaneSuggestionSource('@', if (english) "Team" else "团队", "team") { query ->
            listOf(PaneSuggestion("03", label, "Design", "@$label"),
                PaneSuggestion("17", label, "Engineering", "@$label"))
                .filter { it.label.contains(query, ignoreCase = true) }
        })
    }
    PaneComposer(editor, sources, Modifier.fillMaxWidth(), references = refs,
        fieldModifier = Modifier.padding(12.dp), placeholder = if (english) "Mention with @" else "输入 @ 提及成员",
        footer = {
            PaneText(refs.items.joinToString { it.source + "/" + it.id }.ifEmpty {
                if (english) "No references" else "尚未引用成员"
            }, Modifier.padding(10.dp), color = LocalPaneColors.current.muted)
        })
}

@Composable
fun PaneAsyncImageExample(english: Boolean = false) {
    var next by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneAsyncImage(next, 3f, load = {
            delay(280)
            if (next) Color(0xff92512d) else Color(0xff22665d)
        }, modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            placeholder = { PaneText("…", Modifier.align(Alignment.Center)) }) { swatch ->
            Box(Modifier.fillMaxSize().background(swatch), contentAlignment = Alignment.Center) {
                PaneText(if (next) "Sienna   /   02" else "Lagoon   /   01", color = Color.White)
            }
        }
        PaneButton(if (english) "Switch color" else "切换色卡") { next = !next }
    }
}

@Composable
fun PaneRichTextExample(english: Boolean = false) {
    val names = if (english) "@Kai" else "@小满"
    val body = names + " · " + names + if (english) " shared the log 👩🏽‍💻" else " 共享了观测记录 👩🏽‍💻"
    val refs = listOf(PaneReference("12", names, 0, "north"),
        PaneReference("17", names, names.length + 3, "south"))
    var target by remember { mutableStateOf(if (english) "Choose an author" else "选择作者，查看来源") }
    PaneCard(Modifier.fillMaxWidth()) {
        PaneBadge(if (english) "Field report" else "观测手记")
        Spacer(Modifier.height(8.dp))
        PaneRichText(body + "\nhttps://example.org/field", references = refs,
            onReference = { target = it.source + " / " + it.id },
            onLink = { target = it })
        Spacer(Modifier.height(8.dp))
        PaneText(target, color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneMarkdownExample(english: Boolean = false) {
    val note = if (english) "## Wind log\n**South ridge** · [Source][map]" else "## 观测摘要\n**南岭**  ·  [查阅地图][map]"
    var loaded by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneMarkdown(note + "\n```Kotlin\nval altitude = 1840\n```" +
            if (loaded) "\n[map]: https://example.org/map" else "", onLink = { link = it })
        PaneButton(if (english) "Toggle definition" else "切换链接定义", style = PaneButtonStyle.Secondary) {
            loaded = !loaded
            link = ""
        }
        if (link.isNotEmpty()) PaneText(link, color = LocalPaneColors.current.accent)
    }
}

@Composable
fun PaneResourceImageExample(english: Boolean = false) {
    var index by remember { mutableIntStateOf(0) }
    val label = if (english) "Photo " else "照片 "
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneResourceImage("media/$index.jpg", label + (index + 1), Modifier.fillMaxWidth(), 820f / 480f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText(label + (index + 1) + " / 3", Modifier.weight(1f))
            PaneButton(if (english) "Next photo" else "换一张") { index = (index + 1) % 3 }
        }
    }
}

@Composable
fun PaneImageViewerExample(english: Boolean = false) {
    val photos = listOf(820f / 480f, 480f / 720f, 1f).mapIndexed { i, ratio ->
        PanePicture("media/$i.jpg", (if (english) "Scene " else "场景 ") + (i + 1), ratio)
    }
    val triggers = remember { List(3) { FocusRequester() } }
    var origin by remember { mutableIntStateOf(0) }
    var index by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxWidth().heightIn(min = 246.dp), verticalArrangement = Arrangement.Center) {
        PaneText(if (english) "Travel album" else "途中相册", weight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEachIndexed { i, photo ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneResourceImage(photo.source, photo.description, Modifier.fillMaxWidth(),
                        scale = androidx.compose.ui.layout.ContentScale.Crop)
                    PaneButton(photo.description, Modifier.fillMaxWidth().focusRequester(triggers[i]),
                        style = PaneButtonStyle.Secondary) { origin = i; index = i }
                }
            }
        }
    }
    if (index >= 0) PaneImageViewer(photos, index, { index = it }, { index = -1 }, triggers[origin])
}

@Composable
fun PaneVideoPreviewExample(english: Boolean = false) {
    Column(Modifier.widthIn(max = 400.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneBadge(if (english) "Experimental · local MP4" else "实验功能 · 本地 MP4")
        PaneVideoPreview("media/clock.mp4", if (english) "Frame clock" else "带帧号的短片")
    }
}

@Composable
fun PaneDeferredContentExample(english: Boolean = false) {
    val entries = listOf(
        "ridge" to listOf(
            PanePicture("media/0.jpg", if (english) "Violet hills" else "紫色山峦", 820f / 480f),
            PanePicture("media/1.jpg", if (english) "Jade peaks" else "青色山峰", 480f / 720f),
        ),
        "valley" to listOf(PanePicture("media/2.jpg", if (english) "Red valley" else "赤色山谷", 1f)),
    )
    val revealed = remember { mutableStateMapOf<String, Boolean>() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        entries.forEach { (id, photos) ->
            key(id) {
                val title = if (id == "ridge") {
                    if (english) "18:20 · On the ridge" else "18:20 · 走上山脊"
                } else {
                    if (english) "17:45 · In the valley" else "17:45 · 穿过山谷"
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneText(title, weight = FontWeight.Medium)
                    PaneDeferredContent(
                        visible = revealed[id] == true,
                        onReveal = { revealed[id] = true },
                        label = when {
                            !english -> "显示 ${photos.size} 项媒体内容"
                            photos.size == 1 -> "Show 1 photo"
                            else -> "Show ${photos.size} photos"
                        },
                    ) { PaneMediaGallery(photos, maxHeight = 148.dp) }
                }
            }
        }
    }
}

@Composable
fun PaneMediaGalleryExample(english: Boolean = false) {
    val photos = listOf(
        PanePicture("media/0.jpg", if (english) "Violet hills" else "紫色山峦", 820f / 480f),
        PanePicture("media/1.jpg", if (english) "Jade peaks" else "青色山峰", 480f / 720f),
        PanePicture("media/2.jpg", if (english) "Red valley" else "赤色山谷", 1f),
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(if (english) "Moonrise · 3 photos" else "山间月升 · 3 张照片", weight = FontWeight.Medium)
        PaneMediaGallery(photos, maxHeight = 176.dp)
    }
}
