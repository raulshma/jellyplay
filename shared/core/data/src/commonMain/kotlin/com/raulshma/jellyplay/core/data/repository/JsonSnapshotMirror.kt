package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * The one JSON-snapshot DataStore mirror: a [StateFlow] value hydrated once
 * from a single string preference, with every mutation going through
 * [update]/[updateWithResult] (assign in memory, then persist best-effort).
 *
 * One failure policy everywhere (optimistic-local-first): a failed encode
 * skips the persist silently and a failed DataStore edit is swallowed —
 * the in-memory value always stands; [kotlin.coroutines.cancellation.CancellationException]
 * always propagates.
 *
 * Hydrate ordering guarantee: [update] awaits hydration first, so a write
 * issued before the hydrate lands can never be clobbered by it — the
 * transform always sees the hydrated base (or [initial] when the blob is
 * absent/corrupt). [onHydrate] always runs once prefs are read, even when
 * decoding yields nothing, so owners can restore sibling keys
 * unconditionally. Keys and the encoded wire format are byte-identical to
 * the hand-rolled mirrors this replaces.
 */
class JsonSnapshotMirror<T>(
    private val dataStore: DataStore<Preferences>?,
    scope: CoroutineScope?,
    private val key: Preferences.Key<String>,
    private val serializer: KSerializer<T>,
    private val json: Json,
    initial: T,
    private val persistTransform: (T) -> T = { it },
    private val extraPersist: MutablePreferences.(T) -> Unit = {},
    private val onHydrate: (Preferences) -> Unit = {},
    private val onApply: (T) -> Unit = {},
) {

    private val _value = MutableStateFlow(initial)
    val value: StateFlow<T> = _value

    private val hydrated = CompletableDeferred<Unit>()

    init {
        val store = dataStore
        val appScope = scope
        if (store != null && appScope != null) {
            appScope.launch {
                try {
                    runCatchingRethrowingCancellation {
                        val prefs = store.data.first()
                        val decoded = prefs[key]?.let { text ->
                            runCatchingRethrowingCancellation {
                                json.decodeFromString(serializer, text)
                            }.getOrNull()
                        }
                        if (decoded != null) {
                            _value.value = decoded
                            onApply(decoded)
                        }
                        onHydrate(prefs)
                    }
                } finally {
                    hydrated.complete(Unit)
                }
            }
        } else {
            hydrated.complete(Unit)
        }
    }

    suspend fun update(transform: (T) -> T): T {
        hydrated.await()
        val newValue = transform(_value.value)
        _value.value = newValue
        onApply(newValue)
        persist()
        return newValue
    }

    suspend fun <R> updateWithResult(transform: (T) -> Pair<T, R>): R {
        hydrated.await()
        val (newValue, result) = transform(_value.value)
        _value.value = newValue
        onApply(newValue)
        persist()
        return result
    }

    /** Suspends until the initial hydrate attempt has settled (decoded value applied, [onHydrate] run). */
    suspend fun awaitHydrated() {
        hydrated.await()
    }

    private suspend fun persist() {
        val store = dataStore ?: return
        val current = _value.value
        val text = runCatchingRethrowingCancellation {
            json.encodeToString(serializer, persistTransform(current))
        }.getOrNull() ?: return
        runCatchingRethrowingCancellation {
            store.edit { mutable ->
                mutable[key] = text
                extraPersist(mutable, current)
            }
        }.getOrNull()
    }
}
