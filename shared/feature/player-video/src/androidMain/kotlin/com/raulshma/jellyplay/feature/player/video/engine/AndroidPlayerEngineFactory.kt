package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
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
    // Application-lifetime scope so an in-flight LibVLC font cache scan
    // survives if the caller cancels the Play attempt that triggered it.
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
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

    // Cold fontconfig scans can exceed 30 s on devices with large system CJK
    // font collections. A single-flight app-scoped preparer lets startup and
    // settings selection warm the cache ahead of playback without risking a
    // double scan or losing progress if a Play attempt is cancelled.
    private val vlcFontCachePreparer = VlcFontCachePreparer(
        scope = applicationScope,
        dispatcher = Dispatchers.IO,
        buildCache = {
            val vlc = LibVLC(context.applicationContext)
            try {
                vlc.buildFontCache().also {
                    if (!it) Log.w("PlayerEngineFactory", "VLC font cache preparation failed")
                }
            } finally {
                vlc.release()
            }
        },
        nowMs = SystemClock::elapsedRealtime,
        onLog = { message -> Log.i("PlayerEngineFactory", message) },
    )

    override val isPreparingResources: StateFlow<Boolean>
        get() = vlcFontCachePreparer.isPreparing

    /** Starts LibVLC's one-time font cache scan in the background if needed. */
    fun warmVlcFonts() {
        vlcFontCachePreparer.warm()
    }

    override suspend fun create(playerType: PlayerType): MediaEngine {
        return when (playerType) {
            PlayerType.EXO_PLAYER -> ExoPlayerEngine(context, streamingOkHttpClient, getSharedBandwidthMeter(), fontProvider, videoStreamCache)
            PlayerType.MPV -> MpvPlayerEngine(context, fontProvider)
            PlayerType.LIBVLC -> {
                vlcFontCachePreparer.awaitReady()
                LibVlcPlayerEngine(context, fontProvider)
            }
            // External playback is launched in a third-party app; progress is
            // reported out-of-band. A NoOpEngine expresses that intent far more
            // clearly than aliasing to a fully wired ExoPlayerEngine.
            PlayerType.EXTERNAL -> NoOpEngine()
        }
    }
}
