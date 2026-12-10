package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.JellyPlayEpisodeMarker
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore
import com.raulshma.jellyplay.core.model.JellyPlayPluginOmdbAwards
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.model.MaintenanceState
import com.raulshma.jellyplay.core.model.ActivityKind
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HouseholdReviews
import com.raulshma.jellyplay.core.model.UserReview
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.VideoBookmarkMatchKind
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.SpoilerGuardEntry
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerOverrideState
import com.raulshma.jellyplay.core.model.SpoilerOverrides
import com.raulshma.jellyplay.core.model.SpoilerPendingEntry
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.model.ContentWarning
import com.raulshma.jellyplay.core.model.DtddCatalogTopic
import com.raulshma.jellyplay.core.model.AniListReview
import com.raulshma.jellyplay.core.model.LiveSession
import com.raulshma.jellyplay.core.model.AniListReviews
import com.raulshma.jellyplay.core.model.Branding
import com.raulshma.jellyplay.core.model.UsageCounter
import com.raulshma.jellyplay.core.model.UsagePreview
import com.raulshma.jellyplay.core.model.AdminWhatsNewEntry
import com.raulshma.jellyplay.core.model.LeavingSoonEntry
import com.raulshma.jellyplay.core.model.LeavingSoonSnapshot
import com.raulshma.jellyplay.core.model.AwardRibbons
import com.raulshma.jellyplay.core.model.DtddWarnings
import com.raulshma.jellyplay.core.model.WikidataAward
import com.raulshma.jellyplay.core.model.WikidataAwards
import com.raulshma.jellyplay.core.model.CatchUpTopTitle
import com.raulshma.jellyplay.core.model.CatchUpUserSummary
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.TagCacheDelta
import com.raulshma.jellyplay.core.model.TagLeaving
import com.raulshma.jellyplay.core.model.TagLogo
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.model.TagNamedRating
import com.raulshma.jellyplay.core.model.TagPeople
import com.raulshma.jellyplay.core.model.TagStreamFacts
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind

/**
 * Wire → model mappers for the JellyPlay plugin's detail-screen faces (the
 * [JellyfinDtoMappers] convention, plugin half): the ratings role's mdblist
 * chips and per-episode TMDB scores plus the markers role's anime markers.
 * The detail-facing roles return these core:model projections directly — the
 * wire DTOs stop at the impl boundary.
 *
 * Field-for-field verbatim by design: the plugin contract is versioned
 * (docs/CONTRACT.md) and these shapes carry no client-side reshaping beyond
 * the type move — any future normalization belongs in the plugin, not here.
 */

/** [JellyPlayRatingEntry] → the detail ratings row's chip model. */
fun JellyPlayRatingEntry.toModel(): JellyPlayPluginRating =
    JellyPlayPluginRating(
        source = source,
        score = score,
        votes = votes,
        url = url,
    )

/** [JellyPlayRatingsResult] → the ratings role's chip models (verbatim per entry). */
fun JellyPlayRatingsResult.toModel(): List<JellyPlayPluginRating> =
    ratings.map { it.toModel() }

/** [JellyPlayEpisodeRatings] → the seasons section's per-episode score model. */
fun JellyPlayEpisodeRatings.toModel(): JellyPlayEpisodeScore =
    JellyPlayEpisodeScore(
        tmdbScore = tmdbScore,
        tmdbVotes = tmdbVotes,
    )

/** [JellyPlayOmdbAwards] → the detail ratings block's awards badge model (verbatim). */
fun JellyPlayOmdbAwards.toModel(): JellyPlayPluginOmdbAwards =
    JellyPlayPluginOmdbAwards(
        awards = awards,
        boxOffice = boxOffice,
        imdbRating = imdbRating,
    )

/** [JellyPlayAnimeMarker] → the seasons section's badge-fold marker model. */
fun JellyPlayAnimeMarker.toModel(): JellyPlayEpisodeMarker =
    JellyPlayEpisodeMarker(
        type = type,
        episodeNumber = episodeNumber,
        note = note,
    )

