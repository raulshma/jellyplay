package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginGateCall
import com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore
import com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.clampVideoBookmarkLabel
import com.raulshma.jellyplay.core.model.resolveVideoBookmarks
import com.raulshma.jellyplay.core.model.wallNowMillis
import com.raulshma.jellyplay.core.network.api.JellyPlayVideoBookmarksRoutes
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Plugin-backed [VideoBookmarksRepository] with a DataStore offline mirror
 * (the SpoilerGuardRepository precedent). Writes are optimistic-local-first
 * then best-effort gated server calls; [refresh] merges server rows over
 * the mirror keeping purely-local rows (offline creates the server
 * rejected or never saw). Labels clamp to the contract cap client-side.
 */
class VideoBookmarksRepositoryImpl(
    private val routes: JellyPlayVideoBookmarksRoutes? = null,
    private val statusStore: JellyPlayPluginStatusStore? = null,
    private val featureGate: JellyPlayFeatureGate? = null,
    private val dataStore: DataStore<Preferences>? = null,
    private val scope: CoroutineScope? = null,
) : VideoBookmarksRepository {

    private val gatedCall = JellyPlayPluginGateCall(statusStore, featureGate)

    private val _bookmarks = MutableStateFlow<List<VideoBookmark>>(emptyList())
    override val bookmarks: StateFlow<List<VideoBookmark>> = _bookmarks

    private val json = Json { ignoreUnknownKeys = true }

    init {
        val store = dataStore
        val appScope = scope
        if (store != null && appScope != null) {
            appScope.launch {
                runCatchingRethrowingCancellation {
                    store.data.first()[KEY_BOOKMARKS_JSON]?.let { text ->
                        runCatchingRethrowingCancellation {
                            json.decodeFromString(ListSerializer(VideoBookmark.serializer()), text)
                        }.getOrNull()?.let { _bookmarks.value = it }
                    }
                }
            }
        }
    }

    override suspend fun refresh() {
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return
        val remote = api.getVideoBookmarks().getOrNull() ?: return
        mergeRemote(remote)
    }

    override suspend fun forItem(
        itemId: String,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): List<VideoBookmark> {
        val api = routes
        if (api != null && gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) {
            api.getVideoBookmarks(itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
                .getOrNull()
                ?.let { remote ->
                    mergeRemote(remote)
                    return resolveVideoBookmarks(_bookmarks.value, itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
                }
        }
        return resolveVideoBookmarks(_bookmarks.value, itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
    }

    override suspend fun upsert(
        id: String?,
        itemId: String,
        timestampTicks: Long,
        label: String,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): VideoBookmark {
        val now = wallNowMillis()
        val bookmarkId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().replace("-", "")
        val existing = _bookmarks.value.firstOrNull { it.id == bookmarkId }
        val local = VideoBookmark(
            id = bookmarkId,
            itemId = itemId,
            timestampTicks = maxOf(0L, timestampTicks),
            label = clampVideoBookmarkLabel(label),
            tmdbId = tmdbId,
            tvdbId = tvdbId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            matchKind = existing?.matchKind ?: com.raulshma.jellyplay.core.model.VideoBookmarkMatchKind.EXACT,
            createdAt = existing?.createdAt?.takeIf { it > 0 } ?: now,
            updatedAt = now,
        )
        replaceLocal(local)
        val api = routes ?: return local
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return local
        return api.upsertVideoBookmark(
            id = bookmarkId,
            itemId = itemId,
            timestampTicks = local.timestampTicks,
            label = local.label,
            tmdbId = tmdbId,
            tvdbId = tvdbId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
        ).getOrElse { local }.also { replaceLocal(it) }
    }

    override suspend fun delete(id: String) {
        _bookmarks.value = _bookmarks.value.filterNot { it.id == id }
        persist()
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return
        api.deleteVideoBookmark(id)
    }

    override suspend fun mergeDuplicates(ids: List<String>): VideoBookmark? {
        val localPrimary = _bookmarks.value.filter { it.id in ids }.minByOrNull { it.createdAt }
        val api = routes
        if (api != null && gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) {
            val merged = api.mergeVideoBookmarks(ids).getOrNull()
            if (merged != null) {
                _bookmarks.value = _bookmarks.value.filterNot { it.id in ids } + merged
                persist()
                return merged
            }
        }
        // Offline merge: earliest-created survives locally.
        _bookmarks.value = _bookmarks.value.filterNot { it.id in ids } +
            listOfNotNull(localPrimary)
        persist()
        return localPrimary
    }

    override suspend fun shift(ids: List<String>, itemId: String?, deltaTicks: Long) {
        val targets = if (ids.isNotEmpty()) {
            _bookmarks.value.filter { it.id in ids }
        } else if (itemId != null) {
            _bookmarks.value.filter { it.itemId == itemId }
        } else {
            emptyList()
        }
        targets.forEach { bookmark ->
            replaceLocal(bookmark.copy(timestampTicks = maxOf(0L, bookmark.timestampTicks + deltaTicks)))
        }
        persist()
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return
        api.offsetVideoBookmarks(ids, itemId, deltaTicks)
            .onSuccess { shifted -> shifted.forEach { replaceLocal(it) }; persist() }
    }

    override suspend fun relink(
        id: String,
        newItemId: String,
        tmdbId: String?,
        tvdbId: String?,
    ): VideoBookmark? {
        val existing = _bookmarks.value.firstOrNull { it.id == id } ?: return null
        val relinked = existing.copy(
            itemId = newItemId,
            tmdbId = tmdbId ?: existing.tmdbId,
            tvdbId = tvdbId ?: existing.tvdbId,
            updatedAt = wallNowMillis(),
        )
        replaceLocal(relinked)
        val api = routes ?: return relinked
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return relinked
        return api.relinkVideoBookmark(id, newItemId, tmdbId, tvdbId)
            .getOrElse { relinked }
            .also { replaceLocal(it) }
    }

    /** Server rows win collisions; purely-local rows survive (offline creates). */
    private suspend fun mergeRemote(remote: List<VideoBookmark>) {
        val remoteIds = remote.map { it.id }.toSet()
        val localOnly = _bookmarks.value.filterNot { it.id in remoteIds }
        _bookmarks.value = (remote + localOnly).sortedBy { it.createdAt }
        persist()
    }

    private fun replaceLocal(bookmark: VideoBookmark) {
        _bookmarks.value = _bookmarks.value.filterNot { it.id == bookmark.id } + bookmark
    }

    private suspend fun persist() {
        val store = dataStore ?: return
        val text = json.encodeToString(ListSerializer(VideoBookmark.serializer()), _bookmarks.value)
        runCatchingRethrowingCancellation {
            store.edit { it[KEY_BOOKMARKS_JSON] = text }
        }
    }

    companion object {
        private val KEY_BOOKMARKS_JSON = stringPreferencesKey("video_bookmarks.bookmarks_json")
    }
}
