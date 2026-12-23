package dev.ktpane.app

// Public-API-only consumer check for the emoji picker family. Uses dev.ktpane.ui symbols only.
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    var page by remember { mutableStateOf(0) }
    var dark by remember { mutableStateOf(false) }
    val nav = listOf("页索引", "页面板", "页弹层", "页球面", "页反应", "页旧版")
    PaneTheme(dark) {
        Column(Modifier.fillMaxSize().background(LocalPaneColors.current.canvas).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                nav.forEachIndexed { i, label ->
                    PaneButton(label, style = if (page == i) PaneButtonStyle.Primary else PaneButtonStyle.Secondary) { page = i }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton("切换暗色") { dark = !dark }
                PaneText("当前页 " + nav[page])
            }
            when (page) {
                0 -> IndexPage()
                1 -> PanelPage()
                2 -> PopupPage()
                3 -> SpherePage()
                4 -> ReactionsPage()
                else -> LegacyPage()
            }
        }
    }
}

@Composable
private fun IndexPage() {
    val st = remember { PaneEmojiState(initialRecent = listOf("🎉", "🎉", "🚀"), initialTone = 2) }
    val woman = PaneEmojiIndex.entryFor("👩🏽‍💻")
    val flag = PaneEmojiIndex.entryFor("🇨🇳")
    val familyHits = PaneEmojiIndex.search(query = "family")
    PaneText("索引规模 " + PaneEmojiIndex.items.size + "/" + PaneEmojiIndex.groups.size + "/" + PaneEmojiIndex.baseItems.size)
    PaneText("初态 " + st.toneIndex + "/" + st.tone + "/" + st.recent.joinToString(","))
    PaneText("条目解析 " + (woman?.zhName ?: "无") + "/" + woman?.glyph(3) + "/" + woman?.glyph(0))
    PaneText("非肤色 " + flag?.glyph(5) + "/" + flag?.supportsTone)
    PaneText("索引搜索 " + PaneEmojiIndex.search(query = "woman technologist").firstOrNull()?.glyph +
        "/family数" + familyHits.size + "/首族名" + (familyHits.firstOrNull()?.name ?: "无"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneButton("设五档肤色") { st.setTone(5) }
        PaneButton("按字符串设肤色") { st.setSkinTone(PaneEmojiIndex.tones[1]) }
        PaneButton("清肤色") { st.setSkinTone(null) }
    }
    PaneText("当前肤色 " + st.toneIndex + "/" + st.tone)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneButton("灌40条最近") { repeat(40) { i -> st.record("g$i") } }
        PaneButton("清空最近") { st.clearRecent() }
    }
    PaneText("最近统计 " + st.recent.size + "/" + (st.recent.firstOrNull() ?: "空") + "/" + (st.recent.lastOrNull() ?: "空"))
}

@Composable
private fun PanelPage() {
    val st = rememberPaneEmojiState(initialRecent = listOf("🎉"))
    var sel by remember { mutableStateOf("") }
    var pickCount by remember { mutableIntStateOf(0) }
    val labels = listOf("肤A", "肤B", "肤C", "肤D", "肤E", "肤F")
    // Controlled recent override: always shows 🚀,🎉,👍 first regardless of state.recent.
    val controlledRecent = listOf("🚀", "🎉", "👍")
    PaneEmojiPicker(
        state = st, selected = sel, placeholder = "面板搜索", toneLabels = labels, columns = 6,
        height = 380.dp, autoFocusSearch = false, recent = controlledRecent,
        recentLabel = "固定最近", emptyText = "面板无结果",
    ) { g -> sel = g; pickCount++ }
    PaneText("面板选择 " + sel + "/次数" + pickCount + "/肤色" + st.toneIndex)
    PaneText("面板记录 " + st.recent.take(4).joinToString(","))
}

