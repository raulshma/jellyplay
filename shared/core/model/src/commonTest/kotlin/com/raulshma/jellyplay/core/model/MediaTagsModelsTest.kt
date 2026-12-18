package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Chip derivation: group order/toggles, hidden values, minimum
 * resolution/score gates, distinct modes, MDBList scaling, language
 * ordering/flags, leaving labels, local fallback, locks/rules, presets.
 */
class MediaTagsModelsTest {

    private val nowMs = 1_700_000_000_000L

    private fun entry(
        stream: TagStreamFacts? = TagStreamFacts(
            resolution = "4K", source = "WEB", edition = "Director's Cut", versions = 2,
            videoCodecs = listOf("HEVC", "AV1"), hdrFormats = listOf("DV", "HDR10+", "SDR"),
            audioCodecs = listOf("TRUEHD ATMOS", "DD+"),
        ),
        namedRatings: List<TagNamedRating> = listOf(
            TagNamedRating("community", 7.5, 10),
            TagNamedRating("rogerebert", 3.5, 4),
            TagNamedRating("rtcritics", 83.0, 100),
        ),
        type: String = "Movie",
        itemId: String = "abc",
        leaving: TagLeaving? = null,
    ) = MediaTagEntry(
        itemId = itemId,
        type = type,
        genres = listOf("Drama", "Thriller"),
        officialRating = "PG-13",
        namedRatings = namedRatings,
        awards = listOf("IMDb Top 250 #12"),
        logos = listOf(TagLogo("A24", "studio")),
        audioLanguages = listOf("en", "es", "fr"),
        partialAudioLanguages = listOf("fr"),
        subtitleLanguages = listOf("en", "es"),
        sdhSubtitleLanguages = listOf("en"),
        stream = stream,
        customTags = listOf("Friday night"),
        leaving = leaving,
        revision = 5,
    )

    private fun labels(chips: List<MediaTagChip>) = chips.map { it.label }

    @Test
    fun `chips render in priority order across groups`() {
        // Genres and age rating opted in explicitly: the shipped defaults
        // keep both off.
        val chips = mediaTagChips(
            entry(), item = null,
            config = MediaTagConfig(showGenres = true, showAgeRating = true),
            nowMs = nowMs,
        )
        val groups = chips.map { it.group }
        assertEquals(MediaTagGroup.QUALITY, groups.first())
        assertTrue(groups.indexOf(MediaTagGroup.AGE_RATING) < groups.indexOf(MediaTagGroup.GENRE))
        assertTrue(groups.indexOf(MediaTagGroup.GENRE) < groups.indexOf(MediaTagGroup.LANGUAGE))
        assertTrue(groups.indexOf(MediaTagGroup.LOGO) < groups.indexOf(MediaTagGroup.CUSTOM))
        val text = labels(chips)
        assertTrue("4K ±" !in text) // not mixed
        assertTrue("4K" in text)
        assertTrue("WEB" in text)
        assertTrue("versions:2" in text)
        assertTrue("PG-13" in text)
        assertTrue("IMDb Top 250 #12" in text)
    }

    @Test
    fun `dedupeCommunityRating drops only the community restatement (V-01)`() {
        val withCommunity = entry().copy(communityRating = 7.5)
        val deduped = labels(
            mediaTagChips(withCommunity, null, MediaTagConfig(), nowMs = nowMs, dedupeCommunityRating = true),
        )
        assertTrue("7.5" !in deduped)
        // The other named ratings survive the dedupe.
        assertTrue(deduped.any { it.contains("/") || it.endsWith("%") || it == "83" })

        val kept = labels(mediaTagChips(withCommunity, null, MediaTagConfig(), nowMs = nowMs))
        assertTrue("7.5" in kept)
    }

    @Test
    fun `leaving soon outranks every other chip`() {
        val chips = mediaTagChips(
            entry(leaving = TagLeaving(nowMs + 3 * 86_400_000L, "maintainerr")),
            item = null,
            config = MediaTagConfig(),
            nowMs = nowMs,
        )
        assertEquals(MediaTagGroup.LEAVING, chips.first().group)
        assertEquals("Leaves in 3d", chips.first().label)
        assertEquals("Leaving tomorrow", leavingLabel(nowMs + 86_400_000L, nowMs))
        assertEquals("Leaving today", leavingLabel(nowMs - 1000, nowMs))
    }

