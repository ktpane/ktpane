package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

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
    val columns = remember {
        listOf(PaneColumn<PaneChartPoint>("日期") { it.label },
            PaneColumn<PaneChartPoint>("访问量", compareBy { it.value }) { it.value?.toInt().toString() })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(listOf("7 天", "14 天", "空数据"), range) { range = it }
        PaneBadge("总访问量  " + points.sumOf { it.value?.toInt() ?: 0 })
        PaneLineChart(points, title = "访问趋势", unit = "次", selected = selected.takeIf { it in points.indices }) {
            if (it in points.indices) selected = it
        }
        PaneDataTable(points, columns, key = { it.label }, modifier = Modifier.fillMaxWidth().height(236.dp),
            selectedKey = points.getOrNull(selected)?.label) { selected = points.indexOf(it) }
    }
}
