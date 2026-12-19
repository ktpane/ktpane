package dev.ktpane.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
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

/** Preserves the app's font family, including local fonts on offline Wasm builds. */
@Composable
fun PaneTheme(
    dark: Boolean = isSystemInDarkTheme(),
    colors: PaneColors = if (dark) DarkPaneColors else LightPaneColors,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalPaneColors provides colors,
        LocalMotionPreference provides rememberMotionPreference(),
        LocalTextStyle provides LocalTextStyle.current.copy(
            color = colors.ink, fontSize = LocalPaneMetrics.current.body, lineHeight = LocalPaneMetrics.current.body * 1.5f
        ),
        content = content
    )
}
