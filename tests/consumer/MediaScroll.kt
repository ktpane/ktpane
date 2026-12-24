@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun mediaScene(): String? = js("new URLSearchParams(window.location.search).get('scene')")

@Composable
fun App() {
    when (mediaScene()) {
        "anchor" -> AnchorScene()
        "carousel-bounds" -> CarouselBoundsScene()
        "carousel-wide" -> CarouselWideScene()
        "carousel-compact" -> CarouselCompactScene()
        "carousel-rtl" -> CarouselRtlScene()
        "carousel-drag" -> CarouselDragScene()
        "carousel-bad-zero" -> PaneCarousel(0, 0, {}) {}
        "carousel-bad-index" -> PaneCarousel(3, 5, {}) {}
        "media" -> ImageScene()
        "avatars" -> AvatarResScene()
        else -> ScrollScene()
    }
}

@Composable
private fun ScrollScene() {
    val ls = rememberScrollState()
    val rs = rememberScrollState()
    val fillState = rememberScrollState()
    val emptyState = rememberScrollState()
    var outerKeys by remember { mutableIntStateOf(0) }
    var tailClicks by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().padding(16.dp)
            .onKeyEvent { ev -> if (ev.type == KeyEventType.KeyDown) outerKeys++; false },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaneText("ls=${ls.value}/${ls.maxValue} rs=${rs.value}/${rs.maxValue} es=${emptyState.value}/${emptyState.maxValue} outerKeys=$outerKeys tail=$tailClicks fill=${fillState.value}/${fillState.maxValue}")
        PaneButton("左滚区前置", style = PaneButtonStyle.Secondary) {}
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PaneScrollArea(
                modifier = Modifier.width(260.dp).semantics { contentDescription = "左滚动区" },
                height = 160.dp, state = ls,
            ) {
                repeat(20) { i -> PaneText("左栏第${i}条内容行", Modifier.height(30.dp)) }
            }
            PaneScrollArea(
                modifier = Modifier.width(260.dp).semantics { contentDescription = "右滚动区" },
                height = 160.dp, state = rs,
            ) {
                repeat(20) { i -> PaneText("右栏第${i}条内容行", Modifier.height(30.dp)) }
            }
            PaneScrollArea(
                modifier = Modifier.width(200.dp).semantics { contentDescription = "空滚动区" },
                height = 160.dp, state = emptyState,
            ) {}
        }
        Box(Modifier.size(width = 220.dp, height = 110.dp)) {
            PaneScrollArea(height = Dp.Unspecified, state = fillState,
                modifier = Modifier.semantics { contentDescription = "自适应滚动区" }) {
                repeat(20) { i -> PaneText("填充第${i}行", Modifier.height(30.dp)) }
            }
        }
        PaneButton("空滚动区后置", style = PaneButtonStyle.Secondary) { tailClicks++ }
    }
}

@Composable
private fun AnchorScene() {
    val scope = rememberCoroutineScope()
    val lState = rememberLazyListState()
    var rows by remember { mutableStateOf((0 until 40).map { "行" + it.toString().padStart(2, '0') }) }
    var anchor by remember { mutableStateOf<PaneReadingAnchor?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var restoreCount by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("aKey=${anchor?.key ?: "none"} aOff=${anchor?.offset ?: -1} aIdx=${anchor?.index ?: -1} rowsN=${rows.size} ancInRows=${anchor?.let { a -> rows.contains(a.key) } ?: false} first=${lState.firstVisibleItemIndex}:${lState.firstVisibleItemScrollOffset} page=$page rc=$restoreCount")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("滚到中段", style = PaneButtonStyle.Quiet) {
                scope.launch { lState.scrollToItem(15, 12) }
            }
            PaneButton("记录锚点", style = PaneButtonStyle.Quiet) { anchor = lState.readingAnchor() }
            PaneButton("前插20项", style = PaneButtonStyle.Quiet) {
                rows = (0 until 20).map { "新" + it.toString().padStart(2, '0') } + rows
            }
            PaneButton("恢复锚点", style = PaneButtonStyle.Quiet) {
                val a = anchor ?: return@PaneButton
                scope.launch { lState.restoreAnchor(a, rows); restoreCount++ }
            }
            PaneButton("删锚点键", style = PaneButtonStyle.Quiet) {
                anchor?.let { a -> rows = rows.filter { it != a.key } }
            }
            PaneButton("滚到顶部", style = PaneButtonStyle.Quiet) { scope.launch { lState.scrollToItem(0, 0) } }
            PaneButton(if (page == 0) "切到详情页" else "返回列表页", style = PaneButtonStyle.Quiet) { page = if (page == 0) 1 else 0 }
        }
        if (page == 0) {
            LazyColumn(Modifier.width(360.dp).height(240.dp), state = lState) {
                items(rows, key = { it }) { item ->
                    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.CenterStart) {
                        PaneText(item)
                    }
                }
            }
        } else {
            Box(Modifier.width(360.dp).height(240.dp), contentAlignment = Alignment.Center) {
                PaneText("详情页占位内容")
            }
        }
    }
}

