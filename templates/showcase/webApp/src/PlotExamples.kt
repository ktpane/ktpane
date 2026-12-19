package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneScatterChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var gap by remember { mutableStateOf(false) }
    val times = listOf(85, 120, 160, 194, 230, 226, 340, 305)
    val visits = listOf(450, 530, 465, 417, 312, 210, 158, 275)
    val data = times.mapIndexed { i, x ->
        PanePlotPoint(t("页面 ", "Page ") + (i + 1), x.toDouble(), if (gap && i == 2) null else visits[i].toDouble())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneCheckbox(gap, t("缺少页面 3 的访问量", "Visits missing on page 3")) { gap = it }
        PaneScatterChart(data, title = t("加载耗时与访问量", "Load time and visits"),
            xUnit = "ms", unit = t("次", "visits"), english = english)
    }
}

@Composable
fun PaneBubbleChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var mode by remember { mutableIntStateOf(0) }
    val names = listOf(t("搜索", "Search"), t("社区", "Community"), t("广告", "Ads"),
        t("推荐", "Referral"), t("邮件", "Email"))
    val sizes = if (mode == 0) listOf(280, 74, 352, 136, 58) else listOf(35, 52, 64, 77, 16)
    val data = names.mapIndexed { i, label ->
        PanePlotPoint(label, listOf(26.0, 15.0, 52.0, 38.0, 12.0)[i],
            listOf(6.3, 4.2, 3.6, 8.2, 6.9)[i], sizes[i].toDouble())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf(t("新用户", "New users"), t("订单", "Orders")), mode) { mode = it }
        PaneBubbleChart(data, title = t("获客成本与转化率", "Acquisition cost and conversion"),
            xUnit = "CNY", unit = "%", sizeUnit = if (mode == 0) t("人", "users") else t("单", "orders"),
            english = english)
    }
}

@Composable
fun PaneHeatmapChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var gap by remember { mutableStateOf(true) }
    val days = if (english) listOf("Mon", "Tue", "Wed", "Thu", "Fri") else listOf("周一", "周二", "周三", "周四", "周五")
    val counts = listOf(3, 9, 12, 6, 0, 4, 8, 17, 15, 4, 2, 7, 11, 14, 6, 9, 13, 6, 4, 1, 2, 7, 15, 12, 5)
    val data = counts.mapIndexed { i, n ->
        PaneChartPoint((9 + 2 * (i % 5)).toString() + ":00", if (gap && i == 13) null else n.toDouble(), days[i / 5])
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneCheckbox(gap, t("周三 15:00 未采集", "Wednesday 15:00 missing")) { gap = it }
        PaneHeatmapChart(data, title = t("每时段新增工单", "Tickets per time slot"), unit = t("单", "tickets"),
            english = english)
    }
}

@Composable
fun PaneWaterfallChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var equipment by remember { mutableStateOf(false) }
    val data = listOf(
        PaneChartPoint(t("期初", "Start"), 320.0), PaneChartPoint(t("回款", "Paid"), 180.0),
        PaneChartPoint(t("租金", "Rent"), -150.0), PaneChartPoint(t("设备", "Gear"), if (equipment) -420.0 else -90.0),
        PaneChartPoint(t("退款", "Refund"), -45.0), PaneChartPoint(t("补贴", "Grant"), 80.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(equipment, t("增加设备支出", "Increase equipment cost")) { equipment = it }
        PaneWaterfallChart(data, title = t("项目现金流", "Project cash flow"), unit = "CNY", english = english)
    }
}

@Composable
fun PanePieChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var cohort by remember { mutableIntStateOf(0) }
    val plans = listOf(t("个人", "Personal"), t("专业", "Pro"), t("团队", "Team"), t("企业", "Enterprise"))
    val shares = if (cohort == 0) listOf(480, 375, 135, 34) else listOf(106, 154, 46, 5)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf(t("全部订阅", "All plans"), t("本月新增", "New this month")), cohort) { cohort = it }
        PanePieChart(plans.mapIndexed { i, plan -> PaneChartPoint(plan, shares[i].toDouble()) },
            title = t("订阅方案分布", "Subscriptions by plan"), unit = t("份", "plans"), english = english)
    }
}

@Composable
fun PaneRadarChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var selected by remember { mutableIntStateOf(0) }
    var gap by remember { mutableStateOf(false) }
    val labels = if (english) listOf("Speed", "Design", "Search", "Docs", "Safety")
        else listOf("速度", "设计", "搜索", "文档", "安全")
    val scores = if (selected == 0) listOf(94, 63, 84, 51, 88) else listOf(86, 92, 82, 90, 73)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow {
            PaneTabs(listOf(t("版本 A", "Version A"), t("版本 B", "Version B")), selected) { selected = it }
            PaneCheckbox(gap, t("未评估搜索", "Search not rated")) { gap = it }
        }
        PaneRadarChart(labels.mapIndexed { i, label ->
            PaneChartPoint(label, if (gap && i == 2) null else scores[i].toDouble())
        }, title = t("体验评分", "Usability ratings"), axisMax = 100.0, unit = t("分", "pts"), english = english)
    }
}

@Composable
fun PaneFunnelChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var invalid by remember { mutableStateOf(false) }
    val data = listOf(PaneChartPoint(t("访问", "Visits"), 1000.0), PaneChartPoint(t("注册", "Signups"), 720.0),
        PaneChartPoint(t("试用", "Trials"), if (invalid) 891.0 else 475.0),
        PaneChartPoint(t("付费", "Paid"), 270.0), PaneChartPoint(t("续订", "Renewals"), 192.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(invalid, t("模拟人数异常", "Invalid trial count")) { invalid = it }
        PaneFunnelChart(data, title = t("注册转化", "Signup conversion"), unit = t("人", "people"), english = english)
    }
}

@Composable
fun PaneLiveLineChartExample(english: Boolean = false, simulate: Boolean = true) {
    fun t(zh: String, en: String) = if (english) en else zh
    var paused by remember { mutableStateOf(false) }
    var period by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(16) }
    LaunchedEffect(simulate) {
        if (!simulate) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(1200)
            tick++
        }
    }
    val readings = (tick - 15..tick).map { i ->
        PaneChartPoint("#$i", (40 + (i * 17 + i / 3 * 7) % 42).toDouble())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow {
            PaneTabs(listOf(t("8 条", "8 samples"), t("16 条", "16 samples")), period) { period = it }
            PaneSwitch(paused, t("暂停图形", "Pause plot")) { paused = it }
        }
        PaneLiveLineChart(readings, title = t("模拟延迟 · 已收到 ", "Simulated latency · received ") + tick,
            unit = "ms", windowSize = if (period == 0) 8 else 16, paused = paused, english = english)
    }
}
