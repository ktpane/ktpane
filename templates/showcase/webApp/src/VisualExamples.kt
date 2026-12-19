package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneBumpChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var period by remember { mutableIntStateOf(1) }
    val channels = listOf(t("搜索", "Search"), t("广告", "Ads"), t("推荐", "Referral"), t("社区", "Forum"))
    val ranks = listOf(listOf(1, 3, 2, 4), listOf(2, 1, 4, 3), listOf(3, 2, 1, 4),
        listOf(2, 4, 1, 3), listOf(1, 4, 3, 2), listOf(2, 3, 4, 1))
    val data = ranks.flatMapIndexed { i, month ->
        month.mapIndexed { j, rank -> PaneChartPoint("M" + (i + 1), rank.toDouble(), channels[j]) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf(t("近三月", "3 months"), t("近半年", "6 months")), period) { period = it }
        PaneBumpChart(data.takeLast(if (period == 0) 12 else 24),
            title = t("获客渠道排名", "Acquisition ranking"), english = english)
    }
}

@Composable
fun PaneCandlestickChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var invalid by remember { mutableStateOf(false) }
    val daily = listOf(PaneCandle("6/1", 42.0, 52.0, 39.0, 50.0),
        PaneCandle("6/2", 50.0, 56.0, 43.0, 47.0), PaneCandle("6/3", 47.0, 57.0, 45.0, 55.0),
        PaneCandle("6/4", 55.0, 62.0, 52.0, 59.0), PaneCandle("6/5", 59.0, 61.0, 49.0, 51.0),
        PaneCandle("6/6", 51.0, if (invalid) 46.0 else 56.0, 48.0, 53.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(invalid, t("最高值异常", "Invalid high")) { invalid = it }
        PaneCandlestickChart(daily, title = t("模拟商品报价", "Simulated quotes"), unit = "CNY", english = english)
    }
}

@Composable
fun PaneHexChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var grid by remember { mutableIntStateOf(1) }
    val data = listOf(PaneChartPoint(t("搜索", "Search"), 740.0), PaneChartPoint(t("站内", "Internal"), 456.0),
        PaneChartPoint(t("社交", "Social"), 344.0), PaneChartPoint(t("邮件", "Email"), 163.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf("50", "100", "200"), grid) { grid = it }
        PaneHexChart(data, title = t("访问来源", "Traffic sources"), cells = listOf(50, 100, 200)[grid],
            unit = t("次", "visits"), english = english)
    }
}

@Composable
fun PaneMirrorAreaChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var gap by remember { mutableStateOf(false) }
    val download = listOf(23, 42, 36, 72, 61, 34, 52, 37)
    val upload = listOf(9, 21, 38, 26, 33, 45, 16, 24)
    val data = download.mapIndexed { i, n ->
        PanePairPoint((i + 9).toString() + ":00", if (gap && i == 3) null else n.toDouble(), upload[i].toDouble())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(gap, t("缺少正午下载记录", "No download reading at noon")) { gap = it }
        PaneMirrorAreaChart(data, title = t("网络流量", "Network traffic"), unit = "MB",
            firstLabel = t("下载", "Down"), secondLabel = t("上传", "Up"), english = english)
    }
}

@Composable
fun PanePolarAreaChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var day by remember { mutableIntStateOf(0) }
    val calls = if (day == 0) listOf(15, 28, 79, 61, 96, 72, 51, 30)
        else listOf(7, 4, 24, 12, 69, 103, 88, 32)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTabs(listOf(t("工作日", "Weekdays"), t("周末", "Weekend")), day) { day = it }
        PanePolarAreaChart(calls.mapIndexed { i, n -> PaneChartPoint((i * 3).toString() + ":00", n.toDouble()) },
            title = t("每三小时来电量", "Calls per three hours"), unit = t("通", "calls"), english = english)
    }
}

