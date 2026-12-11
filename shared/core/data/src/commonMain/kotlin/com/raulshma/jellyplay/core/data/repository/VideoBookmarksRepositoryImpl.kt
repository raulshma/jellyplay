package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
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
import kotlinx.coroutines.flow.StateFlow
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

    private val json = Json { ignoreUnknownKeys = true }

    private val mirror = JsonSnapshotMirror(
        dataStore = dataStore,
        scope = scope,
        key = KEY_BOOKMARKS_JSON,
        serializer = ListSerializer(VideoBookmark.serializer()),
        json = json,
        initial = emptyList(),
    )

    override val bookmarks: StateFlow<List<VideoBookmark>> = mirror.value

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
                    return resolveVideoBookmarks(bookmarks.value, itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
                }
        }
        return resolveVideoBookmarks(bookmarks.value, itemId, tmdbId, tvdbId, seasonNumber, episodeNumber)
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
        val local = mirror.updateWithResult { current ->
            val existing = current.firstOrNull { it.id == bookmarkId }
            val newLocal = VideoBookmark(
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
            (current.filterNot { it.id == bookmarkId } + newLocal) to newLocal
        }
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
        mirror.update { current -> current.filterNot { it.id == id } }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return
        api.deleteVideoBookmark(id)
    }

    override suspend fun mergeDuplicates(ids: List<String>): VideoBookmark? {
        val api = routes
        if (api != null && gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) {
            val merged = api.mergeVideoBookmarks(ids).getOrNull()
            if (merged != null) {
                mirror.update { current -> current.filterNot { it.id in ids } + merged }
                return merged
            }
        }
        // Offline merge: earliest-created survives locally.
        return mirror.updateWithResult { current ->
            val primary = current.filter { it.id in ids }.minByOrNull { it.createdAt }
            (current.filterNot { it.id in ids } + listOfNotNull(primary)) to primary
        }
    }

    override suspend fun shift(ids: List<String>, itemId: String?, deltaTicks: Long) {
        mirror.update { current ->
            val targets = if (ids.isNotEmpty()) {
                current.filter { it.id in ids }
            } else if (itemId != null) {
                current.filter { it.itemId == itemId }
            } else {
                emptyList()
            }
            targets.fold(current) { acc, bookmark ->
                acc.filterNot { it.id == bookmark.id } +
                    bookmark.copy(timestampTicks = maxOf(0L, bookmark.timestampTicks + deltaTicks))
            }
        }
        val api = routes ?: return
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return
        api.offsetVideoBookmarks(ids, itemId, deltaTicks)
            .onSuccess { shifted ->
                mirror.update { current ->
                    shifted.fold(current) { acc, bookmark ->
                        acc.filterNot { it.id == bookmark.id } + bookmark
                    }
                }
            }
    }

    override suspend fun relink(
        id: String,
        newItemId: String,
        tmdbId: String?,
        tvdbId: String?,
    ): VideoBookmark? {
        val relinked = mirror.updateWithResult<VideoBookmark?> { current ->
            val existing = current.firstOrNull { it.id == id }
            if (existing == null) {
                current to null
            } else {
                val newRelinked = existing.copy(
                    itemId = newItemId,
                    tmdbId = tmdbId ?: existing.tmdbId,
                    tvdbId = tvdbId ?: existing.tvdbId,
                    updatedAt = wallNowMillis(),
                )
                (current.filterNot { it.id == id } + newRelinked) to newRelinked
            }
        } ?: return null
        val api = routes ?: return relinked
        if (!gatedCall.openNow(JellyPlayPluginFeatures.VideoBookmarks)) return relinked
        return api.relinkVideoBookmark(id, newItemId, tmdbId, tvdbId)
            .getOrElse { relinked }
            .also { replaceLocal(it) }
    }

    /** Server rows win collisions; purely-local rows survive (offline creates). */
    private suspend fun mergeRemote(remote: List<VideoBookmark>) {
        mirror.update { current ->
            val remoteIds = remote.map { it.id }.toSet()
            val localOnly = current.filterNot { it.id in remoteIds }
            (remote + localOnly).sortedBy { it.createdAt }
        }
    }

    private suspend fun replaceLocal(bookmark: VideoBookmark) {
        mirror.update { current -> current.filterNot { it.id == bookmark.id } + bookmark }
    }

    companion object {
        private val KEY_BOOKMARKS_JSON = stringPreferencesKey("video_bookmarks.bookmarks_json")
    }
}
