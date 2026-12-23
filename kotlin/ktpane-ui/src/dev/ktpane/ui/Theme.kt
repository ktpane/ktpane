package dev.ktpane.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*

/** Colors shared by controls, desktop panels, and custom application content. */
@Immutable
data class PaneColors(
    val canvas: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val tint: Color,
    val danger: Color,
)

val LightPaneColors = PaneColors(
    canvas = Color(0xfff1f4f3), surface = Color.White, ink = Color(0xff172b2c),
    muted = Color(0xff506768), line = Color(0xffd6e0de), accent = Color(0xff006b5d),
    onAccent = Color.White, tint = Color(0xffd8eee7), danger = Color(0xffac3b34)
)

val DarkPaneColors = PaneColors(
    canvas = Color(0xff141e20), surface = Color(0xff1e2b2e), ink = Color(0xffe7f2ee),
    muted = Color(0xffaac0bd), line = Color(0xff37494a), accent = Color(0xff77ddc2),
    onAccent = Color(0xff082e28), tint = Color(0xff20483f), danger = Color(0xffffa79e)
)

val LocalPaneColors = staticCompositionLocalOf { LightPaneColors }

/** Adjustable tokens for geometry and type. Values apply to descendants in the same composition. */
@Immutable
data class PaneMetrics(
    val body: TextUnit = 14.sp,
    val title: TextUnit = 22.sp,
    val caption: TextUnit = 12.sp,
    val code: TextUnit = 13.sp,
    val gap: Dp = 8.dp,
    val radius: Dp = 8.dp,
    val controlHeight: Dp = 36.dp,
    val inset: Dp = 20.dp,
) {
    init {
        require(listOf(body, title, caption, code).all { it.isSp && it.value > 0 })
        require(gap >= 0.dp && radius >= 0.dp && controlHeight >= 28.dp && inset >= 0.dp)
    }
}

val CompactPaneMetrics = PaneMetrics(gap = 5.dp, radius = 6.dp, controlHeight = 32.dp, inset = 12.dp)
val LocalPaneMetrics = staticCompositionLocalOf { PaneMetrics() }

@Composable
fun PaneStyle(metrics: PaneMetrics, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalPaneMetrics provides metrics,
        LocalTextStyle provides LocalTextStyle.current.copy(fontSize = metrics.body, lineHeight = metrics.body * 1.5f),
        content = content
    )
}

/**
 * Theme with offline-first fonts: desktop prefers host system UI and locale CJK fonts ([PaneFontMode.Default]),
 * falling back to bundled fonts and local `fonts/` script packs for missing glyphs without remounting content.
 * Pass `fontFamily`, `extraFonts` or `emojiFontFamily` to supply standard Compose fonts of your own.
 */
@Composable
fun PaneTheme(
    dark: Boolean = isSystemInDarkTheme(),
    colors: PaneColors = if (dark) DarkPaneColors else LightPaneColors,
    fontMode: PaneFontMode = PaneFontMode.Default,
    locale: String? = null,
    fontFamily: FontFamily? = null,
    extraFonts: List<Font> = emptyList(),
    emojiFontFamily: FontFamily? = null,
    content: @Composable () -> Unit,
) {
    val motion = rememberMotionPreference()
    val baseTextStyle = LocalTextStyle.current
    val body = LocalPaneMetrics.current.body
    val currentEmoji = LocalPaneEmojiFontFamily.current
    PaneFontScope(fontMode, locale, fontFamily, extraFonts, emojiFontFamily, colors.canvas) { textFamily, emojiFamily, status ->
        CompositionLocalProvider(
            LocalPaneColors provides colors,
            LocalMotionPreference provides motion,
            LocalPaneFontStatus provides status,
            LocalPaneEmojiFontFamily provides (emojiFamily ?: currentEmoji),
            // Start from a fresh TextStyle (matching the bundled-font entry baseline) instead of
            // copying LocalTextStyle.current: platform defaults inherited from an outer text style
            // shift body line metrics (14.sp by 0.5 CSS px) relative to bundled-font baselines.
            LocalTextStyle provides TextStyle(fontFamily = textFamily ?: baseTextStyle.fontFamily).copy(
                color = colors.ink,
                fontSize = body,
                lineHeight = body * 1.5f,
            ),
            content = content,
        )
    }
}
