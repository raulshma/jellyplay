package com.raulshma.jellyplay.core.database.migration

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

// ADR-0027 Phase 1 — on-device local library & manga/manhwa reader tables.
// Purely additive: roots, series, chapters, page-dimension/crop cache, and
// reading sessions. Column types, nullability and DEFAULTs mirror 67.json.
val MIGRATION_66_67 = object : Migration(66, 67) {
    override suspend fun migrate(db: SQLiteConnection) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `local_library_roots` (`id` TEXT NOT NULL, `treeUri` TEXT NOT NULL, `displayName` TEXT NOT NULL, `layoutMode` TEXT NOT NULL, `detectedLayout` TEXT, `status` TEXT NOT NULL, `detached` INTEGER NOT NULL DEFAULT 0, `lastIndexedAtMs` INTEGER, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_library_roots_treeUri` ON `local_library_roots` (`treeUri`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `local_series` (`id` TEXT NOT NULL, `rootId` TEXT NOT NULL, `relativePath` TEXT NOT NULL, `sourceName` TEXT, `title` TEXT NOT NULL, `summary` TEXT, `authors` TEXT, `genres` TEXT, `tags` TEXT, `statusText` TEXT, `languageIso` TEXT, `comicInfoManga` TEXT, `comicInfoWeb` INTEGER NOT NULL DEFAULT 0, `coverCacheKey` TEXT, `coverFingerprint` TEXT, `sortDescending` INTEGER NOT NULL DEFAULT 0, `lastReadAtMs` INTEGER, `lastReadChapterId` TEXT, `missing` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_series_rootId_relativePath` ON `local_series` (`rootId`, `relativePath`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_series_rootId_missing` ON `local_series` (`rootId`, `missing`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_series_sourceName` ON `local_series` (`sourceName`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_series_lastReadAtMs` ON `local_series` (`lastReadAtMs`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `local_chapters` (`id` TEXT NOT NULL, `seriesId` TEXT NOT NULL, `relativePath` TEXT NOT NULL, `documentUri` TEXT NOT NULL, `format` TEXT NOT NULL, `rawFileName` TEXT NOT NULL, `displayTitle` TEXT NOT NULL, `volumeNumber` REAL, `chapterNumber` REAL, `sortOrder` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `lastModifiedMs` INTEGER NOT NULL, `pageCount` INTEGER NOT NULL DEFAULT 0, `positionTicks` INTEGER NOT NULL DEFAULT 0, `isRead` INTEGER NOT NULL DEFAULT 0, `lastReadAtMs` INTEGER, `readAtMs` INTEGER, `missing` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_chapters_seriesId_relativePath` ON `local_chapters` (`seriesId`, `relativePath`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_chapters_seriesId_sortOrder` ON `local_chapters` (`seriesId`, `sortOrder`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_chapters_seriesId_isRead` ON `local_chapters` (`seriesId`, `isRead`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_chapters_lastReadAtMs` ON `local_chapters` (`lastReadAtMs`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `local_page_metrics_cache` (`bookKey` TEXT NOT NULL, `fingerprint` TEXT NOT NULL, `pageIndex` INTEGER NOT NULL, `widthPx` INTEGER NOT NULL, `heightPx` INTEGER NOT NULL, `cropLeft` INTEGER, `cropTop` INTEGER, `cropRight` INTEGER, `cropBottom` INTEGER, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`bookKey`, `pageIndex`))",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_sessions` (`id` TEXT NOT NULL, `bookKey` TEXT NOT NULL, `sourceKind` TEXT NOT NULL, `seriesKey` TEXT, `titleSnapshot` TEXT NOT NULL, `format` TEXT NOT NULL, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL, `activeDurationMs` INTEGER NOT NULL, `localDayKey` INTEGER NOT NULL, `pagesTurned` INTEGER NOT NULL DEFAULT 0, `completedChapter` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reading_sessions_localDayKey` ON `reading_sessions` (`localDayKey`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reading_sessions_bookKey` ON `reading_sessions` (`bookKey`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_reading_sessions_startedAtMs` ON `reading_sessions` (`startedAtMs`)",
        )
    }
}
