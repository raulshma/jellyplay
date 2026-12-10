package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.ArrArrival
import com.raulshma.jellyplay.core.model.ArrItemProgress
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.network.api.JellyPlayArrRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Plugin-backed [ArrProgressStore]: queue progress pulls ride the
 * arr-bridge gate; import arrivals stream in off the events repository
 * (each arrival re-pulls the last requested keys so rings clear live).
 */
class ArrProgressStoreImpl(
    private val routes: JellyPlayArrRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val eventsRepository: JellyPlayEventsRepository? = null,
    private val scope: CoroutineScope? = null,
) : ArrProgressStore {

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val _progress = MutableStateFlow<Map<String, ArrItemProgress>>(emptyMap())
    override val progress: StateFlow<Map<String, ArrItemProgress>> = _progress

    private val _arrivals = MutableStateFlow<ArrArrival?>(null)
    override val arrivals: StateFlow<ArrArrival?> = _arrivals

    private var lastRequestedKeys: List<String> = emptyList()

    init {
        val appScope = scope
        val events = eventsRepository
        if (appScope != null && events != null) {
            appScope.launch {
                events.events.collect { event ->
                    if (event is JellyPlayPluginEvent.ArrArrival) {
                        _arrivals.value = ArrArrival(
                            key = event.key,
                            kind = event.kind,
                            jellyfinItemId = event.jellyfinItemId,
                            ts = event.ts,
                        )
                        runCatchingRethrowingCancellation { refresh(lastRequestedKeys) }
                    }
                }
            }
        }
    }

    override suspend fun refresh(keys: Collection<String>) {
        val wanted = keys.distinct().toList()
        if (wanted.isEmpty()) return
        lastRequestedKeys = wanted
        gatedCall.call(routes, JellyPlayPluginFeatures.ArrBridge, Unit) { api ->
            val rows = api.getArrProgress(wanted).getOrNull()
            if (rows != null) {
                // Replace the requested keys' rows wholesale (finished downloads
                // leave the map), keep everything else the last pull produced.
                val merged = _progress.value.filterKeys { it !in wanted }.toMutableMap()
                rows.forEach { row -> merged[row.key] = row }
                _progress.value = merged
            }
        }
    }
}
