package com.raulshma.jellyplay.core.data.session

import com.raulshma.jellyplay.core.model.JellyPlayPluginStatus

/**
 * The ONE imperative plugin-feature gate ladder for repository calls — the
 * hand-copied `routes ?: return` / `statusStore ?: return` /
 * `ensureAvailable()` / `isAvailableNowOrProbe()` sequence eleven
 * repositories each re-wired around their plugin routes (the imperative
 * twin of [JellyPlayCapabilityGate]'s reactive probe-once discipline).
 * One module, one interface ([openNow] / [blockedNow] / [call]); the
 * probes and reads it composes stay behind their existing seams
 * ([JellyPlayPluginStatusStore.ensureAvailable],
 * [JellyPlayFeatureGate.isAvailableNowOrProbe] over
 * [JellyPlayPluginStatusStore.hasFeature]).
 *
 * The ladder, declared once here:
 *
 *  - **Unwired seams short-circuit without probing** — a null routes
 *    object ([call]'s `routes` argument) or a null status store closes
 *    the gate before any probe is issued:
 *    a direct-construction repository without the plugin wiring must
 *    never spend a capabilities probe on a call it cannot make.
 *  - **Probe, then toggle-aware read** — otherwise [openNow] runs the
 *    store's [JellyPlayPluginStatusStore.ensureAvailable] probe ladder
 *    (AVAILABLE stands; UNKNOWN/UNAVAILABLE re-probes once) and then the
 *    ONE feature seam ([isAvailableNowOrProbe]: the user's toggle AND
 *    the registry key when the toggle seam is wired, the probe-only
 *    read when it is not).
 *  - **Registry-only gating preserved** — the verdict is still the
 *    capabilities registry plus the toggle, never a per-endpoint 404
 *    (ADR 0010 §6). This module folds the ORDER of the reads, not their
 *    evidence.
 *
 * [call]'s `fallback` is CALLER DATA, not a module default: fail-open
 * vs fail-closed stays per-site. CatchUp's `record` falls back to
 * `true` unwired (a local dismissal already landed, so the log's
 * absence must not read as failure), while Social fails closed to
 * null/false (its surfaces hide) — both ride this same interface with
 * opposite fallbacks, and neither is promoted into a shared default.
 * Cancellation propagates: nothing here catches, so a cancelled caller
 * observes the same [kotlinx.coroutines.CancellationException] the
 * inline ladders let through.
 *
 * Deliberately excluded: the meta-keyed `settingsSyncGateOpen()` family
 * (the sync
 * ViewModel, the restore wizard's server arm, the safety-snapshot
 * capture) — that predicate is probe-only by design (meta keys carry
 * no user toggle) and keeps its own shape and its own three sites;
 * this module serves only the toggleable-feature imperative ladder.
 *
 * Instances are cheap views over one repository's two seams
 * ([JellyPlayPluginStatusStore] / [JellyPlayFeatureGate], either
 * nullable for direct-construction tests) — a repository holds one
 * beside its routes and delegates every gated call to it.
 */
class JellyPlayPluginGateCall(
    private val statusStore: JellyPlayPluginStatusStore?,
    private val featureGate: JellyPlayFeatureGate?,
) {

    /**
     * The imperative gate verdict for [feature]: `false` (and no probe)
     * when the status store is unwired, otherwise the ensure-probe
     * followed by the toggle-aware [isAvailableNowOrProbe] read.
     * Callers that hold a routes object check it themselves first (the
     * `val api = routes ?: return` sites), so a routes-less call never
     * reaches here — [call] is the routes-carrying spelling.
     */
    suspend fun openNow(feature: String): Boolean {
        val store = statusStore ?: return false
        store.ensureAvailable()
        return featureGate.isAvailableNowOrProbe(store, feature)
    }

    /**
     * The public-read verdict (the anonymous pre-login pull): blocked
     * only on a KNOWN closed gate — `false` when the store is unwired
     * or its status is not yet AVAILABLE (pre-login/UNKNOWN proceeds,
     * there is no probe to gate on), otherwise the toggle-aware read
     * negated, WITHOUT [JellyPlayPluginStatusStore.ensureAvailable]:
     * this read must never issue a probe.
     */
    suspend fun blockedNow(feature: String): Boolean {
        val store = statusStore ?: return false
        if (store.status.value != JellyPlayPluginStatus.AVAILABLE) return false
        return !featureGate.isAvailableNowOrProbe(store, feature)
    }

    /**
     * The gated call: [fallback] when [routes] is null or the gate is
     * closed ([openNow] — unwired seams short-circuit to [fallback]
     * without probing), else [block] over the live [routes]. Inline, so
     * a suspend [block] (and a non-local return out of it, guarded-rung
     * style) stays legal at the call site, per the
     * [PlaybackReportingStatusStore.gatedWith] precedent. [fallback] is
     * caller data (fail-open vs fail-closed per site — see the class
     * KDoc); nothing is caught, so cancellation propagates.
     */
    suspend inline fun <R, T> call(
        routes: R?,
        feature: String,
        fallback: T,
        block: suspend (R) -> T,
    ): T {
        if (routes == null) return fallback
        return if (openNow(feature)) block(routes) else fallback
    }
}
