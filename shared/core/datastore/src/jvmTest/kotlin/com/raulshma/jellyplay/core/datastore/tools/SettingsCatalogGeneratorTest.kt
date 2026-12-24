package com.raulshma.jellyplay.core.datastore.tools

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Golden-file guard for the settings catalog artifact: the committed file in
 * the plugin tree must byte-match what the spec declarations render today
 * (`checkSettingsCatalog` enforces the same at Gradle level; this catches it
 * in the IDE test run too). The plugin tree is committed in this repo, so a
 * missing artifact fails here just as it fails `check`.
 */
class SettingsCatalogGeneratorTest {

    @Test
    fun `committed artifact matches the spec declarations`() {
        val artifact = findRepoRoot()
            .resolve("jellyfin-plugin-jellyplay/src/Jellyfin.Plugin.JellyPlay/Resources/jellyplay-settings-catalog.json")
        check(artifact.isFile) {
            "settings catalog artifact missing: $artifact — run :shared:core:datastore:generateSettingsCatalog and commit"
        }
        assertEquals(
            SettingsCatalogGenerator.render(searchStrings()),
            artifact.readText().replace("\r\n", "\n"),
            "stale catalog artifact — run :shared:core:datastore:generateSettingsCatalog and commit",
        )
    }

    /**
     * Domains deliberately absent from `SettingsCatalogGenerator.SPEC_DOMAINS`:
     *
     *  - `ShortcutsPreferenceSpecs` — its three rows are custom JSON-blob
     *    (`PreferenceSpec.custom`) declarations whose storage keys are
     *    per-user-namespaced as `u_<userId>::<canonical>` (rebuilt by the
     *    store via `UserNamespacedKeys`/`rawShortcutsUserKey`), so sync
     *    excludes them via `PreferenceSyncPolicy.EXCLUDED_PREFIXES`
     *    (`PER_USER_NAMESPACED_PREFIX = "u_"`). Cataloguing them by their
     *    canonical `keyName`s would advertise `prefs/shortcuts_*` keys that
     *    no store ever reads or writes — the exemption is the correct
     *    exclusion, not an omission.
     */
    private val catalogExemptDomains = setOf("ShortcutsPreferenceSpecs")

    /**
     * Floor for the source scan below: the 20 `*PreferenceSpecs` objects
     * under `core/datastore/src/commonMain` today. Bump when a domain lands
     * or leaves; a discovery-rot regression (regex stops matching, dirs
     * move) would otherwise make the totality check vacuously green.
     */
    private val minPreferenceSpecsDomainCount = 20

    /**
     * Totality pin for the catalog's domain allowlist. The generator, this
     * test's golden check and the committed artifact all derive from
     * `SPEC_DOMAINS`, so a new `*PreferenceSpecs` domain that nobody adds
     * there would pass silently. Source-scan both sides (the house guard
     * idiom — cf. `KoinModuleRegistrationGuardTest`): the `object
     * *PreferenceSpecs` declarations discovered under `commonMain` must
     * equal the domains parsed out of `SPEC_DOMAINS` plus the named
     * exemptions in [catalogExemptDomains], in both directions.
     */
    @Test
    fun `every PreferenceSpecs domain is catalogued or explicitly exempt`() {
        val root = findRepoRoot()
        val discovered = discoverPreferenceSpecsDomains(root)
        assertTrue(
            discovered.size >= minPreferenceSpecsDomainCount,
            "discovered only ${discovered.size} *PreferenceSpecs objects under " +
                "core/datastore/src/commonMain (${discovered.keys.sorted()}), expected >= " +
                "$minPreferenceSpecsDomainCount — discovery is broken (moved dirs? new " +
                "declaration style?), fix the scan in ${javaClass.simpleName}",
        )
        val catalogued = cataloguedSpecDomains(root)
        assertTrue(
            catalogued.isNotEmpty(),
            "no domains parsed out of SPEC_DOMAINS in SettingsCatalogGenerator.kt — " +
                "the declaration moved or changed shape, fix the parse in ${javaClass.simpleName}",
        )

        val unlisted = discovered.keys - catalogued - catalogExemptDomains
        assertEquals(
            emptySet(),
            unlisted,
            "*PreferenceSpecs domain(s) neither in SettingsCatalogGenerator.SPEC_DOMAINS " +
                "nor exempted in SettingsCatalogGeneratorTest: " +
                unlisted.sorted().joinToString(", ") { name ->
                    "$name (${root.toPath().relativize(discovered.getValue(name).toPath())})"
                } +
                " — this catalog is an allowlist, so an unlisted domain is silently " +
                "absent from the artifact. Add it to SPEC_DOMAINS and regenerate " +
                "(./gradlew :shared:core:datastore:generateSettingsCatalog), or record " +
                "an exemption with its reason in catalogExemptDomains.",
        )
        val stale = catalogued + catalogExemptDomains - discovered.keys
        assertEquals(
            emptySet(),
            stale,
            "SPEC_DOMAINS / catalog exemption names domain(s) with no matching " +
                "*PreferenceSpecs object under core/datastore/src/commonMain: " +
                "${stale.sorted()} — renamed or removed domain? Update " +
                "SettingsCatalogGenerator.SPEC_DOMAINS / catalogExemptDomains.",
        )
    }

