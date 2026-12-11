package com.raulshma.jellyplay.feature.livetv.programs

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.model.LiveTvProgram
import com.raulshma.jellyplay.core.model.ProgramFilters
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import com.raulshma.jellyplay.feature.livetv.LIVE_TV_STALENESS_INTERVAL_MS
import com.raulshma.jellyplay.feature.livetv.components.LiveTvTabPhase
import com.raulshma.jellyplay.feature.livetv.components.RecordActions
import com.raulshma.jellyplay.feature.livetv.components.RecordDialogState
import com.raulshma.jellyplay.feature.livetv.components.RecordOutcome
import com.raulshma.jellyplay.feature.livetv.components.payloadOrEmpty
import com.raulshma.jellyplay.feature.livetv.components.payloadOrNull
import com.raulshma.jellyplay.feature.livetv.generated.resources.Res
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_load_programs
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_error_record
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_kids
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_movies
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_news
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_on_now
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_shows
import com.raulshma.jellyplay.feature.livetv.generated.resources.livetv_programs_sports
import org.jetbrains.compose.resources.StringResource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.concurrent.Volatile

/** A titled horizontal row of programs (mirrors jellyfin-web `getProgramSections`). */
@Immutable
data class ProgramRow(
    /** Stable per-section id ("on-now", "shows", …) — the LazyColumn key. */
    val id: String,
    /** The section title, resolved at render ([org.jetbrains.compose.resources.stringResource]). */
    val titleRes: StringResource,
    val programs: List<LiveTvProgram>,
)

/**
 * The Programs tab's load state as ONE sealed phase ([LiveTvTabPhase]) — the
 * former `rows/isLoading/refreshing/error` soup (idle default: Loaded over
 * an empty list, preserved). [recordDialog] is the orthogonal record-flow
 * machine, deliberately outside the load phase.
 */
@Immutable
data class ProgramsUiState(
    val phase: LiveTvTabPhase<List<ProgramRow>> = LiveTvTabPhase.Loaded(emptyList()),
    val recordDialog: RecordDialogState = RecordDialogState.Idle,
) {
    /**
     * The stale-rows projection the fetch body's throttled branch reads
     * (`_uiState.value.rows`, kept verbatim — the per-leg `getOrDefault`
     * degradation inside the fetch is unmoved by this migration). Derived
     * from [phase], never state of its own.
     */
    val rows: List<ProgramRow> get() = phase.payloadOrEmpty(emptyList())
}

/**
 * Drives the Programs tab — six category rows fetched in parallel from
 * `GET /LiveTv/Programs/Recommended`, exactly matching jellyfin-web's
 * `livetvsuggested.js` reload(): On Now (isAiring), then Shows/Movies/Sports/
 * Kids/News (hasAired=false + the category flag). Implements jellyfin-web's
 * 5-minute full-render throttle: a re-entry within
 * [LIVE_TV_STALENESS_INTERVAL_MS] only refreshes the "On Now" row.
 */
