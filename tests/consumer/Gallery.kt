package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

// gallery.mjs serves isolated PNGs at these reserved names. The first provider
// knows thumbnail dimensions. The second only has URLs and must await decode.
private fun project(provider: String): List<PaneContentBlock> {
    val origin = "https://$provider.invalid"
    val prefix = "观测站 @甲"
    val middle = "👩🏽‍🔬 @乙 https://info.invalid/read"
    val protected = "$origin/ref.png"
    val body = "$prefix\n$origin/one.png\n \t$origin/two.png?size=2\n$middle\n$origin/three.png\n$protected"
    val refs = listOf(
        PaneReference("7", "@甲", body.indexOf("@甲"), "staff"),
        PaneReference("7", "@乙", body.indexOf("@乙"), provider),
        PaneReference("url", protected, body.indexOf(protected), "manual"),
    )
    val blocks = paneContentBlocks(body, refs) { url ->
        when (url) {
            "$origin/one.png" -> if (provider == "alpha") PanePicture(url, "第一张", 2f) else PanePicture(url, "第一张")
            "$origin/two.png?size=2" -> if (provider == "alpha") PanePicture(url, "第二张", 1f) else PanePicture(url, "第二张")
            "$origin/three.png" -> PanePicture(url, "第三张")
            protected -> error("A reference was incorrectly reclassified as a picture")
            else -> null
        }
    }
    check(blocks.size == 5)
    check(blocks[0] == PaneContentBlock.Text(prefix, listOf(refs[0])))
    val pair = (blocks[1] as PaneContentBlock.Pictures).items
    check(pair.map { it.source } == listOf("$origin/one.png", "$origin/two.png?size=2"))
    check(blocks[2] == PaneContentBlock.Text(middle, listOf(refs[1].copy(start = middle.indexOf("@乙")))))
    check((blocks[3] as PaneContentBlock.Pictures).items.single().source == "$origin/three.png")
    check(blocks[4] == PaneContentBlock.Text(protected, listOf(refs[2].copy(start = 0))))
    check(paneContentBlocks("") { error("empty") }.isEmpty())
    check(paneContentBlocks(body, refs) { null }.single() == PaneContentBlock.Text(body, refs))
    return blocks
}

@Composable
fun App() {
    var provider by remember { mutableStateOf("alpha") }
    var allowed by remember { mutableStateOf(true) }
    var show by remember { mutableStateOf(false) }
    var parent by remember { mutableIntStateOf(0) }
    var clicked by remember { mutableStateOf("无") }
    val blocks = remember(provider) { project(provider) }
    val origins = if (allowed) listOf("https://$provider.invalid") else emptyList()
    PaneTheme(dark = provider == "beta") {
        Column(Modifier.fillMaxSize().background(LocalPaneColors.current.surface)
            .verticalScroll(rememberScrollState()).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton("换源") { provider = if (provider == "alpha") "beta" else "alpha" }
                PaneButton(if (allowed) "撤销" else "授权") { allowed = !allowed }
                PaneButton("重置") { show = false }
            }
            PaneText("$provider · 分组 ${blocks.size} · 父级 $parent · 点击 $clicked")
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().clickable { parent++ },
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneMediaGallery(emptyList())
                PaneDeferredContent(show, { show = true }, "显示三张照片") {
                    // Alpha uses the built-in per-strip viewer. Beta lets the
                    // same viewer navigate across groups separated by text.
                    val pictures = blocks.filterIsInstance<PaneContentBlock.Pictures>().flatMap { it.items }
                    var selected by remember(provider, allowed) { mutableIntStateOf(-1) }
                    var origin by remember(provider, allowed) { mutableStateOf<FocusRequester?>(null) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (block in blocks) when (block) {
                            is PaneContentBlock.Video -> error("Image-only classifier produced a video")
                            is PaneContentBlock.Pictures -> PaneMediaGallery(block.items, allowedOrigins = origins,
                                maxHeight = if (block.items.size == 1) 140.dp else 350.dp,
                                onOpen = if (provider == "alpha") null else { index, trigger ->
                                    selected = pictures.indexOfFirst { it === block.items[index] }
                                    origin = trigger
                                })
                            is PaneContentBlock.Text -> PaneRichText(block.value, references = block.references,
                                onReference = { clicked = "${it.source}/${it.id}/${it.start}" },
                                onLink = { clicked = it })
                        }
                    }
                    if (selected >= 0) PaneImageViewer(pictures, selected, { selected = it },
                        { selected = -1 }, origin, origins, loop = true, panOnZoom = true)
                }
            }
        }
    }
}
