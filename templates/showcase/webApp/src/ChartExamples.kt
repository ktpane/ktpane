package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneLineChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var period by remember { mutableIntStateOf(0) }
    var state by remember { mutableIntStateOf(0) }
    val samples = listOf(
        t("访问量", "Visits"), t("空数据", "Empty"), t("单点", "Single point"),
        t("有正有负", "Signed values"), t("缺失与零", "Gap and zero"),
        t("加载中", "Loading"), t("请求失败", "Request failed"),
        t("非法数值", "Invalid number")
    )
    val visits = listOf(48, 62, 77, 56, 92, 84, 116, 76, 108, 91, 129, 114, 170, 153)
    val rows = visits.mapIndexed { i, n -> PaneChartPoint("6/" + (i + 1), n.toDouble()) }
        .takeLast(if (period == 0) 7 else 14)
    val data = when (state) {
        1 -> emptyList()
        2 -> rows.takeLast(1)
        3 -> rows.map { it.copy(value = it.value!! - 110) }
        4 -> rows.mapIndexed { i, p -> when (i) {
            1 -> p.copy(value = 0.0)
            3 -> p.copy(value = null)
            else -> p
        } }
        7 -> listOf(PaneChartPoint("6/14", Double.NaN))
        else -> rows
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneTabs(listOf(t("近 7 天", "7 days"), t("近 14 天", "14 days")), period) { period = it }
            PaneSelect(samples, state, Modifier.width(162.dp)) { state = it }
        }
        PaneLineChart(data, title = if (state == 3) t("访问量变化", "Change in visits") else samples[0],
            unit = t("次", "visits"), english = english, loading = state == 5,
            error = if (state == 6) t("访问记录加载失败", "Could not load visits") else null)
    }
}

@Composable
fun PaneAreaChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var period by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf(false) }
    var gap by remember { mutableStateOf(false) }
    val net = listOf(4, 15, 19, -4, -9, 8, 2, -8, 13, 26, 4, -5)
    val data = net.mapIndexed { i, value ->
        PaneChartPoint((i + 8).toString() + ":00", if (gap && i == 8) null else value.toDouble())
    }.takeLast(if (period == 0) 6 else 12)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneTabs(listOf(t("6 小时", "6 h"), t("12 小时", "12 h")), period) { period = it }
            PaneSwitch(target, t("目标线 10", "Target 10")) { target = it }
            PaneCheckbox(gap, t("缺失一小时", "Skip 1 h")) { gap = it }
        }
        PaneAreaChart(data, title = t("有效订阅净增", "Net subscribers"), unit = t("人", "people"),
            baseline = if (target) 10.0 else 0.0, english = english)
    }
}

@Composable
fun PaneBarChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var horizontal by remember { mutableStateOf(false) }
    var grouped by remember { mutableStateOf(true) }
    var compact by remember { mutableStateOf(false) }
    val regions = listOf(t("华东", "East"), t("华北", "North"), t("西南", "Southwest"),
        t("其他地区及海外渠道", "Other regions and international partners"))
    val data = regions.flatMapIndexed { i, region ->
        val now = PaneChartPoint(region, listOf(42.0, -17.0, 13.0, 38.0)[i], t("本月", "Current"))
        val prior = PaneChartPoint(region, listOf(34.0, 11.0, -7.0, 20.0)[i], t("上月", "Previous"))
        if (grouped) listOf(now, prior) else listOf(now)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneSwitch(horizontal, t("横向", "Horizontal")) { horizontal = it }
            PaneCheckbox(grouped, t("对比上月", "Compare")) { grouped = it }
            PaneCheckbox(compact, t("窄面板", "Narrow")) { compact = it }
        }
        PaneBarChart(data, modifier = if (compact) Modifier.width(176.dp) else Modifier,
            title = t("各区门店净增", "Net store openings"), unit = t("家", "stores"),
            horizontal = horizontal, english = english)
    }
}

@Composable
fun PaneDonutChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var state by remember { mutableIntStateOf(0) }
    val names = listOf(t("图片", "Images"), t("视频", "Video"), t("文档", "Files"), t("其他", "Other"))
    val values = when (state) {
        1 -> listOf(612.0, 324.0, 63.0, 0.1)
        2 -> List(4) { 0.0 }
        3 -> listOf(612.0, 324.0, 63.0, -1.0)
        else -> listOf(480.0, 295.0, 186.0, 63.0)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf(t("全部", "All"), t("微小占比", "Tiny slice"),
            t("零合计", "Zero total"), t("负值", "Negative")), state) { state = it }
        PaneDonutChart(names.mapIndexed { i, name -> PaneChartPoint(name, values[i]) },
            title = t("空间占用", "Storage used"), unit = "MB", english = english)
    }
}
