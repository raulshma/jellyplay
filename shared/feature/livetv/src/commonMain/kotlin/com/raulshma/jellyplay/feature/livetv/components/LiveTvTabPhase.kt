package com.raulshma.jellyplay.feature.livetv.components

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.ui.message.UiMessage

/**
 * The ONE load phase behind the Live TV host tabs (Channels, Series,
 * Recordings, Programs — Schedule keeps the boolean scaffold overload: its
 * two-list shape is a declared non-convert, like ChannelDetail/Epg beside
 * it). Replaces the identical `data/isLoading/error` triple (Programs:
 * `rows/isLoading/refreshing/error`) each tab VM carried, where
 * `isLoading=true` beside a stale list and `error` over live content were
 * representable and every render site re-derived which combination won
 * (StateManagementConventions §1; the admin Analytics/Transcodes
 * payload-carrying phases are the precedent shape).
 *
 * The rung fold lives in [LiveTvTabScaffold]'s phase overload
 * (`liveTvTabRung(phase, isEmpty)`): [Loading] → InitialLoading,
 * [Failed] → RefreshError, [Loaded] over an empty payload → Empty, and
 * [Loaded]/[Refreshing] over content → Content (Refreshing also raises the
 * pull-to-refresh indicator). A reload over live content must settle into
 * [Refreshing], never [Loading] — [Loading] carries no payload and would
 * blank the tab behind the spinner.
 *
 * `out T` is load-bearing: [Loading]/[Failed] are `LiveTvTabPhase<Nothing>`,
 * which only assign into a tab's `LiveTvTabPhase<List<…>>` field under
 * covariance (every payload position here is `out`).
 *
 * Per-tab settle differences stay at the owning ViewModel arms, declared
 * verbatim from the former boolean settles: Recordings' load failure drops
 * the stale list ([Failed]); Series/Programs failures over non-empty
 * content settle back to [Loaded] with the stale payload (their former
 * error field fed only the empty-gated scaffold rung, so it never rendered
 * over content). Channels is the exception that proves the gate: its
 * former error ALSO fed the header status dot over live content, so
 * Channels keeps that signal in an orthogonal `headerError` slot beside
 * this phase (set on failure-over-content, cleared on load start/success)
 * rather than letting it vanish into a silent [Loaded] settle.
 */
@Immutable
sealed interface LiveTvTabPhase<out T> {

    /** Initial load in flight over an empty tab — the full-screen spinner rung. */
    data object Loading : LiveTvTabPhase<Nothing>

    /**
     * A reload is in flight — [stale] stays visible underneath (content rung,
     * pull-to-refresh indicator raised).
     */
    data class Refreshing<T>(val stale: T) : LiveTvTabPhase<T>

    /** The last load settled — [data] renders (the empty payload is the Empty rung). */
    data class Loaded<T>(val data: T) : LiveTvTabPhase<T>

    /**
     * The load failed over an empty tab — the error rung ([error] resolved to
     * text at render). Carries no payload by construction; tabs whose former
     * failure cleared the list (Recordings) land here unconditionally.
     */
    data class Failed(val error: UiMessage) : LiveTvTabPhase<Nothing>
}

/**
 * The payload currently carried for rendering ([Loaded.data] /
 * [Refreshing.stale]), or null while [LiveTvTabPhase.Loading] /
 * [LiveTvTabPhase.Failed] — the arms that render no content.
 */
val <T> LiveTvTabPhase<T>.payloadOrNull: T?
    get() = when (this) {
        is LiveTvTabPhase.Loaded -> data
        is LiveTvTabPhase.Refreshing -> stale
        is LiveTvTabPhase.Loading, is LiveTvTabPhase.Failed -> null
    }

/** [payloadOrNull], or [empty] when the phase carries no payload. */
fun <T> LiveTvTabPhase<T>.payloadOrEmpty(empty: T): T = payloadOrNull ?: empty

/**
 * The start arm every content-carrying tab load shares: a reload over live
 * content is [LiveTvTabPhase.Refreshing] (stale stays visible, indicator
 * raised), over an empty payload or from [LiveTvTabPhase.Loading] /
 * [LiveTvTabPhase.Failed] it is [LiveTvTabPhase.Loading] (the spinner rung);
 * an in-flight [LiveTvTabPhase.Refreshing] stands. Routing a content reload
 * to [LiveTvTabPhase.Loading] would blank the tab. [isEmptyPayload] decides
 * emptiness over the payload type (every current caller is list-shaped).
 * Programs keeps its bespoke flavour (its throttled re-entry over an empty
 * tab is Refreshing, not Loading) and does not use this fold.
 */
internal fun <T> LiveTvTabPhase<T>.asRefreshingOnContent(
    isEmptyPayload: (T) -> Boolean,
): LiveTvTabPhase<T> = when (val phase = this) {
    is LiveTvTabPhase.Refreshing -> phase
    is LiveTvTabPhase.Loaded ->
        if (isEmptyPayload(phase.data)) LiveTvTabPhase.Loading
        else LiveTvTabPhase.Refreshing(phase.data)
    is LiveTvTabPhase.Loading, is LiveTvTabPhase.Failed -> LiveTvTabPhase.Loading
}