    @Test
    fun `group toggles and hidden values filter chips`() {
        val config = MediaTagConfig(showGenres = false, hiddenValues = listOf("web", "A24"))
        val text = labels(mediaTagChips(entry(), null, config, nowMs = nowMs))
        assertTrue("Drama" !in text)
        assertTrue("WEB" !in text)
        assertTrue("A24" !in text)
        assertTrue("4K" in text)
        val disabled = mediaTagChips(entry(), null, MediaTagConfig(enabled = false), nowMs = nowMs)
        assertTrue(disabled.isEmpty())
    }

    @Test
    fun `surface toggles gate by media type and card surface`() {
        val config = MediaTagConfig(showOnMovies = false)
        assertTrue(mediaTagChips(entry(), null, config, nowMs = nowMs).isEmpty())
        val cw = mediaTagChips(
            entry(), null, MediaTagConfig(showOnContinueWatching = false),
            surface = MediaCardSurface.CONTINUE_WATCHING, nowMs = nowMs,
        )
        assertTrue(cw.isEmpty())
    }

    @Test
    fun `minimum resolution and hide-SDR gates apply to quality chips`() {
        val gated = labels(
            mediaTagChips(
                entry(), null,
                MediaTagConfig(minResolution = MediaTagMinResolution.P4K),
                nowMs = nowMs,
            ),
        )
        assertTrue("4K" in gated)
        val blocked = labels(
            mediaTagChips(
                entry(stream = TagStreamFacts(resolution = "720p")), null,
                MediaTagConfig(minResolution = MediaTagMinResolution.P1080),
                nowMs = nowMs,
            ),
        )
        assertTrue("720p" !in blocked)
        val noSdr = labels(
            mediaTagChips(entry(), null, MediaTagConfig(hideSdr = true), nowMs = nowMs),
        )
        assertTrue("SDR" !in noSdr)
        assertTrue("DV" in noSdr)
    }

    @Test
    fun `distinct modes collapse codec lists to the first value`() {
        val config = MediaTagConfig(
            soundMode = MediaTagDistinctMode.HIGHEST_ONLY,
            videoCodecMode = MediaTagDistinctMode.HIGHEST_ONLY,
            hdrMode = MediaTagDistinctMode.HIGHEST_ONLY,
        )
        val text = labels(mediaTagChips(entry(), null, config, nowMs = nowMs))
        assertTrue("TRUEHD ATMOS" in text)
        assertTrue("DD+" !in text)
        assertTrue("HEVC" in text)
        assertTrue("AV1" !in text)
        assertTrue("DV" in text)
        assertTrue("HDR10+" !in text)
    }

    @Test
    fun `named ratings scale formatting honors native scales and modes`() {
        val ebert = TagNamedRating("rogerebert", 3.5, 4)
        assertEquals("3.5/4", formatNamedRating(ebert, MediaTagConfig()))
        assertEquals(
            "87.5",
            formatNamedRating(ebert, MediaTagConfig(mdblistScaleMode = MdbListScaleMode.SCALE_100)),
        )
        assertEquals(
            "87.5%",
            formatNamedRating(
                TagNamedRating("rtcritics", 87.5, 100),
                MediaTagConfig(mdblistShowPercent = true),
            ),
        )
        assertEquals(
            "8.8",
            formatNamedRating(ebert, MediaTagConfig(mdblistScaleMode = MdbListScaleMode.SCALE_10)),
        )
        assertEquals(
            "4.4",
            formatNamedRating(ebert, MediaTagConfig(mdblistScaleMode = MdbListScaleMode.SCALE_5)),
        )
        // Per-source override beats the global mode.
        assertEquals(
            "3.5/4",
            formatNamedRating(
                ebert,
                MediaTagConfig(
                    mdblistScaleMode = MdbListScaleMode.SCALE_100,
                    mdblistSourceScales = mapOf("rogerebert" to "NATIVE"),
                ),
            ),
        )
    }