@Composable
private fun PopupPage() {
    val st = rememberPaneEmojiState()
    val btnState = rememberPaneEmojiState()
    val hostFocus = remember { FocusRequester() }
    val afterSelectFocus = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    var hostHits by remember { mutableIntStateOf(0) }
    var afterHits by remember { mutableIntStateOf(0) }
    var continuous by remember { mutableStateOf("") }
    var single by remember { mutableStateOf("") }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            PaneButton("外部触发A") { open = true }
        }
        PaneEmojiPickerPopup(
            open = open, onOpenChange = { open = it }, state = st, returnFocus = hostFocus,
            dismissOnSelect = false, placeholder = "弹层搜索", onSelect = { continuous += it },
        ) {
            PaneButton("弹层锚点") { open = !open }
        }
        PaneButton("宿主按钮A", modifier = Modifier.focusRequester(hostFocus)) { hostHits++ }
        PaneButton("选择后目标", modifier = Modifier.focusRequester(afterSelectFocus)) { afterHits++ }
        PaneEmojiPickerButton(
            state = btnState, label = "单次表情", dismissOnSelect = true,
            returnFocusOnSelect = afterSelectFocus, onSelect = { single = it },
        )
    }
    PaneText("弹层状态 " + (if (open) "开" else "关") + "/连续" + continuous + "/宿主次数" + hostHits)
    PaneText("单次结果 " + single + "/目标次数" + afterHits)
}

@Composable
private fun SpherePage() {
    val st = rememberPaneEmojiState()
    val soloSt = rememberPaneEmojiState()
    var sel by remember { mutableStateOf("") }
    val picks = remember { mutableStateListOf<String>() }
    var solo by remember { mutableStateOf(false) }
    var soloSel by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButton("切独立球面") { solo = !solo }
        PaneText("球面选择 " + sel + "/序列 " + picks.joinToString(","))
    }
    if (solo) {
        PaneText("独立选中 " + soloSel)
        PaneEmojiSphere(state = soloSt, selected = soloSel, placeholder = "独立球面搜索",
            autoFocusSearch = true, sphereSize = 210.dp) { g -> soloSel = g }
    } else {
        PaneEmojiPicker(state = st, selected = sel, layout = PaneEmojiLayout.Sphere,
            placeholder = "球面搜索", sphereSize = 210.dp, height = 424.dp,
            autoFocusSearch = true, showRecent = false,
            onRequestClose = { picks.add("close") }) { g -> sel = g; picks.add(g) }
        PaneText("球面尾部标记 " + picks.size)
    }
}

@Composable
private fun ReactionsPage() {
    var value by remember { mutableStateOf(setOf("❤️")) }
    val toggles = remember { mutableStateListOf<String>() }
    var moreSel by remember { mutableStateOf("") }
    PaneEmojiReactions(value = value, onToggle = { g ->
        toggles.add(g)
        value = if (g in value) value - g else value + g
    })
    PaneText("反应值 " + value.sorted().joinToString(",") + "/切换 " + toggles.joinToString(","))
    PaneEmojiReactions(value = setOf("🚀"), emojis = listOf("🔥", "🚀", "🌙"), moreLabel = "展开更多",
        onToggle = { toggles.add("自定义:" + it) }, onMoreSelect = { moreSel = it })
    PaneText("更多选择 " + moreSel + "/自定义切换 " + toggles.count { it.startsWith("自定义:") })
    PaneEmojiReactions(value = setOf("👍"), emojis = listOf("👍", "👎"), showMore = false,
        onToggle = { toggles.add("无加号:" + it) })
    PaneText("无加号切换 " + toggles.count { it.startsWith("无加号:") })
}

@Composable
private fun LegacyPage() {
    val legacyItems = listOf(
        PaneEmoji("🌟", "星星甲", "天体"),
        PaneEmoji("🌙", "月亮乙", "天体"),
        PaneEmoji("🔔", "铃铛丙", "器物"),
    )
    var legacySel by remember { mutableStateOf("") }
    PaneEmojiPicker(items = legacyItems, selected = legacySel, placeholder = "旧版搜索", allLabel = "全部旧项") {
        legacySel = it
    }
    PaneText("旧版选择 " + legacySel)

    // Full-index picker with includeFamilySequences toggle and custom font family parameter acceptance.
    val famState = rememberPaneEmojiState()
    var includeFam by remember { mutableStateOf(false) }
    var famSel by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButton("切换族序列") { includeFam = !includeFam }
        PaneText("族序列开关 " + includeFam)
    }
    PaneEmojiPicker(state = famState, selected = famSel, includeFamilySequences = includeFam,
        placeholder = "族搜索", showRecent = false, autoFocusSearch = false, height = 320.dp,
        emojiFontFamily = FontFamily.Monospace) { famSel = it }
    PaneText("族选择 " + famSel)
    PaneText("首族序列 " + (PaneEmojiIndex.search(query = "family").firstOrNull()?.glyph ?: "无"))
}
