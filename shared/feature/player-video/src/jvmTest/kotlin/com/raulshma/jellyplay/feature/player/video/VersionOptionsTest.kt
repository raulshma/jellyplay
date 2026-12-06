package com.raulshma.jellyplay.feature.player.video

import com.raulshma.jellyplay.core.model.MediaSource
import com.raulshma.jellyplay.core.model.MediaSourceType
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.StreamType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [buildPlayerVersionOptions] — the player Version sheet's pure card
 * builder: each card carries its media-source id, structured display info from
 * [com.raulshma.jellyplay.core.model.toVersionDisplayInfo], and selection state
 * matching the session's current source.
 */
class VersionOptionsTest {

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
            MediaStream(index = 0, type = StreamType.VIDEO, height = height, codec = videoCodec),
        ),
    )

    @Test
    fun `each card carries its media source id in order`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(source("a"), source("b"), source("c")),
            currentSourceId = "b",
        )

        assertEquals(listOf("a", "b", "c"), options.map { it.sourceId })
    }

    @Test
    fun `the current source is the selected card`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(source("a"), source("b")),
            currentSourceId = "b",
        )

        assertTrue(options.first { it.sourceId == "b" }.isSelected)
        assertFalse(options.first { it.sourceId == "a" }.isSelected)
    }

    @Test
    fun `a named source projects headline, quality badge, and technical spec chips`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(
                source(
                    id = "a",
                    name = "4K REMUX",
                    height = 2160,
                    videoCodec = "hevc",
                    container = "mkv",
                    size = 40L * 1024 * 1024 * 1024,
                    bitrate = 52_000_000L,
                ),
            ),
            currentSourceId = null,
        )

        val info = options.single().info
        assertEquals("4K REMUX", info.headline)
        assertEquals("4K SDR", info.qualityBadge)
        assertEquals(listOf("HEVC", "MKV", "40.0 GB", "52.0 Mbps"), info.specChips)
    }

    @Test
    fun `an unnamed source uses quality as headline without a duplicate badge`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(source("a", height = 2160)),
            currentSourceId = null,
        )

        assertEquals("4K SDR", options.single().info.headline)
        assertNull(options.single().info.qualityBadge)
    }

    @Test
    fun `multi-line plugin names split into headline and detailText with grouping type`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(
                source(
                    id = "g1",
                    name = "AIOS | RD+ | 1080p\nShow.S01E01.WEB-DL\n3.2 GB",
                    type = MediaSourceType.GROUPING,
                ),
            ),
            currentSourceId = "g1",
        )

        val opt = options.single()
        assertTrue(opt.isSelected)
        assertEquals("AIOS | RD+ | 1080p", opt.info.headline)
        assertEquals("Show.S01E01.WEB-DL · 3.2 GB", opt.info.detailText)
        assertEquals(MediaSourceType.GROUPING, opt.info.sourceType)
    }

    @Test
    fun `nothing is selected when the session has no current source`() {
        val options = buildPlayerVersionOptions(
            mediaSources = listOf(source("a"), source("b")),
            currentSourceId = null,
        )

        assertFalse(options.any { it.isSelected })
    }
}
