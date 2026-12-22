package dev.ktpane.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

private sealed class Block(val line: Int) {
    class Text(line: Int, val lines: List<String>) : Block(line)
    class Code(line: Int, val body: String, val language: String) : Block(line)
    class Table(line: Int, val rows: List<List<String>>) : Block(line)
    class Image(line: Int, val raw: String, val alt: String, val url: String) : Block(line)
}

private data class Markdown(val blocks: List<Block>, val definitions: Map<String, String>)
private val fence = Regex(""" {0,3}(`{3,}|~{3,})(.*)""")
private val definition = Regex(""" {0,3}\[([^\[\]]+)]\s*:\s*(\S+)\s*""")
private val photo = Regex("""!\[([^\]]*)]\(([^()\s]+)\)""")
private val separator = Regex(""":?-{3,}:?""")
private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

/**
 * One source revision in, one document out. Parse definitions outside fenced code before
 * formatting any links. An unfinished code block retains its opening-line identity.
 */
private fun parseMarkdown(source: String): Markdown {
    val lines = source.lines()
    val blocks = mutableListOf<Block>()
    val definitions = mutableMapOf<String, String>()
    var start = 0
    var i = 0
    fun flush() {
        var last = i
        while (last > start && lines[last - 1].isBlank()) last--
        if (last > start) blocks.add(Block.Text(start, lines.subList(start, last)))
    }
    while (i < lines.size) {
        val line = lines[i]
        val match = fence.matchEntire(line)
        val def = definition.matchEntire(line)
        val image = photo.matchEntire(line)
        val rule = lines.getOrNull(i + 1)?.takeIf { '|' in line && '|' in it }?.let(::cells)
        when {
            match != null -> {
                flush()
                val open = match.groupValues[1]
                val language = match.groupValues[2].trim().substringBefore(' ')
                val first = i++
                while (i < lines.size) {
                    val end = fence.matchEntire(lines[i])
                    if (end != null && end.groupValues[1].startsWith(open) && end.groupValues[2].isBlank()) break
                    i++
                }
                blocks.add(Block.Code(first, lines.subList(first + 1, i).joinToString("\n"), language))
                if (i < lines.size) i++
            }
            def != null && paneWebLink(def.groupValues[2]) -> {
                flush()
                val label = def.groupValues[1].trim().lowercase()
                if (label !in definitions) definitions[label] = def.groupValues[2]
                i++
            }
            image != null && paneWebLink(image.groupValues[2]) -> {
                flush()
                blocks.add(Block.Image(i, line, image.groupValues[1], image.groupValues[2]))
                i++
            }
            rule != null && rule.size in 1..32 && rule.all(separator::matches) && cells(line).size == rule.size -> {
                flush()
                val first = i
                val rows = mutableListOf(cells(line))
                i += 2
                while (i < lines.size && '|' in lines[i]) {
                    val row = cells(lines[i])
                    if (row.size != rule.size) break
                    rows.add(row)
                    i++
                }
                blocks.add(Block.Table(first, rows))
            }
            else -> {
                i++
                if (line.isBlank() && i == start + 1) start = i
                continue
            }
        }
        start = i
    }
    flush()
    return Markdown(blocks, definitions)
}

private val heading = Regex("""(#{1,6})[ \t]+(.+)""")
private val bullet = Regex("""(\s*)[-*+]\s+(.+)""")
private val inlineToken = Regex("""`[^`]+`|\*\*[^*]+\*\*|\*[^*]+\*|!?\[([^\[\]]+)](?:\(([^()\s]+)\)|\[([^\[\]]*)])""")

