@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

private fun sceneParam(): String = js("new URLSearchParams(window.location.search).get('scene') || ''")
private fun caseParam(): String = js("new URLSearchParams(window.location.search).get('case') || ''")

@Composable
fun App() {
    when (caseParam()) {
        "bar-empty" -> PaneBarPicker(values = emptyList(), selected = 0, label = "用例柱空") {}
        "bar-bad-sel" -> PaneBarPicker(values = listOf(1, 2), selected = 5, label = "用例柱越界") {}
        "bar-bad-labels" -> PaneBarPicker(values = listOf(1, 2), selected = 0, labels = listOf("只一个"), label = "用例柱标签") {}
        "day-bad-weekday" -> PaneDayGrid(values = listOf(1, 2, 3), selected = 0, firstWeekday = 0, label = "用例周日") {}
        "meter-bad-range" -> PaneRangeMeter(value = 5, range = 10..2, label = "用例量程") {}
        "meter-bad-value" -> PaneRangeMeter(value = 99, range = 0..10, label = "用例量值") {}
        "xy-bad-coord" -> PaneXYPad(x = 1.5f, y = 0.2f, label = "用例坐标") { _, _ -> }
        "live-bad-window" -> PaneLiveLineChart(data = listOf(PaneChartPoint("a", 1.0)), windowSize = 0) {}
        else -> when (sceneParam()) {
            "line" -> LineScene()
            "line-uncontrolled" -> LineUncontrolledScene()
            "donut" -> DonutScene()
            "scatter" -> ScatterScene()
            "heatmap" -> HeatmapScene()
            "bar" -> BarScene()
            "bubble" -> BubbleScene()
            "live" -> LiveScene()
            "area" -> AreaScene()
            "precision" -> PrecisionScene()
            "meter" -> MeterScene()
            "currency" -> CurrencyScene()
            else -> PrecisionScene()
        }
    }
}

@Composable
private fun LineScene() {
    var ds by remember { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(1) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(false) }
    var errMode by remember { mutableIntStateOf(0) }
    var nonFinite by remember { mutableStateOf(false) }
    var emptyData by remember { mutableStateOf(false) }
    var allNull by remember { mutableStateOf(false) }
    var english by remember { mutableStateOf(false) }
    var acceptSel by remember { mutableStateOf(true) }

    val data = when {
        emptyData -> emptyList()
        allNull -> listOf(PaneChartPoint("空1", null), PaneChartPoint("空2", null))
        nonFinite -> listOf(PaneChartPoint("P0", 1.0), PaneChartPoint("坏", Double.NaN))
        ds == 0 -> listOf(
            PaneChartPoint("P0", 10.0), PaneChartPoint("P1", 20.0), PaneChartPoint("P2", null),
            PaneChartPoint("P3", 40.0), PaneChartPoint("P4", 50.0),
        )
        else -> listOf(
            PaneChartPoint("", -0.0), PaneChartPoint("乙", 12.0), PaneChartPoint("丙", 12.5),
            PaneChartPoint("", null, "S2"), PaneChartPoint("负", -3.25),
        )
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("ln sel=$sel calls=$selCalls last=$lastSel ds=$ds loading=$loading errM=$errMode nonFin=$nonFinite eng=$english accept=$acceptSel emptyD=$emptyData allNull=$allNull")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneButton("格式数据", style = PaneButtonStyle.Quiet) { ds = 1; emptyData = false; allNull = false; nonFinite = false; sel = 0 }
            PaneButton("主数据", style = PaneButtonStyle.Quiet) { ds = 0; emptyData = false; allNull = false; nonFinite = false; sel = 1 }
            PaneButton("设加载中", style = PaneButtonStyle.Quiet) { loading = true }
            PaneButton("清加载中", style = PaneButtonStyle.Quiet) { loading = false }
            PaneButton("设自定义错误", style = PaneButtonStyle.Quiet) { errMode = 1 }
            PaneButton("设空串错误", style = PaneButtonStyle.Quiet) { errMode = 2 }
            PaneButton("清错误", style = PaneButtonStyle.Quiet) { errMode = 0; nonFinite = false }
            PaneButton("设非有限值", style = PaneButtonStyle.Quiet) { nonFinite = true }
            PaneButton("设空数据", style = PaneButtonStyle.Quiet) { emptyData = true }
            PaneButton("设全缺失", style = PaneButtonStyle.Quiet) { allNull = true }
            PaneButton("设选中3", style = PaneButtonStyle.Quiet) { sel = 3 }
            PaneButton("受控拒收", style = PaneButtonStyle.Quiet) { acceptSel = false }
            PaneButton("受控接收", style = PaneButtonStyle.Quiet) { acceptSel = true }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneLineChart(
            data = data,
            modifier = Modifier.width(560.dp),
            title = "折线A", unit = "件", height = 220.dp,
            loading = loading, error = when (errMode) { 1 -> "自定义折线失败"; 2 -> ""; else -> null },
            selected = sel, english = english,
        ) { idx -> selCalls++; lastSel = idx; if (acceptSel) sel = idx }
    }
}

