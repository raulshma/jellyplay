package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.MediaTagStore
import com.raulshma.jellyplay.core.datastore.library.LibraryStore
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagPreset
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The Poster & Media Tags studio's view model (Wave 4.1): owns the
 * `media_tag_config` writes (through [LibraryStore]'s derived spec) plus
 * the plugin-backed admin faces (facets, look overrides, rebuild) through
 * the hoisted [MediaTagStore]. Export/import JSON is a pure fold
 * ([mediaTagConfigDiff]) so the diff preview is unit-testable.
 */
class MediaTagSettingsViewModel(
    private val libraryStore: LibraryStore,
    private val mediaTagStore: MediaTagStore,
) : JellyPlayViewModel() {

    /** The live studio config (the library slice's derived-JSON row). */
    val config: StateFlow<MediaTagConfig> = libraryStore.library
        .map { it.mediaTagConfig }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), MediaTagConfig())

    private val _overrides = MutableStateFlow<List<TagLookOverride>>(emptyList())
    val overrides: StateFlow<List<TagLookOverride>> = _overrides

    private val _facets = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    val facets: StateFlow<Map<String, Map<String, Int>>> = _facets

    private val _rebuildResult = MutableStateFlow<Int?>(null)
    val rebuildResult: StateFlow<Int?> = _rebuildResult

    /** Applies one config transform (the studio's single write funnel). */
    fun update(transform: (MediaTagConfig) -> MediaTagConfig) {
        val next = transform(config.value)
        scope.launch { libraryStore.setMediaTagConfig(next) }
    }

    fun applyPreset(preset: MediaTagPreset) {
        update { it.withPreset(preset) }
    }

    fun refreshAdminFaces() {
        scope.launch {
            mediaTagStore.refreshFacets()
            _facets.value = mediaTagStore.facets.value
            _overrides.value = mediaTagStore.lookOverrides()
        }
    }

    fun putOverride(itemId: String, scopeKey: String, lookJson: String) {
        scope.launch {
            mediaTagStore.putLookOverride(itemId, scopeKey, lookJson)
            _overrides.value = mediaTagStore.lookOverrides()
        }
    }

    fun deleteOverride(itemId: String, scopeKey: String) {
        scope.launch {
            mediaTagStore.deleteLookOverride(itemId, scopeKey)
            _overrides.value = mediaTagStore.lookOverrides()
        }
    }

    fun rebuild() {
        scope.launch {
            val built = mediaTagStore.rebuildCache()
            _rebuildResult.value = built
            mediaTagStore.refresh()
            _overrides.value = mediaTagStore.lookOverrides()
        }
    }

    /** Serializes [MediaTagConfig] for the export pane. */
    fun exportJson(configValue: MediaTagConfig): String =
        mediaTagJson.encodeToString(configValue)

    /** Parses an import payload; null when malformed (the UI keeps the field text). */
    fun parseImport(text: String): MediaTagConfig? = parseMediaTagConfig(text)

    suspend fun applyImport(parsed: MediaTagConfig) {
        runCatchingRethrowingCancellation {
            libraryStore.setMediaTagConfig(parsed)
        }
    }
}

private val mediaTagJson = Json { ignoreUnknownKeys = true }

/** Non-suspend parse helper (the BareRunCatching ratchet's sanctioned extraction). */
internal fun parseMediaTagConfig(text: String): MediaTagConfig? =
    runCatching { mediaTagJson.decodeFromString<MediaTagConfig>(text) }.getOrNull()

/**
 * Field-level diff between two config JSON payloads, one line per changed
 * leaf (`layout: CORNERS → BANDS`), sorted by key path. Pure: malformed
 * input on either side diffs as the single line `invalid`.
 */
internal fun mediaTagConfigDiff(oldJson: String, newJson: String): List<String> {
    val oldTree = runCatching { mediaTagJson.parseToJsonElement(oldJson).jsonObject }.getOrNull()
    val newTree = runCatching { mediaTagJson.parseToJsonElement(newJson).jsonObject }.getOrNull()
    if (oldTree == null || newTree == null) return listOf("invalid")
    val lines = mutableListOf<String>()
    collectDiff("", oldTree, newTree, lines)
    return lines.sorted()
}

private fun collectDiff(path: String, old: JsonElement, new: JsonElement, lines: MutableList<String>) {
    if (old is JsonObject && new is JsonObject) {
        val keys = (old.keys + new.keys).toSortedSet()
        for (key in keys) {
            val childPath = if (path.isEmpty()) key else "$path.$key"
            val oldChild = old[key]
            val newChild = new[key]
            if (oldChild == null || newChild == null) {
                lines += "$childPath: ${renderDiffValue(oldChild)} → ${renderDiffValue(newChild)}"
            } else {
                collectDiff(childPath, oldChild, newChild, lines)
            }
        }
        return
    }
    if (old != new) {
        lines += "$path: ${renderDiffValue(old)} → ${renderDiffValue(new)}"
    }
}

private fun renderDiffValue(element: JsonElement?): String = when (element) {
    null -> "∅"
    is JsonPrimitive -> element.content
    else -> element.toString()
}
