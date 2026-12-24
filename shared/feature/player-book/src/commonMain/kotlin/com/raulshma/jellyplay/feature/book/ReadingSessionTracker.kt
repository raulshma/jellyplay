package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.data.local.ReadingStatsRepository
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ReadingDayKeys
import com.raulshma.jellyplay.core.model.ReadingSession
import com.raulshma.jellyplay.core.model.ReadingSourceKind
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.synchronized
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Two minutes without user activity pauses active reading time (ADR-0027 D16). */
const val IDLE_TIMEOUT_MS: Long = 120_000L

/**
 * Pure clock-injectable foreground reading-session tracker (ADR-0027 D15, D16).
 *
 * Lives outside `BookReaderViewModel` and owns its own state lock + write mutex
 * so lifecycle callbacks on the UI thread and checkpoint/dispose flushes on an
 * application scope cannot race. Every local calendar day touched by a session
 * gets a stable row id (`sessionId` on the first day, `sessionId-dayKey` on later
 * days) so repeated [flush] calls upsert in place instead of duplicating rows.
 */
class ReadingSessionTracker(
    private val repository: ReadingStatsRepository,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val localDayKeyProvider: (epochMs: Long) -> Int = { ReadingDayKeys.keyFor(it) },
    private val nextDayStartMsProvider: (epochMs: Long) -> Long = { ReadingDayKeys.nextDayStartEpochMs(it) },
    private val idleTimeoutMs: Long = IDLE_TIMEOUT_MS,
    private val uuidProvider: () -> String = { defaultUuid() },
) {

    private val stateLock = Any()
    private val flushMutex = Mutex()

    private var sessionId: String = ""
    private var source: BookSource = BookSource.Jellyfin("")
    private var seriesKey: String? = null
    private var title: String = ""
    private var format: BookFormat = BookFormat.EPUB

    private val segments = LinkedHashMap<Int, DaySegment>()

    private var running: Boolean = false
    private var lifecycleResumed: Boolean = true
    private var chapterCompleted: Boolean = false
    private var lastTickMs: Long = 0L
    private var lastActivityMs: Long = 0L

    private class DaySegment(
        val dayKey: Int,
        val rowId: String,
        var startedAtMs: Long,
        var endedAtMs: Long,
        var activeDurationMs: Long = 0L,
        var pagesTurned: Int = 0,
        var completedChapter: Boolean = false,
        var dirty: Boolean = true,
    )

    fun start(source: BookSource, seriesKey: String?, title: String, format: BookFormat) {
        synchronized(stateLock) {
            val now = clock()
            sessionId = uuidProvider()
            this.source = source
            this.seriesKey = seriesKey?.takeIf { it.isNotBlank() }
            this.title = title
            this.format = format
            segments.clear()
            running = true
            chapterCompleted = false
            lifecycleResumed = true
            lastTickMs = now
            lastActivityMs = now
        }
    }

    fun onLifecycleResumed() {
        synchronized(stateLock) {
            val now = clock()
            advanceToLocked(now)
            lifecycleResumed = true
            lastTickMs = now
            lastActivityMs = now
        }
    }

    fun onLifecyclePaused() {
        synchronized(stateLock) {
            val now = clock()
            advanceToLocked(now)
            lifecycleResumed = false
            lastTickMs = now
        }
    }

    fun onUserActivity(pagesTurnedDelta: Int = 0) {
        synchronized(stateLock) {
            if (!running || !lifecycleResumed) return
            val now = clock()
            advanceToLocked(now)
            lastActivityMs = now
            if (pagesTurnedDelta != 0) {
                val seg = segmentForDayLocked(localDayKeyProvider(now), now)
                seg.pagesTurned = (seg.pagesTurned + pagesTurnedDelta).coerceAtLeast(0)
                seg.endedAtMs = maxOf(seg.endedAtMs, now)
                seg.dirty = true
            }
        }
    }

    /** At most one completion credit per started chapter (idempotent across day segments). */
    fun onChapterCompleted() {
        synchronized(stateLock) {
            if (!running || chapterCompleted) return
            chapterCompleted = true
            val now = clock()
            advanceToLocked(now)
            lastActivityMs = now
            val seg = segmentForDayLocked(localDayKeyProvider(now), now)
            seg.completedChapter = true
            seg.endedAtMs = maxOf(seg.endedAtMs, now)
            seg.dirty = true
        }
    }

    suspend fun flush(endNow: Boolean = false) {
        flushMutex.withLock {
            val snapshot: List<Pair<Int, ReadingSession>> = synchronized(stateLock) {
                advanceToLocked(clock())
                if (endNow) running = false
                segments.values
                    .filter { seg ->
                        seg.dirty && (
                            seg.activeDurationMs >= ReadingStatsRepository.MIN_RECORDED_SESSION_DURATION_MS ||
                                seg.pagesTurned > 0 ||
                                seg.completedChapter
                            )
                    }
                    .map { seg -> seg.dayKey to seg.toRow() }
            }
            withContext(NonCancellable) {
                for ((dayKey, row) in snapshot) {
                    repository.recordSession(row)
                    synchronized(stateLock) {
                        val current = segments[dayKey]
                        if (current != null &&
                            current.rowId == row.id &&
                            current.activeDurationMs == row.activeDurationMs &&
                            current.pagesTurned == row.pagesTurned &&
                            current.completedChapter == row.completedChapter
                        ) {
                            current.dirty = false
                        }
                    }
                }
            }
        }
    }

    private fun advanceToLocked(targetMs: Long) {
        val now = maxOf(lastTickMs, targetMs)
        if (!running || !lifecycleResumed) {
            lastTickMs = now
            return
        }
        val activeEnd = minOf(now, lastActivityMs + idleTimeoutMs)
        var cursor = lastTickMs
        while (cursor < activeEnd) {
            val midnight = nextDayStartMsProvider(cursor)
            val sliceEnd = if (midnight > cursor) minOf(activeEnd, midnight) else activeEnd
            val dayKey = localDayKeyProvider(cursor)
            val seg = segmentForDayLocked(dayKey, cursor)
            seg.startedAtMs = minOf(seg.startedAtMs, cursor)
            seg.endedAtMs = maxOf(seg.endedAtMs, sliceEnd)
            seg.activeDurationMs += sliceEnd - cursor
            seg.dirty = true
            cursor = sliceEnd
        }
        lastTickMs = now
    }

    private fun segmentForDayLocked(dayKey: Int, atMs: Long): DaySegment =
        segments.getOrPut(dayKey) {
            val rowId = if (segments.isEmpty()) sessionId else "$sessionId-$dayKey"
            DaySegment(
                dayKey = dayKey,
                rowId = rowId,
                startedAtMs = atMs,
                endedAtMs = atMs,
            )
        }

    private fun DaySegment.toRow(): ReadingSession = ReadingSession(
        id = rowId,
        bookKey = source.bookKey,
        sourceKind = when (source) {
            is BookSource.LocalChapter -> ReadingSourceKind.LOCAL
            is BookSource.Jellyfin -> ReadingSourceKind.JELLYFIN
        },
        seriesKey = seriesKey,
        titleSnapshot = title,
        format = if (format == BookFormat.DIRECTORY) "RAW_DIR" else format.name,
        startedAtMs = startedAtMs,
        endedAtMs = maxOf(endedAtMs, startedAtMs),
        activeDurationMs = activeDurationMs,
        localDayKey = dayKey,
        pagesTurned = pagesTurned,
        completedChapter = completedChapter,
    )

    companion object {
        @OptIn(ExperimentalUuidApi::class)
        private fun defaultUuid(): String = Uuid.random().toString()
    }
}

internal data class PageStatsStep(
    val pagesTurnedDelta: Int,
    val chapterCompleted: Boolean,
)

/**
 * Pure per-chapter paged stats step: [prevPage] == null is the post-`start`
 * baseline (chapter open/resume) — never credited as a turn or completion.
 * Backward turns credit 0 pages (still an activity ping); forward turns credit
 * exactly 1 turn. Reaching the last page credits completion once per chapter.
 */
internal fun pageStatsStep(prevPage: Int?, page: Int, pageCount: Int, isComic: Boolean): PageStatsStep {
    if (prevPage == null) return PageStatsStep(pagesTurnedDelta = 0, chapterCompleted = false)
    return PageStatsStep(
        pagesTurnedDelta = if (page > prevPage) 1 else 0,
        chapterCompleted = isComic && pageCount > 0 && page >= pageCount - 1 && page != prevPage,
    )
}
