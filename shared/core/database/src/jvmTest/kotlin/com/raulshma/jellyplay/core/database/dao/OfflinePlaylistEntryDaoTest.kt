package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.entity.OfflinePlaylistEntryEntity
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins `offline_playlist_entries` — the saved entry list of an offline
 * playlist copy. The playlist batch verb is the table's one writer and always
 * lands through [OfflinePlaylistEntryDao.replaceAll], so the rows that matter
 * are: order survives the write and the read, paging slices by position, and
 * a re-run replaces the list wholesale (no stale tail).
 */
class OfflinePlaylistEntryDaoTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var dao: OfflinePlaylistEntryDao

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.offlinePlaylistEntryDao()
    }

    @AfterTest
    fun teardown() {
        database.close()
    }

    private fun entry(playlistId: String, position: Int, itemId: String) =
        OfflinePlaylistEntryEntity(playlistId = playlistId, position = position, itemId = itemId, entryJson = "{\"p\":$position}")

    @Test
    fun `replaceAll writes the list and it reads back in position order`() = runTest {
        // Handed over out of order on purpose: position, not insert order, is the contract.
        dao.replaceAll("pl-1", listOf(entry("pl-1", 2, "c"), entry("pl-1", 0, "a"), entry("pl-1", 1, "b")))

        assertEquals(listOf("a", "b", "c"), dao.getItemIds("pl-1"))
        assertEquals(listOf(0, 1, 2), dao.getEntries("pl-1", startIndex = 0, limit = 200).map { it.position })
        assertEquals(3, dao.countEntries("pl-1"))
    }

    @Test
    fun `getEntries pages by position with the limit and start index`() = runTest {
        dao.replaceAll("pl-1", (0 until 5).map { entry("pl-1", it, "item-$it") })

        assertEquals(listOf("item-2", "item-3"), dao.getEntries("pl-1", startIndex = 2, limit = 2).map { it.itemId })
        assertTrue(dao.getEntries("pl-1", startIndex = 5, limit = 200).isEmpty())
        assertTrue(dao.getEntries("missing", startIndex = 0, limit = 200).isEmpty())
    }

    @Test
    fun `a second replaceAll swaps the list wholesale with no stale tail`() = runTest {
        dao.replaceAll("pl-1", (0 until 4).map { entry("pl-1", it, "old-$it") })

        dao.replaceAll("pl-1", listOf(entry("pl-1", 0, "new")))

        assertEquals(listOf("new"), dao.getItemIds("pl-1"))
        assertEquals(1, dao.countEntries("pl-1"))
    }

    @Test
    fun `replaceAll with an empty list clears the playlist and lists are independent per playlist`() = runTest {
        dao.replaceAll("pl-1", listOf(entry("pl-1", 0, "a")))
        dao.replaceAll("pl-2", listOf(entry("pl-2", 0, "b")))

        dao.replaceAll("pl-1", emptyList())

        assertTrue(dao.getItemIds("pl-1").isEmpty())
        assertEquals(listOf("b"), dao.getItemIds("pl-2"))
    }

    @Test
    fun `the same item may sit at two positions`() = runTest {
        dao.replaceAll("pl-1", listOf(entry("pl-1", 0, "twice"), entry("pl-1", 1, "twice")))

        assertEquals(listOf("twice", "twice"), dao.getItemIds("pl-1"))
    }
}
