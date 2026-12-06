package com.raulshma.jellyplay.core.ui.image

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.raulshma.jellyplay.core.designsystem.theme.JellyPlayTheme
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_image_placeholder
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.jetbrains.compose.resources.stringResource
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Drives the REAL [MediaImage] chain through a scripted Coil loader under
 * Robolectric — the Compose runtime, Coil's painter, the chain's state
 * holder, the backoff effect and the lifecycle observer all live — with the
 * rule's virtual clock as the only source of time.
 *
 * Why a composition: the retry ladder sat dead while every pure piece of it
 * was correct and tested ([autoRetryBackoffMs], the backoff table). A retry
 * bumped the remount key but never left the error state, and the keyed
 * `AsyncImage` only composes OUTSIDE that state — the bump had no listener,
 * so a terminal failure never re-requested and the chain sat on nothing until
 * the budget "ran out". Only the composition can see that.
 *
 * Every request fails instantly on the main thread (the installed loader's
 * interceptor short-circuits before any fetch), so the request count is an
 * exact trace of what the chain issued, and `autoAdvance = false` makes each
 * backoff a number the test steps over instead of waiting out.
 */
@OptIn(DelicateCoilApi::class)
@RunWith(AndroidJUnit4::class)
class MediaImageRetryTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** Every request the composition issued, whatever its URL. */
    private val requests = AtomicInteger()

    private lateinit var loader: ImageLoader
    /**
     * The placeholder icon's content description — what "parked" looks like to
     * a test. Read from the composition: the resource resolves only there.
     */
    private var placeholderLabel: String? = null

    @Before
    fun installScriptedImageLoader() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        loader = ImageLoader.Builder(context)
            .components {
                add(object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                        requests.incrementAndGet()
                        return ErrorResult(
                            image = null,
                            request = chain.request,
                            throwable = IOException("scripted failure"),
                        )
                    }
                })
            }
            .build()
        // Unsafe, deliberately: the composable factory only applies while no
        // loader exists yet, which a shared test JVM cannot promise.
        SingletonImageLoader.setUnsafe(loader)
    }

    @After
    fun restoreImageLoader() {
        SingletonImageLoader.reset()
        loader.shutdown()
    }

    // ── the ladder ───────────────────────────────────────────────────────────

    @Test
    fun `a terminal failure walks the backoff ladder then parks on the placeholder`() {
        show(url = FAILING_URL)

        walkTheLadder()

        advance(300_000)
        assertEquals(4, requests.get(), "a parked chain never re-requests on its own")
        assertParked()
    }

    @Test
    fun `an empty URL chain parks on the placeholder without issuing a request`() {
        show(url = "")

        settle()

        assertParked()
        advance(300_000)
        assertEquals(0, requests.get(), "nothing to fetch — the ladder must never start")
        assertParked()
    }

    @Test
    fun `returning to the foreground re-arms a parked chain with a full budget`() {
        val owner = ResumedLifecycleOwner()
        show(url = FAILING_URL, lifecycleOwner = owner)

        walkTheLadder()

        owner.lifecycle.currentState = Lifecycle.State.STARTED
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        settle()

        awaitRequests(5, "the foreground-return retry")
        assertInFlight()
        advance(5_100)
        awaitRequests(6, "the 5 s retry of the restored budget")
        advance(15_100)
        awaitRequests(7, "the 15 s retry")
        advance(35_100)
        awaitRequests(8, "the 35 s retry")
        settle()
        assertParked()
    }

    // ------------------------------------------------------------ the walk

    /**
     * A fresh failing chain down the whole ladder to the parked placeholder:
     * one request per rung (5 s, 15 s, 35 s), nothing in between, and the
     * placeholder only once the last rung fails. Returns with exactly four
     * requests issued and the chain parked.
     */
    private fun walkTheLadder() {
        awaitRequests(1, "the primary request")
        settle()
        assertInFlight()

        advance(2_000)
        assertEquals(1, requests.get(), "no retry before the first backoff (5 s) elapses")
        advance(3_100)
        awaitRequests(2, "the 5 s retry")
        assertInFlight()

        advance(14_000)
        assertEquals(2, requests.get(), "no retry before the second backoff (15 s) elapses")
        advance(1_100)
        awaitRequests(3, "the 15 s retry")
        assertInFlight()

        advance(34_000)
        assertEquals(3, requests.get(), "no retry before the third backoff (35 s) elapses")
        advance(1_100)
        awaitRequests(4, "the 35 s retry — the last rung")
        settle()
        assertParked()
    }

    // ------------------------------------------------------------ plumbing

    private fun show(url: String, lifecycleOwner: LifecycleOwner? = null) {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            placeholderLabel = stringResource(Res.string.core_ui_image_placeholder)
            val artwork: @Composable () -> Unit = {
                MediaImage(
                    url = url,
                    contentDescription = "artwork",
                    modifier = Modifier.size(64.dp),
                )
            }
            JellyPlayTheme(dynamicColor = false) {
                if (lifecycleOwner == null) {
                    artwork()
                } else {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner, content = artwork)
                }
            }
        }
    }

    /**
     * The pump. Idle the main looper FIRST: a snapshot write made on the test
     * thread (the lifecycle registry's callbacks) only reaches the recomposer
     * through a notification posted to that looper, and a frame sent before it
     * arrives recomposes nothing — with none to follow, the chain hangs.
     * Then the frame the recomposer waits for, then what that frame queued.
     */
    private fun settle() {
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
    }

    private fun advance(ms: Long) {
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(ms)
        composeTestRule.waitForIdle()
    }

    private fun awaitRequests(count: Int, because: String) {
        try {
            composeTestRule.waitUntil(timeoutMillis = 5_000) { requests.get() >= count }
        } catch (e: Throwable) {
            // waitUntil's own timeout says only "condition not satisfied".
            fail("expected request #$count ($because), but the chain issued only ${requests.get()}")
        }
    }

    /** While retries remain the chain renders nothing but the request itself. */
    private fun assertInFlight() {
        composeTestRule
            .onNodeWithContentDescription(placeholderLabel!!, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    /** The parked state: the icon placeholder over the plain surface. */
    private fun assertParked() {
        composeTestRule
            .onNodeWithContentDescription(placeholderLabel!!, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    /** A lifecycle the test drives by hand — the chain's observer reads ON_RESUME only. */
    private class ResumedLifecycleOwner : LifecycleOwner {
        override val lifecycle: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)

        init {
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
    }

    private companion object {
        /** A reserved TLD: nothing could fetch it even if the interceptor were bypassed. */
        const val FAILING_URL = "https://example.invalid/art.jpg"
    }
}
