package dev.ktpane.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PanePlanetExample(english: Boolean) {
    val cities = listOf(
        PanePlanetPoint(if (english) "Shanghai" else "上海", 31.23, 121.47),
        PanePlanetPoint(if (english) "Singapore" else "新加坡", 1.35, 103.82),
        PanePlanetPoint(if (english) "Sydney" else "悉尼", -33.87, 151.21)
    )
    var city by remember { mutableIntStateOf(0) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanePlanet(cities, diameter = 180.dp, selected = city,
            label = if (english) "Service regions" else "服务区域") { city = it }
        PaneTabs(cities.map { it.label }, city) { city = it }
        PaneText(cities[city].latitude.toString() + "°  ·  " + cities[city].longitude + "°",
            color = LocalPaneColors.current.muted, size = LocalPaneMetrics.current.caption)
    }
}

@Composable
fun PaneRollingNumberExample(english: Boolean) {
    var count by remember { mutableStateOf(98L) }
    var animated by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneRollingNumber(count, suffix = if (english) " items" else " 件", animated = animated)
        PaneButtonGroup(listOf("−1", "+1", "+10"), disabled = if (count == 0L) setOf(0) else emptySet()) {
            count += listOf(-1L, 1L, 10L)[it]
        }
        PaneSwitch(animated, if (english) "Animate digits" else "数字滚动") { animated = it }
    }
}

@Composable
fun PaneSoundwaveExample(english: Boolean) {
    var level by remember { mutableFloatStateOf(.72f) }
    var playing by remember { mutableStateOf(true) }
    val label = if (english) "Simulated level" else "模拟音量"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSoundwave(level, playing = playing, label = label)
        PaneText(label + " · " + (level * 100).toInt() + "%")
        PaneSlider(level, label = label) { level = it }
        PaneSwitch(playing, if (english) "Animate wave" else "动态波形") { playing = it }
    }
}

@Composable
fun PaneThinkingOrbsExample(english: Boolean) {
    val labels = if (english) listOf("Find", "Read", "Write", "Done") else listOf("检索", "阅读", "撰写", "完成")
    val details = if (english) listOf("Finding notes", "Reading references", "Writing a summary", "Summary ready")
        else listOf("正在检索笔记", "正在阅读参考内容", "正在撰写摘要", "摘要已完成")
    var stage by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Reserve the caption space so the orb stays put as the words change.
        PaneThinkingOrbs(PaneThinkingState.entries[stage], details[stage],
            Modifier.width(if (english) 276.dp else 238.dp), playing = playing, diameter = 112.dp)
        PaneTabs(labels, stage) { stage = it }
        PaneSwitch(playing, if (english) "Animate dots" else "动态粒子") { playing = it }
    }
}

@Composable
fun PaneTiltCardExample(english: Boolean) {
    var enabled by remember { mutableStateOf(true) }
    var angle by remember { mutableFloatStateOf(10f) }
    Column(Modifier.widthIn(max = 350.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        PaneTiltCard(Modifier.padding(10.dp), enabled, angle) {
            Column(Modifier.width(224.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Canvas(Modifier.fillMaxWidth().height(78.dp)) {
                    val w = size.width
                    val h = size.height
                    drawRect(Color(0xffceebe8))
                    drawCircle(Color(0xffffbe6a), h * .23f, Offset(w * .68f, h * .33f))
                    drawRect(Color(0xff4e949b), topLeft = Offset(0f, h * .57f),
                        size = Size(w, h * .43f))
                    val shore = Path().apply {
                        moveTo(0f, 0f)
                        cubicTo(w * .17f, h * .55f, w * .36f, h * .33f, w * .62f, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(shore, Color(0xff16494a))
                }
                PaneBadge(if (english) "Collection 04" else "专题 04")
                PaneText(if (english) "Coastal walks" else "海岸漫步", size = LocalPaneMetrics.current.title)
                PaneText(if (english) "12 photographs" else "12 张照片")
            }
        }
        PaneSlider(angle, range = 0f..16f, label = if (english) "Angle" else "倾斜角度") { angle = it }
        PaneSwitch(enabled, if (english) "Follow pointer" else "跟随指针") { enabled = it }
    }
}

@Composable
fun PaneMicroExample(english: Boolean) {
    var expanded by remember { mutableStateOf(true) }
    var done by remember { mutableIntStateOf(2) }
    val label = if (done < 5) {
        if (english) "Importing photos" else "导入照片"
    } else {
        if (english) "Import complete" else "导入完成"
    }
    PaneMicro(label, expanded, { expanded = it }, progress = done / 5f) {
        PaneText(if (english) "$done of 5 photos" else "已导入 $done 张，共 5 张")
        val next = if (done < 5) {
            if (english) "Import next" else "导入下一张"
        } else {
            if (english) "Restart" else "重新开始"
        }
        PaneButton(next) { done = (done + 1) % 6 }
    }
}

@Composable
fun PaneKpiExample(english: Boolean) {
    var metric by remember { mutableIntStateOf(0) }
    val labels = if (english) listOf("Visitors", "Response time") else listOf("访问人数", "响应耗时")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(labels, metric) { metric = it }
        if (metric == 0) PaneKpi(labels[0], "1,240", change = 12.4f,
            history = listOf(890f, 1060f, 980f, 1020f, 1180f, 1140f, 1240f))
        else PaneKpi(labels[1], "112 ms", change = 4.2f, lowerIsBetter = true,
            history = listOf(99f, 96f, 110f, 101f, 104f, 108f, 112f))
        PaneText(if (english) "7 days compared to the previous week" else "最近 7 天与前一周对比")
    }
}

@Composable
fun PaneAnimatedBadgeExample(english: Boolean) {
    val labels = if (english) listOf("Queued", "Sent", "Delivery failed") else listOf("等待发送", "已送达", "发送失败")
    var status by remember { mutableIntStateOf(0) }
    var animated by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneAnimatedBadge(labels[status], tone = PaneBadgeTone.entries[status], animated = animated)
        PaneTabs(labels, status) { status = it }
        PaneSwitch(animated, if (english) "Animate changes" else "切换动画") { animated = it }
    }
}

@Composable
fun PaneCircularTextExample(english: Boolean) {
    var playing by remember { mutableStateOf(true) }
    var clockwise by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PaneCircularText(if (english) "COASTAL WALKS · 2026 · " else "海 岸 漫 步 · 2026 · ",
            playing = playing, clockwise = clockwise) {
            PaneAvatar("Coastal Walks", size = 54.dp)
        }
        PaneSwitch(playing, if (english) "Rotate" else "旋转") { playing = it }
        PaneSwitch(clockwise, if (english) "Clockwise" else "顺时针") { clockwise = it }
    }
}

@Composable
fun PaneMarqueeExample(english: Boolean) {
    var playing by remember { mutableStateOf(true) }
    var fast by remember { mutableStateOf(false) }
    val announcement = if (english) "Studio hours · Open 09:00–18:00 on weekdays · Last admission at 17:30."
        else "工作室公告 · 周一至周五开放，开放时间为 09:00 至 18:00，最晚入场时间为 17:30。"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneMarquee(announcement, Modifier.width(260.dp), playing, speed = if (fast) 76.dp else 36.dp)
        PaneSwitch(playing, if (english) "Scroll long lines" else "滚动长文本") { playing = it }
        PaneSwitch(fast, if (english) "Faster" else "加快速度") { fast = it }
    }
}
