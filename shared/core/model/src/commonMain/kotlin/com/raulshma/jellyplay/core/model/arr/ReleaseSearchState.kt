package com.raulshma.jellyplay.core.model.arr

import androidx.compose.runtime.Immutable

/**
 * Sort orders for the release sheet's rows — the sheet header's sort switch.
 */
enum class ReleaseSort {
    /** Custom-format score, best first (seeders break ties). */
    SCORE,
    /** Seeders, most first (unknowns last; age breaks ties). */
    SEEDERS,
    /** Age, newest first (unknowns last; seeders break ties). */
    AGE,
}

/** What the sheet's body renders, per the machine's progress through a search. */
@Immutable
sealed interface ReleaseSearchPhase {
    /** The indexer query is in flight (10–60 s — the sheet shows progress copy). */
    data object Loading : ReleaseSearchPhase

    /** The search answered successfully with zero rows. */
    data object Empty : ReleaseSearchPhase

    /**
     * The server had no cached search results (the ~30 min decision cache was
     * cold — the search command must run first). Distinct from [Error] so the
     * sheet offers a "Search again" action instead of a dead end.
     */
    data object CacheMiss : ReleaseSearchPhase

    /**
     * The search failed; [message] is the user-visible failure text (null when
     * the throwable carried none — the sheet renders the localized
     * unknown-error string).
     */
    data class Error(val message: String?) : ReleaseSearchPhase

    /** Rows are showing (the grab confirm / a grab error may layer on top). */
    data object Results : ReleaseSearchPhase
}

/** The release sheet's intent/event vocabulary — the [ReleaseSearchState] reducer's input. */
sealed interface ReleaseSearchEvent {
    /** A search (initial or "Search again") started for the open item. */
    data object SearchStarted : ReleaseSearchEvent

    /** The search answered with [releases] (possibly empty) and the best-effort [history] badges. */
    data class SearchSucceeded(
        val releases: List<ArrRelease>,
        val history: Map<String, ArrReleaseHistoryStatus>,
    ) : ReleaseSearchEvent

    /** The search failed; [cacheMiss] marks the server's cold decision cache. */
    data class SearchFailed(val message: String?, val cacheMiss: Boolean = false) : ReleaseSearchEvent

    /** The user picked a row sort. */
    data class SortSelected(val sort: ReleaseSort) : ReleaseSearchEvent

    /** The user toggled a row's rejections expand (same guid collapses). */
    data class InfoToggled(val guid: String) : ReleaseSearchEvent

    /** The user asked to grab [release] — the confirm dialog opens. */
    data class GrabRequested(val release: ArrRelease) : ReleaseSearchEvent

    /** The confirm dialog was dismissed. */
    data object GrabDismissed : ReleaseSearchEvent

    /** The confirmed grab is in flight. */
    data object GrabStarted : ReleaseSearchEvent

    /** The grab landed; the row leaves the list. */
    data class GrabSucceeded(val release: ArrRelease) : ReleaseSearchEvent

    /** The grab failed; [message] is the user-visible failure text (null = localized unknown-error). */
    data class GrabFailed(val message: String?) : ReleaseSearchEvent

    /** The user dismissed the grab-failure banner. */
    data object GrabErrorDismissed : ReleaseSearchEvent
}

/**
 * The grab lifecycle as ONE sealed phase (the sealed-over-parallel-booleans
 * rule): illegal combinations (grabbing AND failed, in-flight with no
 * confirm target) are unrepresentable. [InFlight] deliberately RETAINS the
 * release so the confirm dialog stays mounted with its loading button —
 * the `BroadcastPhase` precedent (dismiss refused exactly-while-Sending,
 * `docs/context/state-machines.md`), declared per-site here rather than the
 * clear-before-dispatch default.
 */
@Immutable
sealed interface GrabPhase {
    /** No grab pending, in flight, or failed. */
    data object Idle : GrabPhase

    /** The confirm dialog is open for [release]. */
    data class Confirming(val release: ArrRelease) : GrabPhase

    /** The confirmed grab is in flight; the dialog stays (loading button). */
    data class InFlight(val release: ArrRelease) : GrabPhase

    /** The last grab failed; [message] null = localized unknown-error. */
    data class Failed(val message: String?) : GrabPhase
}

/**
 * The release sheet's UI state — the pure machine [ReleaseSearchStateMachine]
 * reduces, kept compose-free apart from the [Immutable] marker so tests pin
 * the transitions directly (the screen's composables keep only the drawing).
 * One instance per opened sheet; closing the sheet discards it.
 */
