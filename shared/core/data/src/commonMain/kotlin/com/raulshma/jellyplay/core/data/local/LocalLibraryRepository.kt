package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.withTransaction
import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.dao.LocalLibraryDao
import com.raulshma.jellyplay.core.database.dao.LocalSeriesWithCounts
import com.raulshma.jellyplay.core.database.entity.LocalChapterEntity
import com.raulshma.jellyplay.core.database.entity.LocalLibraryRootEntity
import com.raulshma.jellyplay.core.database.entity.LocalSeriesEntity
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalBookKeys
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.model.stableLocalId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

interface LocalLibraryRepository {
    fun observeRoots(): Flow<List<LocalLibraryRoot>>

    fun observeHasConfiguredRoots(): Flow<Boolean>

    fun observeSeries(): Flow<List<LocalSeries>>

    /** Chapters of [seriesId] ordered by `sortOrder` ascending unless `sortDescending` is set. */
    fun observeChapters(seriesId: String): Flow<List<LocalChapter>>

    suspend fun getChapter(chapterId: String): LocalChapter?

    suspend fun getSeries(seriesId: String): LocalSeries?

    suspend fun getRoot(rootId: String): LocalLibraryRoot?

    suspend fun getActiveRoots(): List<LocalLibraryRoot>

    suspend fun addOrRelinkRoot(treeUri: String, displayName: String, layoutMode: RootLayoutMode): LocalLibraryRoot

    suspend fun updateRootLayoutMode(rootId: String, layoutMode: RootLayoutMode)

    suspend fun setRootStatus(rootId: String, status: LocalRootStatus)

    suspend fun removeRoot(rootId: String, deleteProgressAndBookmarks: Boolean)

    suspend fun updateChapterProgress(chapterId: String, positionTicks: Long, pageCount: Int)

    suspend fun setChaptersRead(chapterIds: List<String>, isRead: Boolean)

    suspend fun setSeriesSortDescending(seriesId: String, descending: Boolean)

    // ── Scanner write/read helpers (all progress-preserving) ──────────────

    suspend fun getExistingSeries(rootId: String): List<LocalSeries>

    suspend fun getExistingChapters(rootId: String): List<LocalChapter>

    /**
     * Atomically merges and upserts [series] and [chapters] for [rootId]
     * (reusing existing row ids per `relativePath` and preserving user/progress
     * fields) without running the missing sweep.
     */
    suspend fun upsertScannedRows(rootId: String, series: List<LocalSeries>, chapters: List<LocalChapter>)

    /**
     * Marks unseen series and chapters `missing = 1` (never deletes rows) and
     * records the completed root scan status/timestamp/detected layout.
     */
    suspend fun finishRootScan(
        rootId: String,
        presentSeriesIds: List<String>,
        seenChapterIdsBySeries: Map<String, List<String>>,
        status: LocalRootStatus,
        indexedAtMs: Long,
        detectedLayout: RootLayoutMode?,
    )

    suspend fun markRootUnavailable(rootId: String, status: LocalRootStatus)

    suspend fun updateSeriesCover(seriesId: String, coverCacheKey: String?, coverFingerprint: String?)

    /** Clears all stored cover cache keys and fingerprints on series rows. */
    suspend fun clearAllCoverRefs()
}

