package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaSourceType
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.StreamType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [buildVersionPickerOptions] — the detail screen version picker's pure
 * option & selection-state projection: one rich card per media source, active
 * selection aligned with [com.raulshma.jellyplay.core.model.preferredMediaSource],
 * multi-line plugin names split cleanly, and probed specs surfaced.
 */
class VersionPickerOptionsTest {

    private fun source(
        id: String,
        name: String = "",
        height: Int? = null,
        videoCodec: String? = null,
        container: String? = null,
        size: Long? = null,
        bitrate: Long? = null,
        type: MediaSourceType = MediaSourceType.DEFAULT,
    ) = MediaSource(
        id = id,
        name = name,
        container = container,
        size = size,
        bitrate = bitrate,
        type = type,
        mediaStreams = if (height == null && videoCodec == null) emptyList() else listOf(
            MediaStream(
                index = 0,
                type = StreamType.VIDEO,
                height = height,
                codec = videoCodec,
            ),
        ),
    )

    private fun detail(vararg sources: MediaSource) = MediaDetail(
        item = MediaItem(id = "item-1", name = "Movie", mediaType = MediaType.MOVIE),
        mediaSources = sources.toList(),
    )

    @Test
    fun `first source is marked selected when no explicit pick is pending`() {
        val options = buildVersionPickerOptions(
            detail(source("a", height = 2160), source("b", height = 1080)),
            selectedSourceId = null,
        )

        assertEquals(2, options.size)
        assertEquals("4K SDR", options[0].info.headline)
        assertEquals("HD SDR", options[1].info.headline)
        assertTrue(options[0].isSelected)
        assertFalse(options[1].isSelected)
    }

    @Test
    fun `the explicit pending pick is the selected row`() {
        val options = buildVersionPickerOptions(
            detail(source("a", height = 2160), source("b", height = 1080)),
            selectedSourceId = "b",
        )

        assertTrue(options.first { it.sourceId == "b" }.isSelected)
        assertFalse(options.first { it.sourceId == "a" }.isSelected)
    }

    @Test
    fun `a named source keeps its name as headline, quality as badge, and exposes spec chips`() {
        val options = buildVersionPickerOptions(
            detail(
                source(
                    id = "a",
                    name = "Theatrical Cut",
                    height = 2160,
                    videoCodec = "hevc",
                    container = "mkv",
                    size = 10L * 1024 * 1024 * 1024,
                    bitrate = 25_000_000L,
                ),
            ),
            selectedSourceId = null,
        )

        val info = options.single().info
        assertEquals("Theatrical Cut", info.headline)
        assertEquals("4K SDR", info.qualityBadge)
        assertEquals(listOf("HEVC", "MKV", "10.0 GB", "25.0 Mbps"), info.specChips)
    }

    @Test
    fun `an unnamed source folds quality into headline without a duplicate badge`() {
        val options = buildVersionPickerOptions(
            detail(source("a", height = 2160)),
            selectedSourceId = null,
        )

        assertEquals("4K SDR", options.single().info.headline)
        assertNull(options.single().info.qualityBadge)
    }

    @Test
    fun `grouping and placeholder sources preserve sourceType and split multi-line plugin names`() {
        val options = buildVersionPickerOptions(
            detail(
                source(
                    id = "g",
                    name = "AIOS | RD+ | 4K\nMovie.2024.2160p.WEB-DL\n18.4 GB",
                    type = MediaSourceType.GROUPING,
                ),
                source("p", type = MediaSourceType.PLACEHOLDER),
            ),
            selectedSourceId = null,
        )

        assertEquals(MediaSourceType.GROUPING, options[0].info.sourceType)
        assertEquals("AIOS | RD+ | 4K", options[0].info.headline)
        assertEquals("Movie.2024.2160p.WEB-DL · 18.4 GB", options[0].info.detailText)
        assertNull(options[0].info.qualityBadge)

        assertEquals(MediaSourceType.PLACEHOLDER, options[1].info.sourceType)
    }
}
