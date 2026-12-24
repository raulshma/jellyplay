package com.raulshma.jellyplay.core.data.local

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalPageMetricsRepositoryTest {

    private lateinit var database: JellyPlayDatabase
    private lateinit var repo: LocalPageMetricsRepositoryImpl
    private var clock = 100L

    @BeforeTest
    fun setup() {
        database = Room.inMemoryDatabaseBuilder<JellyPlayDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()
        repo = LocalPageMetricsRepositoryImpl(
            database.localPageMetricsCacheDao(),
            EpochMillisSource { clock += 10; clock },
        )
    }

    @AfterTest
    fun teardown() {
        database.close()
    }

    private fun row(
        bookKey: String = "bk",
        fingerprint: String = "fp1",
        pageIndex: Int = 0,
        width: Int = 100,
        height: Int = 200,
        cropLeft: Int? = null,
    ) = LocalPageMetrics(
        bookKey = bookKey,
        fingerprint = fingerprint,
        pageIndex = pageIndex,
        widthPx = width,
        heightPx = height,
        cropLeft = cropLeft,
        cropTop = null,
        cropRight = null,
        cropBottom = null,
        updatedAtMs = 0L,
    )

    @Test
    fun putAll_preservesNullCropOnlyWithinSameFingerprint() = runTest {
        repo.putAll(listOf(row(fingerprint = "fp1", pageIndex = 0, cropLeft = 12), row(fingerprint = "fp1", pageIndex = 1)))

        repo.putAll(listOf(row(fingerprint = "fp1", pageIndex = 0, width = 110)))

        val kept = repo.getForBook("bk", "fp1").associateBy { it.pageIndex }
        assertEquals(setOf(0, 1), kept.keys)
        assertEquals(12, kept[0]?.cropLeft)
        assertEquals(110, kept[0]?.widthPx)

        // File replacement (new fingerprint): old file's crops never carry over.
        repo.putAll(listOf(row(fingerprint = "fp2", pageIndex = 0, width = 900, height = 1200)))

        assertEquals(emptyList(), repo.getForBook("bk", "fp1"))
        val newRow = repo.getForBook("bk", "fp2").single()
        assertNull(newRow.cropLeft)
        assertEquals(900, newRow.widthPx)
    }

    @Test
    fun putAll_mixedFingerprintBatchIsDeterministicAndDoesNotStrandOldFingerprint() = runTest {
        repo.putAll(listOf(row(fingerprint = "old", pageIndex = 0, cropLeft = 50), row(fingerprint = "old", pageIndex = 1, cropLeft = 60)))

        repo.putAll(
            listOf(
                row(fingerprint = "fpA", pageIndex = 0),
                row(fingerprint = "fpB", pageIndex = 0),
                row(fingerprint = "fpB", pageIndex = 1),
            ),
        )

        val all = database.localPageMetricsCacheDao().getAllForBook("bk")
        assertEquals(setOf("fpB"), all.map { it.fingerprint }.toSet())
        assertEquals(listOf(0, 1), all.map { it.pageIndex })
        assertNull(all.first { it.pageIndex == 0 }.cropLeft)
    }

    @Test
    fun updateCropRect_onlyTouchesMatchingFingerprint() = runTest {
        repo.putAll(listOf(row(fingerprint = "fp2", pageIndex = 0)))

        repo.updateCropRect("bk", "fp1", 0, 1, 2, 3, 4)
        assertNull(repo.getForBook("bk", "fp2").single().cropLeft)

        repo.updateCropRect("bk", "fp2", 0, 5, 6, 7, 8)
        val updated = repo.getForBook("bk", "fp2").single()
        assertEquals(listOf(5, 6, 7, 8), listOf(updated.cropLeft, updated.cropTop, updated.cropRight, updated.cropBottom))
    }
}
