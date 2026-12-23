package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.entity.LocalLibraryRootEntity
import com.raulshma.jellyplay.core.database.entity.LocalSeriesEntity
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LocalLibraryCoverDaoTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var dao: LocalLibraryDao

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        dao = database.localLibraryDao()
    }

    @AfterTest
    fun teardown() {
        database.close()
    }

    private fun series(id: String, coverKey: String?, coverFp: String?) = LocalSeriesEntity(
        id = id,
        rootId = "r1",
        relativePath = id,
        title = "Series $id",
        coverCacheKey = coverKey,
        coverFingerprint = coverFp,
    )

    @Test
    fun `clearAllCoverRefs nulls cover columns for all series and updateSeriesCover restores them`() = runTest {
        dao.upsertRoot(
            LocalLibraryRootEntity(
                id = "r1",
                treeUri = "content://tree/r1",
                displayName = "Library",
                layoutMode = "AUTO",
                status = "AVAILABLE",
                addedAtMs = 1_000L,
            ),
        )
        dao.upsertSeries(
            listOf(
                series("s1", "s1.webp", "fp-1"),
                series("s2", "s2.webp", "fp-2"),
            ),
        )

        assertEquals("s1.webp", dao.getSeriesById("s1")?.coverCacheKey)
        assertEquals("fp-1", dao.getSeriesById("s1")?.coverFingerprint)
        assertEquals("s2.webp", dao.getSeriesById("s2")?.coverCacheKey)

        dao.clearAllCoverRefs()

        val s1 = assertNotNull(dao.getSeriesById("s1"))
        val s2 = assertNotNull(dao.getSeriesById("s2"))
        assertNull(s1.coverCacheKey)
        assertNull(s1.coverFingerprint)
        assertNull(s2.coverCacheKey)
        assertNull(s2.coverFingerprint)
        assertEquals("Series s1", s1.title)
        assertEquals("Series s2", s2.title)

        dao.updateSeriesCover("s1", "s1-new.webp", "fp-3")
        val restored = assertNotNull(dao.getSeriesById("s1"))
        assertEquals("s1-new.webp", restored.coverCacheKey)
        assertEquals("fp-3", restored.coverFingerprint)
        assertNull(dao.getSeriesById("s2")?.coverCacheKey)
    }
}
