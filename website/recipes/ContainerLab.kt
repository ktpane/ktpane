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
fun ContainerLab() {
    var custom by remember { mutableStateOf(false) }
    val medium = if (custom) 380.dp else 600.dp
    val large = if (custom) 700.dp else 960.dp
    @Composable
    fun indicator() {
        AdaptivePane(Modifier.fillMaxWidth(), mediumAt = medium, expandedAt = large) { size ->
            BoxWithConstraints(Modifier.fillMaxWidth().background(LocalPaneColors.current.tint).padding(vertical = 15.dp)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    PaneText(this@BoxWithConstraints.maxWidth.value.toInt().toString() + " dp · " + size.name)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(size.ordinal + 1) {
                            Spacer(Modifier.weight(1f).height(39.dp).background(LocalPaneColors.current.accent))
                        }
                    }
                }
            }
        }
    }
    var split by remember { mutableFloatStateOf(.33f) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneSwitch(custom, "使用 380 / 700 dp 断点") { custom = it }
        indicator()
        SplitPane(split, { split = it }, Modifier.fillMaxWidth().height(126.dp),
            minPaneWidth = 90.dp, start = { indicator() }, end = { indicator() })
    }
}
