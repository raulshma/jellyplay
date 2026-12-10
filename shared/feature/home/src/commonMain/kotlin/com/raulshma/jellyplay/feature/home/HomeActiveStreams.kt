package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.data.repository.ActiveStreamsRepository
import com.raulshma.jellyplay.core.model.LiveSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/** The header Active Streams pill's poll cadence while the gate stays open. */
internal const val ACTIVE_STREAMS_POLL_MS: Long = 30_000L

/**
 * The active-streams controller — the one place the header pill's data
 * policy lives (the [HomePresenceChipsController] precedent: an internal,
 * VM-scoped feature class wired as a Koin factory, so the probe memory dies
 * with the home session). Owns the PROBE-ONCE capability gate over
 * [ActiveStreamsRepository.refresh] — the repository contract is "null on
 * the first read = endpoint unavailable (hide-forever probe at the
 * controller); later nulls just yield an empty tick" — plus the 30 s poll
 * cadence ([poll]).
 *
 * Declared behaviour fixes over the inline loop this replaces in the VM:
 *
 *  - Later-null → empty tick. Once the probe has succeeded, a null read
 *    yields [emptyList] for that tick (the pill hides for one emission) —
 *    the verdict survives and the next tick retries. The inline loop kept
 *    the stale sessions on a later null (`refresh()?.let { set }`), so a
 *    vanished endpoint left a ghost pill up indefinitely.
 *  - Probe-failure hide-forever per controller field. A failed first read
 *    flips [available] off and every later [refresh] for that user
 *    short-circuits BEFORE any network read — including after the gate
 *    closes and reopens. The inline loop re-probed on reopen because its
 *    probe key also read the (emptied-on-close) sink, contradicting its own
 *    "hide forever for this user" comment. Only a user switch re-arms the
 *    probe (the identity swap underneath the repository can change the
 *    answer).
 *  - No stale-user pill. The probe decision reads only this controller's
 *    own fields, never the VM's streams sink emptiness, so a previous
 *    user's sessions can neither pose as this user's probe result nor
 *    suppress this user's first read.
 */
internal class HomeActiveStreamsController(
    private val repository: ActiveStreamsRepository,
) {

    /** The user id the current probe verdict belongs to. */
    private var probedForUserId: String? = null

    /** True once this home session's first [refresh] probe answered. */
    private var probed = false

    /** The probe's verdict — false is hide-forever for this home session. */
    private var available = false

    /** Test-visible probe verdict: did the endpoint answer for this home session. */
    fun isAvailableForSession(): Boolean = available

    /**
     * The current live sessions for [userId]: probe-once gated (see the
     * class KDoc). A user switch re-arms the probe; a failed probe
     * short-circuits to empty before any network read; a later null after
     * a successful probe is an empty tick with the verdict intact.
     */
    suspend fun refresh(userId: String?): List<LiveSession> {
        // A user switch is a fresh home session for this controller's probe
        // memory: the endpoint capability can differ for the new identity,
        // so the probe re-arms.
        if (probedForUserId != userId) {
            probedForUserId = userId
            probed = false
            available = false
        }
        // The hide-forever short-circuit — BEFORE any network read: a failed
        // probe means the endpoint is never asked again this home session
        // (gate close/reopen included; only the user switch above re-arms).
        if (probed && !available) return emptyList()

        val result = repository.refresh()
        if (!probed) {
            probed = true
            available = result != null
        }
        // First read: the verdict above, result-or-empty. Later reads: a
        // null is just an empty tick — orEmpty, verdict untouched, the next
        // tick retries.
        return result.orEmpty()
    }

    /**
     * The live poll — the pill's cadence policy, moved here from the VM's
     * init so the loop and the probe policy it serves live in ONE class;
     * the VM only folds the gate flows together and supplies the write
     * sink. Bound off [scope] for the VM's lifetime through
     * [HomeFeatureGate] (the shared gate spine): per distinct
     * [ActiveStreamsGate] emission the parked loop is cancelled and
     * restarted — a user switch / going-offline re-polls immediately or
     * drops the loop, and the foreground leg's re-emission on re-entry
     * restarts with an immediate tick before the cadence resumes.
     *
     * One poll tick is this class's own [refresh] when the gate is fully
     * open (signed-in, online, foreground — no pref leg: the pill has no
     * opt-in flag) and an empty write otherwise (the pill hides); the tick
     * then holds [ACTIVE_STREAMS_POLL_MS] while the gate stays open. A
     * closed gate never probes.
     *
     * The streams land on [onStreams] — the VM's own streams-flow write
     * (the presence precedent: never a whole-state write per tick).
     */
    fun poll(
        scope: CoroutineScope,
        gate: Flow<ActiveStreamsGate>,
        onStreams: (List<LiveSession>) -> Unit,
    ) {
        HomeFeatureGate(scope, gate) { pollGate ->
            // The open gate spelled ONCE — the refresh guard and the parked-
            // loop break read the same predicate (a drift here would poll a
            // closed gate or fold the pill while still polling).
            fun ActiveStreamsGate.isOpen(): Boolean =
                userId != null && online && foreground
            while (true) {
                val streams = if (pollGate.isOpen()) refresh(pollGate.userId) else emptyList()
                onStreams(streams)
                if (!pollGate.isOpen()) break
                delay(ACTIVE_STREAMS_POLL_MS)
            }
        }
    }
}

/**
 * The poll gate — the signed-in user id (the probe's identity key), online
 * mode, and the app-foreground mirror (the cadence must not poll from a
 * backgrounded process). One value so the combine's
 * [kotlinx.coroutines.flow.distinctUntilChanged] compares all three
 * atomically. Lives beside the controller (not the VM) because
 * [HomeActiveStreamsController.poll] is what consumes it — the VM only
 * folds the gate's flows together.
 */
internal data class ActiveStreamsGate(
    val userId: String?,
    val online: Boolean,
    val foreground: Boolean,
)
