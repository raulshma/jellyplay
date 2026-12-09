package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.isAvailableNowOrProbe
import com.raulshma.jellyplay.core.model.LiveSession
import com.raulshma.jellyplay.core.model.Branding
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.UsagePreview
import com.raulshma.jellyplay.core.model.AdminWhatsNewEntry
import com.raulshma.jellyplay.core.network.api.JellyPlayOpsRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Branding face (Wave 4.4): the authed mirror plus the anonymous
 * pre-login probe the login screen rides (the MaintenanceRepository
 * shape). The public probe is ungated by design (login decoration);
 * authed reads/writes ride the `branding` feature gate.
 */
interface BrandingRepository {
    /** Latest authed branding (disabled default). */
    val branding: StateFlow<Branding>

    /** Re-pulls the authed branding face. */
    suspend fun refresh()

    /** Anonymous probe for [serverAddress] (login screen); null = unavailable. */
    suspend fun refreshPublic(serverAddress: String?): Branding?

    /** Admin write (gated on branding). */
    suspend fun setBranding(branding: Branding): Boolean
}

class BrandingRepositoryImpl(
    private val routes: JellyPlayOpsRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
) : BrandingRepository {

    private val _branding = MutableStateFlow(Branding())
    override val branding: StateFlow<Branding> = _branding

    override suspend fun refresh() {
        val api = routes ?: return
        if (!gate()) return
        api.getBranding().getOrNull()?.let { _branding.value = it }
    }

    override suspend fun refreshPublic(serverAddress: String?): Branding? {
        val api = routes ?: return null
        val fetched = api.getPublicBranding(serverAddress).getOrNull() ?: return null
        _branding.value = fetched
        return fetched
    }

    override suspend fun setBranding(branding: Branding): Boolean {
        val api = routes ?: return false
        if (!gate()) return false
        val saved = api.setBranding(branding).getOrNull() ?: return false
        _branding.value = saved
        return true
    }

    private suspend fun gate(): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.Branding)
    }
}

object NoopBrandingRepository : BrandingRepository {
    override val branding: StateFlow<Branding> = MutableStateFlow(Branding())
    override suspend fun refresh() = Unit
    override suspend fun refreshPublic(serverAddress: String?): Branding? = null
    override suspend fun setBranding(branding: Branding): Boolean = false
}

/**
 * Active-streams face (Wave 4.4): live sessions for the header widget.
 * Null on the first read = endpoint unavailable (hide-forever probe at
 * the controller); later nulls just yield an empty tick.
 */
interface ActiveStreamsRepository {
    suspend fun refresh(): List<LiveSession>?
}

class ActiveStreamsRepositoryImpl(
    private val routes: JellyPlayOpsRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
) : ActiveStreamsRepository {

    override suspend fun refresh(): List<LiveSession>? {
        val api = routes ?: return null
        val store = statusStore ?: return null
        store.ensureAvailable()
        if (!featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.Events)) return null
        return api.getLiveSessions().getOrNull()
    }
}

object NoopActiveStreamsRepository : ActiveStreamsRepository {
    override suspend fun refresh(): List<LiveSession>? = null
}

/** Server-ops admin face (Wave 4.4): What's New, usage preview/send, cache epoch. */
interface OpsRepository {
    suspend fun whatsNew(): List<AdminWhatsNewEntry>
    suspend fun usagePreview(): UsagePreview?
    suspend fun sendUsage(): Boolean
    suspend fun invalidateCache(): Long?
    suspend fun cacheEpoch(): Long?
    suspend fun recordUsageEvent(name: String)
}

class OpsRepositoryImpl(
    private val routes: JellyPlayOpsRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
) : OpsRepository {

    override suspend fun whatsNew(): List<AdminWhatsNewEntry> {
        val api = routes ?: return emptyList()
        if (!gateSettingsSync()) return emptyList()
        return api.getWhatsNew().getOrNull().orEmpty()
    }

    override suspend fun usagePreview(): UsagePreview? {
        val api = routes ?: return null
        if (!gateUsage()) return null
        return api.getUsagePreview().getOrNull()
    }

    override suspend fun sendUsage(): Boolean {
        val api = routes ?: return false
        if (!gateUsage()) return false
        return api.sendUsage().getOrNull() ?: false
    }

    override suspend fun invalidateCache(): Long? {
        val api = routes ?: return null
        if (!gateSettingsSync()) return null
        return api.invalidateCache().getOrNull()
    }

    override suspend fun cacheEpoch(): Long? {
        val api = routes ?: return null
        if (!gateSettingsSync()) return null
        return api.getCacheEpoch().getOrNull()
    }

    override suspend fun recordUsageEvent(name: String) {
        val api = routes ?: return
        if (!gateUsage()) return
        api.recordUsageEvent(name)
    }

    /** WhatsNew/cache routes ride the meta settings-sync availability (plugin presence), like the dashboard tiles' meta gate shape. */
    private suspend fun gateSettingsSync(): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.SettingsSync)
    }

    private suspend fun gateUsage(): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, JellyPlayPluginFeatures.UsageStats)
    }
}

object NoopOpsRepository : OpsRepository {
    override suspend fun whatsNew(): List<AdminWhatsNewEntry> = emptyList()
    override suspend fun usagePreview(): UsagePreview? = null
    override suspend fun sendUsage(): Boolean = false
    override suspend fun invalidateCache(): Long? = null
    override suspend fun cacheEpoch(): Long? = null
    override suspend fun recordUsageEvent(name: String) = Unit
}

/**
 * Cache-invalidation coordinator (Wave 4.4): compares the server epoch
 * at start (wiping when it advanced while away) and wipes on every live
 * `cache-invalidated` broadcast. The epoch itself mirrors into user
 * preferences so restarts compare correctly.
 */
class CacheInvalidationCoordinator(
    private val opsRepository: OpsRepository,
    private val invalidator: MediaCacheInvalidator? = null,
    private val events: kotlinx.coroutines.flow.SharedFlow<JellyPlayPluginEvent>? = null,
    private val dataStore: DataStore<Preferences>? = null,
    scope: CoroutineScope? = null,
) {
    @Volatile
    private var lastEpoch: Long = -1L

    init {
        val appScope = scope
        if (appScope != null) {
            appScope.launch {
                runCatchingRethrowingCancellation {
                    val store = dataStore
                    val persisted = store?.data?.first()?.get(KEY_EPOCH) ?: -1L
                    lastEpoch = persisted
                    val current = opsRepository.cacheEpoch()
                    if (current != null && current > persisted) {
                        wipe(current)
                    } else if (current != null) {
                        lastEpoch = current
                    }
                }
            }
            val eventFlow = events
            if (eventFlow != null) {
                appScope.launch {
                    eventFlow.collect { event ->
                        if (event is JellyPlayPluginEvent.CacheInvalidated && event.epoch > lastEpoch) {
                            wipe(event.epoch)
                        }
                    }
                }
            }
        }
    }

    private suspend fun wipe(epoch: Long) {
        lastEpoch = epoch
        runCatchingRethrowingCancellation { invalidator?.invalidateCaches() }
        val store = dataStore ?: return
        store.edit { prefs -> prefs[KEY_EPOCH] = epoch }
    }

    private companion object {
        val KEY_EPOCH = longPreferencesKey("ops.cache_epoch")
    }
}
