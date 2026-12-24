package com.raulshma.jellyplay.feature.details

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.memory.MemoryCache
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.designsystem.theme.ArtworkThemeWrapper
import com.raulshma.jellyplay.core.designsystem.theme.LocalReducedMotion
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.appearance
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaImageTags
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import com.raulshma.jellyplay.core.ui.adaptive.AdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import com.raulshma.jellyplay.core.ui.animation.NavTransitionKind
import com.raulshma.jellyplay.core.ui.animation.toTransition
import com.raulshma.jellyplay.core.ui.components.LocalAnimatedVisibilityScope
import com.raulshma.jellyplay.core.ui.components.LocalImagesDataSaver
import com.raulshma.jellyplay.core.ui.components.LocalNetworkMetered
import com.raulshma.jellyplay.core.ui.components.LocalSharedTransitionScope
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.WideMediaCard
import com.raulshma.jellyplay.core.ui.components.homeArtworkKey
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import io.mockk.mockk
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule

/**
 * Drive the real cards and lazy detail body under the shell's navigation transform.
 * Only the tapped art is magenta. Checking its position catches empty transitions,
 * mismatched duplicate cards, and two copies sliding independently.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class, ExperimentalCoroutinesApi::class)
class CardDetailTransitionTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val art = File.createTempFile("card", ".png").apply {
        val pixels = BufferedImage(64, 36, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) pixels.setRGB(x, y, 0xff00ff)
        ImageIO.write(pixels, "png", this)
    }

    private val otherArt = File.createTempFile("other", ".png").apply {
        ImageIO.write(BufferedImage(64, 36, BufferedImage.TYPE_INT_RGB), "png", this)
    }

    @AfterTest
    fun cleanup() {
        art.delete()
        otherArt.delete()
        SharedArtworkHandoff.clear("movie-id")
    }

    @Test
    fun keyboardFocusSurvivesShowingAndHidingThePosterBorder() = runComposeUiTest {
        lateinit var focusManager: androidx.compose.ui.focus.FocusManager
        setContent {
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            PosterCard(
                item = MediaItem(id = "movie-id", name = "Poster", mediaType = MediaType.MOVIE),
                imageUrl = art.path,
                onClick = {},
                modifier = Modifier.width(160.dp),
            )
        }
        val poster = onNode(hasClickAction())
        repeat(2) {
            poster.performSemanticsAction(SemanticsActions.RequestFocus)
            waitForIdle()
            poster.assertIsFocused()
            runOnIdle { focusManager.clearFocus(force = true) }
            waitForIdle()
            poster.assertIsNotFocused()
        }
    }

    @Test
    fun posterCombinesHoverAndPressAndReturnsToRest() = runComposeUiTest {
        var clicks = 0
        setContent {
            Box(Modifier.size(390.dp, 660.dp), contentAlignment = Alignment.Center) {
                PosterCard(
                    item = MediaItem(id = "movie-id", name = "Poster", mediaType = MediaType.MOVIE),
                    imageUrl = art.path,
                    onClick = { clicks++ },
                    modifier = Modifier.width(200.dp),
                )
            }
        }
        waitUntil(timeoutMillis = 5000) { artworkTop() != null }
        waitForIdle()
        val rest = requireNotNull(artworkTop())
        val poster = onNode(hasClickAction())
        poster.performMouseInput { enter(center) }
        waitForIdle()
        assertTrue(requireNotNull(artworkTop()) < rest, "hover should enlarge the artwork")
        poster.performMouseInput { press() }
        waitForIdle()
        assertTrue(requireNotNull(artworkTop()) > rest, "press should shrink the hovered artwork")
        poster.performMouseInput {
            release()
            exit()
        }
        waitForIdle()
        assertEquals(1, clicks)
        assertEquals(rest, artworkTop())
    }

    @Test
    fun resolvingTheThemeSeedKeepsTheCardMounted() = runComposeUiTest {
        val seed = mutableStateOf<String?>(null)
        var mounts = 0
        setContent {
            ArtworkThemeWrapper(imageUrl = seed.value) {
                DisposableEffect(Unit) {
                    mounts++
                    onDispose { }
                }
            }
        }
        waitForIdle()
        seed.value = art.path
        waitForIdle()
        assertEquals(1, mounts)
    }

    @Test
    fun actualCardCacheKey() = runComposeUiTest {
        lateinit var cache: MemoryCache
        lateinit var key: MemoryCache.Key
        setContent {
            val context = LocalPlatformContext.current
            cache = SingletonImageLoader.get(context).memoryCache!!
            key = rememberMediaImageMemoryCacheKey(art.path)!!
            WideMediaCard(
                item = MediaItem(id = "movie-id", name = "Wide", mediaType = MediaType.MOVIE),
                imageUrl = "",
                backdropUrl = art.path,
                onClick = {},
                cardWidth = 160.dp,
                surfaceScrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
            )
        }
        waitUntil(timeoutMillis = 5000) { cache.keys.any { it.key.contains(art.name) } }
        assertTrue(cache[key] != null, "expected $key, received ${cache.keys.filter { it.key.contains(art.name) }}")
    }

    @Test
    fun missingPosterAndBlockedBackdropNavigateWithoutSharingPlaceholders() = runComposeUiTest {
        val item = MediaItem(id = "movie-id", name = "Movie", mediaType = MediaType.MOVIE)
        val blocked = mutableStateOf(false)
        val key = homeArtworkKey("row", item.id)
        var clicks = 0
        setContent {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                    AnimatedContent(Unit) {
                        CompositionLocalProvider(
                            LocalAnimatedVisibilityScope provides this,
                            LocalImagesDataSaver provides blocked.value,
                            LocalNetworkMetered provides true,
                        ) {
                            if (blocked.value) {
                                WideMediaCard(
                                    item = item,
                                    imageUrl = art.path,
                                    backdropUrl = art.path,
                                    onClick = { clicks++ },
                                    cardWidth = 160.dp,
                                    surfaceScrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                                    sharedElementKey = key,
                                )
                            } else {
                                PosterCard(
                                    item = item,
                                    imageUrl = "${art.path}.missing",
                                    onClick = { clicks++ },
                                    sharedElementKey = key,
                                    modifier = Modifier.width(120.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        for (dataSaver in listOf(false, true)) {
            blocked.value = dataSaver
            waitForIdle()
            // A previous tap must not supply artwork for this failed request.
            SharedArtworkHandoff.put(item.id, SharedArtworkHandoff.Entry(art.path, coil3.size.Size(64, 36), key))
            onNode(hasClickAction()).performClick()
            assertEquals(null, SharedArtworkHandoff.peek(item.id), "dataSaver=$dataSaver")
        }
        assertEquals(2, clicks)
    }

    @Test
    fun tvPosterClearsPreviousHandoffAndStillNavigates() = runComposeUiTest {
        val item = MediaItem(id = "movie-id", name = "Poster", mediaType = MediaType.MOVIE)
        val key = homeArtworkKey("row", item.id)
        var clicks = 0
        var captured: SharedArtworkHandoff.Entry? = null
        setContent {
            SharedTransitionLayout {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalTvMode provides true,
                ) {
                    AnimatedContent(Unit) {
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            PosterCard(
                                item = item,
                                imageUrl = art.path,
                                onClick = {
                                    captured = SharedArtworkHandoff.peek(item.id)
                                    clicks++
                                },
                                sharedElementKey = key,
                                modifier = Modifier.width(160.dp),
                            )
                        }
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5000) { artworkTop() != null }
        waitForIdle()
        SharedArtworkHandoff.put(
            item.id,
            SharedArtworkHandoff.Entry(art.path, coil3.size.Size(360, 540), key),
        )

        onNode(hasClickAction()).performClick()
        waitForIdle()

        assertEquals(1, clicks)
        assertNull(captured)
        assertNull(SharedArtworkHandoff.peek(item.id))
    }

    @Test
    fun wideMovieToBackdropAndBack() = checkTrip(MediaType.MOVIE, wide = true)

    @Test
    fun wideEpisodeUsesSeriesBackdrop() = checkTrip(MediaType.EPISODE, wide = true)

    @Test
    fun posterWithDuplicateInAnotherSection() = checkTrip(MediaType.MOVIE)

    @Test
    fun episodeWithSeriesPoster() = checkTrip(MediaType.EPISODE)

    @Test
    fun seasonWithMissingPosterUsesLoadedFallback() = checkTrip(MediaType.SEASON)

    @Test
    fun compactBookUsesCover() = checkTrip(MediaType.BOOK)

    @Test
    fun expressivePoster() = checkTrip(MediaType.MOVIE, expressive = true)

    @Test
    fun landscapeRail() = checkTrip(MediaType.MOVIE, landscape = true)

    @Test
    fun reducedMotionSkipsTheHandoff() = checkTrip(MediaType.MOVIE, reduced = true)

    @Test
    fun earlyBackReversesTheOpen() = checkTrip(MediaType.MOVIE, earlyBack = true)

    @Test
    fun nestedDetailRestoresScrolledPosterDuringReturn() = runComposeUiTest {
        val parent = MediaItem(id = "parent", name = "Parent", mediaType = MediaType.MOVIE)
        val child = parent.copy(id = "child", name = "Child poster")
        val opened = mutableStateOf(false)
        val playback = mockk<MediaDetailPlaybackSeams>(relaxed = true)
        val callbacks = DetailContentCallbacks(
            navigation = NavigationCallbacks(onItemClick = { opened.value = true }),
            artwork = ArtworkCallbacks(
                urls = object : ArtworkUrls by ArtworkUrls.EMPTY {
                    override fun poster(item: MediaItem, maxWidth: Int) = if (item == child) art.path else otherArt.path
                },
                getBackdropUrl = { otherArt.path },
            ),
        )
        lateinit var scope: SharedTransitionScope
        setContent {
            val holder = rememberSaveableStateHolder()
            SharedTransitionLayout(Modifier.size(390.dp, 660.dp)) {
                scope = this
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalAdaptiveInfo provides AdaptiveInfo(WindowSizeClass.Compact, false),
                ) {
                    AnimatedContent(opened.value) { nested ->
                        val item = if (nested) child else parent
                        holder.SaveableStateProvider(item.id) {
                            CompositionLocalProvider(
                                LocalAnimatedVisibilityScope provides this,
                                LocalDetailLateEnrichments provides kotlinx.coroutines.flow.emptyFlow(),
                                LocalInitialDetailEnrichments provides DetailLateEnrichments(
                                    relatedItems = if (nested) emptyList() else listOf(child),
                                ),
                            ) {
                                DetailContent(
                                    state = DetailContentState(
                                        core = DetailUiState(detail = MediaDetail(item)),
                                        itemId = item.id,
                                    ),
                                    callbacks = callbacks,
                                    availableStorageProvider = { 0L },
                                    seams = playback,
                                )
                            }
                        }
                    }
                }
            }
        }
        val poster = hasContentDescription(child.name)
        onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(poster)
        onNode(poster).performScrollTo()
        onAllNodes(hasScrollToIndexAction())[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 400f) }
        waitForIdle()
        val start = onNode(poster).fetchSemanticsNode().positionInRoot.y
        mainClock.autoAdvance = false
        onNode(poster).performClick()
        mainClock.advanceTimeBy(64)
        assertTrue(scope.isTransitionActive, "missing nested push")
        mainClock.advanceTimeBy(1500)
        assertFalse(scope.isTransitionActive)
        opened.value = false
        mainClock.advanceTimeBy(64)
        assertTrue(scope.isTransitionActive, "missing nested pop")
        mainClock.advanceTimeBy(1500)
        // The card can still carry the focus scale when the semantics node is sampled.
        assertEquals(start, onNode(poster).fetchSemanticsNode().positionInRoot.y, 3f)
    }

    private fun checkTrip(
        type: MediaType,
        wide: Boolean = false,
        expressive: Boolean = false,
        landscape: Boolean = false,
        reduced: Boolean = false,
        earlyBack: Boolean = false,
    ) = runComposeUiTest {
        val item = MediaItem(
            id = "movie-id",
            name = "A long title that shrinks the compact poster",
            mediaType = type,
            seriesId = if (type == MediaType.EPISODE || type == MediaType.SEASON) "series" else null,
            imageTags = MediaImageTags(backdrop = "tag"),
        )
        val seriesName = "Loaded series"
        val detail = mutableStateOf(false)
        val loaded = mutableStateOf(landscape)
        val playback = mockk<MediaDetailPlaybackSeams>(relaxed = true)
        val callbacks = DetailContentCallbacks(
            artwork = ArtworkCallbacks(
                urls = object : ArtworkUrls by ArtworkUrls.EMPTY {
                    override fun poster(item: MediaItem, maxWidth: Int) =
                        if (type == MediaType.EPISODE) otherArt.path else art.path
                    override fun backdrop(item: MediaItem, maxWidth: Int) = if (wide) art.path else otherArt.path
                },
                getBackdropUrl = { otherArt.path },
            ),
        )
        val key = homeArtworkKey("tapped", item.id)
        val appearance = if (expressive) ThemeVariant.EXPRESSIVE.appearance else ThemeVariant.STANDARD.appearance
        val adaptive = AdaptiveInfo(if (landscape) WindowSizeClass.Expanded else WindowSizeClass.Compact, landscape)
        lateinit var scope: SharedTransitionScope
        setContent {
            val scheme = MaterialTheme.motionScheme
            val frame = if (landscape) Modifier.size(900.dp, 660.dp) else Modifier.size(390.dp, 760.dp)
            SharedTransitionLayout(frame) {
                scope = this
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalThemeAppearance provides appearance,
                    LocalReducedMotion provides reduced,
                    LocalAdaptiveInfo provides adaptive,
                ) {
                    AnimatedContent(detail.value, transitionSpec = {
                        val kind = if (targetState) NavTransitionKind.SHARED_AXIS_PUSH else NavTransitionKind.SHARED_AXIS_POP
                        val nav = kind.toTransition(scheme, appearance.motion.level)
                        nav.enter togetherWith nav.exit
                    }) { showingDetail ->
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            Box(Modifier.fillMaxSize()) {
                                if (showingDetail) {
                                    DetailContent(
                                        state = DetailContentState(
                                            core = DetailUiState(
                                                detail = if (loaded.value) MediaDetail(item.copy(seriesName = seriesName)) else null,
                                            ),
                                            itemId = item.id,
                                        ),
                                        callbacks = callbacks,
                                        availableStorageProvider = { 0L },
                                        seams = playback,
                                    )
                                } else if (wide) {
                                    WideMediaCard(
                                        item = item,
                                        imageUrl = art.path,
                                        backdropUrl = if (type == MediaType.EPISODE) "" else art.path,
                                        onClick = { detail.value = true },
                                        cardWidth = 160.dp,
                                        surfaceScrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                                        modifier = Modifier.align(Alignment.BottomEnd),
                                        sharedElementKey = key,
                                    )
                                } else {
                                    PosterCard(
                                        item = item,
                                        imageUrl = otherArt.path,
                                        onClick = {},
                                        sharedElementKey = homeArtworkKey("other", item.id),
                                        modifier = Modifier.align(Alignment.TopStart).width(100.dp),
                                    )
                                    PosterCard(
                                        item = item,
                                        imageUrl = if (type == MediaType.SEASON) "${art.path}.missing" else art.path,
                                        fallbackUrls = if (type == MediaType.SEASON) listOf(art.path) else emptyList(),
                                        onClick = { detail.value = true },
                                        sharedElementKey = key,
                                        showsItemOwnPoster = type != MediaType.EPISODE,
                                        modifier = Modifier.align(Alignment.BottomEnd).width(120.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5000) { artworkTop() != null }
        waitForIdle()
        val start = requireNotNull(artworkTop())
        if (reduced) {
            SharedArtworkHandoff.put(
                item.id,
                SharedArtworkHandoff.Entry(art.path, coil3.size.Size(360, 540), key),
            )
        }
        mainClock.autoAdvance = false
        onAllNodes(hasClickAction())[if (wide) 0 else 1].performTouchInput { click() }
        mainClock.advanceTimeBy(64)
        assertTrue(detail.value)
        if (reduced) {
            assertEquals(null, SharedArtworkHandoff.peek(item.id))
            assertFalse(scope.isTransitionActive)
            return@runComposeUiTest
        }
        val handoff = requireNotNull(SharedArtworkHandoff.peek(item.id))
        assertEquals(key, handoff.sharedElementKey)
        assertEquals(art.path, handoff.url)
        assertTrue(scope.isTransitionActive, "no shared artwork on push")
        val opening = requireNotNull(artworkTop()) { "empty push" }
        assertTrue(opening in 1 until start, "expected one moving image between home and detail, got $opening")
        loaded.value = true
        mainClock.advanceTimeBy(64)
        assertTrue(scope.isTransitionActive, "loading broke the match")
        if (wide && type == MediaType.EPISODE) {
            assertTrue(onAllNodesWithText(seriesName).fetchSemanticsNodes().isEmpty(), "body mounted during travel")
        }
        if (!earlyBack) {
            mainClock.advanceTimeBy(336)
            assertFalse(scope.isTransitionActive, "artwork still moving after navigation settled")
            if (wide && type == MediaType.EPISODE) {
                assertTrue(onAllNodesWithText(seriesName).fetchSemanticsNodes().isNotEmpty(), "missing detail body")
            }
            if (type != MediaType.EPISODE) {
                assertTrue(requireNotNull(artworkTop()) < opening)
            }
        }

        detail.value = false
        mainClock.advanceTimeBy(96)
        assertTrue(scope.isTransitionActive, "no shared artwork on pop")
        val returning = requireNotNull(artworkTop()) { "empty pop" }
        assertTrue(returning in 1 until start, "expected moving artwork, got $returning")
        mainClock.advanceTimeBy(400)
        assertFalse(scope.isTransitionActive)
        assertEquals(start, artworkTop(), "did not land on the tapped tile")
    }

    private fun ComposeUiTest.artworkTop(): Int? {
        val pixels = onRoot().captureToImage().toPixelMap()
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width step 4) {
                val c = pixels[x, y]
                if (c.red - c.green > 0.35f && c.blue - c.green > 0.35f && c.alpha > 0.35f) return y
            }
        }
        return null
    }
}
