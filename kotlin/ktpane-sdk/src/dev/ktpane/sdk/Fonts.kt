@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.ktpane.sdk

import kotlin.io.encoding.Base64
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

/** A font face discovered on the desktop host. [id] is an opaque token, not a file path. */
data class SystemFontFace(
    val id: String,
    val role: String,
    val family: String,
    val postScriptName: String,
    val weight: Int,
    val italic: Boolean,
    val variable: Boolean,
)

/** Typed access to host font discovery and byte extraction. Pure browser pages report Unavailable. */
object KtPaneFonts {
    val isAvailable: Boolean get() = fontHostAvailable()

    suspend fun systemManifest(locale: String? = null): DesktopResult<List<SystemFontFace>> {
        if (!KtPaneFonts.isAvailable) return DesktopResult.Unavailable
        val reply = fontInvoke("ktpane_font_system_manifest", fontLocaleArgs(locale)).await()
        return when (reply.status) {
            "ok" -> try {
                val parsed = parseJson(reply.json ?: "[]") as? List<*>
                    ?: return DesktopResult.Failed("Invalid font manifest")
                val faces = parsed.map { item ->
                    val obj = item as? Map<*, *> ?: return DesktopResult.Failed("Invalid font manifest entry")
                    SystemFontFace(
                        id = obj["id"] as? String ?: return DesktopResult.Failed("Font id missing"),
                        role = obj["role"] as? String ?: "",
                        family = obj["family"] as? String ?: "",
                        postScriptName = obj["postScriptName"] as? String ?: "",
                        weight = (obj["weight"] as? Double)?.toInt() ?: 400,
                        italic = obj["italic"] as? Boolean ?: false,
                        variable = obj["variable"] as? Boolean ?: false,
                    )
                }
                DesktopResult.Ok(faces)
            } catch (failure: Throwable) {
                DesktopResult.Failed(failure.message ?: "Invalid font manifest")
            }
            "denied" -> DesktopResult.Denied
            else -> DesktopResult.Failed(reply.message ?: "Font manifest request failed")
        }
    }

    suspend fun systemFaceBytes(id: String): DesktopResult<ByteArray> {
        if (!KtPaneFonts.isAvailable) return DesktopResult.Unavailable
        if (id.isEmpty() || id.length > 64) return DesktopResult.Failed("Invalid font id")
        val reply = fontInvoke("ktpane_font_system_face", fontIdArgs(id)).await()
        return when (reply.status) {
            "ok" -> try {
                val bytes = Base64.decode(reply.base64 ?: "")
                if (!isSfnt(bytes)) {
                    DesktopResult.Failed("Invalid system font bytes")
                } else {
                    DesktopResult.Ok(bytes)
                }
            } catch (failure: Throwable) {
                DesktopResult.Failed(failure.message ?: "Invalid system font bytes")
            }
            "denied" -> DesktopResult.Denied
            else -> DesktopResult.Failed(reply.message ?: "System font read failed")
        }
    }
}

private fun isSfnt(bytes: ByteArray): Boolean {
    if (bytes.size < 48) return false
    val tag = ((bytes[0].toInt() and 0xff) shl 24) or
        ((bytes[1].toInt() and 0xff) shl 16) or
        ((bytes[2].toInt() and 0xff) shl 8) or
        (bytes[3].toInt() and 0xff)
    return tag == 0x00010000.toInt() || tag == 0x4f54544f.toInt() || tag == 0x74727565.toInt()
}

private external interface FontBridgeReply : JsAny {
    val status: String
    val json: String?
    val base64: String?
    val message: String?
}

private fun fontHostAvailable(): Boolean =
    js("typeof globalThis.__TAURI__?.core?.invoke === 'function'")
private fun fontLocaleArgs(locale: String?): JsAny = js("({ locale: locale })")
private fun fontIdArgs(id: String): JsAny = js("({ id: id })")

