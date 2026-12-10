package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the version-label ladder ([MediaSource.qualityLabel] /
 * [mediaQualityLabel]) — the display contract the detail-screen badges and
 * both version pickers share, so the three surfaces can never drift apart —
 * plus the picked-version projections read by the version pickers
 * ([toVersionDisplayInfo]) and the title page's spec caption ([mediaSpecChips]).
 */
class MediaSourceVersionLabelTest {

    private fun video(
        width: Int? = null,
        height: Int? = null,
        codec: String? = null,
        doVi: String? = null,
        rangeType: String? = null,
        range: String? = null,
    ) = MediaStream(
        index = 0,
        type = StreamType.VIDEO,
        width = width,
        height = height,
        codec = codec,
        videoDoViTitle = doVi,
        videoRangeType = rangeType,
        videoRange = range,
    )

    // ── mediaQualityLabel (stream-level) ────────────────────────────────

    @Test
    fun `quality buckets — 4K over 2160, HD from 720, SD below`() {
        assertEquals("4K SDR", mediaQualityLabel(video(height = 2160)))
        assertEquals("HD SDR", mediaQualityLabel(video(height = 1080)))
        assertEquals("HD SDR", mediaQualityLabel(video(height = 720)))
        assertEquals("SD SDR", mediaQualityLabel(video(height = 480)))
    }

    @Test
    fun `quality bucket reads the width-first tier, so letterboxed frames keep their release tier`() {
        assertEquals("4K SDR", mediaQualityLabel(video(width = 3840, height = 1600)))
        assertEquals("HD SDR", mediaQualityLabel(video(width = 1920, height = 800)))
        assertEquals("HD SDR", mediaQualityLabel(video(width = 1280, height = 536)))
        assertEquals("HD SDR", mediaQualityLabel(video(width = 1920)))
        assertEquals("SD SDR", mediaQualityLabel(video(width = 640, height = 360)))
    }

    @Test
    fun `quality without a frame size reads Auto`() {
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

    // ── MediaSource.qualityLabel ────────────────────────────────────────

    @Test
    fun `qualityLabel is null without a video stream`() {
        assertNull(MediaSource(id = "source-1", name = "Source 1").qualityLabel())
    }

    // ── MediaSource.toVersionDisplayInfo ────────────────────────────────

    @Test
    fun `toVersionDisplayInfo splits multi-line plugin name into headline and line-broken detail text`() {
        val s = MediaSource(
            id = "gelato-1",
            name = "🚀 FHD\r\n🎬 Kung Fu Panda 2 (2011)\n\n📽️ BluRay\n📦 1.79 GB\n📊 2.63 Mbps",
            type = MediaSourceType.GROUPING,
        )

        val info = s.toVersionDisplayInfo()
        assertEquals("🚀 FHD", info.headline)
        assertEquals(
            "🎬 Kung Fu Panda 2 (2011)\n📽️ BluRay\n📦 1.79 GB\n📊 2.63 Mbps",
            info.detailText,
        )
        assertNull(info.qualityBadge)
        assertEquals(MediaSourceType.GROUPING, info.sourceType)
    }

    @Test
    fun `toVersionDisplayInfo keeps a single-line name as headline with the quality badge`() {
        val s = MediaSource(
            id = "remux-4k",
            name = "Dune Part Two (2024) - 2160p Remux",
            container = "mkv",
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

        val containerOnly = MediaSource(
            id = "container-only",
            name = "   ",
            container = "mp4",
        ).toVersionDisplayInfo()
        assertEquals("MP4", containerOnly.headline)
        assertNull(containerOnly.qualityBadge)
    }

    // ── mediaSpecChips ──────────────────────────────────────────────────

    @Test
    fun `mediaSpecChips lists codecs and container, omitting the tier the 4K pill already spells out`() {
        val video = MediaStream(
            index = 0,
            type = StreamType.VIDEO,
            codec = "hevc",
            width = 3840,
            height = 1600,
            videoRangeType = "HDR10",
        )
        val audio = MediaStream(
            index = 2,
            type = StreamType.AUDIO,
            codec = "truehd",
            channels = 8,
            isDefault = true,
        )

        assertEquals(listOf("HEVC", "TrueHD", "MKV"), mediaSpecChips(video, audio, "mkv"))
    }

    @Test
    fun `mediaSpecChips surfaces the tier the HD bucket hides, by width for letterboxed frames`() {
        assertEquals(
            listOf("1080p", "H.264"),
            mediaSpecChips(video(width = 1920, height = 800, codec = "h264"), null, null),
        )
        assertEquals(
            listOf("720p", "H.264"),
            mediaSpecChips(video(width = 1280, height = 536, codec = "avc"), null, null),
        )
        assertEquals(
            listOf("1440p", "HEVC"),
            mediaSpecChips(video(width = 2560, height = 1440, codec = "hevc"), null, null),
        )
    }

    @Test
    fun `mediaSpecChips is empty for an unprobed source and skips blank parts`() {
        assertEquals(emptyList(), mediaSpecChips(null, null, null))
        assertEquals(
            emptyList(),
            mediaSpecChips(video(), MediaStream(index = 1, type = StreamType.AUDIO), "  "),
        )
        assertEquals(
            listOf("AAC"),
            mediaSpecChips(null, MediaStream(index = 1, type = StreamType.AUDIO, codec = "aac"), null),
        )
    }
}