class LocalLibraryRepositoryImpl(
    private val database: JellyPlayDatabase,
    private val timeSource: EpochMillisSource,
    private val readerStore: ReaderStore? = null,
    private val coverCache: LocalCoverCache? = null,
) : LocalLibraryRepository {

    private val dao: LocalLibraryDao get() = database.localLibraryDao()

    override fun observeRoots(): Flow<List<LocalLibraryRoot>> =
        dao.observeRoots().map { rows -> rows.map { it.toDomain() } }

    override fun observeHasConfiguredRoots(): Flow<Boolean> = dao.observeHasConfiguredRoots()

    override fun observeSeries(): Flow<List<LocalSeries>> =
        dao.observeSeriesWithCounts().map { rows -> rows.map { it.toDomain() } }

    override fun observeChapters(seriesId: String): Flow<List<LocalChapter>> =
        combine(
            dao.observeChapters(seriesId),
            dao.observeSeriesRowById(seriesId)
                .map { it?.sortDescending ?: false }
                .distinctUntilChanged(),
        ) { rows, descending ->
            val mapped = rows.map { it.toDomain() }
            if (descending) mapped.asReversed() else mapped
        }

    override suspend fun getChapter(chapterId: String): LocalChapter? =
        dao.getChapterById(chapterId)?.toDomain()

    override suspend fun getSeries(seriesId: String): LocalSeries? {
        val entity = dao.getSeriesById(seriesId) ?: return null
        val chapters = dao.getChaptersBySeries(seriesId)
        return entity.toDomain(
            unreadCount = chapters.count { !it.missing && !it.isRead },
            chapterCount = chapters.count { !it.missing },
        )
    }

    override suspend fun getRoot(rootId: String): LocalLibraryRoot? =
        dao.getRootById(rootId)?.toDomain()

    override suspend fun getActiveRoots(): List<LocalLibraryRoot> =
        dao.getActiveRoots().map { it.toDomain() }

    override suspend fun addOrRelinkRoot(
        treeUri: String,
        displayName: String,
        layoutMode: RootLayoutMode,
    ): LocalLibraryRoot {
        val existing = dao.getRootByTreeUri(treeUri)
        if (existing != null) {
            if (existing.detached) {
                dao.relinkRoot(existing.id, displayName, layoutMode.name, LocalRootStatus.AVAILABLE.name)
            } else {
                dao.upsertRoot(
                    existing.copy(
                        displayName = displayName,
                        layoutMode = layoutMode.name,
                    ),
                )
            }
            return dao.getRootById(existing.id)!!.toDomain()
        }
        val entity = LocalLibraryRootEntity(
            id = stableLocalId(treeUri),
            treeUri = treeUri,
            displayName = displayName,
            layoutMode = layoutMode.name,
            status = LocalRootStatus.AVAILABLE.name,
            addedAtMs = timeSource.nowEpochMillis(),
        )
        dao.insertRoot(entity)
        return entity.toDomain()
    }

    override suspend fun updateRootLayoutMode(rootId: String, layoutMode: RootLayoutMode) {
        dao.updateRootLayoutMode(rootId, layoutMode.name)
    }

    override suspend fun setRootStatus(rootId: String, status: LocalRootStatus) {
        dao.updateRootStatus(rootId, status.name)
    }

    override suspend fun removeRoot(rootId: String, deleteProgressAndBookmarks: Boolean) {
        if (!deleteProgressAndBookmarks) {
            dao.detachRoot(rootId)
            return
        }
        val seriesIds = dao.getSeriesIdsForRoot(rootId)
        val chapterIds = database.withTransaction {
            val ids = dao.deleteRootAndChildren(rootId)
            dao.deleteLocalMarksAndMetrics(ids)
            ids
        }
        // DataStore + cache-dir files sit outside Room: clean them AFTER the DB commit
        // so a slow file delete never extends the SQLite write transaction.
        readerStore?.let { store ->
            for (id in chapterIds) {
                runCatchingRethrowingCancellation {
                    store.clearBookPreferences(LocalBookKeys.forChapter(id))
                }
            }
            for (seriesId in seriesIds) {
                runCatchingRethrowingCancellation {
                    store.clearSeriesProfile(seriesId)
                }
            }
        }
        coverCache?.let { cache ->
            for (seriesId in seriesIds) {
                runCatchingRethrowingCancellation { cache.deleteCover(seriesId) }
            }
        }
    }

    override suspend fun updateChapterProgress(chapterId: String, positionTicks: Long, pageCount: Int) {
        val existing = dao.getChapterById(chapterId) ?: return
        dao.recordChapterProgress(
            chapterId = chapterId,
            positionTicks = positionTicks,
            pageCount = pageCount.takeIf { it > 0 },
            lastReadAtMs = timeSource.nowEpochMillis(),
            seriesId = existing.seriesId,
        )
    }

    override suspend fun setChaptersRead(chapterIds: List<String>, isRead: Boolean) {
        dao.setChaptersRead(chapterIds, isRead, timeSource.nowEpochMillis())
    }

    override suspend fun setSeriesSortDescending(seriesId: String, descending: Boolean) {
        dao.updateSeriesSortDescending(seriesId, descending)
    }

    override suspend fun getExistingSeries(rootId: String): List<LocalSeries> =
        dao.getSeriesByRootId(rootId).map { it.toDomain() }

    override suspend fun getExistingChapters(rootId: String): List<LocalChapter> =
        dao.getChaptersByRoot(rootId).map { it.toDomain() }

    override suspend fun upsertScannedRows(
        rootId: String,
        series: List<LocalSeries>,
        chapters: List<LocalChapter>,
    ) {
        if (series.isEmpty() && chapters.isEmpty()) return
        database.withTransaction {
            val existingSeriesRows = dao.getSeriesByRootId(rootId)
            val existingSeriesById = existingSeriesRows.associateBy { it.id }
            val existingSeriesByRel = existingSeriesRows.associateBy { it.relativePath }

            val idRemap = mutableMapOf<String, String>()
            val mergedSeries = series.map { s ->
                val existing = existingSeriesById[s.id] ?: existingSeriesByRel[s.relativePath]
                val targetId = existing?.id ?: s.id
                if (targetId != s.id) idRemap[s.id] = targetId
                val merged = if (existing != null) {
                    s.copy(
                        id = targetId,
                        sortDescending = existing.sortDescending,
                        lastReadAtMs = existing.lastReadAtMs ?: s.lastReadAtMs,
                        lastReadChapterId = existing.lastReadChapterId ?: s.lastReadChapterId,
                        coverCacheKey = s.coverCacheKey ?: existing.coverCacheKey,
                        coverFingerprint = s.coverFingerprint ?: existing.coverFingerprint,
                    )
                } else {
                    s
                }.copy(missing = false)
                merged.toEntity()
            }

            val existingChaptersByKey = dao.getChaptersByRoot(rootId)
                .associateBy { it.seriesId to it.relativePath }
            val mergedChapters = chapters.map { c ->
                val mappedSeriesId = idRemap[c.seriesId] ?: c.seriesId
                val keyed = c.copy(seriesId = mappedSeriesId)
                val existing = existingChaptersByKey[mappedSeriesId to c.relativePath]
                if (existing != null) {
                    c.copy(
                        id = existing.id,
                        seriesId = existing.seriesId,
                        positionTicks = existing.positionTicks,
                        isRead = existing.isRead,
                        pageCount = if (c.pageCount > 0) c.pageCount else existing.pageCount,
                        lastReadAtMs = existing.lastReadAtMs,
                        readAtMs = existing.readAtMs,
                        missing = false,
                    ).toEntity()
                } else {
                    keyed.copy(missing = false).toEntity()
                }
            }
            if (mergedSeries.isNotEmpty()) dao.upsertSeries(mergedSeries)
            if (mergedChapters.isNotEmpty()) dao.upsertChapters(mergedChapters)
        }
    }

    override suspend fun finishRootScan(
        rootId: String,
        presentSeriesIds: List<String>,
        seenChapterIdsBySeries: Map<String, List<String>>,
        status: LocalRootStatus,
        indexedAtMs: Long,
        detectedLayout: RootLayoutMode?,
    ) {
        database.withTransaction {
            dao.markSeriesMissingExcept(rootId, presentSeriesIds)
            val allSeriesIds = dao.getSeriesByRootId(rootId).map { it.id }.distinct()
            for (seriesId in allSeriesIds) {
                dao.markChaptersMissingExcept(seriesId, seenChapterIdsBySeries[seriesId].orEmpty())
            }
            dao.updateRootIndexResult(rootId, status.name, indexedAtMs)
            dao.updateRootDetectedLayout(rootId, detectedLayout?.name)
        }
    }

    override suspend fun markRootUnavailable(rootId: String, status: LocalRootStatus) {
        dao.markRootUnavailable(rootId, status.name)
    }

    override suspend fun updateSeriesCover(seriesId: String, coverCacheKey: String?, coverFingerprint: String?) {
        dao.updateSeriesCover(seriesId, coverCacheKey, coverFingerprint)
    }

    override suspend fun clearAllCoverRefs() {
        dao.clearAllCoverRefs()
    }
}

