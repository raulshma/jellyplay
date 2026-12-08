package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.data.playback.PipAction
import com.raulshma.jellyplay.core.data.playback.PipTransport
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.model.PlayerAction
import com.raulshma.jellyplay.core.model.PlayerInputDefaults
import com.raulshma.jellyplay.feature.player.video.chrome.PlayerChromeController
import com.raulshma.jellyplay.feature.player.video.engine.EnginePlaybackState
import com.raulshma.jellyplay.feature.player.video.state.GestureSeekController
import com.raulshma.jellyplay.feature.player.video.state.PlayerActionExecutor
import com.raulshma.jellyplay.feature.player.video.state.SeekHistoryStack
import com.sun.jna.Pointer
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeekHistoryAndDiscreteActionsTest {

    @Test
    fun `SeekHistoryStack records meaningful jumps, dedupes near origins, pops in LIFO, and clears on item change`() {
        val stack = SeekHistoryStack(minJumpDeltaMs = 2_000L, dedupeWindowMs = 1_500L, maxEntries = 3)
        assertNull(stack.lastPositionMs.value)

        // Small jump ignored (frame step)
        stack.recordSeek("item-1", fromMs = 10_000L, toMs = 10_042L)
        assertNull(stack.lastPositionMs.value)

        // Meaningful jump recorded
        stack.recordSeek("item-1", fromMs = 10_000L, toMs = 40_000L)
        assertEquals(10_000L, stack.lastPositionMs.value)

        // Rapid jump from nearly identical origin collapsed
        stack.recordSeek("item-1", fromMs = 10_500L, toMs = 60_000L)
        assertEquals(10_000L, stack.lastPositionMs.value)

        // Additional jumps respect maxEntries = 3
        stack.recordSeek("item-1", fromMs = 40_000L, toMs = 90_000L)
        stack.recordSeek("item-1", fromMs = 90_000L, toMs = 120_000L)
        stack.recordSeek("item-1", fromMs = 120_000L, toMs = 180_000L)
        assertEquals(120_000L, stack.pop("item-1"))
        assertEquals(90_000L, stack.pop("item-1"))
        assertEquals(40_000L, stack.pop("item-1"))
        assertNull(stack.pop("item-1"))

        // Item change resets history automatically
        stack.recordSeek("item-1", fromMs = 5_000L, toMs = 25_000L)
        assertEquals(5_000L, stack.lastPositionMs.value)
        assertNull(stack.pop("item-2"))
        assertNull(stack.lastPositionMs.value)
    }

    @Test
    fun `PlayerActionExecutor executes all Wave 1_2 discrete actions`() {
        val events = mutableListOf<VideoPlayerUiEvent>()
        val frameSteps = mutableListOf<Pair<Int, Float?>>()
        val percentJumps = mutableListOf<Int>()
        var jumpBackCalled = 0
        var subtitleCycled = 0
        var audioCycled = 0
        var subMenuOpened = 0
        var audioMenuOpened = 0
        var activeSeg: MediaSegment? = MediaSegment(
            id = "seg-1",
            itemId = "item-1",
            type = MediaSegmentType.INTRO,
            startTicks = 100_000_000L,
            endTicks = 600_000_000L,
        )

        val chrome = mockk<PlayerChromeController>(relaxed = true)
        val executor = PlayerActionExecutor(
            getInputMap = { PlayerInputDefaults.defaultMap() },
            chrome = chrome,
            getIsPlaying = { true },
            getPlaybackSpeed = { 1f },
            getSubtitleOffsetMs = { 0L },
            getSupportsAudioDelay = { false },
            getAudioDelayMs = { 0L },
            getSeekStepMs = { 10_000L },
            getHasNextEpisode = { false },
            getHasPreviousEpisode = { false },
            getCurrentPositionMs = { 10_000L },
            getDurationMs = { 100_000L },
            onSeekCommit = {},
            doTogglePlayPause = {},
            doPlay = {},
            doPause = {},
            toggleOrientation = {},
            streamVolumeAdjuster = {},
            setAudioDelay = {},
            onUiEvent = { events += it },
            doSeekForward = {},
            doSeekBack = {},
            setShowDelayOverlay = {},
            onBack = {},
            onScreenshotClick = {},
            performConfirmHaptic = {},
            onUserInteraction = {},
            gestureController = mockk<GestureSeekController>(relaxed = true),
            getVideoFrameRate = { 23.976f },
            getActiveSegment = { activeSeg },
            doFrameStep = { dir, fps -> frameSteps += (dir to fps); true },
            doJumpLastPosition = { jumpBackCalled++; true },
            doJumpPercent = { pct -> percentJumps += pct; true },
            doCycleSubtitleTrack = { subtitleCycled++ },
            doCycleAudioTrack = { audioCycled++ },
            onOpenSubtitleMenu = { subMenuOpened++ },
            onOpenAudioMenu = { audioMenuOpened++ },
        )

        assertTrue(executor.executeAction(PlayerAction.FRAME_STEP_BACK))
        assertTrue(executor.executeAction(PlayerAction.FRAME_STEP_FORWARD))
        assertEquals(listOf<Pair<Int, Float?>>(-1 to 23.976f, 1 to 23.976f), frameSteps)

        assertTrue(executor.executeAction(PlayerAction.JUMP_LAST_POSITION))
        assertEquals(1, jumpBackCalled)

        assertTrue(executor.executeAction(PlayerAction.JUMP_PERCENT_0))
        assertTrue(executor.executeAction(PlayerAction.JUMP_PERCENT_5))
        assertTrue(executor.executeAction(PlayerAction.JUMP_PERCENT_9))
        assertEquals(listOf(0, 50, 90), percentJumps)

        assertTrue(executor.executeAction(PlayerAction.SKIP_ACTIVE_SEGMENT))
        assertEquals(listOf<VideoPlayerUiEvent>(VideoPlayerUiEvent.SkipSegment(activeSeg!!)), events)

        activeSeg = null
        assertFalse(executor.executeAction(PlayerAction.SKIP_ACTIVE_SEGMENT))

        assertTrue(executor.executeAction(PlayerAction.CYCLE_SUBTITLE_TRACK))
        assertTrue(executor.executeAction(PlayerAction.CYCLE_AUDIO_TRACK))
        assertTrue(executor.executeAction(PlayerAction.OPEN_SUBTITLE_MENU))
        assertTrue(executor.executeAction(PlayerAction.OPEN_AUDIO_MENU))
        assertEquals(1, subtitleCycled)
        assertEquals(1, audioCycled)
        assertEquals(1, subMenuOpened)
        assertEquals(1, audioMenuOpened)
    }

    @Test
    fun `DesktopPipController handles manual entry, auto focus-loss entry, transport actions, and dismiss`() {
        val controller = DesktopPipController()
        val fakeSurface = object : SoftwareFrameVideoSurface {
            override fun pullFrame(target: Pointer, widthPx: Int, heightPx: Int, strideBytes: Long): Boolean = false
            override val lastFrameTimestampMs: Long = 0L
        }
        val binding = DesktopPipSurfaceBinding(
            surface = fakeSurface,
            playingFlow = MutableStateFlow(true),
            playbackStateFlow = MutableStateFlow(EnginePlaybackState.READY),
        )
        val receivedActions = mutableListOf<PipAction>()
        var restoreCalls = 0
        controller.pipTransport = PipTransport { receivedActions += it }
        controller.setRestoreMainWindowHandler { restoreCalls++ }

        // Cannot enter PiP without an attached software surface
        assertFalse(controller.enterPip())

        controller.registerSurface(binding)
        controller.setPlaying(true)
        controller.setPipAspectRatio(21 to 9)
        assertEquals(21f / 9f, controller.aspectRatio.value)

        // Auto-enter on focus loss stays inert when opt-in pref is off
        controller.onMainWindowFocusLost(isMinimized = false)
        assertFalse(controller.isInPipMode.value)

        // Opt-in enabled: focus loss enters PiP and regaining focus exits automatically
        controller.setAutoEnterOnFocusLoss(true)
        controller.onMainWindowFocusLost(isMinimized = false)
        assertTrue(controller.isInPipMode.value)
        controller.onMainWindowFocusGained()
        assertFalse(controller.isInPipMode.value)
        assertEquals(0, restoreCalls)

        // Manual entry survives main-window focus gained until explicit exitPip
        assertTrue(controller.enterPip(automatic = false))
        controller.onMainWindowFocusGained()
        assertTrue(controller.isInPipMode.value)
        controller.dispatchAction(PipAction.PAUSE)
        assertEquals(listOf(PipAction.PAUSE), receivedActions)
        controller.exitPip(restoreMainWindow = true)
        assertFalse(controller.isInPipMode.value)
        assertEquals(1, restoreCalls)

        // Dismiss raises pipDismissed latch
        assertTrue(controller.enterPip(automatic = false))
        controller.dismissPip()
        assertFalse(controller.isInPipMode.value)
        assertTrue(controller.pipDismissed.value)
    }
}
