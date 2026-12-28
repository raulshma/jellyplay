package com.raulshma.jellyplay.startup

import com.raulshma.jellyplay.core.model.PlayerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Same 2 s cold-start deferral window as [AppStartupPrewarms]'s background groups. */
internal const val VLC_FONT_WARMUP_DEFERRAL_MS = 2_000L

/**
 * Observes the user's preferred video engine and kicks off LibVLC's one-time
 * fontconfig cache build in the background only when LibVLC is selected.
 *
 * - Default ExoPlayer / MPV users pay zero cost: [warm] is never invoked, so
 *   `AndroidPlayerEngineFactory` is not even resolved and `libvlc.so` is never
 *   loaded.
 * - Returning LibVLC users warm after the cold-start first-frame window
 *   ([deferralMs]).
 * - Users who switch to LibVLC later in the session warm immediately while
 *   still navigating out of Settings.
 */
internal fun observeVlcFontWarmup(
    preferredPlayer: Flow<PlayerType>,
    scope: CoroutineScope,
    warm: () -> Unit,
    nowMs: () -> Long,
    deferralMs: Long = VLC_FONT_WARMUP_DEFERRAL_MS,
): Job {
    val startMs = nowMs()
    return scope.launch {
        preferredPlayer
            .distinctUntilChanged()
            .collectLatest { player ->
                if (player != PlayerType.LIBVLC) return@collectLatest
                val remaining = deferralMs - (nowMs() - startMs)
                if (remaining > 0L) {
                    delay(remaining)
                }
                warm()
            }
    }
}
