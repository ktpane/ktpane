@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.PaneMediaOrigins
import dev.ktpane.ui.*

private fun origins(name: String): String = js("document.querySelector('meta[name=fieldnotes-' + name + ']')?.content || ''")
private fun access(name: String) = PaneMediaOrigins(origins(name).split(" ").filter { it.isNotBlank() })
internal val imageAccess by lazy { access("images") }
private val videoAccess by lazy { access("videos") }

internal enum class WarningMode(val key: String, val label: String) {
    Hide("hide", "完全隐藏"), Warn("hide_content", "隐藏正文"), Show("show", "直接显示")
}

@Stable
internal class FeedMediaPreferences {
    // Device policy outlives a page. A manual reveal is never stored here.
    var avatars by mutableStateOf(
        DraftStore.read("settings", "device", "profilePictureAutoLoadPolicy") !in setOf("never", "wifi-only")
    )
        private set
    var automatic by mutableStateOf(DraftStore.read("settings", "device", "mediaAutoLoadPolicy") != "never")
        private set
    var hideMentions by mutableStateOf(DraftStore.read("settings", "device", "hideContentMentioningMutedUsers") == "true")
        private set
    fun changeMentions(enabled: Boolean) = save("hideContentMentioningMutedUsers", enabled.toString()) { hideMentions = enabled }
    var warnings by mutableStateOf(
        DraftStore.read("settings", "device", "nsfwDisplayPolicy")?.let { value ->
            WarningMode.entries.find { it.key == value }
        } ?: WarningMode.Warn
    )
        private set
    fun changeWarnings(mode: WarningMode) = save("nsfwDisplayPolicy", mode.key) { warnings = mode }
    var links by mutableStateOf(DraftStore.read("settings", "device", "showLinkPreviews") != "false")
        private set
    var summaries by mutableStateOf(DraftStore.read("settings", "device", "remoteLinkSummaries") == "true")
        private set
    var autoplay by mutableStateOf(DraftStore.read("settings", "device", "autoplay") != "false")
        private set
    var loop by mutableStateOf(DraftStore.read("settings", "device", "videoLoop") == "true")
        private set
    var writeFailed by mutableStateOf(false)
        private set

    private fun save(key: String, value: String, apply: () -> Unit) {
        writeFailed = !DraftStore.write("settings", "device", key, value)
        if (!writeFailed) apply()
    }

    fun changeAvatars(enabled: Boolean) =
        save("profilePictureAutoLoadPolicy", if (enabled) "always" else "never") { avatars = enabled }
    fun change(enabled: Boolean) = save("mediaAutoLoadPolicy", if (enabled) "always" else "never") { automatic = enabled }
    fun changeLinks(enabled: Boolean) = save("showLinkPreviews", enabled.toString()) { links = enabled }
    fun changeSummaries(enabled: Boolean) = save("remoteLinkSummaries", enabled.toString()) { summaries = enabled }
    fun changeAutoplay(enabled: Boolean) = save("autoplay", enabled.toString()) { autoplay = enabled }
    fun changeLoop(enabled: Boolean) = save("videoLoop", enabled.toString()) { loop = enabled }
}

