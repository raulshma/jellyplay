package com.raulshma.jellyplay.core.i18ntools

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Guard against locale drift in guarded string resources — CMP
 * `composeResources` roots and Android `res` roots alike: every such root
 * ships a default-locale `values/strings.xml` beside
 * `values-<lang>/strings.xml` translations, and a key added
 * to the default file without its locale entries silently falls back to
 * English for that locale's users — no build error, no lint gate. Counted
 * keys are the `<string name="…">` AND `<plurals name="…">` elements (a
 * plurals key counts once, whatever its quantity items); this test walks
 * every module's resource tree and asserts each locale's MISSING-key
 * count never rises above the per-module+locale baseline in
 * [baselineMissingKeys]. Modules may split their strings across several
 * `strings_*.xml` family files per qualifier dir (CMP merges them) —
 * the scan reads every `*.xml` in the dir, so a split cannot hide a gap.
 *
 * This is a drift guard, not full parity enforcement of the raw key sets: the
 * counted set already excludes the conventions below, so the goal is that
 * the numbers only ever go down. When a module reaches 0 for every locale,
 * full parity has arrived there.
 *
 * Counted-set exemptions (a key in these classes is not a missing
 * translation — [CountedKeyGrammar.isExempt] is the one home of the rule):
 *  - `translatable="false"` keys: brand names, URL/email placeholders and
 *    acronyms that the default file itself marks as deliberately
 *    untranslated (settings_radarr, auth_app_name, subtitle_tester_mode_hdr,
 *    …). The Android resource convention is that these carry no locale
 *    entries; requiring one would be wrong, so they never count.
 *  - keys starting with `diff_`: the recorded convention for intentionally
 *    default-locale-only strings — the prefix is prophylactic: a new `diff_`
 *    key is exempt by convention, anything else must translate or baseline.
 *  - the grammar's proper-noun list: product/service proper nouns that must
 *    not be translated. Belt-and-braces for the day one of them loses its
 *    `translatable="false"` marker.
 *  - PENDING-marked entries: keys [StringsPropagator] inserted (verbatim
 *    untranslated copies under a `<!-- PENDING TRANSLATION: … -->` heading)
 *    still count MISSING — [CountedKeyGrammar.translatedKeys] is the read
 *    here — so a repo-wide propagation cannot fake parity; the numbers fall
 *    only when real translations land.
 *
 * Module discovery is [I18nResourceDiscovery] — the one walk this test and
 * the root build's repo-wide propagateStrings/checkStrings tasks share:
 * repo root located by walking up to `settings.gradle.kts`, then every
 * `composeResources/values/strings.xml` under `shared/`/`apps/` and every
 * Android `res/values/strings.xml` under `shared/`/`apps/`/`app/` (build
 * output excluded) is a guarded resource root — a new module with resources
 * is guarded automatically, no hand list to forget.
 *
 * To accept a (temporary) gap: add an entry to [baselineMissingKeys] keyed
 * `"repo-relative/resource-root/path:locale-tag"` with the current missing
 * count. To LOWER a baseline: translate the keys, delete
 * or shrink the entry. Never raise a number except for an accepted gap.
 */
class I18nParityRatchetTest {

