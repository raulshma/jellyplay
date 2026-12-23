package com.raulshma.jellyplay.core.database.entity

import androidx.room3.Entity

@Entity(
    tableName = "local_page_metrics_cache",
    primaryKeys = ["bookKey", "pageIndex"],
)
data class LocalPageMetricsCacheEntity(
    val bookKey: String,
    val fingerprint: String,
    val pageIndex: Int,
    val widthPx: Int,
    val heightPx: Int,
    val cropLeft: Int? = null,
    val cropTop: Int? = null,
    val cropRight: Int? = null,
    val cropBottom: Int? = null,
    val updatedAtMs: Long,
)