private fun AnnotatedString.Builder.inlineMarkdown(
    line: String, colors: PaneColors, definitions: Map<String, String>, onLink: ((String) -> Unit)?,
) {
    var cursor = 0
    for (token in inlineToken.findAll(line)) {
        append(line.substring(cursor, token.range.first))
        val raw = token.value
        val start = length
        when {
            raw[0] == '[' -> {
                val label = token.groupValues[1]
                val url = token.groups[2]?.value ?: definitions[token.groupValues[3].ifEmpty { label }.trim().lowercase()]
                if (url == null || !paneWebLink(url)) append(raw) else paneLink(label, url, colors, onLink)
            }
            raw[0] == '!' -> append(raw) // Inline images have no implicit network access.
            raw[0] == '`' -> {
                append(raw.substring(1, raw.lastIndex))
                addStyle(SpanStyle(background = colors.tint, color = colors.accent), start, length)
            }
            raw.startsWith("**") -> {
                append(raw.substring(2, raw.length - 2))
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
            }
            else -> {
                append(raw.substring(1, raw.lastIndex))
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            }
        }
        cursor = token.range.last + 1
    }
    append(line.substring(cursor))
}

// A single selectable run preserves newlines when copying across headings, lists and paragraphs.
private fun formatLines(
    lines: List<String>, colors: PaneColors, definitions: Map<String, String>, onLink: ((String) -> Unit)?,
) = buildAnnotatedString {
    lines.forEachIndexed { index, line ->
        if (index > 0) append('\n')
        val title = heading.matchEntire(line)
        val list = bullet.matchEntire(line)
        val start = length
        when {
            title != null -> {
                inlineMarkdown(title.groupValues[2], colors, definitions, onLink)
                val level = title.groupValues[1].length
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (1.55f - .09f * level).em), start, length)
            }
            line.startsWith("> ") -> {
                append("“ ")
                inlineMarkdown(line.drop(2), colors, definitions, onLink)
                addStyle(SpanStyle(color = colors.muted), start, length)
            }
            list != null -> {
                append(list.groupValues[1] + "•  ")
                inlineMarkdown(list.groupValues[2], colors, definitions, onLink)
            }
            else -> inlineMarkdown(line, colors, definitions, onLink)
        }
    }
}

/**
 * Selectable, bounded Markdown subset. Keep [documentKey] stable for appends and change it
 * when replacing the message. HTML remains text. Only explicit callbacks handle network URLs.
 * A missing [image] slot preserves the original Markdown, including the remote destination.
 */
@Composable
fun PaneMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    documentKey: Any = Unit,
    image: (@Composable (source: String, description: String) -> Unit)? = null,
    onLink: ((String) -> Unit)? = null,
) {
    val document = remember(text) { parseMarkdown(text) }
    val colors = LocalPaneColors.current
    val current by rememberUpdatedState(onLink)
    val open = remember(onLink != null) {
        if (onLink == null) null else { url: String -> current?.invoke(url); Unit }
    }
    val style = LocalTextStyle.current.copy(color = colors.ink, lineHeight = 1.65.em)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        document.blocks.forEach { block ->
            key(documentKey, block.line) {
                when (block) {
                    is Block.Code -> PaneCodeBlock(block.body, language = block.language.ifBlank { "Code" },
                        blockKey = block.line)
                    is Block.Image -> if (image == null) PaneRichText(AnnotatedString(block.raw))
                        else key(block.url) { image(block.url, block.alt) }
                    is Block.Text -> {
                        val content = remember(block.lines, colors, document.definitions, open) {
                            formatLines(block.lines, colors, document.definitions, open)
                        }
                        SelectionContainer { BasicText(content, style = style) }
                    }
                    is Block.Table -> SelectionContainer {
                        Column(Modifier.horizontalScroll(rememberScrollState())) {
                            block.rows.forEachIndexed { i, cells ->
                                Row(Modifier.background(if (i == 0) colors.tint else colors.surface)) {
                                    cells.forEach { cell ->
                                        val value = remember(cell, colors, document.definitions, open) {
                                            buildAnnotatedString {
                                                inlineMarkdown(cell, colors, document.definitions, open)
                                            }
                                        }
                                        BasicText(value, Modifier.width(152.dp).padding(8.dp),
                                            style = if (i == 0) style.copy(fontWeight = FontWeight.SemiBold) else style)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
