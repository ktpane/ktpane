@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

private fun query(key: String): String =
    js("new URLSearchParams(window.location.search).get(key) || ''")

@Composable
internal fun siteInitialDark(): Boolean = when (query("theme")) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

private fun palette(dark: Boolean, hex: String, override: String): PaneColors {
    val base = if (dark) DarkPaneColors else LightPaneColors
    val colors = override.split(",").mapNotNull { raw ->
        if (raw.length == 6 && raw.all { it in "0123456789abcdefABCDEF" })
            Color(0xff000000.toInt() or raw.toInt(16)) else null
    }
    if (colors.size == 9) return PaneColors(colors[0], colors[1], colors[2], colors[3],
        colors[4], colors[5], colors[6], colors[7], colors[8])
    if (hex.length != 6 || hex.any { it !in "0123456789abcdefABCDEF" }) return base
    val accent = Color(0xff000000.toInt() or hex.toInt(16))
    return base.copy(
        accent = accent,
        onAccent = if (accent.luminance() > .179f) Color.Black else Color.White,
        tint = accent.copy(alpha = if (dark) .20f else .12f).compositeOver(base.surface)
    )
}

// This bridge exists only in the website build. Updating the theme keeps the composition mounted.
private fun observeTheme(update: (String, String, String, String) -> Unit): Unit =
    js("window.ktpanePreviewTheme = update")

private fun reportWidth(width: Double): Unit =
    js("window.ktpanePreviewWidth = width")

// This is called inside the executed branch, never inferred from the URL.
private fun reportSample(component: String, sample: String, digest: String, version: String, source: String): Unit =
    js("window.ktpanePreview = { component, sample, digest, version, source }")

@Composable
internal fun PreviewIdentity(component: String, sample: String, digest: String) {
    SideEffect { reportSample(component, sample, digest, previewVersion, previewSource) }
}

private fun reportMissing(): Unit = js("window.ktpanePreviewError = 'unknown-preview'")

@Composable
internal fun MissingPreview() {
    SideEffect { reportMissing() }
    PaneText("未找到这个示例，请检查组件名和示例编号。", color = LocalPaneColors.current.danger)
}

// Measure the inner content, never the iframe itself. Resizing the host must not
// feed the old viewport height back into its own intrinsic measurement.
private fun reportHeight(height: Double): Unit = js("""
    {
        const next = Math.ceil(height);
        if (window.ktpanePreviewHeight !== next) {
            window.ktpanePreviewHeight = next;
            window.dispatchEvent(new Event("ktpane-content-resize"));
        }
    }
""")

@Composable
internal fun WebsiteShowcase(dark: Boolean, catalog: List<Control>, full: @Composable () -> Unit) {
    val embedded = remember { query("embed") == "1" }
    val component = remember { query("component") }
    val item = remember { catalog.find { it.name == component } }
    val recipe = remember { query("recipe") }
    val sample = remember { query("sample") }
    val still = remember { query("still") == "1" }
    val padding = remember { (query("padding").toIntOrNull() ?: 18).coerceIn(0, 64).dp }
    var mode by remember(dark) { mutableStateOf(dark) }
    var accent by remember { mutableStateOf(query("accent")) }
    var values by remember { mutableStateOf(query("colors")) }
    var style by remember { mutableStateOf(query("metrics")) }
    if (embedded) LaunchedEffect(Unit) {
        observeTheme { appearance, color, overrides, sizing ->
            mode = appearance == "dark"
            accent = color
            values = overrides
            style = sizing
        }
    }
    val colors = remember(mode, accent, values) { palette(mode, accent, values) }
    val metrics = remember(style) {
        val numbers = style.split(",").mapNotNull { it.toIntOrNull() }
        val base = if (numbers.firstOrNull() == 1) CompactPaneMetrics else PaneMetrics()
        val body = (numbers.getOrNull(1) ?: 14).coerceIn(12, 22)
        base.copy(body = body.sp, title = (body + 8).sp, caption = (body - 2).sp,
            code = (body - 1).sp, radius = (numbers.getOrNull(2) ?: base.radius.value.toInt()).coerceIn(0, 20).dp)
    }
    PaneStyle(metrics) {
        PaneTheme(dark = mode, colors = colors) {
            if (!embedded) {
                full()
            } else {
                val wide = recipe.isNotEmpty() || item?.group in listOf("Panel", "Layout", "Chart", "Plot", "Visual") ||
                    item?.name in listOf("PaneSidebar", "PaneNavRail", "PaneDocumentTabs", "PaneDataTable",
                        "PaneCanvas", "PaneTable", "PaneWorkbench", "PaneFlow", "PaneLaneBoard",
                        "PaneVideoPreview")
                val density = LocalDensity.current.density
                Box(Modifier.fillMaxSize().background(if (recipe == "ThemeStudio") colors.canvas else colors.surface)
                    .verticalScroll(rememberScrollState()).padding(padding), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.widthIn(max = if (wide) 2560.dp else 560.dp),
                        contentAlignment = Alignment.Center) {
                        val width = maxWidth.value.toDouble()
                        SideEffect { reportWidth(width) }
                        Box(Modifier.onSizeChanged {
                            reportHeight((it.height / density + padding.value * 2).toDouble())
                        }, contentAlignment = Alignment.Center) {
                            when {
                                item != null && recipe.isEmpty() -> WebsiteSample(item, sample, still)
                                component.isEmpty() && recipe.isNotEmpty() && sample.isEmpty() -> WebsiteRecipe(recipe)
                                else -> MissingPreview()
                            }
                        }
                    }
                }
            }
        }
    }
}