    @Test
    fun `entries are unique and policy clean`() {
        val entries = SettingsCatalogGenerator.entries(searchStrings())
        assertTrue(entries.size > 100, "expected the full spec surface, got ${entries.size}")
        assertEquals(entries.size, entries.map { it.id }.toSet().size, "duplicate ids")
        assertEquals(
            emptySet(),
            entries.map { it.key }.toSet() intersect SettingsCatalogGenerator.DENYLIST,
            "denylisted key reached the catalog",
        )
        assertTrue(
            entries.none { entry -> SettingsCatalogGenerator.SYNC_EXCLUDED_PREFIXES.any { entry.key.startsWith(it) } },
            "excluded sync prefix leaked into the catalog",
        )
    }

    @Test
    fun `enum entries carry options and their default among them`() {
        SettingsCatalogGenerator.entries(searchStrings())
            .filter { it.valueType == "enum" }
            .forEach { entry ->
                assertTrue(entry.options.orEmpty().isNotEmpty(), "${entry.id}: enum without options")
                entry.defaultValue?.let { default ->
                    assertTrue(
                        entry.options.orEmpty().contains(default.content),
                        "${entry.id}: default ${default.content} not among options",
                    )
                }
            }
    }

    @Test
    fun `defaults match their declared value type`() {
        SettingsCatalogGenerator.entries(searchStrings()).forEach { entry ->
            val default = entry.defaultValue ?: return@forEach
            when (entry.valueType) {
                "boolean" -> assertTrue(
                    default == kotlinx.serialization.json.JsonPrimitive(true) ||
                        default == kotlinx.serialization.json.JsonPrimitive(false),
                    "${entry.id}: ${default.content} is not a boolean",
                )
                "number" -> checkNotNull(default.content.toDoubleOrNull()) {
                    "${entry.id}: ${default.content} is not a number"
                }
                "enum", "string" -> assertTrue(default.isString, "${entry.id}: ${default.content} is not a string")
            }
        }
    }

    @Test
    fun `every entry carries a human label and a group`() {
        SettingsCatalogGenerator.entries(searchStrings()).forEach { entry ->
            assertTrue(entry.label.isNotEmpty(), "${entry.id}: empty label")
            assertTrue(entry.group.isNotEmpty(), "${entry.id}: empty group")
        }
    }

    @Test
    fun `enum entries carry display labels matching their options`() {
        SettingsCatalogGenerator.entries(searchStrings())
            .filter { it.valueType == "enum" }
            .forEach { entry ->
                val labels = entry.optionLabels.orEmpty()
                assertEquals(entry.options.orEmpty().size, labels.size, "${entry.id}: optionLabels/options size mismatch")
                assertTrue(labels.all { it.isNotEmpty() }, "${entry.id}: empty option label")
            }
    }