    /**
     * Allowed MISSING-key count per resource-root+locale. Keys are the
     * RESOURCE-ROOT-relative path (not a module path derived a fixed number
     * of parents up — that collides when one module carries two roots, e.g.
     * `app/src/main/res` vs `app/src/tv/res`, or a module's composeResources
     * root vs its androidMain `res` root), e.g.
     * `"shared/feature/settings/src/commonMain/composeResources:de"`. Absent
     * key means 0 — no missing keys allowed.
     *
     * The accepted gaps are pre-existing drift, baselined deliberately
     * (no translations invented), in two groups:
     *
     * Android-`res` drift surfaced when the guard was widened to
     * `res/values/strings.xml` roots (S1):
     *  - `shared/core/ui/src/androidMain/res` (5 × 8 locales):
     *    `core_ui_auth_device_credential_prompt`,
     *    `core_ui_auth_no_unlock_method`, `core_ui_auth_unlock_screen_lock`,
     *    `core_ui_auth_use_screen_lock`, `ui_text_test_server_reported`;
     *  - `shared/core/data/src/androidMain/res` (2 × 8):
     *    `data_auto_download_suggestions`, `data_auto_download_suggestions_text`;
     *  - `app/src/main/res` (2 × 8): `update_auto_download_label`,
     *    `update_auto_download_subtitle`.
     *
     * CMP `composeResources` drift already present (and already tripping
     * this ratchet) on the branch when S1 landed — measured from the
     * ratchet's own failure output:
     *  - `shared/core/ui/src/commonMain/composeResources` (52 × 8): the
     *    `arrRelease_*` / `releaseSearch_*` / `core_ui_seerr_*` families
     *    plus `core_ui_see_all` (exact set = the PENDING blocks
     *    `propagateStrings` scaffolds in that root's locale files);
     *  - `shared/feature/details/src/commonMain/composeResources` (7 × 8):
     *    `detail_anilist_reviews_title`, `detail_option_leaving_keep`,
     *    `detail_option_leaving_mark`, `detail_option_leaving_postpone`,
     *    `detail_option_leaving_request_removal`,
     *    `detail_reviews_show_original`, `detail_reviews_translate`;
     *  - `shared/feature/search/src/commonMain/composeResources` (4 × 8):
     *    `search_seerr_collection_quota_stopped`,
     *    `search_seerr_collection_requested`, `search_seerr_collections`,
     *    `search_seerr_only`;
     *  - `shared/feature/settings/src/commonMain/composeResources` (1 × 8):
     *    `settings_mediatags_leaving_hide_watched`.
     *
     * (`app/src/tv/res` is at parity — no entries.) `propagateStrings`
     * scaffolds every gap above verbatim as PENDING entries, which still
     * count missing here, so the numbers fall only when real translations
     * land.
     * A new untranslated key must be translated (preferred) or added here as
     * a deliberate baseline entry with a KDoc reference to the tracking
     * issue — https://github.com/raulshma/jellyplay/issues/246 — never raise
     * an existing number, and delete entries once translated.
     */
    private val baselineMissingKeys: Map<String, Int> = mapOf(
        "app/src/main/res:de" to 2,
        "app/src/main/res:es" to 2,
        "app/src/main/res:fr" to 2,
        "app/src/main/res:it" to 2,
        "app/src/main/res:ja" to 2,
        "app/src/main/res:ko" to 2,
        "app/src/main/res:pt" to 2,
        "app/src/main/res:zh" to 2,
        "shared/core/data/src/androidMain/res:de" to 2,
        "shared/core/data/src/androidMain/res:es" to 2,
        "shared/core/data/src/androidMain/res:fr" to 2,
        "shared/core/data/src/androidMain/res:it" to 2,
        "shared/core/data/src/androidMain/res:ja" to 2,
        "shared/core/data/src/androidMain/res:ko" to 2,
        "shared/core/data/src/androidMain/res:pt" to 2,
        "shared/core/data/src/androidMain/res:zh" to 2,
        "shared/core/ui/src/androidMain/res:de" to 5,
        "shared/core/ui/src/androidMain/res:es" to 5,
        "shared/core/ui/src/androidMain/res:fr" to 5,
        "shared/core/ui/src/androidMain/res:it" to 5,
        "shared/core/ui/src/androidMain/res:ja" to 5,
        "shared/core/ui/src/androidMain/res:ko" to 5,
        "shared/core/ui/src/androidMain/res:pt" to 5,
        "shared/core/ui/src/androidMain/res:zh" to 5,
        "shared/core/ui/src/commonMain/composeResources:de" to 52,
        "shared/core/ui/src/commonMain/composeResources:es" to 52,
        "shared/core/ui/src/commonMain/composeResources:fr" to 52,
        "shared/core/ui/src/commonMain/composeResources:it" to 52,
        "shared/core/ui/src/commonMain/composeResources:ja" to 52,
        "shared/core/ui/src/commonMain/composeResources:ko" to 52,
        "shared/core/ui/src/commonMain/composeResources:pt" to 52,
        "shared/core/ui/src/commonMain/composeResources:zh" to 52,
        "shared/feature/details/src/commonMain/composeResources:de" to 7,
        "shared/feature/details/src/commonMain/composeResources:es" to 7,
        "shared/feature/details/src/commonMain/composeResources:fr" to 7,
        "shared/feature/details/src/commonMain/composeResources:it" to 7,
        "shared/feature/details/src/commonMain/composeResources:ja" to 7,
        "shared/feature/details/src/commonMain/composeResources:ko" to 7,
        "shared/feature/details/src/commonMain/composeResources:pt" to 7,
        "shared/feature/details/src/commonMain/composeResources:zh" to 7,
        "shared/feature/search/src/commonMain/composeResources:de" to 4,
        "shared/feature/search/src/commonMain/composeResources:es" to 4,
        "shared/feature/search/src/commonMain/composeResources:fr" to 4,
        "shared/feature/search/src/commonMain/composeResources:it" to 4,
        "shared/feature/search/src/commonMain/composeResources:ja" to 4,
        "shared/feature/search/src/commonMain/composeResources:ko" to 4,
        "shared/feature/search/src/commonMain/composeResources:pt" to 4,
        "shared/feature/search/src/commonMain/composeResources:zh" to 4,
        "shared/feature/settings/src/commonMain/composeResources:de" to 1,
        "shared/feature/settings/src/commonMain/composeResources:es" to 1,
        "shared/feature/settings/src/commonMain/composeResources:fr" to 1,
        "shared/feature/settings/src/commonMain/composeResources:it" to 1,
        "shared/feature/settings/src/commonMain/composeResources:ja" to 1,
        "shared/feature/settings/src/commonMain/composeResources:ko" to 1,
        "shared/feature/settings/src/commonMain/composeResources:pt" to 1,
        "shared/feature/settings/src/commonMain/composeResources:zh" to 1,
    )