@Composable
fun PanePyramidChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var current by remember { mutableStateOf(true) }
    val regions = if (english) listOf("North", "East", "South", "West") else listOf("华北", "华东", "华南", "西部")
    val retail = if (current) listOf(38, 85, 64, 30) else listOf(21, 58, 72, 64)
    val online = if (current) listOf(92, 63, 76, 48) else listOf(44, 68, 57, 59)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(current, t("本月数据", "This month")) { current = it }
        PanePyramidChart(regions.mapIndexed { i, name ->
            PanePairPoint(name, retail[i].toDouble(), online[i].toDouble())
        }, title = t("门店与线上销售", "Store and online sales"), unit = t("件", "items"),
            firstLabel = t("门店", "Store"), secondLabel = t("线上", "Online"), english = english)
    }
}

@Composable
fun PaneRingChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var extra by remember { mutableStateOf(false) }
    val goals = listOf(PaneGoal(t("文档", "Docs"), if (extra) 105.0 else 82.0, 100.0),
        PaneGoal(t("测试", "Tests"), if (extra) 74.0 else 51.0, 80.0),
        PaneGoal(t("评审", "Reviews"), if (extra) 36.0 else 15.0, 40.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(extra, t("计入最新批次", "Include latest batch")) { extra = it }
        PaneRingChart(goals, title = t("本周任务", "Weekly tasks"), unit = t("项", "tasks"), english = english)
    }
}

@Composable
fun PaneSankeyChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var cycle by remember { mutableStateOf(false) }
    val search = t("搜索", "Search")
    val direct = t("直达", "Direct")
    val docs = t("文档", "Docs")
    val sample = t("示例", "Demo")
    val signup = t("注册", "Signup")
    val exit = t("离开", "Exit")
    val flow = listOf(PaneFlowLink(search, docs, 60.0), PaneFlowLink(search, sample, 25.0),
        PaneFlowLink(direct, docs, 20.0), PaneFlowLink(direct, sample, 45.0),
        PaneFlowLink(docs, signup, 35.0), PaneFlowLink(docs, exit, 45.0),
        PaneFlowLink(sample, signup, 48.0), PaneFlowLink(sample, exit, 22.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(cycle, t("模拟循环", "Add a cycle")) { cycle = it }
        PaneSankeyChart(if (cycle) flow + PaneFlowLink(exit, search, 5.0) else flow,
            title = t("访问路径", "Visitor paths"), unit = t("人", "visitors"), english = english)
    }
}

@Composable
fun PaneTreemapChartExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var cache by remember { mutableStateOf(true) }
    val files = listOf(PaneChartPoint(t("图片", "Images"), 520.0), PaneChartPoint(t("文档", "Docs"), 315.0),
        PaneChartPoint(t("录音", "Audio"), 183.0), PaneChartPoint(t("其他", "Other"), 42.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(cache, t("包含缓存", "Include cache")) { cache = it }
        PaneTreemapChart(if (cache) files + PaneChartPoint(t("缓存", "Cache"), 280.0) else files,
            title = t("文件占用", "Storage usage"), unit = "MB", english = english)
    }
}

@Composable
fun PanePlotExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var band by remember { mutableStateOf(true) }
    var dots by remember { mutableStateOf(true) }
    var fixed by remember { mutableStateOf(true) }
    val rows = listOf(PanePlotSample("09:00", 0.0, 42.0, 28.0, 53.0),
        PanePlotSample("09:05", 5.0, 57.0, 39.0, 72.0), PanePlotSample("09:12", 12.0, 49.0, 33.0, 64.0),
        PanePlotSample("09:20", 20.0, 78.0, 56.0, 95.0), PanePlotSample("09:30", 30.0, 61.0, 42.0, 83.0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow {
            PaneCheckbox(band, t("区间", "Band")) { band = it }
            PaneCheckbox(dots, t("标记点", "Points")) { dots = it }
            PaneCheckbox(fixed, t("固定量程", "Fixed range")) { fixed = it }
        }
        PanePlot(rows, title = t("服务延迟 · 阈值 70 ms", "Latency · threshold 70 ms"), english = english,
            xUnit = t("分钟", "min"), unit = "ms", yDomain = if (fixed) PanePlotDomain(0.0, 100.0) else null) {
            if (band) interval()
            rule(70.0)
            line()
            if (dots) points()
        }
    }
}
