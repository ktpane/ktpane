package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

@Composable
internal fun AvatarSettings(policy: FeedMediaPreferences) {
    val c = LocalPaneColors.current
    val ink = c.muted.copy(alpha = .36f)
    PaneText("外观 · 显示头像", color = c.muted, size = 13.sp, weight = FontWeight.Medium)
    PaneChoiceCards(listOf("显示", "隐藏"), if (policy.avatars) 0 else 1, preview = { index ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (index == 0) Spacer(Modifier.size(20.dp).background(ink, CircleShape))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Spacer(Modifier.width(32.dp).height(5.dp).background(ink, CircleShape))
                    Spacer(Modifier.width(21.dp).height(4.dp).background(ink, CircleShape))
                }
            }
            Spacer(Modifier.fillMaxWidth().height(5.dp).background(ink, CircleShape))
            Spacer(Modifier.fillMaxWidth(.67f).height(5.dp).background(ink, CircleShape))
        }
    }) { policy.changeAvatars(it == 0) }
    PaneText("隐藏动态、回复和提及候选的头像。当前身份和作者资料页仍会加载头像。", color = c.muted, size = 12.sp)
}

// The offline pages keep their illustrations. A local alias is not evidence
// that its signed profile applies to an offline sample with the same name.
private fun FeedState.info(writer: Int, signed: Boolean = tab == RELAY_TAB) =
    if (signed) relay.profile(writer) else null

@Composable
internal fun FeedAvatar(
    state: FeedState, writer: Int, size: Dp, always: Boolean = false, signed: Boolean = state.tab == RELAY_TAB,
) {
    if (!always && !state.mediaPreferences.avatars) return
    val info = state.info(writer, signed)
    if (info == null) Portrait(writer, size)
    else PaneResourceAvatar(info.pubkey, writers[writer].name, info.picture.takeIf(imageAccess::permits),
        size = size, allowedOrigins = imageAccess.origins)
}

@Composable
internal fun AuthorLink(
    state: FeedState, writer: Int, origin: String, description: String, size: Dp,
    modifier: Modifier = Modifier, details: @Composable ColumnScope.() -> Unit,
) {
    val author = writers[writer]
    val c = LocalPaneColors.current
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)
    LaunchedEffect(state.restoreFocus) {
        if (state.restoreFocus == origin) {
            withFrameNanos { }
            if (state.restoreFocus == origin && focus.requestFocus()) state.restoreFocus = null
        }
    }
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        PaneHoverCard(trigger = { anchor ->
            Row(anchor.focusRequester(focus).semantics { contentDescription = description }
                .then(if (focused) Modifier.border(2.dp, c.accent, shape) else Modifier)
                .clip(shape).pointerHoverIcon(PointerIcon.Hand)
                .clickable(source, null, role = Role.Button) {
                    if (state.profile?.writer != writer) state.profile = Profile(writer, origin)
                }, horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FeedAvatar(state, writer, size)
                Column {
                    PaneText(author.name, color = if (hovered) c.accent else c.ink,
                        weight = FontWeight.SemiBold, size = 15.sp, maxLines = 1)
                    details()
                }
            }
        }, width = 288.dp, delayMillis = 450) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FeedAvatar(state, writer, 48.dp)
                Column {
                    PaneText(author.name, weight = FontWeight.Bold)
                    PaneText("@"+author.handle, color = c.muted, size = 12.sp)
                }
            }
            val bio = state.info(writer)?.about ?: author.bio
            if (bio.isNotBlank()) PaneText(bio, color = c.muted, size = 13.sp, maxLines = 3)
        }
    }
}

