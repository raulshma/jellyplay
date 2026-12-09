package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Wave 4.1 studio portability: JSON export/import round-trip and the
 * field-level diff preview behind the import dialog.
 */
class MediaTagSettingsDiffTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `config JSON round trips`() {
        val config = MediaTagConfig(
            layout = MediaTagLayout.BANDS,
            scalePercent = 115,
            hiddenValues = listOf("WEB"),
            textOverrides = mapOf("WEB" to "Streaming"),
        )
        val encoded = json.encodeToString(config)
        val decoded = parseMediaTagConfig(encoded)
        assertEquals(config, decoded)
    }

    @Test
    fun `parse rejects malformed payloads`() {
        assertNull(parseMediaTagConfig("not json"))
        // A JSON object with only unknown keys leniently decodes to defaults
        // (partial-config import), never a crash.
        assertEquals(MediaTagConfig(), parseMediaTagConfig("""{"nope":1}"""))
    }

    @Test
    fun `diff lists changed leaves sorted`() {
        val before = MediaTagConfig()
        val after = before.copy(layout = MediaTagLayout.BANDS, enabled = false)
        val diff = mediaTagConfigDiff(
            json.encodeToString(before),
            json.encodeToString(after),
        )
        assertTrue(diff.any { it.startsWith("layout:") }, "diff was $diff")
        assertTrue(diff.any { it.startsWith("enabled:") }, "diff was $diff")
        assertEquals(diff.sorted(), diff)
    }

    @Test
    fun `diff of identical configs is empty and malformed diffs as invalid`() {
        val config = MediaTagConfig()
        assertTrue(mediaTagConfigDiff(json.encodeToString(config), json.encodeToString(config)).isEmpty())
        assertEquals(listOf("invalid"), mediaTagConfigDiff("junk", "{}"))
    }
}
