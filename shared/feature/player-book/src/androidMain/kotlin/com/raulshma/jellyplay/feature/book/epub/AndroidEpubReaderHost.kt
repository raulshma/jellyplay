package com.raulshma.jellyplay.feature.book.epub

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Android EPUB host: a stock `android.webkit.WebView` rendering the inlined
 * reader page over `https://jellyplay.local` (an HTTPS base URL avoids
 * file:// access entirely). JS → native rides `addJavascriptInterface`
 * (JSON-parsed on the bridge thread, then the typed events re-posted onto
 * the main thread for the event seam — the bridge thread must never touch
 * the WebView or Compose state); appearance pushes and commands ride
 * `evaluateJavascript`.
 *
 * The boot-transfer ladder lives in [BookTransferEffects] (shared with the
 * desktop host); this host's divergent halves are the WebView eval seam and
 * the LATCHED page-load fact. Android has no viewer status to watch (no
 * KcefStatus) — its boot failures are the page build and the encode, both
 * folded into [failBoot] here (the same error veil + retry semantics
 * desktop's viewer failures get): an IOException in either used to be an
 * uncaught composition-effect crash, and a failed page build used to pin the
 * boot veil forever (no WebView, no events).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun rememberEpubReaderHost(
    bookFile: Path,
    resumePercent: Double,
    appearance: EpubAppearance,
    onEvent: EpubEventListener,
    // The stock WebView is lightweight — Compose sheets/dialogs composite
    // above it, so the desktop windowed-CEF occlusion toggle is a no-op here.
    overlayActive: Boolean,
    modifier: Modifier,
): EpubReaderHandle {
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    var pageHtml by remember { mutableStateOf<String?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }
    // The boot-transfer ladder's gate state (generation gating + payload) —
    // see BookDeliveryTracker for the full story.
    val delivery = remember { BookDeliveryTracker() }

    // The RAW seam, bypassing the delivery receipt: boot failures must fail
    // WITHOUT latching a delivery for a page generation that never received
    // the book (a receipt here would bar the retry's transfer via shouldSend).
    val rawEventsRef = rememberUpdatedState(onEvent)
    fun failBoot() = rawEventsRef.value.failBoot()

    // The whole ladder — receipt wiring, the streamed chunk transfer (with
    // the failure fold into failBoot), appearance push. The eval reads the
    // view live so a rebuilt WebView (AndroidView recycle) gets the
    // re-sent book, not a stale capture.
    val receivingEvents = BookTransferEffects(
        bookFile = bookFile,
        resumePercent = resumePercent,
        appearance = appearance,
        onEvent = onEvent,
        delivery = delivery,
        pageLoaded = pageLoaded,
        eval = { script -> webViewRef.value?.evaluateJavascript(script, null) },
        openTransfer = { file ->
            withContext(Dispatchers.IO) { EpubBookCodec.openChunkedTransfer(file) }
        },
        onFailBoot = ::failBoot,
    )
    val eventsRef = rememberUpdatedState(receivingEvents)
    // `addJavascriptInterface` methods run on the WebView's private JavaBridge
    // thread. Parsing happens right there — off main, where the large toc /
    // searchResults payloads used to be JSON-parsed inside the posted
    // runnable — and only the TYPED events re-post onto the main thread:
    // the tap events turn around and drive the host handle
    // (evaluateJavascript — UI-thread only) and Compose screen state, so
    // the seam itself stays on the thread the screen was written for.
    // Parsing on the single bridge thread keeps the event order the page
    // posted them in (a Default-pool parse could reorder).
    val bridge = remember {
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        EpubAndroidBridge { raw ->
            val events = EpubEventParser.parse(raw)
            mainHandler.post { events.forEach(eventsRef.value::onEvent) }
        }
    }

    // A failed page build leaves pageHtml null — no WebView load, no events,
    // the stuck boot veil without this failure fold.
    LaunchedEffect(Unit) {
        runCatchingRethrowingCancellation { EpubReaderHtml.build() }
            .onSuccess { pageHtml = it }
            .onFailure { failBoot() }
    }
    // Load the page as soon as the built HTML and the WebView exist; its
    // onPageFinished hook flips `pageLoaded`, which gates every
    // evaluateJavascript below (a script before page-finished is a no-op).
    LaunchedEffect(pageHtml, webViewRef.value) {
        val html = pageHtml ?: return@LaunchedEffect
        val view = webViewRef.value ?: return@LaunchedEffect
        view.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                // The page is self-contained; no local file/content access.
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                addJavascriptInterface(bridge, HOST_BRIDGE_NAME)
                val fontsDir = File(ctx.filesDir, READER_FONTS_DIR_NAME)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        pageLoaded = true
                        delivery.onPageLoadFinished()
                    }

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? =
                        interceptEpubFontRequest(request.url?.toString(), fontsDir)
                            ?: super.shouldInterceptRequest(view, request)
                }
                webViewRef.value = this
            }
        },
        onRelease = { view ->
            if (webViewRef.value === view) webViewRef.value = null
            view.destroy()
        },
    )

    return remember {
        EvaluatingEpubReaderHandle(
            viewerDownloadProgress = neverDownloads,
            eval = { script -> webViewRef.value?.evaluateJavascript(script, null) },
        )
    }
}

