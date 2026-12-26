package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.util.Log
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.videolan.libvlc.LibVLC

/**
 * Maps a [PlayerType] to a concrete [MediaEngine].
 *
 * (renamed from `PlayerEngineFactory` — the commonMain
 * [PlayerEngineFactory] seam interface took the old name; this class is its
 * Android actual.)
 *
 * Process-wide single (Koin-owned since the KMP move; was a
 * Hilt @Singleton): owns the shared [DefaultBandwidthMeter] so adaptive
 * bitrate learning carries across streams. Previously a plain `object` (kept
 * that way deliberately so the shared meter stayed testable); the
 * [resetBandwidthMeter] escape hatch is retained for test
 * isolation and an optional user-triggered "reset playback diagnostics" action.
 */
class AndroidPlayerEngineFactory(
    private val context: Context,
    // The Koin twin of the legacy @Named("streaming") Hilt qualifier
    // (NetworkQualifiers.streamingHttpClient at the factory site).
    private val streamingOkHttpClient: OkHttpClient,
    private val fontProvider: AndroidFontProvider,
    // Nullable + defaulted so direct constructions (tests) compile unchanged;
    // the Koin factory injects the real singleton (it passes every constructor
    // parameter, so the default only applies to Kotlin callers that omit it).
    private val videoStreamCache: VideoStreamCache? = null,
) : PlayerEngineFactory {

    @Volatile
    private var sharedBandwidthMeter: DefaultBandwidthMeter? = null

    /**
     * The process-wide [DefaultBandwidthMeter], lazily created from the
     * injected application [Context].
     */
    fun getSharedBandwidthMeter(): DefaultBandwidthMeter {
        return sharedBandwidthMeter ?: synchronized(this) {
            sharedBandwidthMeter ?: DefaultBandwidthMeter.Builder(context).build().also {
                sharedBandwidthMeter = it
            }
        }
    }

    /**
     * Drops the process-wide [DefaultBandwidthMeter] so the next
     * [getSharedBandwidthMeter] call builds a fresh one.
     *
     * The meter is intentionally shared across streams: ABR adaptation learns
     * network conditions from every observation, so cross-stream retention is
     * a feature, not a leak. However, a single pathological stream's
     * observations would otherwise pollute every subsequent item. Resetting
     * between unrelated test cases (or on a user-triggered "reset playback
     * diagnostics" action) restores a clean baseline without re-instantiating
     * the factory itself.
     */
    fun resetBandwidthMeter() {
        synchronized(this) {
            sharedBandwidthMeter = null
        }
    }

    private val fontCacheMutex = Mutex()
    private var fontCacheReady = false

    // Cold fontconfig scans can exceed the entire playback startup deadline.
    // Prepare on first VLC selection, before the timed media load begins.
    private suspend fun prepareVlcFonts() = fontCacheMutex.withLock {
        if (fontCacheReady) return@withLock
        fontCacheReady = withContext(Dispatchers.IO) {
            val vlc = LibVLC(context.applicationContext)
            try {
                vlc.buildFontCache().also {
                    if (!it) Log.w("PlayerEngineFactory", "VLC font cache preparation failed")
                }
            } catch (e: RuntimeException) {
                Log.w("PlayerEngineFactory", "VLC font cache unavailable", e)
                false
            } finally {
                vlc.release()
            }
        }
    }

    override suspend fun create(playerType: PlayerType): MediaEngine {
        return when (playerType) {
            PlayerType.EXO_PLAYER -> ExoPlayerEngine(context, streamingOkHttpClient, getSharedBandwidthMeter(), fontProvider, videoStreamCache)
            PlayerType.MPV -> MpvPlayerEngine(context, fontProvider)
            PlayerType.LIBVLC -> {
                prepareVlcFonts()
                LibVlcPlayerEngine(context, fontProvider)
            }
            // External playback is launched in a third-party app; progress is
            // reported out-of-band. A NoOpEngine expresses that intent far more
            // clearly than aliasing to a fully wired ExoPlayerEngine.
            PlayerType.EXTERNAL -> NoOpEngine()
        }
    }
}
