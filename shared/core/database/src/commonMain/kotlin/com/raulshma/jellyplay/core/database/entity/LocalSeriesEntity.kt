package com.raulshma.jellyplay.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "local_series",
    indices = [
        Index(value = ["rootId", "relativePath"], unique = true),
        Index(value = ["rootId", "missing"]),
        Index(value = ["sourceName"]),
        Index(value = ["lastReadAtMs"]),
    ],
)
data class LocalSeriesEntity(
    @PrimaryKey val id: String,
    val rootId: String,
    val relativePath: String,
    val sourceName: String? = null,
    val title: String,
    val summary: String? = null,
    val authors: String? = null,
    val genres: String? = null,
    val tags: String? = null,
    val statusText: String? = null,
    val languageIso: String? = null,
    val comicInfoManga: String? = null,
    @ColumnInfo(defaultValue = "0") val comicInfoWeb: Boolean = false,
    val coverCacheKey: String? = null,
    val coverFingerprint: String? = null,
    @ColumnInfo(defaultValue = "0") val sortDescending: Boolean = false,
    val lastReadAtMs: Long? = null,
    val lastReadChapterId: String? = null,
    @ColumnInfo(defaultValue = "0") val missing: Boolean = false,
)
