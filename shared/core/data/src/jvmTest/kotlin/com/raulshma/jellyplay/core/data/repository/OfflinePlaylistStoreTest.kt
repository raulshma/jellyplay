package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.database.dao.OfflinePlaylistEntryDao
import com.raulshma.jellyplay.core.database.entity.OfflinePlaylistEntryEntity
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PlaylistEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.slot
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins [OfflinePlaylistStore] — the `offline_playlist_entries` store behind
 * the [OfflinePlaylistEntries] seam. The playlist batch verb is the table's
 * one writer and always lands through [OfflinePlaylistStore.replaceAll], so
 * what matters is the round trip: the entry JSON reads back as the very
 * entry that was saved, positions are dense and follow the list's order, and
 * a page reports the saved list's length so Load more knows when to stop.
 */
class OfflinePlaylistStoreTest {

    private val entryDao: OfflinePlaylistEntryDao = mockk {
        coEvery { replaceAll(any(), any()) } returns Unit
    }
    private val store = OfflinePlaylistStore(entryDao)

    private fun entry(id: String, playlistItemId: String? = "pli-$id") = PlaylistEntry(
        item = MediaItem(
            id = id,
            name = "Title $id",
            mediaType = MediaType.EPISODE,
            seriesId = "series-1",
            seriesName = "Series",
        ),
        playlistItemId = playlistItemId,
    )

    @Test
    fun `replaceAll saves every entry at a dense position and the blob reads back`() = runTest {
        // One entry without a playlist-item id (a local-origin entry carries none).
        val entries = listOf(entry("a"), entry("b", playlistItemId = null), entry("c"))

        store.replaceAll("pl-1", entries)

        val saved = slot<List<OfflinePlaylistEntryEntity>>()
        coVerify(exactly = 1) { entryDao.replaceAll("pl-1", capture(saved)) }
        assertEquals(listOf(0, 1, 2), saved.captured.map { it.position })
        assertEquals(listOf("a", "b", "c"), saved.captured.map { it.itemId })
        assertEquals(entries, saved.captured.map { offlineJson.decodeFromString(PlaylistEntry.serializer(), it.entryJson) })
    }

    @Test
    fun `getPlaylistEntries decodes the page and reports the saved length as the total`() = runTest {
        val a = entry("a")
        val b = entry("b")
        coEvery { entryDao.getEntries("pl-1", startIndex = 2, limit = 2) } returns listOf(
            OfflinePlaylistEntryEntity("pl-1", 2, "a", offlineJson.encodeToString(PlaylistEntry.serializer(), a)),
            OfflinePlaylistEntryEntity("pl-1", 3, "b", offlineJson.encodeToString(PlaylistEntry.serializer(), b)),
        )
        coEvery { entryDao.countEntries("pl-1") } returns 7

        val page = store.getPlaylistEntries("pl-1", startIndex = 2, limit = 2)

        assertEquals(listOf(a, b), page.entries)
        assertEquals(7, page.totalRecordCount)
    }

    @Test
    fun `a playlist with no saved list reads as an empty page`() = runTest {
        coEvery { entryDao.getEntries("missing", startIndex = 0, limit = 200) } returns emptyList()
        coEvery { entryDao.countEntries("missing") } returns 0

        val page = store.getPlaylistEntries("missing")

        assertEquals(emptyList(), page.entries)
        assertEquals(0, page.totalRecordCount)
    }

    @Test
    fun `a row whose blob no longer decodes is dropped, not surfaced`() = runTest {
        val a = entry("a")
        coEvery { entryDao.getEntries("pl-1", startIndex = 0, limit = 200) } returns listOf(
            OfflinePlaylistEntryEntity("pl-1", 0, "a", offlineJson.encodeToString(PlaylistEntry.serializer(), a)),
            OfflinePlaylistEntryEntity("pl-1", 1, "b", "{not json"),
            OfflinePlaylistEntryEntity("pl-1", 2, "c", ""),
        )
        coEvery { entryDao.countEntries("pl-1") } returns 3

        val page = store.getPlaylistEntries("pl-1")

        assertEquals(listOf(a), page.entries)
    }

    @Test
    fun `entryItemIds keeps one id per position in playlist order`() = runTest {
        coEvery { entryDao.getItemIds("pl-1") } returns listOf("a", "b", "a")

        assertEquals(listOf("a", "b", "a"), store.entryItemIds("pl-1"))
    }
}