@Composable
private fun LineUncontrolledScene() {
    var alt by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    val data = if (alt) listOf(PaneChartPoint("甲", 1.0), PaneChartPoint("乙", 2.0), PaneChartPoint("丙", 3.0))
        else listOf(PaneChartPoint("P0", 10.0), PaneChartPoint("P1", 20.0), PaneChartPoint("P2", null), PaneChartPoint("P3", 40.0), PaneChartPoint("P4", 50.0))
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("ul calls=$selCalls last=$lastSel alt=$alt tick=$tick")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton("重建同值列表", style = PaneButtonStyle.Quiet) { tick++ }
            PaneButton("换另一组数据", style = PaneButtonStyle.Quiet) { alt = !alt; tick++ }
        }
        PaneLineChart(data = data, modifier = Modifier.width(520.dp), title = "非受控折线", unit = "件", height = 220.dp) { idx ->
            selCalls++; lastSel = idx
        }
    }
}

@Composable
private fun DonutScene() {
    var ds by remember { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(0) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    var english by remember { mutableStateOf(false) }
    val data = when (ds) {
        1 -> listOf(PaneChartPoint("大头", 9999.0), PaneChartPoint("小头", 1.0))
        2 -> listOf(PaneChartPoint("零一", 0.0), PaneChartPoint("零二", 0.0))
        3 -> listOf(PaneChartPoint("正", 5.0), PaneChartPoint("负", -2.0))
        4 -> listOf(PaneChartPoint("整", -0.0), PaneChartPoint("半", 50.0), PaneChartPoint("半二", 50.0))
        else -> listOf(PaneChartPoint("A", 50.0), PaneChartPoint("B", 30.0), PaneChartPoint("C", 20.0), PaneChartPoint("Z", 0.0))
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("dn sel=$sel calls=$selCalls last=$lastSel ds=$ds eng=$english")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneButton("常规占比", style = PaneButtonStyle.Quiet) { ds = 0; sel = 0 }
            PaneButton("极端占比", style = PaneButtonStyle.Quiet) { ds = 1; sel = 0 }
            PaneButton("零合计", style = PaneButtonStyle.Quiet) { ds = 2; sel = 0 }
            PaneButton("负切片", style = PaneButtonStyle.Quiet) { ds = 3; sel = 0 }
            PaneButton("零负零切片", style = PaneButtonStyle.Quiet) { ds = 4; sel = 0 }
            PaneButton("外部选1", style = PaneButtonStyle.Quiet) { sel = 1 }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneDonutChart(
            data = data, modifier = Modifier.width(520.dp), title = "环形A", unit = "人", height = 240.dp,
            selected = sel, english = english,
        ) { idx -> sel = idx; selCalls++; lastSel = idx }
    }
}

@Composable
private fun ScatterScene() {
    var sel by remember { mutableIntStateOf(0) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(false) }
    var errMode by remember { mutableIntStateOf(0) }
    var nonFinite by remember { mutableStateOf(false) }
    var english by remember { mutableStateOf(false) }
    val data = if (nonFinite) {
        listOf(PanePlotPoint("好", 1.0, 2.0), PanePlotPoint("坏X", Double.POSITIVE_INFINITY, 1.0))
    } else {
        listOf(
            PanePlotPoint("左上", 0.0, 10.0), PanePlotPoint("右下", 10.0, 0.0),
            PanePlotPoint("右上", 10.0, 10.0), PanePlotPoint("左下", 0.0, 0.0),
            PanePlotPoint("缺测", 5.0, null),
        )
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("sc sel=$sel calls=$selCalls last=$lastSel loading=$loading errM=$errMode nonFin=$nonFinite eng=$english")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneButton("设加载中", style = PaneButtonStyle.Quiet) { loading = true }
            PaneButton("清加载中", style = PaneButtonStyle.Quiet) { loading = false }
            PaneButton("设空串错误", style = PaneButtonStyle.Quiet) { errMode = 2 }
            PaneButton("设自定义错误", style = PaneButtonStyle.Quiet) { errMode = 1 }
            PaneButton("清错误", style = PaneButtonStyle.Quiet) { errMode = 0; nonFinite = false }
            PaneButton("设非有限X", style = PaneButtonStyle.Quiet) { nonFinite = true }
            PaneButton("外部选1", style = PaneButtonStyle.Quiet) { sel = 1 }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneScatterChart(
            data = data, modifier = Modifier.width(560.dp), title = "散点A", unit = "kg", height = 240.dp,
            loading = loading, error = when (errMode) { 1 -> "散点读取异常"; 2 -> ""; else -> null },
            selected = sel, english = english, xUnit = "cm",
        ) { idx -> selCalls++; lastSel = idx; sel = idx }
    }
}

@Composable
private fun HeatmapScene() {
    var hasMiddle by remember { mutableStateOf(true) }
    var dup by remember { mutableStateOf(false) }
    var sel by remember { mutableIntStateOf(0) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var english by remember { mutableStateOf(false) }

    val data = remember(hasMiddle, dup) {
        val list = mutableListOf(
            PaneChartPoint("C2", 12.0, "R1"), // index 0: R1/C2
            PaneChartPoint("C1", 21.0, "R2"), // index 1: R2/C1
            PaneChartPoint("C2", 32.0, "R3"), // index 2: R3/C2
            PaneChartPoint("C1", 11.0, "R1"), // index 3: R1/C1
            PaneChartPoint("C1", 31.0, "R3"), // index 4: R3/C1
        )
        if (hasMiddle) list.add(PaneChartPoint("C2", 22.0, "R2")) // index 5: R2/C2
        if (dup) list.add(PaneChartPoint("C2", 99.0, "R1")) // duplicate R1/C2
        list
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("hm sel=$sel calls=$selCalls last=$lastSel mid=$hasMiddle dup=$dup loading=$loading err=$error eng=$english")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaneButton("去掉中行C2", style = PaneButtonStyle.Quiet) { hasMiddle = false; sel = 0 }
            PaneButton("恢复中行C2", style = PaneButtonStyle.Quiet) { hasMiddle = true; sel = 0 }
            PaneButton("加重复坐标", style = PaneButtonStyle.Quiet) { dup = true }
            PaneButton("去重复坐标", style = PaneButtonStyle.Quiet) { dup = false }
            PaneButton("设加载中", style = PaneButtonStyle.Quiet) { loading = true }
            PaneButton("清加载中", style = PaneButtonStyle.Quiet) { loading = false }
            PaneButton("设空错误", style = PaneButtonStyle.Quiet) { error = "" }
            PaneButton("清错误", style = PaneButtonStyle.Quiet) { error = null }
            PaneButton("外部选3", style = PaneButtonStyle.Quiet) { sel = 3 }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneHeatmapChart(
            data = data, modifier = Modifier.width(620.dp), title = "热力A", unit = "件", height = 300.dp,
            loading = loading, error = error, selected = sel, english = english,
        ) { idx -> selCalls++; lastSel = idx; sel = idx }
    }
}

@Composable
private fun BarScene() {
    var sel by remember { mutableIntStateOf(0) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    val data = listOf(
        PaneChartPoint("Q1", 10.0, "甲"), PaneChartPoint("Q1", 15.0, "乙"),
        PaneChartPoint("Q2", 20.0, "甲"), PaneChartPoint("Q2", 25.0, "乙"),
    )
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("bar sel=$sel calls=$selCalls last=$lastSel")
        PaneBarChart(data = data, modifier = Modifier.width(560.dp), title = "柱状A", unit = "kg", height = 220.dp, selected = sel) { idx ->
            selCalls++; lastSel = idx; sel = idx
        }
    }
}

@Composable
private fun BubbleScene() {
    var negSize by remember { mutableStateOf(false) }
    var english by remember { mutableStateOf(false) }
    var sel by remember { mutableIntStateOf(0) }
    val data = listOf(
        PanePlotPoint("甲泡", 2.0, 5.0, size = if (negSize) -3.0 else 4.0),
        PanePlotPoint("乙泡", 4.0, 8.0, size = 9.0),
    )
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("bb neg=$negSize eng=$english sel=$sel")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton(if (negSize) "恢复正规模" else "设负规模", style = PaneButtonStyle.Quiet) { negSize = !negSize }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneBubbleChart(data = data, modifier = Modifier.width(520.dp), title = "气泡A", unit = "件", height = 240.dp,
            selected = sel, english = english, xUnit = "cm", sizeUnit = "人") { idx -> sel = idx }
    }
}

@Composable
private fun AreaScene() {
    var badBase by remember { mutableStateOf(false) }
    var english by remember { mutableStateOf(false) }
    var selCalls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("ar selCalls=$selCalls lastSel=$lastSel badBase=$badBase eng=$english")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton(if (badBase) "恢复基线" else "异常基线", style = PaneButtonStyle.Quiet) { badBase = !badBase }
            PaneButton(if (english) "切中文" else "切英文", style = PaneButtonStyle.Quiet) { english = !english }
        }
        PaneAreaChart(
            data = listOf(PaneChartPoint("A1", 5.0), PaneChartPoint("A2", 15.0), PaneChartPoint("A3", 20.0)),
            modifier = Modifier.width(560.dp), title = "面积A", unit = "件", height = 200.dp,
            baseline = if (badBase) Double.NaN else 10.0, english = english,
        ) { idx -> selCalls++; lastSel = idx }
        PaneLineChart(
            data = listOf(PaneChartPoint("窄A", 3.0), PaneChartPoint("窄B", 8.0)),
            modifier = Modifier.width(150.dp), title = "", unit = "件", height = 120.dp, english = english,
        )
    }
}

