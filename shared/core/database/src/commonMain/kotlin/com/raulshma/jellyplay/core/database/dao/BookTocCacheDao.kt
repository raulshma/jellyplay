package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.raulshma.jellyplay.core.database.entity.BookTocCacheEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for the book TOC cache (`book_toc_cache`). Follows the
 * Flow-for-observe / suspend-for-write convention of the other reader DAOs
 * ([BookBookmarkDao]); the repository owns the JSON decode and the
 * write-decision logic — this surface only persists and observes.
 */
@Dao
interface BookTocCacheDao {

    @Upsert
    suspend fun upsert(cache: BookTocCacheEntity)

    @Query("SELECT * FROM book_toc_cache WHERE itemId = :itemId")
    fun observeByItemId(itemId: String): Flow<BookTocCacheEntity?>

    @Query("SELECT * FROM book_toc_cache WHERE itemId = :itemId")
    suspend fun getByItemId(itemId: String): BookTocCacheEntity?

    /**
     * Narrow `(itemId, format, pageCount)` projection for exactly [itemIds] —
     * the Continue Reading progress-bar lookup only needs the page count, so
     * this avoids loading and decoding the full table-of-contents JSON per
     * book. Owner rows whose stored format no longer parses are still
     * rejected by the repository (same contract as [getByItemId]).
     */
    @Query("SELECT itemId, format, pageCount FROM book_toc_cache WHERE itemId IN (:itemIds)")
    suspend fun getPageCountsFor(itemIds: List<String>): List<BookTocPageCountRow>

    @Query("DELETE FROM book_toc_cache WHERE itemId = :itemId")
    suspend fun deleteByItemId(itemId: String)

    @Query("DELETE FROM book_toc_cache")
    suspend fun clear()
}

/**
 * Narrow per-row projection of `book_toc_cache` — see
 * [BookTocCacheDao.getPageCountsFor]. Carries only the columns the Continue
 * Reading progress-bar decode consumes.
 */
data class BookTocPageCountRow(
    val itemId: String,
    val format: String,
    val pageCount: Int,
)
