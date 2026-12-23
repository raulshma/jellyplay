package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.database.dao.LocalPageMetricsCacheDao
import com.raulshma.jellyplay.core.database.entity.LocalPageMetricsCacheEntity
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics

interface LocalPageMetricsRepository {
    suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetrics>

    /**
     * Upserts [rows] preserving non-null cached crop rects when an incoming row
     * carries `null` crops, and evicts rows of other fingerprints for the same
     * books so a changed file never mixes old and new dimensions.
     */
    suspend fun putAll(rows: List<LocalPageMetrics>)

    suspend fun updateCropRect(
        bookKey: String,
        pageIndex: Int,
        cropLeft: Int?,
        cropTop: Int?,
        cropRight: Int?,
        cropBottom: Int?,
    )

    suspend fun deleteForBook(bookKey: String)

    suspend fun deleteForBooks(bookKeys: List<String>)

    suspend fun evictOldest(keepCount: Int)

    suspend fun clear()
}

class LocalPageMetricsRepositoryImpl(
    private val dao: LocalPageMetricsCacheDao,
    private val timeSource: EpochMillisSource,
) : LocalPageMetricsRepository {

    override suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetrics> =
        dao.getForBook(bookKey, fingerprint).map { it.toDomain() }

    override suspend fun putAll(rows: List<LocalPageMetrics>) {
        if (rows.isEmpty()) return
        val now = timeSource.nowEpochMillis()
        for ((bookKey, bookRows) in rows.groupBy { it.bookKey }) {
            val existingByPage = dao.getAllForBook(bookKey).associateBy { it.pageIndex }
            for ((fingerprint, fpRows) in bookRows.groupBy { it.fingerprint }) {
                dao.deleteOtherFingerprints(bookKey, fingerprint)
                dao.upsertAll(
                    fpRows.map { row ->
                        val existing = existingByPage[row.pageIndex]
                        val keepExistingCrop = row.cropLeft == null && row.cropTop == null &&
                            row.cropRight == null && row.cropBottom == null
                        LocalPageMetricsCacheEntity(
                            bookKey = row.bookKey,
                            fingerprint = row.fingerprint,
                            pageIndex = row.pageIndex,
                            widthPx = row.widthPx,
                            heightPx = row.heightPx,
                            cropLeft = if (keepExistingCrop) existing?.cropLeft else row.cropLeft,
                            cropTop = if (keepExistingCrop) existing?.cropTop else row.cropTop,
                            cropRight = if (keepExistingCrop) existing?.cropRight else row.cropRight,
                            cropBottom = if (keepExistingCrop) existing?.cropBottom else row.cropBottom,
                            updatedAtMs = now,
                        )
                    },
                )
            }
        }
    }

    override suspend fun updateCropRect(
        bookKey: String,
        pageIndex: Int,
        cropLeft: Int?,
        cropTop: Int?,
        cropRight: Int?,
        cropBottom: Int?,
    ) {
        dao.updateCropRect(
            bookKey = bookKey,
            pageIndex = pageIndex,
            cropLeft = cropLeft,
            cropTop = cropTop,
            cropRight = cropRight,
            cropBottom = cropBottom,
            updatedAtMs = timeSource.nowEpochMillis(),
        )
    }

    override suspend fun deleteForBook(bookKey: String) {
        dao.deleteForBook(bookKey)
    }

    override suspend fun deleteForBooks(bookKeys: List<String>) {
        dao.deleteForBooks(bookKeys)
    }

    override suspend fun evictOldest(keepCount: Int) {
        require(keepCount >= 0) { "keepCount must be >= 0" }
        dao.evictOldest(keepCount)
    }

    override suspend fun clear() {
        dao.clear()
    }

    private fun LocalPageMetricsCacheEntity.toDomain() = LocalPageMetrics(
        bookKey = bookKey,
        fingerprint = fingerprint,
        pageIndex = pageIndex,
        widthPx = widthPx,
        heightPx = heightPx,
        cropLeft = cropLeft,
        cropTop = cropTop,
        cropRight = cropRight,
        cropBottom = cropBottom,
        updatedAtMs = updatedAtMs,
    )
}