@Composable
private fun LiveScene() {
    var raw by remember { mutableStateOf(List(5) { PaneChartPoint("D$it", (it * 10).toDouble()) }) }
    var paused by remember { mutableStateOf(false) }
    var calls by remember { mutableIntStateOf(0) }
    var lastSel by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("live dataN=${raw.size} calls=$calls last=$lastSel paused=$paused")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton("追加样本", style = PaneButtonStyle.Quiet) {
                val next = raw.size
                raw = raw + PaneChartPoint("D$next", (next * 10).toDouble())
            }
            PaneButton(if (paused) "恢复推送" else "暂停推送", style = PaneButtonStyle.Quiet) { paused = !paused }
        }
        PaneLiveLineChart(
            data = raw, modifier = Modifier.width(560.dp), title = "", unit = "ms", height = 220.dp,
            windowSize = 3, paused = paused,
        ) { idx -> calls++; lastSel = idx }
    }
}

@Composable
private fun PrecisionScene() {
    var bpSel by remember { mutableIntStateOf(1) }
    var bpCalls by remember { mutableIntStateOf(0) }
    var sCalls by remember { mutableIntStateOf(0) }
    var dCalls by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("bp=$bpSel/$bpCalls sCalls=$sCalls dCalls=$dCalls")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PaneBarPicker(values = listOf(10, 20, 30, 40, 50), selected = bpSel, modifier = Modifier.width(320.dp),
                labels = listOf("一", "二", "三", "四", "五"), label = "柱状选择A") { bpSel = it; bpCalls++ }
            PaneBarPicker(values = listOf(7), selected = 0, modifier = Modifier.width(110.dp), label = "单项柱") { sCalls++ }
            PaneBarPicker(values = listOf(5, 10, 15), selected = 1, modifier = Modifier.width(220.dp), label = "禁用柱", enabled = false) { dCalls++ }
        }
        val money = remember {
            listOf(
                "p1=" + PaneMoney.parse("12.5", 2),
                "p0=" + PaneMoney.parse("007", 0),
                "p0dec=" + PaneMoney.parse("12.0", 0),
                "pdot=" + PaneMoney.parse("12.", 2),
                "pneg=" + PaneMoney.parse("-1.00", 2),
                "pmore=" + PaneMoney.parse("1.234", 2),
                "ptrim=" + PaneMoney.parse("  3.5  ", 2),
                "pdotlead=" + PaneMoney.parse(".5", 2),
                "f1=" + PaneMoney.format(5L, 2),
                "f2=" + PaneMoney.format(0L, 0),
                "f3=" + PaneMoney.format(123456L, 3),
                "c1=" + PaneMoney.convert(200L, 1, 3),
                "c2=" + PaneMoney.convert(1L, 1, 2),
                "c3=" + PaneMoney.convert(3L, 1, 2),
                "cover=" + PaneMoney.convert(Long.MAX_VALUE, 2, 1),
            ).joinToString(" ")
        }
        val moneyReq = remember {
            listOf(
                runCatching { PaneMoney.parse("1", digits = 7) }.exceptionOrNull() is IllegalArgumentException,
                runCatching { PaneMoney.format(-1L, 2) }.exceptionOrNull() is IllegalArgumentException,
                runCatching { PaneMoney.format(1L, 7) }.exceptionOrNull() is IllegalArgumentException,
                runCatching { PaneMoney.convert(10L, 0, 2) }.exceptionOrNull() is IllegalArgumentException,
                runCatching { PaneMoney.convert(10L, 1, 0) }.exceptionOrNull() is IllegalArgumentException,
                runCatching { PaneMoney.parse("1", digits = -1) }.exceptionOrNull() is IllegalArgumentException,
            ).all { it }
        }
        PaneText(money)
        PaneText("moneyReqOk=$moneyReq")
    }
}

