package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.raulshma.jellyplay.core.database.entity.HomeSectionCacheEntity

@Dao
interface HomeSectionCacheDao {

    @Query(
        """
        SELECT * FROM home_section_cache
        WHERE serverId = :serverId AND userId = :userId AND cacheKey = :cacheKey
        LIMIT 1
        """
    )
    suspend fun get(serverId: String, userId: String, cacheKey: String): HomeSectionCacheEntity?

    /**
     * Freshness-filtered variant of [get] — same key, but only returns the
     * row when `fetchedAt > :minFetchedAt`. The cold-open SWR read passes
     * `now - HomeFreshness.ROOM_SWR_STALE_MS`, so an expired snapshot never
     * loads its multi-hundred-KB `payloadJson` column just to be discarded.
     * Strict `>` matches [HomeFreshness.isRoomSnapshotFresh]'s
     * `now - fetchedAt < stale` boundary (a row exactly at the ceiling is
     * stale).
     */
    @Query(
        """
        SELECT * FROM home_section_cache
        WHERE serverId = :serverId AND userId = :userId AND cacheKey = :cacheKey
          AND fetchedAt > :minFetchedAt
        LIMIT 1
        """
    )
    suspend fun getFresh(
        serverId: String,
        userId: String,
        cacheKey: String,
        minFetchedAt: Long,
    ): HomeSectionCacheEntity?

    @Query(
        """
        SELECT fetchedAt FROM home_section_cache
        WHERE serverId = :serverId AND userId = :userId AND cacheKey = :cacheKey
        LIMIT 1
        """
    )
    suspend fun getFetchedAt(serverId: String, userId: String, cacheKey: String): Long?

    /**
     * Most recently persisted snapshot for the identity, across cacheKeys.
     * Backs the offline home's layout mirror: while offline the
     * home reproduces the last-rendered online layout — section types, titles,
     * per-library rows, order — filtered to downloaded items. Key-agnostic on
     * purpose: a preference change made while offline shifts the cacheKey, and
     * the last-fetched row is still the layout the user last saw.
     */
    @Query(
        """
        SELECT * FROM home_section_cache
        WHERE serverId = :serverId AND userId = :userId
        ORDER BY fetchedAt DESC
        LIMIT 1
        """
    )
    suspend fun getLatestForIdentity(serverId: String, userId: String): HomeSectionCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HomeSectionCacheEntity)

    /** Clears every row for a (server, user) — used on logout / identity switch for privacy. */
    @Query("DELETE FROM home_section_cache WHERE serverId = :serverId AND userId = :userId")
    suspend fun clearForIdentity(serverId: String, userId: String)
}
