@file:OptIn(
    androidx.compose.runtime.InternalComposeApi::class,
)

package dev.ktpane.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.UnresolvedSymbolsRegistry
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.platform.WebUnresolvedSymbolsRegistry
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.FontFetchResult
import dev.ktpane.sdk.FontPackCatalog
import dev.ktpane.sdk.KtPaneFonts
import dev.ktpane.sdk.SystemFontFace
import dev.ktpane.sdk.browserLocaleTag
import dev.ktpane.sdk.cjkPackId
import dev.ktpane.sdk.cjkPackIdForLocale
import dev.ktpane.sdk.isIgnorableFontCodepoint
import dev.ktpane.sdk.loadFontPackBytes
import dev.ktpane.sdk.loadFontPackCatalog
import dev.ktpane.sdk.localeCjkRegion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import kotlin.time.Duration.Companion.milliseconds

/** Font sourcing strategy for `PaneTheme`. */
enum class PaneFontMode {
    /** Prefer host system UI and locale-matched CJK fonts on desktop, bundled fonts elsewhere or on failure. */
    Default,

    /** Deterministic bundled fonts only (previews, website thumbnails and pixel tests). Never calls host IPC. */
    Bundled,
}

/**
 * Offline font bytes owned by the application (for example read with Compose resources).
 * When a byte array is non-null, `PaneTheme` uses it instead of fetching that bundled font over HTTP.
 */
class PaneBundledFonts(
    val sc: ByteArray? = null,
    val emoji: ByteArray? = null,
    val symbols: ByteArray? = null,
    val devanagari: ByteArray? = null,
)

/** Optional application-provided offline fonts. When null, `PaneTheme` loads initial fonts from `fonts/`. */
val LocalPaneBundledFonts = staticCompositionLocalOf<PaneBundledFonts?> { null }

/**
 * Observable font loading state provided by `LocalPaneFontStatus`.
 *
 * [loadedPackages] contains installed catalog pack ids plus `bundled-*`, `system-*` and `custom-*` markers.
 * [unsupportedCodepoints] are codepoints no bundled pack can serve (or whose covering packs were all
 * already tried); they never trigger repeated network requests.
 * [retry] clears failure backoff and reloads missing packs for still-unresolved codepoints.
 */
@Immutable
data class PaneFontStatus(
    val loadedPackages: Set<String> = emptySet(),
    val loadingPackages: Set<String> = emptySet(),
    val failedPackages: Set<String> = emptySet(),
    val unsupportedCodepoints: Set<Int> = emptySet(),
    val systemFontsLoaded: Boolean = false,
    val ready: Boolean = false,
    val retry: () -> Unit = {},
)

val LocalPaneFontStatus = staticCompositionLocalOf { PaneFontStatus() }

internal fun hasFontMagic(bytes: ByteArray): Boolean {
    if (bytes.size < 12) return false
    val tag = ((bytes[0].toInt() and 0xff) shl 24) or
        ((bytes[1].toInt() and 0xff) shl 16) or
        ((bytes[2].toInt() and 0xff) shl 8) or
        (bytes[3].toInt() and 0xff)
    if (tag == 0x774f4632) {
        val declared = ((bytes[8].toInt() and 0xff) shl 24) or
            ((bytes[9].toInt() and 0xff) shl 16) or
            ((bytes[10].toInt() and 0xff) shl 8) or
            (bytes[11].toInt() and 0xff)
        return declared == bytes.size
    }
    return tag == 0x00010000 || tag == 0x4f54544f || tag == 0x74727565
}

private fun decodeSkiaFont(bytes: ByteArray) = try {
    if (!hasFontMagic(bytes)) null else FontMgr.default.makeFromData(Data.makeFromBytes(bytes))
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Throwable) {
    null
}

internal fun regionCjkPackId(regionTag: String): String {
    val trimmed = regionTag.trim().lowercase()
    if (trimmed == "sc" || trimmed == "hans") return "cjk-sc"
    if (trimmed == "tc" || trimmed == "hant") return "cjk-tc"
    if (trimmed == "hk" || trimmed == "mo") return "cjk-hk"
    if (trimmed == "jp") return "cjk-jp"
    if (trimmed == "kr") return "cjk-kr"
    if (trimmed == "cjk-sc" || trimmed == "cjk-tc" || trimmed == "cjk-hk" || trimmed == "cjk-jp" || trimmed == "cjk-kr") {
        return trimmed
    }
    return localeCjkRegion(trimmed)?.let { cjkPackId(it) } ?: "cjk-sc"
}

