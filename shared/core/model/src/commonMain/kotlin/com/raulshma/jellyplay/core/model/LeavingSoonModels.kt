package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Leaving Soon snapshot projections (Wave 4.3). */

@Immutable
@Serializable
data class LeavingSoonEntry(
    val itemKey: String,
    val jellyfinItemId: String? = null,
    val title: String = "",
    val leavesAtMs: Long = 0,
    val providerKey: String = "",
    val sizeBytes: Long = 0,
)

@Immutable
@Serializable
data class LeavingSoonSnapshot(
    val entries: List<LeavingSoonEntry> = emptyList(),
    val totalReclaimableBytes: Long = 0,
)

/** Soonest-first ordering (the server already sorts; the fold keeps clients honest). */
fun List<LeavingSoonEntry>.sortedForLeavingSoon(): List<LeavingSoonEntry> =
    sortedWith(compareBy<LeavingSoonEntry> { it.leavesAtMs }.thenBy { it.title.lowercase() })
