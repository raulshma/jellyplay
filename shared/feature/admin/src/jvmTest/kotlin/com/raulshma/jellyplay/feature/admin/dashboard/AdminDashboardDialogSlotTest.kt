package com.raulshma.jellyplay.feature.admin.dashboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the admin dashboard's dialog slot ([AdminDashboardDialog]) and the
 * broadcast composer's send phase ([BroadcastPhase] via
 * [BroadcastComposerRules]) — the former three parallel `show*` booleans
 * plus the `isBroadcasting`/`broadcastFailed` pair, whose illegal
 * combinations (two dialogs stacked; Sending && Failed) the slot and the
 * phase now make unrepresentable. Behavior pins are the former sites'
 * observable outcomes, preserved verbatim:
 *
 *  - dismissal is refused exactly while Sending (the former `!isBroadcasting`
 *    Cancel/scrim gate), and a landed dismissal clears the failure banner
 *    while the draft fields (screen-level remembers) survive;
 *  - editing any field clears a Failed banner back to Idle, and is a no-op
 *    on Idle;
 *  - confirm enters Sending from Idle or Failed, and a re-press in flight
 *    cannot double-send;
 *  - a failed send lands Failed (dialog stays over its error line), and a
 *    failure settling outside Sending changes nothing.
 *
 * Comment-pinned (composition facts): Restart/Shutdown clear the slot
 * BEFORE their VM command fires; broadcast success clears the slot and the
 * draft and posts the bus message; the stop-session confirmation stays
 * VM-owned outside the slot.
 */
class AdminDashboardDialogSlotTest {

    // ── slot inventory ──

    @Test
    fun `slot inventory - Restart, Shutdown, Broadcast`() {
        assertEquals(
            listOf("Restart", "Shutdown", "Broadcast"),
            AdminDashboardDialog.entries.map { it.name },
        )
    }

    @Test
    fun `newest show replaces - one slot, no stacking`() {
        var slot: AdminDashboardDialog? = null
        slot = AdminDashboardDialog.Restart
        slot = AdminDashboardDialog.Broadcast // opening Broadcast replaces Restart
        assertEquals(AdminDashboardDialog.Broadcast, slot)
        slot = AdminDashboardDialog.Shutdown
        assertEquals(AdminDashboardDialog.Shutdown, slot)
        slot = null // dismiss
        assertEquals(null, slot)
    }

    // ── broadcast phase ──

    @Test
    fun `dismissal is refused exactly while Sending`() {
        assertFalse(BroadcastComposerRules.canDismiss(BroadcastPhase.Sending))
        assertTrue(BroadcastComposerRules.canDismiss(BroadcastPhase.Idle))
        assertTrue(
            BroadcastComposerRules.canDismiss(BroadcastPhase.Failed),
            "a Failed retry face dismisses again",
        )
    }

    @Test
    fun `a landed dismissal resets the banner - a refused one changes nothing`() {
        assertEquals(BroadcastPhase.Idle, BroadcastComposerRules.onDismissed(BroadcastPhase.Failed))
        assertEquals(BroadcastPhase.Idle, BroadcastComposerRules.onDismissed(BroadcastPhase.Idle))
        assertEquals(
            BroadcastPhase.Sending,
            BroadcastComposerRules.onDismissed(BroadcastPhase.Sending),
            "the in-flight send keeps its phase when dismissal is refused",
        )
    }

    @Test
    fun `editing clears a failure banner - Idle stays Idle`() {
        assertEquals(BroadcastPhase.Idle, BroadcastComposerRules.onEdited(BroadcastPhase.Failed))
        assertEquals(BroadcastPhase.Idle, BroadcastComposerRules.onEdited(BroadcastPhase.Idle))
        assertEquals(
            BroadcastPhase.Sending,
            BroadcastComposerRules.onEdited(BroadcastPhase.Sending),
            "fields are disabled in flight - the rule is a defensive no-op",
        )
    }

    @Test
    fun `confirm enters Sending from Idle and Failed - never twice`() {
        assertEquals(BroadcastPhase.Sending, BroadcastComposerRules.onConfirmStarted(BroadcastPhase.Idle))
        assertEquals(BroadcastPhase.Sending, BroadcastComposerRules.onConfirmStarted(BroadcastPhase.Failed))
        assertEquals(
            BroadcastPhase.Sending,
            BroadcastComposerRules.onConfirmStarted(BroadcastPhase.Sending),
        )
    }

    @Test
    fun `a failed send lands Failed - only from Sending`() {
        assertEquals(BroadcastPhase.Failed, BroadcastComposerRules.onSendFailed(BroadcastPhase.Sending))
        assertEquals(BroadcastPhase.Idle, BroadcastComposerRules.onSendFailed(BroadcastPhase.Idle))
        assertEquals(BroadcastPhase.Failed, BroadcastComposerRules.onSendFailed(BroadcastPhase.Failed))
    }

    @Test
    fun `phase inventory - Idle, Sending, Failed`() {
        assertEquals(
            listOf("Idle", "Sending", "Failed"),
            BroadcastPhase.entries.map { it.name },
        )
    }
}
