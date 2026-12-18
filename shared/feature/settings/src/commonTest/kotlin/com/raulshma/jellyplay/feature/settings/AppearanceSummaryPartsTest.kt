package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.model.ContrastLevel
import com.raulshma.jellyplay.core.model.SettingsScreenPreferences
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The appearance landing-summary fold is pure common logic (ADR-0006 rule 1):
 * it reads only commonMain models and folds, unlike the playback fold's
 * platform-default capability seam that keeps SettingsSummariesTest in jvmTest.
 */
class AppearanceSummaryPartsTest {

    @Test
    fun `appearance variant leads off-standard and inert tokens drop out`() {
        // Synthwave is dark-locked and ignores Dynamic/OLED/Contrast: the hub
        // subtitle names the variant only, never the inert stored prefs.
        val synthwave = SettingsScreenPreferences(
            themeVariant = "synthwave",
            dynamicTheming = true,
            oledMode = true,
            contrastLevel = ContrastLevel.HIGH,
        )
        assertEquals("Synthwave", renderSummary(appearanceSummaryParts(synthwave)))
    }

    @Test
    fun `appearance monochrome forced oled still surfaces`() {
        val monochrome = SettingsScreenPreferences(
            themeVariant = "monochrome",
            dynamicTheming = false,
            oledMode = false,
        )
        assertEquals("Monochrome, settings_oled_token", renderSummary(appearanceSummaryParts(monochrome)))
    }
}
