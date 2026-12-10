package com.raulshma.jellyplay.core.data.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AudioCrossfader(
    private val scope: CoroutineScope,
    private val context: Context,
    private val effectsProcessor: AudioEffectsProcessor,
    /** The detail-read family seam. */
    private val detailFeed: DetailFeed,
    /** Artwork URL for the incoming crossfade row (the ImageUrlProvider seam). */
    private val imageUrlProvider: ImageUrlProvider,
    private val playbackSourceResolver: PlaybackSourceResolver,
    private val repeatModeProvider: () -> AudioRepeatMode,
    private val crossfadeDurationMsProvider: () -> Long,
    private val isCrossfadingProvider: () -> Boolean,
    private val isCrossfadingSetter: (Boolean) -> Unit,
    /**
     * The cancel edge's volume restore: [cancel] always lands the live primary
     * back at full volume (`1f` — the mid-fade ramp is unwound), so this fires
     * right after that write. The handoff wires the manager's mute reconcile
     * here — the explicit mute state ends exactly as the former `volume > 0f`
     * inference verdict would. Default no-op (the test harness constructs the
     * crossfader without the manager).
     */
    private val onPrimaryVolumeRestored: () -> Unit = {},
    private val exoPlayerProvider: () -> ExoPlayer?,
    private val queueSizeProvider: () -> Int,
    private val onGetNextItem: (Int) -> AudioQueueItem?,
    private val speedProvider: () -> Float,
    private val audioBufferProvider: () -> Pair<Int, Int>,
    private val onCrossfadeTransition: suspend (secondary: ExoPlayer, nextIndex: Int, nextItem: AudioQueueItem) -> Unit,
    private val detachPrimaryListener: (ExoPlayer) -> Unit,
    private val onCrossfadeError: (PlaybackException) -> Unit,
    private val onCrossfadeFailed: (nextIndex: Int) -> Unit,
    private val dataSourceFactoryProvider: () -> androidx.media3.datasource.DataSource.Factory,
    private val crossfadePlayerFactory: (() -> ExoPlayer)? = null,
) {
    private var crossfadePlayer: ExoPlayer? = null
    private var crossfadeJob: Job? = null

    fun cancel() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        isCrossfadingSetter(false)
        crossfadePlayer?.let { player ->
            player.stop()
            player.release()
        }
        crossfadePlayer = null
        exoPlayerProvider()?.volume = 1.0f
        // The restore write above is an engine-volume edge (the live primary
        // is audible again regardless of the pre-fade level) — let the owner
        // reconcile the state that used to be inferred from it.
        onPrimaryVolumeRestored()
    }

    fun maybeStart() {
        val crossfadeMs = crossfadeDurationMsProvider()
        if (crossfadeMs <= 0L || repeatModeProvider() == AudioRepeatMode.ONE) return

        val player = exoPlayerProvider() ?: return
        val duration = player.duration
        val position = player.currentPosition
        val timeRemaining = duration - position

        if (timeRemaining <= crossfadeMs && timeRemaining > 0) {
            val nextIndex = player.currentMediaItemIndex + 1
            if (nextIndex >= queueSizeProvider() && repeatModeProvider() == AudioRepeatMode.OFF) return
            prepareAndCrossfade(nextIndex, crossfadeMs)
        }
    }

    fun setPlaybackSpeed(value: Float) {
        crossfadePlayer?.setPlaybackSpeed(value)
    }

    /**
     * Pauses the in-flight secondary player; a no-op outside a crossfade.
     * Focus-suspension parity for the migration slice: with built-in focus
     * handling off BOTH players, an OS loss mid-fade reaches the
     * [PlaybackFocus] module, whose suspended-holder command lands on
     * [AudioPlaybackManager.pause] — the primary only. Without this the
     * secondary (still unpromoted, not yet reachable as `exoPlayer`) would
     * keep playing out the fade and past the transition unfocused, where its
     * own focus handling used to pause it with the primary.
     */
    fun pause() {
        crossfadePlayer?.takeIf { it.isPlaying }?.pause()
    }

    fun setVolume(pct: Float) {
        crossfadePlayer?.volume = pct
    }

    private fun createCrossfadePlayer(): ExoPlayer =
        crossfadePlayerFactory?.invoke() ?: defaultCrossfadePlayer()

    /** The production crossfade player: the same renderer stack as the primary player. */
    private fun defaultCrossfadePlayer(): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            init {
                setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                setEnableDecoderFallback(true)
            }

            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): androidx.media3.exoplayer.audio.AudioSink {
                return DefaultAudioSink.Builder(context)
                    // ONE in-sink chain order (core:data `inSinkAudioChain`),
                    // over the crossfade twin instances: channel mix first —
                    // it may change the channel count, so every downstream
                    // processor must see the remixed layout. No balance
                    // processor: the crossfade secondary mirrors the video
                    // shape here (the primary music sink is the only balance
                    // rider; see the factory's divergence note).
                    .setAudioProcessors(
                        inSinkAudioChain(
                            channelMixProcessor = effectsProcessor.crossfadeChannelMixProcessor,
                            dynamicsProcessor = effectsProcessor.crossfadeDynamicsProcessor,
                            replayGainProcessor = effectsProcessor.crossfadeReplayGainProcessor,
                            highPassProcessor = effectsProcessor.crossfadeHighPassProcessor,
                        ),
                    )
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }

        val (minBufferMs, maxBufferMs) = audioBufferProvider()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                minBufferMs,
                maxBufferMs,
                1_000,
                3_000
            )
            .setTargetBufferBytes(-1)
            .build()

        val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context)
            .setDataSourceFactory(dataSourceFactoryProvider())

        return ExoPlayer.Builder(context)
            .setRenderersFactory(renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            // ADR-0004 music OS-leg migration: no built-in focus handling here
            // either. The secondary is a second ExoPlayer for the SAME music
            // surface; if it requested focus it would steal the module's OS
            // seat and focus-loss-pause the primary mid-fade (the GAIN request
            // below at play() time). Focus belongs to PlaybackFocus alone; the
            // seat persists across the primary→secondary promotion because the
            // arbiter owns the AudioFocusRequest, not the players.
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build().also { player ->
                // Route crossfade-player decode errors to the same handler as
                // the primary player so a failed transition is visible instead
                // of silently abandoning the crossfade.
                player.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        onCrossfadeError(error)
                    }
                })
            }
    }

    private fun prepareAndCrossfade(targetIndex: Int, crossfadeMs: Long) {
        if (isCrossfadingProvider()) return

        val actualIndex = if (targetIndex >= queueSizeProvider()) {
            if (repeatModeProvider() != AudioRepeatMode.OFF) 0 else return
        } else {
            targetIndex
        }

        val nextItem = onGetNextItem(actualIndex) ?: return
        isCrossfadingSetter(true)

        crossfadeJob = scope.launch {
            val detail = detailFeed.getMediaDetail(nextItem.id, force = false)
            detail.onSuccess { d ->
                val source = d.mediaSources.firstOrNull()
                // The download-vs-stream fork lives once in PlaybackSourceResolver:
                // a completed download resolves to a local file URI, else the
                // server stream URL. Falls back to streaming when no usable
                // local file exists (disk-staleness-safe).
                val resolved = playbackSourceResolver.resolvePlaybackSource(
                    itemId = nextItem.id,
                    mediaSourceId = source?.id,
                    startPositionTicks = 0L,
                )
                val url = when (resolved) {
                    is com.raulshma.jellyplay.core.data.playback.ResolvedPlaybackSource.Local -> resolved.uri
                    is com.raulshma.jellyplay.core.data.playback.ResolvedPlaybackSource.Stream -> resolved.url
                    null -> return@onSuccess
                }

                val cfPlayer = createCrossfadePlayer()
                crossfadePlayer = cfPlayer

                val artUri = Uri.parse(imageUrlProvider.getImageUrl(nextItem.id, maxWidth = 600))
                val mediaItem = MediaItem.Builder()
                    .setMediaId(nextItem.id)
                    .setUri(url)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(d.item.name)
                            .setArtist(d.item.albumArtist ?: d.item.artistItems.firstOrNull()?.name ?: "")
                            .setAlbumTitle(d.item.album ?: "")
                            .setArtworkUri(artUri)
                            .build()
                    )
                    .build()

                cfPlayer.setMediaItem(mediaItem)
                cfPlayer.prepare()

                val speed = speedProvider()
                cfPlayer.setPlaybackSpeed(speed)

                cfPlayer.playWhenReady = true
                cfPlayer.play()

                performVolumeCrossfade(crossfadeMs, actualIndex, nextItem)
            }.onFailure {
                // A transient failure (e.g. network error fetching the next
                // item's detail) must release the crossfade flag so that the
                // next attempt is not permanently blocked.
                isCrossfadingSetter(false)
                // Notify the manager so it can reconcile `_currentIndex` /
                // `currentItemId`. Without this, the primary player will reach
                // STATE_ENDED and, under REPEAT_MODE_OFF, neither ExoPlayer's
                // auto-advance nor `onMediaItemTransition` fires — leaving the
                // UI's current-track highlight stuck on the ended item.
                onCrossfadeFailed(actualIndex)
            }
        }
    }

    private suspend fun performVolumeCrossfade(
        crossfadeMs: Long,
        nextIndex: Int,
        nextItem: AudioQueueItem,
    ) {
        val primary = exoPlayerProvider() ?: return
        val secondary = crossfadePlayer ?: return

        val targetVolume = if (effectsProcessor.nightModeEnabled.value) effectsProcessor.nightModeVolumeForStrength else 1.0f

        val steps = 30
        val stepDelay = crossfadeMs / steps

        for (i in 1..steps) {
            if (!scope.isActive || !isCrossfadingProvider()) {
                // Crossfade was cancelled (cancel already restored
                // the primary player's volume and released the secondary) or
                // the scope is no longer active. Do NOT touch `secondary`
                // here — it may already be released by cancel().
                return
            }

            val progress = i.toFloat() / steps
            primary.volume = targetVolume * (1.0f - progress)
            secondary.volume = targetVolume * progress

            delay(stepDelay)
        }

        primary.volume = 0.0f
        secondary.volume = 1.0f

        // Detach the AudioManager's shared playerListener BEFORE stop/release.
        // ExoPlayer.release() internally clears listeners so it's not a hard
        // leak — but between primary.release() and the subsequent
        // secondary.addListener(playerListener) in onCrossfadeTransition, any
        // queued callback draining on the application looper could otherwise
        // let playerListener observe events from a dead primary and mutate
        // _currentPosition/state from a stale source.
        detachPrimaryListener(primary)
        primary.stop()
        primary.release()

        crossfadePlayer = null

        onCrossfadeTransition(secondary, nextIndex, nextItem)
    }
}
