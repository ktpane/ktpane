package dev.ktpane.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    val suppliers = listOf("east", "west")
    val people = remember { suppliers.map { supplier ->
        PaneSuggestionSource('@', supplier, supplier) {
            listOf(PaneSuggestion("7", "林", supplier, "@林"))
        }
    } }
    var selected by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("正常") }
    var picked by remember { mutableStateOf("") }
    val current = suppliers[selected]
    val origins = if (status == "拒绝") emptyList() else listOf("https://$current.invalid")
    Column(Modifier.widthIn(max = 372.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneChoiceCards(suppliers, selected, preview = { i ->
            PaneResourceAvatar(suppliers[i], "林", null, size = 28.dp)
        }) { selected = it }
        PaneSwitch(shown, "头像") { shown = it }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (mode in listOf("正常", "拒绝", "破损", "慢速")) {
                PaneButton(mode, style = PaneButtonStyle.Secondary) { status = mode }
            }
        }
        val file = when (status) {
            "破损" -> "broken"
            "慢速" -> "slow"
            else -> "ok"
        }
        PaneHoverCard(trigger = { anchor ->
            Row(anchor.clickable(role = Role.Button) { picked = "打开 $current" },
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown) PaneResourceAvatar("$current:7", "林", "https://$current.invalid/$file.png",
                    size = 52.dp, allowedOrigins = origins)
                PaneText("库管员")
            }
        }, delayMillis = 160) {
            PaneText("值班室 $current")
        }
        PaneText("选择 $picked")
        PaneComposer(rememberTextFieldState(), people, suggestionLeading = {
            if (shown) PaneResourceAvatar(it.source + it.id, it.label, null, size = 24.dp)
        }, placeholder = "查找库管员", onPick = { picked = it.source + it.id })
    }
}