    @Test
    fun `minimum score gates named ratings on the ten scale`() {
        val config = MediaTagConfig(minimumScore = 8f)
        val text = labels(mediaTagChips(entry(), null, config, nowMs = nowMs))
        // community 7.5/10 and ebert 8.75/10-normalized: only ebert (and rt 8.3) pass.
        assertTrue("7.5" !in text)
        assertTrue("83" in text)
    }

    @Test
    fun `user rating dash renders only when no user rating exists`() {
        val withDash = labels(
            mediaTagChips(entry(), null, MediaTagConfig(showUserRatingDash = true), nowMs = nowMs),
        )
        assertTrue("—" in withDash)
        val withUser = labels(
            mediaTagChips(
                entry(namedRatings = listOf(TagNamedRating("user", 4.5, 5))),
                null,
                MediaTagConfig(showUserRatingDash = true),
                nowMs = nowMs,
            ),
        )
        assertTrue("—" !in withUser)
    }

    @Test
    fun `language chips flag partial dubs CC SDH and dual-multi`() {
        val text = labels(mediaTagChips(entry(), null, MediaTagConfig(), nowMs = nowMs))
        assertTrue(text.any { it.contains("EN") })
        assertTrue(text.any { it.contains("FR") && it.contains("±") })
        assertTrue("SDH" in text)
        assertTrue("Multi" in text)
        // CC replaces SDH when no SDH track exists.
        val ccOnly = entry().copy(sdhSubtitleLanguages = emptyList())
        val ccText = labels(mediaTagChips(ccOnly, null, MediaTagConfig(), nowMs = nowMs))
        assertTrue("CC" in ccText)
        assertTrue("SDH" !in ccText)
    }

    @Test
    fun `language priority orders chips and strict filter narrows`() {
        val entry = entry().copy(audioLanguages = listOf("es", "en", "fr"))
        val ordered = mediaTagChips(
            entry, null, MediaTagConfig(languagePriority = listOf("fr", "en")), nowMs = nowMs,
        ).filter { it.group == MediaTagGroup.LANGUAGE && it.label.contains(" ") }
        assertTrue(ordered.first().label.contains("FR"), "priority language first: ${ordered.map { it.label }}")
        val strict = labels(
            mediaTagChips(
                entry, null,
                MediaTagConfig(languagePriority = listOf("fr"), strictLanguageFilter = true),
                nowMs = nowMs,
            ),
        )
        assertTrue(strict.any { it.contains("FR") })
        assertTrue(strict.none { it.contains("ES") })
    }

    @Test
    fun `text overrides rename chips by label`() {
        val config = MediaTagConfig(textOverrides = mapOf("WEB" to "Streaming"))
        val text = labels(mediaTagChips(entry(), null, config, nowMs = nowMs))
        assertTrue("Streaming" in text)
        assertTrue("WEB" !in text)
    }

    @Test
    fun `local fallback derives entry and chips from the card projection`() {
        val item = MediaItem(
            id = "item-1",
            name = "Film",
            mediaType = MediaType.MOVIE,
            year = 2026,
            communityRating = 8.0f,
            officialRating = "R",
            genres = listOf("Action"),
            studios = listOf("Studio X"),
            tags = listOf("Synced: 2024"),
            qualityBadges = listOf(
                ItemQualityBadge.FOUR_K,
                ItemQualityBadge.DOLBY_VISION,
                ItemQualityBadge.ATMOS,
            ),
            episodeStreamInfo = EpisodeStreamInfo(hasSubtitles = true, audioLayout = "Atmos", audioLanguageCount = 3),
        )
        val local = localMediaTagEntry(item)
        assertEquals("4K", local.stream?.resolution)
        assertEquals(listOf("DV"), local.stream?.hdrFormats)
        val chips = labels(mediaTagChips(null, item, MediaTagConfig(), nowMs = nowMs))
        // entry null → quality fallback reads the badge projection directly.
        assertTrue("4K" in chips)
        assertTrue("DV" in chips)
        assertTrue("Atmos" in chips)
        // Age rating is off by default; opting in surfaces the local rating.
        assertTrue("R" !in chips)
        assertTrue(
            "R" in labels(mediaTagChips(null, item, MediaTagConfig(showAgeRating = true), nowMs = nowMs)),
        )
        assertTrue("CC" in chips)
        assertTrue("Multi" in chips)
    }