class ProgramsViewModel(
    private val mediaRepository: LiveTvApiClient,
    private val imageUrlProvider: ImageUrlProvider,
    private val timeSource: EpochMillisSource,
) : JellyPlayViewModel() {

    private val _uiState = stateFlow(ProgramsUiState())
    val uiState get() = _uiState.flow

    /**
     * The shared record choreography ([RecordActions]); this tab's adaptation
     * maps the outcome onto the dialog in [ProgramsUiState] and re-runs [load]
     * after a success so timer badges reflect the server state.
     */
    private val recordActions = RecordActions(mediaRepository, scope) { outcome ->
        _uiState.update {
            it.copy(
                recordDialog = when (outcome) {
                    is RecordOutcome.Requesting -> RecordDialogState.Requesting
                    is RecordOutcome.Success -> RecordDialogState.Success()
                    is RecordOutcome.Error -> RecordDialogState.Error(UiMessage.of(outcome.message, Res.string.livetv_error_record))
                    RecordOutcome.Idle -> it.recordDialog
                },
            )
        }
        if (outcome is RecordOutcome.Success) load()
    }

    @Volatile private var lastFullRender: Long = 0L

    init { load() }

    fun load() {
        launch {
            val now = timeSource.nowEpochMillis()
            val fullRender = now - lastFullRender > LIVE_TV_STALENESS_INTERVAL_MS
            loadInto(
                start = {
                    // The load flavour picks the phase arm over the stale
                    // rows: a full render over an EMPTY tab is Loading (the
                    // spinner rung, as the former isLoading raise rendered);
                    // anything carrying rows — a full render over live rows
                    // (the former isLoading raise was gated on emptiness by
                    // the ladder, so the content rung showed either way) and
                    // every throttled re-entry — is Refreshing(rows), stale
                    // visible underneath. Routing a rows-carrying reload to
                    // Loading would blank the tab behind the spinner.
                    _uiState.update { state ->
                        val stale = state.phase.payloadOrEmpty(emptyList())
                        state.copy(
                            phase = if (fullRender && stale.isEmpty()) LiveTvTabPhase.Loading
                            else LiveTvTabPhase.Refreshing(stale),
                        )
                    }
                },
                fetch = {
                    // Sanctioned cancellation-aware wrapper (the old body's
                    // catch (e: Exception) also swallowed
                    // CancellationException): cancellation now propagates
                    // instead of settling into the error arm.
                    runCatchingRethrowingCancellation {
                        coroutineScope {
                            val onNow = async {
                                mediaRepository.getRecommendedPrograms(
                                    ProgramFilters(isAiring = true),
                                    limit = ON_NOW_LIMIT,
                                )
                            }
                            val rows = if (fullRender) {
                                val shows = async {
                                    mediaRepository.getRecommendedPrograms(
                                        ProgramFilters(hasAired = false, isSeries = true, isMovie = false, isNews = false, isKids = false, isSports = false), limit = ROW_LIMIT)
                                }
                                val movies = async {
                                    mediaRepository.getRecommendedPrograms(
                                        ProgramFilters(hasAired = false, isMovie = true), limit = ROW_LIMIT)
                                }
                                val sports = async {
                                    mediaRepository.getRecommendedPrograms(
                                        ProgramFilters(hasAired = false, isSports = true), limit = ROW_LIMIT)
                                }
                                val kids = async {
                                    mediaRepository.getRecommendedPrograms(
                                        ProgramFilters(hasAired = false, isKids = true), limit = ROW_LIMIT)
                                }
                                val news = async {
                                    mediaRepository.getRecommendedPrograms(
                                        ProgramFilters(hasAired = false, isNews = true), limit = ROW_LIMIT)
                                }
                                buildRows(
                                    onNow = onNow.await().getOrDefault(emptyList()),
                                    shows = shows.await().getOrDefault(emptyList()),
                                    movies = movies.await().getOrDefault(emptyList()),
                                    sports = sports.await().getOrDefault(emptyList()),
                                    kids = kids.await().getOrDefault(emptyList()),
                                    news = news.await().getOrDefault(emptyList()),
                                )
                            } else {
                                // Throttled path: only refresh On Now, keep the rest.
                                val existing = _uiState.value.rows
                                val refreshedOnNow = onNow.await().getOrDefault(emptyList())
                                if (existing.isEmpty()) {
                                    listOf(ProgramRow("on-now", Res.string.livetv_programs_on_now, refreshedOnNow))
                                } else {
                                    existing.toMutableList().also {
                                        it[0] = ProgramRow("on-now", Res.string.livetv_programs_on_now, refreshedOnNow)
                                    }
                                }
                            }
                            lastFullRender = now
                            rows
                        }
                    }
                },
                onSuccess = { rows ->
                    _uiState.update { it.copy(phase = LiveTvTabPhase.Loaded(rows)) }
                },
                onFailure = { e ->
                    // Former arm kept the rows beside the error (both flags
                    // cleared): over non-empty rows the error never rendered,
                    // so settle Loaded(stale) silently; over an empty tab,
                    // Failed. (Reachable only when the fetch body itself
                    // throws — the per-leg failures degrade inside it.)
                    _uiState.update { state ->
                        val stale = state.phase.payloadOrNull
                        state.copy(
                            phase = if (!stale.isNullOrEmpty()) LiveTvTabPhase.Loaded(stale)
                            else LiveTvTabPhase.Failed(UiMessage.of(e, Res.string.livetv_error_load_programs)),
                        )
                    }
                },
            )
        }
    }

    private fun buildRows(
        onNow: List<LiveTvProgram>,
        shows: List<LiveTvProgram>,
        movies: List<LiveTvProgram>,
        sports: List<LiveTvProgram>,
        kids: List<LiveTvProgram>,
        news: List<LiveTvProgram>,
    ): List<ProgramRow> = buildList {
        if (onNow.isNotEmpty()) add(ProgramRow("on-now", Res.string.livetv_programs_on_now, onNow))
        if (shows.isNotEmpty()) add(ProgramRow("shows", Res.string.livetv_programs_shows, shows))
        if (movies.isNotEmpty()) add(ProgramRow("movies", Res.string.livetv_programs_movies, movies))
        if (sports.isNotEmpty()) add(ProgramRow("sports", Res.string.livetv_programs_sports, sports))
        if (kids.isNotEmpty()) add(ProgramRow("kids", Res.string.livetv_programs_kids, kids))
        if (news.isNotEmpty()) add(ProgramRow("news", Res.string.livetv_programs_news, news))
    }

    fun getImageUrl(itemId: String, imageTag: String?): String =
        imageUrlProvider.getImageUrlOrNull(itemId, imageTag)

    // ── Recording flow (shared RecordDialog, choreography in RecordActions) ──
    fun requestRecord(program: LiveTvProgram) {
        _uiState.update { it.copy(recordDialog = RecordDialogState.AwaitingChoice(program)) }
    }

    fun recordOnce(program: LiveTvProgram) = recordActions.recordOnce(program)

    fun recordSeries(program: LiveTvProgram) = recordActions.recordSeries(program)

    fun cancelTimer(program: LiveTvProgram) {
        if (!recordActions.cancelTimer(program)) dismissRecordDialog()
    }

    fun cancelSeries(program: LiveTvProgram) {
        if (!recordActions.cancelSeries(program)) dismissRecordDialog()
    }

    fun dismissRecordDialog() {
        _uiState.update { it.copy(recordDialog = RecordDialogState.Idle) }
    }

    companion object {
        private const val ON_NOW_LIMIT = 24
        private const val ROW_LIMIT = 12
    }
}
