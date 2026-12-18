package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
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
import kotlinx.coroutines.flow.update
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

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val _snoozedUntil = MutableStateFlow(0L)
    override val disablePromptSnoozedUntilMs: StateFlow<Long> = _snoozedUntil

    private val json = Json { ignoreUnknownKeys = true }

    private val mirror = JsonSnapshotMirror(
        dataStore = dataStore,
        scope = scope,
        key = KEY_SNAPSHOT_JSON,
        serializer = SpoilerGuardSnapshot.serializer(),
        json = json,
        initial = SpoilerGuardSnapshot(),
        // Merge-max, never overwrite: a snooze armed before the first
        // DataStore emission must survive hydration (the persisted read
        // can land after the optimistic set — the CI flake this fixes).
        onHydrate = { prefs ->
            prefs[KEY_SNOOZED_UNTIL]?.let { persisted ->
                _snoozedUntil.update { current -> maxOf(current, persisted) }
            }
        },
    )

    override val snapshot: StateFlow<SpoilerGuardSnapshot> = mirror.value

    override suspend fun refresh() {
        val api = routes ?: return
        val store = statusStore ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        val guard = api.getSpoilerGuard().getOrNull() ?: return
        val pending = api.getSpoilerPending().getOrNull() ?: return
        val overrides = api.getSpoilerOverrides().getOrNull() ?: return
        mirror.update { SpoilerGuardSnapshot(guard = guard, pending = pending, overrides = overrides) }
    }

    override suspend fun protect(
        itemId: String,
        kind: SpoilerProtectionKind,
        tmdbId: String?,
        tvdbId: String?,
    ) {
        val now = wallNowMillis()
        val entry = mirror.updateWithResult { snapshot ->
            val previous = snapshot.guard.firstOrNull { it.itemId == itemId }
            val newEntry = SpoilerGuardEntry(
                itemId = itemId,
                kind = kind,
                tmdbId = tmdbId ?: previous?.tmdbId,
                tvdbId = tvdbId ?: previous?.tvdbId,
                enabled = true,
                createdAt = previous?.createdAt ?: now,
                updatedAt = now,
            )
            snapshot.copy(
                guard = snapshot.guard.filterNot { it.itemId == itemId } + newEntry,
            ) to newEntry
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        api.protectSpoilerGuard(itemId, kind, entry.tmdbId, entry.tvdbId, enabled = true)
            .onSuccess { serverEntry ->
                mirror.update { snapshot ->
                    snapshot.copy(
                        guard = snapshot.guard.filterNot { it.itemId == itemId } + serverEntry,
                    )
                }
            }
    }

    override suspend fun setEnabled(itemId: String, enabled: Boolean) {
        val current = mirror.updateWithResult<SpoilerGuardEntry?> { snapshot ->
            val existing = snapshot.guard.firstOrNull { it.itemId == itemId }
            if (existing == null) {
                snapshot to null
            } else {
                snapshot.copy(
                    guard = snapshot.guard.map {
                        if (it.itemId == itemId) it.copy(enabled = enabled, updatedAt = wallNowMillis()) else it
                    },
                ) to existing
            }
        } ?: return
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        api.protectSpoilerGuard(itemId, current.kind, current.tmdbId, current.tvdbId, enabled = enabled)
    }

    override suspend fun unprotect(itemId: String) {
        mirror.update { snapshot ->
            snapshot.copy(
                guard = snapshot.guard.filterNot { it.itemId == itemId },
            )
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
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
        mirror.update { snapshot ->
            snapshot.copy(
                pending = (snapshot.pending.filterNot { it.providerKey in keys } +
                    keys.map { key ->
                        com.raulshma.jellyplay.core.model.SpoilerPendingEntry(
                            providerKey = key,
                            mediaType = mediaType,
                            title = title,
                            createdAt = now,
                        )
                    }).sortedBy { it.createdAt },
            )
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        api.addSpoilerPending(mediaType, tmdbId, tvdbId, title)
            .onSuccess { pending ->
                mirror.update { snapshot -> snapshot.copy(pending = pending) }
            }
    }

    override suspend fun removePending(providerKey: String) {
        mirror.update { snapshot ->
            snapshot.copy(
                pending = snapshot.pending.filterNot { it.providerKey == providerKey },
            )
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        api.removeSpoilerPending(providerKey)
    }

    override suspend fun setOverride(category: SpoilerOverrideCategory, reveal: Boolean) {
        val now = wallNowMillis()
        mirror.update { snapshot ->
            val current = snapshot.overrides
            val updated = current.copy(
                overrides = current.overrides.filterNot { it.category == category } +
                    com.raulshma.jellyplay.core.model.SpoilerOverrideState(category, reveal, now),
                advancedMode = if (category == SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE) {
                    reveal
                } else {
                    current.advancedMode
                },
            )
            snapshot.copy(overrides = updated)
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.SpoilerGuard)) return
        api.setSpoilerOverride(category, reveal)
            .onSuccess { overrides ->
                mirror.update { snapshot -> snapshot.copy(overrides = overrides) }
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

    companion object {
        /** 15-minute disable-confirmation snooze (the "Don't ask again" window). */
        const val DISABLE_PROMPT_SNOOZE_MS: Long = 15 * 60 * 1000L

        private val KEY_SNAPSHOT_JSON = stringPreferencesKey("spoiler_guard.snapshot_json")
        private val KEY_SNOOZED_UNTIL = longPreferencesKey("spoiler_guard.disable_snoozed_until_ms")
    }
}