@Composable
internal fun AuthorHeader(state: FeedState, writer: Int) {
    val author = writers[writer]
    val c = LocalPaneColors.current
    val info = state.info(writer)
    val picture = info?.picture?.takeIf(imageAccess::permits)
    val anchor = remember { FocusRequester() }
    var viewing by remember(writer, picture) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp).border(4.dp, c.canvas, CircleShape).padding(4.dp).clip(CircleShape)
                .then(if (picture == null) Modifier else Modifier.focusRequester(anchor)
                    .semantics { contentDescription = "放大头像 @" + author.handle }
                    .pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button) { viewing = true })) {
                FeedAvatar(state, writer, 88.dp, always = true)
            }
            Spacer(Modifier.weight(1f))
            if (state.tab == RELAY_TAB) {
                AuthorActions(state, writer)
                FollowButton(state, writer)
            } else {
                val following = writer in state.following
                PaneButton(if (following) "取消关注" else "关注作者",
                    style = if (following) PaneButtonStyle.Secondary else PaneButtonStyle.Primary) {
                    state.tap(state.following, writer)
                }
            }
        }
        PaneText(author.name, size = 18.sp, weight = FontWeight.Bold, maxLines = 1)
        PaneText("@"+author.handle, color = c.muted, maxLines = 1)
        if (state.tab == RELAY_TAB && state.account == writer && state.relay.role == "writer") FollowCount(state)
        val bio = info?.about ?: author.bio
        if (bio.isNotBlank()) PaneText(bio, color = c.muted)
    }
    if (viewing && picture != null) PaneImageViewer(
        listOf(PanePicture(picture, "@" + author.handle + " 的头像")), 0, {},
        onDismissRequest = { viewing = false }, returnFocus = anchor, allowedOrigins = imageAccess.origins)
}

/** Only an active signing identity can edit its own metadata. Previewing
 * unsubmitted input would contact the image host on each keystroke. */
@Composable
internal fun EditLocalProfile(state: FeedState, onClose: () -> Unit) {
    val relay = state.relay
    val author = state.account
    val c = LocalPaneColors.current
    val original = remember(author) { relay.profile(author) }
    val picture = remember(author) { TextFieldState(original?.picture.orEmpty()) }
    val about = remember(author) { TextFieldState(original?.about.orEmpty()) }
    val scope = rememberCoroutineScope()
    var failure by remember(author) { mutableStateOf("") }
    val url = picture.text.toString().trim()
    val authority = url.substringAfter("://", "").takeWhile { it !in "/?#" }
    val text = about.text.toString().trim()
    val invalid = when {
        url.isNotEmpty() && (!imageAccess.permits(url) ||
            url.any { it.isWhitespace() || it.isISOControl() || it == '\\' } ||
            authority.isEmpty() || '@' in authority) ->
            "请使用已允许的 HTTPS 图片站点，或清空头像地址。"
        url.encodeToByteArray().size > 2048 -> "头像地址过长。"
        text.encodeToByteArray().size > 4096 -> "简介过长。"
        else -> ""
    }
    PaneDialog("编辑本机资料", { if (!relay.busy) onClose() }, actions = {
        PaneButton("取消", enabled = !relay.busy, style = PaneButtonStyle.Quiet) { onClose() }
        PaneButton("保存资料", enabled = !relay.busy && invalid.isEmpty() && relay.role == "writer") {
            scope.launch {
                failure = ""
                if (relay.saveProfile(state, url, text)) {
                    onClose()
                    state.toast.show("已从本机中继读回资料")
                } else failure = "未能确认资料，输入已保留。请检查中继后重试。"
            }
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeedAvatar(state, author, 40.dp, always = true)
            PaneText("@" + writers[author].handle, weight = FontWeight.SemiBold)
        }
        PaneText("头像地址")
        PaneTextField(picture, Modifier.fillMaxWidth(), placeholder = "https://…", label = "头像地址", enabled = !relay.busy)
        PaneText("留空恢复默认头像。支持 " + imageAccess.origins.joinToString("、") { it.removePrefix("https://") } + "。", color = c.muted, size = 12.sp)
        PaneText("简介")
        PaneTextField(about, Modifier.fillMaxWidth(), placeholder = "介绍一下自己", label = "简介", enabled = !relay.busy)
        PaneText("向四个本机测试中继发送资料，至少读回一份才确认保存。显示远程头像时会访问图片站点。", color = c.muted, size = 12.sp)
        if (invalid.isNotEmpty() || failure.isNotEmpty()) PaneText(invalid.ifEmpty { failure }, color = c.danger)
    }
}
