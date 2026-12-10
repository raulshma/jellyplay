package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.LeavingSoonSnapshot
import com.raulshma.jellyplay.core.model.sortedForLeavingSoon
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.network.api.JellyPlayLeavingSoonRoutes

/**
 * Leaving Soon data face: the dated-removal snapshot plus
 * keep/postpone/mark/request-removal actions, all behind the
 * `leaving-soon` imperative gate (silent no-ops when plugin-less).
 */
interface LeavingSoonRepository {
    /** The snapshot (soonest first); null when gated off / unreachable. */
    suspend fun snapshot(): LeavingSoonSnapshot?

    /** Forces a server refresh; returns the refreshed snapshot (or the stale read). */
    suspend fun refresh(): LeavingSoonSnapshot?

    suspend fun keep(jellyfinItemId: String): Boolean

    suspend fun postpone(jellyfinItemId: String, days: Int?): Boolean

    suspend fun markForRemoval(jellyfinItemId: String): Boolean

    suspend fun requestRemoval(jellyfinItemId: String, reason: String?): Boolean
}

/** Plugin-backed [LeavingSoonRepository]. */
class LeavingSoonRepositoryImpl(
    private val routes: JellyPlayLeavingSoonRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
) : LeavingSoonRepository {

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    override suspend fun snapshot(): LeavingSoonSnapshot? {
        val api = routes ?: return null
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return null
        val snapshot = api.getLeavingSoon().getOrNull() ?: return null
        return snapshot.copy(entries = snapshot.entries.sortedForLeavingSoon())
    }

    override suspend fun refresh(): LeavingSoonSnapshot? {
        val api = routes ?: return null
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return null
        api.refreshLeavingSoon().getOrNull()
        return snapshot()
    }

    override suspend fun keep(jellyfinItemId: String): Boolean {
        val api = routes ?: return false
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return false
        return api.keepLeavingSoon(jellyfinItemId).isSuccess
    }

    override suspend fun postpone(jellyfinItemId: String, days: Int?): Boolean {
        val api = routes ?: return false
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return false
        return api.postponeLeavingSoon(jellyfinItemId, days).isSuccess
    }

    override suspend fun markForRemoval(jellyfinItemId: String): Boolean {
        val api = routes ?: return false
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return false
        return api.markLeavingSoon(jellyfinItemId).isSuccess
    }

    override suspend fun requestRemoval(jellyfinItemId: String, reason: String?): Boolean {
        val api = routes ?: return false
        if (!gatedCall.openNow(JellyPlayPluginFeatures.LeavingSoon)) return false
        return api.requestLeavingSoonRemoval(jellyfinItemId, reason).isSuccess
    }
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopLeavingSoonRepository : LeavingSoonRepository {
    override suspend fun snapshot(): LeavingSoonSnapshot? = null
    override suspend fun refresh(): LeavingSoonSnapshot? = null
    override suspend fun keep(jellyfinItemId: String): Boolean = false
    override suspend fun postpone(jellyfinItemId: String, days: Int?): Boolean = false
    override suspend fun markForRemoval(jellyfinItemId: String): Boolean = false
    override suspend fun requestRemoval(jellyfinItemId: String, reason: String?): Boolean = false
}
