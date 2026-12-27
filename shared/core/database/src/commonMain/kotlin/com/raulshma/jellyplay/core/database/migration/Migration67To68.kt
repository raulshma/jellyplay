package com.raulshma.jellyplay.core.database.migration

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection

// Value-only rename of the persisted local-library layout tokens. v67 stored
// the source-grouped downloads layout and the local series layout under
// app-named tokens; v68 uses structural names (RootLayoutMode entries
// DOWNLOADS_BY_SOURCE / LOCAL_BY_SERIES). Both columns rewrite in place —
// the schema shape is unchanged.
val MIGRATION_67_68 = object : Migration(67, 68) {
    override suspend fun migrate(db: SQLiteConnection) {
        db.execSQL(
            "UPDATE `local_library_roots` SET `layoutMode` = 'DOWNLOADS_BY_SOURCE' WHERE `layoutMode` = 'MIHON_DOWNLOADS'",
        )
        db.execSQL(
            "UPDATE `local_library_roots` SET `layoutMode` = 'LOCAL_BY_SERIES' WHERE `layoutMode` = 'MIHON_LOCAL'",
        )
        db.execSQL(
            "UPDATE `local_library_roots` SET `detectedLayout` = 'DOWNLOADS_BY_SOURCE' WHERE `detectedLayout` = 'MIHON_DOWNLOADS'",
        )
        db.execSQL(
            "UPDATE `local_library_roots` SET `detectedLayout` = 'LOCAL_BY_SERIES' WHERE `detectedLayout` = 'MIHON_LOCAL'",
        )
    }
}