    @Test
    fun `locks and conditional rules resolve layout`() {
        val config = MediaTagConfig(
            itemLocks = mapOf("abc" to "BANDS"),
            conditionalRules = listOf(
                MediaTagConditionalRule(genre = "Drama", layout = MediaTagLayout.CAPTION),
            ),
        )
        assertEquals(MediaTagLayout.BANDS, config.effectiveFor(entry(), null).layout)
        val ruleOnly = MediaTagConfig(
            conditionalRules = listOf(
                MediaTagConditionalRule(genre = "drama", layout = MediaTagLayout.CAPTION),
            ),
        )
        assertEquals(MediaTagLayout.CAPTION, ruleOnly.effectiveFor(entry(), null).layout)
        val noMatch = MediaTagConfig(
            conditionalRules = listOf(
                MediaTagConditionalRule(genre = "Comedy", layout = MediaTagLayout.CAPTION),
            ),
        )
        assertEquals(MediaTagLayout.CORNERS, noMatch.effectiveFor(entry(), null).layout)
        // Server look payload beats rules (lock absent).
        val looked = entry().copy(lookJson = """{"layout":"SUMMARY"}""")
        assertEquals(MediaTagLayout.SUMMARY, ruleOnly.effectiveFor(looked, null).layout)
    }

    @Test
    fun `presets set coherent config states`() {
        // Genre and age-rating badges are opt-in: the shipped defaults are
        // off (the KIDS preset below opts in explicitly).
        assertEquals(false, MediaTagConfig().showGenres)
        assertEquals(false, MediaTagConfig().showAgeRating)
        val cinephile = MediaTagConfig().withPreset(MediaTagPreset.CINEPHILE)
        assertEquals(MediaTagDistinctMode.HIGHEST_ONLY, cinephile.soundMode)
        val minimal = MediaTagConfig().withPreset(MediaTagPreset.MINIMAL)
        assertEquals(MediaTagLayout.MINIMAL, minimal.layout)
        assertEquals(false, minimal.showGenres)
        val kids = MediaTagConfig().withPreset(MediaTagPreset.KIDS)
        assertEquals(true, kids.showGenres)
        assertEquals(true, kids.showAgeRating)
        assertEquals(115, kids.scalePercent)
        assertEquals(false, kids.showNamedRatings)
        val artwork = MediaTagConfig().withPreset(MediaTagPreset.ARTWORK_COLOR)
        assertEquals(true, artwork.artworkColorEnabled)
        assertEquals(MediaTagLayout.BANDS, artwork.layout)
    }

    @Test
    fun `civil year conversion matches known dates`() {
        assertEquals(1970, yearOfEpochMs(0))
        assertEquals(2023, yearOfEpochMs(1_700_000_000_000L))
        assertEquals(2000, yearOfEpochMs(946_684_800_000L))
        assertEquals(1900, yearOfEpochMs(-2_208_988_800_000L))
    }

    @Test
    fun `flag labels carry regional indicators`() {
        val en = languageFlagLabel("en")
        assertTrue(en.endsWith("EN"))
        assertEquals(2, en.substringBefore(" ").codePointCount(0, en.substringBefore(" ").length))
        assertEquals("FR", languageFlagLabel("fr").substringAfter(" "))
        assertEquals("XX", languageFlagLabel("xx").substringAfter(" ").ifEmpty { "XX" })
    }

    @Test
    fun `resolution ranks order`() {
        assertTrue(mediaTagResolutionRank("8K") > mediaTagResolutionRank("4K"))
        assertTrue(mediaTagResolutionRank("1080i") > mediaTagResolutionRank("720p"))
        assertEquals(-1, mediaTagResolutionRank(null))
        assertEquals(-1, mediaTagResolutionRank("bogus"))
    }

    @Test
    fun `extractLookLayout reads the stored payload`() {
        assertEquals("BANDS", extractLookLayout("""{"layout":"BANDS","density":"FULL"}"""))
        assertNull(extractLookLayout("""{"density":"FULL"}"""))
    }
}
