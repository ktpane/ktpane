package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

/** No workbench imports. A running transport must never intercept the overlaid confirmation. */
@Composable
fun App() {
    var checked by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(true) }
    var source by remember { mutableIntStateOf(0) }
    PaneTheme(dark = true) {
        Column(Modifier.fillMaxSize().background(LocalPaneColors.current.surface)
            .verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaneButton("检查叠层") { open = true }
                PaneButton("挂载或释放") { show = !show }
                PaneButton("切换图片") { source = 1 - source }
            }
            PaneText("已确认 $checked 次")
            if (show) PaneVideoPreview("media/clock.mp4", "采样时钟", Modifier.widthIn(max = 720.dp))
            PaneResourceImage("media/$source.jpg", "试样 $source", Modifier.width(320.dp), 2f)
            Spacer(Modifier.height(860.dp))
            PaneText("结束")
        }
        PaneDialog(open, "解码时的输入", { open = false }, actions = {}) {
            PaneButton("确认命中", Modifier.fillMaxWidth()) { checked++; open = false }
        }
    }
}
