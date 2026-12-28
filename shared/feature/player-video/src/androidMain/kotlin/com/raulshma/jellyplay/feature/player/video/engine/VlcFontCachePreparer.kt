package com.raulshma.jellyplay.feature.player.video.engine

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single-flight coordinator for LibVLC's one-time fontconfig cache build.
 *
 * Cold fontconfig scans on Android can take 30+ seconds when `/system/fonts`
 * contains large CJK TTC collections; once written to disk, subsequent cold
 * processes load the cache in a fraction of a second. Running the build on
 * [scope] ensures that:
 *  - background warmups and playback engine creation share one in-flight scan
 *    (never double-scanning),
 *  - cancelling a Play attempt only cancels its `.await()`, leaving the native
 *    scan to finish and persist its cache for the next attempt, and
 *  - a finished attempt (success or broken-ROM failure) is cached for the
 *    process lifetime so we never repeat a slow scan on every tap.
 */
internal class VlcFontCachePreparer(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val buildCache: () -> Boolean,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val onLog: (String) -> Unit = {},
) {
    private val lock = Any()
    private var inFlight: Deferred<Boolean>? = null
    private var completed = false
    private var lastResult = false

    private val _isPreparing = MutableStateFlow(false)
    val isPreparing: StateFlow<Boolean> = _isPreparing.asStateFlow()

    /** Starts the single-flight build if it has not already started or finished. */
    fun warm() {
        ensureStarted()
    }

    /**
     * Awaits the single-flight build, starting it if needed. Cancelling the
     * caller only cancels the wait; the background scan completes normally.
     */
    suspend fun awaitReady(): Boolean {
        val deferred = ensureStarted() ?: return synchronized(lock) { lastResult }
        return deferred.await()
    }

    private fun ensureStarted(): Deferred<Boolean>? {
        synchronized(lock) {
            if (completed) return null
            inFlight?.let { return it }
            _isPreparing.value = true
            val started = scope.async(dispatcher) {
                val t0 = nowMs()
                val ok = try {
                    buildCache()
                } catch (e: RuntimeException) {
                    onLog("VLC font cache unavailable: ${e.message}")
                    false
                }
                val elapsedMs = (nowMs() - t0).coerceAtLeast(0L)
                onLog("[JellyPlay][perf] vlcFontCacheMs=$elapsedMs ok=$ok")
                synchronized(lock) {
                    lastResult = ok
                    completed = true
                    inFlight = null
                    _isPreparing.value = false
                }
                ok
            }
            inFlight = started
            return started
        }
    }
}
