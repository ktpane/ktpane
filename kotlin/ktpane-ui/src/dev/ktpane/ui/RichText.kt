package dev.ktpane.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*

/** The content identity includes the pack or URL. A missing bitmap leaves the literal code selectable. */
data class PaneEmojiResource(val source: String, val shortcode: String, val bitmap: ImageBitmap?) {
    init { require(source.isNotBlank() && shortcode.isNotBlank() && ':' !in shortcode) }
    val code get() = ":$shortcode:"
    fun reference(start: Int) = PaneReference(shortcode, code, start, source)
    internal val key get() = source to shortcode
}

internal fun paneWebLink(value: String): Boolean {
    val scheme = value.substringBefore("://", "")
    if (!scheme.equals("https", true) && !scheme.equals("http", true)) return false
    val host = value.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
    return host.isNotBlank() && '@' !in host && host.first() != ':' &&
        value.none { it.isWhitespace() || it.isISOControl() || it in "\\<>\"'" }
}

private val plainWebLink = Regex("""https?://[^\s<>"'，。！？、；）]+""", RegexOption.IGNORE_CASE)

private fun MatchResult.webTarget() = value.trimEnd('.', ',', '!', ';', ')', ']')

/** Plain text runs retain their UTF-16 references. Pictures are a display
 * projection only, so publishing/copying the document can use the original. */
sealed interface PaneContentBlock {
    data class Text(val value: String, val references: List<PaneReference>) : PaneContentBlock
    data class Pictures(val items: List<PanePicture>) : PaneContentBlock
    data class Video(val source: String, val description: String) : PaneContentBlock
}

/** Split plain text using the same URL boundaries as PaneRichText. The caller
 * classifies links without fetching them. A null result leaves a normal link.
 * Whitespace between adjacent pictures belongs to the group. */
fun paneContentBlocks(
    text: String,
    references: List<PaneReference> = emptyList(),
    pictureFor: (String) -> PanePicture?,
): List<PaneContentBlock> = paneContentBlocks(text, references, { null }, pictureFor)

/** The caller chooses which links represent clips. Classification never opens a decoder. */
fun paneContentBlocks(
    text: String,
    references: List<PaneReference> = emptyList(),
    videoFor: (String) -> PaneContentBlock.Video?,
    pictureFor: (String) -> PanePicture?,
): List<PaneContentBlock> = buildList {
    val refs = references.filter { it.start in text.indices && it.text.isNotEmpty() && text.startsWith(it.text, it.start) }
        .sortedBy { it.start }
    var cursor = 0
    var refIndex = 0
    val group = mutableListOf<PanePicture>()
    fun flush() {
        if (group.isEmpty()) return
        add(PaneContentBlock.Pictures(group.toList()))
        group.clear()
    }
    fun appendText(until: Int) {
        var start = cursor
        var end = until
        if (start > 0) while (start < end && text[start].isWhitespace()) start++
        if (until < text.length) while (end > start && text[end - 1].isWhitespace()) end--
        if (start == end) return
        flush()
        val local = buildList {
            while (refIndex < refs.size && refs[refIndex].start < end) {
                val ref = refs[refIndex++]
                if (ref.start >= start && ref.end <= end) add(ref.copy(start = ref.start - start))
            }
        }
        add(PaneContentBlock.Text(text.substring(start, end), local))
    }
    var candidate = 0
    for (match in plainWebLink.findAll(text)) {
        val target = match.webTarget()
        val start = match.range.first
        val end = start + target.length
        while (candidate < refs.size && refs[candidate].end <= start) candidate++
        if (!paneWebLink(target) || (candidate < refs.size && refs[candidate].start < end)) continue
        val picture = pictureFor(target)
        val video = if (picture == null) videoFor(target) ?: continue else null
        appendText(start)
        if (video == null) group.add(checkNotNull(picture)) else {
            flush()
            add(video)
        }
        cursor = end
    }
    appendText(text.length)
    flush()
}

internal fun AnnotatedString.Builder.paneLink(
    label: String, href: String, colors: PaneColors, activate: ((String) -> Unit)?,
) {
    val start = length
    append(label)
    if (label.isEmpty() || !paneWebLink(href)) return
    val style = SpanStyle(color = colors.accent)
    if (activate == null) addStyle(style, start, length)
    else addLink(LinkAnnotation.Clickable(href, TextLinkStyles(style,
        hoveredStyle = SpanStyle(textDecoration = TextDecoration.Underline))) {
        activate(href)
    }, start, length)
}

private fun AnnotatedString.Builder.appendWebText(text: String, colors: PaneColors, onLink: ((String) -> Unit)?) {
    var cursor = 0
    for (match in plainWebLink.findAll(text)) {
        append(text.substring(cursor, match.range.first))
        val target = match.webTarget()
        paneLink(target, target, colors, onLink)
        cursor = match.range.first + target.length
    }
    append(text.substring(cursor))
}

