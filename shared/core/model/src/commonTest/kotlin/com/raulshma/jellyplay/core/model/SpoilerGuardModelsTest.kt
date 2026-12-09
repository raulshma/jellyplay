package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 3.1 folds: protection predicate, target resolution, placeholders, advanced-mode scope. */
class SpoilerGuardModelsTest {

    private val seriesEntry = SpoilerGuardEntry(
        itemId = "series-1",
        kind = SpoilerProtectionKind.SERIES,
        tmdbId = "111",
        tvdbId = "222",
    )
    private val boxEntry = SpoilerGuardEntry(
        itemId = "box-1",
        kind = SpoilerProtectionKind.COLLECTION,
    )

    @Test
    fun isProtected_MatchesIdSeriesCollectionAndProviders() {
        val entries = listOf(seriesEntry, boxEntry)
        assertTrue(isSpoilerProtected(entries, itemId = "ep-1", seriesId = "series-1"))
        assertTrue(isSpoilerProtected(entries, itemId = "movie-1", collectionIds = listOf("box-1")))
        assertTrue(isSpoilerProtected(entries, itemId = "replaced", tmdbId = "111"))
        assertTrue(isSpoilerProtected(entries, itemId = "replaced", tvdbId = "222"))
        assertFalse(isSpoilerProtected(entries, itemId = "other", seriesId = "series-2", tmdbId = "999"))
    }

    @Test
    fun isProtected_DisabledEntriesNeverMatch() {
        val entries = listOf(seriesEntry.copy(enabled = false))
        assertFalse(isSpoilerProtected(entries, itemId = "ep-1", seriesId = "series-1"))
        assertFalse(isSpoilerProtected(entries, itemId = "replaced", tmdbId = "111"))
    }

    @Test
    fun snapshot_IsPendingByEitherProvider() {
        val snapshot = SpoilerGuardSnapshot(
            pending = listOf(
                SpoilerPendingEntry(providerKey = "tmdb:42", mediaType = "movie"),
                SpoilerPendingEntry(providerKey = "tvdb:7", mediaType = "tv"),
            ),
        )
        assertTrue(snapshot.isPending(tmdbId = "42", tvdbId = null))
        assertTrue(snapshot.isPending(tmdbId = null, tvdbId = "7"))
        assertFalse(snapshot.isPending(tmdbId = "43", tvdbId = "8"))
        assertFalse(snapshot.isPending(tmdbId = null, tvdbId = null))
    }

    @Test
    fun spoilerTargetFor_MapsKinds() {
        assertEquals("m1" to SpoilerProtectionKind.MOVIE, spoilerTargetFor(MediaType.MOVIE, "m1", null))
        assertEquals("s1" to SpoilerProtectionKind.SERIES, spoilerTargetFor(MediaType.SERIES, "s1", null))
        assertEquals("b1" to SpoilerProtectionKind.COLLECTION, spoilerTargetFor(MediaType.COLLECTION, "b1", null))
        assertEquals("s1" to SpoilerProtectionKind.SERIES, spoilerTargetFor(MediaType.EPISODE, "e1", "s1"))
        assertEquals("s1" to SpoilerProtectionKind.SERIES, spoilerTargetFor(MediaType.SEASON, "se1", "s1"))
        assertNull(spoilerTargetFor(MediaType.EPISODE, "e1", null))
        assertNull(spoilerTargetFor(MediaType.PLAYLIST, "p1", null))
        assertNull(spoilerTargetFor(MediaType.AUDIO, "a1", null))
    }

    @Test
    fun placeholders_MirrorTheServerFold() {
        assertEquals("Season 2, Episode 7", spoilerEpisodePlaceholder(2, 7))
        assertEquals("Episode 7", spoilerEpisodePlaceholder(null, 7))
        assertEquals("Season 2", spoilerEpisodePlaceholder(2, null))
        assertEquals("Episode", spoilerEpisodePlaceholder(null, null))
        assertEquals("Season 3", spoilerSeasonPlaceholder(3))
        assertEquals("Season", spoilerSeasonPlaceholder(null))
    }

    @Test
    fun nextUnwatched_ScopeIsFirstUnplayedPerSeries() {
        val episodes = listOf(
            SpoilerEpisodeRef("e3", "s1", 1, 3, played = false),
            SpoilerEpisodeRef("e1", "s1", 1, 1, played = true),
            SpoilerEpisodeRef("e2", "s1", 1, 2, played = false),
            SpoilerEpisodeRef("x2", "s2", 2, 1, played = false),
            SpoilerEpisodeRef("x1", "s2", 1, 5, played = false),
            SpoilerEpisodeRef("done", "s3", 1, 1, played = true),
        )
        assertEquals(setOf("e2", "x1"), nextUnwatchedEpisodeIds(episodes))
        assertTrue(nextUnwatchedEpisodeIds(emptyList()).isEmpty())
    }

    @Test
    fun wireKeys_RoundTrip() {
        assertEquals(SpoilerProtectionKind.SERIES, SpoilerProtectionKind.fromWireKey("series"))
        assertEquals(SpoilerProtectionKind.COLLECTION, SpoilerProtectionKind.fromWireKey("Collection"))
        assertNull(SpoilerProtectionKind.fromWireKey("episode"))
        assertEquals(SpoilerOverrideCategory.EPISODE_TITLES, SpoilerOverrideCategory.fromWireKey("episodeTitles"))
        assertEquals(SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE, SpoilerOverrideCategory.fromWireKey("advancedNextEpisode"))
        assertNull(SpoilerOverrideCategory.fromWireKey("bogus"))
    }

    @Test
    fun overrides_RevealedSetFolds() {
        val overrides = SpoilerOverrides(
            overrides = listOf(
                SpoilerOverrideState(SpoilerOverrideCategory.CAST, reveal = true),
                SpoilerOverrideState(SpoilerOverrideCategory.RATINGS, reveal = false),
            ),
            advancedMode = true,
        )
        assertEquals(setOf(SpoilerOverrideCategory.CAST), overrides.revealedCategories)
        assertTrue(overrides.reveals(SpoilerOverrideCategory.CAST))
        assertFalse(overrides.reveals(SpoilerOverrideCategory.RATINGS))
    }
}
