package com.raulshma.jellyplay.core.data.paging

import com.raulshma.jellyplay.core.model.MediaImageTags
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Pins [musicDedupeKey]'s verified-identity contract: only server duplicates
 * sharing the same projected provider ids merge; same-name items with missing
 * or distinct provider ids stay separate cards.
 */
class MusicDedupeKeyTest {

    private fun item(
        id: String,
        name: String = "Same Name",
        type: MediaType = MediaType.ARTIST,
        providerIds: Map<String, String>? = null,
        primaryTag: String? = null,
        albumArtist: String? = null,
    ) = MediaItem(
        id = id,
        name = name,
        mediaType = type,
        providerIds = providerIds,
        albumArtist = albumArtist,
        imageTags = MediaImageTags(primary = primaryTag),
    )

    @Test
    fun `only single artist or album queries opt into dedupe`() {
        assertNull(musicDedupeKey(emptyList()))
        assertNull(musicDedupeKey(listOf(MediaType.MOVIE)))
        assertNull(musicDedupeKey(listOf(MediaType.AUDIO)))
        assertNull(musicDedupeKey(listOf(MediaType.ARTIST, MediaType.ALBUM)))
        assertNotNull(musicDedupeKey(listOf(MediaType.ARTIST)))
        assertNotNull(musicDedupeKey(listOf(MediaType.ALBUM)))
    }

    @Test
    fun `same name artists with missing or distinct provider ids are preserved`() {
        val keyOf = assertNotNull(musicDedupeKey(listOf(MediaType.ARTIST)))
        val items = listOf(
            item("a1"),
            item("a2", providerIds = emptyMap()),
            item("a3", providerIds = mapOf("musicbrainzartist" to "  ")),
            item("a4", providerIds = mapOf("musicbrainzartist" to "mb-1")),
            item("a5", providerIds = mapOf("musicbrainzartist" to "mb-2")),
            item("a6", providerIds = mapOf("tmdb" to "mb-1")),
        )

        assertNull(keyOf(items[0]))
        assertNull(keyOf(items[1]))
        assertNull(keyOf(items[2]))
        assertNotNull(keyOf(items[3]))
        assertNotNull(keyOf(items[4]))
        assertNotNull(keyOf(items[5]))
        assertNotEquals(keyOf(items[3]), keyOf(items[4]))
        assertNotEquals(keyOf(items[3]), keyOf(items[5]))
        assertEquals(
            listOf("a1", "a2", "a3", "a4", "a5", "a6"),
            dedupePageItems(items, keyOf).map { it.id },
        )
    }

    @Test
    fun `same name albums without provider identity stay separate`() {
        val keyOf = assertNotNull(musicDedupeKey(listOf(MediaType.ALBUM)))
        val items = listOf(
            item("al1", name = "Greatest Hits", type = MediaType.ALBUM),
            item("al2", name = "Greatest Hits", type = MediaType.ALBUM, albumArtist = null),
            item("al3", name = "Greatest Hits", type = MediaType.ALBUM, albumArtist = "Band", providerIds = emptyMap()),
            item(
                "al4",
                name = "Greatest Hits",
                type = MediaType.ALBUM,
                albumArtist = "Band",
                providerIds = mapOf("musicbrainzalbum" to "release-1"),
            ),
            item(
                "al5",
                name = "Greatest Hits",
                type = MediaType.ALBUM,
                albumArtist = "Band",
                providerIds = mapOf("musicbrainzalbum" to "release-2"),
            ),
        )

        assertNull(keyOf(items[0]))
        assertNull(keyOf(items[1]))
        assertNull(keyOf(items[2]))
        assertNotEquals(keyOf(items[3]), keyOf(items[4]))
        assertEquals(
            listOf("al1", "al2", "al3", "al4", "al5"),
            dedupePageItems(items, keyOf).map { it.id },
        )
    }

    @Test
    fun `duplicates sharing provider identity merge regardless of key order or case and prefer Primary art`() {
        val keyOf = assertNotNull(musicDedupeKey(listOf(MediaType.ARTIST)))
        val items = listOf(
            item(
                "a1",
                providerIds = mapOf("MusicBrainzArtist" to " mb-1 ", "tmdb" to "7"),
            ),
            item("other", providerIds = mapOf("musicbrainzartist" to "mb-2")),
            item(
                "a2",
                providerIds = mapOf("tmdb" to "7", "musicbrainzartist" to "mb-1"),
                primaryTag = "tag2",
            ),
            item(
                "a3",
                providerIds = mapOf("musicbrainzartist" to "mb-1", "tmdb" to "7"),
                primaryTag = "tag3",
            ),
        )

        assertEquals(keyOf(items[0]), keyOf(items[2]))
        assertEquals(keyOf(items[0]), keyOf(items[3]))
        assertEquals(
            listOf("a2", "other"),
            dedupePageItems(items, keyOf).map { it.id },
        )
    }

    @Test
    fun `provider identity encoding cannot collide across key or value separators`() {
        val keyOf = assertNotNull(musicDedupeKey(listOf(MediaType.ARTIST)))
        val first = item("a1", providerIds = mapOf("a=b" to "c"))
        val same = item("a2", providerIds = mapOf("A=B" to " c "))
        val different = item("a3", providerIds = mapOf("a" to "b=c"))

        assertEquals(keyOf(first), keyOf(same))
        assertNotEquals(keyOf(first), keyOf(different))
        assertEquals(
            listOf("a1", "a3"),
            dedupePageItems(listOf(first, same, different), keyOf).map { it.id },
        )
    }

    @Test
    fun `duplicate albums sharing provider identity merge while same-name distinct releases remain`() {
        val keyOf = assertNotNull(musicDedupeKey(listOf(MediaType.ALBUM)))
        val items = listOf(
            item(
                "al1",
                name = "Greatest Hits",
                type = MediaType.ALBUM,
                providerIds = mapOf("musicbrainzalbum" to "release-1", "other" to " "),
            ),
            item(
                "al2",
                name = "Greatest Hits",
                type = MediaType.ALBUM,
                providerIds = mapOf("musicbrainzalbum" to "release-1"),
                primaryTag = "tag2",
            ),
            item(
                "al3",
                name = "Greatest Hits",
                type = MediaType.ALBUM,
                providerIds = mapOf("musicbrainzalbum" to "release-2"),
            ),
        )

        assertEquals(keyOf(items[0]), keyOf(items[1]))
        assertNotEquals(keyOf(items[1]), keyOf(items[2]))
        assertEquals(
            listOf("al2", "al3"),
            dedupePageItems(items, keyOf).map { it.id },
        )
    }
}
