package dev.ktpane.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlin.math.roundToInt

@Composable
fun Dashboard() {
    var range by remember { mutableIntStateOf(0) }
    var selected by remember(range) { mutableIntStateOf(0) }
    val points = remember(range) {
        listOf(43, 62, 46, 82, 65, 71, 92, 103, 63, 54, 82, 109, 105, 132)
            .takeLast(listOf(7, 14, 0)[range]).mapIndexed { day, count ->
                PaneChartPoint("第 " + (day + 1) + " 天", count.toDouble())
            }
    }
    val columns = remember(points) {
        val days = points.withIndex().associate { it.value.label to it.index }
        listOf(PaneColumn<PaneChartPoint>("日期", compareBy { days[it.label] }) { it.label },
            PaneColumn<PaneChartPoint>("访问量", compareBy { it.value }) { it.value?.toInt().toString() })
    }
    val colors = LocalPaneColors.current
    val duration = if (paneReduceMotion()) 0 else 240
    val total = points.sumOf { it.value?.toInt() ?: 0 }
    val mean = if (points.isEmpty()) 0 else (total.toDouble() / points.size).roundToInt()
    val peak = points.maxOfOrNull { it.value?.toInt() ?: 0 } ?: 0
    val reveal = remember(range) { Animatable(if (duration == 0) 1f else 0f) }
    LaunchedEffect(range, duration) { reveal.animateTo(1f, tween(duration)) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 460.dp
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!compact) PaneText("访问概览", Modifier.weight(1f), size = 20.sp, weight = FontWeight.Bold)
                PaneTabs(listOf("7 天", "14 天", "空数据"), range) { range = it }
            }
            if (points.isEmpty()) {
                PaneCard(Modifier.fillMaxWidth()) {
                    PaneText("暂无数据", size = 18.sp, weight = FontWeight.SemiBold)
                    PaneText("这个区间没有采样记录。", color = colors.muted)
                    Spacer(Modifier.height(14.dp))
                    PaneButton("查看最近 7 天") { range = 0 }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 12.dp)) {
                    for ((title, count) in listOf("总访问量" to total, "日均访问" to mean, "单日峰值" to peak)) {
                        PaneCard(Modifier.weight(1f), padding = if (compact) 8.dp else 14.dp) {
                            PaneText(title, color = colors.muted, size = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            PaneStyle(LocalPaneMetrics.current.copy(title = if (compact) 18.sp else 24.sp)) {
                                PaneRollingNumber(count.toLong())
                            }
                        }
                    }
                }
                PaneCard(Modifier.fillMaxWidth().graphicsLayer {
                    alpha = reveal.value
                    translationY = 8.dp.toPx() * (1f - reveal.value)
                }, padding = 12.dp) {
                    PaneLineChart(points, title = "访问趋势", unit = "次", height = 150.dp, selected = selected) {
                        if (it in points.indices) selected = it
                    }
                }
                PaneCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PaneText("访问明细", Modifier.weight(1f), weight = FontWeight.SemiBold)
                        val point = points[selected]
                        PaneBadge("${point.label} · ${point.value?.toInt()} 次")
                    }
                    Spacer(Modifier.height(10.dp))
                    PaneDataTable(points, columns, key = { it.label }, modifier = Modifier.fillMaxWidth().height(212.dp),
                        selectedKey = points[selected].label) { selected = points.indexOf(it) }
                }
            }
        }
    }
}
