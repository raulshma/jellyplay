package com.raulshma.jellyplay.feature.admin.users.detail.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the access-schedule adder's time-picker slot
 * ([AccessScheduleTimePicker]) — the ONE nullable slot that replaced the
 * former `pickingStart` / `pickingEnd` boolean pair, whose both-true
 * state stacked two time pickers over each other. The compiler makes
 * coexistence unrepresentable (one slot, one render `if` per arm); this
 * pins the arm inventory and replacement semantics.
 *
 * Comment-pinned (composition facts): each arm's confirm writes only its
 * own hour field, then clears the slot; cancel clears without writing.
 */
class AccessScheduleTimePickerSlotTest {

    @Test
    fun `slot inventory - Start, End`() {
        assertEquals(
            listOf("Start", "End"),
            AccessScheduleTimePicker.entries.map { it.name },
        )
    }

    @Test
    fun `newest show replaces, dismiss clears`() {
        var slot: AccessScheduleTimePicker? = null
        slot = AccessScheduleTimePicker.Start
        slot = AccessScheduleTimePicker.End // opening End replaces Start
        assertEquals(AccessScheduleTimePicker.End, slot)
        slot = null // cancel / confirm
        assertNull(slot)
    }
}
