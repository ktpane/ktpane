package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneAvatarExample(english: Boolean) {
    val name = remember { TextFieldState("Lin Yu") }
    val label = if (english) "Display name" else "显示名称"
    Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneAvatar(name.text.toString(), size = 52.dp)
            PaneText(name.text.toString().ifBlank { if (english) "Unnamed" else "未命名" }, maxLines = 2)
        }
        PaneTextField(name, Modifier.fillMaxWidth(), placeholder = label)
    }
}

@Composable
fun PaneAvatarGroupExample(english: Boolean) {
    val names = if (english) listOf("Lin Yu", "Jo M", "Summer", "Robin Lee", "Rin Wu", "Sam Cooper")
        else listOf("林雨", "Jo", "夏禾", "许波", "吴晓", "何月")
    PaneAvatarGroup(names, maxVisible = 3, size = 44.dp, overlap = 11.dp,
        collapseLabel = if (english) "Close member list" else "关闭成员列表",
        expandLabel = if (english) "Show remaining reviewers" else "查看其余审阅人")
}

// Local artwork makes the crop, swipe direction and transition visible without external images.
@Composable
private fun CoastalCover(scene: Int, title: String, ratio: Float, modifier: Modifier) {
    val sky = listOf(Color(0xff81c4be), Color(0xffffb36e), Color(0xff899ed5))[scene]
    val water = listOf(Color(0xff176f77), Color(0xff80585b), Color(0xff414d81))[scene]
    PaneAspectRatio(ratio, modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(sky, Color(0xffffe7bd)), endY = .66f * h))
            val sun = Offset(w * (.72f - scene * .12f), h * (.33f + scene * .065f))
            drawCircle(Color(0xfffff3cf), size.minDimension * .13f, sun)
            drawRect(water, Offset(0f, h * .60f), Size(w, h * .40f))
            for (i in 0..5) {
                val offset = Offset((.1f + i * .155f) * w, h * (.64f + (i % 3) * .06f))
                drawLine(Color.White.copy(alpha = .45f), offset, offset + Offset(w * .08f, 0f), 1.dp.toPx())
            }
            val land = Path().apply {
                moveTo(0f, h * .38f)
                cubicTo(w * .26f, h * .29f, w * .37f, h * .60f, w * .52f, h * .67f)
                lineTo(0f, h * .78f)
                close()
            }
            drawPath(land, Color(0xff235758))
            if (scene == 1) {
                drawRect(Color.White, Offset(w * .18f, h * .18f), Size(w * .04f, h * .24f))
                drawRect(Color(0xffab483b), Offset(w * .17f, h * .15f), Size(w * .06f, h * .04f))
            }
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xb3001322)), startY = h * .43f))
        }
        PaneText(title, Modifier.align(Alignment.BottomStart).padding(16.dp), color = Color.White,
            size = 18.sp, weight = FontWeight.SemiBold)
    }
}

@Composable
fun PaneAspectRatioExample(english: Boolean) {
    var index by remember { mutableIntStateOf(0) }
    val ratios = listOf(16f / 9, 4f / 3, 1f)
    val labels = listOf("16:9", "4:3", "1:1")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(labels, index) { index = it }
        CoastalCover(0, (if (english) "Cover · " else "封面 · ") + labels[index],
            ratios[index], Modifier.widthIn(max = 310.dp).fillMaxWidth())
    }
}

@Composable
fun PaneCarouselExample(english: Boolean) {
    val slides = if (english) listOf("Coastal walks", "The old lighthouse", "Back to the port")
        else listOf("海岸漫步", "山崖上的灯塔", "归港")
    var page by remember { mutableIntStateOf(0) }
    PaneCarousel(slides.size, page, { page = it }, Modifier.widthIn(max = 540.dp), loop = true,
        previousLabel = if (english) "Previous" else "上一页",
        nextLabel = if (english) "Next" else "下一页") { index ->
        CoastalCover(index, slides[index], 2.25f, Modifier.fillMaxWidth())
    }
}