@Composable
private fun MeterScene() {
    var mv by remember { mutableIntStateOf(50) }
    var mCalls by remember { mutableIntStateOf(0) }
    var mEnabled by remember { mutableStateOf(true) }
    var dSel by remember { mutableIntStateOf(5) }
    var dCalls by remember { mutableIntStateOf(0) }
    var xy by remember { mutableFloatStateOf(0.2f) }
    var xyY by remember { mutableFloatStateOf(0.3f) }
    var xyCalls by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneText("mt mv=$mv mCalls=$mCalls mEn=$mEnabled ds=$dSel dCalls=$dCalls xy=$xy xyY=$xyY xyC=$xyCalls")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneButton(if (mEnabled) "禁用温度尺" else "启用温度尺", style = PaneButtonStyle.Quiet) { mEnabled = !mEnabled }
                }
                PaneRangeMeter(value = mv, range = 20..80, label = "温度尺", enabled = mEnabled, modifier = Modifier.width(320.dp)) { mv = it; mCalls++ }
            }
            PaneDayGrid(values = List(10) { (it + 1) * 3 }, selected = dSel, modifier = Modifier.width(320.dp),
                labels = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十"),
                firstWeekday = 4, label = "月历格") { dSel = it; dCalls++ }
        }
        PaneXYPad(x = xy, y = xyY, modifier = Modifier.width(320.dp), label = "二维板") { nx, ny -> xy = nx; xyY = ny; xyCalls++ }
    }
}

