package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

private val networkModes = listOf("online", "offline", "denied", "auth", "readonly", "lost")
private val networkLabels = listOf("正常", "离线", "拒绝读取", "需要认证", "拒绝写入", "丢失回执")
private val roles = listOf("writer", "readonly", "guest")

@Composable
internal fun RelaySettings(state: FeedState) {
    val relay = state.relay
    val c = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    var editing by remember(relay.settings, state.account, relay.role) { mutableStateOf(false) }
    if (editing) {
        EditLocalProfile(state) { editing = false }
        return
    }
    PaneDialog(relay.settings, "中继与身份", { relay.settings = false },
        actions = { PaneButton("完成") { relay.settings = false } }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText("本机身份", Modifier.weight(1f), weight = FontWeight.SemiBold)
                if (relay.role == "writer") PaneButton("编辑本机资料", enabled = !relay.busy,
                    style = PaneButtonStyle.Quiet) { editing = true }
            }
            PaneSelect(listOf("签名 · @${writers[state.account].handle}", "只读", "访客"),
                roles.indexOf(relay.role), Modifier.fillMaxWidth(), enabled = !relay.busy) {
                relay.role = roles[it]
                state.syncDrafts()
            }
            if (relay.role == "writer") PaneButton("屏蔽列表", Modifier.fillMaxWidth(),
                enabled = relay.ready(state), style = PaneButtonStyle.Secondary) {
                relay.settings = false
                relay.muteError = ""
                relay.managingMutes = true
            }
            PaneText("只连接本机的四个独立测试中继。更改状态可验证断线和投递失败，重启后网络恢复正常。",
                color = c.muted, size = 12.sp)
            relay.statuses.forEachIndexed { i, status ->
                val label = when (status) {
                    "online" -> "订阅中"
                    "manual" -> "手动"
                    "auth" -> "未认证"
                    "denied" -> "被拒绝"
                    "offline" -> "重连中"
                    else -> "连接中"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PaneText("${'A' + i} · $label", Modifier.weight(1f), color = if (status == "online") c.ink else c.muted)
                    PaneSelect(networkLabels, networkModes.indexOf(relay.modes[i]), Modifier.weight(1.2f),
                        enabled = !relay.busy) { choice ->
                        scope.launch { relay.network(state, i, networkModes[choice]) }
                    }
                }
            }
            PaneSelect(listOf("发送至 A、B", "发送至 A、B、C", "发送至全部中继"),
                relay.targets - 2, Modifier.fillMaxWidth(), enabled = !relay.busy) { relay.targets = it + 2 }
            PaneSeparator()
            PaneText("实时收件测试", weight = FontWeight.SemiBold)
            PaneText("测试作者向 A、B 投递相同事件。新动态只通过订阅到达，点击提示后加入列表。", color = c.muted, size = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (count in listOf(12, 100)) {
                    PaneButton("投递 $count 条", Modifier.weight(1f), enabled = !relay.busy && "manual" !in relay.statuses,
                        style = PaneButtonStyle.Secondary) {
                        relay.settings = false
                        scope.launch { relay.sample(state, count) }
                    }
                }
            }
            val latest = relay.delivery
            val records = relay.pending + listOfNotNull(latest?.takeIf { it.confirmed })
            if (records.isNotEmpty()) {
                PaneSeparator()
                PaneText("待发与最近签收", weight = FontWeight.SemiBold)
                records.forEach { item ->
                    PaneText("${item.id.take(8)} · ${item.summary}")
                    PaneText(item.ack.mapIndexed { i, ok ->
                        "${'A' + i} " + if (ok) "已收" else "未确认"
                    }.joinToString("   "), color = c.muted, size = 12.sp)
                    if (!item.confirmed) PaneButton("重试 ${item.id.take(8)}", enabled = !relay.busy) {
                        scope.launch { relay.retry(state, item.id) }
                    }
                }
            }
        }
    }
}
