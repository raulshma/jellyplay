package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.data.session.isAvailableNowOrProbe
import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.HouseholdReviews
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.UserReview
import com.raulshma.jellyplay.core.network.api.JellyPlaySocialRoutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Plugin-backed [SocialRepository]: every call sits behind its capability
 * gate (ensureAvailable probe + the user-reviews/activity-feed toggles);
 * failures degrade to null/false silently (the detail surfaces hide).
 */
class SocialRepositoryImpl(
    private val routes: JellyPlaySocialRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
) : SocialRepository {

    private val _activity = MutableStateFlow<List<ActivityEntry>>(emptyList())
    override val activity: StateFlow<List<ActivityEntry>> = _activity

    override suspend fun getReviews(itemId: String): HouseholdReviews? {
        val api = routes ?: return null
        if (!gate(JellyPlayPluginFeatures.UserReviews)) return null
        return api.getReviews(itemId).getOrNull()
    }

    override suspend fun upsertReview(itemId: String, rating: Double?, body: String?): UserReview? {
        val api = routes ?: return null
        if (!gate(JellyPlayPluginFeatures.UserReviews)) return null
        return api.upsertReview(itemId, rating, body).getOrNull()
    }

    override suspend fun deleteReview(id: String): Boolean {
        val api = routes ?: return false
        if (!gate(JellyPlayPluginFeatures.UserReviews)) return false
        return api.deleteReview(id).isSuccess
    }

    override suspend fun adminDeleteReview(id: String): Boolean {
        val api = routes ?: return false
        if (!gate(JellyPlayPluginFeatures.UserReviews)) return false
        return api.adminDeleteReview(id).isSuccess
    }

    override suspend fun refreshActivity(limit: Int) {
        val api = routes ?: return
        if (!gate(JellyPlayPluginFeatures.ActivityFeed)) return
        val entries = api.getActivity(limit).getOrNull() ?: return
        _activity.value = entries
    }

    private suspend fun gate(feature: String): Boolean {
        val store = statusStore ?: return false
        if (routes == null) return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, feature)
    }
}
