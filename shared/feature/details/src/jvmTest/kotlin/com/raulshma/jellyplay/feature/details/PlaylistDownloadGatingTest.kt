package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The playlist download decision folds (no Android / Compose):
 *
 *  - [offersPlaylistDownload] — the ⋮ menu's "Download" entry for a playlist
 *    (server-only, at least one loaded entry);
 *  - [offersPlaylistDownloadDeletion] — the offline copy's "Delete downloads"
 *    entry (local-only, at least one entry on the device);
 *  - [playlistPlaybackEntries] — what a playlist's Play queues (everything
 *    playable online; on the offline copy only what is downloaded).
 */
class PlaylistDownloadGatingTest {

    private fun entry(id: String, type: MediaType) = PlaylistEntry(
        item = MediaItem(id = id, name = id, mediaType = type),
        playlistItemId = "$id-token",
    )

    // ── the ⋮ "Download" entry ──────────────────────────────────────────

    @Test
    fun `download entry shows on a server playlist with a loaded entry`() {
        assertTrue(
            offersPlaylistDownload(
                mediaType = MediaType.PLAYLIST,
                isOffline = false,
                entryCount = 1,
            ),
        )
    }

    @Test
    fun `download entry is PLAYLIST-only`() {
        listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.ALBUM, null).forEach { mediaType ->
            assertFalse(
                offersPlaylistDownload(mediaType, isOffline = false, entryCount = 3),
                "$mediaType must not offer the playlist download entry",
            )
        }
    }

    @Test
    fun `download entry is server-only`() {
        assertFalse(
            offersPlaylistDownload(
                mediaType = MediaType.PLAYLIST,
                isOffline = true,
                entryCount = 3,
            ),
        )
    }

    @Test
    fun `download entry hides while the entry list is empty or not loaded`() {
        assertFalse(offersPlaylistDownload(MediaType.PLAYLIST, isOffline = false, entryCount = 0))
    }

    // ── the offline copy's "Delete downloads" entry ─────────────────────

    @Test
    fun `delete-downloads entry shows on an offline copy with a downloaded entry`() {
        assertTrue(
            offersPlaylistDownloadDeletion(
                mediaType = MediaType.PLAYLIST,
                isOffline = true,
                downloadedEntryCount = 1,
            ),
        )
    }

    @Test
    fun `delete-downloads entry is PLAYLIST-only`() {
        listOf(MediaType.MOVIE, MediaType.SERIES, null).forEach { mediaType ->
            assertFalse(
                offersPlaylistDownloadDeletion(mediaType, isOffline = true, downloadedEntryCount = 2),
                "$mediaType must not offer the playlist delete-downloads entry",
            )
        }
    }

    @Test
    fun `delete-downloads entry is local-only`() {
        // Online, a playlist card's copy is managed per entry (row verbs).
        assertFalse(
            offersPlaylistDownloadDeletion(
                mediaType = MediaType.PLAYLIST,
                isOffline = false,
                downloadedEntryCount = 2,
            ),
        )
    }

    @Test
    fun `delete-downloads entry hides when no entry is on the device`() {
        assertFalse(offersPlaylistDownloadDeletion(MediaType.PLAYLIST, isOffline = true, downloadedEntryCount = 0))
    }

    // ── what Play queues ────────────────────────────────────────────────

    @Test
    fun `online playback queues every playable entry and skips the rest`() {
        val entries = listOf(
            entry("m1", MediaType.MOVIE),
            entry("folder", MediaType.FOLDER),
            entry("e1", MediaType.EPISODE),
            entry("a1", MediaType.AUDIO),
        )

        val queued = playlistPlaybackEntries(entries, isLocal = false, downloadedIds = emptySet())

        assertEquals(listOf("m1", "e1", "a1"), queued.map { it.item.id })
    }

    @Test
    fun `offline playback queues only the downloaded playable entries in playlist order`() {
        val entries = listOf(
            entry("m1", MediaType.MOVIE),
            entry("m2", MediaType.MOVIE),
            entry("a1", MediaType.AUDIO),
            entry("e1", MediaType.EPISODE),
        )

        val queued = playlistPlaybackEntries(entries, isLocal = true, downloadedIds = setOf("m2", "a1"))

        assertEquals(listOf("m2", "a1"), queued.map { it.item.id })
    }

    @Test
    fun `offline playback queues nothing when no entry is on the device`() {
        val entries = listOf(entry("m1", MediaType.MOVIE), entry("a1", MediaType.AUDIO))

        assertTrue(playlistPlaybackEntries(entries, isLocal = true, downloadedIds = emptySet()).isEmpty())
    }

    @Test
    fun `offline playback keeps the same entry instances for identity lookup`() {
        // The screen resolves the requested row by identity (===) against the
        // filtered list, so the filter must not copy the entries.
        val first = entry("m1", MediaType.MOVIE)
        val second = entry("m2", MediaType.MOVIE)

        val queued = playlistPlaybackEntries(listOf(first, second), isLocal = true, downloadedIds = setOf("m2"))

        assertTrue(queued.single() === second)
    }
}
