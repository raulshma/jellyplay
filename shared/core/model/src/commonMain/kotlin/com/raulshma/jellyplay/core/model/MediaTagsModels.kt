package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Extended media tags: the client projections of the plugin's
 * `tag-cache` entries plus the persisted Poster & Media Tags config. The
 * server computes every group once; [MediaTagStore] merges deltas here and
 * cards render [mediaTagChips] with synchronous O(1) lookups — zero
 * per-card effects. Without the plugin, [localMediaTagEntry] derives the
 * subset the card projections actually carry.
 */

@Immutable
@Serializable
enum class MediaTagLayout { CORNERS, BANDS, CAPTION, SUMMARY, MINIMAL }

@Immutable
@Serializable
enum class MediaTagDensity { FULL, COMPACT }

@Immutable
@Serializable
enum class MediaTagSpacing { TIGHT, DEFAULT, ROOMY }

/** Nine-anchor placement for the Corners layout. */
@Immutable
@Serializable
enum class MediaTagAnchor { TOP_START, TOP_CENTER, TOP_END, CENTER_START, CENTER, CENTER_END, BOTTOM_START, BOTTOM_CENTER, BOTTOM_END }

@Immutable
@Serializable
enum class MediaTagDistinctMode { HIGHEST_ONLY, ALL_DISTINCT }

@Immutable
@Serializable
enum class MediaTagAggregation { REPRESENTATIVE, LATEST, BEST, SHARED, MIXED }

@Immutable
@Serializable
enum class MediaTagMinResolution(val rank: Int) { OFF(0), P720(4), P1080(5), P4K(7) }

/** Per-source MDBList display scale (the native scale keeps the source's own units). */
@Immutable
@Serializable
enum class MdbListScaleMode { NATIVE, SCALE_100, SCALE_10, SCALE_5 }

/** Which card surface a chip computation is for (per-surface group toggles key off it). */
@Immutable
@Serializable
enum class MediaCardSurface { GRID, CONTINUE_WATCHING, NEXT_UP, LIST }

/** One conditional look rule: the first match (after item/series locks) overrides layout/density. */
@Immutable
@Serializable
data class MediaTagConditionalRule(
    val libraryId: String? = null,
    val mediaType: String? = null,
    val genre: String? = null,
    val officialRating: String? = null,
    val layout: MediaTagLayout? = null,
    val density: MediaTagDensity? = null,
)

@Immutable
@Serializable
data class TagNamedRating(
    val source: String,
    val value: Double,
    val scaleMax: Int,
    val votes: Int? = null,
)

@Immutable
@Serializable
data class TagLogo(
    val label: String,
    val kind: String,
)

@Immutable
@Serializable
data class TagStreamFacts(
    val resolution: String? = null,
    val interlaced: Boolean = false,
    val source: String? = null,
    val edition: String? = null,
    val versions: Int = 1,
    val videoCodecs: List<String> = emptyList(),
    val hdrFormats: List<String> = emptyList(),
    val audioCodecs: List<String> = emptyList(),
    val runtimeTicks: Long? = null,
    val aspectRatio: String? = null,
    val frameRate: Double? = null,
    val bitrateBps: Long? = null,
    val is3D: Boolean = false,
    val mixedQuality: Boolean = false,
)

@Immutable
@Serializable
data class TagPeople(
    val age: Int? = null,
    val deathDateMs: Long? = null,
    val birthPlace: String? = null,
    val ageAtRelease: Int? = null,
)

@Immutable
@Serializable
data class TagLeaving(
    val leavesAtMs: Long,
    val providerKey: String,
)

