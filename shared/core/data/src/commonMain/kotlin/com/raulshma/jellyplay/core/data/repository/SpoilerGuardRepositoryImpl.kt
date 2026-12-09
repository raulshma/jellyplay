package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.isAvailableNowOrProbe
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.SpoilerGuardEntry
import com.raulshma.jellyplay.core.model.SpoilerGuardSnapshot
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerOverrides
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.network.api.JellyPlaySpoilerGuardRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Plugin-backed [SpoilerGuardRepository] with a DataStore offline mirror
 * (the JellyPushRepository precedent: the shared user-preferences store
 * under `spoiler_guard.*` keys). The server is the authority when reachable;
 * the mirror keeps suppression folds working offline and across plugin-less
 * servers (local protections still RECORD — they just cannot be enforced
 * server-side until the plugin exists; enforcement degrades to the client
 * folds in core:model).
 *
 * Every write is optimistic-local-first, then best-effort server (gated);
 * a failed server write leaves the local row standing and the next
 * [refresh] reconciles (server wins on pull — the BookmarksSync stance).
 * Cancellation always rethrows ([runCatchingRethrowingCancellation]).
 */
class SpoilerGuardRepositoryImpl(
    private val routes: JellyPlaySpoilerGuardRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val dataStore: DataStore<Preferences>? = null,
    private val scope: CoroutineScope? = null,
) : SpoilerGuardRepository {

    private val _snapshot = MutableStateFlow(SpoilerGuardSnapshot())
    override val snapshot: StateFlow<SpoilerGuardSnapshot> = _snapshot

    private val _snoozedUntil = MutableStateFlow(0L)
    override val disablePromptSnoozedUntilMs: StateFlow<Long> = _snoozedUntil

    private val json = Json { ignoreUnknownKeys = true }

    init {
        // Hydrate the offline mirror once at construction (fire-and-forget on
        // the application scope when provided; the first refresh overwrites).
        val store = dataStore
        val appScope = scope
        if (store != null && appScope != null) {
            appScope.launch {
                runCatchingRethrowingCancellation {
                    val prefs = store.data.first()
                    prefs[KEY_SNAPSHOT_JSON]?.let { text ->
                        runCatchingRethrowingCancellation {
                            json.decodeFromString<SpoilerGuardSnapshot>(text)
                        }.getOrNull()?.let { _snapshot.value = it }
                    }
                    _snoozedUntil.value = prefs[KEY_SNOOZED_UNTIL] ?: 0L
                }
            }
        }
    }

    override suspend fun refresh() {
        val api = routes ?: return
        val store = statusStore ?: return
        if (!gate()) return
        val guard = api.getSpoilerGuard().getOrNull() ?: return
        val pending = api.getSpoilerPending().getOrNull() ?: return
        val overrides = api.getSpoilerOverrides().getOrNull() ?: return
        _snapshot.value = SpoilerGuardSnapshot(guard = guard, pending = pending, overrides = overrides)
        persistSnapshot()
    }

    override suspend fun protect(
        itemId: String,
        kind: SpoilerProtectionKind,
        tmdbId: String?,
        tvdbId: String?,
    ) {
        val now = wallNowMillis()
        val previous = _snapshot.value.guard.firstOrNull { it.itemId == itemId }
        val entry = SpoilerGuardEntry(
            itemId = itemId,
            kind = kind,
            tmdbId = tmdbId ?: previous?.tmdbId,
            tvdbId = tvdbId ?: previous?.tvdbId,
            enabled = true,
            createdAt = previous?.createdAt ?: now,
            updatedAt = now,
        )
        _snapshot.value = _snapshot.value.copy(
            guard = _snapshot.value.guard.filterNot { it.itemId == itemId } + entry,
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.protectSpoilerGuard(itemId, kind, entry.tmdbId, entry.tvdbId, enabled = true)
            .onSuccess { serverEntry ->
                _snapshot.value = _snapshot.value.copy(
                    guard = _snapshot.value.guard.filterNot { it.itemId == itemId } + serverEntry,
                )
                persistSnapshot()
            }
    }

    override suspend fun setEnabled(itemId: String, enabled: Boolean) {
        val current = _snapshot.value.guard.firstOrNull { it.itemId == itemId } ?: return
        _snapshot.value = _snapshot.value.copy(
            guard = _snapshot.value.guard.map {
                if (it.itemId == itemId) it.copy(enabled = enabled, updatedAt = wallNowMillis()) else it
            },
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.protectSpoilerGuard(itemId, current.kind, current.tmdbId, current.tvdbId, enabled = enabled)
    }

    override suspend fun unprotect(itemId: String) {
        _snapshot.value = _snapshot.value.copy(
            guard = _snapshot.value.guard.filterNot { it.itemId == itemId },
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.unprotectSpoilerGuard(itemId)
    }

    override suspend fun addPending(mediaType: String, tmdbId: String?, tvdbId: String?, title: String?) {
        val keys = listOfNotNull(
            tmdbId?.takeIf { it.isNotBlank() }?.let { "tmdb:$it" },
            tvdbId?.takeIf { it.isNotBlank() }?.let { "tvdb:$it" },
        )
        if (keys.isEmpty()) return
        // Optimistic rows (title-less twins merge by provider key on refresh).
        val now = wallNowMillis()
        _snapshot.value = _snapshot.value.copy(
            pending = (_snapshot.value.pending.filterNot { it.providerKey in keys } +
                keys.map { key ->
                    com.raulshma.jellyplay.core.model.SpoilerPendingEntry(
                        providerKey = key,
                        mediaType = mediaType,
                        title = title,
                        createdAt = now,
                    )
                }).sortedBy { it.createdAt },
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.addSpoilerPending(mediaType, tmdbId, tvdbId, title)
            .onSuccess { pending ->
                _snapshot.value = _snapshot.value.copy(pending = pending)
                persistSnapshot()
            }
    }

    override suspend fun removePending(providerKey: String) {
        _snapshot.value = _snapshot.value.copy(
            pending = _snapshot.value.pending.filterNot { it.providerKey == providerKey },
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.removeSpoilerPending(providerKey)
    }

    override suspend fun setOverride(category: SpoilerOverrideCategory, reveal: Boolean) {
        val now = wallNowMillis()
        val current = _snapshot.value.overrides
        val updated = current.copy(
            overrides = current.overrides.filterNot { it.category == category } +
                com.raulshma.jellyplay.core.model.SpoilerOverrideState(category, reveal, now),
            advancedMode = if (category == SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE) {
                reveal
            } else {
                current.advancedMode
            },
        )
        _snapshot.value = _snapshot.value.copy(overrides = updated)
        persistSnapshot()
        val api = routes ?: return
        if (!gateOrNull()) return
        api.setSpoilerOverride(category, reveal)
            .onSuccess { overrides ->
                _snapshot.value = _snapshot.value.copy(overrides = overrides)
                persistSnapshot()
            }
    }

    override suspend fun snoozeDisablePrompt(nowMs: Long) {
        val until = nowMs + DISABLE_PROMPT_SNOOZE_MS
        _snoozedUntil.value = until
        val store = dataStore ?: return
        runCatchingRethrowingCancellation {
            store.edit { it[KEY_SNOOZED_UNTIL] = until }
        }
    }

    /** The ADR-0010 gate: probe-once (via ensureAvailable) + the one feature seam. */
    private suspend fun gate(): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.SpoilerGuard)
    }

    private suspend fun gateOrNull(): Boolean = routes != null && statusStore != null && gate()

    private suspend fun persistSnapshot() {
        val store = dataStore ?: return
        val text = json.encodeToString(SpoilerGuardSnapshot.serializer(), _snapshot.value)
        runCatchingRethrowingCancellation {
            store.edit { it[KEY_SNAPSHOT_JSON] = text }
        }
    }

    companion object {
        /** 15-minute disable-confirmation snooze (the JE "Don't ask again" window). */
        const val DISABLE_PROMPT_SNOOZE_MS: Long = 15 * 60 * 1000L

        private val KEY_SNAPSHOT_JSON = stringPreferencesKey("spoiler_guard.snapshot_json")
        private val KEY_SNOOZED_UNTIL = longPreferencesKey("spoiler_guard.disable_snoozed_until_ms")
    }
}
