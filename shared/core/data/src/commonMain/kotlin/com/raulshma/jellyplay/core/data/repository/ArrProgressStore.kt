package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.ArrArrival
import com.raulshma.jellyplay.core.model.ArrItemProgress
import kotlinx.coroutines.flow.StateFlow

/**
 * Hoisted *arr download-progress / import-pickup store (Wave 3.6): ONE
 * owner for every poster ring and detail surface — screens collect
 * [progress] at the host and pass the map down synchronously (zero
 * per-card effects). [arrivals] carries the latest import-pickup broadcast
 * (detail screens redirect/refresh off it).
 */
interface ArrProgressStore {
    /** Live progress by provider key ("tmdb:{id}" / "tvdb:{id}"). */
    val progress: StateFlow<Map<String, ArrItemProgress>>

    /** The most recent import arrival (null until the first broadcast). */
    val arrivals: StateFlow<ArrArrival?>

    /** Pulls queue progress for [keys] into [progress] (gated on arr-bridge; silent when off). */
    suspend fun refresh(keys: Collection<String>)
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopArrProgressStore : ArrProgressStore {
    override val progress: StateFlow<Map<String, ArrItemProgress>> =
        kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
    override val arrivals: StateFlow<ArrArrival?> = kotlinx.coroutines.flow.MutableStateFlow(null)

    override suspend fun refresh(keys: Collection<String>) = Unit
}