@Composable
private fun CurrencyScene() {
    val cny = remember { TextFieldState() }
    val jpy = remember { TextFieldState() }
    var cnyCalls by remember { mutableIntStateOf(0) }
    var cnyVal by remember { mutableStateOf("init") }
    var jpyCalls by remember { mutableIntStateOf(0) }
    var jpyVal by remember { mutableStateOf("init") }
    var jpyCur by remember { mutableStateOf("JPY") }
    val cnyFmt = cnyVal.toLongOrNull()?.let { PaneMoney.format(it, 2) } ?: "-"
    val jpyFmt = jpyVal.toLongOrNull()?.let { PaneMoney.format(it, 0) } ?: "-"
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("cur cny=$cnyVal/$cnyCalls fmt=$cnyFmt jpy=$jpyVal/$jpyCalls jfmt=$jpyFmt jcur=$jpyCur cnyTxt=${cny.text.toString()} cnyComp=${cny.composition != null} jpyTxt=${jpy.text.toString()} jpyComp=${jpy.composition != null}")
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            PaneCurrencyInput(cny, currency = "CNY", modifier = Modifier.width(360.dp), digits = 2, invalidText = "金额不合法") { v ->
                cnyCalls++; cnyVal = v?.toString() ?: "null"
            }
            PaneCurrencyInput(jpy, currency = jpyCur, modifier = Modifier.width(360.dp), digits = 0,
                currencies = listOf("JPY", "USD"), onCurrencyChange = { jpyCur = it }, invalidText = "整数金额无效") { v ->
                jpyCalls++; jpyVal = v?.toString() ?: "null"
            }
        }
    }
}
