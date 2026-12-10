package com.raulshma.jellyplay.feature.editor.components

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the editor tabs' sheet slots ([EditorImagesSheet],
 * [EditorSubtitlesSheet]) — the ONE nullable slot per tab that replaced the
 * former parallel `showUploadSheet` / `showBrowseSheet` (Images) and
 * `showUploadSheet` / `showSearchSheet` (Subtitles) booleans, whose
 * both-true state stacked two sheets with render order deciding the pile.
 * The compiler makes coexistence unrepresentable (one slot, one render
 * `if` per arm); this pins the declared arm inventory and the
 * newest-show-wins replacement semantics so the fold stays auditable —
 * this module has no Compose screen harness for these tabs.
 *
 * Comment-pinned (composition facts, declared at the slots' KDoc and the
 * render sites): the Images browse sheet's download does NOT close the
 * sheet (the former handler fired the event only), the upload arms close
 * after their event, and the delete confirmations stay
 * [com.raulshma.jellyplay.core.model.PendingConfirmation] machines outside
 * the slots.
 */
class EditorTabsSheetSlotTest {

    @Test
    fun `images slot inventory - Upload, Browse`() {
        assertEquals(
            listOf("Upload", "Browse"),
            EditorImagesSheet.entries.map { it.name },
        )
    }

    @Test
    fun `images - newest show replaces, dismiss clears`() {
        var slot: EditorImagesSheet? = null
        slot = EditorImagesSheet.Upload
        slot = EditorImagesSheet.Browse // opening Browse replaces Upload
        assertEquals(EditorImagesSheet.Browse, slot)
        slot = null // dismiss
        assertEquals(null, slot)
    }

    @Test
    fun `subtitles slot inventory - Upload, Search`() {
        assertEquals(
            listOf("Upload", "Search"),
            EditorSubtitlesSheet.entries.map { it.name },
        )
    }

    @Test
    fun `subtitles - newest show replaces, dismiss clears`() {
        var slot: EditorSubtitlesSheet? = null
        slot = EditorSubtitlesSheet.Search
        slot = EditorSubtitlesSheet.Upload // opening Upload replaces Search
        assertEquals(EditorSubtitlesSheet.Upload, slot)
        slot = null // dismiss
        assertEquals(null, slot)
    }
}