/** One server tag-cache entry (all ten groups for one item). */
@Immutable
@Serializable
data class MediaTagEntry(
    val itemId: String,
    val type: String,
    val tmdbId: String? = null,
    val seriesTmdbId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val seriesId: String? = null,
    val libraryId: String? = null,
    val genres: List<String> = emptyList(),
    val communityRating: Double? = null,
    val criticRating: Double? = null,
    val officialRating: String? = null,
    val namedRatings: List<TagNamedRating> = emptyList(),
    val awards: List<String> = emptyList(),
    val logos: List<TagLogo> = emptyList(),
    val audioLanguages: List<String> = emptyList(),
    val partialAudioLanguages: List<String> = emptyList(),
    val subtitleLanguages: List<String> = emptyList(),
    val sdhSubtitleLanguages: List<String> = emptyList(),
    val stream: TagStreamFacts? = null,
    val status: String? = null,
    val dateCreatedMs: Long? = null,
    val premiereDateMs: Long? = null,
    val latestEpisodeAddedMs: Long? = null,
    val latestEpisodeAiredMs: Long? = null,
    val nextEpisodePremiereMs: Long? = null,
    val seasonPremiereSeason: Int? = null,
    val seasonPremiereAiredMs: Long? = null,
    val episodeIsLast: Boolean? = null,
    val customTags: List<String> = emptyList(),
    val people: TagPeople? = null,
    val leaving: TagLeaving? = null,
    val lookJson: String? = null,
    val revision: Long = 0,
)

/** One incremental tag-cache page as served by the plugin (`GET jellyplay/tag-cache/{userId}`). */
@Immutable
@Serializable
data class TagCacheDelta(
    val entries: List<MediaTagEntry> = emptyList(),
    val filterRevision: String = "",
    val stripDigest: String = "",
    val knownStripMatches: Boolean = false,
    val full: Boolean = false,
    val headRevision: Long = 0,
    val facets: Map<String, Map<String, Int>>? = null,
)

/** One admin look override as served by the plugin (scope "item" | "series"). */
@Immutable
@Serializable
data class TagLookOverride(
    val itemId: String,
    val scope: String,
    val lookJson: String,
    val updatedAt: Long,
    val updatedBy: String,
)

/**
 * Persisted Poster & Media Tags configuration (the `media_tag_config`
 * derived-JSON spec). Defaults keep the quality/rating/status core visible;
 * the Transcode tier-7 probe is opt-in (default OFF) because it costs a
 * PlaybackInfo round-trip per viewport item.
 */