private fun fontInvoke(command: String, args: JsAny): Promise<FontBridgeReply> = js("""
    Promise.resolve().then(() => globalThis.__TAURI__.core.invoke(command, args)).then(
        value => {
            try {
                if (command === 'ktpane_font_system_manifest') {
                    if (!Array.isArray(value)) return { status: 'failed', message: 'Invalid font manifest' };
                    return { status: 'ok', json: JSON.stringify(value) };
                }
                let bytes = null;
                if (value instanceof Uint8Array) bytes = value;
                else if (value instanceof ArrayBuffer) bytes = new Uint8Array(value);
                else if (typeof ArrayBuffer !== 'undefined' && ArrayBuffer.isView(value))
                    bytes = new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
                else if (Array.isArray(value)) bytes = new Uint8Array(value);
                else if (value && typeof value === 'object') {
                    const keys = Object.keys(value);
                    if (keys.length > 0 && keys.every(k => /^\d+$/.test(k))) {
                        keys.sort((a, b) => Number(a) - Number(b));
                        bytes = new Uint8Array(keys.map(k => value[k]));
                    }
                }
                if (!bytes || bytes.byteLength < 12) {
                    return { status: 'failed', message: 'Empty or invalid font payload' };
                }
                let binary = '';
                const chunk = 0x8000;
                for (let offset = 0; offset < bytes.length; offset += chunk) {
                    binary += String.fromCharCode.apply(null, bytes.subarray(offset, offset + chunk));
                }
                return { status: 'ok', base64: btoa(binary) };
            } catch (inner) {
                return { status: 'failed', message: 'Failed to decode font payload' };
            }
        },
        error => {
            const text = typeof error === 'string' ? error : (error && error.message ? String(error.message) : '');
            if (/not allowed|explicitly denied|forbidden/i.test(text)) return { status: 'denied' };
            return { status: 'failed', message: 'Desktop font request failed' };
        }
    )
""")

/** Outcome of a local font asset fetch. HTTP, integrity and format failures never escape as page errors. */
sealed interface FontFetchResult<out T> {
    data class Ok<T>(val value: T) : FontFetchResult<T>
    data class Failed(val message: String) : FontFetchResult<Nothing>
    data object Cancelled : FontFetchResult<Nothing>
}

private external interface FontFetchLease : JsAny {
    val ready: Promise<FetchStatusBox>
    fun dispose()
}

private fun startFontFetch(path: String): FontFetchLease = js("""
    (() => {
        let controller = null;
        try {
            const base = (typeof document !== 'undefined' && document.baseURI) ? document.baseURI : location.href;
            const url = new URL(path, base);
            if (url.protocol !== location.protocol || url.host !== location.host) {
                return {
                    ready: Promise.resolve({ status: 'failed', message: 'cross-origin font url rejected' }),
                    dispose() {}
                };
            }
            controller = new AbortController();
            const signal = controller.signal;
            const ready = fetch(url.href, { signal, credentials: 'same-origin' })
                .then(response => {
                    if (!response.ok) return { status: 'failed', message: 'http ' + response.status };
                    return response.arrayBuffer();
                })
                .then(buf => {
                    if (!buf) return { status: 'failed', message: 'empty response' };
                    const bytes = new Uint8Array(buf);
                    if (bytes.byteLength < 12) return { status: 'failed', message: 'truncated font header' };
                    const view = new DataView(buf, bytes.byteOffset, bytes.byteLength);
                    const magic = view.getUint32(0);
                    const declared = view.getUint32(8);
                    const isWoff2 = magic === 0x774f4632;
                    const isSfnt = magic === 0x00010000 || magic === 0x4f54544f || magic === 0x74727565;
                    if (!isWoff2 && !isSfnt) return { status: 'failed', message: 'not a font binary' };
                    if (isWoff2 && declared !== bytes.byteLength) {
                        return { status: 'failed', message: 'woff2 length mismatch' };
                    }
                    let binary = '';
                    const chunk = 0x8000;
                    for (let offset = 0; offset < bytes.length; offset += chunk) {
                        binary += String.fromCharCode.apply(null, bytes.subarray(offset, offset + chunk));
                    }
                    return { status: 'ok', base64: btoa(binary), bytes: bytes.byteLength };
                })
                .catch(err => {
                    if (signal.aborted || (err && err.name === 'AbortError')) {
                        return { status: 'cancelled' };
                    }
                    return { status: 'failed', message: 'fetch failed: ' + (err && err.message ? err.message : String(err)) };
                });
            return { ready, dispose() { try { controller.abort(); } catch (_) {} } };
        } catch (err) {
            if (controller) { try { controller.abort(); } catch (_) {} }
            return { ready: Promise.resolve({ status: 'failed', message: 'invalid font request' }), dispose() {} };
        }
    })()
""")

