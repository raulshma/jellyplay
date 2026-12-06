package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.HomeSectionsResult

/**
 * Cheap structural fingerprint of a [HomeSectionsResult] for
 * [HomeSectionsSnapshotStore.persist]'s dedup window:
 * ONE string per fetch (indexed loops, no per-item object allocations),
 * covering what a foreground home refresh can change — failed section types,
 * per-section header identity (id/title/type/libraryId/collectionType/seed
 * id) and, per item, the id plus the user-data fields the home rows render
 * (playback position, played + favorite flags). Deliberately NOT the full
 * payload: metadata-only changes (overview text, ratings, …) do not alter
 * it, which is exactly the "equal fingerprint does not imply a
 * byte-identical encode" caveat documented at the call site. Hashed to a
 * single Int for retention in the in-memory dedup record. Order-sensitive:
 * a re-ordered section or item list produces a different fingerprint, so
 * re-orderings still take the exact encode+compare path. Pinned by
 * `HomeSnapshotFingerprintTest` (jvmTest) — the field set here IS the
 * dedup-window contract; extend it when the home rows start rendering
 * another user-data field.
 *
 * Plugin rows (PLUGIN_ROW) fingerprint their [com.raulshma.jellyplay.core.model.JellyPlayRowEntry]
 * list the same way — header payload aside, the entries render exactly the
 * fields the media items do (title+year tiles and resolved cards with
 * position/played/favorite), so an un fingerprinted change would let a
 * watched flip or a re-curated list sit stale for a full dedup window.
 */
internal object HomeSnapshotFingerprint {

    private fun mix(hash: Int, value: Int): Int = hash * 31 + value
    private fun mixStr(hash: Int, value: String?): Int = hash * 31 + (value?.hashCode() ?: 0)
    private fun mixNullableLong(hash: Int, value: Long?): Int =
        hash * 31 + if (value == null) 0 else (value.hashCode() * 31 + 1)
    private fun mixBool(hash: Int, value: Boolean): Int = hash * 31 + if (value) 1231 else 1237

    fun of(result: HomeSectionsResult): Int {
        var hash = 17
        hash = mix(hash, result.failedSectionTypes.size)
        for (failedType in result.failedSectionTypes) {
            hash = mix(hash, failedType.ordinal + 1)
        }
        hash = mix(hash, 0x23)
        val sections = result.sections
        hash = mix(hash, sections.size)
        for (s in sections.indices) {
            val section = sections[s]
            hash = mixStr(hash, section.id)
            hash = mixStr(hash, section.title)
            hash = mix(hash, section.type.ordinal + 1)
            hash = mixStr(hash, section.libraryId)
            hash = mixStr(hash, section.collectionType)
            hash = mixStr(hash, section.seedItem?.id)
            val sectionItems = section.items
            hash = mix(hash, sectionItems.size)
            for (i in sectionItems.indices) {
                val item = sectionItems[i]
                hash = mixStr(hash, item.id)
                hash = mixNullableLong(hash, item.playbackPositionTicks)
                hash = mixBool(hash, item.isPlayed)
                hash = mixBool(hash, item.isFavorite)
            }
            // Plugin rows: the curated entry list IS the row's content —
            // order, fallback-tile text and the resolved cards' user-data
            // fields all render, so all fingerprint.
            val rowEntries = section.jellyPlayRowEntries
            hash = mix(hash, rowEntries.size)
            for (i in rowEntries.indices) {
                val entry = rowEntries[i]
                hash = mixStr(hash, entry.title)
                hash = mixStr(hash, entry.year)
                val local = entry.localItem
                if (local == null) {
                    hash = mix(hash, 0)
                } else {
                    hash = mix(hash, 1)
                    hash = mixStr(hash, local.id)
                    hash = mixNullableLong(hash, local.playbackPositionTicks)
                    hash = mixBool(hash, local.isPlayed)
                    hash = mixBool(hash, local.isFavorite)
                }
            }
        }
        return hash
    }
}