@Composable
internal fun MediaSettings(policy: FeedMediaPreferences) {
    val colors = LocalPaneColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        PaneText("常规 · 媒体", color = colors.muted, size = 13.sp, weight = FontWeight.Medium)
        SettingChoice("自动加载媒体文件", listOf("始终", "从不"), if (policy.automatic) 0 else 1) {
            policy.change(it == 0)
        }
        PaneText(if (policy.automatic) "允许加载受信任站点的正文图片和短片。" else "展开动态或点击编辑器预览时才加载媒体。",
            color = colors.muted, size = 12.sp)
        val links = LocalFeedLinks.current
        PaneSwitch(policy.links, "链接预览", Modifier.fillMaxWidth(), onCheckedChange = policy::changeLinks)
        PaneSwitch(policy.summaries, "允许联网获取摘要", Modifier.fillMaxWidth()) {
            policy.changeSummaries(it)
            if (!policy.summaries) links.reset()
        }
        PaneText("开启联网后，预览会将完整网址发送到 scout.jumble.social。自动加载关闭时，仅主动查看本机讨论会获取摘要。",
            color = colors.muted, size = 12.sp)
        PaneSwitch(policy.autoplay, "视频自动播放", Modifier.fillMaxWidth(), onCheckedChange = policy::changeAutoplay)
        PaneSwitch(policy.loop, "视频循环播放", Modifier.fillMaxWidth(), onCheckedChange = policy::changeLoop)
        PaneSeparator()
        PaneSwitch(policy.hideMentions, "隐藏提及已屏蔽用户的内容", Modifier.fillMaxWidth(), onCheckedChange = policy::changeMentions)
        SettingChoice("敏感内容", WarningMode.entries.map { it.label }, policy.warnings.ordinal) {
            policy.changeWarnings(WarningMode.entries[it])
        }
        PaneSeparator()
        AvatarSettings(policy)
        if (policy.writeFailed) PaneText("无法保存，原设置已保留。请重试。", color = colors.danger, size = 12.sp)
        PaneSeparator()
        Spacer(Modifier.height(1.dp))
    }
}

@Composable
private fun SettingChoice(title: String, options: List<String>, selected: Int, change: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 290.dp) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneText(title)
            PaneSelect(options, selected, Modifier.fillMaxWidth()) { change(it) }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            PaneText(title, Modifier.weight(1f))
            PaneSelect(options, selected, Modifier.width(140.dp)) { change(it) }
        }
    }
}

/** Hoist above lazy cells. A fresh page gets a fresh set, even for the same signed event. */
@Stable
internal class FeedMediaPage(val policy: FeedMediaPreferences) {
    private val revealed = mutableStateMapOf<String, Boolean>()
    private fun key(entry: Entry) = entry.eventId ?: "sample-${entry.id}"
    fun visible(entry: Entry) = policy.automatic || revealed[key(entry)] == true
    fun reveal(entry: Entry) { revealed[key(entry)] = true }
}

internal val LocalFeedMedia = staticCompositionLocalOf<FeedMediaPage> { error("Missing feed page") }
internal data class FeedMediaPages(val timeline: FeedMediaPage, val thread: FeedMediaPage, val author: FeedMediaPage)

@Composable
internal fun rememberMediaPages(state: FeedState): FeedMediaPages {
    val timeline = remember(state.tab, state.account, state.relay.role, state.mediaPreferences.warnings) { FeedMediaPage(state.mediaPreferences) }
    val thread = remember(timeline, state.selected?.id) { FeedMediaPage(state.mediaPreferences) }
    val author = remember(timeline, state.profile) { FeedMediaPage(state.mediaPreferences) }
    return remember(timeline, thread, author) { FeedMediaPages(timeline, thread, author) }
}

private val supported = setOf("png", "jpg", "jpeg", "webp", "gif")
private val clips = setOf("mp4", "webm")
private fun filename(url: String) =
    url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "").substringAfterLast('/')

private fun classifyPicture(url: String): PanePicture? {
    val file = filename(url)
    if (file.substringAfterLast('.', "").lowercase() !in supported) return null
    return PanePicture(url, file.take(96))
}

private fun classifyVideo(url: String): PaneContentBlock.Video? {
    val file = filename(url)
    if (file.substringAfterLast('.', "").lowercase() !in clips) return null
    return PaneContentBlock.Video(url, file.take(96))
}

@Composable
internal fun FeedBody(post: Entry, onMention: ((Int) -> Unit)? = null) {
    val page = LocalFeedMedia.current
    @Composable fun body() {
        FeedContent(post.body, post.mentions, page.visible(post), { page.reveal(post) }, onMention, page.policy)
    }
    DeferredNote(post.sensitive && page.policy.warnings != WarningMode.Show, post, "敏感内容") { body() }
}

