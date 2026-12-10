package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.database.dao.DownloadPolicyDao
import com.raulshma.jellyplay.core.database.entity.SeriesDownloadPolicyEntity
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.SystemTimeSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * Direct pin for the extracted [SeriesDownloadPolicyCore]: the armSeries
 * insert / blank-name-backfill / no-clobber semantics shared by the repository
 * forward and the writer's implicit-arm funnel, plus the manualArmSeries
 * NEVER-tombstone flip. The same bodies stay pinned at repository level by
 * DownloadRepositoryImplPolicyTest (androidHostTest) through the forwards;
 * this suite exercises the core on its own over mockk DAOs (the
 * OfflineDownloadWriterCoreTest idiom).
 */
class SeriesDownloadPolicyCoreTest {

    private val downloadPolicyDao: DownloadPolicyDao = mockk(relaxed = true)
    private val downloadDao: DownloadDao = mockk(relaxed = true)
    private val database: JellyPlayDatabase = mockk(relaxed = true)

    private fun core() = SeriesDownloadPolicyCore(
        downloadPolicyDao = downloadPolicyDao,
        downloadDao = downloadDao,
        database = database,
        timeSource = SystemTimeSource(),
    )

    @BeforeTest
    fun setup() {
        // manualArmSeries runs its read + flip + insert inside one
        // withTransaction; stub the module's KMP helper to run inline
        // (the OfflineRepositoryImplArtworkTest idiom).
        mockkStatic("com.raulshma.jellyplay.core.data.repository.RoomTransactionsKt")
        coEvery { database.withTransaction(any<suspend () -> Any?>()) } coAnswers {
            secondArg<suspend () -> Any?>().invoke()
        }
    }

    @AfterTest
    fun tearDown() {
        unmockkStatic("com.raulshma.jellyplay.core.data.repository.RoomTransactionsKt")
    }

    @Test
    fun `armSeries inserts a FOLLOW_GLOBAL arm when no row exists`() = runTest {
        coEvery { downloadPolicyDao.getPolicyBySeriesId("s1") } returns null

        core().armSeries("s1", "Series One")

        coVerify(exactly = 1) {
            downloadPolicyDao.insertPolicyIfAbsent(
                SeriesDownloadPolicyEntity("s1", "FOLLOW_GLOBAL", "Series One"),
            )
        }
        coVerify(exactly = 0) { downloadPolicyDao.upsertPolicy(any()) }
        coVerify(exactly = 0) { downloadPolicyDao.updatePolicySeriesName(any(), any()) }
    }

    @Test
    fun `armSeries backfills a blank arm display name`() = runTest {
        coEvery { downloadPolicyDao.getPolicyBySeriesId("s1") } returns
            SeriesDownloadPolicyEntity("s1", "FOLLOW_GLOBAL", "")

        core().armSeries("s1", "Series One")

        coVerify(exactly = 0) { downloadPolicyDao.insertPolicyIfAbsent(any()) }
        coVerify(exactly = 1) { downloadPolicyDao.updatePolicySeriesName("s1", "Series One") }
    }

    @Test
    fun `armSeries never clobbers an existing NEVER tombstone`() = runTest {
        coEvery { downloadPolicyDao.getPolicyBySeriesId("s1") } returns
            SeriesDownloadPolicyEntity("s1", AutoDownloadMode.NEVER.name, "Series One")

        core().armSeries("s1", "Renamed")

        // Add-only: armSeries alone never flips a tombstone (manualArmSeries
        // owns that) and never overwrites a set display name.
        coVerify(exactly = 0) { downloadPolicyDao.insertPolicyIfAbsent(any()) }
        coVerify(exactly = 0) { downloadPolicyDao.upsertPolicy(any()) }
        coVerify(exactly = 0) { downloadPolicyDao.updatePolicySeriesName(any(), any()) }
    }

    @Test
    fun `manualArmSeries flips a raw NEVER tombstone back to FOLLOW_GLOBAL`() = runTest {
        coEvery { downloadPolicyDao.getPolicyBySeriesId("s1") } returns
            SeriesDownloadPolicyEntity("s1", "NEVER", "Series One")

        core().manualArmSeries("s1", "Series One")

        coVerify(exactly = 1) {
            downloadPolicyDao.upsertPolicy(SeriesDownloadPolicyEntity("s1", "FOLLOW_GLOBAL", "Series One"))
        }
        coVerify(exactly = 0) { downloadPolicyDao.insertPolicyIfAbsent(any()) }
        coVerify(exactly = 0) { downloadPolicyDao.deleteSuggestionsBySeriesId(any()) }
    }

    @Test
    fun `manualArmSeries inserts a FOLLOW_GLOBAL arm when no row exists`() = runTest {
        coEvery { downloadPolicyDao.getPolicyBySeriesId("s1") } returns null

        core().manualArmSeries("s1", "Series One")

        coVerify(exactly = 1) {
            downloadPolicyDao.insertPolicyIfAbsent(
                SeriesDownloadPolicyEntity("s1", "FOLLOW_GLOBAL", "Series One"),
            )
        }
        coVerify(exactly = 0) { downloadPolicyDao.upsertPolicy(any()) }
    }
}