private fun buildLoadedFont(
    key: String,
    bytes: ByteArray,
    weight: FontWeight = FontWeight.Normal,
    variationWeight: Int? = null,
): Font? {
    if (decodeSkiaFont(bytes) == null) return null
    return try {
        val identity = "ktpane:$key:${PaneFontShared.nextIdentity()}"
        if (variationWeight != null) {
            androidx.compose.ui.text.platform.Font(
                identity = identity,
                data = bytes,
                weight = FontWeight(variationWeight),
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(variationWeight)),
            )
        } else {
            androidx.compose.ui.text.platform.Font(
                identity = identity,
                data = bytes,
                weight = weight,
                style = FontStyle.Normal,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }
}

private suspend fun preloadQuietly(resolver: FontFamily.Resolver, font: Font): Boolean = try {
    withTimeoutOrNull(10_000) {
        resolver.preload(FontFamily(listOf(font)))
        true
    } ?: false
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Throwable) {
    false
}

private suspend fun preloadFamilyQuietly(resolver: FontFamily.Resolver, family: FontFamily): Boolean = try {
    withTimeoutOrNull(10_000) {
        if (family is FontListFontFamily) {
            for (font in family.fonts) resolver.preload(FontFamily(listOf(font)))
        } else {
            resolver.preload(family)
            resolver.resolve(family, FontWeight.Normal, FontStyle.Normal)
        }
        true
    } ?: false
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Throwable) {
    false
}

private object PaneFontShared {
    private val mutex = Mutex()
    private val packFonts = HashMap<String, Font>()
    private val packInFlight = HashMap<String, CompletableDeferred<Font?>>()
    private var cachedCatalog: FontPackCatalog? = null
    private var seq = 0L

    fun nextIdentity(): Long {
        seq += 1
        return seq
    }

    suspend fun catalog(forceReload: Boolean = false): FontPackCatalog? {
        if (!forceReload) mutex.withLock { cachedCatalog?.let { return it } }
        val result = try {
            loadFontPackCatalog("fonts/catalog.json")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        if (result is FontFetchResult.Ok) {
            mutex.withLock { cachedCatalog = result.value }
            return result.value
        }
        return mutex.withLock { cachedCatalog }
    }

    suspend fun cachedPackFont(packId: String): Font? = mutex.withLock { packFonts[packId] }

    fun peekPackFont(packId: String): Font? = packFonts[packId]

    /** Downloads (if needed), verifies and decodes a catalog pack's Font without preloading it. */
    suspend fun obtainPackFont(
        packId: String,
        allowBundledSc: ByteArray? = null,
        catalogProvider: suspend () -> FontPackCatalog? = { catalog() },
    ): Pair<Font?, Boolean> {
        mutex.withLock { packFonts[packId] }?.let { return it to true }
        val pair = mutex.withLock {
            val running = packInFlight[packId]
            if (running != null) {
                running to false
            } else {
                val d = CompletableDeferred<Font?>()
                packInFlight[packId] = d
                d to true
            }
        }
        val deferred = pair.first
        if (!pair.second) {
            return deferred.await() to true
        }
        var font: Font? = null
        try {
            val cat = catalogProvider() ?: return null to false
            val pack = cat.findById(packId)
            val bytes: ByteArray? = when {
                pack == null -> null
                packId == "cjk-sc" && allowBundledSc != null -> allowBundledSc
                else -> when (val r = loadFontPackBytes(cat.urlFor(pack), pack.bytes, pack.sha256, timeoutMillis = 25_000)) {
                    is FontFetchResult.Ok -> r.value
                    else -> null
                }
            }
            if (bytes != null) {
                font = buildLoadedFont("pack:$packId", bytes, FontWeight.Normal)
                if (font != null) mutex.withLock { packFonts[packId] = font }
            }
            return font to (pack != null)
        } finally {
            mutex.withLock { packInFlight.remove(packId) }
            deferred.complete(font)
        }
    }
}

/**
 * Returns a [FontFamily] whose Han glyphs use the requested region's CJK forms
 * (`zh-CN`/`sc`, `zh-TW`/`tc`, `zh-HK`/`hk`, `ja`/`jp`, `ko`/`kr`).
 *
 * Use in `Text(text, fontFamily = rememberPaneCjkFontFamily("zh-TW"))` or `SpanStyle(fontFamily = ...)`
 * for explicitly labelled mixed-language text. Returns a fallback family without throwing while loading.
 */
@Composable
fun rememberPaneCjkFontFamily(regionTag: String): FontFamily {
    val packId = regionCjkPackId(regionTag)
    val resolver = LocalFontFamilyResolver.current
    val bundledSc = LocalPaneBundledFonts.current?.sc
    val fontState = produceState<Font?>(initialValue = PaneFontShared.peekPackFont(packId), key1 = packId, key2 = resolver) {
        val (font, _) = PaneFontShared.obtainPackFont(packId, bundledSc?.takeIf { packId == "cjk-sc" })
        val ok = if (font != null) preloadQuietly(resolver, font) else false
        if (ok) {
            value = font
        } else if (packId == "cjk-hk") {
            // Traditional Hong Kong pack missing: fall back to Taiwan Traditional forms before SC.
            val (tcFont, _) = PaneFontShared.obtainPackFont("cjk-tc")
            if (tcFont != null && preloadQuietly(resolver, tcFont)) value = tcFont
        }
    }
    val f = fontState.value
    return remember(f) { if (f != null) FontFamily(listOf(f)) else FontFamily.Default }
}

/**
 * Snapshot shared by nested `PaneTheme` calls so the inner `PaneTheme` used inside `App()`
 * reuses the outer font installation without re-fetching or re-registering fonts.
 */
@Immutable
internal data class PaneFontRuntime(
    val textFamily: FontFamily?,
    val emojiFamily: FontFamily?,
    val ready: Boolean,
    val status: PaneFontStatus,
)

internal val LocalPaneFontRuntime = staticCompositionLocalOf<PaneFontRuntime?> { null }

private class PaneFontController(
    outerResolver: FontFamily.Resolver,
    parentScope: CoroutineScope,
) {
    private val scope = CoroutineScope(SupervisorJob(parentScope.coroutineContext[Job]) + Dispatchers.Default)
    private val batches = Channel<Set<Int>>(Channel.UNLIMITED)
    private val retrySignals = Channel<Boolean>(Channel.UNLIMITED)
    private val sem = Semaphore(4)
    private val lock = Mutex()
    private val retryMutex = Mutex()
    private val packLocks = HashMap<String, Mutex>()

    private var catalog: FontPackCatalog? = null
    private val loadedPacks = LinkedHashMap<String, Font>()
    private val extraLoaded = mutableSetOf<String>()
    private val attemptedPacks = mutableSetOf<String>()
    private val failureCount = mutableMapOf<String, Int>()
    private val loading = mutableSetOf<String>()
    private val failed = mutableSetOf<String>()
    private val unsupported = mutableSetOf<Int>()
    private val inFlightCps = mutableSetOf<Int>()
    private val lastUnresolved = LinkedHashSet<Int>()
    private var systemLoaded = false
    private var initialized = false
    private var workersStarted = false
    private var bundledScRef: ByteArray? = null
    private var activeLocale: String = ""
    private var hasEmojiOverride: Boolean = false

    // CMP/Skia resolves a FontFamily to a single primary typeface and falls back for remaining
    // codepoints through FontCollection's fallback provider, which visits registered typefaces in
    // insertion order. Owning a fresh resolver per locale change gives us a fresh fallback provider
    // so only the active locale's CJK face is registered for global Han fallback. This uses only
    // public Compose APIs and does not recreate composition nodes (no remount).
    private var activeResolver: FontFamily.Resolver = outerResolver
    var fontResolver by mutableStateOf<FontFamily.Resolver>(outerResolver)
        private set

    private fun coveringPacks(cat: FontPackCatalog, cps: Set<Int>, locale: String) =
        cat.candidatePacks(cps, locale).filter { !hasEmojiOverride || it.role != "emoji" }

    var primaryFontFamily by mutableStateOf<FontFamily?>(null)
        private set
    var emojiFontFamily by mutableStateOf<FontFamily?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var initialReady by mutableStateOf(false)
        private set
    var status by mutableStateOf(PaneFontStatus())
        private set

    private val retryAction: () -> Unit = { retrySignals.trySend(true) }

    private val listener = object : UnresolvedSymbolsRegistry.Listener {
        override fun onUnresolvedCodepoints(codepoints: Set<Int>) {
            if (codepoints.isNotEmpty()) batches.trySend(codepoints)
        }
    }

    private var listenerAttached = false

    fun dispose() {
        if (listenerAttached) {
            try {
                WebUnresolvedSymbolsRegistry.removeListener(listener)
            } catch (_: Throwable) {
            }
            listenerAttached = false
        }
        scope.cancel()
    }

    private fun publish() {
        status = PaneFontStatus(
            loadedPackages = (loadedPacks.keys + extraLoaded).toSet(),
            loadingPackages = loading.toSet(),
            failedPackages = failed.toSet(),
            unsupportedCodepoints = unsupported.toSet(),
            systemFontsLoaded = systemLoaded,
            ready = ready,
            retry = retryAction,
        )
    }

    private fun noteFailure(packId: String) {
        val count = (failureCount[packId] ?: 0) + 1
        failureCount[packId] = count
        failed.add(packId)
        // At most two automatic retries (2s, then 5s); afterwards retry() is explicit.
        if (count < 3 && initialized) {
            val delayMs = if (count == 1) 2_000L else 5_000L
            scope.launch {
                delay(delayMs)
                if (scope.isActive && packId in failed && (failureCount[packId] ?: 0) < 3) {
                    retrySignals.trySend(false)
                }
            }
        }
    }

    private suspend fun packMutex(packId: String): Mutex = lock.withLock {
        packLocks[packId] ?: Mutex().also { packLocks[packId] = it }
    }

    private suspend fun applyObtainedPack(
        packId: String,
        font: Font?,
        found: Boolean,
        preloadNow: Boolean,
    ): Font? {
        loadedPacks[packId]?.let { return it }
        if (font != null) {
            val ok = if (preloadNow) preloadQuietly(activeResolver, font) else true
            if (ok) {
                loadedPacks[packId] = font
                attemptedPacks.add(packId)
                failureCount.remove(packId)
                failed.remove(packId)
                return font
            }
        } else if (!found && packId !in failureCount) {
            failureCount[packId] = 3
        }
        noteFailure(packId)
        return null
    }

    private suspend fun ensurePackLoaded(packId: String, preloadNow: Boolean): Font? {
        val m = packMutex(packId)
        return m.withLock {
            loadedPacks[packId]?.let { existing ->
                if (preloadNow) preloadQuietly(activeResolver, existing)
                return@withLock existing
            }
            PaneFontShared.cachedPackFont(packId)?.let { cached ->
                val installed = applyObtainedPack(packId, cached, found = true, preloadNow = preloadNow)
                publish()
                return@withLock installed
            }
            loading.add(packId)
            publish()
            try {
                val (font, found) = PaneFontShared.obtainPackFont(packId, allowBundledSc = bundledScRef)
                applyObtainedPack(packId, font, found, preloadNow)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                noteFailure(packId)
                null
            } finally {
                loading.remove(packId)
                publish()
            }
        }
    }

    suspend fun initialize(
        mode: PaneFontMode,
        locale: String,
        bundled: PaneBundledFonts?,
        extraFonts: List<Font>,
        emojiOverride: FontFamily?,
    ) {
        ready = false
        bundledScRef = bundled?.sc
        activeLocale = locale
        hasEmojiOverride = emojiOverride != null
        publish()
        val cat = PaneFontShared.catalog(forceReload = !initialized)
        catalog = cat
        if (cat == null) failed.add("catalog") else failed.remove("catalog")

        val newResolver = createFontFamilyResolver()

        // 1. User extra fonts first in the fallback chain.
        val usableExtra = ArrayList<Font>()
        for (font in extraFonts) {
            if (preloadQuietly(newResolver, font)) usableExtra.add(font)
        }

        // 2. Host system UI / CJK faces (Default mode + Tauri desktop only).
        var systemUiFonts: List<Font> = emptyList()
        var systemCjkFonts: List<Font> = emptyList()
        if (mode == PaneFontMode.Default && KtPaneFonts.isAvailable) {
            val manifest = try {
                withTimeoutOrNull(5_000) { KtPaneFonts.systemManifest(locale) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            if (manifest is DesktopResult.Ok) {
                val faces = manifest.value
                val uiFace = chooseUiFace(faces)
                if (uiFace != null) {
                    val bytes = fetchSystemBytes(uiFace.id)
                    if (bytes != null) {
                        if (uiFace.variable) {
                            val f400 = buildLoadedFont("system-ui", bytes, FontWeight.Normal, variationWeight = 400)
                            val f700 = buildLoadedFont("system-ui", bytes, FontWeight.Bold, variationWeight = 700)
                            systemUiFonts = listOfNotNull(f400, f700)
                        } else {
                            val f = buildLoadedFont("system-ui", bytes, FontWeight(uiFace.weight))
                            if (f != null) {
                                systemUiFonts = listOf(f)
                                val boldFace = faces.firstOrNull {
                                    it.role == "ui" && !it.italic && !it.variable && it.id != uiFace.id && it.weight in 600..800
                                }
                                if (boldFace != null) {
                                    val bBytes = fetchSystemBytes(boldFace.id)
                                    val bf = bBytes?.let { buildLoadedFont("system-ui-bold", it, FontWeight(boldFace.weight)) }
                                    if (bf != null) systemUiFonts = systemUiFonts + bf
                                }
                            }
                        }
                    }
                }
                val cjkFace = chooseCjkFace(faces)
                if (cjkFace != null) {
                    val cBytes = fetchSystemBytes(cjkFace.id)
                    if (cBytes != null) {
                        if (cjkFace.variable) {
                            val c400 = buildLoadedFont("system-cjk", cBytes, FontWeight.Normal, variationWeight = 400)
                            val c700 = buildLoadedFont("system-cjk", cBytes, FontWeight.Bold, variationWeight = 700)
                            systemCjkFonts = listOfNotNull(c400, c700)
                        } else {
                            val cf = buildLoadedFont("system-cjk", cBytes, FontWeight(cjkFace.weight))
                            if (cf != null) systemCjkFonts = listOf(cf)
                        }
                    }
                }
                if (systemUiFonts.isNotEmpty()) {
                    extraLoaded.add("system-ui")
                    systemLoaded = true
                }
                if (systemCjkFonts.isNotEmpty()) {
                    extraLoaded.add("system-cjk")
                    systemLoaded = true
                }
            }
        }

        // 3. Bundled catalog-backed initial fonts (not preloaded yet: order is applied in step 4).
        var latinFont: Font? = null
        if (systemUiFonts.isEmpty()) {
            latinFont = ensurePackLoaded("latin", preloadNow = false)
        }
        val region = localeCjkRegion(locale)
        val localeCjkFont: Font? = if (region == null || region == "sc") {
            val bFont = bundled?.sc?.let { buildLoadedFont("bundled-sc", it, FontWeight.Normal) }
            if (bFont != null) {
                extraLoaded.add("bundled-sc")
                bFont
            } else {
                ensurePackLoaded("cjk-sc", preloadNow = false)
            }
        } else {
            ensurePackLoaded(cjkPackIdForLocale(locale), preloadNow = false)
        }

        // 4. Emoji font (not preloaded yet so digits 0-9 stay with the UI font below).
        var emojiFontObj: Font? = null
        if (emojiOverride == null) {
            val bEmoji = bundled?.emoji?.let { buildLoadedFont("bundled-emoji", it, FontWeight.Normal) }
            if (bEmoji != null) {
                emojiFontObj = bEmoji
                extraLoaded.add("bundled-emoji")
            } else {
                emojiFontObj = ensurePackLoaded("emoji", preloadNow = false)
            }
            emojiFontFamily = if (emojiFontObj != null) FontFamily(listOf(emojiFontObj)) else null
        } else {
            emojiFontFamily = emojiOverride
            extraLoaded.add("custom-emoji")
        }

        val symbolsFont: Font? = bundled?.symbols?.let { buildLoadedFont("bundled-symbols", it, FontWeight.Normal) }
            ?.also { extraLoaded.add("bundled-symbols") }
            ?: ensurePackLoaded("symbols", preloadNow = false)
        val devanagariFont: Font? = bundled?.devanagari?.let { buildLoadedFont("bundled-devanagari", it, FontWeight.Normal) }
            ?.also { extraLoaded.add("bundled-devanagari") }
            ?: ensurePackLoaded("devanagari", preloadNow = false)

        // 5. Deterministic fallback registration into the fresh FontCache's fontProvider:
        //    extras -> ordered UI -> unified emoji -> host system CJK (if Default) -> active locale CJK
        //    -> symbols -> Devanagari -> Latin (when not already leading orderedUi) -> other loaded scripts.
        //    Plain web with SC/default locale leads with locale CJK alone: it covers ASCII/Latin/digits so
        //    body text keeps a single Latin metric source, and the Latin pack is registered afterwards only
        //    as a resolver-level fallback for scripts locale CJK lacks (e.g. Greek/Cyrillic subsets).
        //    Other locales' CJK packs lack ASCII letters/digits, so Latin leads there instead.
        val orderedUi = when {
            systemUiFonts.isNotEmpty() -> systemUiFonts
            region == null || region == "sc" -> listOfNotNull(localeCjkFont)
            else -> listOfNotNull(latinFont)
        }
        for (font in orderedUi) preloadQuietly(newResolver, font)
        if (emojiOverride != null) {
            preloadFamilyQuietly(newResolver, emojiOverride)
        } else if (emojiFontObj != null) {
            preloadQuietly(newResolver, emojiFontObj)
        }
        for (font in systemCjkFonts) preloadQuietly(newResolver, font)
        if (localeCjkFont != null) preloadQuietly(newResolver, localeCjkFont)
        if (symbolsFont != null) preloadQuietly(newResolver, symbolsFont)
        if (devanagariFont != null) preloadQuietly(newResolver, devanagariFont)
        if (latinFont != null && latinFont !in orderedUi) preloadQuietly(newResolver, latinFont)

        // Previously downloaded script packs stay available without fetching again, but other CJK
        // regions are intentionally left out so global Han fallback uses only this locale's CJK.
        val activeCjkPack = cjkPackIdForLocale(locale)
        val alreadyPreloaded = LinkedHashSet<Font>()
        alreadyPreloaded.addAll(usableExtra)
        alreadyPreloaded.addAll(orderedUi)
        if (emojiFontObj != null) alreadyPreloaded.add(emojiFontObj)
        alreadyPreloaded.addAll(systemCjkFonts)
        if (localeCjkFont != null) alreadyPreloaded.add(localeCjkFont)
        if (latinFont != null) alreadyPreloaded.add(latinFont)
        if (symbolsFont != null) alreadyPreloaded.add(symbolsFont)
        if (devanagariFont != null) alreadyPreloaded.add(devanagariFont)
        val extraInstalled = ArrayList<Font>()
        for ((id, font) in loadedPacks.entries.toList()) {
            if (id.startsWith("cjk-") && id != activeCjkPack) continue
            if (font !in alreadyPreloaded) extraInstalled.add(font)
        }
        for (font in extraInstalled) preloadQuietly(newResolver, font)

        // Primary family for LocalTextStyle: extras -> orderedUi -> emoji -> system CJK -> locale CJK -> symbols -> Devanagari.
        val primaryFonts = LinkedHashSet<Font>()
        primaryFonts.addAll(usableExtra)
        primaryFonts.addAll(orderedUi)
        when {
            emojiOverride is FontListFontFamily -> primaryFonts.addAll(emojiOverride.fonts)
            emojiOverride != null -> { /* non-list family already preloaded above */ }
            emojiFontObj != null -> primaryFonts.add(emojiFontObj)
        }
        primaryFonts.addAll(systemCjkFonts)
        if (localeCjkFont != null) primaryFonts.add(localeCjkFont)
        if (symbolsFont != null) primaryFonts.add(symbolsFont)
        if (devanagariFont != null) primaryFonts.add(devanagariFont)
        val nextPrimary = if (primaryFonts.isNotEmpty()) FontFamily(primaryFonts.toList()) else FontFamily.Default

        activeResolver = newResolver
        fontResolver = newResolver
        primaryFontFamily = nextPrimary

        if (!listenerAttached) {
            WebUnresolvedSymbolsRegistry.addListener(listener)
            listenerAttached = true
        }
        initialized = true
        ready = true
        initialReady = true
        publish()
        startWorkers()
    }

    private fun chooseUiFace(faces: List<SystemFontFace>): SystemFontFace? {
        val regularUi = faces.filter { it.role == "ui" && !it.italic && it.weight in 300..450 }
        return regularUi.firstOrNull { it.variable } ?: regularUi.firstOrNull()
            ?: faces.firstOrNull { it.role == "ui" && !it.italic }
    }

    private fun chooseCjkFace(faces: List<SystemFontFace>): SystemFontFace? =
        faces.firstOrNull { it.role == "cjk" && !it.italic && it.weight in 300..500 }
            ?: faces.firstOrNull { it.role == "cjk" && !it.italic }

    private suspend fun fetchSystemBytes(id: String): ByteArray? = try {
        val result = withTimeoutOrNull(12_000) { KtPaneFonts.systemFaceBytes(id) }
        (result as? DesktopResult.Ok)?.value?.takeIf { hasFontMagic(it) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    private fun startWorkers() {
        if (workersStarted) return
        workersStarted = true
        scope.launch { codepointLoop() }
        scope.launch {
            while (isActive) {
                var manual = retrySignals.receive()
                while (true) {
                    val next = retrySignals.tryReceive().getOrNull() ?: break
                    if (next) manual = true
                }
                handleRetry(activeLocale, manual)
            }
        }
    }

    private suspend fun handleRetry(locale: String, manual: Boolean) {
        retryMutex.withLock {
            if (manual) {
                failureCount.clear()
                failed.removeAll { it != "catalog" }
                unsupported.clear()
            }
            publish()
            try {
                val cat = PaneFontShared.catalog(forceReload = true)
                if (cat != null) {
                    catalog = cat
                    failed.remove("catalog")
                }
                val activeCat = catalog
                val ids = LinkedHashSet<String>()
                if (manual) {
                    ids.add("latin")
                    if (!hasEmojiOverride) ids.add("emoji")
                    ids.addAll(listOf("symbols", "devanagari", cjkPackIdForLocale(locale)))
                }
                ids.addAll(failed.filter { it != "catalog" && (failureCount[it] ?: 0) < 3 })
                val targets = lastUnresolved.toSet()
                if (activeCat != null && targets.isNotEmpty()) {
                    for (pack in coveringPacks(activeCat, targets, locale)) {
                        if (pack.id !in loadedPacks && (failureCount[pack.id] ?: 0) < 3) ids.add(pack.id)
                    }
                }
                var anyLoaded = false
                for (id in ids) {
                    if (id in loadedPacks) continue
                    if (!manual && (failureCount[id] ?: 0) >= 3) continue
                    if (ensurePackLoaded(id, preloadNow = true) != null) anyLoaded = true
                }
                if (anyLoaded || manual) {
                    try {
                        WebUnresolvedSymbolsRegistry.onNewFontInstalled()
                    } catch (_: Throwable) {
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Keep failure info already published by ensurePackLoaded.
            } finally {
                publish()
            }
        }
    }

    private suspend fun codepointLoop() {
        val pending = LinkedHashSet<Int>()
        while (true) {
            try {
                if (pending.isEmpty()) {
                    pending.addAll(batches.receive())
                }
                var budget = 10
                while (budget-- > 0 && scope.isActive) {
                    val next = withTimeoutOrNull(60.milliseconds) { batches.receive() } ?: break
                    pending.addAll(next)
                }
                drainBatch(pending, activeLocale)
                pending.clear()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Listener/worker failures must never reach the page as unhandled exceptions.
            }
        }
    }

    private suspend fun drainBatch(pending: Set<Int>, locale: String) {
        val filtered = pending.filter { cp ->
            cp in 0..0x10ffff && !isIgnorableFontCodepoint(cp) && cp !in unsupported && cp !in inFlightCps
        }.distinct()
        if (filtered.isEmpty()) return
        lastUnresolved.addAll(filtered)
        while (lastUnresolved.size > 1024) {
            val oldest = lastUnresolved.iterator().next()
            lastUnresolved.remove(oldest)
        }
        val cat = catalog ?: PaneFontShared.catalog(forceReload = true)?.also { catalog = it }
        if (cat == null) {
            failed.add("catalog")
            publish()
            return
        }

        val packScores = LinkedHashMap<String, Int>()
        val unsupportedNow = ArrayList<Int>()
        for (cp in filtered) {
            val covering = coveringPacks(cat, setOf(cp), locale)
            val untried = covering.filter { it.id !in attemptedPacks && (failureCount[it.id] ?: 0) < 3 }
            if (covering.isEmpty() || untried.isEmpty()) {
                unsupportedNow.add(cp)
            } else {
                for (pack in untried) packScores[pack.id] = (packScores[pack.id] ?: 0) + 1
            }
        }
        if (unsupportedNow.isNotEmpty()) {
            unsupported.addAll(unsupportedNow)
            publish()
        }
        if (packScores.isEmpty()) return

        val orderedPacks = packScores.entries.sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
        ).map { it.key }

        val cpsToCover = filtered.filter { it !in unsupportedNow }
        inFlightCps.addAll(cpsToCover)
        var anyInstalled = false
        try {
            // Download and decode concurrently, then install into the font provider strictly in
            // orderedPacks sequence so fallback priority never depends on network timing.
            val fetched = coroutineScope {
                val jobs = orderedPacks.map { id ->
                    async {
                        sem.withPermit {
                            val m = packMutex(id)
                            val cached = m.withLock { loadedPacks[id] }
                            if (cached != null) {
                                id to (cached to true)
                            } else {
                                id to PaneFontShared.obtainPackFont(id, allowBundledSc = bundledScRef)
                            }
                        }
                    }
                }
                jobs.map { it.await() }
            }
            for ((id, pair) in fetched) {
                val m = packMutex(id)
                val installed = m.withLock {
                    val wasLoaded = loadedPacks.containsKey(id)
                    val font = applyObtainedPack(id, pair.first, pair.second, preloadNow = true)
                    !wasLoaded && font != null
                }
                if (installed) anyInstalled = true
                publish()
            }
        } finally {
            inFlightCps.removeAll(cpsToCover.toSet())
        }

        val canStillTry = cpsToCover.filter { cp ->
            coveringPacks(cat, setOf(cp), locale)
                .any { it.id !in attemptedPacks && (failureCount[it.id] ?: 0) < 3 }
        }.toSet()
        val nowUnsupported = cpsToCover - canStillTry
        if (nowUnsupported.isNotEmpty()) unsupported.addAll(nowUnsupported)
        publish()

        if (anyInstalled) {
            try {
                WebUnresolvedSymbolsRegistry.onNewFontInstalled()
            } catch (_: Throwable) {
            }
        }
    }
}

/**
 * Font orchestration used by `PaneTheme`. Nested `PaneTheme` instances that did not override any font
 * parameter reuse the enclosing runtime snapshot and never start a second font pipeline.
 */
@Composable
internal fun PaneFontScope(
    fontMode: PaneFontMode,
    locale: String?,
    fontFamily: FontFamily?,
    extraFonts: List<Font>,
    emojiFontFamily: FontFamily?,
    colorsCanvas: Color,
    content: @Composable (textFamily: FontFamily?, emojiFamily: FontFamily?, status: PaneFontStatus) -> Unit,
) {
    val inherited = LocalPaneFontRuntime.current
    val hasOverrides = fontFamily != null || extraFonts.isNotEmpty() || emojiFontFamily != null ||
        locale != null || fontMode != PaneFontMode.Default
    if (inherited != null && !hasOverrides) {
        content(inherited.textFamily, inherited.emojiFamily, inherited.status)
        return
    }
    val resolver = LocalFontFamilyResolver.current
    val scope = rememberCoroutineScope()
    val bundled = LocalPaneBundledFonts.current
    val effectiveLocale = remember(locale) { locale ?: browserLocaleTag() }
    val controller = remember(resolver, scope) { PaneFontController(resolver, scope) }

    LaunchedEffect(controller, fontMode, effectiveLocale, bundled, extraFonts, emojiFontFamily) {
        controller.initialize(fontMode, effectiveLocale, bundled, extraFonts, emojiFontFamily)
    }
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    val ready = controller.ready
    val status = controller.status
    val textFamily = fontFamily ?: controller.primaryFontFamily
    val emojiFamily = emojiFontFamily ?: controller.emojiFontFamily
    val runtime = remember(textFamily, emojiFamily, ready, status) {
        PaneFontRuntime(textFamily, emojiFamily, ready, status)
    }
    if (!ready && !controller.initialReady) {
        CompositionLocalProvider(
            LocalFontFamilyResolver provides controller.fontResolver,
            LocalPaneFontStatus provides status,
        ) {
            Box(Modifier.fillMaxSize().background(colorsCanvas))
        }
        return
    }
    CompositionLocalProvider(
        LocalFontFamilyResolver provides controller.fontResolver,
        LocalPaneFontRuntime provides runtime,
    ) {
        content(textFamily, emojiFamily, status)
    }
}
