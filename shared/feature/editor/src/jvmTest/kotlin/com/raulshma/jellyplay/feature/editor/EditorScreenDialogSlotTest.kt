package com.raulshma.jellyplay.feature.editor

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the editor screen's ONE saveable dialog slot
 * ([EditorScreenDialog] + [EditorScreenDialogSaver]) — the former
 * `showDiscardDialog` + `showRefreshSheet` pair of `rememberSaveable`
 * booleans, whose both-true state stacked the discard dialog over the
 * refresh sheet. The enum has exactly three arms (the booleans had a
 * fourth, illegal, combination), and the saver pins the process-death
 * round-trip the booleans got from auto-saver: every arm saves to its
 * ordinal and restores back, and an out-of-range ordinal (a removed arm
 * across a death boundary) degrades to None instead of crashing.
 *
 * Comment-pinned (composition facts): the slot resets per item via the
 * `rememberSaveable(itemId)` key exactly as the booleans did; the discard
 * dialog's Save choice clears the slot BEFORE dispatching SaveMetadata
 * (a dialog must never outlive its command); the back handler arms only
 * when the slot is not already Discard.
 */
class EditorScreenDialogSlotTest {

    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    @Test
    fun `slot inventory - None, Discard, RefreshMetadata`() {
        assertEquals(
            listOf("None", "Discard", "RefreshMetadata"),
            EditorScreenDialog.entries.map { it.name },
        )
    }

    @Test
    fun `every arm round-trips through the saver`() {
        for (arm in EditorScreenDialog.entries) {
            val holder = androidx.compose.runtime.mutableStateOf(arm)
            val saved = EditorScreenDialogSaver.run { with(scope) { save(holder) } }
            assertEquals(arm.ordinal, saved, "save($arm) must be its ordinal")
            assertEquals(arm, EditorScreenDialogSaver.restore(saved as Int)?.value, "restore must return $arm")
        }
    }

    @Test
    fun `an out-of-range ordinal degrades to None instead of crashing the restore`() {
        assertEquals(EditorScreenDialog.None, EditorScreenDialogSaver.restore(99)?.value)
        assertEquals(EditorScreenDialog.None, EditorScreenDialogSaver.restore(-1)?.value)
    }
}
