package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun App() {
    val rows = remember {
        val value = "🐾 https://a.example/1 https://b.example/2.\r\n@林 https://c.example/3"
        val ref = PaneReference("7", "@林", value.indexOf("@"), "east")
        val parts = PaneContentBlock.Text(value, listOf(ref)).linkParagraphs()
        check(parts.map { it.preview } == listOf("https://b.example/2", "https://c.example/3"))
        check(parts.last().text.references.single() == ref.copy(start = 0))
        check(parts.first().text.value.endsWith("/2."))
        parts
    }
    var group by remember { mutableStateOf("east") }
    var chosen by remember { mutableStateOf("") }
    var reads by remember { mutableIntStateOf(0) }
    var stopped by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            listOf("east", "west", "slow", "broken").forEach { name -> PaneButton(name) { group = name } }
        }
        PaneText("reads $reads stopped $stopped $chosen")
        rows.forEachIndexed { i, part ->
            if (i == 1) Spacer(Modifier.height(1400.dp))
            PaneRichText(part.text.value, references = part.text.references)
            PaneLinkPreview(checkNotNull(part.preview), providerKey = group, onOpen = { chosen = it }) { url ->
                val current = group
                reads++
                if (current == "broken") error("offline")
                if (current == "slow") try { delay(30000) } finally { stopped++ }
                PaneLinkMetadata("$current / $i", "Observation • $url")
            }
        }
    }
}
