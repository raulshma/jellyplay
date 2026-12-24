package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import com.raulshma.jellyplay.core.database.entity.LocalChapterEntity
import com.raulshma.jellyplay.core.database.entity.LocalLibraryRootEntity
import com.raulshma.jellyplay.core.database.entity.LocalSeriesEntity
import com.raulshma.jellyplay.core.model.LocalBookKeys
import kotlinx.coroutines.flow.Flow

data class LocalSeriesWithCounts(
    @Embedded val series: LocalSeriesEntity,
    val unreadCount: Int,
    val chapterCount: Int,
)

@Dao
interface LocalLibraryDao {

    // ── Roots ──────────────────────────────────────────────────────────

    @Insert
    suspend fun insertRoot(root: LocalLibraryRootEntity)

    @Upsert
    suspend fun upsertRoot(root: LocalLibraryRootEntity)

    @Query("SELECT * FROM local_library_roots WHERE id = :id LIMIT 1")
    suspend fun getRootById(id: String): LocalLibraryRootEntity?

    @Query("SELECT * FROM local_library_roots WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getRootByTreeUri(treeUri: String): LocalLibraryRootEntity?

    @Query("SELECT * FROM local_library_roots WHERE detached = 0 ORDER BY addedAtMs ASC, id ASC")
    fun observeRoots(): Flow<List<LocalLibraryRootEntity>>

    @Query("SELECT * FROM local_library_roots WHERE detached = 0 ORDER BY addedAtMs ASC, id ASC")
    suspend fun getActiveRoots(): List<LocalLibraryRootEntity>

    @Query("SELECT COUNT(*) > 0 FROM local_library_roots WHERE detached = 0")
    fun observeHasConfiguredRoots(): Flow<Boolean>

    @Query("UPDATE local_library_roots SET layoutMode = :layoutMode WHERE id = :rootId")
    suspend fun updateRootLayoutMode(rootId: String, layoutMode: String)

    @Query("UPDATE local_library_roots SET detectedLayout = :detectedLayout WHERE id = :rootId")
    suspend fun updateRootDetectedLayout(rootId: String, detectedLayout: String?)

    @Query("UPDATE local_library_roots SET status = :status WHERE id = :rootId")
    suspend fun updateRootStatus(rootId: String, status: String)

    @Query("UPDATE local_library_roots SET status = :status, lastIndexedAtMs = :lastIndexedAtMs WHERE id = :rootId")
    suspend fun updateRootIndexResult(rootId: String, status: String, lastIndexedAtMs: Long)

    @Query("UPDATE local_library_roots SET detached = 0, status = :status, displayName = :displayName, layoutMode = :layoutMode WHERE id = :rootId")
    suspend fun updateRootReattachState(
        rootId: String,
        status: String,
        displayName: String,
        layoutMode: String,
    )

    @Transaction
    suspend fun relinkRoot(rootId: String, displayName: String, layoutMode: String, status: String) {
        updateRootReattachState(rootId, status = status, displayName = displayName, layoutMode = layoutMode)
        markRootSeriesMissing(rootId, false)
        markRootChaptersMissing(rootId, false)
    }

    @Query("UPDATE local_series SET missing = :missing WHERE rootId = :rootId")
    suspend fun markRootSeriesMissing(rootId: String, missing: Boolean)

    @Query(
        "UPDATE local_chapters SET missing = :missing WHERE seriesId IN " +
            "(SELECT id FROM local_series WHERE rootId = :rootId)",
    )
    suspend fun markRootChaptersMissing(rootId: String, missing: Boolean)

    @Transaction
    suspend fun markRootRowsMissing(rootId: String, missing: Boolean) {
        markRootSeriesMissing(rootId, missing)
        markRootChaptersMissing(rootId, missing)
    }

    @Transaction
    suspend fun markRootUnavailable(rootId: String, status: String) {
        updateRootStatus(rootId, status)
        markRootSeriesMissing(rootId, true)
        markRootChaptersMissing(rootId, true)
    }

    @Transaction
    suspend fun detachRoot(rootId: String) {
        setRootDetachedRow(rootId)
        markRootSeriesMissing(rootId, true)
        markRootChaptersMissing(rootId, true)
    }

    @Query("UPDATE local_library_roots SET detached = 1, status = 'UNAVAILABLE' WHERE id = :rootId")
    suspend fun setRootDetachedRow(rootId: String)

    @Query("SELECT id FROM local_chapters WHERE seriesId IN (SELECT id FROM local_series WHERE rootId = :rootId)")
    suspend fun getChapterIdsForRoot(rootId: String): List<String>

    @Query("SELECT id FROM local_series WHERE rootId = :rootId")
    suspend fun getSeriesIdsForRoot(rootId: String): List<String>

    @Query("DELETE FROM local_chapters WHERE seriesId IN (SELECT id FROM local_series WHERE rootId = :rootId)")
    suspend fun deleteChaptersForRoot(rootId: String)

    @Query("DELETE FROM local_series WHERE rootId = :rootId")
    suspend fun deleteSeriesForRoot(rootId: String)

    @Query("DELETE FROM local_library_roots WHERE id = :rootId")
    suspend fun deleteRootRow(rootId: String)

    @Query("DELETE FROM local_page_metrics_cache WHERE bookKey IN (:bookKeys)")
    suspend fun deleteMetricsForBookKeys(bookKeys: List<String>)

    @Query("DELETE FROM book_bookmarks WHERE itemId IN (:bookKeys)")
    suspend fun deleteBookmarksForBookKeys(bookKeys: List<String>)

    @Query("DELETE FROM book_annotations WHERE itemId IN (:bookKeys)")
    suspend fun deleteAnnotationsForBookKeys(bookKeys: List<String>)

    @Query("DELETE FROM book_toc_cache WHERE itemId IN (:bookKeys)")
    suspend fun deleteTocCacheForBookKeys(bookKeys: List<String>)

    /**
     * Deletes child chapters, series and the root row itself, returning the
     * deleted chapter ids so the caller (inside the same outer transaction)
     * can also clear `ReaderStore` keys and cover cache files. Child history
     * tables without CASCADE are wiped explicitly.
     */
    @Transaction
    suspend fun deleteRootAndChildren(rootId: String): List<String> {
        val chapterIds = getChapterIdsForRoot(rootId)
        deleteChaptersForRoot(rootId)
        deleteSeriesForRoot(rootId)
        deleteRootRow(rootId)
        return chapterIds
    }

    /** Wipes `local:<chapterId>`-keyed mark/TOC/metrics rows (chunked under SQLite's bind limit). */
    suspend fun deleteLocalMarksAndMetrics(chapterIds: List<String>) {
        chapterIds.map { LocalBookKeys.forChapter(it) }.chunked(SQL_IN_CHUNK).forEach { chunk ->
            deleteBookmarksForBookKeys(chunk)
            deleteAnnotationsForBookKeys(chunk)
            deleteTocCacheForBookKeys(chunk)
            deleteMetricsForBookKeys(chunk)
        }
    }

    // ── Series ─────────────────────────────────────────────────────────

    @Insert
    suspend fun insertSeries(series: List<LocalSeriesEntity>)

    @Upsert
    suspend fun upsertSeries(series: List<LocalSeriesEntity>)

    @Query("SELECT * FROM local_series WHERE id = :id LIMIT 1")
    suspend fun getSeriesById(id: String): LocalSeriesEntity?

    @Query("SELECT * FROM local_series WHERE id = :seriesId LIMIT 1")
    fun observeSeriesRowById(seriesId: String): Flow<LocalSeriesEntity?>

    @Query("SELECT * FROM local_series WHERE rootId = :rootId")
    suspend fun getSeriesByRootId(rootId: String): List<LocalSeriesEntity>

    @Query(
        """
        SELECT s.*,
            (SELECT COUNT(*) FROM local_chapters c WHERE c.seriesId = s.id AND c.isRead = 0 AND c.missing = 0) AS unreadCount,
            (SELECT COUNT(*) FROM local_chapters c WHERE c.seriesId = s.id AND c.missing = 0) AS chapterCount
        FROM local_series s
        INNER JOIN local_library_roots r ON r.id = s.rootId AND r.detached = 0
        ORDER BY s.title COLLATE NOCASE ASC, s.id ASC
        """,
    )
    fun observeSeriesWithCounts(): Flow<List<LocalSeriesWithCounts>>

    @Query(
        """
        SELECT s.*,
            (SELECT COUNT(*) FROM local_chapters c WHERE c.seriesId = s.id AND c.isRead = 0 AND c.missing = 0) AS unreadCount,
            (SELECT COUNT(*) FROM local_chapters c WHERE c.seriesId = s.id AND c.missing = 0) AS chapterCount
        FROM local_series s
        INNER JOIN local_library_roots r ON r.id = s.rootId AND r.detached = 0
        WHERE s.rootId = :rootId
        ORDER BY s.title COLLATE NOCASE ASC, s.id ASC
        """,
    )
    fun observeSeriesWithCountsForRoot(rootId: String): Flow<List<LocalSeriesWithCounts>>

    @Query("UPDATE local_series SET sortDescending = :descending WHERE id = :seriesId")
    suspend fun updateSeriesSortDescending(seriesId: String, descending: Boolean)

    @Query("UPDATE local_series SET coverCacheKey = :coverCacheKey, coverFingerprint = :coverFingerprint WHERE id = :seriesId")
    suspend fun updateSeriesCover(seriesId: String, coverCacheKey: String?, coverFingerprint: String?)

    @Query("UPDATE local_series SET coverCacheKey = NULL, coverFingerprint = NULL")
    suspend fun clearAllCoverRefs()

    @Query("UPDATE local_series SET lastReadAtMs = :lastReadAtMs, lastReadChapterId = :lastReadChapterId WHERE id = :seriesId")
    suspend fun updateSeriesLastRead(seriesId: String, lastReadAtMs: Long?, lastReadChapterId: String?)

    @Query("UPDATE local_series SET missing = :missing WHERE id IN (:seriesIds)")
    suspend fun setSeriesMissingInternal(seriesIds: List<String>, missing: Boolean)

    @Query("UPDATE local_series SET missing = 0 WHERE rootId = :rootId AND id IN (:keepIds)")
    suspend fun markSeriesPresentInternal(rootId: String, keepIds: List<String>)

    @Transaction
    suspend fun markSeriesMissingExcept(rootId: String, keepIds: List<String>) {
        markRootSeriesMissing(rootId, true)
        keepIds.chunked(SQL_IN_CHUNK).forEach { chunk -> markSeriesPresentInternal(rootId, chunk) }
    }

    @Transaction
    suspend fun setSeriesMissing(seriesIds: List<String>, missing: Boolean) {
        seriesIds.chunked(SQL_IN_CHUNK).forEach { chunk -> setSeriesMissingInternal(chunk, missing) }
    }

    // ── Chapters ───────────────────────────────────────────────────────

    @Insert
    suspend fun insertChapters(chapters: List<LocalChapterEntity>)

    @Upsert
    suspend fun upsertChapters(chapters: List<LocalChapterEntity>)

    @Query("SELECT * FROM local_chapters WHERE id = :id LIMIT 1")
    suspend fun getChapterById(id: String): LocalChapterEntity?

    @Query("SELECT * FROM local_chapters WHERE seriesId = :seriesId ORDER BY sortOrder ASC, rawFileName ASC")
    fun observeChapters(seriesId: String): Flow<List<LocalChapterEntity>>

    @Query("SELECT * FROM local_chapters WHERE seriesId = :seriesId ORDER BY sortOrder ASC, rawFileName ASC")
    suspend fun getChaptersBySeries(seriesId: String): List<LocalChapterEntity>

    @Query("SELECT c.* FROM local_chapters c INNER JOIN local_series s ON s.id = c.seriesId WHERE s.rootId = :rootId")
    suspend fun getChaptersByRoot(rootId: String): List<LocalChapterEntity>

    @Query("UPDATE local_chapters SET sortOrder = :sortOrder WHERE id = :chapterId")
    suspend fun updateChapterSortOrder(chapterId: String, sortOrder: Int)

    @Transaction
    suspend fun updateChapterSortOrders(chapterIds: List<String>, sortOrders: List<Int>) {
        require(chapterIds.size == sortOrders.size)
        chapterIds.zip(sortOrders).forEach { (id, order) -> updateChapterSortOrder(id, order) }
    }

    @Query("UPDATE local_chapters SET missing = :missing WHERE id IN (:chapterIds)")
    suspend fun setChaptersMissingInternal(chapterIds: List<String>, missing: Boolean)

    @Transaction
    suspend fun setChaptersMissing(chapterIds: List<String>, missing: Boolean) {
        chapterIds.chunked(SQL_IN_CHUNK).forEach { chunk -> setChaptersMissingInternal(chunk, missing) }
    }

    @Query("UPDATE local_chapters SET missing = 0 WHERE seriesId = :seriesId AND id IN (:keepIds)")
    suspend fun markChaptersPresentInternal(seriesId: String, keepIds: List<String>)

    @Query("UPDATE local_chapters SET missing = 1 WHERE seriesId = :seriesId")
    suspend fun markAllChaptersMissingForSeries(seriesId: String)

    @Transaction
    suspend fun markChaptersMissingExcept(seriesId: String, keepIds: List<String>) {
        markAllChaptersMissingForSeries(seriesId)
        keepIds.chunked(SQL_IN_CHUNK).forEach { chunk -> markChaptersPresentInternal(seriesId, chunk) }
    }

    @Query("UPDATE local_chapters SET positionTicks = :positionTicks, lastReadAtMs = :lastReadAtMs WHERE id = :chapterId")
    suspend fun updateProgress(chapterId: String, positionTicks: Long, lastReadAtMs: Long)

    @Query("UPDATE local_chapters SET pageCount = :pageCount WHERE id = :chapterId")
    suspend fun updateChapterPageCount(chapterId: String, pageCount: Int)

    @Query("UPDATE local_chapters SET isRead = :isRead, readAtMs = :readAtMs WHERE id = :chapterId")
    suspend fun setChapterRead(chapterId: String, isRead: Boolean, readAtMs: Long?)

    @Transaction
    suspend fun setChaptersRead(chapterIds: List<String>, isRead: Boolean, readAtMs: Long?) {
        chapterIds.chunked(SQL_IN_CHUNK).forEach { chunk ->
            chunk.forEach { setChapterRead(it, isRead, if (isRead) readAtMs else null) }
        }
    }

    @Transaction
    suspend fun recordChapterProgress(
        chapterId: String,
        positionTicks: Long,
        pageCount: Int?,
        lastReadAtMs: Long,
        seriesId: String,
    ) {
        updateProgress(chapterId, positionTicks, lastReadAtMs)
        if (pageCount != null && pageCount > 0) updateChapterPageCount(chapterId, pageCount)
        updateSeriesLastRead(seriesId, lastReadAtMs, chapterId)
    }

    private companion object {
        const val SQL_IN_CHUNK = 500
    }
}
