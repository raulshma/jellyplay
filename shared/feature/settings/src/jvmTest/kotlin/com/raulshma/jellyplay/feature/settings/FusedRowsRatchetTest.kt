package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.datastore.appearance.AppearancePreferenceSpecs
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.playback.PlaybackPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitlePreferenceSpecs
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerPreferenceSpecs
import com.raulshma.jellyplay.core.model.AudioPreferences
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.model.PlatformKind
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_commercial
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_intro
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_outro
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_preview
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_recap
import com.raulshma.jellyplay.core.ui.generated.resources.core_segment_unknown
import java.io.File
import org.jetbrains.compose.resources.StringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The fused-rows guard for the WHOLE settings module: every domain but the
 * experimental screen declares its rows as fused [SettingsRow] lists, so its
 * visible behavior must stay derivable from those declarations alone.
 *
 *  1. ZERO second-home declarations in production source: no `SettingsSearchBinding`
 *     table, no `SettingsRowRecord` list, no `*Ids` holder, no separate
 *     admissions map — outside the ONE documented exception (the experimental
 *     screen's spec-direct binding derivation and its holder). A resurrected
 *     table or holder is a second home by definition; compilation cannot catch
 *     it (the binding data class and the experimental holder are live), so
 *     this is a source scan.
 *  2. The ordered row lists ARE the spine: every screen group carries exactly
 *     its row list's ids in order, the vocabulary is exactly their union
 *     (duplicate-free), and every id resolves to exactly one catalog item.
 *  3. The groups' admissions derive from the rows' gates: ContentGated rows
 *     carry no admission entry (counted by no total, always admitted for
 *     emission), residual rows' entries fold from their own advanced flag,
 *     and no row carries a hand face a spec-backed row must not.
 *  4. The no-screen-title exception set stays exactly the documented one, the
 *     media-segment rows keep sharing the enum's core_segment resources, and
 *     the list-level platform tags (the Android-only engine branches, the
 *     desktop-only mpv rows) survive the projection.
 *  5. The entrance single-homing: every converted domain's
 *     [SettingsEntranceSectionRow] is the list entry (spliced once, at the
 *     pinned render position) and its (phone, tv) steps match the pinned
 *     entrance order — the emission faces read the one declaration.
 *
 * Behavior identity (search results, catalog order, totals, gates under
 * every flag permutation) is pinned where it is strongest: the absolute
 * number pins in `SettingsCatalogScreenContractTest` read the derived
 * admissions through [rowTotalFor], and `SpecDerivedSearchItemsTest` /
 * `SettingsSearchCatalogTest` pin the projections field-for-field.
 */
class FusedRowsRatchetTest {

    // ── 1. Zero second-home declarations in production source ──────────

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        fail("could not locate repo root (no settings.gradle.kts walking up from ${System.getProperty("user.dir")})")
    }

    /** Drops line and block comments so doc mentions don't count as declarations. */
    private fun stripComments(text: String): String = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""//[^\n]*"""), "")

    private fun productionSources(): List<Pair<String, String>> {
        val root = repoRoot()
        val dir = root.resolve("shared/feature/settings/src")
        return dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { path -> path.relativeTo(root).path.split('\\', '/').none { it.endsWith("Test") } }
            .map { it.relativeTo(root).path.replace('\\', '/') to stripComments(it.readText()) }
            .toList()
    }

    /**
     * The documented exceptions to the zero-second-home scan: the
     * experimental screen's spec-direct binding derivation (its per-row
     * search categories differ, so its five rows cannot fold into a
     * single-category fused row list) and its ids holder.
     */
    private val experimentalDerivationFile =
        "shared/feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ExperimentalSettingsSearchItems.kt"

    @Test
    fun `production source declares no retired binding record or ids-holder machinery`() {
        fun declaresBindingEntry(text: String): Boolean {
            // The SettingsSearchBinding class declaration survives (the
            // experimental screen's spec-direct derivation uses it) — a
            // BINDING TABLE ENTRY is a call site, not a `class` declaration.
            Regex("SettingsSearchBinding\\s*\\(").findAll(text).forEach { m ->
                val matchStart = m.range.first
                val lineStart = text.lastIndexOf('\n', matchStart) + 1
                val prefix = text.slice(lineStart until matchStart)
                if ("class" !in prefix) return true
            }
            return false
        }

        val offenders = productionSources().filter { (path, text) ->
            path != experimentalDerivationFile && (
                declaresBindingEntry(text) ||
                    text.contains("SettingsRowRecord(") ||
                    text.contains("SettingsRowRecords") ||
                    Regex("""\bobject\s+\w+Ids\b""").containsMatchIn(text) ||
                    text.contains("admissionsByAdvancedFlag")
                )
        }.map { it.first }
        assertEquals(emptyList(), offenders, "retired three-home machinery reappeared in production source")
    }

    @Test
    fun `the retired per-domain ids holders are gone from production sources`() {
        // A holder name reappearing in PRODUCTION code means a second
        // identity home came back. The experimental holder is the documented
        // exception (its binding derivation names its own ids).
        val retiredHolders = listOf(
            "AppearanceSettingsIds", "PlaybackSettingsIds", "HomeSettingsIds", "AudioSettingsIds",
            "StorageSettingsIds", "LanguageSettingsIds", "TrackSelectionIds", "NotificationSettingsIds",
            "SecuritySettingsIds", "SettingsScreenIds", "IntegrationsScreenIds", "BackupSettingsIds",
            "AboutScreenIds",
        )
        val offenders = productionSources().filter { (_, text) -> retiredHolders.any { it in text } }
            .map { it.first }
        assertEquals(emptyList(), offenders, "a retired ids holder name reappeared in production source")
    }

    // ── 2. The row lists are the spine ──────────────────────────────────

    /**
     * Every converted domain's screen groups, as (group id, the ordered row
     * list that derives it). One line per group — a domain adding a group
     * without registering it here fails the all-groups-derived scan below
     * (its id appears in [SettingsScreenGroups.all] but in no spine entry).
     */
    private val spine: List<Pair<String, List<SettingsRow>>> = listOf(
        // appearance (ADR-0017: the hub's entrance group + the four leaves;
        // the newsletter group renders on the hub — the declared hub
        // exception)
        "appearance.hub" to AppearanceHubRows,
        "appearance.theme" to AppearanceThemeRows,
        "appearance.navigation" to AppearanceNavigationRows,
        "appearance.libraryViews" to AppearanceLibraryViewsRows,
        "appearance.detail" to AppearanceDetailRows,
        "appearance.detailTuning" to AppearanceDetailTuningRows,
        "appearance.performance" to AppearancePerformanceRows,
        "appearance.eyeCare" to AppearanceEyeCareRows,
        "appearance.newsletter" to AppearanceNewsletterRows,
        "appearance.customization" to AppearanceCustomizationRows,
        // performance hub (the master level row + the four expert groups)
        "performance.level" to PerformanceLevelRows,
        "performance.motion" to PerformanceMotionRows,
        "performance.images" to PerformanceImageRows,
        "performance.ambient" to PerformanceAmbientRows,
        "performance.buffers" to PlaybackBufferRows,
        // home (ADR-0017: the hub's entrance group + the advanced Fine-tuning
        // exception + the three leaves; the former home.display id retired
        // with the split)
        "home.hub" to HomeHubRows,
        "home.tuning" to HomeTuningRows,
        "home.displayMain" to HomeDisplayMainRows,
        "home.nextUp" to HomeNextUpRows,
        "home.layout" to HomeLayoutRows,
        "home.curation" to HomeCurationRows,
        "home.cards" to HomeCardsRows,
        // playback/video (ADR-0017: the hub's entrance group + the former
        // playback.player group's three leaves)
        "playback.hub" to PlaybackHubRows,
        "playback.basics" to PlaybackBasicsRows,
        "playback.controls" to PlaybackControlsRows,
        "playback.playerChrome" to PlaybackPlayerChromeRows,
        "playback.advancedVideo" to PlaybackAdvancedVideoRows,
        "playback.engine" to PlaybackEngineRows,
        "playback.syncPlay" to PlaybackSyncPlayRows,
        "playback.casting" to PlaybackCastingRows,
        "playback.dvr" to PlaybackDvrRows,
        "playback.mediaSegments" to PlaybackMediaSegmentsRows,
        // audio
        "audio" to AudioPlayerRows,
        "audio.fineTuning" to AudioFineTuningRows,
        "audio.cache" to AudioCacheRows,
        // language
        "language.general" to LanguageGeneralRows,
        "language.subtitles" to LanguageSubtitlesRows,
        "language.trackSelection" to TrackSelectionRowsList,
        // notifications
        "notifications" to NotificationRowsList,
        // storage
        "storage.cache" to StorageCacheRows,
        "storage.network" to StorageNetworkRows,
        "storage.networkTuning" to StorageNetworkTuningRows,
        "storage.downloads" to StorageDownloadsRows,
        // security
        "security" to SecurityRowsList,
        "security.deepLinks" to SecurityDeepLinksRowsList,
        "security.privacy" to SecurityPrivacyRowsList,
        // system
        "system.core" to SystemCoreRows,
        "system.screensaver" to SystemScreensaverRows,
        "system.idleAmbient" to SystemIdleAmbientRows,
        "system.discordPresence" to SystemDiscordPresenceRows,
        "system.hooks" to SystemHooksRows,
        // jellyplay companion-plugin sync
        "jellyplay.sync" to JellyPlaySyncRows.all,
        // jellyplay companion-plugin per-feature switches
        "jellyplay.features" to JellyPlayFeatureRows.all,
        // account / activity-insights
        "account" to AccountRowsList,
        "activityInsights" to ActivityInsightsRowsList,
        // integrations / backup / about
        "integrations" to IntegrationsRowsList,
        "backup" to BackupRowsList,
        "about" to AboutRowsList,
    )

    /** Every fused row vocabulary — one entry per converted domain. */
    private val vocabularies: List<List<SettingsRow>> = listOf(
        AppearanceRows.all,
        PerformanceRows.all,
        HomeRows.all,
        PlaybackRows.all,
        AudioRows.all,
        StorageRows.all,
        LanguageRows.all,
        TrackSelectionRows.all,
        NotificationRows.all,
        SecurityRows.all,
        SystemRows.all,
        AccountRows.all,
        ActivityInsightsRows.all,
        IntegrationsRows.all,
        BackupRows.all,
        AboutRows.all,
        JellyPlaySyncRows.all,
        JellyPlayFeatureRows.all,
    )

    @Test
    fun `every screen group is derived and carries exactly its row list in order`() {
        // The registered spine entries must all be derived groups
        // (asRowGroup products): each group's ids are its row list's ids.
        spine.forEach { (groupId, rows) ->
            val group = SettingsScreenGroups.all.singleOrNull { it.id == groupId }
                ?: fail("group $groupId missing from SettingsScreenGroups.all")
            assertEquals(rows.map { it.id }, group.itemIds, "$groupId drifted from its row list")
        }
        // …every group in the aggregation is a spine entry (no hand-built
        // group reappears) — the experimental screen's spec-direct group is
        // the documented exception.
        val spineIds = spine.map { it.first }.toSet()
        val undecorated = SettingsScreenGroups.all.map { it.id } - spineIds
        assertEquals(listOf("experimental"), undecorated, "an unregistered (hand-built?) group appeared in the aggregation")
        // …and the vocabularies are exactly their groups' union, duplicate-free.
        val union = spine.flatMap { it.second }
        assertEquals(union.map { it.id }, union.map { it.id }.toSet().toList(), "a row id is declared twice")
        assertEquals(union.map { it.id }.toSet(), vocabularies.flatten().map { it.id }.toSet(), "a vocabulary drifted from the group row lists")
    }

    @Test
    fun `every fused id resolves to exactly one catalog item`() {
        val catalogIds = SettingsSearchCatalog.items.map { it.id }
        val missing = vocabularies.flatten().map { it.id }.filter { id -> catalogIds.count { it == id } != 1 }
        assertEquals(emptyList(), missing, "fused ids that resolve to no (or several) catalog items")
    }

    // ── 3. Admissions derive from the rows' gates ───────────────────────

    @Test
    fun `the groups' admissions derive from the rows' gates`() {
        spine.forEach { (groupId, rows) ->
            val group = SettingsScreenGroups.all.single { it.id == groupId }
            rows.forEach { row ->
                if (row.gate is RowAdmission.ContentGated) {
                    // ContentGated: no admission entry (counted by no total)
                    // and always admitted for emission.
                    assertNull(group.admissions[row.id], "$groupId/${row.id} is ContentGated — it must carry no admission entry")
                    assertTrue(
                        group.rowAdmitted(row.id, RowAdmissionFlags()),
                        "$groupId/${row.id} is ContentGated — it must admit for emission",
                    )
                } else {
                    val declared = group.admissionOf(row.id)
                    // Residual rows fold to their own advanced flag; spec-
                    // backed rows fold to the spec's — either way the entry
                    // exists and the emission gate evaluates the row's gate.
                    assertTrue(declared != null, "$groupId/${row.id} declares no gate and carries no admission entry")
                    val effective = row.gate
                        ?: if (row.isAdvanced) RowAdmission.Advanced else RowAdmission.Always
                    if (row.isResidualRow()) {
                        assertEquals(
                            effective.admitted(RowAdmissionFlags()),
                            declared?.admitted(RowAdmissionFlags()),
                            "$groupId/${row.id} emission gate drifted from the row's declaration",
                        )
                    }
                }
            }
        }
    }

    private fun SettingsRow.isResidualRow(): Boolean = keywords.isNotEmpty() || route != null

    // ── 4. The documented exception sets, preserved through the fusion ──

    @Test
    fun `titleRes is null exactly for the documented no-screen-title rows`() {
        // style_accent (the hand-built VariantAccentPicker, titled
        // per-variant by core_ui_variant_accent_title) and newsletter_sections
        // (the runtime-reorderable rows render NewsletterSectionType.labelRes
        // — enum-driven, like media segments).
        val noTitle = vocabularies.flatten().filter { it.titleRes == null }.map { it.id }
        assertEquals(setOf("style_accent", "newsletter_sections"), noTitle.toSet())
    }

    @Test
    fun `media segment rows share the enum's core_segment resources`() {
        // The screen side is enum-driven (MediaSegmentType) and stays there;
        // the fused rows mirror the SAME accessors SegmentNames.kt maps per
        // enum entry, so the resource still has exactly one declaration home
        // — the default-title fold (no explicit search title) is how they
        // share it.
        val segmentRows = PlaybackRows.all.filter { it.id.startsWith("media_segment_") }
        assertEquals(MediaSegmentType.entries.size, segmentRows.size)
        segmentRows.forEach { row ->
            val type = requireNotNull(
                MediaSegmentType.entries.firstOrNull { "media_segment_${it.name.lowercase()}" == row.id },
            ) { "${row.id} does not follow the media_segment_<enum> naming" }
            assertNull(row.searchTitleRes, "${row.id} must default its search title to the enum's title")
            assertEquals(segmentTitleRes(type), row.titleRes, "${row.id} must reuse the enum's title accessor")
        }
    }

    /** The SegmentNames.kt title mapping, mirrored for the non-composable assertion above. */
    private fun segmentTitleRes(type: MediaSegmentType): StringResource = when (type) {
        MediaSegmentType.INTRO -> CoreUiRes.string.core_segment_intro
        MediaSegmentType.OUTRO -> CoreUiRes.string.core_segment_outro
        MediaSegmentType.PREVIEW -> CoreUiRes.string.core_segment_preview
        MediaSegmentType.RECAP -> CoreUiRes.string.core_segment_recap
        MediaSegmentType.COMMERCIAL -> CoreUiRes.string.core_segment_commercial
        MediaSegmentType.UNKNOWN -> CoreUiRes.string.core_segment_unknown
    }

    @Test
    fun `androidOnly projections stay android-only and desktop rows stay desktop-only`() {
        // The Vlc/Exo engine branches and notifications: items tagged
        // ANDROID-only (the rows' platform tags); the desktop mpv
        // render/audio-device rows keep their per-row DESKTOP tag.
        listOf(VlcEngineSearchItems, ExoPlayerEngineSearchItems, NotificationSettingsSearchItems).forEach { items ->
            assertTrue(items.all { it.platforms == setOf(PlatformKind.ANDROID) })
        }
        assertTrue(
            MpvEngineSearchItems.filter { it.id in setOf(PlaybackRows.MpvAudioDevice.id, PlaybackRows.MpvAudioExclusive.id, PlaybackRows.MpvAudioMode.id) }
                .all { it.platforms == setOf(PlatformKind.DESKTOP) },
        )
    }

    // ── 5. The entrance single-homing ───────────────────────────────────

    /**
     * Every converted domain's entrance: the section spliced exactly once, at
     * the pinned render position (the same pairs `SettingsEntranceStepsTest`
     * pin for the whole list).
     */
    @Test
    fun `every converted domain's entrance section is the one declaration driving emission and step index`() {
        // ADR-0017's media-first order: ONE step axis (the separate phone/TV
        // step lists are converged onto the single declaration).
        listOf(
            PlaybackEntrance to 5,
            AudioEntrance to 6,
            LanguageEntrance to 7,
            AppearanceEntrance to 8,
            HomeEntrance to 9,
            PerformanceEntrance to 10,
            AmbientEntrance to 11,
            StorageEntrance to 12,
            DownloadsEntrance to 13,
            LocalLibraryEntrance to 14,
            NotificationEntrance to 15,
            SecurityEntrance to 16,
            BackupEntrance to 18,
            JellyPlayPluginEntrance to 20,
            IntegrationsEntrance to 21,
            AboutEntrance to 23,
        ).forEach { (entrance, expectedStep) ->
            val occurrences = SETTINGS_ENTRANCE_SECTIONS.count { it.key == entrance.key }
            assertEquals(1, occurrences, "${entrance.key} is missing from (or duplicated in) SETTINGS_ENTRANCE_SECTIONS")
            val index = SETTINGS_ENTRANCE_SECTIONS.indexOfFirst { it.key == entrance.key }
            assertEquals(expectedStep, index, "the ${entrance.key} entrance slot moved")
            val step = settingsEntranceStep(entrance.key) ?: fail("section '${entrance.key}' not derivable")
            assertEquals(expectedStep, step, "the ${entrance.key} entrance step drifted")
            // every face the root screen's emission needs is declared, not
            // hand-typed beside the call site.
            assertTrue(entrance.rowId.isNotEmpty(), "${entrance.key} declares no deep-link row id")
        }
    }

    @Test
    fun `every datastore spec entry is claimed by a fused row or the experimental holder`() {
        // Domain-agnostic totality: a spec entry the stores declare but no
        // row claims would silently vanish from search. The per-group
        // specEntriesFor filter cannot check this (each group receives the
        // DOMAIN-wide spec list and legitimately ignores sibling groups'
        // entries), so it is pinned here instead — union vs union.
        val claimed = (
            vocabularies.flatten().map { it.id } + listOf(
                ExperimentalSettingsIds.EXPERIMENTAL,
                ExperimentalSettingsIds.HOME_CARD_CLIPPING,
                ExperimentalSettingsIds.MEDIA_CARD_PEEK,
                ExperimentalSettingsIds.ARR_SETTINGS,
            )
            ).toSet()
        val specIds = (
            VideoPlayerPreferenceSpecs.searchEntries +
                PlaybackPreferenceSpecs.searchEntries +
                SubtitlePreferenceSpecs.searchEntries +
                HomeDiscoveryPreferenceSpecs.searchEntries +
                AppearancePreferenceSpecs.searchEntries +
                ScreensaverPreferenceSpecs.searchEntries +
                ExperimentalPreferenceSpecs.searchEntries +
                ExperimentalPreferenceSpecs.appearanceSearchEntries
            ).map { it.id }
        val unclaimed = specIds.toSet() - claimed
        assertEquals(emptySet(), unclaimed, "spec entries no fused row claims — they never surface in search")
        // …and no spec id is double-declared across the domain stores.
        assertEquals(specIds.size, specIds.toSet().size, "a spec id is declared twice across the stores")
    }

    // ── 6. The hidden-settings hints derive from the declarations ───────

    /**
     * The screens' HiddenSettingsHint counts, derived through
     * [hiddenRowsFor] from the same declarations the emission `if`s read —
     * the derived values below are the declarations' truth. Playback's hint
     * is the one NOT pinned here: it derives through the screen shell's
     * slot declaration (its engine slot's per-engine content-count hook is
     * the term the flags vocabulary cannot express), pinned shape-wise in
     * `SettingsCatalogScreenContractTest`. Capabilities are passed
     * explicitly so the pins are hermetic — the hints' runtime values ride
     * the same flags the screens build.
     */
    @Test
    fun `the hidden-settings hint counts derive from the row declarations`() {
        // Appearance (ADR-0017's split): the Theme & display leaf's three
        // groups — the theme group's twelve advanced rows (the nine of the
        // split plus the theme-polish trio: colored ratings, daily
        // theme rotation, icon style; the NotTv-forked layout row included
        // off-TV) + 1 performance (the master level row moved to the hub;
        // Reduce Motion is the group's only declared row) + 2 eye-care; on TV
        // the fork drops one. The hub's hint is exactly the newsletter trio
        // (the declared hub exception). The library-views leaf carries no
        // advanced rows (every row declares Always); the Detail leaf's hint
        // is exactly the advanced "Density & limits" thirteen (the phase-5
        // reclassification).
        val themeLeafGroups = listOf(
            SettingsScreenGroups.appearanceTheme,
            SettingsScreenGroups.appearancePerformance,
            SettingsScreenGroups.appearanceEyeCare,
        )
        assertEquals(
            15,
            hiddenRowsFor(themeLeafGroups, RowAdmissionFlags(showAdvanced = false, isTv = false)),
            "appearance theme-leaf phone hint drifted",
        )
        assertEquals(
            14,
            hiddenRowsFor(themeLeafGroups, RowAdmissionFlags(showAdvanced = false, isTv = true)),
            "appearance theme-leaf tv hint drifted",
        )
        val appearanceHubGroups = listOf(
            SettingsScreenGroups.appearanceHub,
            SettingsScreenGroups.appearanceNewsletter,
        )
        assertEquals(
            3,
            hiddenRowsFor(appearanceHubGroups, RowAdmissionFlags(showAdvanced = false, isTv = false)),
            "appearance hub hint drifted",
        )
        assertEquals(
            3,
            hiddenRowsFor(appearanceHubGroups, RowAdmissionFlags(showAdvanced = false, isTv = true)),
            "appearance hub tv hint drifted",
        )
        assertEquals(
            13,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.appearanceDetailTuning),
                RowAdmissionFlags(showAdvanced = false, isTv = false),
            ),
            "appearance detail-leaf hint drifted",
        )
        assertEquals(
            0,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.appearanceLibraryViews),
                RowAdmissionFlags(showAdvanced = false, isTv = false),
            ),
            "the library-views leaf grew an advanced row",
        )

        // Performance hub: the master level row declares Always (counts
        // nothing), the four expert groups carry the eleven appearance-side
        // advanced rows + the four playback-domain buffer rows.
        val performanceGroups = listOf(
            SettingsScreenGroups.performanceLevel,
            SettingsScreenGroups.performanceMotion,
            SettingsScreenGroups.performanceImages,
            SettingsScreenGroups.performanceAmbient,
            SettingsScreenGroups.playbackBuffers,
        )
        assertEquals(
            15,
            hiddenRowsFor(performanceGroups, RowAdmissionFlags(showAdvanced = false, isTv = false)),
            "performance hub hint drifted",
        )
        assertEquals(
            15,
            hiddenRowsFor(performanceGroups, RowAdmissionFlags(showAdvanced = false, isTv = true)),
            "performance hub tv hint drifted",
        )

        // Audio: the main group's 12 plain-advanced rows at the default
        // preferences (every effect parent off — the All(Advanced, WhenOn)
        // strength rows count nothing until their parent toggles on), the
        // Fine-tuning group's 5 unconditional rows there (its two
        // parent-gated gain rows count nothing until their toggles on), and
        // the cache group's three advanced rows where that group composes.
        val audioFlags = audioRowAdmissionFlags(showAdvanced = false, AudioPreferences())
        assertEquals(
            12,
            hiddenRowsFor(listOf(SettingsScreenGroups.audio), audioFlags),
            "audio hint (main group only) drifted",
        )
        assertEquals(
            17,
            hiddenRowsFor(listOf(SettingsScreenGroups.audio, SettingsScreenGroups.audioFineTuning), audioFlags),
            "audio hint (main + fine-tuning) drifted",
        )
        assertEquals(
            20,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.audio, SettingsScreenGroups.audioCache, SettingsScreenGroups.audioFineTuning),
                audioFlags,
            ),
            "audio hint (with cache group) drifted",
        )

        // Language: the subtitles group's seven Advanced style rows, plus
        // the HDR font-size row while the HDR-style parent is on.
        val languageGroups = listOf(
            SettingsScreenGroups.languageGeneral,
            SettingsScreenGroups.languageSubtitles,
        )
        assertEquals(
            7,
            hiddenRowsFor(
                languageGroups,
                RowAdmissionFlags(showAdvanced = false, supportsAppLocaleOverride = false),
            ),
            "language hint drifted",
        )
        assertEquals(
            8,
            hiddenRowsFor(
                languageGroups,
                RowAdmissionFlags(
                    showAdvanced = false,
                    supportsAppLocaleOverride = false,
                    parentsOn = rowParentsOn(LanguageRows.HdrSubtitleStyle.id to true),
                ),
            ),
            "language hint (HDR parent on) drifted",
        )

        // Notifications: the enable+advanced block — 0 while notifications
        // are disabled (the All(WhenOn) gates collapse, no special case),
        // 6 enabled with the system-settings capability, 5 without it,
        // 8 with quiet hours on.
        val notifications = listOf(SettingsScreenGroups.notifications)
        fun notificationFlags(enable: Boolean, quiet: Boolean, sysSettings: Boolean) =
            RowAdmissionFlags(
                showAdvanced = false,
                supportsSystemNotificationSettings = sysSettings,
                parentsOn = rowParentsOn(
                    NotificationRows.NotificationsEnable.id to enable,
                    NotificationRows.QuietHours.id to quiet,
                ),
            )
        assertEquals(0, hiddenRowsFor(notifications, notificationFlags(enable = false, quiet = false, sysSettings = true)), "notifications hint (disabled) drifted")
        assertEquals(6, hiddenRowsFor(notifications, notificationFlags(enable = true, quiet = false, sysSettings = true)), "notifications hint (enabled) drifted")
        assertEquals(5, hiddenRowsFor(notifications, notificationFlags(enable = true, quiet = false, sysSettings = false)), "notifications hint (no system-settings row) drifted")
        assertEquals(8, hiddenRowsFor(notifications, notificationFlags(enable = true, quiet = true, sysSettings = true)), "notifications hint (quiet hours on) drifted")

        // Home (ADR-0017's split): the hub's eight tuning rows carry their
        // declared advanced gates (the phase-5 spec-flag flip closed the
        // derivation anomaly — group-level derivation and search faces
        // agree), so the group-level derivation counts all 8. The three
        // leaves carry no advanced rows.
        assertEquals(
            8,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.homeHub, SettingsScreenGroups.homeTuning),
                RowAdmissionFlags(showAdvanced = false),
            ),
            "home hub hint drifted",
        )
        listOf(
            SettingsScreenGroups.homeDisplayMain,
            SettingsScreenGroups.homeNextUp,
            SettingsScreenGroups.homeLayout,
            SettingsScreenGroups.homeCuration,
            SettingsScreenGroups.homeCards,
        ).forEach { group ->
            assertEquals(
                0,
                hiddenRowsFor(listOf(group), RowAdmissionFlags(showAdvanced = false)),
                "${group.id} grew an advanced row",
            )
        }

        // Storage (ADR-0017's split): the cache group's five advanced tuning
        // rows plus the Network diagnostics group's four (the phase-5
        // reclassification) on the storage screen; the visible network group
        // and downloads carry no advanced gates (the WhenOn rows count
        // nothing — hidden under both evaluations).
        assertEquals(
            9,
            hiddenRowsFor(
                listOf(
                    SettingsScreenGroups.storageCache,
                    SettingsScreenGroups.storageNetwork,
                    SettingsScreenGroups.storageNetworkTuning,
                ),
                RowAdmissionFlags(showAdvanced = false),
            ),
            "storage hint drifted",
        )
        assertEquals(
            0,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.storageDownloads),
                RowAdmissionFlags(showAdvanced = false),
            ),
            "downloads hint drifted",
        )

        // Security: the auto-lock timer's All(AppLock, Advanced) gate — 1
        // where the app-lock stack exists, 0 without it.
        assertEquals(
            1,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.security),
                RowAdmissionFlags(showAdvanced = false, supportsAppLock = true, supportsBiometric = false),
            ),
            "security hint (app-lock platform) drifted",
        )
        assertEquals(
            0,
            hiddenRowsFor(
                listOf(SettingsScreenGroups.security),
                RowAdmissionFlags(showAdvanced = false, supportsAppLock = false, supportsBiometric = false),
            ),
            "security hint (no app-lock stack) drifted",
        )
    }
}
