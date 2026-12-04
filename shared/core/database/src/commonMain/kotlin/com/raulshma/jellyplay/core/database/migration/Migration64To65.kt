package com.raulshma.jellyplay.core.database.migration

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

// Offline playlist copies: `offline_playlist_entries` keeps each downloaded
// playlist's entry list (position + the entry as the playlist batch saw it),
// so the copy opens offline as that playlist, in order, downloaded or not.
// Additive only — a new table no existing row references. The DDL mirrors
// OfflinePlaylistEntryEntity's declaration; MigrationTest validates the
// migrated database against the tracked `65.json` (the composite primary key
// is (playlistId, position) because a playlist may list one item twice).
val MIGRATION_64_65 = object : Migration(64, 65) {
    override suspend fun migrate(db: SQLiteConnection) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `offline_playlist_entries` (" +
                "`playlistId` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                "`itemId` TEXT NOT NULL, `entryJson` TEXT NOT NULL, " +
                "PRIMARY KEY(`playlistId`, `position`))"
        )
    }
}
