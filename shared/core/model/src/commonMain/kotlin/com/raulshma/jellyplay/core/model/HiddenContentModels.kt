package com.raulshma.jellyplay.core.model

import kotlinx.serialization.Serializable

/**
 * Hidden Content domain (Wave 3.2) — the client mirror of the plugin's
 * `hidden-content` contract area: per-user global + surface-scoped
 * suppressions (continue-watching / next-up / home), enforced server-side
 * by the middleware and mirrored locally for offline surfaces.
 */

/** Suppression scopes (wire spellings are the plugin contract's). */
@Serializable
enum class HiddenScope(val wireKey: String) {
    GLOBAL("global"),
    CONTINUE_WATCHING("continuewatching"),
    NEXT_UP("nextup"),
    HOME("home"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): HiddenScope? =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() }
    }
}

/** What kind of thing a hidden row points at (wire spellings are the contract's). */
@Serializable
enum class HiddenTargetType(val wireKey: String) {
    MOVIE("movie"),
    SERIES("series"),
    SEASON("season"),
    EPISODE("episode"),
    PERSON("person"),
    COLLECTION("collection"),
    LIBRARY("library"),
    PLAYLIST("playlist"),
    /** Migrated ids whose type was never recorded (the legacy CW set). */
    ITEM("item"),
    ;

    companion object {
        fun fromWireKey(wireKey: String?): HiddenTargetType? =
            entries.firstOrNull { it.wireKey == wireKey?.lowercase() }
    }
}

/** The target type a media type hides as (null = not hideable from a menu). */
fun hiddenTargetTypeFor(mediaType: MediaType): HiddenTargetType? = when (mediaType) {
    MediaType.MOVIE -> HiddenTargetType.MOVIE
    MediaType.SERIES -> HiddenTargetType.SERIES
    MediaType.SEASON -> HiddenTargetType.SEASON
    MediaType.EPISODE -> HiddenTargetType.EPISODE
    MediaType.COLLECTION -> HiddenTargetType.COLLECTION
    MediaType.PLAYLIST -> HiddenTargetType.PLAYLIST
    MediaType.FOLDER -> HiddenTargetType.LIBRARY
    else -> null
}

/** One suppression row. [seriesId] carries parent-series inheritance for children. */
@Serializable
data class HiddenContentEntry(
    val itemId: String,
    val targetType: HiddenTargetType,
    val scope: HiddenScope = HiddenScope.GLOBAL,
    val seriesId: String? = null,
    val createdAt: Long = 0L,
)

/** The repository's whole local state: every row for the signed-in user. */
@Serializable
data class HiddenContentSnapshot(
    val entries: List<HiddenContentEntry> = emptyList(),
) {
    /** Rows in force for [scope]: global rows plus that surface's scoped rows. */
    fun entriesFor(scope: HiddenScope): List<HiddenContentEntry> =
        entries.filter { it.scope == HiddenScope.GLOBAL || it.scope == scope }

    /** Hidden item ids in force for [scope]. */
    fun hiddenItemIds(scope: HiddenScope): Set<String> =
        entriesFor(scope).filter { it.targetType != HiddenTargetType.PERSON }.map { it.itemId }.toSet()

    /** Hidden series ids in force for [scope] (series rows + children inheritance keys). */
    fun hiddenSeriesIds(scope: HiddenScope): Set<String> =
        entriesFor(scope).flatMap { entry ->
            listOfNotNull(
                entry.seriesId,
                entry.itemId.takeIf { entry.targetType == HiddenTargetType.SERIES },
            )
        }.toSet()

    /** Hidden person ids (global scope only applies to cast — scoped person rows ride entriesFor too). */
    fun hiddenPersonIds(scope: HiddenScope): Set<String> =
        entriesFor(scope).filter { it.targetType == HiddenTargetType.PERSON }.map { it.itemId }.toSet()

    /** Server-mirror suppression verdict over plain ids (the middleware predicate, client side). */
    fun isHidden(
        itemId: String?,
        seriesId: String? = null,
        scope: HiddenScope = HiddenScope.GLOBAL,
    ): Boolean {
        if (itemId.isNullOrBlank()) return false
        val inForce = entriesFor(scope)
        return inForce.any { entry ->
            entry.itemId == itemId ||
                (!seriesId.isNullOrBlank() && entry.seriesId == seriesId) ||
                (entry.targetType == HiddenTargetType.SERIES && entry.itemId == seriesId)
        }
    }

    /** Whether a person id is hidden (cast suppression). */
    fun isPersonHidden(personId: String?): Boolean =
        !personId.isNullOrBlank() && entries.any {
            it.targetType == HiddenTargetType.PERSON && it.itemId == personId
        }
}

/** Drops hidden items from a media list for one surface scope (the client-side mirror fold). */
fun List<MediaItem>.filterHidden(snapshot: HiddenContentSnapshot, scope: HiddenScope): List<MediaItem> {
    if (snapshot.entries.isEmpty()) return this
    val itemIds = snapshot.hiddenItemIds(scope)
    val seriesIds = snapshot.hiddenSeriesIds(scope)
    if (itemIds.isEmpty() && seriesIds.isEmpty()) return this
    return filter { item ->
        item.id !in itemIds && (item.seriesId == null || item.seriesId !in seriesIds)
    }
}
