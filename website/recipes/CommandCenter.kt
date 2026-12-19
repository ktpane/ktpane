package dev.ktpane.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun CommandCenter() {
    val names = listOf("项目计划", "产品说明", "回访记录")
    val editors = remember {
        listOf(
            "本周安排\n\n周二  整理访谈记录\n周三  确认离线模式的交互\n周五  演示第一个原型\n\n下周安排\n\n邀请三位用户试用。",
            "离线笔记\n\n断网后仍能查看旅途中的笔记。支持按标题检索和快速切换，草稿在当前会话保留。",
            "周四 · 下午\n\n林同学常在车站翻看自己的行程。她希望输入目的地的前两个字，就能找到当天的笔记。"
        ).map { TextFieldState(it, TextRange(0)) }
    }
    val history = remember { mutableStateListOf<Int>() }
    val future = remember { mutableStateListOf<Int>() }
    var current by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val colors = LocalPaneColors.current
    val duration = if (paneReduceMotion()) 0 else 180
    fun go(index: Int) {
        if (index != current) {
            history.add(current)
            future.clear()
            current = index
        }
        restore = true
    }
    LaunchedEffect(open, restore, current) {
        if (restore && !open) {
            withFrameNanos { }
            focus.requestFocus()
            restore = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 380.dp
        val height = if (constraints.hasBoundedHeight) maxHeight else 414.dp
        PaneCard(Modifier.fillMaxWidth().height(height).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.isMetaPressed || it.isCtrlPressed) &&
                it.key == Key.K && editors[current].composition == null) {
                open = true
                true
            } else false
        }, padding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PaneCommand("打开文档", names, open = open, onOpenChange = {
                    open = it
                    if (!it) restore = true
                }, onSelect = ::go)
                fun back() {
                    future.add(current)
                    current = history.removeAt(history.lastIndex)
                    restore = true
                }
                if (narrow) PaneIconButton(PaneIcons.Back, "返回上一份", enabled = history.isNotEmpty()) { back() }
                else PaneButton("返回上一份", enabled = history.isNotEmpty(), style = PaneButtonStyle.Quiet) { back() }
                PaneIconButton(PaneIcons.Forward, "前进一份", enabled = future.isNotEmpty()) {
                    history.add(current)
                    current = future.removeAt(future.lastIndex)
                    restore = true
                }
                Spacer(Modifier.weight(1f))
                if (!narrow) PaneBadge("⌘ / Ctrl K")
            }
            Spacer(Modifier.height(12.dp))
            PaneTabs(names, current, onSelect = ::go)
            Spacer(Modifier.height(8.dp))
            PaneSeparator()
            key(current) {
                val enter = remember { Animatable(if (duration == 0) 1f else 0f) }
                LaunchedEffect(duration) { enter.animateTo(1f, tween(duration)) }
                PaneTextArea(editors[current], Modifier.fillMaxWidth().weight(1f).focusRequester(focus)
                    .graphicsLayer {
                        translationX = (1f - enter.value) * 10.dp.toPx()
                        alpha = enter.value
                    }.padding(12.dp), textStyle = LocalTextStyle.current.copy(lineHeight = 24.sp))
            }
            PaneSeparator()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Crossfade(current, Modifier.weight(1f), tween(duration)) {
                    PaneText(names[it], weight = FontWeight.Medium, color = colors.accent)
                }
                PaneText("长度  " + editors[current].text.length, color = colors.muted, size = 12.sp)
            }
        }
    }
}
