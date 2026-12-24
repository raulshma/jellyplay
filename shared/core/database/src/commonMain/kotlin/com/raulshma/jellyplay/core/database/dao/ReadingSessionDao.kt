package com.raulshma.jellyplay.core.database.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.raulshma.jellyplay.core.database.entity.ReadingSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingSessionDao {

    @Upsert
    suspend fun upsert(session: ReadingSessionEntity)

    @Query("SELECT * FROM reading_sessions ORDER BY startedAtMs ASC, id ASC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions WHERE localDayKey BETWEEN :startDayKey AND :endDayKey ORDER BY startedAtMs ASC, id ASC")
    fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSessionEntity>>

    @Query("SELECT COALESCE(SUM(activeDurationMs), 0) FROM reading_sessions")
    fun observeTotalDurationMs(): Flow<Long>

    @Query("SELECT DISTINCT localDayKey FROM reading_sessions WHERE activeDurationMs > 0 ORDER BY localDayKey ASC")
    fun observeActiveDays(): Flow<List<Int>>

    @Query("DELETE FROM reading_sessions")
    suspend fun clear()
}
