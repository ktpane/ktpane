package dev.ktpane.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** A message with caller-rendered body blocks. The identity survives streaming edits. */
@Composable
fun PaneMessage(
    messageId: Any,
    modifier: Modifier = Modifier,
    outgoing: Boolean = false,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    key(messageId) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start) {
            content()
            actions()
        }
    }
}

/**
 * Controlled disclosure for a changing list of steps. Use unique, stable keys,
 * including all nested calls when sharing an expansion set. Render child traces
 * inside [detail]. Inspecting a step never invokes the underlying tool.
 */
@Composable
fun <T> PaneTrace(
    steps: List<T>,
    key: (T) -> String,
    expanded: Set<String>,
    onExpandedChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable RowScope.(T) -> Unit,
    detail: @Composable (T) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        steps.forEach { step ->
            val id = key(step)
            androidx.compose.runtime.key(id) {
                val open = id in expanded
                val interaction = remember { MutableInteractionSource() }
                fun toggle() = onExpandedChange(if (open) expanded - id else expanded + id)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = LocalPaneMetrics.current.controlHeight)
                        .controlFrame(interaction)
                        .semantics {
                            if (open) collapse { toggle(); true } else expand { toggle(); true }
                        }
                        .clickable(interaction, null, role = Role.Button, onClick = ::toggle)
                        .padding(horizontal = 3.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    header(step)
                    DisclosureMark(open)
                }
                DisclosureBody(open) { detail(step) }
            }
        }
    }
}