private external interface FetchStatusBox : JsAny {
    val status: String
    val base64: String?
    val message: String?
}

/**
 * Fetch one local font file (relative to the page base URL or same-origin absolute).
 * Validates same-origin, HTTP 200, binary magic/length, [expectedBytes] and [expectedSha256].
 * Cancelling the calling coroutine aborts the underlying HTTP request.
 */
suspend fun loadFontPackBytes(
    path: String,
    expectedBytes: Long? = null,
    expectedSha256: String? = null,
    timeoutMillis: Long = 20_000,
): FontFetchResult<ByteArray> {
    if (path.isBlank()) return FontFetchResult.Failed("Blank font path")
    val lease = try {
        startFontFetch(path)
    } catch (failure: Throwable) {
        return FontFetchResult.Failed(failure.message ?: "Cannot start font fetch")
    }
    return try {
        val box: FetchStatusBox = withTimeout(timeoutMillis.milliseconds) { lease.ready.await() }
        currentCoroutineContext().ensureActive()
        when (box.status) {
            "ok" -> {
                val bytes = try {
                    Base64.decode(box.base64 ?: "")
                } catch (failure: Throwable) {
                    return FontFetchResult.Failed("Invalid base64 font payload")
                }
                when {
                    expectedBytes != null && bytes.size.toLong() != expectedBytes ->
                        FontFetchResult.Failed("Font byte length mismatch: ${bytes.size} != $expectedBytes")
                    expectedSha256 != null && sha256Hex(bytes) != expectedSha256.lowercase() ->
                        FontFetchResult.Failed("Font sha256 mismatch")
                    else -> FontFetchResult.Ok(bytes)
                }
            }
            "cancelled" -> {
                currentCoroutineContext().ensureActive()
                FontFetchResult.Cancelled
            }
            else -> FontFetchResult.Failed(box.message ?: "Font fetch failed")
        }
    } catch (timeout: TimeoutCancellationException) {
        FontFetchResult.Failed("Font fetch timed out after ${timeoutMillis}ms")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        FontFetchResult.Failed(failure.message ?: "Font fetch failed")
    } finally {
        try { lease.dispose() } catch (_: Throwable) {}
    }
}

private external interface TextFetchLease : JsAny {
    val ready: Promise<FetchStatusBox>
    fun dispose()
}

private fun startTextFetch(path: String): TextFetchLease = js("""
    (() => {
        let controller = null;
        try {
            const base = (typeof document !== 'undefined' && document.baseURI) ? document.baseURI : location.href;
            const url = new URL(path, base);
            if (url.protocol !== location.protocol || url.host !== location.host) {
                return {
                    ready: Promise.resolve({ status: 'failed', message: 'cross-origin url rejected' }),
                    dispose() {}
                };
            }
            controller = new AbortController();
            const signal = controller.signal;
            const ready = fetch(url.href, { signal, credentials: 'same-origin' })
                .then(response => {
                    if (!response.ok) return { status: 'failed', message: 'http ' + response.status };
                    return response.text();
                })
                .then(text => (text ? { status: 'ok', base64: text } : { status: 'failed', message: 'empty text response' }))
                .catch(err => {
                    if (signal.aborted || (err && err.name === 'AbortError')) return { status: 'cancelled' };
                    return { status: 'failed', message: 'text fetch failed: ' + (err && err.message ? err.message : String(err)) };
                });
            return { ready, dispose() { try { controller.abort(); } catch (_) {} } };
        } catch (err) {
            if (controller) { try { controller.abort(); } catch (_) {} }
            return { ready: Promise.resolve({ status: 'failed', message: 'invalid text request' }), dispose() {} };
        }
    })()
""")

