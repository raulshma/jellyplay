package com.raulshma.jellyplay.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "local_chapters",
    indices = [
        Index(value = ["seriesId", "relativePath"], unique = true),
        Index(value = ["seriesId", "sortOrder"]),
        Index(value = ["seriesId", "isRead"]),
        Index(value = ["lastReadAtMs"]),
    ],
)
data class LocalChapterEntity(
    @PrimaryKey val id: String,
    val seriesId: String,
    val relativePath: String,
    val documentUri: String,
    val format: String,
    val rawFileName: String,
    val displayTitle: String,
    val volumeNumber: Double? = null,
    val chapterNumber: Double? = null,
    val sortOrder: Int,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    @ColumnInfo(defaultValue = "0") val pageCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val positionTicks: Long = 0,
    @ColumnInfo(defaultValue = "0") val isRead: Boolean = false,
    val lastReadAtMs: Long? = null,
    val readAtMs: Long? = null,
    @ColumnInfo(defaultValue = "0") val missing: Boolean = false,
)
