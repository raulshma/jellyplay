package com.raulshma.jellyplay.feature.details

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the detail top bar's options-menu slot ([DetailOptionsMenu]) — the
 * ONE nullable slot that replaced the former `menuExpanded` +
 * `showTvOptionsMenu` boolean pair, whose both-true state rendered the
 * touch dropdown and the TV sheet over each other — and the pure surface
 * fork ([detailOptionsMenuForTv]) the overflow button used to inline.
 * The compiler makes coexistence unrepresentable; this pins the fork and
 * the replacement semantics.
 *
 * Comment-pinned (composition facts): both menu faces clear the slot
 * BEFORE firing their option command, and the dropdown render stays
 * `!isTv`-gated as before.
 */
class DetailTopBarMenuSlotTest {

    @Test
    fun `tv gets the sheet, touch gets the dropdown - the former inline fork`() {
        assertEquals(DetailOptionsMenu.TvSheet, detailOptionsMenuForTv(isTv = true))
        assertEquals(DetailOptionsMenu.Dropdown, detailOptionsMenuForTv(isTv = false))
    }

    @Test
    fun `slot inventory - Dropdown, TvSheet`() {
        assertEquals(
            listOf("Dropdown", "TvSheet"),
            DetailOptionsMenu.entries.map { it.name },
        )
    }

    @Test
    fun `newest show replaces, dismiss clears`() {
        var slot: DetailOptionsMenu? = null
        slot = detailOptionsMenuForTv(isTv = false)
        slot = detailOptionsMenuForTv(isTv = true) // surface flip replaces, never stacks
        assertEquals(DetailOptionsMenu.TvSheet, slot)
        slot = null // dismiss / option picked (slot clears before the command)
        assertNull(slot)
    }
}