@Composable
private fun CarouselBoundsScene() {
    var count by remember { mutableIntStateOf(5) }
    var cur by remember { mutableIntStateOf(0) }
    var loop by remember { mutableStateOf(false) }
    var accept by remember { mutableStateOf(true) }
    var reqCalls by remember { mutableIntStateOf(0) }
    var lastReq by remember { mutableIntStateOf(-1) }
    var singleReq by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("cb cur=$cur count=$count loop=$loop accept=$accept req=$reqCalls last=$lastReq single=$singleReq")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneButton("轮播前置", style = PaneButtonStyle.Quiet) {}
            PaneButton("开循环", style = PaneButtonStyle.Quiet) { loop = true }
            PaneButton("关循环", style = PaneButtonStyle.Quiet) { loop = false }
            PaneButton("开接收", style = PaneButtonStyle.Quiet) { accept = true }
            PaneButton("拒收模式", style = PaneButtonStyle.Quiet) { accept = false }
            PaneButton("设为第0页", style = PaneButtonStyle.Quiet) { cur = 0 }
            PaneButton("缩减页数到3并夹紧", style = PaneButtonStyle.Quiet) {
                count = 3
                if (cur >= count) cur = count - 1
            }
        }
        PaneCarousel(
            count = count,
            current = cur,
            onSelect = { next ->
                reqCalls++
                lastReq = next
                if (accept) cur = next
            },
            modifier = Modifier.width(600.dp),
            loop = loop,
            previousLabel = "主上一页",
            nextLabel = "主下一页",
        ) { p ->
            PaneText("页面正文$p")
        }
        PaneCarousel(
            count = 1, current = 0,
            onSelect = { singleReq++ },
            modifier = Modifier.width(400.dp),
            previousLabel = "单上一页",
            nextLabel = "单下一页",
        ) { PaneText("唯一单页内容") }
    }
}

@Composable
private fun CarouselWideScene() {
    var cur by remember { mutableIntStateOf(0) }
    var calls by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("wide cur=$cur calls=$calls")
        PaneCarousel(
            count = 40, current = cur,
            onSelect = { cur = it; calls++ },
            modifier = Modifier.width(600.dp),
            previousLabel = "宽上一页", nextLabel = "宽下一页",
        ) { p -> PaneText("宽页内容$p") }
    }
}

@Composable
private fun CarouselCompactScene() {
    var cur by remember { mutableIntStateOf(0) }
    var calls by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("compact cur=$cur calls=$calls")
        PaneCarousel(
            count = 40, current = cur,
            onSelect = { cur = it; calls++ },
            modifier = Modifier.width(260.dp),
            previousLabel = "窄上一页", nextLabel = "窄下一页",
        ) { p -> PaneText("窄页内容$p") }
    }
}

@Composable
private fun CarouselRtlScene() {
    var cur by remember { mutableIntStateOf(0) }
    var calls by remember { mutableIntStateOf(0) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneText("rtl cur=$cur calls=$calls")
            PaneButton("RTL外部前置", style = PaneButtonStyle.Quiet) {}
            PaneCarousel(
                count = 5, current = cur,
                onSelect = { cur = it; calls++ },
                modifier = Modifier.width(500.dp),
                previousLabel = "右上一页", nextLabel = "右下一页",
            ) { p -> PaneText("右页内容$p") }
        }
    }
}

@Composable
private fun CarouselDragScene() {
    var cur by remember { mutableIntStateOf(0) }
    var calls by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("drag cur=$cur calls=$calls")
        PaneButton("拖动前置", style = PaneButtonStyle.Quiet) {}
        PaneCarousel(
            count = 5, current = cur,
            onSelect = { cur = it; calls++ },
            modifier = Modifier.width(600.dp),
            previousLabel = "拖上一页", nextLabel = "拖下一页",
        ) { p -> PaneText("拖页内容$p") }
    }
}

