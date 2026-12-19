package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlin.math.roundToInt

@Composable
fun PaneGridExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val names = if (english) listOf("Coast", "Forest", "Mountain", "Lake", "Desert", "City",
        "Glacier", "Prairie", "Island", "Canyon", "Valley", "Harbor")
    else listOf("海岸", "森林", "山顶", "湖畔", "沙漠", "城市", "冰川", "草原", "岛屿", "峡谷", "山谷", "港口")
    var density by remember { mutableIntStateOf(1) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    val minimum = listOf(112, 164, 224)[density].dp
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneTabs(listOf(t("紧凑", "Tight"), t("标准", "Regular"), t("宽松", "Airy")),
                density) { density = it }
            val count = selected.size
            PaneBadge(t("已选 $count 项", "$count selected"), Modifier.padding(top = 6.dp))
        }
        PaneGrid(names.indices.toList(), key = { it }, minCellWidth = minimum,
            modifier = Modifier.fillMaxWidth().heightIn(max = 222.dp), spacing = 8.dp) { id ->
            PaneCard(Modifier.fillMaxWidth(), padding = 4.dp) {
                PaneListItem(names[id], id in selected) {
                    selected = if (id in selected) selected - id else selected + id
                }
            }
        }
    }
}

@Composable
fun SplitPaneExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    var ratio by remember { mutableFloatStateOf(.4f) }
    @Composable
    fun panel(label: String, left: Boolean) {
        BoxWithConstraints(Modifier.fillMaxSize().background(
            if (left) colors.tint else colors.canvas, RoundedCornerShape(10.dp))) {
            val width = maxWidth.value.roundToInt()
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                PaneText(label, weight = FontWeight.Bold)
                PaneText("$width dp", color = colors.muted)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SplitPane(ratio, { ratio = it }, Modifier.fillMaxWidth().height(144.dp),
            minPaneWidth = 100.dp, dividerColor = colors.muted,
            start = { panel(t("原稿", "Original"), true) },
            end = { panel(t("译文", "Translation"), false) })
        val left = (ratio * 100).roundToInt()
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneBadge("$left%  /  ${100 - left}%")
            PaneButton(t("等宽分栏", "Equal panes"), style = PaneButtonStyle.Secondary) { ratio = .5f }
            PaneButton(t("对调比例", "Mirror"), style = PaneButtonStyle.Quiet) { ratio = 1f - ratio }
        }
    }
}

@Composable
fun AdaptivePaneExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    var preset by remember { mutableIntStateOf(3) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(listOf(t("窄屏", "Small"), t("中屏", "Medium"), t("宽屏", "Wide"),
            t("全宽", "Auto")), preset) { preset = it }
        BoxWithConstraints(Modifier.fillMaxWidth().background(colors.canvas, RoundedCornerShape(10.dp))) {
            val width = listOf(340.dp, 720.dp, 1000.dp, maxWidth)[preset]
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                AdaptivePane(Modifier.width(width).background(colors.tint, RoundedCornerShape(10.dp))) { size ->
                    Column(Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PaneText("$size  ·  ${width.value.roundToInt()} dp",
                            color = colors.accent, weight = FontWeight.Bold)
                        val metrics = listOf(t("步数", "Steps") to "8,420",
                            t("距离", "Distance") to "6.8 km", t("用时", "Duration") to "92 min")
                        val columns = when (size) {
                            PaneSize.Compact -> 1
                            PaneSize.Medium -> 2
                            PaneSize.Expanded -> 3
                        }
                        metrics.chunked(columns).forEach { line ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                line.forEach { (label, value) ->
                                    PaneCard(Modifier.weight(1f), padding = 12.dp) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            PaneText(label, Modifier.weight(1f), color = colors.muted)
                                            PaneText(value, size = 18.sp, weight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        PaneText(t("小于 600 dp 单列，600 dp 起双列，960 dp 起三列。",
            "One column below 600 dp, two from 600 dp, three from 960 dp."), color = colors.muted)
    }
}

@Composable
fun PaneScaffoldExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    var preset by remember { mutableIntStateOf(3) }
    val widths = rememberPaneWidths(navigation = 200.dp, details = 220.dp)
    val title = remember { TextFieldState(t("周末旅行计划", "Weekend plans")) }
    @Composable
    fun panel(label: String, content: @Composable () -> Unit = {}) {
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.canvas, RoundedCornerShape(8.dp))) {
            val width = maxWidth.value.roundToInt()
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PaneText(label, weight = FontWeight.Bold)
                PaneText("$width dp", color = colors.muted)
                content()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(listOf(t("窄屏", "Small"), t("中屏", "Medium"), t("宽屏", "Wide"),
            t("全宽", "Auto")), preset) { preset = it }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = listOf(340.dp, 720.dp, 1000.dp, maxWidth)[preset]
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                PaneScaffold(Modifier.width(width).height(148.dp), widths = widths,
                    navigation = { panel(t("导航", "Navigation")) { PaneBadge(t("草稿", "Drafts")) } },
                    rail = { PaneBadge("01") },
                    details = {
                        panel(t("详情", "Details")) {
                            val n = title.text.length
                            PaneBadge(t("$n 个字符", "$n characters"))
                        }
                    }) {
                    panel(t("编辑", "Editor")) {
                        PaneTextField(title, Modifier.fillMaxWidth(), placeholder = t("标题", "Title"))
                    }
                }
            }
        }
        PaneText(t("680 dp 起显示侧栏，920 dp 起展开导航。拖动分隔条可调整宽度。",
            "Side panels appear at 680 dp. Navigation expands at 920 dp. Drag a divider to resize."),
            color = colors.muted)
    }
}
