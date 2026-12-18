package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.model.PlaybackRequestSpecific
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Zoom-safe subtitle pinning (NATIVE_PINNED): with an external subtitle host
 * attached — the screen-pinned sibling the screen composes outside the
 * pinch-zoom graphicsLayer — the engine's subtitle views must live in the
 * host sized to the letterboxed content-frame rect. Full-host MATCH_PARENT
 * was the ASS failure: ass-media takes the view's own size as the libass
 * frame size, so a full-screen overlay stretched glyphs whenever screen and
 * video aspects differed (and the original exclusion of ASS from the host
 * left it zooming with the video instead).
 */
@RunWith(AndroidJUnit4::class)
class ExoPlayerEngineSubtitlePinTest {

    @get:Rule val composeRule = createComposeRule()

    @Test
    fun externalHostPinsSubtitleViewToContentFrameRect() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ExoPlayerEngine(
            context = context,
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(context),
        )
        var playerView: PlayerView? = null
        var host: FrameLayout? = null
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        (engine.createSurfaceView(ctx) as PlayerView).also { playerView = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).also { h ->
                            host = h
                            engine.setExternalSubtitleHost(h)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { engine.setExternalSubtitleHost(null) },
                )
            }
        }
        composeRule.waitForIdle()

        val pv = playerView
        val pinnedHost = host
        assertNotNull("PlayerView factory must have run", pv)
        assertNotNull("host factory must have run", pinnedHost)
        val managed = engine.managedSubtitleViewForTesting
        assertNotNull("createSurfaceView must have created the managed SubtitleView", managed)
        assertTrue(
            "with a host attached the subtitle view must live in the host, not the PlayerView subtree",
            managed?.parent === pinnedHost,
        )

        // Letterbox the video to a square: the content rect shrinks to the
        // centred square without the PlayerView itself resizing — the layout
        // listener must re-pin the subtitle view to the new rect.
        val contentFrame = pv!!.findViewById<AspectRatioFrameLayout>(
            androidx.media3.ui.R.id.exo_content_frame,
        )
        assertNotNull("PlayerView must expose its content frame", contentFrame)
        contentFrame.setAspectRatio(1f)
        contentFrame.requestLayout()
        composeRule.waitForIdle()

        assertTrue(
            "subtitle view must stay in the host after the rect change",
            managed?.parent === pinnedHost,
        )
        val lp = managed?.layoutParams as? FrameLayout.LayoutParams
        assertNotNull("subtitle view must carry FrameLayout params in the host", lp)
        assertEquals(
            "pinned width must be the letterboxed content width, not full-screen",
            contentFrame.width,
            lp!!.width,
        )
        assertEquals(
            "pinned height must be the letterboxed content height, not full-screen",
            contentFrame.height,
            lp.height,
        )
        assertEquals(
            "pinned left must track the centred content rect",
            contentFrame.left,
            lp.leftMargin,
        )
        assertEquals(
            "pinned top must track the centred content rect",
            contentFrame.top,
            lp.topMargin,
        )
        assertEquals(
            "gravity must be physical LEFT|TOP to match the physical rect/margins (START flips under RTL)",
            Gravity.TOP or Gravity.LEFT,
            lp.gravity,
        )

        engine.release()
    }

    @Test
    fun externalHostPinsAssOverlayViewToContentFrameRect() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ExoPlayerEngine(
            context = context,
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(context),
        )
        // An ASS session (embedded-ASS verdict) is what creates the libass
        // overlay view; without load() the view never exists to pin.
        engine.load(
            PlaybackRequest(
                uri = "https://jellyfin.invalid/videos/1/stream.mkv",
                title = "ass-pin",
                engineSpecific = PlaybackRequestSpecific(hasEmbeddedAssSubtitles = true),
            ),
        )
        var playerView: PlayerView? = null
        var host: FrameLayout? = null
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        (engine.createSurfaceView(ctx) as PlayerView).also { playerView = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).also { h ->
                            host = h
                            engine.setExternalSubtitleHost(h)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { engine.setExternalSubtitleHost(null) },
                )
            }
        }
        composeRule.waitForIdle()

        val pv = playerView
        val pinnedHost = host
        assertNotNull("PlayerView factory must have run", pv)
        assertNotNull("host factory must have run", pinnedHost)
        val assView = engine.assOverlayViewForTesting
        assertNotNull("an ASS session must create the libass overlay view", assView)
        assertTrue(
            "with a host attached the ASS overlay must live in the host, not the PlayerView subtree",
            assView?.parent === pinnedHost,
        )

        // Same letterbox move as the native-view test: the libass frame
        // size is the view's own size, so the overlay must re-pin to the
        // shrunken content rect instead of staying full-host.
        val contentFrame = pv!!.findViewById<AspectRatioFrameLayout>(
            androidx.media3.ui.R.id.exo_content_frame,
        )
        assertNotNull("PlayerView must expose its content frame", contentFrame)
        contentFrame.setAspectRatio(1f)
        contentFrame.requestLayout()
        composeRule.waitForIdle()

        assertTrue(
            "ASS overlay must stay in the host after the rect change",
            assView?.parent === pinnedHost,
        )
        val lp = assView?.layoutParams as? FrameLayout.LayoutParams
        assertNotNull("ASS overlay must carry FrameLayout params in the host", lp)
        assertEquals(
            "pinned ASS width must be the letterboxed content width, not full-screen",
            contentFrame.width,
            lp!!.width,
        )
        assertEquals(
            "pinned ASS height must be the letterboxed content height, not full-screen",
            contentFrame.height,
            lp.height,
        )
        assertEquals(
            "pinned ASS left must track the centred content rect",
            contentFrame.left,
            lp.leftMargin,
        )
        assertEquals(
            "pinned ASS top must track the centred content rect",
            contentFrame.top,
            lp.topMargin,
        )
        assertEquals(
            Gravity.TOP or Gravity.LEFT,
            lp.gravity,
        )

        engine.release()
    }

    @Test
    fun nonFrameLayoutHostStillPinsByGeneratedParamsAndMargins() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ExoPlayerEngine(
            context = context,
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(context),
        )
        var playerView: PlayerView? = null
        var host: LinearLayout? = null
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        (engine.createSurfaceView(ctx) as PlayerView).also { playerView = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                AndroidView(
                    factory = { ctx ->
                        LinearLayout(ctx).also { h ->
                            host = h
                            engine.setExternalSubtitleHost(h)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { engine.setExternalSubtitleHost(null) },
                )
            }
        }
        composeRule.waitForIdle()

        val pv = playerView
        val pinnedHost = host
        assertNotNull("PlayerView factory must have run", pv)
        assertNotNull("host factory must have run", pinnedHost)
        val managed = engine.managedSubtitleViewForTesting
        assertNotNull(managed)
        assertTrue(
            "subtitle view must live in the non-FrameLayout host",
            managed?.parent === pinnedHost,
        )

        val contentFrame = pv!!.findViewById<AspectRatioFrameLayout>(
            androidx.media3.ui.R.id.exo_content_frame,
        )
        assertNotNull(contentFrame)
        contentFrame.setAspectRatio(1f)
        contentFrame.requestLayout()
        composeRule.waitForIdle()

        // The host generated its OWN params type (LinearLayout.LayoutParams,
        // never a foreign FrameLayout.LayoutParams); size + margins land on
        // that type via the MarginLayoutParams interface.
        val lp = managed?.layoutParams as? ViewGroup.MarginLayoutParams
        assertNotNull("host-generated params must be margin params", lp)
        assertEquals(contentFrame.width, lp!!.width)
        assertEquals(contentFrame.height, lp.height)
        assertEquals(contentFrame.left, lp.leftMargin)
        assertEquals(contentFrame.top, lp.topMargin)

        engine.release()
    }

    @Test
    fun zeroSizeContentFrameParksViewMatchParentWithHostGeneratedParams() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = ExoPlayerEngine(
            context = context,
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(context),
        )
        var host: LinearLayout? = null
        composeRule.setContent {
            // Zero-size container: the content frame has no geometry yet, so
            // the pin must take the park path (full-host MATCH_PARENT) until
            // the layout listeners deliver a real rect.
            Box(Modifier.size(0.dp)) {
                AndroidView(
                    factory = { ctx -> engine.createSurfaceView(ctx) as PlayerView },
                    modifier = Modifier.fillMaxSize(),
                )
                AndroidView(
                    factory = { ctx ->
                        LinearLayout(ctx).also { h ->
                            host = h
                            engine.setExternalSubtitleHost(h)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { engine.setExternalSubtitleHost(null) },
                )
            }
        }
        composeRule.waitForIdle()

        val pinnedHost = host
        assertNotNull("host factory must have run", pinnedHost)
        val managed = engine.managedSubtitleViewForTesting
        assertNotNull(managed)
        assertTrue(
            "with no content geometry the subtitle view must still park in the host",
            managed?.parent === pinnedHost,
        )
        // Park sizing lands on the HOST-generated params type — never a
        // foreign FrameLayout.LayoutParams handed to a LinearLayout.
        val lp = managed?.layoutParams
        assertNotNull("parked view must carry host-generated params", lp)
        assertTrue(
            "park params must be the host's own type, not FrameLayout.LayoutParams",
            lp is LinearLayout.LayoutParams,
        )
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, lp!!.width)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, lp.height)

        engine.release()
    }
}