@Composable
private fun ImageScene() {
    val crossOriginsState = remember { mutableStateOf<List<String>>(emptyList()) }
    val raceSource = remember { mutableStateOf("/img/fast-blue.png") }
    var viewerOpen by remember { mutableStateOf(false) }
    var viewerIdx by remember { mutableIntStateOf(0) }
    var idxCalls by remember { mutableIntStateOf(0) }
    var dismissCalls by remember { mutableIntStateOf(0) }
    var autoRemoveTrigger by remember { mutableStateOf(false) }
    var triggerMounted by remember { mutableStateOf(true) }
    var afterBtnClicks by remember { mutableIntStateOf(0) }
    val viewerFocus = remember { FocusRequester() }

    LaunchedEffect(viewerOpen, autoRemoveTrigger) {
        if (viewerOpen && autoRemoveTrigger) {
            delay(700)
            triggerMounted = false
        }
    }

    val pictures = listOf(
        PanePicture("/img/view-one.png", "查看图一", 1f, true),
        PanePicture("/img/view-two.png", "查看图二", 1f, true),
    )
    if (viewerOpen) {
        PaneImageViewer(
            items = pictures,
            index = viewerIdx,
            onIndexChange = { viewerIdx = it; idxCalls++ },
            onDismissRequest = { viewerOpen = false; dismissCalls++ },
            returnFocus = viewerFocus,
            allowedOrigins = listOf("https://media.invalid"),
            loop = false,
            panOnZoom = false,
        )
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("im crossOrigins=${crossOriginsState.value.joinToString(",")} race=${raceSource.value} viewer=$viewerOpen/$viewerIdx idxC=$idxCalls dis=$dismissCalls trig=$triggerMounted autoRm=$autoRemoveTrigger after=$afterBtnClicks")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneResourceImage("/img/ok-blue.png", "正常蓝插图", Modifier.width(150.dp), ratio = 1f)
            PaneResourceImage("/img/flaky.png", "易损插图", Modifier.width(150.dp), ratio = 1f)
            PaneResourceImage("https://media.invalid/pic.png", "跨源插图", Modifier.width(150.dp), ratio = 1f,
                allowedOrigins = crossOriginsState.value)
            Box(Modifier.width(150.dp)) {
                PaneResourceImage(raceSource.value, "竞态插图", Modifier.fillMaxWidth(), ratio = 1f)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("切到慢红", style = PaneButtonStyle.Quiet) { raceSource.value = "/img/slow-red.png" }
            PaneButton("切到快蓝", style = PaneButtonStyle.Quiet) { raceSource.value = "/img/fast-blue.png" }
            PaneButton("错源授权", style = PaneButtonStyle.Quiet) { crossOriginsState.value = listOf("https://other.invalid") }
            PaneButton("正确源授权", style = PaneButtonStyle.Quiet) { crossOriginsState.value = listOf("https://media.invalid") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (triggerMounted) {
                PaneButton("打开查看器", Modifier.focusRequester(viewerFocus)) {
                    viewerIdx = 0
                    viewerOpen = true
                }
            }
            PaneButton("安排删触发器", style = PaneButtonStyle.Quiet) { autoRemoveTrigger = true }
            PaneButton("越界打开查看器", style = PaneButtonStyle.Quiet) {
                autoRemoveTrigger = false
                viewerIdx = 99
                viewerOpen = true
            }
            PaneButton("查看器后按钮", style = PaneButtonStyle.Secondary) { afterBtnClicks++ }
        }
    }
}

private val AvatarGreen = Color(0xFF33AA55)
private val AvatarMagenta = Color(0xFFEE22AA)

@Composable
private fun AvatarResScene() {
    var swIdentity by remember { mutableStateOf("id-blue") }
    var swSource by remember { mutableStateOf("/img/av-fast-blue.png") }
    var memberLast by remember { mutableIntStateOf(-1) }
    var memberCalls by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText("av id=$swIdentity src=$swSource m=$memberLast/$memberCalls")
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            PaneResourceAvatar(identity = "id-ok", name = "正常头像人", source = "/img/av-fast-blue.png", size = 64.dp,
                placeholder = { Box(Modifier.fillMaxSize().background(AvatarGreen)) },
                fallback = { Box(Modifier.fillMaxSize().background(AvatarMagenta)) })
            PaneResourceAvatar(identity = "id-bad", name = "坏图头像人", source = "/img/av-bad.png", size = 64.dp,
                placeholder = { Box(Modifier.fillMaxSize().background(AvatarGreen)) },
                fallback = { Box(Modifier.fillMaxSize().background(AvatarMagenta)) })
            PaneResourceAvatar(identity = "id-denied", name = "未授权头像人", source = "https://media.invalid/av-denied.png", size = 64.dp,
                allowedOrigins = emptyList(),
                placeholder = { Box(Modifier.fillMaxSize().background(AvatarGreen)) },
                fallback = { Box(Modifier.fillMaxSize().background(AvatarMagenta)) })
            PaneResourceAvatar(identity = swIdentity, name = "切换头像人", source = swSource, size = 72.dp,
                placeholder = { Box(Modifier.fillMaxSize().background(AvatarGreen)) },
                fallback = { Box(Modifier.fillMaxSize().background(AvatarMagenta)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("切到慢红头像", style = PaneButtonStyle.Quiet) {
                swIdentity = "id-slow-red"; swSource = "/img/av-slow-red.png"
            }
            PaneButton("切回快蓝头像", style = PaneButtonStyle.Quiet) {
                swIdentity = "id-blue"; swSource = "/img/av-fast-blue.png"
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(500.dp)) {
                PaneAvatarGroup(
                    names = listOf("宽甲", "宽乙", "宽丙", "宽丁", "宽戊"),
                    maxVisible = 3, size = 36.dp, overlap = 9.dp,
                    expandLabel = "宽展开成员", collapseLabel = "宽收起成员",
                    onMemberClick = { index -> memberLast = index; memberCalls++ },
                )
            }
            Box(Modifier.width(92.dp)) {
                PaneAvatarGroup(
                    names = listOf("窄甲", "窄乙", "窄丙", "窄丁"),
                    maxVisible = 3, size = 36.dp, overlap = 9.dp,
                    expandLabel = "窄展开成员", collapseLabel = "窄收起成员",
                    onMemberClick = { index -> memberLast = 100 + index; memberCalls++ },
                )
            }
        }
    }
}