@Immutable
@Serializable
data class MediaTagConfig(
    val enabled: Boolean = true,
    val layout: MediaTagLayout = MediaTagLayout.CORNERS,
    /** Shape override for episode landscape thumbs (null = [layout]). */
    val episodeLayout: MediaTagLayout? = null,
    /** Shape override for list rows (null = [layout]). */
    val listLayout: MediaTagLayout? = null,
    val density: MediaTagDensity = MediaTagDensity.FULL,
    val scalePercent: Int = 100,
    val spacing: MediaTagSpacing = MediaTagSpacing.DEFAULT,
    val anchor: MediaTagAnchor = MediaTagAnchor.TOP_START,
    val edgeSpacing: MediaTagSpacing = MediaTagSpacing.DEFAULT,
    val showQuality: Boolean = true,
    /** Genre badges on posters are opt-in (default off); the KIDS preset opts in explicitly. */
    val showGenres: Boolean = false,
    val showLanguages: Boolean = true,
    /** Age-rating (PG/R/…) badges on posters are opt-in (default off); the KIDS preset opts in explicitly. */
    val showAgeRating: Boolean = false,
    val showNamedRatings: Boolean = true,
    val showAwards: Boolean = true,
    val showStatus: Boolean = true,
    val showLogos: Boolean = true,
    val showCustomTags: Boolean = true,
    val showPeopleTags: Boolean = true,
    val showOnMovies: Boolean = true,
    val showOnSeries: Boolean = true,
    val showOnSeasons: Boolean = true,
    val showOnEpisodes: Boolean = true,
    val showOnContinueWatching: Boolean = true,
    val showOnNextUp: Boolean = true,
    val minResolution: MediaTagMinResolution = MediaTagMinResolution.OFF,
    val hideSdr: Boolean = false,
    val minimumScore: Float = 0f,
    val colorByScore: Boolean = false,
    val showUserRatingDash: Boolean = false,
    val soundMode: MediaTagDistinctMode = MediaTagDistinctMode.ALL_DISTINCT,
    val videoCodecMode: MediaTagDistinctMode = MediaTagDistinctMode.ALL_DISTINCT,
    val hdrMode: MediaTagDistinctMode = MediaTagDistinctMode.ALL_DISTINCT,
    val aggregation: MediaTagAggregation = MediaTagAggregation.BEST,
    val languagePriority: List<String> = emptyList(),
    val strictLanguageFilter: Boolean = false,
    val hiddenValues: List<String> = emptyList(),
    val textOverrides: Map<String, String> = emptyMap(),
    val conditionalRules: List<MediaTagConditionalRule> = emptyList(),
    val itemLocks: Map<String, String> = emptyMap(),
    val seriesLocks: Map<String, String> = emptyMap(),
    val artworkColorEnabled: Boolean = false,
    val artworkColorCache: Map<String, String> = emptyMap(),
    val mdblistScaleMode: MdbListScaleMode = MdbListScaleMode.NATIVE,
    val mdblistSourceScales: Map<String, String> = emptyMap(),
    val mdblistShowPercent: Boolean = false,
    val mdblistScaleOnPosters: Boolean = true,
    val transcodeProbeEnabled: Boolean = false,
    /** Leaving Soon home row: hide already-watched entries. */
    val leavingSoonHideWatched: Boolean = false,
    val maxNamedRatings: Int = 3,
    val maxGenreTags: Int = 3,
    val maxLogos: Int = 2,
    val maxCustomTags: Int = 2,
) {
    /** The built-in presets (each is just a config state — applying one replaces the layout/group knobs). */
    fun withPreset(preset: MediaTagPreset): MediaTagConfig = when (preset) {
        MediaTagPreset.CINEPHILE -> copy(
            layout = MediaTagLayout.CORNERS, density = MediaTagDensity.FULL, scalePercent = 100,
            showQuality = true, showNamedRatings = true, showAwards = true, showStatus = true,
            soundMode = MediaTagDistinctMode.HIGHEST_ONLY, videoCodecMode = MediaTagDistinctMode.HIGHEST_ONLY,
            hdrMode = MediaTagDistinctMode.HIGHEST_ONLY, minimumScore = 0f,
        )
        MediaTagPreset.MINIMAL -> copy(
            layout = MediaTagLayout.MINIMAL, density = MediaTagDensity.COMPACT, scalePercent = 90,
            showQuality = true, showGenres = false, showLanguages = false, showLogos = false,
            showCustomTags = false, showPeopleTags = false, showNamedRatings = true,
        )
        MediaTagPreset.KIDS -> copy(
            layout = MediaTagLayout.BANDS, density = MediaTagDensity.FULL, scalePercent = 115,
            showAgeRating = true, showGenres = true, showLanguages = true, showQuality = true,
            showNamedRatings = false, showAwards = false, showLogos = false, showCustomTags = false,
        )
        MediaTagPreset.ARTWORK_COLOR -> copy(
            layout = MediaTagLayout.BANDS, density = MediaTagDensity.FULL,
            artworkColorEnabled = true, showQuality = true, showNamedRatings = true, showStatus = true,
        )
    }
}

@Immutable
@Serializable
enum class MediaTagPreset { CINEPHILE, MINIMAL, KIDS, ARTWORK_COLOR }

// ── Chip derivation (pure) ────────────────────────────────────────────────

@Immutable
enum class MediaTagGroup { LEAVING, QUALITY, NAMED_RATING, AWARD, AGE_RATING, GENRE, LANGUAGE, LOGO, CUSTOM, PEOPLE, STATUS, TRANSCODE }

@Immutable
enum class MediaTagTone { NEUTRAL, PRIMARY, LEAVING, GOOD, WARN, BAD, SCORE_GOOD, SCORE_MID, SCORE_BAD }

@Immutable
data class MediaTagChip(
    val group: MediaTagGroup,
    val label: String,
    val tone: MediaTagTone = MediaTagTone.NEUTRAL,
    /** Normalized 0..10 score for named-rating chips (drives color-by-score). */
    val score10: Double? = null,
)

/** Store lookup key: server ids are "N"-format GUIDs; normalize case/dashes away. */
fun mediaTagKey(id: String): String = id.lowercase().replace("-", "")