// ── Entity ↔ domain mappers (defensive on stored enum strings) ────────────

private fun LocalLibraryRootEntity.toDomain() = LocalLibraryRoot(
    id = id,
    treeUri = treeUri,
    displayName = displayName,
    layoutMode = storedLayout(layoutMode) ?: RootLayoutMode.AUTO,
    detectedLayout = detectedLayout?.let(::storedLayout),
    status = LocalRootStatus.entries.firstOrNull { it.name == status } ?: LocalRootStatus.UNAVAILABLE,
    detached = detached,
    lastIndexedAtMs = lastIndexedAtMs,
    addedAtMs = addedAtMs,
)

private fun LocalSeriesEntity.toDomain(unreadCount: Int = 0, chapterCount: Int = 0) = LocalSeries(
    id = id,
    rootId = rootId,
    relativePath = relativePath,
    sourceName = sourceName,
    title = title,
    summary = summary,
    authors = authors,
    genres = genres,
    tags = tags,
    statusText = statusText,
    languageIso = languageIso,
    comicInfoManga = comicInfoManga,
    comicInfoWeb = comicInfoWeb,
    coverCacheKey = coverCacheKey,
    coverFingerprint = coverFingerprint,
    sortDescending = sortDescending,
    lastReadAtMs = lastReadAtMs,
    lastReadChapterId = lastReadChapterId,
    missing = missing,
    unreadCount = unreadCount,
    chapterCount = chapterCount,
)

