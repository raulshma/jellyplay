@file:OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTestApi::class)

package com.raulshma.jellyplay.feature.library.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.memory.MemoryCache
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.designsystem.theme.LocalReducedMotion
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalImagesDataSaver
import com.raulshma.jellyplay.core.ui.components.LocalNetworkMetered
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCardHandoffTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val files = mutableListOf<File>()
    private val itemIds = mutableListOf<String>()

    @AfterTest
    fun cleanup() {
        files.forEach { it.delete() }
        itemIds.forEach { SharedArtworkHandoff.clear(it) }
    }

    private fun artFile(): File = File.createTempFile("library-card", ".png").apply {
        val pixels = BufferedImage(64, 36, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) pixels.setRGB(x, y, 0xff00ff)
        ImageIO.write(pixels, "png", this)
        files += this
    }

    private fun mediaItem(id: String, name: String = "Library Movie"): MediaItem {
        itemIds += id
        return MediaItem(id = id, name = name, mediaType = MediaType.MOVIE)
    }

    @Test
    fun `library list card records displayed handoff before navigating`() = runComposeUiTest {
        val item = mediaItem("list-card", name = "List title")
        val poster = artFile()
        val key = posterSharedElementKey(item.id)
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost {
                LibraryListItem(
                    item = item,
                    title = item.name,
                    subtitle = null,
                    imageUrl = poster.path,
                    blurHash = null,
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForArtwork(cache, poster)

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        val handoff = assertNotNull(captured)
        assertEquals(poster.path, handoff.url)
        assertEquals(CoilSize(96, 144), handoff.decodeSize)
        assertEquals(key, handoff.sharedElementKey)
        assertEquals(SharedArtworkHandoff.Target.POSTER, handoff.target)
        assertEquals(MediaType.MOVIE, handoff.mediaType)
        assertEquals(item.name.length, handoff.titleLength)
    }

    @Test
    fun `library list card without image clears a previous handoff and still navigates`() = runComposeUiTest {
        val item = mediaItem("list-no-image")
        val key = posterSharedElementKey(item.id)
        val stale = SharedArtworkHandoff.Entry(
            url = "https://example.com/stale.jpg",
            decodeSize = CoilSize(96, 144),
            sharedElementKey = key,
        )
        SharedArtworkHandoff.put(item.id, stale)
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = stale
        setContent {
            CardHost {
                LibraryListItem(
                    item = item,
                    title = item.name,
                    subtitle = null,
                    imageUrl = null,
                    blurHash = null,
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForIdle()

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `library thumb card records displayed poster before navigating`() = runComposeUiTest {
        val item = mediaItem("thumb-card")
        val poster = artFile()
        val key = posterSharedElementKey(item.id)
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost {
                ThumbCard(
                    item = item,
                    imageUrl = poster.path,
                    fallbackUrls = emptyList(),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForArtwork(cache, poster)

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        val handoff = assertNotNull(captured)
        assertEquals(poster.path, handoff.url)
        assertEquals(CoilSize(320, 180), handoff.decodeSize)
        assertEquals(key, handoff.sharedElementKey)
        assertEquals(SharedArtworkHandoff.Target.POSTER, handoff.target)
        assertEquals(MediaType.MOVIE, handoff.mediaType)
        assertEquals(item.name.length, handoff.titleLength)
    }

    @Test
    fun `library thumb fallback records the displayed fallback and crossfades`() = runComposeUiTest {
        val item = mediaItem("thumb-fallback")
        val fallback = artFile()
        val key = posterSharedElementKey(item.id)
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost {
                ThumbCard(
                    item = item,
                    imageUrl = "${fallback.path}.missing",
                    fallbackUrls = listOf(fallback.path),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForArtwork(cache, fallback)

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        val handoff = assertNotNull(captured)
        assertEquals(fallback.path, handoff.url)
        assertEquals(CoilSize(320, 180), handoff.decodeSize)
        assertEquals(key, handoff.sharedElementKey)
        assertEquals(SharedArtworkHandoff.Target.CROSSFADE_POSTER, handoff.target)
    }

    @Test
    fun `fallback tap followed by an ineligible TV tap never reuses previous art`() = runComposeUiTest {
        val item = mediaItem("thumb-fallback-tv")
        val fallback = artFile()
        val key = posterSharedElementKey(item.id)
        val tv = mutableStateOf(false)
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost(tv = tv.value) {
                ThumbCard(
                    item = item,
                    imageUrl = "${fallback.path}.missing",
                    fallbackUrls = listOf(fallback.path),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForArtwork(cache, fallback)
        onNode(hasClickAction()).performClick()
        waitForIdle()
        assertEquals(1, clicks)
        assertEquals(fallback.path, assertNotNull(captured).url)

        tv.value = true
        waitForIdle()
        captured = null
        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(2, clicks)
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `backdrop-only thumb clears a previous handoff and still navigates`() = runComposeUiTest {
        val item = mediaItem("thumb-backdrop")
        val poster = artFile()
        val key = posterSharedElementKey(item.id)
        SharedArtworkHandoff.put(
            item.id,
            SharedArtworkHandoff.Entry(
                url = poster.path,
                decodeSize = CoilSize(320, 180),
                sharedElementKey = key,
            ),
        )
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost {
                ThumbCard(
                    item = item,
                    imageUrl = poster.path,
                    fallbackUrls = emptyList(),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = null,
                )
            }
        }
        waitForArtwork(cache, poster)

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `thumb with missing decode clears a previous handoff and still navigates`() = runComposeUiTest {
        val item = mediaItem("thumb-missing")
        val missing = "${artFile().path}.missing"
        val key = posterSharedElementKey(item.id)
        SharedArtworkHandoff.put(
            item.id,
            SharedArtworkHandoff.Entry(
                url = missing,
                decodeSize = CoilSize(320, 180),
                sharedElementKey = key,
            ),
        )
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            CardHost {
                ThumbCard(
                    item = item,
                    imageUrl = missing,
                    fallbackUrls = emptyList(),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        waitForIdle()

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun `tv, data saver and suppressed motion never reuse a previous tap`() {
        checkIneligible(tv = true)
        checkIneligible(dataSaver = true)
        checkIneligible(reducedMotion = true)
    }

    private fun checkIneligible(
        tv: Boolean = false,
        dataSaver: Boolean = false,
        reducedMotion: Boolean = false,
    ) = runComposeUiTest {
        val item = mediaItem("ineligible-$tv-$dataSaver-$reducedMotion")
        val poster = artFile()
        val key = posterSharedElementKey(item.id)
        SharedArtworkHandoff.put(
            item.id,
            SharedArtworkHandoff.Entry(
                url = "https://example.com/stale.jpg",
                decodeSize = CoilSize(320, 180),
                sharedElementKey = key,
            ),
        )
        lateinit var cache: MemoryCache
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            cache = SingletonImageLoader.get(LocalPlatformContext.current).memoryCache!!
            CardHost(tv = tv, dataSaver = dataSaver, reducedMotion = reducedMotion) {
                ThumbCard(
                    item = item,
                    imageUrl = poster.path,
                    fallbackUrls = emptyList(),
                    onClick = {
                        captured = SharedArtworkHandoff.peek(item.id)
                        clicks++
                    },
                    sharedElementKey = key,
                )
            }
        }
        if (!dataSaver) waitForArtwork(cache, poster) else waitForIdle()

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks, "tv=$tv dataSaver=$dataSaver reduced=$reducedMotion")
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    private fun ComposeUiTest.waitForArtwork(cache: MemoryCache, file: File) {
        waitUntil(timeoutMillis = 5000) { cache.keys.any { it.key.contains(file.name) } }
        waitForIdle()
    }

    @Composable
    private fun CardHost(
        tv: Boolean = false,
        dataSaver: Boolean = false,
        reducedMotion: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                AnimatedContent(Unit) {
                    CompositionLocalProvider(
                        LocalAnimatedVisibilityScope provides this,
                        LocalTvMode provides tv,
                        LocalImagesDataSaver provides dataSaver,
                        LocalNetworkMetered provides dataSaver,
                        LocalReducedMotion provides reducedMotion,
                    ) {
                        content()
                    }
                }
            }
        }
    }
}
