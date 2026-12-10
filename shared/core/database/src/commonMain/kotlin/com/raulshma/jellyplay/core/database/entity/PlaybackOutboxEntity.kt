package com.raulshma.jellyplay.core.database.entity

import com.raulshma.jellyplay.core.model.wallNowMillis
import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Pending playback-progress event that could not be delivered to the
 * Jellyfin server (e.g. because the device was offline). The
 * [PlaybackSyncWorker][com.raulshma.jellyplay.core.data.worker.PlaybackSyncWorker]
 * drains these entries when connectivity is restored.
 *
 * `eventType` is one of `"START"`, `"PROGRESS"`, `"STOP"` (see
 * [PlaybackOutboxEventType]). `playMethod` stores the
 * [PlayMethod][com.raulshma.jellyplay.core.model.PlayMethod] enum name.
 *
 * `recordedAt` (epoch millis) records when the event was captured locally —
 * used for latest-wins reconciliation against the server's `lastPlayedDate`.
 */
@Entity(
    tableName = "playback_outbox",
    indices = [
        Index(value = ["itemId"]),
        Index(value = ["createdAt"]),
        // Every drain/count query filters `WHERE deadLetter = 0` and orders by
        // createdAt; the composite serves both without a sort step.
        Index(value = ["deadLetter", "createdAt"]),
        // getForItemByType (runs ~every 10 s during playback) filters
        // `WHERE itemId = :itemId AND deadLetter = 0` and orders by createdAt;
        // the composite covers filter + sort in one index range.
        Index(value = ["itemId", "deadLetter", "createdAt"]),
    ],
)
data class PlaybackOutboxEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val eventType: String,
    val sessionId: String,
    @ColumnInfo(defaultValue = "0") val positionTicks: Long = 0L,
    @ColumnInfo(defaultValue = "0") val isPaused: Boolean = false,
    @ColumnInfo(defaultValue = "'DIRECT_PLAY'") val playMethod: String = "DIRECT_PLAY",
    val mediaSourceId: String? = null,
    @ColumnInfo(defaultValue = "0") val recordedAt: Long = wallNowMillis(),
    @ColumnInfo(defaultValue = "0") val createdAt: Long = wallNowMillis(),
    /**
     * `true` once the row has exhausted its retry budget. Dead-lettered rows
     * are retained for auditability (and a future "retry sync" affordance) but
     * skipped by [PlaybackSyncWorker]'s drain and excluded from `count()`/
     * `countFlow()` so the sync indicator still clears. Hard-deleting these
     * rows would silently discard telemetry the server may already have
     * received (the failure could have been a network blip after a 200) and
     * leave no audit trail.
     */
    @ColumnInfo(defaultValue = "0") val deadLetter: Boolean = false,
    /**
     * Failed-replay count for THIS row, persisted so the retry budgets
     * (telemetry vs user-intent) survive across drain encounters on every
     * platform — the pre-column WorkManager `runAttemptCount` reset per
     * enqueue on desktop, where no row could ever dead-letter. Incremented
     * by the drainer on each failed replay; the verdict folds the
     * pre-increment value (the old `runAttemptCount` index), so a fresh
     * row fails at attempts 0, 1, 2, ... exactly as WorkManager counted.
     */
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
)
