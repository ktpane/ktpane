package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlin.random.Random

private val report = """
# 轨道日志
中文 **重点** 与 *注释*。
- 列表甲
- 列表乙
> 选择此段
[第一](https://example.org/first) 和 [第二][two] 以及 [重复][two]。
[未定义][missing] [拒绝](javascript:alert)
```Kotlin
val item = "[two]: https://example.org/inside"
""".trimIndent() + "\n" + "abcdef12345".repeat(30) + """

```
| 坐标 | 速度 |
| --- | --- |
| 北 | 60 |
![故障](https://invalid.example/absent.png)
[two]: https://example.org/second
"""

private fun marker(color: Color): ImageBitmap = ImageBitmap(48, 48).also { image ->
    Canvas(image).apply {
        drawCircle(Offset(24f, 24f), 22f, Paint().apply { this.color = color })
        drawCircle(Offset(24f, 24f), 8f, Paint().apply { this.color = Color.White })
    }
}

@Composable
fun App() {
    val scope = rememberPaneEmojiState(initialRecent = listOf("🎉", "🚀"))
    var glyph by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("无") }
    var parent by remember { mutableIntStateOf(0) }
    var swapped by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf(report) }
    val icons = remember(swapped) {
        val pair = listOf(PaneEmojiResource("route-a", "pin", marker(Color(0xffea2550))),
            PaneEmojiResource("route-b", "pin", marker(Color(0xff163cfa))))
        (if (swapped) pair.reversed() else pair) + PaneEmojiResource("fault", "pin", null)
    }
    val refs = icons.mapIndexed { i, e -> e.reference(2 + i * 6) } +
        listOf(PaneReference("a", "@甲", 20, "origin"), PaneReference("b", "@乙", 23, "origin"))
    LaunchedEffect(mode) {
        if (mode == 0) return@LaunchedEffect
        var size = 0
        val rng = Random(23)
        text = ""
        while (size < report.length) {
            size += if (mode == 1) 1 else rng.nextInt(1, 30)
            text = report.take(size)
            delay(if (mode == 1) 3 else 18)
        }
    }
    PaneTheme(dark) {
        Row(Modifier.fillMaxSize().background(LocalPaneColors.current.canvas).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(352.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneText("离线索引 " + PaneEmojiIndex.items.size + " / " + PaneEmojiIndex.groups.size)
                PaneEmojiPicker(scope, glyph, resources = icons,
                    onCustomSelect = { glyph = it.source + it.code }) { glyph = it }
                PaneText("选择 $glyph")
                PaneText("最近 " + scope.recent.joinToString(","))
                PaneText("动作 $action")
                PaneText("父级 $parent")
                PaneText("版本 " + text.length + " / " + report.length)
                PaneButton("交换图片") { swapped = !swapped }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PaneButton("逐字") { mode = 1 }
                    PaneButton("随机") { mode = 2 }
                    PaneButton("切换主题") { dark = !dark }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().clickable { parent++ }.padding(8.dp)) {
                    PaneRichText("图 :pin: :pin: :pin: @甲 @乙", references = refs, resources = icons,
                        onReference = { action = it.source + "/" + it.id })
                    PaneRichText("网址 https://example.org/page 和 https://example.org/more", onLink = { action = it })
                }
                Column(Modifier.fillMaxWidth().clickable { parent++ }.padding(8.dp)) {
                    PaneMarkdown(text, Modifier.fillMaxWidth(), documentKey = "log", onLink = { action = it })
                }
            }
        }
    }
}
