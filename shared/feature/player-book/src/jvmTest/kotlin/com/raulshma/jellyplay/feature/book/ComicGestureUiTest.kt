package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.dp
import kotlin.test.assertTrue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.raulshma.jellyplay.core.datastore.reader.ComicOptions
import com.raulshma.jellyplay.core.datastore.reader.PageRail
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.ReaderSlice
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class ComicGestureUiTest {
    @Test
    fun longPressDoesNotTurnThePageAndVerticalRailConsumesTaps() = runComposeUiTest {
        val profile = resolveEffectiveComicProfile(
            ReaderSlice(
                comicMode = ComicReadingMode.PAGED_LTR,
                comicOptions = ComicOptions(rails = mapOf(ComicReadingMode.PAGED_LTR to PageRail.RIGHT)),
            ), null, null, null, null, null, false,
        )
        var page = 0
        var actions = 0
        var controls = false
        setContent {
            MaterialTheme {
                Box(
                    Modifier.fillMaxSize().testTag("reader").readerTapZones(
                        direction = ReadingDirection.LTR,
                        onForward = { page++ },
                        onBackward = { page-- },
                        onToggleControls = { controls = true },
                        preset = TapZonePreset.SIDES,
                        onLongPress = { actions++ },
                    ),
                ) {
                    ComicOverlays(profile, true, 0, 11, 0) { page = it }
                }
            }
        }
        onNodeWithTag("reader").performTouchInput { longClick(Offset(width * 0.8f, center.y)) }
        assertEquals(1, actions)
        assertEquals(0, page)
        onNodeWithTag("reader").performTouchInput { click(Offset(width - 2f, center.y)) }
        assertEquals(5, page)
        assertFalse(controls)
        onNodeWithTag("reader").performTouchInput { click(Offset(4f, center.y)) }
        assertEquals(4, page)
    }

    @Test
    fun zoomedStripCanScrollToTheLastPixelOfASinglePage() = runComposeUiTest {
        val list = LazyListState()
        val zoom = mutableIntStateOf(0)
        setContent {
            MaterialTheme {
                WebtoonZoomContainer(
                    doubleTapZoomToken = zoom.intValue,
                    disableZoomOut = false,
                    zoomMillis = 0,
                    modifier = Modifier.size(200.dp),
                ) {
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        item { Box(Modifier.size(200.dp)) }
                    }
                }
            }
        }
        waitForIdle()
        val fullHeight = list.layoutInfo.viewportSize.height
        assertTrue(fullHeight > 0)
        assertFalse(list.canScrollForward)
        runOnIdle { zoom.intValue++ }
        waitForIdle()
        runOnIdle {
            val viewport = list.layoutInfo.viewportSize.height
            assertEquals(fullHeight / 2, viewport)
            assertTrue(list.canScrollForward)
            list.dispatchRawDelta(fullHeight.toFloat())
            assertFalse(list.canScrollForward)
            assertEquals(fullHeight, list.firstVisibleItemScrollOffset + viewport)
        }
    }

    @Test
    fun touchingDuringAutoTurnStopsWithoutPaging() = runComposeUiTest {
        val sheets = ReaderSheetStack().apply { autoTurning = true }
        var taps = 0
        setContent {
            Box(Modifier.fillMaxSize().comicTouch(sheets, 0) {}) {
                Box(
                    Modifier.fillMaxSize().testTag("reader").readerTapZones(
                        ReadingDirection.LTR, { taps++ }, { taps++ }, { taps++ },
                    ),
                )
            }
        }
        onNodeWithTag("reader").performTouchInput { click(center) }
        assertFalse(sheets.autoTurning)
        assertEquals(0, taps)
        onNodeWithTag("reader").performTouchInput { click(center) }
        assertEquals(1, taps)
    }
}
