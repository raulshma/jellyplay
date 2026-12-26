package com.raulshma.jellyplay.core.data.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import io.mockk.every
import java.time.Duration
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.data.repository.DownloadRepository
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.MusicCatalogue
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.streaming.AdaptiveBitrateSelector
import com.raulshma.jellyplay.core.model.StreamingQuality
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/**
 * Pins [JellyPlayPlaybackService]'s media-session lifecycle invariants:
 *
 * - `onGetSession` hands out the active session only as a
 *   [MediaLibraryService.MediaLibrarySession] (the cast that must survive the
 *   crossfade rebuild — the same invariant pinned at the manager level by
 *   AudioPlaybackManagerCrossfadeTest).
 * - `onSessionChanged(null, _)` (session cleared) stops the service.
 * - `onTaskRemoved` with no active session stops the service; with a session
 *   whose player is paused it also stops-and-releases the audio manager (a
 *   swiped-away paused app must not leak the player), while a playing session
 *   keeps the service alive.
 *
 * Runs against the exact production construction path: a real
 * [PlaybackSessionManager] + [AudioLibraryBrowser.buildMediaSession] around a
 * mockk player (testFixture [stubMediaSessionPlayer]), with the
 * [AudioServiceSurface] and [CastManager] mocked in a test-local Koin
 * container.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JellyPlayPlaybackServiceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audioServiceSurface: AudioServiceSurface = mockk(relaxed = true)
    private lateinit var manager: PlaybackSessionManager
    private lateinit var browser: AudioLibraryBrowser

    @Before
    fun setUp() {
        manager = PlaybackSessionManager(context)
        startKoin {
            modules(module {
                single<PlaybackSessionManager> { manager }
                single<AudioServiceSurface> { audioServiceSurface }
            })
        }
        browser = AudioLibraryBrowser(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            libraryFeed = mockk<LibraryFeed>(relaxed = true),
            detailFeed = mockk<DetailFeed>(relaxed = true),
            musicCatalogue = mockk<MusicCatalogue>(relaxed = true),
            libraryApiClient = mockk<LibraryApiClient>(relaxed = true),
            playlistRepository = mockk<PlaylistRepository>(relaxed = true),
            downloadRepository = mockk<DownloadRepository>(relaxed = true),
            imageUrlProvider = mockk(relaxed = true),
            audioTrackResolutionCore = AudioTrackResolutionCore(
                detailFeed = mockk<DetailFeed>(relaxed = true),
                playbackRepository = mockk<PlaybackRepository>(relaxed = true),
                playbackSourceResolver = mockk<PlaybackSourceResolver>(relaxed = true),
                adaptiveBitrateSelector = mockk<AdaptiveBitrateSelector>(relaxed = true),
                streamingQualityProvider = { StreamingQuality.AUTO },
            ),
            audioQueueFacadeProvider = { mockk<AudioQueueFacade>(relaxed = true) },
        )
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    private fun buildService(): JellyPlayPlaybackService =
        Robolectric.buildService(JellyPlayPlaybackService::class.java).get()

    private fun activeSession(isPlaying: Boolean): MediaLibraryServiceMediaLibrarySession {
        val service = buildService()
        val session = browser.buildMediaSession(
            context = service,
            player = stubMediaSessionPlayer(isPlaying),
            sessionId = "svc_${System.nanoTime()}",
        )
        manager.setActiveSession(session)
        return MediaLibraryServiceMediaLibrarySession(service, session)
    }

    /** Pairs the host service with the session built against it. */
    private class MediaLibraryServiceMediaLibrarySession(
        val service: JellyPlayPlaybackService,
        val session: MediaSession,
    )

    @Test
    fun `ended audio queue stops after grace while pause and a resumed queue survive`() {
        val active = activeSession(isPlaying = false)
        val player = active.session.player
        val service = active.service
        val main = shadowOf(Looper.getMainLooper())
        every { player.playbackState } returns Player.STATE_READY
        service.onSessionChanged(active.session, null)
        main.idleFor(Duration.ofMinutes(2))
        assertFalse(shadowOf(service).isStoppedBySelf)
        every { player.playbackState } returns Player.STATE_ENDED
        service.onSessionChanged(active.session, active.session)
        main.idleFor(Duration.ofSeconds(2))
        every { player.playbackState } returns Player.STATE_BUFFERING
        main.idleFor(Duration.ofSeconds(4))
        assertFalse(shadowOf(service).isStoppedBySelf)
        every { player.playbackState } returns Player.STATE_ENDED
        service.onSessionChanged(active.session, active.session)
        main.idleFor(Duration.ofSeconds(6))
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun `onGetSession hands out the active session as a MediaLibrarySession`() {
        val active = activeSession(isPlaying = true)
        val service = active.service

        val handed = service.onGetSession(mockk<ControllerInfo>(relaxed = true))

        assertSame(active.session, handed)
        assertTrue(handed is androidx.media3.session.MediaLibraryService.MediaLibrarySession)
    }

    /**
     * The Android Auto cold-connect pin: the head unit binds the service and
     * asks for a session before any phone-side play has built one, so
     * [JellyPlayPlaybackService.onGetSession] must force the manager's
     * lazy player+session construction — otherwise it answers null and the
     * app appears unavailable on the car screen.
     */
    @Test
    fun `onGetSession ensures the audio session exists before answering`() {
        val service = buildService()

        service.onGetSession(mockk<ControllerInfo>(relaxed = true))

        verify(exactly = 1) { audioServiceSurface.ensureAudioSession() }
    }

    /**
     * The dead-buttons regression pin: a controller connecting while a
     * session is already active (the VIDEO player's own startup hits this —
     * its session activates the slot, which starts the service, whose first
     * connection re-enters onGetSession) must NOT force the audio session
     * into existence. The unconditional ensure built an idle audio session
     * mid-video-load, whose setActiveSession then evicted the not-yet-playing
     * video session (the manager guard protects only a playing holder) — and
     * media buttons routed to the empty audio session for the whole video.
     */
    @Test
    fun `onGetSession with an active session never ensures the audio session`() {
        val active = activeSession(isPlaying = true)

        val handed = active.service.onGetSession(mockk<ControllerInfo>(relaxed = true))

        assertSame(active.session, handed)
        verify(exactly = 0) { audioServiceSurface.ensureAudioSession() }
    }

    @Test
    fun `clearing the session stops the service`() {
        val active = activeSession(isPlaying = true)

        active.service.onSessionChanged(null, active.session)

        assertTrue(shadowOf(active.service).isStoppedBySelf())
    }

    @Test
    fun `task removed without a session stops the service without touching the audio manager`() {
        val service = buildService()

        service.onTaskRemoved(null)

        assertTrue(shadowOf(service).isStoppedBySelf())
        verify(exactly = 0) { audioServiceSurface.stopAndRelease() }
    }

    @Test
    fun `task removed with a paused session releases the audio manager and stops`() {
        val active = activeSession(isPlaying = false)

        active.service.onTaskRemoved(null)

        verify(exactly = 1) { audioServiceSurface.stopAndRelease() }
        assertTrue(shadowOf(active.service).isStoppedBySelf())
    }

    @Test
    fun `task removed while playing keeps the service and audio alive`() {
        val active = activeSession(isPlaying = true)

        active.service.onTaskRemoved(null)

        verify(exactly = 0) { audioServiceSurface.stopAndRelease() }
        assertFalse(shadowOf(active.service).isStoppedBySelf())
    }
}
