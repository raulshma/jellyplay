package com.raulshma.jellyplay.feature.player.video.components

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the up-next queue's ONE gate. The queue has two entry points — the
 * control bar's queue button ([PrimaryMediaControls], after Episodes) and the
 * ⋮ menu's "Up next queue" row ([PlayerOverflowMenu]) — and both read the one
 * [SheetControls.queueAvailable] fold. A second hand-rolled
 * `queueItemCount > 0 && !isInSyncPlaySession` at either consumer is the
 * defect this guards against: the two halves drift and one entry point
 * outlives the other. The composition wiring is pinned at the source (the
 * ControllerOwnershipTest / SeekUserInitiatedWiringTest precedent) — the
 * module has no Compose harness for the controls tree.
 *
 * If a reformat trips a regex here, the assertion message names the contract
 * to restore — never delete an assertion to make a reformat pass.
 */
class QueueEntryGateTest {

    private fun moduleSource(relativePath: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var moduleRoot: File? = null
        while (dir != null && moduleRoot == null) {
            if (File(dir, "src/commonMain/kotlin").isDirectory) moduleRoot = dir else dir = dir.parentFile
        }
        assertTrue(moduleRoot != null, "could not locate src/commonMain/kotlin from ${System.getProperty("user.dir")}")
        val file = File(moduleRoot!!, relativePath)
        assertTrue(file.isFile, "source file not found at ${file.path}")
        return file.readText()
    }

    private val controlsSource: String by lazy {
        moduleSource("src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PlayerControls.kt")
    }

    private val primarySource: String by lazy {
        moduleSource("src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PrimaryMediaControls.kt")
    }

    private val overflowSource: String by lazy {
        moduleSource("src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/PlayerOverflowMenu.kt")
    }

    private val armsSource: String by lazy {
        moduleSource("src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/VideoPlayerScreenControlArms.kt")
    }

    private fun assertMatchesIn(source: String, regex: Regex, what: String) {
        assertTrue(regex.containsMatchIn(source), "queue gate wiring drifted: $what")
    }

    @Test
    fun `gate - a loaded queue outside a SyncPlay session is available`() {
        assertTrue(SheetControls(queueItemCount = 1).queueAvailable)
        assertTrue(SheetControls(queueItemCount = 12, onQueueClick = {}).queueAvailable)
    }

    @Test
    fun `gate - an empty queue stays closed`() {
        assertFalse(SheetControls().queueAvailable)
        assertFalse(SheetControls(queueItemCount = 0, isInSyncPlaySession = false).queueAvailable)
    }

    @Test
    fun `gate - a SyncPlay group session owns the order`() {
        // The group's server-side queue replaces the manual one: a loaded
        // queue stays closed, on both entry points at once.
        assertFalse(SheetControls(queueItemCount = 5, isInSyncPlaySession = true).queueAvailable)
    }

    @Test
    fun `one fold - both entry points read the shared verdict and neither re-derives it`() {
        assertMatchesIn(
            controlsSource,
            Regex("""queueAvailable = sheets\.queueAvailable,"""),
            "the control bar's queue button must take the shared gate's verdict (SheetControls.queueAvailable)",
        )
        assertMatchesIn(
            controlsSource,
            Regex("""queueVisible = sheets\.queueAvailable,"""),
            "the ⋮ menu's queue row must take the same shared verdict (SheetControls.queueAvailable)",
        )
        val handFold = Regex("""queueItemCount > 0 && !isInSyncPlaySession""")
        assertFalse(
            handFold.containsMatchIn(primarySource),
            "queue gate wiring drifted: the queue button must not hand-fold the gate — read queueAvailable",
        )
        assertFalse(
            handFold.containsMatchIn(overflowSource),
            "queue gate wiring drifted: the ⋮ row must not hand-fold the gate — read queueVisible",
        )
        assertMatchesIn(
            overflowSource,
            Regex("""if \(queueVisible\) \{\s*OverflowMenuItem\(\s*icon = Tabler\.Outline\.ListDetails,"""),
            "the ⋮ row renders behind queueVisible alone",
        )
        assertMatchesIn(
            primarySource,
            Regex("""if \(queueAvailable\) \{\s*PlayerIconButton\(\s*icon = Tabler\.Outline\.Playlist,"""),
            "the queue button renders behind queueAvailable alone, with the Playlist glyph",
        )
    }

    @Test
    fun `placement - the queue button sits after Episodes`() {
        val episodes = primarySource.indexOf("Tabler.Outline.ListNumbers")
        val queue = primarySource.indexOf("Tabler.Outline.Playlist")
        val syncPlay = primarySource.indexOf("if (isInSyncPlaySession) {")
        assertTrue(episodes >= 0 && queue >= 0 && syncPlay >= 0, "queue button placement drifted: a sibling moved")
        assertTrue(episodes < queue && queue < syncPlay, "queue button placement drifted: it renders after Episodes, before SyncPlay")
    }

    @Test
    fun `same sheet - both entry points open the queue through one arm`() {
        // The button rides sheets.onQueueClick directly; the ⋮ row adds only
        // its own dismiss in front of the very same opener.
        assertMatchesIn(controlsSource, Regex("""onQueueClick = sheets\.onQueueClick,"""), "the queue button must reuse the ⋮ row's opener")
        assertMatchesIn(
            controlsSource,
            Regex("""onQueueClick = \{\s*showOverflow = false\s*sheets\.onQueueClick\(\)\s*\},"""),
            "the ⋮ row dismisses the menu, then calls the same opener",
        )
        assertMatchesIn(armsSource, Regex("""onQueueClick = \{ openSheet\(PlayerSheet\.Queue\) \},"""), "the shared opener opens the queue sheet")
    }

    @Test
    fun `label parity - the button's description is the ⋮ row's label`() {
        val label = Regex("""stringResource\(Res\.string\.player_video_queue_open, queueItemCount\)""")
        assertMatchesIn(primarySource, label, "the queue button's content description must carry the count through player_video_queue_open")
        assertMatchesIn(overflowSource, label, "the ⋮ row's label must stay player_video_queue_open with the count")
    }
}
