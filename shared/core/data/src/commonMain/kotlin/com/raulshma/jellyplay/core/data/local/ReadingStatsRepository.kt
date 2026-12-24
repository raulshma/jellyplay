package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.database.dao.ReadingSessionDao
import com.raulshma.jellyplay.core.database.entity.ReadingSessionEntity
import com.raulshma.jellyplay.core.model.LocalBookKeys
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Device-global cross-source reading session store (ADR-0027 D15, D16) over
 * `reading_sessions` (`v67`). Local-first and install-local: never synced to
 * Jellyfin or the companion plugin.
 */
interface ReadingStatsRepository {
    suspend fun recordSession(session: ReadingSession)

    fun observeAll(): Flow<List<ReadingSession>>

    fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSession>>

    fun observeTotalDurationMs(): Flow<Long>

    fun observeActiveDays(): Flow<List<Int>>

    suspend fun clearAll()

    companion object {
        /** Minimum active duration for a row to be persisted (filters open-and-immediately-back taps). */
        const val MIN_RECORDED_SESSION_DURATION_MS: Long = 1_000L
    }
}

class ReadingStatsRepositoryImpl(
    private val dao: ReadingSessionDao,
) : ReadingStatsRepository {

    override suspend fun recordSession(session: ReadingSession) {
        if (session.activeDurationMs < ReadingStatsRepository.MIN_RECORDED_SESSION_DURATION_MS) return
        dao.upsert(session.toEntity())
    }

    override fun observeAll(): Flow<List<ReadingSession>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeByDayRange(startDayKey: Int, endDayKey: Int): Flow<List<ReadingSession>> =
        dao.observeByDayRange(startDayKey, endDayKey).map { rows -> rows.map { it.toDomain() } }

    override fun observeTotalDurationMs(): Flow<Long> = dao.observeTotalDurationMs()

    override fun observeActiveDays(): Flow<List<Int>> = dao.observeActiveDays()

    override suspend fun clearAll() = dao.clear()

    private fun ReadingSession.toEntity() = ReadingSessionEntity(
        id = id,
        bookKey = bookKey,
        sourceKind = sourceKind.name,
        seriesKey = seriesKey,
        titleSnapshot = titleSnapshot,
        format = format,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        activeDurationMs = activeDurationMs,
        localDayKey = localDayKey,
        pagesTurned = pagesTurned,
        completedChapter = completedChapter,
    )

    private fun ReadingSessionEntity.toDomain() = ReadingSession(
        id = id,
        bookKey = bookKey,
        sourceKind = runCatching { ReadingSourceKind.valueOf(sourceKind) }.getOrDefault(
            if (LocalBookKeys.isLocal(bookKey)) ReadingSourceKind.LOCAL else ReadingSourceKind.JELLYFIN,
        ),
        seriesKey = seriesKey,
        titleSnapshot = titleSnapshot,
        format = format,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        activeDurationMs = activeDurationMs,
        localDayKey = localDayKey,
        pagesTurned = pagesTurned,
        completedChapter = completedChapter,
    )
}