/** Fetch and parse the local `fonts/catalog.json` index. Never throws non-cancellation failures. */
suspend fun loadFontPackCatalog(
    path: String = "fonts/catalog.json",
    timeoutMillis: Long = 15_000,
): FontFetchResult<FontPackCatalog> {
    val lease = try {
        startTextFetch(path)
    } catch (failure: Throwable) {
        return FontFetchResult.Failed(failure.message ?: "Cannot start catalog fetch")
    }
    return try {
        val box: FetchStatusBox = withTimeout(timeoutMillis.milliseconds) { lease.ready.await() }
        currentCoroutineContext().ensureActive()
        when (box.status) {
            "ok" -> try {
                FontFetchResult.Ok(FontPackCatalog.parse(box.base64 ?: ""))
            } catch (failure: Throwable) {
                FontFetchResult.Failed(failure.message ?: "Invalid font catalog JSON")
            }
            "cancelled" -> {
                currentCoroutineContext().ensureActive()
                FontFetchResult.Cancelled
            }
            else -> FontFetchResult.Failed(box.message ?: "Font catalog fetch failed")
        }
    } catch (timeout: TimeoutCancellationException) {
        FontFetchResult.Failed("Font catalog timed out after ${timeoutMillis}ms")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        FontFetchResult.Failed(failure.message ?: "Font catalog failed")
    } finally {
        try { lease.dispose() } catch (_: Throwable) {}
    }
}

/** Returns the browser's preferred locale tag without throwing in non-browser hosts. */
fun browserLocaleTag(): String =
    js("(() => { try { return (navigator.languages && navigator.languages[0]) || navigator.language || 'en-US'; } catch (_) { return 'en-US'; } })()")

/**
 * Preferred CJK region for a BCP-47-ish locale tag: `sc`, `tw`, `hk`, `jp`, `kr`, or null for non-CJK locales.
 */
fun localeCjkRegion(locale: String?): String? {
    if (locale.isNullOrBlank()) return null
    val parts = locale.trim().lowercase().replace('_', '-').split('-')
    val language = parts.firstOrNull() ?: return null
    val region = parts.drop(1).firstOrNull { it.length == 2 || (it.length == 3 && it.all { c -> c.isDigit() }) }
    val script = parts.drop(1).firstOrNull { it.length == 4 && it.all { c -> c.isLetter() } }
    return when (language) {
        "ja" -> "jp"
        "ko" -> "kr"
        "zh" -> when {
            region == "hk" || region == "mo" -> "hk"
            region == "tw" || script == "hant" -> "tw"
            else -> "sc"
        }
        else -> null
    }
}

/** Pack id in the bundled catalog for a CJK region returned by [localeCjkRegion]. */
fun cjkPackId(region: String): String = when (region) {
    "tw" -> "cjk-tc"
    "hk" -> "cjk-hk"
    "jp" -> "cjk-jp"
    "kr" -> "cjk-kr"
    else -> "cjk-sc"
}

/** CJK pack id whose Han glyph forms match [locale] best, defaulting to Simplified Chinese. */
fun cjkPackIdForLocale(locale: String?): String = cjkPackId(localeCjkRegion(locale) ?: "sc")

private fun isHangulCodepoint(cp: Int): Boolean =
    cp in 0x1100..0x11ff || cp in 0x3130..0x318f || cp in 0xac00..0xd7a3

/**
 * Characters that must never trigger font pack downloads on their own (controls, format
 * marks and standalone variation selectors). Private-use codepoints are intentionally
 * not ignored so callers can observe them in unsupportedCodepoints.
 */
