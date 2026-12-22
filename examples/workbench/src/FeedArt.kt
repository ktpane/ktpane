package dev.ktpane.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlin.math.*

internal object FeedGlyph {
    private fun icon(name: String, data: String, filled: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(pathData = PathParser().parsePathString(data).toNodes(), stroke = SolidColor(Color.Black),
                fill = if (filled) SolidColor(Color.Black) else null,
                strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }.build()

    val home = icon("Home", "M3 10L12 3L21 10V21H15V14H9V21H3Z")
    val heart = icon("Like", "M12 21C7 17 2 13 2 8C2 2 9 1 12 7C15 1 22 2 22 8C22 13 17 17 12 21Z")
    private const val bookmarkPath = "M5 4Q5 3 6 3H18Q19 3 19 4V21L12 16L5 21Z"
    val bookmark = icon("Bookmark", bookmarkPath)
    val bookmarked = icon("Bookmarked", bookmarkPath, filled = true)
    val reply = icon("Reply", "M3 21L4.5 16C-1 7 8 1 15 4C25 7 23 21 9 19L3 21Z")
    val layers = icon("Columns", "M3 4H21V20H3ZM12 4V20")
    val image = icon("Image", "M3 4H21V20H3ZM3 17L8 12L13 17L17 13L21 17M15 9A1 1 0 1 0 17 9A1 1 0 1 0 15 9")
    val smile = icon("Smile", "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12M8 14Q12 19 16 14M9 9V10M15 9V10")
    val eye = icon("Reveal", "M2 12Q12 -3 22 12Q12 27 2 12ZM9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12")
    val more = icon("More", "M5 12H5.25M12 12H12.25M19 12H19.25")
    val lock = icon("Private", "M5 10H19Q20 10 20 12V19Q20 21 18 21H6Q4 21 4 19V12Q4 10 5 10ZM8 10V7A4 4 0 0 1 16 7V10M12 14V17")
    val flag = icon("Signal", "M3 17V21M9 12V21M15 7V21M21 3V21")
}

@Composable
internal fun Portrait(index: Int, size: Dp = 38.dp) {
    PaneAvatar(writers[index].name, size = size) {
        Canvas(Modifier.fillMaxSize()) {
            val bg = listOf(0xff78d8db, 0xfffdbe6b, 0xff8696ff, 0xfff3aaac,
                0xff8673ae, 0xfff97848, 0xff70becf, 0xffb7dea5)
            scale(this.size.width / 40f, this.size.height / 40f, Offset.Zero) {
                drawRect(Color(bg[index]), size = Size(40f, 40f))
                val ink = Color(0xff282547)
                val hair = when (index % 4) {
                    0 -> ink
                    1 -> Color(0xffab413c)
                    2 -> Color(0xffffe8ac)
                    else -> Color(0xff543545)
                }
                val face = Color(if (index % 3 == 0) 0xffedb28f else 0xffffdcba)
                val shirt = Color(bg[(index + 3) % bg.size])
                drawCircle(hair, 13f, Offset(20f, 18f))
                if (index % 2 > 0) drawCircle(hair, 6f, Offset(14f, 7f))
                drawCircle(shirt, 15f, Offset(20f, 43f))
                drawCircle(face, 10f, Offset(20f, 20f))
                drawCircle(hair, 6.5f, Offset(14.5f, 11f))
                drawCircle(hair, 6f, Offset(25f, 10.5f))
                if (index % 2 == 0) {
                    drawLine(ink, Offset(16f, 20f), Offset(25f, 20f), 1f)
                    listOf(16f, 25f).forEach { drawCircle(face, 3.5f, Offset(it, 20f))
                        drawCircle(ink, 3.5f, Offset(it, 20f), style = Stroke(1f)) }
                }
                for (x in listOf(16f, 25f)) drawCircle(ink, 1f, Offset(x, 20f))
                drawArc(ink, 10f, 160f, false, Offset(18f, 23f), Size(5f, 3f), style = Stroke(1f))
                if (index % 3 == 0) drawLine(shirt, Offset(10f, 10f), Offset(30f, 10f), 3f, StrokeCap.Round)
            }
        }
    }
}

private val skies = listOf(
    listOf(0xff131e48, 0xff345396, 0xffef92a4, 0xffffcf86, 0xff577ac0, 0xff111e45),
    listOf(0xff2c2445, 0xffb24363, 0xfff77b5b, 0xffffce83, 0xffbf5963, 0xff361e4c),
    listOf(0xff121d3e, 0xff1a625e, 0xff57c4a1, 0xffb2ead3, 0xff347b89, 0xff142848),
)

private data class Ridge(val color: Color, val points: List<Offset>)
private data class Landscape(val sky: List<Color>, val sun: Float, val ridges: List<Ridge>)

// Build a compact vector scene at the requested detail level. No remote artwork.
private fun landscape(index: Int, pixels: Int): Landscape {
    val sky = skies[index].map { Color(it) }
    val sun = if (index == 1) 191f else 429f
    val steps = (pixels / 3).coerceIn(80, 320)
    return Landscape(sky, sun, List(5) { layer ->
        val points = List(steps + 1) { i ->
            val x = 640f * i / steps
            val peak = abs(x - sun) * (.16f + .021f * layer)
            val d = x + layer * 195 + index * 83
            val crest = 18f * sin(d * .023f) + 11f * sin(d * .051f) + 4f * cos(d * .139f) + 2f * sin(d)
            Offset(x, min(232f, 187f + layer * 15f - peak + crest))
        }
        Ridge(lerp(sky[1], sky.last(), layer / 4f), points)
    })
}

@Composable
internal fun FeedArt(state: FeedState, post: Entry) {
    val index = state.lateMedia[post.id] ?: post.image ?: return
    var failed by remember(post.id) { mutableStateOf(false) }
    PaneAsyncImage(post.id to index, 16f / 9f, load = { size ->
        delay(120L + post.id % 17 * 19L)
        if (post.id == 21 && !failed) {
            failed = true
            error("示例图片加载失败")
        }
        landscape(index, size.width).also { state.media++ }
    }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))) { art ->
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "湖畔暮色 ${post.id}" }
            .clickable(role = Role.Button) { state.photo = index }) {
            scale(size.width / 640f, size.height / 360f, Offset.Zero) {
                val sky = art.sky
                val x = art.sun
                drawRect(Brush.verticalGradient(0f to sky[0], .29f to sky[1], .52f to sky[2],
                    .64f to sky[3], .66f to sky[4], 1f to sky[5], endY = 360f), size = Size(640f, 360f))
                repeat(70) { i ->
                    drawCircle(Color.White.copy(alpha = .18f + i % 6 * .1f), .45f + (i % 3) * .28f,
                        Offset((i * 79 % 640).toFloat(), (i * i * 17 % 119).toFloat()))
                }
                val light = Color(0xffffdda5)
                val sun = Offset(x, 137f)
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = .50f), Color.Transparent), sun, 112f), 112f, sun)
                drawCircle(Color(0xffffefc9), 33f, sun)
                art.ridges.forEach { ridge ->
                    val polygon = Path().apply {
                        moveTo(0f, 232f)
                        ridge.points.forEach { lineTo(it.x, it.y) }
                        lineTo(640f, 232f)
                        close()
                    }
                    drawPath(polygon, ridge.color)
                    scale(1f, -.61f, pivot = Offset(0f, 232f)) { drawPath(polygon, ridge.color.copy(alpha = .46f)) }
                }
                repeat(100) { i ->
                    val y = 233f + (i * 97 % 121)
                    val start = x + (i * 31 % 73 - 43) * (y - 179f) / 139f
                    drawLine(light.copy(alpha = .16f + .51f * (353f - y) / 121f),
                        Offset(start, y), Offset(start + i % 26, y), 1.6f)
                }
                val dark = Color(0xff0d152e)
                for (side in listOf(0, 1)) {
                    repeat(46) { i ->
                        val base = if (side == 0) (i * 5).toFloat() else 640f - i * 5
                        val bottom = 340f + i * .57f + 6f * sin(i * .17f)
                        val height = (48 - i) * (1.23f + (i * 13 % 17) * .11f)
                        drawRect(dark, Offset(base - 4f, bottom), Size(9f, 60f))
                        repeat(4) { b ->
                            val top = bottom - height * (1 - b * .18f)
                            val spread = height * (.08f + .025f * b)
                            drawPath(Path().apply {
                                moveTo(base, top)
                                lineTo(base + spread, top + height * .52f)
                                lineTo(base - spread, top + height * .52f)
                                close()
                            }, dark)
                        }
                    }
                }
            }
        }
    }
}
