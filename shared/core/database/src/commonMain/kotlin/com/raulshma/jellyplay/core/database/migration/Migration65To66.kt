package com.raulshma.jellyplay.core.database.migration

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

// Two additive columns, one per recorded defect:
//
//  - `lyrics_cache.noLyrics` (INTEGER NOT NULL DEFAULT 0): the dedicated
//    negative-cache flag replacing the artistName-nullability encoding the
//    old no-lyrics guard read (`syncedLyrics`/`plainLyrics` null AND
//    `artistName` non-null). The backfill reproduces that predicate
//    exactly, so every row the old guard recognised is recognised by the
//    new flag — and rows it could NOT recognise (the `getLyricsById`
//    upsert shape: both lyric fields blank/null, no artistName) stay 0
//    until their next fetch re-caches them with the flag set.
//  - `playback_outbox.attempts` (INTEGER NOT NULL DEFAULT 0): the per-row
//    failed-replay counter replacing the platform attempt source
//    (WorkManager `runAttemptCount` on Android, a constant 0 on desktop —
//    where a poison row could never dead-letter). Existing rows start at
//    0 failed replays, i.e. a fresh retry budget.
//
// The column DEFAULTs mirror the entities' @ColumnInfo(defaultValue)
// declarations — Room's migration validation compares them.
val MIGRATION_65_66 = object : Migration(65, 66) {
    override suspend fun migrate(db: SQLiteConnection) {
        db.execSQL("ALTER TABLE `lyrics_cache` ADD COLUMN `noLyrics` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "UPDATE `lyrics_cache` SET `noLyrics` = 1 " +
                "WHERE `syncedLyrics` IS NULL AND `plainLyrics` IS NULL AND `artistName` IS NOT NULL"
        )
        db.execSQL("ALTER TABLE `playback_outbox` ADD COLUMN `attempts` INTEGER NOT NULL DEFAULT 0")
    }
}