fun isIgnorableFontCodepoint(cp: Int): Boolean =
    cp < 0x20 || cp in 0x7f..0x9f || cp == 0xad || cp in 0x200b..0x200f ||
        cp in 0x202a..0x202e || cp in 0x2060..0x206f || cp == 0xfeff ||
        cp in 0xfe00..0xfe0f || cp in 0xe0100..0xe01ef

/** A downloadable script or regional font package from `catalog.json`. */
data class FontPack(
    val id: String,
    val file: String,
    val bytes: Long,
    val sha256: String,
    val family: String,
    val role: String,
    val scripts: List<String>,
    val ranges: List<Int>,
    val region: String? = null,
) {
    init {
        require(id.isNotBlank() && file.isNotBlank())
        require(ranges.size % 2 == 0)
    }

    /** Binary search over flattened inclusive `[start, end]` pairs. */
    fun containsCodepoint(codePoint: Int): Boolean {
        if (codePoint < 0) return false
        var lo = 0
        var hi = ranges.size / 2 - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val start = ranges[mid * 2]
            val end = ranges[mid * 2 + 1]
            if (codePoint < start) hi = mid - 1
            else if (codePoint > end) lo = mid + 1
            else return true
        }
        return false
    }

    fun covers(codePoints: Collection<Int>): Int {
        var count = 0
        for (cp in codePoints) if (containsCodepoint(cp)) count++
        return count
    }
}

