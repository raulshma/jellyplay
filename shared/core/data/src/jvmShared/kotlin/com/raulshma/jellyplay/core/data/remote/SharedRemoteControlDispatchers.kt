package com.raulshma.jellyplay.core.data.remote

import com.raulshma.jellyplay.core.data.playback.AudioQueueItem
import com.raulshma.jellyplay.core.data.playback.AudioRemoteControlSurface
import com.raulshma.jellyplay.core.data.playback.AudioRemoteVolumeSurface
import com.raulshma.jellyplay.core.data.playback.AudioRepeatMode
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.TrackType
import com.raulshma.jellyplay.core.model.remote.GeneralCommand
import com.raulshma.jellyplay.core.model.remote.NavigationTarget
import com.raulshma.jellyplay.core.model.remote.PlayRequest
import com.raulshma.jellyplay.core.model.remote.PlaybackDomain
import com.raulshma.jellyplay.core.model.remote.PlaystateCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * The ONE video remote-control executor, shared by both JVM shells beside
 * [RemoteControlReceiver] (the jvmShared extraction's dispatcher half): the
 * near-verbatim Android/desktop twins collapsed into this single fold over
 * narrow ports.
 *
 * Ports (the only platform divergence left):
 *  - [engineProvider] — the bound engine read ([ActivePlayerController.engine],
 *    the commonMain registry both shells bind their per-session engine into);
 *  - [remoteNavigationBridge] — the open/close-player effects;
 *  - [log] — the `(String) -> Unit` verbosity knob: Android passes its
 *    debug-guarded logger, desktop the plain core-data Log facade, so each
 *    platform keeps its former observable logging (the Android twin's
 *    `DataBuildFlags.debugBuild`-gated `Log.d` lines, the desktop twin's
 *    unconditional ones — both now plain string messages, tag owned by the
 *    platform lambda).
 *
 * Every engine touch is marshalled to [Dispatchers.Main.immediate] because
 * the receiver delivers on [Dispatchers.Default] and the strict engines
 * (ExoPlayer on Android, the desktop engines' main-thread guards) reject
 * off-main mutations. "Play" itself never touches the engine — it only
 * emits [NavigationTarget.OpenVideoPlayer].
 *
 * The platform classes (`AndroidVideoRemoteControlDispatcher`,
 * `DesktopVideoRemoteControlDispatcher`) are thin Koin-wiring delegates
 * over this executor; there is no second copy of this ladder.
 */
internal class SharedVideoRemoteControlDispatcher(
    private val engineProvider: () -> RemotePlayableEngine?,
    private val remoteNavigationBridge: RemoteNavigationBridge,
    private val log: (String) -> Unit,
) : VideoRemoteControlDispatcher {

    override val domain: PlaybackDomain = PlaybackDomain.VIDEO

    override suspend fun play(request: PlayRequest) {
        val firstId = request.itemIds.firstOrNull() ?: return
        remoteNavigationBridge.request(
            NavigationTarget.OpenVideoPlayer(
                itemId = firstId,
                mediaSourceId = request.mediaSourceId,
                startPositionTicks = request.startPositionTicks,
                audioStreamIndex = request.audioStreamIndex,
                subtitleStreamIndex = request.subtitleStreamIndex,
            )
        )
        log("Video play requested: itemId=$firstId pos=${request.startPositionTicks} sub=${request.subtitleStreamIndex} audio=${request.audioStreamIndex}")
    }

    override suspend fun handlePlaystate(command: PlaystateCommand) {
        withContext(Dispatchers.Main.immediate) {
            val engine = engineProvider() ?: run {
                log("No active video engine for playstate ${command::class.simpleName}")
                return@withContext
            }
            when (command) {
                PlaystateCommand.Stop -> {
                    // Jellyfin's "Stop" closes the player on the controlling
                    // device — pause + navigate away + halt the engine.
                    engine.stop()
                    remoteNavigationBridge.request(NavigationTarget.ClosePlayer)
                }
                PlaystateCommand.Pause -> engine.pause()
                PlaystateCommand.Unpause -> engine.play()
                PlaystateCommand.PlayPause -> if (engine.isPlaying.value) engine.pause() else engine.play()
                is PlaystateCommand.Seek -> engine.seekTo(command.positionTicks / 10_000L)
                PlaystateCommand.NextTrack,
                PlaystateCommand.PreviousTrack,
                PlaystateCommand.Rewind,
                PlaystateCommand.FastForward -> {
                    // No-op for single-item video playback.
                }
            }
        }
    }

    override suspend fun handleGeneral(command: GeneralCommand) {
        withContext(Dispatchers.Main.immediate) {
            val engine = engineProvider()
            when (command) {
                is GeneralCommand.SetVolume -> {
                    val pct = command.volume0to100.coerceIn(0, 100) / 100f
                    engine?.setVolume(pct)
                    if (command.mute == true) {
                        engine?.setMuted(true)
                    }
                    log("SetVolume pct=$pct mute=${command.mute}")
                }
                GeneralCommand.VolumeUp -> {
                    engine?.increaseVolume(0.05f)
                }
                GeneralCommand.VolumeDown -> {
                    engine?.decreaseVolume(0.05f)
                }
                GeneralCommand.Mute -> engine?.setMuted(true)
                GeneralCommand.Unmute -> engine?.setMuted(false)
                GeneralCommand.ToggleMute -> {
                    val e = engine ?: return@withContext
                    if (e.volume == 0f) e.setMuted(false) else e.setMuted(true)
                }
                is GeneralCommand.SetAudioStreamIndex -> {
                    engine?.selectTrack(type = TrackType.AUDIO, index = command.index)
                    log("SetAudioStreamIndex=${command.index}")
                }
                is GeneralCommand.SetSubtitleStreamIndex -> {
                    engine?.selectTrack(type = TrackType.SUBTITLE, index = command.index)
                    log("SetSubtitleStreamIndex=${command.index}")
                }
                is GeneralCommand.SetRepeatMode,
                is GeneralCommand.SetShuffleQueue,
                is GeneralCommand.SetPlaybackOrder -> {
                    // Queue controls are not applicable to single-item video playback.
                }
                is GeneralCommand.SetMaxStreamingBitrate -> {
                    engine?.setMaxVideoBitrate(command.bitrate)
                    log("SetMaxStreamingBitrate=${command.bitrate}")
                }
                GeneralCommand.ToggleFullscreen -> {
                    // TV is always fullscreen; the phone player is itself
                    // fullscreen; remote fullscreen toggling is not wired on
                    // desktop v1 (the window's F11/title-bar controls own
                    // placement there).
                }
                // Nav-ladder + DisplayContent + TakeScreenshot are UI-level
                // commands the receiver routes to the RemoteNavigationBridge /
                // the controller's screenshot flow BEFORE any dispatcher sees
                // them — these arms are the exhaustiveness backstop, not a
                // second execution path.
                GeneralCommand.Back,
                GeneralCommand.Select,
                GeneralCommand.MoveUp,
                GeneralCommand.MoveDown,
                GeneralCommand.MoveLeft,
                GeneralCommand.MoveRight,
                GeneralCommand.GoHome,
                GeneralCommand.GoToSettings,
                GeneralCommand.GoToSearch,
                GeneralCommand.ToggleContextMenu,
                is GeneralCommand.DisplayContent,
                GeneralCommand.TakeScreenshot -> Unit
                is GeneralCommand.DisplayMessage -> {
                    log("DisplayMessage: ${command.header} ${command.text}")
                }
                is GeneralCommand.Unknown -> {
                    log("Unhandled general command: ${command.name}")
                }
            }
        }
    }
}

/**
 * The ONE audio remote-control executor, shared by both JVM shells beside
 * [RemoteControlReceiver]: the former Android/desktop twins collapsed into
 * this single fold over narrow ports.
 *
 * Ports:
 *  - [surface] — the commonMain [AudioRemoteControlSurface] face both
 *    platform audio managers implement directly;
 *  - [volumeSurface] — the nullable [AudioRemoteVolumeSurface] sub-port:
 *    Android passes the real manager face, desktop passes `null`. A null
 *    volume port preserves the desktop twin's declared divergence exactly —
 *    the volume-family commands are logged no-ops ("no desktop audio volume
 *    surface"; desktop audio volume follows the system mixer) — while a
 *    real port drives the Android twin's verbs untouched;
 *  - [detailFeed] — the queue-build detail reads ([buildQueueItems], the one
 *    copy both twins previously carried verbatim);
 *  - [remoteNavigationBridge] — the open/close-player effects;
 *  - [log] — the `(String) -> Unit` verbosity knob (see the video executor).
 *
 * Declared drift resolutions (the twins had drifted once already):
 *  - **Unpause unified on `resume()`** — Android's semantics. Desktop's
 *    surface implements `resume()` as its former guarded toggle
 *    (`if (!isPlaying) togglePlayPause()`), so desktop behavior is
 *    byte-identical while the ladder reads one verb;
 *  - the general-command backstop arms (DisplayMessage / Unknown logging on
 *    the video side) follow the Android fold — unreachable via the
 *    receiver's own ladder, so the only delta is the desktop twin's former
 *    silent arms now reaching its plain logger.
 *
 * [handlePlaystate] / [handleGeneral] / "Play" marshal to
 * [Dispatchers.Main.immediate] (the receiver delivers on
 * [Dispatchers.Default]; both audio cores assert their main-thread guards).
 * The platform classes (`AndroidAudioRemoteControlDispatcher`,
 * `DesktopAudioRemoteControlDispatcher`) are thin Koin-wiring delegates.
 */
internal class SharedAudioRemoteControlDispatcher(
    private val surface: AudioRemoteControlSurface,
    private val volumeSurface: AudioRemoteVolumeSurface?,
    /** The detail-read family seam. */
    private val detailFeed: DetailFeed,
    private val remoteNavigationBridge: RemoteNavigationBridge,
    private val log: (String) -> Unit,
) : AudioRemoteControlDispatcher {

    override val domain: PlaybackDomain = PlaybackDomain.AUDIO

    override suspend fun play(request: PlayRequest) {
        withContext(Dispatchers.Main.immediate) {
            val firstId = request.itemIds.firstOrNull() ?: return@withContext
            // Build a queue for multi-item Play, then open the player.
            if (request.itemIds.size > 1) {
                val items = buildQueueItems(request.itemIds)
                if (items.isNotEmpty()) {
                    val startIndex = request.startIndex.coerceIn(0, items.lastIndex)
                    surface.playQueue(items, startIndex)
                }
            } else {
                surface.play(firstId)
            }
            remoteNavigationBridge.request(NavigationTarget.OpenAudioPlayer(firstId))
            log("Audio play requested: itemId=$firstId pos=${request.startPositionTicks} queueSize=${request.itemIds.size}")
        }
    }

    override suspend fun handlePlaystate(command: PlaystateCommand) {
        withContext(Dispatchers.Main.immediate) {
            when (command) {
                PlaystateCommand.Stop -> {
                    // Jellyfin's "Stop" closes the player on the controlling
                    // device — tear the audio core down (not just pause) so
                    // the now-playing state clears and the server gets the
                    // final stop report.
                    surface.stopAndRelease()
                    remoteNavigationBridge.request(NavigationTarget.ClosePlayer)
                }
                PlaystateCommand.Pause -> surface.pause()
                PlaystateCommand.Unpause -> surface.resume()
                PlaystateCommand.PlayPause -> surface.togglePlayPause()
                is PlaystateCommand.Seek -> surface.seekTo(command.positionTicks / 10_000L)
                PlaystateCommand.NextTrack -> surface.skipToNext()
                PlaystateCommand.PreviousTrack -> surface.skipToPrevious()
                PlaystateCommand.Rewind -> surface.seekTo(
                    (surface.currentPosition.value - 10_000L).coerceAtLeast(0L)
                )
                PlaystateCommand.FastForward -> surface.seekTo(
                    surface.currentPosition.value + 10_000L
                )
            }
        }
    }

    override suspend fun handleGeneral(command: GeneralCommand) {
        withContext(Dispatchers.Main.immediate) {
            when (command) {
                is GeneralCommand.SetVolume -> {
                    val volume = volumeSurface
                    if (volume == null) {
                        log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                    } else {
                        val pct = command.volume0to100.coerceIn(0, 100) / 100f
                        volume.setVolume(pct)
                        command.mute?.let { volume.setMuted(it) }
                        log("SetVolume pct=$pct mute=${command.mute}")
                    }
                }
                GeneralCommand.VolumeUp -> volumeSurface?.increaseVolume()
                    ?: log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                GeneralCommand.VolumeDown -> volumeSurface?.decreaseVolume()
                    ?: log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                GeneralCommand.Mute -> volumeSurface?.setMuted(true)
                    ?: log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                GeneralCommand.Unmute -> volumeSurface?.setMuted(false)
                    ?: log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                GeneralCommand.ToggleMute -> volumeSurface?.toggleMute()
                    ?: log("Audio volume command ${command::class.simpleName} — no desktop audio volume surface")
                is GeneralCommand.SetRepeatMode ->
                    surface.setRepeatMode(AudioRepeatMode.fromRemoteLabel(command.mode))
                is GeneralCommand.SetShuffleQueue -> surface.setShuffleMode(command.shuffle)
                is GeneralCommand.SetPlaybackOrder -> {
                    val shuffle = command.order.equals("Shuffle", ignoreCase = true) ||
                        command.order.equals("Random", ignoreCase = true)
                    surface.setShuffleMode(shuffle)
                }
                is GeneralCommand.SetAudioStreamIndex,
                is GeneralCommand.SetSubtitleStreamIndex -> {
                    // Audio tracks don't expose stream indices via this protocol.
                }
                is GeneralCommand.SetMaxStreamingBitrate,
                GeneralCommand.ToggleFullscreen,
                is GeneralCommand.DisplayMessage,
                is GeneralCommand.Unknown -> Unit
                // Nav-ladder + DisplayContent + TakeScreenshot never reach a
                // dispatcher (the receiver routes them UI-side before
                // dispatch) — exhaustiveness backstop only.
                GeneralCommand.Back,
                GeneralCommand.Select,
                GeneralCommand.MoveUp,
                GeneralCommand.MoveDown,
                GeneralCommand.MoveLeft,
                GeneralCommand.MoveRight,
                GeneralCommand.GoHome,
                GeneralCommand.GoToSettings,
                GeneralCommand.GoToSearch,
                GeneralCommand.ToggleContextMenu,
                is GeneralCommand.DisplayContent,
                GeneralCommand.TakeScreenshot -> Unit
            }
        }
    }

    private suspend fun buildQueueItems(itemIds: List<String>): List<AudioQueueItem> = coroutineScope {
        itemIds.map { id ->
            async {
                detailFeed.getMediaDetail(id, force = false).getOrNull()?.let { detail ->
                    AudioQueueItem(
                        id = id,
                        name = detail.item.name,
                        artist = detail.item.albumArtist ?: detail.item.artistItems.firstOrNull()?.name ?: "",
                        album = detail.item.album,
                        imageUrl = null,
                        mediaSourceId = detail.mediaSources.firstOrNull()?.id,
                        durationMs = detail.item.runTimeTicks?.div(10_000L) ?: 0L,
                        normalizationGain = detail.item.normalizationGain,
                    )
                }
            }
        }.awaitAll().filterNotNull()
    }
}
