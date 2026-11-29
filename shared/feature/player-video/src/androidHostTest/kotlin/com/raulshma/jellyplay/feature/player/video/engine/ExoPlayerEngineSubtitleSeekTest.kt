package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.model.SubtitleColor
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import java.time.Duration
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

@RunWith(AndroidJUnit4::class)
class ExoPlayerEngineSubtitleSeekTest {

    private val trackKey = CueTrackKey(
        id = "side.srt",
        mimeType = MimeTypes.APPLICATION_SUBRIP,
        language = "en",
        label = "English",
    )

    private fun engine(): ExoPlayerEngine {
        val context: Context = ApplicationProvider.getApplicationContext()
        return ExoPlayerEngine(
            context = context,
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(context),
        )
    }

    private fun drainMainThread() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun cue(text: String): Cue = Cue.Builder().setText(text).build()

    @Test
    fun seekIntoActiveCueWindow_restoresCuesAcrossPostSeekEmptyClear_andExpiresAfterWindowEnds() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "seek-restore",
                ),
            )
            val playerView = engine.createSurfaceView(context) as PlayerView
            drainMainThread()
            val subView = engine.managedSubtitleViewForTesting
            assertNotNull(subView)
            assertEquals(View.VISIBLE, subView?.visibility)
            assertNotNull("managedSubtitleView must be parented inside PlayerView", playerView)

            engine.recordCueWindowForTesting(
                trackKey = trackKey,
                startTimeUs = 144_000_000L,
                durationUs = 4_000_000L,
                cues = listOf(cue("Active line at 146s")),
            )

            // Simulate seeking to 146s while paused; Media3's TextRenderer emits
            // an empty CueGroup immediately on position reset.
            val targetPos = Player.PositionInfo(
                null,
                0,
                null,
                null,
                0,
                146_000L,
                146_000L,
                -1,
                -1,
            )
            engine.playerListenerForTesting.onPositionDiscontinuity(
                targetPos,
                targetPos,
                Player.DISCONTINUITY_REASON_SEEK,
            )
            engine.playerListenerForTesting.onCues(CueGroup(emptyList(), 146_000_000L))

            assertEquals(
                listOf("Active line at 146s"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )

            // Once playback passes 148s and the expiry check fires, restored cues clear
            // cleanly when no active window covers the new position.
            val postWindowPos = Player.PositionInfo(
                null,
                0,
                null,
                null,
                0,
                149_000L,
                149_000L,
                -1,
                -1,
            )
            engine.playerListenerForTesting.onPositionDiscontinuity(
                targetPos,
                postWindowPos,
                Player.DISCONTINUITY_REASON_SEEK,
            )
            engine.playerListenerForTesting.onIsPlayingChanged(true)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            assertEquals(emptyList<String?>(), engine.displayedRawCuesForTesting.map { it.text?.toString() })

            // Natural post-window cue transitions continue rendering normally.
            engine.playerListenerForTesting.onCues(CueGroup(listOf(cue("Next natural cue")), 150_000_000L))
            assertEquals(
                listOf("Next natural cue"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun applySubtitleStyle_withCustomOverrideEnabled_keepsManagedSubtitleViewVisibleAndPreservesCues() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "style-override",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            engine.playerListenerForTesting.onCues(CueGroup(listOf(cue("Styled caption")), 146_000_000L))
            assertEquals(listOf("Styled caption"), engine.displayedRawCuesForTesting.map { it.text?.toString() })

            val customStyle = SubtitleStyle(
                applyCustomStyle = true,
                fontSize = 28,
                fontColor = SubtitleColor.CYAN,
                backgroundColor = SubtitleColor.BLACK,
                backgroundOpacity = 0.5f,
                edgeType = SubtitleEdgeType.OUTLINE,
                edgeColor = SubtitleColor.YELLOW,
                verticalPosition = 0.1f,
            )
            engine.applySubtitleStyle(customStyle)
            drainMainThread()

            val subView = engine.managedSubtitleViewForTesting
            assertNotNull(subView)
            assertEquals(View.VISIBLE, subView?.visibility)
            assertTrue(subView?.parent != null)
            assertEquals(
                listOf("Styled caption"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun seekFromLateWindowTo60s_displaysOnlyActiveWindowsAndRejectsStaleLateCues() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "m1-overlap-filter",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            engine.recordCueWindowForTesting(trackKey, 5_000_000L, 135_000_000L, listOf(cue("ALICE E1")))
            engine.recordCueWindowForTesting(trackKey, 20_000_000L, 120_000_000L, listOf(cue("BOB E2")))
            engine.recordCueWindowForTesting(trackKey, 150_000_000L, 140_000_000L, listOf(cue("CAROL E3")))

            val seekFromLate = Player.PositionInfo(null, 0, null, null, 0, 200_000L, 200_000L, -1, -1)
            val seekTo60 = Player.PositionInfo(null, 0, null, null, 0, 60_000L, 60_000L, -1, -1)
            engine.playerListenerForTesting.onPositionDiscontinuity(
                seekFromLate,
                seekTo60,
                Player.DISCONTINUITY_REASON_SEEK,
            )
            assertEquals(
                listOf("ALICE E1", "BOB E2"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )

            // Simulate a stale CueGroup from the pre-seek 200s window arriving after seek reset.
            engine.playerListenerForTesting.onCues(CueGroup(listOf(cue("CAROL E3")), 200_000_000L))
            assertEquals(
                listOf("ALICE E1", "BOB E2"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun seekIntoTwoStackWindow_whenPostSeekOnCuesEmitsSubset_preservesFullCachedStack() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "m1-subset-merge",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            engine.recordCueWindowForTesting(trackKey, 5_000_000L, 135_000_000L, listOf(cue("ALICE E1")))
            engine.recordCueWindowForTesting(trackKey, 20_000_000L, 120_000_000L, listOf(cue("BOB E2")))

            val targetPos = Player.PositionInfo(null, 0, null, null, 0, 20_500L, 20_500L, -1, -1)
            engine.playerListenerForTesting.onPositionDiscontinuity(
                targetPos,
                targetPos,
                Player.DISCONTINUITY_REASON_SEEK,
            )
            // TextRenderer emits only BOB (sample starting at seek point), dropping ALICE.
            engine.playerListenerForTesting.onCues(CueGroup(listOf(cue("BOB E2")), 20_500_000L))
            assertEquals(
                listOf("ALICE E1", "BOB E2"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun seekIntoThreeStackWindow_addsLaterStartingCueViaNaturalOnCues() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "m1-next-start",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            engine.recordCueWindowForTesting(trackKey, 150_000_000L, 140_000_000L, listOf(cue("CAROL E3")))
            engine.recordCueWindowForTesting(trackKey, 152_000_000L, 138_000_000L, listOf(cue("DAVID E4")))
            engine.recordCueWindowForTesting(trackKey, 154_000_000L, 136_000_000L, listOf(cue("ELENA E5")))

            val targetPos = Player.PositionInfo(null, 0, null, null, 0, 152_500L, 152_500L, -1, -1)
            engine.playerListenerForTesting.onPositionDiscontinuity(
                targetPos,
                targetPos,
                Player.DISCONTINUITY_REASON_SEEK,
            )
            assertEquals(
                listOf("CAROL E3", "DAVID E4"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )

            engine.playerListenerForTesting.onCues(
                CueGroup(listOf(cue("CAROL E3"), cue("DAVID E4"), cue("ELENA E5")), 154_000_000L),
            )
            assertEquals(
                listOf("CAROL E3", "DAVID E4", "ELENA E5"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun rendererLiveCue_matchingAnInactiveCacheWindow_isNotRejected() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "m1-live-cue-veto",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            engine.recordCueWindowForTesting(trackKey, 150_000_000L, 140_000_000L, listOf(cue("CAROL E3")))
            engine.recordCueWindowForTesting(trackKey, 152_000_000L, 138_000_000L, listOf(cue("DAVID E4")))
            // The cache only knows ELENA through a window that is inactive at
            // the 154s boundary (a later repeat of the line). Cache membership
            // must never veto a cue Media3 is rendering right now.
            engine.recordCueWindowForTesting(trackKey, 300_000_000L, 10_000_000L, listOf(cue("ELENA E5")))

            engine.playerListenerForTesting.onCues(
                CueGroup(listOf(cue("CAROL E3"), cue("DAVID E4"), cue("ELENA E5")), 154_000_000L),
            )
            assertEquals(
                listOf("CAROL E3", "DAVID E4", "ELENA E5"),
                engine.displayedRawCuesForTesting.map { it.text?.toString() },
            )
        } finally {
            engine.release()
            drainMainThread()
        }
    }

    @Test
    fun rendererLiveCue_missingFromCache_survivesCacheOnlyRefreshes() {
        val engine = engine()
        val context: Context = ApplicationProvider.getApplicationContext()
        try {
            engine.activeTrackKeyOverrideForTesting = { trackKey }
            engine.load(
                PlaybackRequest(
                    uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                    title = "m1-live-cue-refresh",
                ),
            )
            engine.createSurfaceView(context)
            drainMainThread()

            // The cache never captured ELENA's window (the extractor restart
            // landed past its block); only the renderer knows it is live.
            engine.recordCueWindowForTesting(trackKey, 150_000_000L, 140_000_000L, listOf(cue("CAROL E3")))
            engine.recordCueWindowForTesting(trackKey, 152_000_000L, 138_000_000L, listOf(cue("DAVID E4")))

            val fullStack = listOf("CAROL E3", "DAVID E4", "ELENA E5")
            engine.playerListenerForTesting.onCues(
                CueGroup(listOf(cue("CAROL E3"), cue("DAVID E4"), cue("ELENA E5")), 154_000_000L),
            )
            assertEquals(fullStack, engine.displayedRawCuesForTesting.map { it.text?.toString() })

            // Cache-only refresh ticks used to re-publish the cache's set alone,
            // dropping the live cue until the next cue boundary.
            engine.playerListenerForTesting.onPlaybackParametersChanged(PlaybackParameters.DEFAULT)
            assertEquals(fullStack, engine.displayedRawCuesForTesting.map { it.text?.toString() })
            engine.playerListenerForTesting.onIsPlayingChanged(false)
            engine.playerListenerForTesting.onIsPlayingChanged(true)
            assertEquals(fullStack, engine.displayedRawCuesForTesting.map { it.text?.toString() })

            // The renderer's own boundary is what ends the cue.
            engine.playerListenerForTesting.onCues(CueGroup(emptyList(), 290_000_000L))
            assertEquals(emptyList<String?>(), engine.displayedRawCuesForTesting.map { it.text?.toString() })
        } finally {
            engine.release()
            drainMainThread()
        }
    }
}