/** Resolution rank shared with the server folds (unknown = -1). */
fun mediaTagResolutionRank(resolution: String?): Int = when (resolution) {
    "8K" -> 8
    "4K" -> 7
    "1440p" -> 6
    "1080p", "1080i" -> 5
    "720p" -> 4
    "576p", "576i" -> 3
    "480p", "480i" -> 2
    "LOW-RES" -> 1
    else -> -1
}

/**
 * Resolves the effective config for one item: server look override (already
 * folded into [MediaTagEntry.lookJson] by the store) → user item lock →
 * series lock → first matching conditional rule → the user's config.
 */
fun MediaTagConfig.effectiveFor(entry: MediaTagEntry?, item: MediaItem?): MediaTagConfig {
    var resolved = this
    val itemKey = entry?.let { mediaTagKey(it.itemId) } ?: item?.let { mediaTagKey(it.id) }
    val seriesKey = entry?.seriesId?.let { mediaTagKey(it) } ?: item?.seriesId?.let { mediaTagKey(it) }
    fun layoutOf(raw: String?): MediaTagLayout? =
        raw?.let { runCatchingKotlinxEnum<MediaTagLayout>(it) }
    // Conditional rules first; item/series locks and the server look win over them.
    if (entry != null || item != null) {
        val rule = conditionalRules.firstOrNull { rule ->
            (rule.libraryId == null || entry?.libraryId.equalsIgnoreCase(rule.libraryId)) &&
                (rule.mediaType == null || (entry?.type ?: item?.mediaType?.name).equalsIgnoreCase(rule.mediaType)) &&
                (rule.genre == null || ((entry?.genres ?: item?.genres.orEmpty()).any { it.equals(rule.genre, ignoreCase = true) })) &&
                (rule.officialRating == null || (entry?.officialRating ?: item?.officialRating).equalsIgnoreCase(rule.officialRating))
        }
        if (rule?.layout != null || rule?.density != null) {
            resolved = resolved.copy(
                layout = rule.layout ?: resolved.layout,
                density = rule.density ?: resolved.density,
            )
        }
    }
    val locked: MediaTagLayout? = itemKey?.let {
        layoutOf(itemLocks[it] ?: itemLocks.entries.firstOrNull { e -> mediaTagKey(e.key) == it }?.value)
    }
        ?: seriesKey?.let { layoutOf(seriesLocks[it]) }
        ?: entry?.lookJson?.let { layoutOf(extractLookLayout(it)) }
    if (locked != null) {
        resolved = resolved.copy(layout = locked)
    }
    return resolved
}

private inline fun <reified T : Enum<T>> runCatchingKotlinxEnum(name: String): T? =
    enumValues<T>().firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