/** [JellyPlaySeriesMarkers] → the markers role's badge models (verbatim per marker). */
fun JellyPlaySeriesMarkers.toModel(): List<JellyPlayEpisodeMarker> =
    markers.map { it.toModel() }

/** [JellyPlaySpoilerGuardEntry] → the guard model; null when the kind spelling is unknown to this client. */
fun JellyPlaySpoilerGuardEntry.toModel(): SpoilerGuardEntry? {
    val kind = SpoilerProtectionKind.fromWireKey(kind) ?: return null
    return SpoilerGuardEntry(
        itemId = itemId,
        kind = kind,
        tmdbId = tmdbId,
        tvdbId = tvdbId,
        enabled = enabled,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

/** [JellyPlaySpoilerPendingEntry] → the pending model (verbatim). */
fun JellyPlaySpoilerPendingEntry.toModel(): SpoilerPendingEntry =
    SpoilerPendingEntry(
        providerKey = providerKey,
        mediaType = mediaType,
        title = title,
        createdAt = createdAt,
    )

/** [JellyPlaySpoilerOverrideEntry] → the override model; null when the category spelling is unknown. */
fun JellyPlaySpoilerOverrideEntry.toModel(): SpoilerOverrideState? {
    val parsed = SpoilerOverrideCategory.fromWireKey(category) ?: return null
    return SpoilerOverrideState(
        category = parsed,
        reveal = reveal,
        updatedAt = updatedAt,
    )
}

/** [JellyPlaySpoilerOverridesResult] → the overrides face (unknown categories drop at the seam). */
fun JellyPlaySpoilerOverridesResult.toModel(): SpoilerOverrides =
    SpoilerOverrides(
        overrides = overrides.mapNotNull { it.toModel() },
        advancedMode = advancedMode,
    )

/** [JellyPlayHiddenEntry] → the hidden model; null when type/scope spellings are unknown to this client. */
fun JellyPlayHiddenEntry.toModel(): HiddenContentEntry? {
    val type = HiddenTargetType.fromWireKey(targetType) ?: return null
    val scope = HiddenScope.fromWireKey(scope) ?: return null
    return HiddenContentEntry(
        itemId = itemId,
        targetType = type,
        scope = scope,
        seriesId = seriesId,
        createdAt = createdAt,
    )
}

/** [JellyPlayVideoBookmarkEntry] → the bookmark model (verbatim; match kind folds unknown spellings to exact). */
fun JellyPlayVideoBookmarkEntry.toModel(): VideoBookmark =
    VideoBookmark(
        id = id,
        itemId = itemId,
        timestampTicks = timestampTicks,
        label = label,
        tmdbId = tmdbId,
        tvdbId = tvdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        matchKind = VideoBookmarkMatchKind.fromWireKey(matchKind),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

/** [JellyPlayUserReviewEntry] → the review model (verbatim). */
fun JellyPlayUserReviewEntry.toModel(): UserReview =
    UserReview(
        id = id,
        userId = userId,
        userName = userName,
        itemId = itemId,
        rating = rating,
        body = body,
        createdAt = createdAt,
        updatedAt = updatedAt,
        mine = mine,
    )

/** [JellyPlayReviewsResult] → the reviews face (verbatim per entry; average rides as served). */
fun JellyPlayReviewsResult.toModel(): HouseholdReviews =
    HouseholdReviews(
        reviews = reviews.map { it.toModel() },
        householdAverage = householdAverage,
    )

/** [JellyPlayMaintenanceEntry] → the maintenance model (enum spellings fold leniently). */
fun JellyPlayMaintenanceEntry.toModel(): MaintenanceState =
    MaintenanceState(
        active = active,
        mode = MaintenanceMode.fromWireKey(mode),
        message = message,
        endsAtMs = endsAt,
        dailyStartMinute = dailyStartMinute,
        dailyEndMinute = dailyEndMinute,
        lockMode = lockMode?.let { MaintenanceLockMode.fromWireKey(it) },
        lockedCount = lockedCount,
    )

/** [JellyPlayTagCacheEntry] → the tag-cache entry model (field-for-field; the plugin owns normalization). */
fun JellyPlayTagCacheEntry.toModel(): MediaTagEntry =
    MediaTagEntry(
        itemId = itemId,
        type = type,
        tmdbId = tmdbId,
        seriesTmdbId = seriesTmdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        seriesId = seriesId,
        libraryId = libraryId,
        genres = genres,
        communityRating = communityRating,
        criticRating = criticRating,
        officialRating = officialRating,
        namedRatings = namedRatings.map { rating ->
            TagNamedRating(rating.source, rating.value, rating.scaleMax, rating.votes)
        },
        awards = awards,
        logos = logos.map { TagLogo(it.label, it.kind) },
        audioLanguages = audioLanguages,
        partialAudioLanguages = partialAudioLanguages,
        subtitleLanguages = subtitleLanguages,
        sdhSubtitleLanguages = sdhSubtitleLanguages,
        stream = stream?.let { facts ->
            TagStreamFacts(
                resolution = facts.resolution,
                interlaced = facts.interlaced,
                source = facts.source,
                edition = facts.edition,
                versions = facts.versions,
                videoCodecs = facts.videoCodecs,
                hdrFormats = facts.hdrFormats,
                audioCodecs = facts.audioCodecs,
                runtimeTicks = facts.runtimeTicks,
                aspectRatio = facts.aspectRatio,
                frameRate = facts.frameRate,
                bitrateBps = facts.bitrateBps,
                is3D = facts.is3D,
                mixedQuality = facts.mixedQuality,
            )
        },
        status = status,
        dateCreatedMs = dateCreated,
        premiereDateMs = premiereDate,
        latestEpisodeAddedMs = latestEpisodeAdded,
        latestEpisodeAiredMs = latestEpisodeAired,
        nextEpisodePremiereMs = nextEpisodePremiere,
        seasonPremiereSeason = seasonPremiereSeason,
        seasonPremiereAiredMs = seasonPremiereAired,
        episodeIsLast = episodeIsLast,
        customTags = customTags,
        people = people?.let { TagPeople(it.age, it.deathDate, it.birthPlace, it.ageAtRelease) },
        leaving = leaving?.let { TagLeaving(it.leavesAt, it.providerKey) },
        lookJson = lookJson,
        revision = revision,
    )

/** [JellyPlayTagCacheDeltaResult] → the delta model. */
fun JellyPlayTagCacheDeltaResult.toModel(): TagCacheDelta =
    TagCacheDelta(
        entries = entries.map { it.toModel() },
        filterRevision = filterRevision,
        stripDigest = stripDigest,
        knownStripMatches = knownStripMatches,
        full = full,
        headRevision = headRevision,
        facets = facets,
    )

/** [JellyPlayTagLookOverrideEntry] → the override model. */
fun JellyPlayTagLookOverrideEntry.toModel(): TagLookOverride =
    TagLookOverride(itemId, scope, lookJson, updatedAt, updatedBy)

/** [JellyPlayCatchUpEntry] → the deck-action model; null when the action spelling is unknown. */
fun JellyPlayCatchUpEntry.toModel(): CatchUpEntry? {
    val parsed = CatchUpAction.fromWireKey(action) ?: return null
    return CatchUpEntry(id, userId, userName, itemId, itemName, parsed, ts)
}

/** [JellyPlayCatchUpSummaryEntry] → the summary model. */
fun JellyPlayCatchUpSummaryEntry.toModel(): CatchUpSummary =
    CatchUpSummary(
        users = users.map { CatchUpUserSummary(it.userId, it.userName, it.watched, it.dismissed, it.watchlisted) },
        topWatched = topWatched.map { CatchUpTopTitle(it.itemId, it.title, it.count) },
        topDismissed = topDismissed.map { CatchUpTopTitle(it.itemId, it.title, it.count) },
        topWatchlisted = topWatchlisted.map { CatchUpTopTitle(it.itemId, it.title, it.count) },
    )

/** [JellyPlayDtddWarningsEntry] → the warnings model. */
fun JellyPlayDtddWarningsEntry.toModel(): DtddWarnings =
    DtddWarnings(
        mediaType = mediaType,
        tmdbId = tmdbId,
        found = found,
        confirmed = confirmed,
        name = name,
        topics = topics.map { ContentWarning(it.id, it.name, it.yes, it.no) },
    )

/** [JellyPlayDtddCatalogTopicEntry] → the catalog topic model. */
fun JellyPlayDtddCatalogTopicEntry.toModel(): DtddCatalogTopic =
    DtddCatalogTopic(id, name, category, group)

/** [JellyPlayWikidataAwardsEntry] → the awards model. */
fun JellyPlayWikidataAwardsEntry.toModel(): WikidataAwards =
    WikidataAwards(
        cacheKey = cacheKey,
        found = found,
        awards = awards.map { WikidataAward(it.award, it.result, it.year, it.recipients, it.works) },
    )

/** [JellyPlayAwardRibbonsEntry] → the ribbons model. */
fun JellyPlayAwardRibbonsEntry.toModel(): AwardRibbons =
    AwardRibbons(certifiedFresh, letterboxdRank)

/** [JellyPlayAniListReviewsEntry] → the AniList reviews model. */
fun JellyPlayAniListReviewsEntry.toModel(): AniListReviews =
    AniListReviews(
        siteUrl = siteUrl,
        reviews = reviews.map { review ->
            AniListReview(
                author = review.author,
                authorUrl = review.authorUrl,
                summary = review.summary,
                body = review.body,
                score = review.score,
                rating = review.rating,
                ratingAmount = review.ratingAmount,
                createdAt = review.createdAt,
                url = review.url,
            )
        },
    )

/** [JellyPlayLeavingSoonResult] → the snapshot model (soonest-first re-sorted client-side). */
fun JellyPlayLeavingSoonResult.toModel(): LeavingSoonSnapshot =
    LeavingSoonSnapshot(
        entries = entries.map { entry ->
            LeavingSoonEntry(entry.itemKey, entry.jellyfinItemId, entry.title, entry.leavesAt, entry.providerKey, entry.sizeBytes)
        },
        totalReclaimableBytes = totalReclaimableBytes,
    )

/** [JellyPlayBrandingEntry] → the branding model. */
fun JellyPlayBrandingEntry.toModel(): Branding =
    Branding(enabled, logoUrl, splashUrl, bannerUrl, serverName)

/** [JellyPlayActiveSessionEntry] → the live-session model. */
fun JellyPlayActiveSessionEntry.toModel(): LiveSession =
    LiveSession(
        userId, userName, deviceName, clientName, itemId, itemName, mediaType,
        playMethod, transcodeReasons, progressPercent, isPaused, remoteEndPoint,
    )

/** [JellyPlayWhatsNewEntry] → the What's New model. */
fun JellyPlayWhatsNewEntry.toModel(): AdminWhatsNewEntry =
    AdminWhatsNewEntry(id, title, settingKey, routeKind, version)

/** [JellyPlayUsagePreviewEntry] → the usage preview model. */
fun JellyPlayUsagePreviewEntry.toModel(): UsagePreview =
    UsagePreview(
        events = events.map { UsageCounter(it.eventName, it.day, it.count) },
        generatedAt = generatedAt,
        payloadJson = payloadJson,
    )

/** [JellyPlayActivityEntry] → the sighting model; null when the kind spelling is unknown. */
fun JellyPlayActivityEntry.toModel(): ActivityEntry? {
    val parsed = ActivityKind.fromWireKey(kind) ?: return null
    return ActivityEntry(
        id = id,
        userId = userId,
        userName = userName,
        itemId = itemId,
        itemName = itemName,
        kind = parsed,
        detail = detail,
        ts = ts,
    )
}
