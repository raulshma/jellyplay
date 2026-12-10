package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.database.dao.ReconciliationRow
import com.raulshma.jellyplay.core.database.dao.RecoveryRow
import com.raulshma.jellyplay.core.database.entity.DownloadEntity
import com.raulshma.jellyplay.core.model.DownloadStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Verifies the cold-start reconciliation pass behind [DownloadRecoveryCore]
 * (moved here from the app module's DownloadRecoveryInitializer test): a
 * `COMPLETED` download whose file is missing or truncated must be reset to
 * `PENDING` (so it re-downloads and the offline library self-heals), while a
 * completed row with a full file or an unverifiable legacy row (unknown size)
 * must be left alone. Also covers the stuck-downloads cleanup pass resetting
 * a `FAILED` row's byte offset to 0 when its partial is deleted, so a later
 * resume can't `Range:` against a gapped/missing file, and the stale
 * DOWNLOADING reset (bytes preserved + ungated re-enqueue through the
 * coordinator's recovery flavour).
 *
 * DAO deps are mockk fakes (the DownloadSidecarCoreTest placement precedent
 * — no shared FakeDownloadDao exists); everything on disk is real. The
 * pending-recovery pass is neutralised by returning empty query results in
 * the reconciliation tests; WorkManager is never reached (the coordinator
 * seam is a relaxed mock).
 */
class DownloadRecoveryCoreTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val downloadDao: DownloadDao = mockk(relaxed = true)
    private val downloadEnqueuer: DownloadEnqueueCoordinator = mockk(relaxed = true)

    private fun recovery() = DownloadRecoveryCore(downloadDao, downloadEnqueuer)

    private fun stubRecoveryQueriesEmpty() {
        // Neutralise recoverPendingDownloads() and cleanupStuckDownloads() so
        // recover() effectively only exercises reconciliation. Empty result
        // lists mean the loops over them never reach the enqueue seam.
        coEvery { downloadDao.getRecoveryRows(any()) } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns emptyList()
    }

    @Test
    fun `completed download with a missing file is reset to PENDING`() = runTest {
        val missingPath = File(tempFolder.root, "gone.mp4").absolutePath
        coEvery { downloadDao.getCompletedForReconciliation() } returns listOf(
            ReconciliationRow(id = "dl-1", downloadPath = missingPath, totalSizeBytes = 1_000L),
        )
        stubRecoveryQueriesEmpty()

        recovery().recover()

        coVerify { downloadDao.updateProgress("dl-1", 0L, DownloadStatus.PENDING.name) }
    }

    @Test
    fun `completed download with a truncated file is deleted and reset to PENDING`() = runTest {
        val partial = tempFolder.newFile("partial.mp4").apply {
            // Write 100 bytes; expected total is 1_000 → truncated.
            writeBytes(ByteArray(100))
        }
        coEvery { downloadDao.getCompletedForReconciliation() } returns listOf(
            ReconciliationRow(id = "dl-2", downloadPath = partial.absolutePath, totalSizeBytes = 1_000L),
        )
        stubRecoveryQueriesEmpty()

        recovery().recover()

        assertTrue("Truncated partial file should be deleted", !partial.exists())
        coVerify { downloadDao.updateProgress("dl-2", 0L, DownloadStatus.PENDING.name) }
    }

    @Test
    fun `completed download with a full-size file is left alone`() = runTest {
        val full = tempFolder.newFile("full.mp4").apply { writeBytes(ByteArray(1_000)) }
        coEvery { downloadDao.getCompletedForReconciliation() } returns listOf(
            ReconciliationRow(id = "dl-3", downloadPath = full.absolutePath, totalSizeBytes = 1_000L),
        )
        stubRecoveryQueriesEmpty()

        recovery().recover()

        assertTrue("Full file should not be deleted", full.exists())
        coVerify(exactly = 0) { downloadDao.updateProgress(any(), any(), any()) }
    }

    @Test
    fun `completed download with unknown size and an existing file is left alone`() = runTest {
        // Legacy rows pre-dating size tracking cannot be verified; resetting
        // them would force needless re-downloads of files that are fine.
        val legacy = tempFolder.newFile("legacy.mp4").apply { writeBytes(ByteArray(500)) }
        coEvery { downloadDao.getCompletedForReconciliation() } returns listOf(
            ReconciliationRow(id = "dl-4", downloadPath = legacy.absolutePath, totalSizeBytes = 0L),
        )
        stubRecoveryQueriesEmpty()

        recovery().recover()

        assertTrue("Unverifiable legacy file should not be deleted", legacy.exists())
        coVerify(exactly = 0) { downloadDao.updateProgress(any(), any(), any()) }
    }

    @Test
    fun `failed download with a partial file deletes it and zeroes its byte offset`() = runTest {
        // A FAILED multi-connection partial (scattered RandomAccessFile writes)
        // can't be appended to, so cleanup deletes the file. The byte offset
        // must also be reset to 0 — otherwise a later resume sends
        // `Range: bytes=N-` against the now-deleted file and corrupts the output.
        val partial = tempFolder.newFile("partial.mp4").apply { writeBytes(ByteArray(100)) }
        coEvery { downloadDao.getCompletedForReconciliation() } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(any()) } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns listOf(
            DownloadEntity(
                id = "dl-5",
                mediaItemId = "item-5",
                name = "Failed",
                mediaType = "MOVIE",
                downloadPath = partial.absolutePath,
                downloadUrl = "https://u",
                totalSizeBytes = 1_000L,
                downloadedBytes = 100L,
                status = DownloadStatus.FAILED.name,
            ),
        )

        recovery().recover()

        assertTrue("FAILED partial file should be deleted", !partial.exists())
        coVerify { downloadDao.updateProgress("dl-5", 0L, DownloadStatus.FAILED.name) }
    }

    @Test
    fun `stale DOWNLOADING row is reset to PENDING with bytes preserved and re-enqueued ungated`() = runTest {
        // A row a dead process left DOWNLOADING must go back to PENDING with
        // its byte offset INTACT (single-connection transfers resume from the
        // persisted offset via `Range:`), and the re-enqueue must take the
        // recovery flavour of the coordinator seam — the ungated kick, not
        // the runtime enqueue.
        coEvery { downloadDao.getCompletedForReconciliation() } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.PENDING.name) } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.DOWNLOADING.name) } returns listOf(
            RecoveryRow(id = "dl-6", downloadedBytes = 4_096L),
        )
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.QUEUED.name) } returns emptyList()

        recovery().recover()

        // Batch status-only reset: `updateStatusForIds` never touches
        // downloadedBytes, so the row's persisted resume offset survives by
        // construction instead of being written back per row.
        coVerify(exactly = 1) { downloadDao.updateStatusForIds(listOf("dl-6"), DownloadStatus.PENDING.name) }
        coVerify(exactly = 0) { downloadDao.updateProgress(any(), any(), any()) }
        coVerify { downloadEnqueuer.enqueueForRecovery("dl-6") }
        coVerify(exactly = 0) { downloadEnqueuer.enqueue("dl-6") }
    }

    @Test
    fun `stale rows reset in host-variable-sized batches and every row is re-enqueued`() = runTest {
        // DOWNLOADING + QUEUED rows are concatenated into one batch list and
        // chunked below the SQLite host-variable cap; the recovery kick still
        // runs per row.
        coEvery { downloadDao.getCompletedForReconciliation() } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.PENDING.name) } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.DOWNLOADING.name) } returns
            (0 until 500).map { RecoveryRow(id = "dl-d$it", downloadedBytes = 10L * it) }
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.QUEUED.name) } returns
            (0 until 401).map { RecoveryRow(id = "dl-q$it", downloadedBytes = 0L) }

        val batches = mutableListOf<List<String>>()
        coEvery { downloadDao.updateStatusForIds(any(), any()) } answers { batches.add(firstArg()) }

        recovery().recover()

        assertEquals(listOf(900, 1), batches.map { it.size })
        coVerify(exactly = 0) { downloadDao.updateProgress(any(), any(), any()) }
        coVerify(exactly = 1) { downloadEnqueuer.enqueueForRecovery("dl-d0") }
        coVerify(exactly = 1) { downloadEnqueuer.enqueueForRecovery("dl-q400") }
    }

    // ── CancellationException must propagate (real failures stay swallowed) ──

    @Test
    fun `cancellation during reconciliation propagates and skips pending recovery`() = runTest {
        coEvery { downloadDao.getCompletedForReconciliation() } throws CancellationException("cancelled")
        coEvery { downloadDao.getRecoveryRows(any()) } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns emptyList()

        val probe = async { recovery().recover() }
        probe.join()

        assertTrue("CE from reconciliation must cancel the caller", probe.isCancelled)
        coVerify(exactly = 0) { downloadDao.getRecoveryRows(any()) }
    }

    @Test
    fun `cancellation during pending recovery propagates`() = runTest {
        coEvery { downloadDao.getCompletedForReconciliation() } returns emptyList()
        coEvery { downloadDao.getFailedDownloads() } returns emptyList()
        coEvery { downloadDao.getRecoveryRows(DownloadStatus.PENDING.name) } throws CancellationException("cancelled")

        val probe = async { recovery().recover() }
        probe.join()

        assertTrue("CE from pending recovery must cancel the caller", probe.isCancelled)
        coVerify(exactly = 0) { downloadDao.getRecoveryRows(DownloadStatus.DOWNLOADING.name) }
        coVerify(exactly = 0) { downloadDao.getRecoveryRows(DownloadStatus.QUEUED.name) }
    }
}
