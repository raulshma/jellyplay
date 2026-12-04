package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.StreamType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins [buildDetailStreamPickerOptions] — the detail screen Audio / Subtitle
 * picker's pure row builder:
 *  - Audio omits the synthetic "Default" row when real streams exist (#239).
 *  - Subtitle "Off" does not carry `isDefault = true`.
 *  - Server `displayTitle` `"English - Default - ..."` strips redundant
 *    `Default` text when paired with the inline Default badge.
 *  - Effective active track (or Off) is highlighted even when no manual
 *    override has been tapped yet.
 */
class MediaStreamPickerOptionsTest {

    private fun audioStream(
        index: Int,
        displayTitle: String,
        isDefault: Boolean = false,
    ) = MediaStream(
        index = index,
        type = StreamType.AUDIO,
        displayTitle = displayTitle,
        isDefault = isDefault,
    )

    private fun subtitleStream(
        index: Int,
        displayTitle: String,
        isDefault: Boolean = false,
    ) = MediaStream(
        index = index,
        type = StreamType.SUBTITLE,
        displayTitle = displayTitle,
        isDefault = isDefault,
    )

    @Test
    fun `audio picker omits synthetic Default row when real streams exist and highlights active track`() {
        val options = buildDetailStreamPickerOptions(
            pickerType = StreamPickerType.AUDIO,
            streams = listOf(
                audioStream(1, "English - Stereo - Default", isDefault = true),
                audioStream(2, "Japanese - 5.1", isDefault = false),
            ),
            explicitSelectedIndex = null,
            effectiveActiveIndex = 1,
            autoLabel = "Auto",
            defaultLabel = "Default",
            offLabel = "Off",
            trackFallbackFormat = "Audio %d",
        )

        assertEquals(2, options.size)
        assertTrue(options.none { it.index == -1 })
        assertEquals("English - Stereo", options[0].label)
        assertTrue(options[0].isDefault)
        assertTrue(options[0].isSelected)
        assertEquals("Japanese - 5.1", options[1].label)
        assertFalse(options[1].isDefault)
        assertFalse(options[1].isSelected)
    }

    @Test
    fun `audio picker prepends Auto row only when an explicit override is active`() {
        val options = buildDetailStreamPickerOptions(
            pickerType = StreamPickerType.AUDIO,
            streams = listOf(
                audioStream(1, "English - Stereo - Default", isDefault = true),
                audioStream(2, "Japanese - 5.1", isDefault = false),
            ),
            explicitSelectedIndex = 2,
            effectiveActiveIndex = 2,
            autoLabel = "Auto",
            defaultLabel = "Default",
            offLabel = "Off",
            trackFallbackFormat = "Audio %d",
        )

        assertEquals(3, options.size)
        assertEquals(null, options[0].index)
        assertEquals("Auto", options[0].label)
        assertFalse(options[0].isSelected)
        assertFalse(options[0].isDefault)
        assertTrue(options[2].isSelected)
    }

    @Test
    fun `audio picker falls back to a single non-badged Default row when no streams exist`() {
        val options = buildDetailStreamPickerOptions(
            pickerType = StreamPickerType.AUDIO,
            streams = emptyList(),
            explicitSelectedIndex = null,
            effectiveActiveIndex = null,
            autoLabel = "Auto",
            defaultLabel = "Default",
            offLabel = "Off",
            trackFallbackFormat = "Audio %d",
        )

        assertEquals(1, options.size)
        assertEquals(-1, options[0].index)
        assertEquals("Default", options[0].label)
        assertFalse(options[0].isDefault)
        assertTrue(options[0].isSelected)
    }

    @Test
    fun `subtitle Off row is never marked isDefault and is selected when no subtitle is active`() {
        val options = buildDetailStreamPickerOptions(
            pickerType = StreamPickerType.SUBTITLE,
            streams = listOf(
                subtitleStream(3, "English - Default - MOV_TEXT", isDefault = true),
                subtitleStream(4, "Spanish - SRT", isDefault = false),
            ),
            explicitSelectedIndex = null,
            effectiveActiveIndex = -1,
            autoLabel = "Auto",
            defaultLabel = "Default",
            offLabel = "Off",
            trackFallbackFormat = "Subtitle %d",
        )

        assertEquals(3, options.size)
        assertEquals(-1, options[0].index)
        assertEquals("Off", options[0].label)
        assertFalse(options[0].isDefault)
        assertTrue(options[0].isSelected)

        assertEquals("English - MOV_TEXT", options[1].label)
        assertTrue(options[1].isDefault)
        assertFalse(options[1].isSelected)

        assertEquals("Spanish - SRT", options[2].label)
        assertFalse(options[2].isDefault)
        assertFalse(options[2].isSelected)
    }
}