@Composable
internal fun DeferredNote(hidden: Boolean, post: Entry, reason: String, body: @Composable () -> Unit) {
    if (!hidden) return body()
    val page = LocalFeedMedia.current
    // This is local to the mounted card. Unmounting or changing scope closes it.
    var revealed by remember(page, post.eventId, reason) { mutableStateOf(false) }
    if (!revealed) Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
        PaneText(reason, color = LocalPaneColors.current.muted, size = 14.sp, weight = FontWeight.Medium)
    }
    PaneDeferredContent(revealed, { revealed = true }, "临时显示此笔记",
        modifier = if (revealed) Modifier else Modifier.fillMaxWidth().wrapContentWidth()
            .widthIn(max = 168.dp).padding(vertical = 4.dp),
        icon = FeedGlyph.eye) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) { body() }
    }
}

/** Explicit preview never grants a reveal to the list or the published event. */
@Composable
internal fun FeedPreview(value: String, mentions: List<PaneReference>) {
    FeedContent(value.ifBlank { "暂无内容" }, mentions, true, {}, null, null)
}

@Composable
private fun FeedContent(
    value: String, mentions: List<PaneReference>, show: Boolean,
    onReveal: () -> Unit, onMention: ((Int) -> Unit)?, playback: FeedMediaPreferences?,
) {
    val blocks = remember(value, mentions) {
        paneContentBlocks(value, mentions, ::classifyVideo, ::classifyPicture)
    }
    if (blocks.all { it is PaneContentBlock.Text }) {
        FeedParagraph(PaneContentBlock.Text(value, mentions), onMention, playback == null)
        return
    }
    val gallery = remember(blocks) { FeedGallery(blocks) }
    // Keep ordinary text and rejected links visible. A click can only show
    // the media our application is allowed to request.
    if (!show || gallery.count == 0) {
        for (part in gallery.parts) FeedProse(part, onMention, playback == null)
        if (gallery.count == 0) return
    }
    PaneDeferredContent(show, onReveal, "显示 ${gallery.count} 项媒体内容", Modifier.fillMaxWidth()) {
        FeedMediaBlocks(gallery, playback, onMention)
    }
}

private sealed interface FeedPart {
    data class Paragraph(val text: PaneContentBlock.Text) : FeedPart
    data class Unavailable(val source: String, val label: String) : FeedPart
    data class Gallery(val offset: Int, val items: List<PanePicture>) : FeedPart
    data class Clip(val video: PaneContentBlock.Video) : FeedPart
}

/** Keep display order, including duplicate URLs, and exclude denied links from the viewer. */
private class FeedGallery(blocks: List<PaneContentBlock>) {
    val pictures = mutableListOf<PanePicture>()
    val parts = buildList<FeedPart> {
        for (block in blocks) when (block) {
            is PaneContentBlock.Text -> add(FeedPart.Paragraph(block))
            is PaneContentBlock.Video -> add(if (videoAccess.permits(block.source)) FeedPart.Clip(block)
                else FeedPart.Unavailable(block.source, "未授权的视频来源"))
            is PaneContentBlock.Pictures -> {
                var start = pictures.size
                fun flush() {
                    if (start < pictures.size) add(FeedPart.Gallery(start, pictures.subList(start, pictures.size).toList()))
                    start = pictures.size
                }
                for (picture in block.items) {
                    if (imageAccess.permits(picture.source)) pictures.add(picture)
                    else {
                        flush()
                        add(FeedPart.Unavailable(picture.source, "未授权的图片来源"))
                    }
                }
                flush()
            }
        }
    }
    val count = pictures.size + parts.count { it is FeedPart.Clip }
    val sections = parts.count { it is FeedPart.Clip || it is FeedPart.Gallery }
}

