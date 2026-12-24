package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    var hoverEsc by remember { mutableIntStateOf(0) }
    var tabTarget by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().padding(12.dp)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) hoverEsc++
                false
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaneText("hoverEsc=$hoverEsc tabTarget=$tabTarget")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneButton("提示前置按钮", style = PaneButtonStyle.Secondary) {}
            PaneTooltip("气泡正文甲") {
                PaneButton("提示甲", style = PaneButtonStyle.Secondary) {}
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PaneHoverCard("悬停卡甲", delayMillis = 250, width = 220.dp) {
                PaneText("悬停卡正文一")
            }
            PaneHoverCard(
                trigger = { m -> PaneButton("自定义悬停触发", m) {} },
                delayMillis = 250,
                width = 200.dp,
            ) {
                PaneText("自定义卡正文")
            }
        }
        PaneButton("轨道前置按钮", style = PaneButtonStyle.Quiet) { tabTarget++ }
        PaneNavRail(
            listOf("收件箱", "已发送", "设置"),
            0,
            symbols = listOf("收", "发", "设"),
            showLabels = false,
        ) {}
    }
}
