package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.raulshma.jellyplay.core.database.entity.LocalPageMetricsCacheEntity

@Dao
interface LocalPageMetricsCacheDao {

    @Query("SELECT * FROM local_page_metrics_cache WHERE bookKey = :bookKey AND fingerprint = :fingerprint ORDER BY pageIndex ASC")
    suspend fun getForBook(bookKey: String, fingerprint: String): List<LocalPageMetricsCacheEntity>

    @Query("SELECT * FROM local_page_metrics_cache WHERE bookKey = :bookKey ORDER BY pageIndex ASC")
    suspend fun getAllForBook(bookKey: String): List<LocalPageMetricsCacheEntity>

    @Upsert
    suspend fun upsertAll(rows: List<LocalPageMetricsCacheEntity>)

    @Query(
        "UPDATE local_page_metrics_cache SET cropLeft = :cropLeft, cropTop = :cropTop, " +
            "cropRight = :cropRight, cropBottom = :cropBottom, updatedAtMs = :updatedAtMs " +
            "WHERE bookKey = :bookKey AND pageIndex = :pageIndex",
    )
    suspend fun updateCropRect(
        bookKey: String,
        pageIndex: Int,
        cropLeft: Int?,
        cropTop: Int?,
        cropRight: Int?,
        cropBottom: Int?,
        updatedAtMs: Long,
    )

    @Query("DELETE FROM local_page_metrics_cache WHERE bookKey = :bookKey")
    suspend fun deleteForBook(bookKey: String)

    @Query("DELETE FROM local_page_metrics_cache WHERE bookKey IN (:bookKeys)")
    suspend fun deleteForBooksInternal(bookKeys: List<String>)

    suspend fun deleteForBooks(bookKeys: List<String>) {
        bookKeys.chunked(500).forEach { chunk -> deleteForBooksInternal(chunk) }
    }

    @Query("DELETE FROM local_page_metrics_cache WHERE bookKey = :bookKey AND fingerprint != :keepFingerprint")
    suspend fun deleteOtherFingerprints(bookKey: String, keepFingerprint: String)

    @Query(
        "DELETE FROM local_page_metrics_cache WHERE rowid NOT IN (" +
            "SELECT rowid FROM local_page_metrics_cache ORDER BY updatedAtMs DESC, rowid DESC LIMIT :keepCount)",
    )
    suspend fun evictOldest(keepCount: Int)

    @Query("DELETE FROM local_page_metrics_cache")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM local_page_metrics_cache")
    suspend fun count(): Int
}
