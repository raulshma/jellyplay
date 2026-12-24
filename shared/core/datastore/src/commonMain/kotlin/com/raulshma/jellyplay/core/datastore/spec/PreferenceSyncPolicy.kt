package com.raulshma.jellyplay.core.datastore.spec

import com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore
import com.raulshma.jellyplay.core.datastore.playback.PlaybackPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.security.PinRateLimiter
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.datastore.widget.WidgetDataStore
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryPreferenceSpecs
import com.raulshma.jellyplay.core.datastore.reader.ReaderPreferenceSpecs

/**
 * The user_prefs namespace's sync-exclusion policy, in one home so its two
 * consumers cannot drift (docs/jellyplay-plugin.md's "never synced" list):
 * the sync adapter's registration (core/data DI) passes
 * [EXCLUDED_PREFIXES] as its `excludedPrefixes` and [SYNC_EXCLUDED_KEYS] as
 * its `excludedKeys`, and the settings-catalog generator skips the same
 * prefixes plus [EXCLUDED_BOOKKEEPING_KEYS] and hard-errors on [EXCLUDED_KEYS]
 * (the denylist) so the catalog describes exactly what syncs; [RETIRED_KEYS]
 * rides only the adapter's [SYNC_EXCLUDED_KEYS] so a stale row from a retired
 * store stays out of sync. The owning stores keep exporting their own
 * [SecurityStore.SyncExcludedKeys]-style sets — this object only assembles
 * them.
 */
object PreferenceSyncPolicy {

    /**
     * The `u_<userId>::` per-user key-namespacing grammar's prefix — the ONE
     * raw-name marker every per-user namespaced key shares
     * (`UserNamespacedKeys`, internal to the datastore module; the raw string
     * is mirrored here because the prefs adapter matches raw key names).
     * Namespaced keys never sync through the `prefs` namespace: their
     * syncable domains (the home layout) own dedicated sync namespaces whose
     * adapters read the store's typed projection instead of raw names, and
     * the rest (per-user rows of OTHER installs' users riding along under
     * their embedded user ids) was never state this device should push.
     */
    const val PER_USER_NAMESPACED_PREFIX = "u_"

    /** Per-device namespaces that never sync, by key prefix. */
    val EXCLUDED_PREFIXES: List<String> = listOf(PER_USER_NAMESPACED_PREFIX, "dream", "screensaver")

    /**
     * The assembled key-level exclusion set — the four owning stores'
     * `SyncExcludedKeys` exports summed (secrets, per-device lock state,
     * device/session identity, the widget payload cache). The ONE set both
     * the sync adapter's registration and the catalog denylist consume.
     */
    val EXCLUDED_KEYS: Set<String> =
        SecurityStore.SyncExcludedKeys +
            PinRateLimiter.SyncExcludedKeys +
            ServerIdentityStore.SyncExcludedKeys +
            WidgetDataStore.SyncExcludedKeys

    /**
     * Install-global / per-device bookkeeping keys — spec rows that persist
     * under their RAW canonical names and describe state that must never roam:
     * the home store's one-time migration/baseline markers, the playback
     * store's per-device UX latches (see
     * [PlaybackPreferenceSpecs.perDeviceRowNames]), and the reader store's
     * per-device comic profile maps ([ReaderPreferenceSpecs.perDeviceRowNames]).
     *
     * Every OTHER spec row's storage is user state the prefs adapter mirrors
     * (per-user rows it carries ride the `u_<userId>::` namespacing grammar,
     * covered by [EXCLUDED_PREFIXES]); these keys live outside any namespace,
     * so without this face they would sync raw — and a synced marker claims,
     * or rather SKIPS, another device's one-time fold
     * (`home_ns_migrated=true` arriving on an updating device would fast-path
     * its namespace migration past claiming that device's legacy keys;
     * `home_v3_upgrade_baseline_done=true` would skip its v3 baseline), while
     * a synced UX latch would silence another device's prompt.
     *
     * A separate face from [EXCLUDED_KEYS] on purpose: those are keys that
     * must never EXIST as spec rows (the generator hard-errors if one
     * reaches the catalog), while these ARE spec rows deliberately —
     * declared for factory-reset coverage and the derivation-integrity
     * reflection — so the sync registration excludes them alongside
     * [EXCLUDED_KEYS] while the catalog walk SKIPS them. Derived from the
     * specs' own per-store declarations so a future row joins
     * automatically (pinned byte-for-byte in PreferenceSyncPolicyTest).
     */
    val EXCLUDED_BOOKKEEPING_KEYS: Set<String> =
        HomeDiscoveryPreferenceSpecs.globalMarkerKeys +
            PlaybackPreferenceSpecs.perDeviceRowNames +
            ReaderPreferenceSpecs.perDeviceRowNames

    /**
     * Keys no store declares any more. A device that ran the older code still
     * holds the row — a store only ever removes keys it owns — and the sync
     * adapter mirrors every key it is not told to skip, declared or not: a
     * retired key must stay excluded here for good, or its stale value would
     * start roaming the very day it is retired.
     *
     *  - `self_update_channel` — the opt-in beta line's device-local channel
     *    (ADR-0021), retired by ADR-0026: a build's release line is its own
     *    now, and nothing reads the row.
     *
     * A separate face from [EXCLUDED_BOOKKEEPING_KEYS]: those are declared
     * spec rows (reset coverage; the catalog walk skips them). A retired key
     * reaches no spec list, so only the sync registration needs it.
     */
    val RETIRED_KEYS: Set<String> = setOf("self_update_channel")

    /**
     * The key-level set the sync adapter's registration consumes:
     * [EXCLUDED_KEYS] plus [EXCLUDED_BOOKKEEPING_KEYS] plus [RETIRED_KEYS] —
     * the sum named here so the adapter's exclusion and the generator's skip
     * cannot drift the way two hand-summed expressions at the two call sites
     * would. The generator itself skips ONLY [EXCLUDED_BOOKKEEPING_KEYS]: the
     * [EXCLUDED_KEYS] denylist must never reach it at all (it hard-errors
     * there — those keys are not legal spec rows), and a retired key is no
     * spec row either, so it never reaches the walk.
     */
    val SYNC_EXCLUDED_KEYS: Set<String> = EXCLUDED_KEYS + EXCLUDED_BOOKKEEPING_KEYS + RETIRED_KEYS

    /**
     * Synced `prefs` rows (`ReaderStore`'s four JSON-carrier per-book maps)
     * mapped to their inner JSON object field name. The carrier row itself
     * syncs for Jellyfin books, but its inner map is keyed by `bookKey` and
     * can therefore hold `local:<chapterId>` entries — under ADR-0027 D15
     * those inner entries never leave the device or adopt inbound, and the
     * prefs adapter strips/preserves them per key (unlike [perDeviceRowNames]
     * rows, which are wholly install-local and excluded above). These four
     * rows remain ordinary catalog entries; this face never feeds
     * [SYNC_EXCLUDED_KEYS].
     */
    val LOCAL_BOOK_SCOPED_JSON_MAP_FIELDS: Map<String, String> = mapOf(
        ReaderPreferenceSpecs.READING_DIRECTIONS.keyName to "directions",
        ReaderPreferenceSpecs.READER_READING_LAYOUTS.keyName to "layouts",
        ReaderPreferenceSpecs.READER_PER_BOOK_APPEARANCE.keyName to "appearances",
        ReaderPreferenceSpecs.READER_LAST_CFIS.keyName to "cfis",
    )
}
