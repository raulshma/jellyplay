package com.raulshma.jellyplay.core.data.playback

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.raulshma.jellyplay.core.data.di.koin
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers

@UnstableApi
class JellyPlayPlaybackService : MediaLibraryService(), PlaybackSessionManager.Listener {

    // Hilt left this module — the two media3 singletons resolve from
    // the Koin container (androidCoreDataModule), which the app composition
    // root starts before super.onCreate(). Lazy keeps construction off the
    // service's critical path until a lifecycle callback actually needs them.
    // The audio side is the [AudioServiceSurface] face (the Audio shell seam's
    // role-split): the service reads only ensure/stop — the Koin alias binds
    // the same manager single.
    private val sessionManager: PlaybackSessionManager by lazy { koin().get() }
    private val audioServiceSurface: AudioServiceSurface by lazy { koin().get() }

    private var notificationProvider: JellyPlayNotificationProvider? = null

    // Preserve Media3's resume window on pause. Only a completed audio queue
    // that stays ended across the handoff window should stop the service.
    private val mainHandler = Handler(Looper.getMainLooper())
    private var observedPlayer: Player? = null
    private val finishQueue = Runnable {
        val player = observedPlayer ?: return@Runnable
        if (sessionManager.currentSession?.player === player && player.playbackState == Player.STATE_ENDED) {
            pauseAllPlayersAndStopSelf()
        }
    }
    private val queueListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            mainHandler.removeCallbacks(finishQueue)
            if (playbackState == Player.STATE_ENDED) mainHandler.postDelayed(finishQueue, 5_000L)
        }
    }

    private fun observeQueue(player: Player?) {
        mainHandler.removeCallbacks(finishQueue)
        observedPlayer?.removeListener(queueListener)
        observedPlayer = player
        player?.addListener(queueListener)
        if (player != null) queueListener.onPlaybackStateChanged(player.playbackState)
    }

    override fun onCreate() {
        super.onCreate()
        // Hold our own reference so onDestroy can release the provider's
        // coroutine scope + cached bitmap. Without this the provider (held
        // only weakly by the parent MediaLibraryService) leaks a
        // SupervisorJob + Dispatchers.IO scope and a Bitmap on every service
        // destroy/recreate cycle.
        val provider = JellyPlayNotificationProvider(
            this,
            applicationScope = koin().get(DatastoreQualifiers.applicationScope),
        )
        notificationProvider = provider
        setMediaNotificationProvider(provider)
        sessionManager.addListener(this)
    }

    override fun onSessionChanged(newSession: MediaSession?, oldSession: MediaSession?) {
        observeQueue((newSession as? MediaLibrarySession)?.player)
        if (oldSession != null && isSessionAdded(oldSession)) {
            removeSession(oldSession)
        }
        if (newSession != null && !isSessionAdded(newSession)) {
            addSession(newSession)
        }
        if (newSession == null) {
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        // Android Auto / Automotive cold-connect: the head unit binds and asks
        // for a session before any phone-side play has built one (the player
        // is created lazily on first play). Ensure it exists — an idle player
        // with no media items, no autoplay — so the car gets a browsable
        // library instead of a null session ("app unavailable" on the screen).
        //
        // ONLY when the floor is free. Fired unconditionally, the VIDEO
        // player's own startup hits this: its session activates the manager
        // slot, which starts this service, whose first controller connection
        // re-enters here and builds an idle AUDIO session — and
        // setActiveSession then lets that idle challenger EVICT the
        // not-yet-playing video session (the manager's priority guard
        // protects only a playing holder). The empty audio session becomes
        // the media-button session and every headset / Bluetooth / lock-screen
        // press routes nowhere for the whole video ("dead buttons during
        // video"). With a session already active the answer below is that
        // session, exactly what a connecting controller should get.
        if (sessionManager.currentSession == null) {
            audioServiceSurface.ensureAudioSession()
        }
        return sessionManager.currentSession as? MediaLibrarySession
    }

    @UnstableApi
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val session = sessionManager.currentSession
        val player = session?.player ?: run {
            stopSelf()
            return
        }
        // Keep background audio alive only while actually playing. If the user
        // swipes the app away while paused (or buffering/idle/ended), release
        // the player + wake lock so they don't leak via a lingering ongoing
        // notification. Mirrors Spotify/Apple/Google Music behaviour.
        if (!player.isPlaying) {
            audioServiceSurface.stopAndRelease()
            stopSelf()
            // Let Media3 run its task-removed bookkeeping (clearing the
            // media-button receiver / task description) before returning.
            super.onTaskRemoved(rootIntent)
            return
        }
        // Playing in the background: defer to Media3's default, which keeps the
        // task alive while playing. This override exists only to stop + release
        // when playback is actually paused.
    }

    override fun onDestroy() {
        observeQueue(null)
        sessionManager.removeListener(this)
        val session = sessionManager.currentSession
        if (session != null) {
            sessionManager.clearSession(session)
            try { session.release() } catch (_: Exception) { }
        }
        // Release ExoPlayer, audio effects, and the audio MediaSession held by
        // the audio manager so they don't linger after the service is destroyed.
        audioServiceSurface.stopAndRelease()
        // Release our notification provider so its coroutine scope and cached
        // artwork bitmap are torn down cleanly.
        notificationProvider?.release()
        notificationProvider = null
        super.onDestroy()
    }
}