    @Test
    fun `ranges are number-only, ordered, and limited to the audited rows`() {
        val entries = SettingsCatalogGenerator.entries(searchStrings())
        entries.forEach { entry ->
            if (entry.min == null && entry.max == null) { return@forEach }
            assertEquals("number", entry.valueType, "${entry.id}: range on a non-number row")
            entry.min?.let { min -> entry.max?.let { max -> assertTrue(min <= max, "${entry.id}: min > max") } }
        }
        // The audited bounds — each backed by a visible clamp in the owning
        // store (downmix 0–12 dB; force_transcode_above_height and
        // autoplay_episode_limit floor at 0; the pause-screensaver delay
        // clamps to its 1–60 minute picker; the next-up preroll to its
        // 5–120-second picker; the home hero slideshow to its 3–60-second
        // picker; the reader rows clamp in ReaderStore's read and setters —
        // font px, line height %, margin %, brightness %, speech rate,
        // pitch, wpm, auto-scroll px/s; the library poster size clamps to
        // its scale in the setter; the auto-download bands clamp in
        // DownloadsStore — concurrency 1–6, lookahead 0–MAX_LOOKAHEAD,
        // per-pass 0–MAX_PER_PASS_LIMIT, keep-days floor at 0; the pass-2
        // rows clamp via their spec-declared *_BOUNDS constants in the
        // owning stores — the home hero idle rotation 3–30s, presence poll
        // 15–300s, trickplay peek 1–5s, search results height 280–640dp,
        // My-Media columns 0–6, new-badge window 1–30 days in
        // HomeDiscoveryStore, the sleep-timer confirm threshold 1–30
        // minutes in VideoPlayerStore, and the reviews-preview-lines and
        // franchise box/member limits in LibraryStore — the exo buffer
        // rows 250–5 000 ms and 500–10 000 ms in PlaybackStore's
        // setters). A new bound
        // must
        // be evidence-backed: declare it on the spec row AND extend this set
        // in the same commit. (The dream_* rows carry no bounds — the sync
        // prefix policy excludes them from the catalog entirely.)
        assertEquals(
            setOf(
                "downmix_boost_db",
                "next_up_max_days",
                "video_pass_out_protection_hours",
                "video_skip_back_on_resume_ms",
                "still_watching_episode_threshold",
                "force_transcode_above_height",
                "autoplay_episode_limit",
                "pause_screensaver_after_minutes",
                "pause_details_delay_seconds",
                "next_up_button_preroll_sec",
                "home_hero_slideshow_interval_sec",
                "home_card_corner_radius",
                "home_presence_chips_limit",
                "home_genre_rail_limit",
                "video_resume_chip_ms",
                "video_gesture_overlay_linger_ms",
                "detail_cast_see_all_limit",
                "detail_overview_collapse_lines",
                "detail_similar_limit",
                "detail_upcoming_limit",
                "reader_font_size_px",
                "reader_line_height_pct",
                "reader_margin_pct",
                "reader_brightness_pct",
                "reader_speech_rate",
                "reader_speech_pitch",
                "reader_reading_speed_wpm",
                "reader_auto_scroll_speed_px",
                "reader_color_warmth",
                "reader_color_contrast",
                "reader_webtoon_side_padding_pct",
                "reader_webtoon_gap_dp",
                "reader_auto_mark_read_threshold_pct",
                "library_poster_size",
                "max_concurrent_downloads",
                "auto_download_lookahead",
                "auto_download_max_per_pass",
                "auto_download_keep_days",
                "home_hero_idle_rotation_ms",
                "home_presence_poll_seconds",
                "home_trickplay_peek_ms",
                "home_search_results_height_dp",
                "home_my_media_columns",
                "home_new_badge_days",
                "video_sleep_confirm_minutes",
                "detail_reviews_preview_lines",
                "detail_franchise_box_limit",
                "detail_franchise_member_limit",
                "exo_initial_buffer_ms",
                "exo_rebuffer_ms",
            ),
            entries.filter { it.min != null || it.max != null }.map { it.key }.toSet(),
            "the bounded-row set changed — audit the new clamp before advertising it",
        )
    }