@Composable
fun PaneCodeBlockExample(english: Boolean) {
    var wrap by remember { mutableStateOf(false) }
    val code = "PaneText(\"City walks · Independent routes through the old harbour and the lighthouse district\", color = LocalPaneColors.current.accent, maxLines = 1)"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneCodeBlock(code, wrap = wrap, copyLabel = if (english) "Copy" else "复制代码",
            copiedLabel = if (english) "Copied" else "已复制",
            failedLabel = if (english) "Select the code to copy it manually." else "请选中代码后手动复制")
        PaneSwitch(wrap, if (english) "Wrap long lines" else "长行自动换行") { wrap = it }
    }
}

@Composable
fun PaneKbdExample(english: Boolean) {
    var platform by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(listOf("macOS", "Windows"), platform) { platform = it }
        PaneText(if (english) "Command palette" else "打开命令面板")
        val modifierKey = if (platform == 0) "Command" else "Ctrl"
        PaneKbd(listOf(modifierKey, "K"))
    }
}

@Composable
fun PaneChipExample(english: Boolean) {
    val labels = if (english) listOf("Design", "Ideas", "Docs") else listOf("设计", "灵感", "文档")
    val icons = listOf(PaneIcons.Edit, PaneIcons.Sparkles, PaneIcons.Document)
    var selected by remember { mutableStateOf(setOf(0)) }
    var removed by remember { mutableStateOf(emptySet<Int>()) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            if (index !in removed) key(index) {
                val active = index in selected
                PaneChip(label, selected = active,
                    removeLabel = if (english) "Remove $label" else "移除$label",
                    leadingIcon = {
                        PaneIcon(icons[index], size = 15.dp,
                            tint = if (active) LocalPaneColors.current.accent else LocalPaneColors.current.muted)
                    },
                    onRemove = { removed = removed + index }
                ) { checked -> selected = if (checked) selected + index else selected - index }
            }
        }
        if (removed.isNotEmpty()) {
            PaneIconButton(PaneIcons.Refresh, if (english) "Restore tags" else "恢复标签",
                Modifier.size(32.dp)) { removed = emptySet() }
        }
    }
}

@Composable
fun PaneStatExample(english: Boolean) {
    var week by remember { mutableStateOf(true) }
    val title = if (week) {
        if (english) "New this week" else "本周新增"
    } else {
        if (english) "New today" else "今日新增"
    }
    Row(Modifier.widthIn(max = 220.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneStat(title, if (week) "1,284" else "162", Modifier.weight(1f),
            change = if (week) "+16%" else "−3%", favorable = week)
        PaneIconButton(PaneIcons.Refresh, if (english) "Switch period" else "切换统计周期") { week = !week }
    }
}

@Composable
fun PaneTimelineExample(english: Boolean) {
    val events = if (english) listOf(
        PaneTimelineEntry("Published", "16:40", "Sent the final version to subscribers."),
        PaneTimelineEntry("Reviewed", "14:25", "Added captions to the cover photos."),
        PaneTimelineEntry("Draft created", "09:10")
    ) else listOf(
        PaneTimelineEntry("文章发布", "16:40", "已向订阅者发送最终版本。"),
        PaneTimelineEntry("审阅完成", "14:25", "补充了封面照片的说明。"),
        PaneTimelineEntry("创建草稿", "09:10")
    )
    var open by remember { mutableStateOf<Int?>(0) }
    PaneTimeline(events, expanded = open) { open = it }
}

@Composable
fun PaneStepsExample(english: Boolean) {
    val labels = if (english) listOf("File", "Format", "Preview") else listOf("文件", "格式", "预览")
    var current by remember { mutableIntStateOf(1) }
    PaneSteps(steps = labels.map { PaneStep(it) }, current = current,
        modifier = Modifier.widthIn(max = 376.dp), english = english) { current = it }
}
