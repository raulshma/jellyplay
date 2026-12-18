package com.raulshma.jellyplay.core.ui.components.seerr

import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowRight
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Refresh
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaStatus
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_available
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_pending
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_processing
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_collection_status_requested
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the Seerr card's status-corner presentation table — the card-badge
 * counterpart of the requests feature's `requestStatusPresentation` and the
 * Seerr detail screen's action-button `when`. The drift this pins closed:
 * the card used to merge PROCESSING into "pending" and render an in-flight
 * download under the pending glyph/color; PROCESSING now renders as its own
 * state (info blue), consistent with both other status tables.
 */
class SeerrStatusBadgePresentationTest {

    @Test
    fun `available and partially available render the available check`() {
        for (status in listOf(SeerrMediaStatus.AVAILABLE, SeerrMediaStatus.PARTIALLY_AVAILABLE)) {
            assertEquals(
                SeerrStatusBadgePresentation(Tabler.Outline.Check, StatusColors.available, Res.string.core_ui_seerr_collection_status_available),
                seerrStatusBadgePresentation(status, hasRequest = false),
            )
            assertEquals(
                SeerrStatusBadgePresentation(Tabler.Outline.Check, StatusColors.available, Res.string.core_ui_seerr_collection_status_available),
                seerrStatusBadgePresentation(status, hasRequest = true),
            )
        }
    }

    @Test
    fun `processing renders its own in-flight state, not pending`() {
        assertEquals(
            SeerrStatusBadgePresentation(Tabler.Outline.Refresh, StatusColors.info, Res.string.core_ui_seerr_collection_status_processing),
            seerrStatusBadgePresentation(SeerrMediaStatus.PROCESSING, hasRequest = false),
        )
        assertEquals(
            SeerrStatusBadgePresentation(Tabler.Outline.Refresh, StatusColors.info, Res.string.core_ui_seerr_collection_status_processing),
            seerrStatusBadgePresentation(SeerrMediaStatus.PROCESSING, hasRequest = true),
        )
    }

    @Test
    fun `pending renders the pending clock`() {
        assertEquals(
            SeerrStatusBadgePresentation(Tabler.Outline.Clock, StatusColors.pending, Res.string.core_ui_seerr_collection_status_pending),
            seerrStatusBadgePresentation(SeerrMediaStatus.PENDING, hasRequest = false),
        )
    }

    @Test
    fun `a request entry without a recognizable status renders requested`() {
        assertEquals(
            SeerrStatusBadgePresentation(Tabler.Outline.ArrowRight, StatusColors.requested, Res.string.core_ui_seerr_collection_status_requested),
            seerrStatusBadgePresentation(SeerrMediaStatus.UNKNOWN, hasRequest = true),
        )
        assertEquals(
            SeerrStatusBadgePresentation(Tabler.Outline.ArrowRight, StatusColors.requested, Res.string.core_ui_seerr_collection_status_requested),
            seerrStatusBadgePresentation(SeerrMediaStatus.DELETED, hasRequest = true),
        )
    }

    @Test
    fun `nothing renders without an available or requested state`() {
        assertEquals(
            SeerrStatusBadgePresentation(null, Color.Transparent, null),
            seerrStatusBadgePresentation(SeerrMediaStatus.UNKNOWN, hasRequest = false),
        )
        assertEquals(
            SeerrStatusBadgePresentation(null, Color.Transparent, null),
            seerrStatusBadgePresentation(SeerrMediaStatus.DELETED, hasRequest = false),
        )
    }
}
