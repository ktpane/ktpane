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
fun ChartStates() {
    val variants = listOf("正常数据", "加载中", "空数据", "单点", "含负值", "缺失点", "加载失败")
    var active by remember { mutableIntStateOf(0) }
    val data = when (active) {
        1, 2, 6 -> emptyList()
        3 -> listOf(42.0)
        4 -> listOf(10.0, -12.0, 0.0, 18.0, -4.0)
        5 -> listOf(8.0, 18.0, null, 0.0, 16.0, 12.0)
        else -> listOf(8.0, 14.0, 17.0, 13.0, 22.0, 24.0, 15.0)
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneSelect(variants, active, Modifier.width(216.dp)) { active = it }
        PaneLineChart(data.mapIndexed { n, value -> PaneChartPoint("周 " + (n + 1), value) },
            title = "每周净增长", unit = "人", loading = active == 1,
            error = if (active == 6) "无法载入，请检查数据源。" else null)
        if (active == 6) PaneButton("重试") { active = 0 }
    }
}