/**
 * Trust boundary: the native bridge is reachable from book-supplied scripts
 * (EPUBs may embed JS). It can only report reader events (percent/toc/status)
 * — no file, cookie, or credential surface — so a hostile book can at worst
 * lie about reading progress on its own item.
 */
/** JS bridge object the page calls as `window.hostBridge.post(json)`. */
private class EpubAndroidBridge(private val onEvent: (String) -> Unit) {
    @JavascriptInterface
    fun post(json: String?) {
        if (!json.isNullOrBlank()) onEvent(json)
    }
}

/** Android never downloads a viewer — the progress State is permanently null. */
private val neverDownloads = mutableStateOf<Float?>(null)

private const val BASE_URL = "https://jellyplay.local/"
private const val HOST_BRIDGE_NAME = "hostBridge"
private const val READER_FONTS_DIR_NAME = "reader-fonts"
private const val READER_FONT_URL_PREFIX = "https://jellyplay.local/__reader_fonts/"

/**
 * Serves imported custom fonts to the EPUB rendition over the page's own
 * `https://jellyplay.local` origin (so `@font-face` never needs `file://`
 * access or large base64 evaluateJavascript payloads). Only a single
 * URL-decoded `.ttf`/`.otf` file segment whose canonical parent is exactly
 * [fontsDir] is served; anything else returns `null` (WebView default).
 */
internal fun interceptEpubFontRequest(url: String?, fontsDir: File): WebResourceResponse? {
    if (url == null || !url.startsWith(READER_FONT_URL_PREFIX)) return null
    val tail = url.substring(READER_FONT_URL_PREFIX.length)
    if (tail.isEmpty() || tail.contains('/') || tail.contains('\\') ||
        tail.contains('?') || tail.contains('#')
    ) {
        return null
    }
    val decoded = runCatching { URLDecoder.decode(tail, StandardCharsets.UTF_8.name()) }.getOrNull()
        ?: return null
    if (decoded.isEmpty() || decoded.contains('/') || decoded.contains('\\') ||
        decoded.contains("..") || decoded.any { it.isISOControl() }
    ) {
        return null
    }
    val mime = when {
        decoded.endsWith(".ttf", ignoreCase = true) -> "font/ttf"
        decoded.endsWith(".otf", ignoreCase = true) -> "font/otf"
        else -> return null
    }
    val canonicalDir = runCatching { fontsDir.toPath().toRealPath().toFile() }.getOrNull() ?: return null
    // File.canonicalFile can leave the final symbolic link unresolved on Windows.
    val canonicalFile = runCatching { File(canonicalDir, decoded).toPath().toRealPath().toFile() }.getOrNull()
        ?: return null
    if (canonicalFile.parentFile != canonicalDir || !canonicalFile.isFile) return null
    val stream = runCatching { FileInputStream(canonicalFile) }.getOrNull() ?: return null
    return WebResourceResponse(mime, "utf-8", stream).apply {
        setStatusCodeAndReasonPhrase(200, "OK")
        setResponseHeaders(mapOf("Access-Control-Allow-Origin" to "*"))
    }
}