/** Selectable body using validated UTF-16 ranges. No external action is performed without a callback. */
@Composable
fun PaneRichText(
    text: String,
    modifier: Modifier = Modifier,
    references: List<PaneReference> = emptyList(),
    maxLines: Int = Int.MAX_VALUE,
    resources: List<PaneEmojiResource> = emptyList(),
    onReference: ((PaneReference) -> Unit)? = null,
    onLink: ((String) -> Unit)? = null,
) {
    val colors = LocalPaneColors.current
    val latestReference by rememberUpdatedState(onReference)
    val latestLink by rememberUpdatedState(onLink)
    val (value, inline) = remember(text, references, resources, colors, onLink != null, onReference != null) {
        val images = resources.associateBy { it.key }
        require(images.size == resources.size) { "Duplicate emoji source and shortcode" }
        val content = mutableMapOf<String, InlineTextContent>()
        val formatted = buildAnnotatedString {
            val open: ((String) -> Unit)? = if (onLink == null) null else { url -> latestLink?.invoke(url) }
            var cursor = 0
            for (ref in references.sortedBy { it.start }) {
                if (ref.start < cursor || ref.text.isEmpty() || !text.startsWith(ref.text, ref.start)) continue
                appendWebText(text.substring(cursor, ref.start), colors, open)
                val image = images[ref.source to ref.id]?.takeIf { it.code == ref.text }
                val bitmap = image?.bitmap
                val start = length
                if (bitmap != null) {
                    val slot = "emoji-${ref.start}"
                    content[slot] = InlineTextContent(Placeholder(1.25.em, 1.25.em,
                        PlaceholderVerticalAlign.TextCenter)) {
                        Image(bitmap, ref.text, Modifier.fillMaxSize())
                    }
                    // SkParagraph counts a placeholder as one UTF-16 unit. Reserve exactly
                    // that unit and keep the rest selectable without shifting later links.
                    appendInlineContent(slot, ref.text.take(1))
                    withStyle(SpanStyle(fontSize = .001.sp, color = androidx.compose.ui.graphics.Color.Transparent)) {
                        append(ref.text.drop(1))
                    }
                } else {
                    append(ref.text)
                    val style = SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold)
                    if (onReference == null || image != null) addStyle(style, start, length)
                    else addLink(LinkAnnotation.Clickable("ref-${ref.start}", TextLinkStyles(style)) {
                        latestReference?.invoke(ref)
                    }, start, length)
                }
                cursor = ref.end
            }
            appendWebText(text.substring(cursor), colors, open)
        }
        formatted to content
    }
    PaneRichText(value, modifier, maxLines, inline)
}

/** Already-annotated content uses the caller's links and spans unchanged. */
@Composable
fun PaneRichText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
) {
    SelectionContainer {
        BasicText(text, modifier, maxLines = maxLines, inlineContent = inlineContent,
            style = LocalTextStyle.current.copy(color = LocalPaneColors.current.ink,
                fontSize = 15.sp, lineHeight = 23.sp))
    }
}

/** A paragraph retains its inline URLs. [preview] is the last eligible URL
 * before the next line break or the end of this text block. */
data class PaneLinkParagraph(val text: PaneContentBlock.Text, val preview: String?)

/** Apply after [paneContentBlocks] so embedded pictures and videos also end
 * a paragraph. Preserve runs of ordinary prose, empty lines and UTF-16 ranges.
 * A referenced entity, including its display label, is opaque to URL matching. */
fun PaneContentBlock.Text.linkParagraphs(
    eligible: (String) -> Boolean = { true },
): List<PaneLinkParagraph> = buildList {
    val refs = references.filter { it.text.isNotEmpty() && it.start in value.indices && value.startsWith(it.text, it.start) }
        .sortedBy { it.start }
    var start = 0
    var nextRef = 0
    var candidate = 0
    var pending: String? = null
    fun append(end: Int) {
        if (start >= end) return
        val local = buildList {
            while (nextRef < refs.size && refs[nextRef].start < end) {
                val ref = refs[nextRef++]
                if (ref.start >= start && ref.end <= end) add(ref.copy(start = ref.start - start))
            }
        }
        add(PaneLinkParagraph(PaneContentBlock.Text(value.substring(start, end), local), pending))
        pending = null
    }
    for (match in paragraphTokens.findAll(value)) {
        val at = match.range.first
        while (candidate < refs.size && refs[candidate].end <= at) candidate++
        if (candidate < refs.size && refs[candidate].start <= match.range.last) continue
        if (match.value[0] == '\n' || match.value[0] == '\r') {
            if (pending != null) {
                append(at)
                start = match.range.last + 1
            }
        } else {
            val url = match.webTarget()
            if (paneWebLink(url) && eligible(url)) pending = url
        }
    }
    append(value.length)
}

private val paragraphTokens = Regex(plainWebLink.pattern + "|\\r?\\n", RegexOption.IGNORE_CASE)
