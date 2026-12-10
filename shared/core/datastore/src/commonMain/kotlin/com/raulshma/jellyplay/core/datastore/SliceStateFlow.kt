package com.raulshma.jellyplay.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The ONE corrupt-read arm for preference stores, replacing the three drifted
 * `.catch` spellings the hand-copied read chains had accumulated. A failed
 * `data` read degrades to [emptyPreferences] — i.e. every downstream read
 * projection sees the all-defaults snapshot and keeps its per-key
 * clamping / derivation semantics on the degraded path too.
 *
 * **Declared policy:** a corrupt read never throws at collectors, never
 * silently skips the read projection, and never leaves a store frozen at its
 * `stateIn` seed (the former `.catch { _ -> emptyPreferences() }` spelling
 * coerced the lambda value to `Unit`, so the flow completed empty and the
 * eager StateFlow froze at its seed without the projection ever running).
 * The degraded upstream stays quiescent after the failure — one
 * defaults-shaped emission, no retry storm, no completion of StateFlow
 * subscribers.
 */
internal fun DataStore<Preferences>.dataDegradingToDefaults(): Flow<Preferences> =
    data.catch { _ -> emit(emptyPreferences()) }

/**
 * The ONE read chassis for preference stores: eagerly-shared [StateFlow] of a
 * store's slice, replacing the per-store
 * `data.catch{…}.map{read}.distinctUntilChanged().stateIn(Eagerly, seed)`
 * hand copies (sharing policy was `Eagerly` at every site; the seed is always
 * the slice's defaults).
 *
 * The corrupt-read policy is [dataDegradingToDefaults]'s: a failed read
 * degrades to the all-defaults snapshot run through the same [read]
 * projection. Callers pass the slice projection they already own — the
 * chassis owns only the catch semantics and the sharing shape.
 */
internal fun <T> DataStore<Preferences>.sliceStateFlow(
    scope: CoroutineScope,
    seed: T,
    read: (Preferences) -> T,
): StateFlow<T> = dataDegradingToDefaults()
    .map(read)
    .distinctUntilChanged()
    .stateIn(scope, SharingStarted.Eagerly, seed)

/**
 * The ONE publisher of per-user parse-cache readers, replacing the CAS loop
 * hand-copied in the only two per-user stores (`HomeDiscoveryStore`,
 * `ShortcutsStore`). A reader is reused across emissions for the same user
 * (its parse caches are the point) and recreated on user switch, so one user
 * can never be served another user's cached parse. Publishing through the
 * atomic reference makes the check-then-set atomic: concurrent callers for
 * the same user converge on ONE reader instead of racing to publish (a lost
 * race merely creates then discards an unused reader — never a cross-user
 * read). The cache holds exactly one `(userId, reader)` pair, so switching
 * away and back creates a fresh reader for the returning user.
 *
 * **Declaration-order discipline (load-bearing):** a store MUST declare its
 * cache BEFORE any eager flow built on it (see [perUserSliceStateFlow]).
 * Property initialization runs in declaration order, and the eager
 * collector's first emission can reach [readerFor] on a dispatcher worker
 * while the constructor is still running — a cache declared after the flow
 * reads null there (the launch-time NPE this ordering closes).
 */
@OptIn(ExperimentalAtomicApi::class)
internal class PerUserReaderCache<R>(
    private val create: (String) -> R,
) {
    /** The (userId, reader) pair [readerFor] publishes through a CAS. */
    private val readerByUser = AtomicReference<Pair<String, R>?>(null)

    /** The parse-cache-aware reader for [userId] — see the class KDoc. */
    fun readerFor(userId: String): R {
        while (true) {
            val current = readerByUser.load()
            current?.let { (id, reader) -> if (id == userId) return reader }
            val next = create(userId)
            if (readerByUser.compareAndSet(current, userId to next)) return next
        }
    }
}

/**
 * The per-user twin of [sliceStateFlow]: the ONE combine chassis for
 * per-user stores, replacing the `combine(activeUserId, sharedPrefs) {…}`
 * hand copies in `HomeDiscoveryStore` / `ShortcutsStore` (identical at both
 * sites: blank-filtered active user, degraded prefs, `distinctUntilChanged`,
 * `Eagerly`, seed = the slice's defaults).
 *
 * Pre-login (null or blank [activeUserId]) no namespace exists yet — the
 * flow serves [seed] and reads nothing, and the read projection runs only
 * through the [readers] reader for the active user, so a user switch can
 * never serve another user's cached parse. The corrupt-read policy is
 * [dataDegradingToDefaults]'s, as in [sliceStateFlow]. Callers must declare
 * [readers] BEFORE the flow field that consumes it — see
 * [PerUserReaderCache]'s declaration-order discipline.
 */
internal fun <R, T> DataStore<Preferences>.perUserSliceStateFlow(
    scope: CoroutineScope,
    seed: T,
    readers: PerUserReaderCache<R>,
    activeUserId: Flow<String?>,
    read: (R, Preferences) -> T,
): StateFlow<T> = combine(
    activeUserId,
    dataDegradingToDefaults(),
) { userId, prefs ->
    val uid = userId?.takeIf { it.isNotBlank() }
    // Pre-login: no namespace exists yet — serve the default slice and read
    // nothing. (Migrations run from store init collectors, not here, so the
    // read projection stays side-effect free.)
    if (uid == null) seed else read(readers.readerFor(uid), prefs)
}
    .distinctUntilChanged()
    .stateIn(scope, SharingStarted.Eagerly, seed)

/**
 * The snapshot twin of [perUserSliceStateFlow]: ONE-TIME read of [prefs]
 * resolved against its embedded active user (via [activeUserIdIn] — passed
 * in as a lambda so this chassis stays decoupled from the identity store),
 * replacing the `read(prefs)` wrappers hand-copied in the per-user stores.
 * No embedded user (pre-login) serves [default] and reads nothing; otherwise
 * the [read] projection runs through the [PerUserReaderCache] reader for
 * that user — the same reader the eager flow uses.
 */
internal fun <R, T> PerUserReaderCache<R>.perUserRead(
    prefs: Preferences,
    activeUserIdIn: (Preferences) -> String?,
    default: T,
    read: (R, Preferences) -> T,
): T {
    val uid = activeUserIdIn(prefs) ?: return default
    return read(readerFor(uid), prefs)
}