    @Test
    fun `locale missing-key counts never rise above baseline`() {
        val root = I18nResourceDiscovery.repoRoot(File(System.getProperty("user.dir")))
        val resourceRoots = I18nResourceDiscovery.discoverResourceRoots(root)
        assertTrue(
            resourceRoots.size >= 30,
            "i18n ratchet discovered only ${resourceRoots.size} resource roots under shared/, apps/ and app/ — " +
                "discovery is broken or the tree moved; fix discovery, do not lower this bound to fit",
        )

        val failures = mutableListOf<String>()
        for (resourceRoot in resourceRoots.sortedBy { it.path }) {
            // Baseline keys are resource-root-relative (e.g.
            // "app/src/main/res:de"): a module can carry two guarded roots
            // (composeResources + androidMain res, or app main + tv), and
            // any fixed-parents-up module derivation would collide them
            // onto one baseline key.
            val resourcePath = resourceRoot.relativeTo(root).path.replace('\\', '/')
            val counted = CountedKeyGrammar.countedKeys(resourceRoot.resolve("values"))
            val locales = CountedKeyGrammar.localeDirs(resourceRoot)
            for ((localeTag, localeDir) in locales) {
                val missing = counted - CountedKeyGrammar.translatedKeys(localeDir)
                val key = "$resourcePath:$localeTag"
                val allowed = baselineMissingKeys.getOrDefault(key, 0)
                if (missing.size > allowed) {
                    failures += "$key: ${missing.size} missing (baseline $allowed): " +
                        missing.sorted().joinToString(", ")
                }
            }
        }
        assertTrue(
            failures.isEmpty(),
            "i18n parity ratchet tripped — new untranslated keys (translate them, or add a " +
                "deliberate baseline entry with KDoc; never raise an existing one):\n" +
                failures.joinToString("\n"),
        )
    }
}