/** Parsed offline index of locally served script font packs. */
data class FontPackCatalog(
    val baseUrl: String = "fonts/",
    val packs: List<FontPack>,
) {
    private val byId: Map<String, FontPack> by lazy { packs.associateBy { it.id } }

    fun findById(id: String): FontPack? = byId[id]

    fun urlFor(pack: FontPack): String = baseUrl.trimEnd('/') + "/" + pack.file

    /**
     * Picks packs that cover the most requested codepoints.
     * Han characters only use the current locale's regional CJK pack (non-CJK locales
     * default to SC, matching initial font setup; never a mixed SC/TC/JP order);
     * Hangul may additionally fall back to the Korean pack on non-Korean locales.
     */
    fun candidatePacks(codePoints: Set<Int>, locale: String?): List<FontPack> {
        val cps = codePoints.filter { it in 0..0x10ffff && !isIgnorableFontCodepoint(it) }.distinct()
        if (cps.isEmpty()) return emptyList()
        val localeRegion = localeCjkRegion(locale) ?: "sc"
        val scored = ArrayList<Pair<FontPack, Int>>(packs.size)
        for (pack in packs) {
            if (pack.role == "cjk") {
                val region = pack.region
                val allowedForSet = cps.any { cp ->
                    region == localeRegion || (region == "kr" && isHangulCodepoint(cp))
                }
                if (!allowedForSet) continue
            }
            val score = pack.covers(cps.filter { cp ->
                if (pack.role != "cjk") true
                else pack.region == localeRegion || (pack.region == "kr" && isHangulCodepoint(cp))
            })
            if (score > 0) scored.add(pack to score)
        }
        scored.sortWith(compareByDescending<Pair<FontPack, Int>> { it.second }.thenBy { it.first.id })
        return scored.map { it.first }
    }

    companion object {
        fun parse(jsonText: String): FontPackCatalog {
            val root = parseJson(jsonText) as? Map<*, *>
                ?: throw IllegalArgumentException("Font catalog must be a JSON object")
            val version = (root["version"] as? Double)?.toInt() ?: 1
            require(version == 1) { "Unsupported font catalog version $version" }
            val baseUrl = (root["baseUrl"] as? String)?.takeIf { it.isNotBlank() } ?: "fonts/"
            val rawPacks = root["packs"] as? List<*> ?: throw IllegalArgumentException("Font catalog missing packs")
            val seen = mutableSetOf<String>()
            val packs = rawPacks.map { raw ->
                val obj = raw as? Map<*, *> ?: throw IllegalArgumentException("Invalid pack entry")
                val rangesRaw = obj["ranges"] as? List<*> ?: throw IllegalArgumentException("Pack missing ranges")
                val ranges = rangesRaw.map {
                    (it as? Double)?.toInt() ?: throw IllegalArgumentException("Invalid range value")
                }
                val id = obj["id"] as? String ?: throw IllegalArgumentException("Pack missing id")
                require(seen.add(id)) { "Duplicate pack id $id" }
                FontPack(
                    id = id,
                    file = obj["file"] as? String ?: throw IllegalArgumentException("Pack missing file"),
                    bytes = (obj["bytes"] as? Double)?.toLong() ?: 0L,
                    sha256 = obj["sha256"] as? String ?: "",
                    family = obj["family"] as? String ?: id,
                    role = obj["role"] as? String ?: "script",
                    scripts = (obj["scripts"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                    ranges = ranges,
                    region = obj["region"] as? String,
                )
            }
            return FontPackCatalog(baseUrl, packs)
        }
    }
}

/** Minimal self-contained JSON reader so the SDK stays free of extra serialization dependencies. */
private class MiniJson(private val text: String) {
    private var pos = 0

    fun parse(): Any? {
        skipSpace()
        val value = readValue()
        skipSpace()
        if (pos != text.length) throw IllegalArgumentException("Trailing characters in JSON at $pos")
        return value
    }

    private fun skipSpace() {
        while (pos < text.length && text[pos].let { it == ' ' || it == '\n' || it == '\r' || it == '\t' }) pos++
    }

    private fun readValue(): Any? {
        skipSpace()
        if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val c = text[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> readLiteral("true", true)
            'f' -> readLiteral("false", false)
            'n' -> readLiteral("null", null)
            else -> {
                if (c == '-' || c in '0'..'9') readNumber()
                else throw IllegalArgumentException("Unexpected character '$c' at $pos")
            }
        }
    }

    private fun readLiteral(word: String, value: Any?): Any? {
        if (!text.startsWith(word, pos)) throw IllegalArgumentException("Invalid literal at $pos")
        pos += word.length
        return value
    }

    private fun readNumber(): Double {
        val start = pos
        if (text[pos] == '-') pos++
        while (pos < text.length && (text[pos] in '0'..'9' || text[pos] in "eE+.-")) pos++
        return text.substring(start, pos).toDoubleOrNull()
            ?: throw IllegalArgumentException("Invalid number at $start")
    }

    private fun readObject(): Map<String, Any?> {
        pos++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipSpace()
        if (pos < text.length && text[pos] == '}') { pos++; return map }
        while (pos < text.length) {
            skipSpace()
            if (pos >= text.length || text[pos] != '"') throw IllegalArgumentException("Expected string key at $pos")
            val key = readString()
            skipSpace()
            if (pos >= text.length || text[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
            pos++
            map[key] = readValue()
            skipSpace()
            if (pos < text.length && text[pos] == ',') { pos++; continue }
            if (pos < text.length && text[pos] == '}') { pos++; return map }
            throw IllegalArgumentException("Expected ',' or '}' at $pos")
        }
        throw IllegalArgumentException("Unterminated object")
    }

    private fun readArray(): List<Any?> {
        pos++ // '['
        val list = ArrayList<Any?>()
        skipSpace()
        if (pos < text.length && text[pos] == ']') { pos++; return list }
        while (pos < text.length) {
            list.add(readValue())
            skipSpace()
            if (pos < text.length && text[pos] == ',') { pos++; continue }
            if (pos < text.length && text[pos] == ']') { pos++; return list }
            throw IllegalArgumentException("Expected ',' or ']' at $pos")
        }
        throw IllegalArgumentException("Unterminated array")
    }

    private fun readString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) break
                    when (val esc = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000c')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) throw IllegalArgumentException("Bad \\u escape")
                            val hex = text.substring(pos, pos + 4).toIntOrNull(16)
                                ?: throw IllegalArgumentException("Bad \\u escape")
                            pos += 4
                            sb.append(hex.toChar())
                        }
                        else -> throw IllegalArgumentException("Unknown escape $esc")
                    }
                }
                else -> sb.append(c)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }
}

private fun parseJson(text: String): Any? = MiniJson(text).parse()

