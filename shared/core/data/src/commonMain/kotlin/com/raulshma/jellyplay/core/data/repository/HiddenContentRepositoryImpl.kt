package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenContentSnapshot
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.network.api.JellyPlayHiddenContentRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Plugin-backed [HiddenContentRepository] with a DataStore offline mirror
 * (the SpoilerGuardRepository precedent) plus the one-time legacy migration:
 * `hidden_cw_item_ids` → continue-watching rows,
 * `next_up_excluded_series_ids` → next-up series rows. The legacy prefs are
 * NOT cleared (the home rows keep filtering off them locally); unhides
 * mirror the corresponding legacy clears so the surfaces agree.
 *
 * Writes are optimistic-local-first, then best-effort gated server calls;
 * a failed server write leaves the local row standing and the next
 * [refresh] reconciles (server wins on pull).
 */
class HiddenContentRepositoryImpl(
    private val routes: JellyPlayHiddenContentRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val dataStore: DataStore<Preferences>? = null,
    private val scope: CoroutineScope? = null,
    private val homeDiscoveryStore: HomeDiscoveryStore? = null,
    private val preferencesEditor: PreferencesEditor? = null,
) : HiddenContentRepository {

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val _snapshot = MutableStateFlow(HiddenContentSnapshot())
    override val snapshot: StateFlow<HiddenContentSnapshot> = _snapshot

    private val _snoozedUntil = MutableStateFlow(0L)
    override val hidePromptSnoozedUntilMs: StateFlow<Long> = _snoozedUntil

    private val json = Json { ignoreUnknownKeys = true }

    init {
        val store = dataStore
        val appScope = scope
        if (store != null && appScope != null) {
            appScope.launch {
                runCatchingRethrowingCancellation {
                    val prefs = store.data.first()
                    prefs[KEY_SNAPSHOT_JSON]?.let { text ->
                        runCatchingRethrowingCancellation {
                            json.decodeFromString<HiddenContentSnapshot>(text)
                        }.getOrNull()?.let { _snapshot.value = it }
                    }
                    _snoozedUntil.value = prefs[KEY_SNOOZED_UNTIL] ?: 0L
                    migrateLegacyOnce()
                }
            }
        }
    }

    override suspend fun refresh() {
        migrateLegacyOnce()
        gatedCall.call(routes, JellyPlayPluginFeatures.HiddenContent, Unit) { api ->
            val entries = api.getHiddenContent().getOrNull()
            if (entries != null) {
                // Server is the authority on pull — but keep purely-local rows the
                // server rejected (offline writes): merge by (item, scope) key with
                // the server row winning collisions.
                val serverKeys = entries.map { it.itemId to it.scope }.toSet()
                val localOnly = _snapshot.value.entries.filter { (it.itemId to it.scope) !in serverKeys }
                _snapshot.value = HiddenContentSnapshot(entries = entries + localOnly)
                persistSnapshot()
            }
        }
    }

    override suspend fun hide(
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope,
        seriesId: String?,
    ) {
        val entry = HiddenContentEntry(
            itemId = itemId,
            targetType = targetType,
            scope = scope,
            seriesId = seriesId ?: if (targetType == HiddenTargetType.SERIES) itemId else null,
            createdAt = wallNowMillis(),
        )
        _snapshot.value = HiddenContentSnapshot(
            entries = _snapshot.value.entries.filterNot { it.itemId == itemId && it.scope == scope } + entry,
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.hideContent(itemId, targetType, scope, entry.seriesId)
            .onSuccess { serverEntry ->
                _snapshot.value = HiddenContentSnapshot(
                    entries = _snapshot.value.entries.filterNot {
                        it.itemId == itemId && it.scope == scope
                    } + serverEntry,
                )
                persistSnapshot()
            }
    }

    override suspend fun unhide(itemId: String, scope: HiddenScope?) {
        _snapshot.value = HiddenContentSnapshot(
            entries = _snapshot.value.entries.filterNot {
                it.itemId == itemId && (scope == null || it.scope == scope)
            },
        )
        persistSnapshot()
        mirrorLegacyClears(itemId, scope)
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.unhideContent(itemId, scope)
    }

    override suspend fun clear(scope: HiddenScope?) {
        _snapshot.value = HiddenContentSnapshot(
            entries = if (scope == null) {
                emptyList()
            } else {
                _snapshot.value.entries.filterNot { it.scope == scope }
            },
        )
        persistSnapshot()
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.clearHiddenContent(scope)
    }

    override suspend fun snoozeHidePrompt(nowMs: Long) {
        val until = nowMs + HIDE_PROMPT_SNOOZE_MS
        _snoozedUntil.value = until
        val store = dataStore ?: return
        runCatchingRethrowingCancellation {
            store.edit { it[KEY_SNOOZED_UNTIL] = until }
        }
    }

    override suspend fun adminList(userId: String): List<HiddenContentEntry>? {
        val api = routes ?: return null
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return null
        return api.adminGetHiddenContent(userId).getOrNull()
    }

    override suspend fun adminHide(
        userId: String,
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope,
        seriesId: String?,
    ) {
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.adminHideContent(userId, itemId, targetType, scope, seriesId)
    }

    override suspend fun adminUnhide(userId: String, itemId: String, scope: HiddenScope?) {
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.adminUnhideContent(userId, itemId, scope)
    }

    override suspend fun adminClear(userId: String, scope: HiddenScope?) {
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.HiddenContent)) return
        api.adminClearHiddenContent(userId, scope)
    }

    /**
     * One-time copy of the legacy client-local sets into scoped rows (guarded
     * by a persisted flag). Runs local-first through [hide], so it lands in
     * the mirror even offline and reaches the server when the plugin is up.
     * The legacy prefs are deliberately NOT cleared — home rows keep
     * filtering off them; unhides mirror clears back (see [unhide]).
     */
    private suspend fun migrateLegacyOnce() {
        val store = homeDiscoveryStore ?: return
        val prefs = dataStore ?: return
        if (prefs.data.first()[KEY_MIGRATED] == true) return
        val slice = store.homeDiscovery.first()
        slice.hiddenCwItemIds.forEach { itemId ->
            hide(itemId, HiddenTargetType.ITEM, HiddenScope.CONTINUE_WATCHING)
        }
        slice.nextUpExcludedSeriesIds.forEach { seriesId ->
            hide(seriesId, HiddenTargetType.SERIES, HiddenScope.NEXT_UP, seriesId = seriesId)
        }
        runCatchingRethrowingCancellation {
            prefs.edit { it[KEY_MIGRATED] = true }
        }
    }

    /** Clears the legacy home-local sets beside their scoped unhides (idempotent store commands). */
    private fun mirrorLegacyClears(itemId: String, scope: HiddenScope?) {
        val editor = preferencesEditor ?: return
        if (scope == null || scope == HiddenScope.NEXT_UP || scope == HiddenScope.GLOBAL) {
            editor.edit { homeDiscovery.includeSeriesInNextUp(itemId) }
        }
        if (scope == null || scope == HiddenScope.CONTINUE_WATCHING || scope == HiddenScope.GLOBAL) {
            editor.edit { homeDiscovery.unhideCwItem(itemId) }
        }
    }

    private suspend fun persistSnapshot() {
        val store = dataStore ?: return
        val text = json.encodeToString(HiddenContentSnapshot.serializer(), _snapshot.value)
        runCatchingRethrowingCancellation {
            store.edit { it[KEY_SNAPSHOT_JSON] = text }
        }
    }

    companion object {
        /** 15-minute hide-confirmation snooze (the "Don't ask again" window). */
        const val HIDE_PROMPT_SNOOZE_MS: Long = 15 * 60 * 1000L

        private val KEY_SNAPSHOT_JSON = stringPreferencesKey("hidden_content.snapshot_json")
        private val KEY_SNOOZED_UNTIL = longPreferencesKey("hidden_content.hide_snoozed_until_ms")
        private val KEY_MIGRATED = booleanPreferencesKey("hidden_content.legacy_migrated")
    }
}