/** Reads a layout name out of a stored look payload (`{"layout":"BANDS",…}` — the client's own format). */
fun extractLookLayout(lookJson: String): String? {
    val match = Regex(""""layout"\s*:\s*"([^"]+)"""").find(lookJson)
    return match?.groupValues?.get(1)
}

private fun String?.equalsIgnoreCase(other: String?): Boolean =
    this != null && other != null && this.equals(other, ignoreCase = true)

/**
 * The full ordered chip list for one card (priority order: leaving →
 * quality → named ratings → awards → age rating → genres → languages →
 * logos → custom → people → status → transcode). Pure and Compose-free so
 * the whole matrix is unit-testable and cards stay effect-free.
 */
fun mediaTagChips(
    entry: MediaTagEntry?,
    item: MediaItem?,
    config: MediaTagConfig,
    surface: MediaCardSurface = MediaCardSurface.GRID,
    nowMs: Long = 0L,
    transcodeWonPlay: Boolean? = null,
    /**
     * Drops the named-rating chip that merely restates the community rating
     * when the host card already renders it as chrome (the ★ [RatingBadge]
     * on poster/wide cards) — one score, one pill (V-01). Hosts without that
     * chrome (episode thumbs) keep the chip.
     */
    dedupeCommunityRating: Boolean = false,
): List<MediaTagChip> {
    if (!config.enabled) return emptyList()
    val typeName = entry?.type ?: item?.mediaType?.name ?: return emptyList()
    val surfaceOk = when (surface) {
        MediaCardSurface.CONTINUE_WATCHING -> config.showOnContinueWatching
        MediaCardSurface.NEXT_UP -> config.showOnNextUp
        else -> when (typeName.lowercase()) {
            "movie" -> config.showOnMovies
            "series" -> config.showOnSeries
            "season" -> config.showOnSeasons
            "episode" -> config.showOnEpisodes
            else -> true
        }
    }
    if (!surfaceOk) return emptyList()

    val effective = config.effectiveFor(entry, item)
    val hidden = effective.hiddenValues.map { it.lowercase() }.toSet()
    val chips = mutableListOf<MediaTagChip>()

    fun add(chip: MediaTagChip) {
        if (chip.label.lowercase() in hidden) return
        chips += chip.copy(label = effective.textOverrides[chip.label] ?: chip.label)
    }

    // Tier 1: leaving soon beats everything.
    if (entry?.leaving != null) {
        add(MediaTagChip(MediaTagGroup.LEAVING, leavingLabel(entry.leaving.leavesAtMs, nowMs), MediaTagTone.LEAVING))
    }

    // Quality group.
    if (effective.showQuality) {
        val stream = entry?.stream
        if (stream != null) {
            if (stream.resolution != null &&
                mediaTagResolutionRank(stream.resolution) >= effective.minResolution.rank
            ) {
                add(MediaTagChip(MediaTagGroup.QUALITY, stream.resolution + if (stream.mixedQuality) " ±" else ""))
            }
            stream.source?.let { add(MediaTagChip(MediaTagGroup.QUALITY, it)) }
            stream.edition?.let { add(MediaTagChip(MediaTagGroup.QUALITY, it)) }
            if (stream.versions > 1) {
                add(MediaTagChip(MediaTagGroup.QUALITY, "versions:${stream.versions}"))
            }
            val hdr = stream.hdrFormats.filter { !(effective.hideSdr && it == "SDR") }
            (if (effective.hdrMode == MediaTagDistinctMode.HIGHEST_ONLY) hdr.take(1) else hdr.take(3))
                .forEach { add(MediaTagChip(MediaTagGroup.QUALITY, it)) }
            (if (effective.videoCodecMode == MediaTagDistinctMode.HIGHEST_ONLY) stream.videoCodecs.take(1) else stream.videoCodecs.take(2))
                .forEach { add(MediaTagChip(MediaTagGroup.QUALITY, it)) }
            (if (effective.soundMode == MediaTagDistinctMode.HIGHEST_ONLY) stream.audioCodecs.take(1) else stream.audioCodecs.take(2))
                .forEach { add(MediaTagChip(MediaTagGroup.QUALITY, it)) }
            if (stream.is3D) add(MediaTagChip(MediaTagGroup.QUALITY, "3D"))
        } else if (item != null) {
            // Local fallback: the card's own quality-badge projection.
            item.qualityBadges?.forEach { badge ->
                val label = when (badge) {
                    ItemQualityBadge.FOUR_K -> "4K"
                    ItemQualityBadge.HD -> "HD"
                    ItemQualityBadge.SD -> "SD"
                    ItemQualityBadge.DOLBY_VISION -> "DV"
                    ItemQualityBadge.HDR -> "HDR"
                    ItemQualityBadge.ATMOS -> "Atmos"
                }
                add(MediaTagChip(MediaTagGroup.QUALITY, label))
            }
        }
    }

    // Named ratings (scaled per config; minimum-score gate on the /10 normalization).
    if (effective.showNamedRatings && entry != null) {
        val communityRating = entry.communityRating ?: item?.communityRating?.toDouble()
        val ratings = entry.namedRatings
            .filter { rating ->
                val normalized = if (rating.scaleMax > 0) rating.value / rating.scaleMax * 10.0 else 0.0
                if (normalized < effective.minimumScore) {
                    false
                } else if (
                    dedupeCommunityRating &&
                    communityRating != null &&
                    rating.source.equals("community", ignoreCase = true) &&
                    kotlin.math.abs(normalized - communityRating) < 0.05
                ) {
                    // The host card's ★ chrome already shows this exact score;
                    // a second plain-number pill is a duplicate (V-01).
                    false
                } else {
                    true
                }
            }
            .take(effective.maxNamedRatings.coerceAtLeast(0))
        ratings.forEach { rating ->
            val label = formatNamedRating(rating, effective)
            val normalized = if (rating.scaleMax > 0) rating.value / rating.scaleMax * 10.0 else null
            val tone = when {
                !effective.colorByScore -> MediaTagTone.NEUTRAL
                normalized == null -> MediaTagTone.NEUTRAL
                normalized >= 7.5 -> MediaTagTone.SCORE_GOOD
                normalized >= 5.0 -> MediaTagTone.SCORE_MID
                else -> MediaTagTone.SCORE_BAD
            }
            add(MediaTagChip(MediaTagGroup.NAMED_RATING, label, tone, normalized))
        }
        val hasUser = entry.namedRatings.any { it.source.equals("user", ignoreCase = true) }
        if (!hasUser && effective.showUserRatingDash) {
            add(MediaTagChip(MediaTagGroup.NAMED_RATING, "—"))
        }
    }

    if (effective.showAwards && entry != null) {
        entry.awards.firstOrNull()?.let { add(MediaTagChip(MediaTagGroup.AWARD, it, MediaTagTone.GOOD)) }
    }

    val officialRating = entry?.officialRating ?: item?.officialRating
    if (effective.showAgeRating && !officialRating.isNullOrBlank()) {
        add(MediaTagChip(MediaTagGroup.AGE_RATING, officialRating))
    }

    if (effective.showGenres) {
        (entry?.genres ?: item?.genres.orEmpty())
            .take(effective.maxGenreTags.coerceAtLeast(0))
            .forEach { add(MediaTagChip(MediaTagGroup.GENRE, it)) }
    }

    if (effective.showLanguages) {
        if (entry != null) {
            val ordered = orderLanguages(entry.audioLanguages, effective)
            val visible = if (effective.strictLanguageFilter && effective.languagePriority.isNotEmpty()) {
                ordered.filter { it.lowercase() in effective.languagePriority.map { p -> p.lowercase() }.toSet() }
                    .ifEmpty { ordered.take(1) }
            } else {
                ordered
            }
            visible.take(4).forEach { lang ->
                val partial = lang.lowercase() in entry.partialAudioLanguages.map { it.lowercase() }.toSet()
                add(
                    MediaTagChip(
                        MediaTagGroup.LANGUAGE,
                        languageFlagLabel(lang) + if (partial) " ±" else "",
                        if (partial) MediaTagTone.WARN else MediaTagTone.NEUTRAL,
                    ),
                )
            }
            if (visible.size == 2) add(MediaTagChip(MediaTagGroup.LANGUAGE, "Dual"))
            if (visible.size > 2) add(MediaTagChip(MediaTagGroup.LANGUAGE, "Multi"))
            if (entry.sdhSubtitleLanguages.isNotEmpty()) {
                add(MediaTagChip(MediaTagGroup.LANGUAGE, "SDH"))
            } else if (entry.subtitleLanguages.isNotEmpty()) {
                add(MediaTagChip(MediaTagGroup.LANGUAGE, "CC"))
            }
        } else if (item?.episodeStreamInfo != null) {
            val info = item.episodeStreamInfo!!
            if (info.hasSubtitles) add(MediaTagChip(MediaTagGroup.LANGUAGE, "CC"))
            if (info.audioLanguageCount > 1) add(MediaTagChip(MediaTagGroup.LANGUAGE, "Multi"))
        }
    }

    if (effective.showLogos && entry != null) {
        entry.logos.take(effective.maxLogos.coerceAtLeast(0))
            .forEach { add(MediaTagChip(MediaTagGroup.LOGO, it.label)) }
    }

    if (effective.showCustomTags) {
        val custom = entry?.customTags ?: item?.tags.orEmpty()
        custom.take(effective.maxCustomTags.coerceAtLeast(0))
            .forEach { add(MediaTagChip(MediaTagGroup.CUSTOM, it, MediaTagTone.PRIMARY)) }
    }

    if (effective.showPeopleTags && entry?.people != null) {
        val people = entry.people
        val age = people.age
        if (age != null) {
            if (people.deathDateMs != null) {
                add(MediaTagChip(MediaTagGroup.PEOPLE, "✝ $age", MediaTagTone.BAD))
            } else {
                add(MediaTagChip(MediaTagGroup.PEOPLE, age.toString(), MediaTagTone.GOOD))
            }
        }
        people.ageAtRelease?.let { add(MediaTagChip(MediaTagGroup.PEOPLE, "@$it", MediaTagTone.PRIMARY)) }
        people.birthPlace?.let { add(MediaTagChip(MediaTagGroup.PEOPLE, it)) }
    }

    if (effective.showStatus) {
        val status = entry?.status ?: item?.let { localStatusLabel(it, nowMs) }
        status?.let { add(MediaTagChip(MediaTagGroup.STATUS, it)) }
    }

    // Tier 7: opt-in transcode probe verdict (list-host idle viewport).
    if (effective.transcodeProbeEnabled && transcodeWonPlay == false) {
        add(MediaTagChip(MediaTagGroup.TRANSCODE, "Won't direct play", MediaTagTone.WARN))
    }

    return chips
}

/** "Leaves in Xd" / tomorrow / today from the leaving stamp. */
fun leavingLabel(leavesAtMs: Long, nowMs: Long): String {
    val days = ((leavesAtMs - nowMs) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "Leaving today"
        days == 1 -> "Leaving tomorrow"
        else -> "Leaves in ${days}d"
    }
}

/**
 * MDBList/plain named-rating display: honors the per-source scale override
 * then the global mode (Roger Ebert renders as `x/4` natively), with the
 * optional `%` suffix on the 0–100 scale.
 */
fun formatNamedRating(rating: TagNamedRating, config: MediaTagConfig): String {
    val sourceOverride = config.mdblistSourceScales.entries
        .firstOrNull { it.key.equals(rating.source, ignoreCase = true) }
        ?.let { runCatchingKotlinxEnum<MdbListScaleMode>(it.value) }
    val mode = sourceOverride ?: config.mdblistScaleMode
    val scale = rating.scaleMax.coerceAtLeast(1).toDouble()
    fun scaled(targetMax: Double): Double = rating.value / scale * targetMax
    val body = when (mode) {
        MdbListScaleMode.NATIVE -> when (rating.scaleMax) {
            100 -> "${trimScore(rating.value)}${if (config.mdblistShowPercent) "%" else ""}"
            4 -> trimScore(rating.value) + "/4"
            else -> trimScore(rating.value)
        }
        MdbListScaleMode.SCALE_100 -> "${trimScore(scaled(100.0))}${if (config.mdblistShowPercent) "%" else ""}"
        MdbListScaleMode.SCALE_10 -> trimScore(scaled(10.0))
        MdbListScaleMode.SCALE_5 -> trimScore(scaled(5.0))
    }
    return body
}

/** Native MDBList scale per source (Roger Ebert /4, RT & Metacritic /100, the rest /10) — mirrors the plugin fold. */
fun mdbListScaleMax(source: String?): Int = when (source?.lowercase()) {
    "rogerebert", "ebert" -> 4
    "rottentomatoes", "rtcritics", "rtaudience", "metacritic" -> 100
    else -> 10
}

private fun trimScore(value: Double): String {
    val rounded = kotlin.math.round(value * 10) / 10.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

/** Priority-ordered languages: listed codes first (in list order), then the rest alphabetically. */
fun orderLanguages(languages: List<String>, config: MediaTagConfig): List<String> {
    if (config.languagePriority.isEmpty()) return languages
    val priorityIndex = config.languagePriority.map { it.lowercase() }.withIndex().associate { it.value to it.index }
    return languages.sortedWith(
        compareBy(
            { priorityIndex[it.lowercase()] ?: Int.MAX_VALUE },
            { it.lowercase() },
        ),
    )
}

/** Flag emoji + upper ISO code ("🇬🇧 EN"); non-regional codes render the code only. */
fun languageFlagLabel(language: String): String {
    val primary = language.substringBefore('-').lowercase()
    val region = language.substringAfter('-', "").lowercase()
    val flag = flagEmoji(region.ifBlank { primary.ifBlank { language.lowercase() } })
    val code = primary.uppercase()
    return if (flag.isNotEmpty()) "$flag $code" else code
}

private fun flagEmoji(regionOrLang: String): String {
    val two = regionOrLang.take(2)
    // Language→default-region for the common dubs (en→GB reads better than EN-US for flags).
    val region = when (two) {
        "en" -> "gb"
        "fr" -> "fr"
        "de" -> "de"
        "es" -> "es"
        "it" -> "it"
        "pt" -> "pt"
        "ja" -> "jp"
        "ko" -> "kr"
        "zh" -> "cn"
        "ru" -> "ru"
        "ar" -> "sa"
        "hi" -> "in"
        else -> two
    }
    if (region.length != 2 || !region.all { it in 'a'..'z' }) return ""
    fun regionalIndicator(letter: Char): String {
        val codePoint = 0x1F1E6 + (letter.code - 'a'.code)
        val high = (((codePoint - 0x10000) ushr 10) + 0xD800).toChar()
        val low = (((codePoint - 0x10000) and 0x3FF) + 0xDC00).toChar()
        return String(charArrayOf(high, low))
    }
    return regionalIndicator(region[0]) + regionalIndicator(region[1])
}

/** Local status fallback from card fields (server entries carry the authoritative label). */
fun localStatusLabel(item: MediaItem, nowMs: Long): String? {
    val nowDays = nowMs / 86_400_000L
    if (item.dateCreatedEpochMs != null) {
        val ageDays = nowDays - item.dateCreatedEpochMs / 86_400_000L
        if (ageDays in 0..7) return "Just Added"
    }
    val premiereYear = item.year
    val currentYear = yearOfEpochMs(nowMs)
    if (premiereYear != null && premiereYear == currentYear && item.mediaType == MediaType.MOVIE) {
        return "New Movie"
    }
    if (premiereYear != null && premiereYear == currentYear && item.mediaType == MediaType.SERIES) {
        return "New Series"
    }
    return null
}

/** UTC year from epoch millis (civil-from-days; no java.time in commonMain). */
fun yearOfEpochMs(epochMs: Long): Int {
    val days = kotlin.math.floor(epochMs / 86_400_000.0).toLong()
    // Howard Hinnant's civil_from_days, rebased to the Unix epoch.
    val z = days + 719_468
    val era = if (z >= 0) z / 146_097 else (z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    var year = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val month = if (mp < 10) mp + 3 else mp - 9
    if (month <= 2) year += 1
    return year.toInt()
}

/**
 * The subset of a tag entry derivable from a card's [MediaItem] alone —
 * used when the plugin is absent (or the entry has not synced yet) so the
 * overlays degrade gracefully instead of vanishing.
 */
fun localMediaTagEntry(item: MediaItem): MediaTagEntry {
    val badges = item.qualityBadges.orEmpty()
    val stream = TagStreamFacts(
        resolution = when {
            ItemQualityBadge.FOUR_K in badges -> "4K"
            ItemQualityBadge.HD in badges -> "HD"
            ItemQualityBadge.SD in badges -> "SD"
            else -> null
        },
        hdrFormats = buildList {
            if (ItemQualityBadge.DOLBY_VISION in badges) add("DV")
            if (ItemQualityBadge.HDR in badges) add("HDR")
        },
        audioCodecs = if (ItemQualityBadge.ATMOS in badges) listOf("ATMOS") else emptyList(),
        runtimeTicks = item.runTimeTicks,
    )
    return MediaTagEntry(
        itemId = item.id,
        type = item.mediaType.name.lowercase().replaceFirstChar { it.titlecase() },
        seriesId = item.seriesId,
        genres = item.genres,
        communityRating = item.communityRating?.toDouble(),
        officialRating = item.officialRating,
        namedRatings = item.communityRating?.let {
            listOf(TagNamedRating("community", it.toDouble(), 10))
        }.orEmpty(),
        logos = item.studios.take(2).map { TagLogo(it, "studio") },
        stream = stream,
        dateCreatedMs = item.dateCreatedEpochMs,
        customTags = item.tags,
    )
}
