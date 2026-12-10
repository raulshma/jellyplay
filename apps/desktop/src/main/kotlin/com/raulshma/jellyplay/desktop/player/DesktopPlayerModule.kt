package com.raulshma.jellyplay.desktop.player

import com.raulshma.jellyplay.core.data.playback.AudioEffectsManager
import com.raulshma.jellyplay.core.data.playback.AudioEffectsSession
import com.raulshma.jellyplay.core.data.playback.AudioPlayerEngine
import com.raulshma.jellyplay.core.data.playback.AudioQueueFacade
import com.raulshma.jellyplay.core.data.playback.AudioQueueManager
import com.raulshma.jellyplay.core.data.playback.AudioTrackResolutionCore
import com.raulshma.jellyplay.core.data.playback.AudioTrackResolutionPrecedence
import com.raulshma.jellyplay.core.data.playback.toResolvedAudioTrack
import com.raulshma.jellyplay.core.data.playback.AudioTrackResolver
import com.raulshma.jellyplay.core.data.playback.DefaultAudioQueueFacade
import com.raulshma.jellyplay.core.data.playback.DesktopAudioQueueManager
import com.raulshma.jellyplay.core.data.playback.focus.DefaultPlaybackFocus
import com.raulshma.jellyplay.core.data.playback.focus.FocusArbiter
import com.raulshma.jellyplay.core.data.playback.focus.PlaybackFocus
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerStore
import java.io.File
import com.raulshma.jellyplay.desktop.DesktopPaths
import com.raulshma.jellyplay.desktop.player.audio.DesktopAudioDeviceEnumerator
import com.raulshma.jellyplay.feature.player.audio.AudioPlayerCast
import com.raulshma.jellyplay.feature.player.video.engine.PlayerEngineFactory
import com.raulshma.jellyplay.feature.settings.AudioDeviceEnumerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Desktop player wiring.
 *
 * - Video: [PlayerEngineFactory] is bound here (the shared
 *   desktopPlayerVideoModule deliberately does not bind it — the factory
 *   carries the app-layer session-harness recorder and the store/path
 *   providers) to a factory that creates one mpv engine PER SESSION
 *   carrying the composing SwingPanel surface's HWND.
 * - [DesktopAudioQueueManager] is the real desktop audio core: the Android
 *   media3 AudioPlaybackManager semantics mirrored over a DEDICATED
 *   audio-only MpvDesktopEngine (`vo=null`), exposed as BOTH the
 *   [AudioQueueManager] contract and the shared [AudioPlayerEngine]
 *   contract — the same one-single-two-contracts shape as Android's
 *   manager. The class itself lives in core:data jvmMain now (the audio
 *   queue chassis relocation; its queue-state chassis folds into
 *   core:data commonMain's `AudioQueueStateCore` over an `EngineDispatch`
 *   port) — this module stays its Koin home because it binds the
 *   desktop-only collaborators (the mpv engine factory, the effects
 *   session).
 *   The audio engine lives entirely inside the queue manager (its
 *   `engineFactory` lambda); there is deliberately NO shared
 *   `single<MediaEngine>` on desktop — a process-wide windowless mpv context
 *   would only be dead weight next to the per-session video engine and the
 *   audio manager's own engine.
 * - [AudioQueueFacade] is the shared [DefaultAudioQueueFacade] over the
 *   desktop queue manager — every play/enqueue/instant-mix button in the
 *   music section is real.
 * - [PlaybackFocus] is the REAL commonMain
 *   [DefaultPlaybackFocus] over the in-process [DesktopFocusArbiter]
 *   and the [DesktopAudioQueueManagerSurface] music adapter — cross-player
 *   exclusivity (music vs book read-aloud) is arbitrated in-process on
 *   desktop.
 * - [AudioEffectsManager] is the desktop [DesktopAudioEffectsManager] (full
 *   state machine + mpv `af` DSP via the queue manager's engine); the
 *   concrete instance is wired into the queue manager so effect mutations
 *   reach the engine live. [AudioPlayerCast] is the never-connected desktop
 *   cast seam.
 * - Per-item stream resolution rides the shared resolution core
 *   (`AudioTrackResolutionCore.toResolvedAudioTrack`, core:data) — the same
 *   `PlaybackRepository.getStreamUrl` overload + adaptive bitrate tier the
 *   Android audio browser uses, with auth in the `ApiKey` URL parameter
 *   (no request headers, matching Android's header-less media3 stack).
 *
 * Engine construction stays lazy (video factory defers until the session asks;
 * the audio manager creates its engine on first `play()`): on a machine
 * without libmpv the app still boots and failures surface through
 * MediaEngine.errorFlow / playbackError respectively — matching how
 * missing-codec engines degrade on Android. The manager's app-lifetime
 * `start()` (queue restore + persistence observation, like Android's
 * `manager.start()`) is invoked from Main.kt after startKoin.
 */
val desktopPlayerModule: Module = module {
    //  session harness: app-lifetime recorder of everything the video
    // factory creates (engine + surface branch + state/position activity).
    // Observation only — see EngineActivityRecorder.
    single { EngineActivityRecorder() }
    // The factory reads the HDR passthrough setting per engine creation
    // (`vo`/`wid` are ctor-time — a mid-session toggle applies on next
    // playback) and the extracted shader-pack dir is resolved per creation
    // so a first-run startup extraction is picked up on the next session.
    single<PlayerEngineFactory> {
        val engineStore = get<PlayerEngineStore>()
        val videoPlayerStore = get<VideoPlayerStore>()
        val paths = get<DesktopPaths>()
        DesktopMpvPlayerEngineFactory(
            recorder = get(),
            hdrPassthroughProvider = { engineStore.playerEngine.first().mpvConfig.hdrPassthrough },
            shaderDirProvider = { paths.shadersDirNio.toFile().takeIf { it.isDirectory }?.absolutePath },
            // The raw input.conf text (`input-conf` is an INIT-time option, so
            // like vo/wid it applies on next playback) read off the video-player
            // slice, synced by the factory into the app data dir's mpv folder.
            inputConfProvider = { videoPlayerStore.videoPlayer.first().mpvInputConf.ifBlank { null } },
            inputConfDirProvider = { File(paths.dataDir.toFile(), "mpv") },
        )
    }

    // The versioned Anime4K extraction (classpath → shadersDir). Runs
    // off the critical path from launchDesktopStartup; until it lands the
    // factory's shaderDirProvider resolves null and no `glsl-shaders` pair is
    // written (playback works, packs arrive on the next session).
    single {
        Anime4KShaderInstaller(targetDir = get<DesktopPaths>().shadersDirNio.toFile())
    }

    // The settings screen's mpv audio-device picker: enumerated from a
    // throwaway idle mpv context on demand (the ViewModel caches). Android
    // binds nothing — the row is SettingsCapabilities-hidden there, so the
    // PlaybackSettingsViewModel's getOrNull() resolves null.
    single<AudioDeviceEnumerator> { DesktopAudioDeviceEnumerator() }

    single<AudioTrackResolver> {
        val playbackStore = get<PlaybackStore>()
        val core = AudioTrackResolutionCore(
            detailFeed = get(),
            playbackRepository = get(),
            playbackSourceResolver = get(),
            adaptiveBitrateSelector = get(),
            streamingQualityProvider = { playbackStore.playback.first().streamingQuality },
        )
        // LOCAL_WINS — the former DesktopAudioSourceResolver's concurrent
        // detail+local ladder, now the shared core + its desktop mapping.
        AudioTrackResolver { itemId, startPositionMs ->
            core.resolve(
                itemId = itemId,
                startPositionMs = startPositionMs,
                precedence = AudioTrackResolutionPrecedence.LOCAL_WINS,
            )?.toResolvedAudioTrack()
        }
    }

    // ── Cross-player exclusivity (PlaybackFocus) ───────────────────────────
    // The desktop counterpart of androidCoreDataModule's focus block: the
    // REAL commonMain module over the in-process arbiter (vacuous grants —
    // there is no OS seat on desktop) and the music surface adapter. With
    // this binding, PlayerBookKoinModule's `getOrNull() ?: NoopPlaybackFocus`
    // fallback resolves a REAL module on desktop — claim-state publication
    // goes live. The surface defers the manager via the
    // same kotlin-Lazy cycle breaker the Android graph uses: the manager
    // ctor-injects the PlaybackFocus single, the surface touches the manager
    // only on the first pause command — long after construction.
    single<FocusArbiter> { DesktopFocusArbiter() }
    single<PlaybackFocus> {
        DefaultPlaybackFocus(
            arbiter = get(),
            surfaces = listOf(DesktopAudioQueueManagerSurface(manager = lazy { get<DesktopAudioQueueManager>() })),
        )
    }

    single {
        DesktopAudioQueueManager(
            trackResolver = get(),
            playbackRepository = get(),
            imageUrlProvider = get(),
            queuePersistenceHelper = get(),
            lyricsManager = get(),
            sleepCountdown = get(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            effectsManager = get(),
            playbackFocus = get(),
            engineFactory = { MpvDesktopEngine(extraOptions = mapOf("vo" to "null")) },
            nowPlayingReporter = get(),
        )
    }
    single<AudioQueueManager> { get<DesktopAudioQueueManager>() }
    single<AudioPlayerEngine> { get<DesktopAudioQueueManager>() }
    single { DesktopAudioEffectsManager() }
    single<AudioEffectsManager> { get<DesktopAudioEffectsManager>() }
    single<AudioEffectsSession> { get<DesktopAudioEffectsManager>() }
    single<AudioPlayerCast> { DesktopAudioPlayerCast() }

    single<AudioQueueFacade> {
        DefaultAudioQueueFacade(
            queueManager = get(),
            // The facade's catalogue reads moved to the LibraryApiClient
            // family (shared/core/data's mix fetch is the getInstantMix read).
            libraryApiClient = get(),
            imageUrlProvider = get(),
            radioScope = get(DatastoreQualifiers.applicationScope),
        )
    }
}