private fun LocalSeriesWithCounts.toDomain() =
    series.toDomain(unreadCount = unreadCount, chapterCount = chapterCount)

private fun LocalSeries.toEntity() = LocalSeriesEntity(
    id = id,
    rootId = rootId,
    relativePath = relativePath,
    sourceName = sourceName,
    title = title,
    summary = summary,
    authors = authors,
    genres = genres,
    tags = tags,
    statusText = statusText,
    languageIso = languageIso,
    comicInfoManga = comicInfoManga,
    comicInfoWeb = comicInfoWeb,
    coverCacheKey = coverCacheKey,
    coverFingerprint = coverFingerprint,
    sortDescending = sortDescending,
    lastReadAtMs = lastReadAtMs,
    lastReadChapterId = lastReadChapterId,
    missing = missing,
)

private fun LocalChapterEntity.toDomain() = LocalChapter(
    id = id,
    seriesId = seriesId,
    relativePath = relativePath,
    documentUri = documentUri,
    format = LocalEntryFormat.fromStoredName(format) ?: LocalEntryFormat.CBZ,
    rawFileName = rawFileName,
    displayTitle = displayTitle,
    volumeNumber = volumeNumber,
    chapterNumber = chapterNumber,
    sortOrder = sortOrder,
    sizeBytes = sizeBytes,
    lastModifiedMs = lastModifiedMs,
    pageCount = pageCount,
    positionTicks = positionTicks,
    isRead = isRead,
    lastReadAtMs = lastReadAtMs,
    readAtMs = readAtMs,
    missing = missing,
)

private fun LocalChapter.toEntity() = LocalChapterEntity(
    id = id,
    seriesId = seriesId,
    relativePath = relativePath,
    documentUri = documentUri,
    format = format.name,
    rawFileName = rawFileName,
    displayTitle = displayTitle,
    volumeNumber = volumeNumber,
    chapterNumber = chapterNumber,
    sortOrder = sortOrder,
    sizeBytes = sizeBytes,
    lastModifiedMs = lastModifiedMs,
    pageCount = pageCount,
    positionTicks = positionTicks,
    isRead = isRead,
    lastReadAtMs = lastReadAtMs,
    readAtMs = readAtMs,
    missing = missing,
)

/** Previously saved layouts used a provider prefix. Preserve explicit choices across upgrades. */
internal fun storedLayout(raw: String): RootLayoutMode? =
    RootLayoutMode.entries.firstOrNull { it.name == raw } ?: when {
        raw.endsWith("_DOWNLOADS") -> RootLayoutMode.SOURCE_DOWNLOADS
        raw.endsWith("_LOCAL") -> RootLayoutMode.SERIES_FOLDERS
        else -> null
    }