@Composable
private fun FeedParagraph(text: PaneContentBlock.Text, onMention: ((Int) -> Unit)?, readOnly: Boolean) {
    val links = LocalFeedLinks.current
    val prefs = links.state.mediaPreferences
    if (!prefs.links || !prefs.automatic || !text.value.contains("://")) {
        FeedText(text.value, mentions = text.references, onMention = onMention, readOnly = readOnly)
        return
    }
    val paragraphs = remember(text) { text.linkParagraphs(::ordinaryLink) }
    for ((run, url) in paragraphs) {
        FeedText(run.value, mentions = run.references, onMention = onMention, readOnly = readOnly)
        if (url != null) links.Card(url, readOnly)
    }
}

@Composable
private fun FeedProse(part: FeedPart, onMention: ((Int) -> Unit)?, readOnly: Boolean) {
    when (part) {
        is FeedPart.Paragraph -> FeedParagraph(part.text, onMention, readOnly)
        is FeedPart.Unavailable -> {
            PaneText(part.label, color = LocalPaneColors.current.muted, size = 12.sp)
            FeedText(part.source, readOnly = readOnly)
        }
        is FeedPart.Clip, is FeedPart.Gallery -> Unit
    }
}

// PaneList virtualizes events. A single long event may still contain dozens of
// independent media sections. Retain one extra window on either side and the
// last measured height, without adding a nested scrolling surface.
@Composable
private fun FeedMediaSection(windowed: Boolean, placeholderRatio: Float, content: @Composable () -> Unit) {
    if (!windowed) {
        content()
        return
    }
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    var nearby by remember { mutableStateOf(false) }
    var measured by remember(window.width) { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().onGloballyPositioned {
        val y = it.positionInWindow().y
        nearby = y < 2f * window.height && y + it.size.height > -window.height
    }) {
        if (nearby) {
            Box(Modifier.fillMaxWidth().onGloballyPositioned { measured = it.size.height }) { content() }
        } else if (measured > 0) {
            Spacer(Modifier.height(with(density) { measured.toDp() }))
        } else {
            Spacer(Modifier.fillMaxWidth().aspectRatio(placeholderRatio))
        }
    }
}

@Composable
private fun FeedMediaBlocks(gallery: FeedGallery, playback: FeedMediaPreferences?, onMention: ((Int) -> Unit)?) {
    var opened by remember(gallery) { mutableIntStateOf(-1) }
    var anchor by remember(gallery) { mutableStateOf<FocusRequester?>(null) }
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) { window.height.toDp().coerceAtLeast(1.dp) }
    val windowed = gallery.sections > 2
    key(gallery) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (part in gallery.parts) when (part) {
                is FeedPart.Paragraph, is FeedPart.Unavailable -> FeedProse(part, onMention, playback == null)
                is FeedPart.Clip -> FeedMediaSection(windowed, 16f / 9f) {
                    PaneVideoPreview(
                        part.video.source, part.video.description, Modifier.fillMaxWidth(),
                        allowedOrigins = videoAccess.origins,
                        autoplay = playback?.autoplay == true, loop = playback?.loop == true,
                        failure = { message, retry ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                PaneText(message, color = LocalPaneColors.current.muted, size = 12.sp)
                                FeedText(part.video.source, readOnly = playback == null)
                                PaneButton("重新载入", style = PaneButtonStyle.Secondary, onClick = retry)
                            }
                        },
                    )
                }
                is FeedPart.Gallery -> FeedMediaSection(windowed, 2f) {
                    PaneMediaGallery(
                        part.items, Modifier.fillMaxWidth(), imageAccess.origins,
                        maxHeight = if (part.items.size == 1) height else 350.dp,
                        enableViewer = false,
                        onOpen = if (playback == null) null else { index, trigger ->
                            anchor = trigger
                            opened = part.offset + index
                        },
                    )
                }
            }
        }
    }
    if (opened in gallery.pictures.indices) {
        PaneImageViewer(gallery.pictures, opened, { opened = it }, { opened = -1 },
            anchor, imageAccess.origins, loop = true, panOnZoom = true)
    }
}