@Immutable
data class ReleaseSearchState(
    val phase: ReleaseSearchPhase = ReleaseSearchPhase.Loading,
    val releases: List<ArrRelease> = emptyList(),
    val sort: ReleaseSort = ReleaseSort.SCORE,
    /** The release row whose rejection reasons are expanded, if any. */
    val infoExpandedGuid: String? = null,
    /** The grab lifecycle — the ONLY grab-related field (see [GrabPhase]). */
    val grab: GrabPhase = GrabPhase.Idle,
    /** Client-side "already grabbed / failed" badges keyed by release guid. */
    val historyStatuses: Map<String, ArrReleaseHistoryStatus> = emptyMap(),
) {
    /** The release whose confirm dialog is showing (confirming or in flight). */
    val confirmGrab: ArrRelease?
        get() = when (val phase = grab) {
            is GrabPhase.Confirming -> phase.release
            is GrabPhase.InFlight -> phase.release
            else -> null
        }

    /** True while a confirmed grab is in flight (rows' grab buttons disable). */
    val grabbing: Boolean get() = grab is GrabPhase.InFlight

    /** The active failure banner's message (null outside [GrabPhase.Failed]). */
    val grabError: String? get() = (grab as? GrabPhase.Failed)?.message

    /** [releases] in [sort] order — the list the sheet renders. */
    val sortedReleases: List<ArrRelease>
        get() = when (sort) {
            ReleaseSort.SCORE -> releases.sortedWith(
                compareByDescending<ArrRelease> { it.customFormatScore }.thenByDescending { it.seeders ?: -1 },
            )
            ReleaseSort.SEEDERS -> releases.sortedWith(
                compareByDescending<ArrRelease> { it.seeders ?: -1 }.thenByDescending { it.customFormatScore },
            )
            ReleaseSort.AGE -> releases.sortedWith(
                compareBy<ArrRelease> { it.ageHours ?: Double.MAX_VALUE }.thenByDescending { it.seeders ?: -1 },
            )
        }
}

/** True when a release row was rejected and its grab needs `shouldOverride`. */
val ArrRelease.needsOverride: Boolean get() = !approved

/**
 * The release sheet's pure reducer — every state transition, once. The VM maps
 * its intents onto events and applies [reduce]; the tests pin each arm here.
 *
 * Transition rules:
 * - [ReleaseSearchEvent.SearchStarted] clears every per-search artefact (rows,
 *   badges, expand, confirm, grab error) and lands in Loading; the sort survives
 *   (a "Search again" keeps the user's ordering).
 * - [ReleaseSearchEvent.SearchSucceeded] picks Empty vs Results by row count.
 * - [ReleaseSearchEvent.SearchFailed] picks CacheMiss vs Error by the flag.
 * - Grab events form their own arm: request → confirm dialog, start → dialog
 *   STAYS with its loading button (rows disabled behind it), success → dialog
 *   closed + row removed (Empty when the last one), failure → dialog closed +
 *   [GrabPhase.Failed] banner with the list intact.
 */
object ReleaseSearchStateMachine {

    fun reduce(state: ReleaseSearchState, event: ReleaseSearchEvent): ReleaseSearchState = when (event) {
        is ReleaseSearchEvent.SearchStarted -> ReleaseSearchState(sort = state.sort)

        is ReleaseSearchEvent.SearchSucceeded -> state.copy(
            phase = if (event.releases.isEmpty()) ReleaseSearchPhase.Empty else ReleaseSearchPhase.Results,
            releases = event.releases,
            historyStatuses = event.history,
            grab = GrabPhase.Idle,
        )

        is ReleaseSearchEvent.SearchFailed -> state.copy(
            phase = if (event.cacheMiss) ReleaseSearchPhase.CacheMiss else ReleaseSearchPhase.Error(event.message),
            grab = GrabPhase.Idle,
        )

        is ReleaseSearchEvent.SortSelected -> state.copy(sort = event.sort)

        is ReleaseSearchEvent.InfoToggled -> state.copy(
            infoExpandedGuid = if (state.infoExpandedGuid == event.guid) null else event.guid,
        )

        is ReleaseSearchEvent.GrabRequested -> state.copy(grab = GrabPhase.Confirming(event.release))

        // A grab in flight owns the dialog (the BroadcastPhase precedent):
        // dismiss is refused exactly-while-InFlight so the user keeps the
        // loading state — and its outcome — in view.
        is ReleaseSearchEvent.GrabDismissed -> when (state.grab) {
            is GrabPhase.Confirming -> state.copy(grab = GrabPhase.Idle)
            else -> state
        }

        // Confirming → InFlight (the dialog STAYS, loading button spinning);
        // a start with nothing confirming is structurally impossible from
        // the holders and defensively no-ops.
        is ReleaseSearchEvent.GrabStarted -> when (val phase = state.grab) {
            is GrabPhase.Confirming -> state.copy(grab = GrabPhase.InFlight(phase.release))
            else -> state
        }

        is ReleaseSearchEvent.GrabSucceeded -> {
            val remaining = state.releases.filterNot { it.guid == event.release.guid }
            state.copy(
                releases = remaining,
                grab = GrabPhase.Idle,
                phase = if (remaining.isEmpty()) ReleaseSearchPhase.Empty else ReleaseSearchPhase.Results,
            )
        }

        is ReleaseSearchEvent.GrabFailed -> state.copy(grab = GrabPhase.Failed(event.message))

        is ReleaseSearchEvent.GrabErrorDismissed -> when (state.grab) {
            is GrabPhase.Failed -> state.copy(grab = GrabPhase.Idle)
            else -> state
        }
    }
}
