package com.raulshma.jellyplay.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "reading_sessions",
    indices = [
        Index(value = ["localDayKey"]),
        Index(value = ["bookKey"]),
        Index(value = ["startedAtMs"]),
    ],
)
data class ReadingSessionEntity(
    @PrimaryKey val id: String,
    val bookKey: String,
    val sourceKind: String,
    val seriesKey: String? = null,
    val titleSnapshot: String,
    val format: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationMs: Long,
    val localDayKey: Int,
    @ColumnInfo(defaultValue = "0") val pagesTurned: Int = 0,
    @ColumnInfo(defaultValue = "0") val completedChapter: Boolean = false,
)
