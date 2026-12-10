package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the version-label ladder ([MediaSource.versionLabel] /
 * [MediaSource.qualityLabel] / [mediaQualityLabel]) — the display contract
 * the detail-screen badges and both version pickers share, so the three
 * surfaces can never drift apart.
 */
class MediaSourceVersionLabelTest {

    private fun video(
        height: Int? = null,
        doVi: String? = null,
        rangeType: String? = null,
        range: String? = null,
    ) = MediaStream(
        index = 0,
        type = StreamType.VIDEO,
        height = height,
        videoDoViTitle = doVi,
        videoRangeType = rangeType,
        videoRange = range,
    )

    private fun source(
        name: String = "",
        streams: List<MediaStream> = emptyList(),
        container: String? = null,
        id: String = "source-1",
    ) = MediaSource(id = id, name = name, container = container, mediaStreams = streams)

    // ── mediaQualityLabel (stream-level) ────────────────────────────────

    @Test
    fun `quality buckets — 4K over 2160, HD from 720, SD below`() {
        assertEquals("4K SDR", mediaQualityLabel(video(height = 2160)))
        assertEquals("HD SDR", mediaQualityLabel(video(height = 1080)))
        assertEquals("HD SDR", mediaQualityLabel(video(height = 720)))
        assertEquals("SD SDR", mediaQualityLabel(video(height = 480)))
    }

    @Test
    fun `quality without a height reads Auto`() {
        assertEquals("Auto SDR", mediaQualityLabel(video()))
        assertEquals("Auto SDR", mediaQualityLabel(null))
    }

    @Test
    fun `range precedence is Dolby Vision over rangeType over range`() {
        assertEquals("4K DOLBY VISION", mediaQualityLabel(video(height = 2160, doVi = "Dolby Vision", rangeType = "HDR10")))
        assertEquals("4K HDR10PLUS", mediaQualityLabel(video(height = 2160, rangeType = "HDR10Plus")))
        assertEquals("4K HDR", mediaQualityLabel(video(height = 2160, range = "HDR")))
        // The suffix is uppercased whatever the server casing.
        assertEquals("4K HDR10", mediaQualityLabel(video(height = 2160, range = "hdr10")))
    }

    // ── MediaSource.qualityLabel / versionLabel ─────────────────────────

    @Test
    fun `qualityLabel is null without a video stream`() {
        assertNull(source().qualityLabel())
    }

    @Test
    fun `versionLabel prefers the server name`() {
        val s = source(name = "Theatrical Cut", streams = listOf(video(height = 2160)))
        assertEquals("Theatrical Cut", s.versionLabel())
    }

    @Test
    fun `versionLabel falls back to the quality label for an unnamed source`() {
        val s = source(streams = listOf(video(height = 2160, rangeType = "HDR10")))
        assertEquals("4K HDR10", s.versionLabel())
    }

    @Test
    fun `versionLabel falls back to container then id`() {
        assertEquals("mkv", source(container = "mkv").versionLabel())
        assertEquals("source-9", source(id = "source-9").versionLabel())
    }

    @Test
    fun `versionLabel collapses embedded newlines from plugin sources`() {
        val s = source(name = "🚀 FHD\n🎬 Kung Fu Panda 2 (2011)\r\n\n📦 1.79 GB")
        assertEquals("🚀 FHD · 🎬 Kung Fu Panda 2 (2011) · 📦 1.79 GB", s.versionLabel())
    }

    // ── MediaSource.toVersionDisplayInfo ────────────────────────────────

    @Test
    fun `toVersionDisplayInfo splits multi-line plugin name into headline and line-broken detail text`() {
        val s = MediaSource(
            id = "gelato-1",
            name = "🚀 FHD\n🎬 Kung Fu Panda 2 (2011)\n📽️ BluRay\n📦 1.79 GB\n📊 2.63 Mbps",
            type = MediaSourceType.GROUPING,
        )

        val info = s.toVersionDisplayInfo()
        assertEquals("🚀 FHD", info.headline)
        assertEquals(
            "🎬 Kung Fu Panda 2 (2011)\n📽️ BluRay\n📦 1.79 GB\n📊 2.63 Mbps",
            info.detailText,
        )
        assertNull(info.qualityBadge)
        assertEquals(emptyList(), info.specChips)
        assertEquals(MediaSourceType.GROUPING, info.sourceType)
    }

    @Test
    fun `toVersionDisplayInfo surfaces full spec chips for probed standard multi-version source`() {
        val s = MediaSource(
            id = "remux-4k",
            name = "Dune Part Two (2024) - 2160p Remux",
            container = "mkv",
            size = (68.4 * 1024 * 1024 * 1024).toLong(),
            bitrate = 62_100_000L,
            mediaStreams = listOf(
                MediaStream(
                    index = 0,
                    type = StreamType.VIDEO,
                    codec = "hevc",
                    height = 2160,
                    videoRangeType = "HDR10",
                ),
                MediaStream(
                    index = 1,
                    type = StreamType.AUDIO,
                    codec = "aac",
                    channels = 2,
                    isDefault = false,
                ),
                MediaStream(
                    index = 2,
                    type = StreamType.AUDIO,
                    codec = "truehd",
                    channels = 8,
                    isDefault = true,
                ),
            ),
        )

        val info = s.toVersionDisplayInfo()
        assertEquals("Dune Part Two (2024) - 2160p Remux", info.headline)
        assertNull(info.detailText)
        assertEquals("4K HDR10", info.qualityBadge)
        assertEquals(
            listOf("HEVC", "TrueHD 7.1", "MKV", "68.4 GB", "62.1 Mbps"),
            info.specChips,
        )
    }

    @Test
    fun `toVersionDisplayInfo adds 1080p or 720p chip to distinguish HD buckets`() {
        val hd1080 = MediaSource(
            id = "hd-1080",
            name = "WEB-DL",
            mediaStreams = listOf(
                MediaStream(index = 0, type = StreamType.VIDEO, codec = "h264", height = 1080),
            ),
        ).toVersionDisplayInfo()
        val hd720 = MediaSource(
            id = "hd-720",
            name = "WEB-DL",
            mediaStreams = listOf(
                MediaStream(index = 0, type = StreamType.VIDEO, codec = "avc", height = 720),
            ),
        ).toVersionDisplayInfo()

        assertEquals("HD SDR", hd1080.qualityBadge)
        assertEquals(listOf("1080p", "H.264"), hd1080.specChips)
        assertEquals("HD SDR", hd720.qualityBadge)
        assertEquals(listOf("720p", "H.264"), hd720.specChips)
    }

    @Test
    fun `toVersionDisplayInfo avoids duplicating quality or container already used as headline`() {
        val unnamedVideo = MediaSource(
            id = "unnamed-video",
            name = "",
            container = "mkv",
            mediaStreams = listOf(video(height = 2160, rangeType = "HDR10")),
        ).toVersionDisplayInfo()
        assertEquals("4K HDR10", unnamedVideo.headline)
        assertNull(unnamedVideo.qualityBadge)
        assertEquals(listOf("MKV"), unnamedVideo.specChips)

        val containerOnly = MediaSource(
            id = "container-only",
            name = "   ",
            container = "mp4",
        ).toVersionDisplayInfo()
        assertEquals("MP4", containerOnly.headline)
        assertNull(containerOnly.qualityBadge)
        assertEquals(emptyList(), containerOnly.specChips)
    }
}
