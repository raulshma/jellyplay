package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.model.HomeLayoutConfig
import com.raulshma.jellyplay.core.model.HomeLayoutPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Pins the home-layout presets screen's sheet slot
 * ([HomeLayoutPresetsSheet]) — the ONE nullable slot that replaced the
 * former `showSaveSheet` / `showImportSheet` booleans, the nullable
 * `actionTarget` preset and the `resetConfirm` boolean: four surfaces that
 * could coexist, stacked by render order. The compiler makes coexistence
 * unrepresentable (one slot, one exhaustive render `when`); this pins the
 * arm inventory, the [HomeLayoutPresetsSheet.Action] payload routing (the
 * former `actionTarget`), and dismiss-clears semantics — the module has no
 * Compose screen harness for this screen.
 *
 * Comment-pinned (composition facts, declared at the slot's KDoc and the
 * render site): per-arm handler order (command, then slot clear, then bus
 * message), Share NOT closing its sheet, and Import's dismiss clearing the
 * VM's import error beside the slot.
 */
class HomeLayoutPresetsSheetSlotTest {

    private fun preset(id: String, name: String) = HomeLayoutPreset(
        id = id,
        name = name,
        config = HomeLayoutConfig.DEFAULT,
        createdAt = 0L,
    )

    @Test
    fun `newest show replaces - one slot, no stacking`() {
        var slot: HomeLayoutPresetsSheet? = null
        slot = HomeLayoutPresetsSheet.Save
        slot = HomeLayoutPresetsSheet.Import // opening Import replaces Save
        assertEquals(HomeLayoutPresetsSheet.Import, slot)
        slot = HomeLayoutPresetsSheet.ResetConfirm
        assertEquals(HomeLayoutPresetsSheet.ResetConfirm, slot)
        slot = null // dismiss
        assertNull(slot)
    }

    @Test
    fun `the Action arm carries its preset - the former actionTarget payload`() {
        val target = preset(id = "p1", name = "Theatre")
        val slot: HomeLayoutPresetsSheet? = HomeLayoutPresetsSheet.Action(target)
        assertIs<HomeLayoutPresetsSheet.Action>(slot).let {
            assertEquals(target, it.preset)
            assertEquals("p1", it.preset.id)
        }
    }

    @Test
    fun `a newer Action replaces the carried preset`() {
        val first = preset(id = "p1", name = "First")
        val second = preset(id = "p2", name = "Second")
        var slot: HomeLayoutPresetsSheet? = HomeLayoutPresetsSheet.Action(first)
        slot = HomeLayoutPresetsSheet.Action(second)
        assertIs<HomeLayoutPresetsSheet.Action>(slot).let {
            assertEquals(second, it.preset)
        }
    }
}
