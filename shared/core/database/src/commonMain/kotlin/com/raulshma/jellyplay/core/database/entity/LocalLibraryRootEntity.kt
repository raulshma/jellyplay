package com.raulshma.jellyplay.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "local_library_roots",
    indices = [Index(value = ["treeUri"], unique = true)],
)
data class LocalLibraryRootEntity(
    @PrimaryKey val id: String,
    val treeUri: String,
    val displayName: String,
    val layoutMode: String,
    val detectedLayout: String? = null,
    val status: String,
    @ColumnInfo(defaultValue = "0") val detached: Boolean = false,
    val lastIndexedAtMs: Long? = null,
    val addedAtMs: Long,
)