// Self-contained SHA-256 (FIPS 180-4) for verifying pack bytes without WebCrypto async quirks.
private val SHA256_K = intArrayOf(
    0x428a2f98.toInt(), 0x71374491.toInt(), 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(), 0x3956c25b.toInt(), 0x59f111f1.toInt(), 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
    0xd807aa98.toInt(), 0x12835b01.toInt(), 0x243185be.toInt(), 0x550c7dc3.toInt(), 0x72be5d74.toInt(), 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
    0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6.toInt(), 0x240ca1cc.toInt(), 0x2de92c6f.toInt(), 0x4a7484aa.toInt(), 0x5cb0a9dc.toInt(), 0x76f988da.toInt(),
    0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(), 0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351.toInt(), 0x14292967.toInt(),
    0x27b70a85.toInt(), 0x2e1b2138.toInt(), 0x4d2c6dfc.toInt(), 0x53380d13.toInt(), 0x650a7354.toInt(), 0x766a0abb.toInt(), 0x81c2c92e.toInt(), 0x92722c85.toInt(),
    0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(), 0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070.toInt(),
    0x19a4c116.toInt(), 0x1e376c08.toInt(), 0x2748774c.toInt(), 0x34b0bcb5.toInt(), 0x391c0cb3.toInt(), 0x4ed8aa4a.toInt(), 0x5b9cca4f.toInt(), 0x682e6ff3.toInt(),
    0x748f82ee.toInt(), 0x78a5636f.toInt(), 0x84c87814.toInt(), 0x8cc70208.toInt(), 0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
)

private fun rotr(x: Int, n: Int): Int = (x ushr n) or (x shl (32 - n))

internal fun sha256Hex(input: ByteArray): String {
    var h0 = 0x6a09e667.toInt()
    var h1 = 0xbb67ae85.toInt()
    var h2 = 0x3c6ef372.toInt()
    var h3 = 0xa54ff53a.toInt()
    var h4 = 0x510e527f.toInt()
    var h5 = 0x9b05688c.toInt()
    var h6 = 0x1f83d9ab.toInt()
    var h7 = 0x5be0cd19.toInt()

    val bitLen = input.size.toLong() * 8L
    val paddedLength = ((input.size + 9 + 63) / 64) * 64
    val padded = ByteArray(paddedLength)
    input.copyInto(padded)
    padded[input.size] = 0x80.toByte()
    for (i in 0 until 8) {
        padded[paddedLength - 1 - i] = ((bitLen ushr (8 * i)) and 0xff).toByte()
    }

    val w = IntArray(64)
    var offset = 0
    while (offset < paddedLength) {
        for (i in 0 until 16) {
            val p = offset + i * 4
            w[i] = ((padded[p].toInt() and 0xff) shl 24) or
                ((padded[p + 1].toInt() and 0xff) shl 16) or
                ((padded[p + 2].toInt() and 0xff) shl 8) or
                (padded[p + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val s0 = rotr(w[i - 15], 7) xor rotr(w[i - 15], 18) xor (w[i - 15] ushr 3)
            val s1 = rotr(w[i - 2], 17) xor rotr(w[i - 2], 19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h0; var b = h1; var c = h2; var d = h3
        var e = h4; var f = h5; var g = h6; var h = h7
        for (i in 0 until 64) {
            val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
            val ch = (e and f) xor (e.inv() and g)
            val temp1 = h + s1 + ch + SHA256_K[i] + w[i]
            val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val temp2 = s0 + maj
            h = g; g = f; f = e; e = d + temp1
            d = c; c = b; b = a; a = temp1 + temp2
        }
        h0 += a; h1 += b; h2 += c; h3 += d
        h4 += e; h5 += f; h6 += g; h7 += h
        offset += 64
    }

    val hex = "0123456789abcdef"
    val out = StringBuilder(64)
    for (word in intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)) {
        for (shift in 28 downTo 0 step 4) {
            out.append(hex[(word ushr shift) and 0xf])
        }
    }
    return out.toString()
}