    private fun searchStrings(): Map<String, String> {
        // KEEP IN SYNC with settingsCatalogStrings in build.gradle.kts — same
        // tables, resolved against the repo root.
        val root = findRepoRoot()
        val tables = listOf(
            "shared/feature/settings/src/commonMain/composeResources/values/strings_search.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_appearance.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_playback.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_home.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_audio.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_language.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings_servers.xml",
            "shared/feature/settings/src/commonMain/composeResources/values/strings.xml",
            "shared/core/ui/src/commonMain/composeResources/values/strings.xml",
        )
        return tables.fold(mutableMapOf<String, String>()) { acc, table ->
            acc.putAll(SettingsCatalogGenerator.loadSearchStrings(root.resolve(table).absolutePath))
            acc
        }
    }

    /** `object <Name>PreferenceSpecs`, optionally visibility-prefixed. */
    private val preferenceSpecsObject = Regex(
        """(?m)^[ \t]*(?:internal[ \t]+|private[ \t]+|public[ \t]+)?object[ \t]+(\w*PreferenceSpecs)\b""",
    )

    /** Every `object *PreferenceSpecs` declared under datastore `commonMain`, by declaring file. */
    private fun discoverPreferenceSpecsDomains(root: File): Map<String, File> {
        val commonMain = root.resolve("shared/core/datastore/src/commonMain")
        check(commonMain.isDirectory) { "missing $commonMain — repo layout changed?" }
        return buildMap {
            commonMain.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    preferenceSpecsObject.findAll(file.readText()).forEach { match ->
                        put(match.groupValues[1], file)
                    }
                }
        }
    }

    /**
     * The domain object names parsed out of `SPEC_DOMAINS` in the generator
     * source (`<Name>PreferenceSpecs.all` entries of its `listOf(...)`).
     * Parsed, not hardcoded, so this pin derives from the one declaration
     * the catalog actually walks — a hardcoded copy would drift from it.
     */
    private fun cataloguedSpecDomains(root: File): Set<String> {
        val generator = root.resolve(
            "shared/core/datastore/src/jvmMain/kotlin/com/raulshma/jellyplay/core/datastore/tools/SettingsCatalogGenerator.kt",
        )
        check(generator.isFile) { "missing $generator — repo layout changed?" }
        val text = stripComments(generator.readText())
        val declaration = text.indexOf("val SPEC_DOMAINS")
        check(declaration >= 0) { "${generator.path}: no `val SPEC_DOMAINS` declaration" }
        val listOfStart = text.indexOf("listOf(", declaration)
        check(listOfStart >= 0) { "SPEC_DOMAINS must be declared as a listOf(...) literal" }
        val openParen = listOfStart + "listOf".length
        var depth = 0
        for (i in openParen until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        return Regex("""(\w+PreferenceSpecs)\.all""")
                            .findAll(text.substring(openParen + 1, i))
                            .map { it.groupValues[1] }
                            .toSet()
                    }
                }
            }
        }
        error("SPEC_DOMAINS declaration has unbalanced parentheses")
    }

    private fun stripComments(text: String): String {
        // Kotlin block comments NEST (/* /* */ */) — loop until stable so an
        // inner close marker can't leave stray "*/" text behind.
        var stripped = text
        while (true) {
            val next = stripped.replace(
                Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL),
                "",
            )
            if (next == stripped) break
            stripped = next
        }
        return stripped.replace(Regex("//[^\n]*"), "")
    }

    private fun findRepoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").isFile) {
            dir = dir.parentFile
        }
        return checkNotNull(dir) { "repo root (settings.gradle.kts) not found above user.dir" }
    }
}
