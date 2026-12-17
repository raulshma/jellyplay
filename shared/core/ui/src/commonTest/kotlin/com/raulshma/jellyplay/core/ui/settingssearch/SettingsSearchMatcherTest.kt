package com.raulshma.jellyplay.core.ui.settingssearch

import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_loading
import com.raulshma.jellyplay.core.ui.generated.resources.core_search
import com.raulshma.jellyplay.core.ui.generated.resources.ss_cat_playback
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Tests the fuzzy matcher against synthetic items that mirror the shape of the
 * real catalog (jargon-heavy titles, thin keyword lists, category text).
 *
 * The item lists themselves live in :feature:settings next to their screens
 * (aggregated by `SettingsSearchCatalog`, pinned by that module's own
 * `SettingsSearchCatalogTest`); core/ui only owns matching, so this suite
 * stays pure common logic — no registry, resources or Robolectric.
 */
class SettingsSearchMatcherTest {

    private fun item(
        id: String,
        title: String,
        subtitle: String = "",
        keywords: List<String> = emptyList(),
        category: String = "Playback",
    ): ResolvedSettingsItem = ResolvedSettingsItem(
        item = SettingsSearchItem(
            id = id,
            // Real StringResource values from this module's own Res — never
            // resolved here (matching runs on the plain strings below).
            titleRes = Res.string.core_search,
            subtitleRes = Res.string.core_loading,
            categoryRes = Res.string.ss_cat_playback,
            keywords = keywords,
            route = com.raulshma.jellyplay.core.ui.navigation.Route.Settings,
            icon = mockIcon,
        ),
        title = title,
        subtitle = subtitle,
        category = category,
    )

    // One shared dummy icon instance — the matcher never reads it.
    private val mockIcon get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "test",
        defaultWidth = androidx.compose.ui.unit.Dp.Unspecified,
        defaultHeight = androidx.compose.ui.unit.Dp.Unspecified,
        viewportWidth = 1f,
        viewportHeight = 1f,
    ).build()

    private val items = listOf(
        item(
            id = "audio_passthrough",
            title = "Audio Passthrough",
            subtitle = "Bitstream audio to your receiver",
            keywords = listOf("passthrough", "bitstream", "spdif", "eac3"),
        ),
        item(
            id = "frame_rate_matching",
            title = "Frame Rate Matching",
            subtitle = "Match display refresh to content",
            keywords = listOf("frame rate", "refresh rate", "match", "fps"),
        ),
        item(id = "decoder", title = "Decoder", subtitle = "Preferred video decoder"),
        item(
            id = "audio_delay",
            title = "Audio Delay",
            subtitle = "Offset audio relative to video",
            keywords = listOf("delay", "offset", "sync"),
        ),
        item(id = "dialogue_boost", title = "Dialogue Boost", subtitle = "Lift centre channel"),
        item(
            id = "streaming_quality",
            title = "Streaming Quality",
            subtitle = "Max transcode bitrate",
            keywords = listOf("bitrate", "transcode", "quality"),
        ),
    )

    private fun idsFor(query: String): List<String> =
        SettingsSearchMatcher.search(query, items).map { it.id }

    private fun contains(query: String, id: String) = idsFor(query).contains(id)

    @Test fun `blank query returns nothing`() {
        assertTrue(SettingsSearchMatcher.search("", items).isEmpty())
        assertTrue(SettingsSearchMatcher.search("   ", items).isEmpty())
    }

    @Test fun `typo passthru matches audio passthrough`() {
        // Previously failed under strict `contains` — "passthru" is not a substring of any field.
        assertTrue(contains("passthru", "audio_passthrough"), "expected audio_passthrough: ${idsFor("passthru")}")
    }

    @Test fun `typo framrate matches frame rate match`() {
        assertTrue(contains("framrate", "frame_rate_matching"), "expected frame_rate_matching: ${idsFor("framrate")}")
    }

    @Test fun `split term frame rate matches merged keyword`() {
        // Keyword is "frame rate" (with space); query "frame rate" must hit it.
        assertTrue(contains("frame rate", "frame_rate_matching"), "expected frame_rate_matching: ${idsFor("frame rate")}")
    }

    @Test fun `exact title term ranks the titled item first`() {
        assertEquals("decoder", idsFor("decoder").first())
    }

    @Test fun `multiword query is AND across tokens`() {
        // "audio delay" must match BOTH tokens; items matching only "audio" are excluded.
        val results = idsFor("audio delay")
        assertTrue(results.contains("audio_delay"), "audio_delay expected: $results")
        // dialogue_boost has neither "audio" nor "delay" — must be absent.
        assertFalse(results.contains("dialogue_boost"), "dialogue_boost should not match 'audio delay': $results")
    }

    @Test fun `gibberish query returns nothing`() {
        assertTrue(idsFor("zzzzz").isEmpty())
    }

    @Test fun `results are sorted best-first`() {
        // "streaming quality" should surface streaming_quality ahead of items matching only one token.
        val results = idsFor("streaming quality")
        assertTrue(results.contains("streaming_quality"), "streaming_quality expected in results: $results")
        assertEquals("streaming_quality", results.first())
    }

    @Test fun `score is zero when no token matches`() {
        val someItem = items.first { it.id == "decoder" }
        assertEquals(0.0, SettingsSearchMatcher.scoreItem("network", someItem), 0.0)
    }

    @Test fun `fuzzy score exactly at the floor is kept`() {
        // Query "xcayt" vs title "cat": length difference 2 over maxLen 5 gives the
        // inclusive floor 0.6; deleting x and y is 2 edits over maxLen 5 → 3/5, so
        // the pre-check must not skip it.
        val target = item(id = "cat", title = "cat", category = "")
        assertEquals(1.5 * 0.6, SettingsSearchMatcher.scoreItem("xcayt", target), 1e-12)
    }

    @Test fun `length-difference pre-check rejects scores below the floor`() {
        // 0.5 < 0.6 upper bound from the length difference — skipped before the DP.
        val target = item(id = "artx", title = "artx", category = "")
        assertEquals(0.0, SettingsSearchMatcher.scoreItem("at", target), 0.0)
    }

    @Test fun `long substring still matches despite large length difference`() {
        val target = item(
            id = "long_substring",
            title = "A long descriptive setting title that contains spdif somewhere inside it",
            category = "",
        )
        assertEquals(1.5 * 0.7, SettingsSearchMatcher.scoreItem("spdif", target), 1e-12)
    }

    @Test fun `mid-string word prefix still ranks as substring`() {
        val target = items.first { it.id == "frame_rate_matching" }
        assertEquals(1.5 * 0.7, SettingsSearchMatcher.scoreItem("rate", target), 1e-12)
    }

    @Test fun `single-edit typo scores fuzzy similarity`() {
        // Query "xdecoder" vs title "decoder": deleting the leading x is 1 edit over
        // maxLen 8 → 7/8 similarity.
        val target = item(id = "decoder", title = "decoder", category = "")
        assertEquals(1.5 * (1.0 - 1.0 / 8.0), SettingsSearchMatcher.scoreItem("xdecoder", target), 1e-12)
    }

    @Test fun `distant typo below the floor is rejected`() {
        val target = item(id = "decoder", title = "decoder", category = "")
        assertEquals(0.0, SettingsSearchMatcher.scoreItem("dxxxxxr", target), 0.0)
    }
}
