package com.raulshma.jellyplay.shell

import com.raulshma.jellyplay.core.data.playback.ShellAudioSurface
import com.raulshma.jellyplay.core.data.remote.RemoteControlReceiver
import com.raulshma.jellyplay.core.data.remote.RemoteNavigationBridge
import com.raulshma.jellyplay.core.model.NetworkStatus
import com.raulshma.jellyplay.core.ui.message.UserMessageBus
import kotlinx.coroutines.flow.StateFlow

/**
 * Cross-cutting shell services the shell host (MainActivity) injects and
 * hands to [com.raulshma.jellyplay.navigation.JellyPlayApp] as one bundle,
 * instead of parameters that always travel together down to MainContent.
 * Pure parameter aggregation — each service stays owned by its provider; the
 * ViewModel-owned signals stay on [com.raulshma.jellyplay.MainViewModel].
 *
 * The bundle is the composition's ONE coordinator resolution path: the three
 * shell coordinators ([sessionCoordinatorLazy] / [updateCoordinatorLazy] /
 * [syncPlayOpenCoordinatorLazy]) used to be re-resolved a second time as
 * MainActivity lazy fields and threaded as three explicit parameters through
 * JellyPlayApp → MainContent; both copies are gone — MainViewModel keeps its
 * constructor injection ONLY for the startup side effects (start-on-scope),
 * and every composition consumer reads the same Koin singles here.
 *
 * Every field is a lazy provider, not just
 * [audioPlaybackManagerLazy]. The former eager fields forced MainActivity's
 * onCreate to construct NetworkMonitor (whose constructor
 * registers a connectivity callback) and the remote-control objects on the
 * critical path just to bundle them here; the consumers in JellyPlayApp
 * resolve each provider at its first real use — the network
 * status flow inside its composition branch, the remote-control pair
 * inside their post-frame collection effects — so none of that construction
 * gates onCreate (and the auth/onboarding branches skip NetworkMonitor and
 * the remote-control objects entirely, the same deferral
 * [audioPlaybackManagerLazy] always had for the playback engine). The
 * coordinator trio keeps the same discipline: building MainViewModel already
 * forces these singles to exist, and the first `.value` fires inside the
 * composition (the splash gate reads the session coordinator's restore flag),
 * exactly where the deleted threading parameters resolved.
 *
 * [userMessageBusLazy] rides the bundle too: the app-wide bus the shell
 * publishes through [com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus]
 * used to be resolved INLINE in JellyPlayApp via
 * `KoinPlatform.getKoin()!!.get<...>()` — a second, composition-side service
 * locator beside the bundle's single-resolution-path contract. It now
 * resolves like every other member (MainActivity owns the Koin lookup, the
 * composition reads the provider).
 *
 * @param keyDispatcher the activity's key-event synthesis seam:
 *   feeds one Android keycode through the activity's key dispatch (down +
 *   up) and reports whether anything consumed it. The remote navigation
 *   ladder (MoveFocus/InvokeSelect/OpenContextMenu) drives Compose's
 *   existing D-pad handling through it — no focus plumbing of our own.
 *   Eager (not lazy): it closes over the activity's window, which exists
 *   for the whole of onCreate.
 */
class ShellInfra(
    val networkStatusLazy: Lazy<StateFlow<NetworkStatus>>,
    /** The active connection's metered flag — the data-saver row's metered signal. */
    val networkMeteredLazy: Lazy<StateFlow<Boolean>>,
    val audioPlaybackManagerLazy: Lazy<ShellAudioSurface>,
    val remoteNavigationBridgeLazy: Lazy<RemoteNavigationBridge>,
    val remoteControlReceiverLazy: Lazy<RemoteControlReceiver>,
    val sessionCoordinatorLazy: Lazy<SessionCoordinator>,
    // The self-update seam is flavor-bound (store: the GitHub-release
    // UpdateCoordinator; fdroid: a permanently-idle noop) — consumers type
    // against AppUpdateCoordinator.
    val updateCoordinatorLazy: Lazy<AppUpdateCoordinator>,
    val syncPlayOpenCoordinatorLazy: Lazy<SyncPlayOpenCoordinator>,
    val whatsNewCoordinatorLazy: Lazy<WhatsNewCoordinator>,
    // Cold-start session restoration: the player-video controller single —
    // resolved in the AUTHENTICATED branch only (MainContent's prompt host),
    // so the resume fetch never runs for auth/onboarding sessions.
    val sessionRestorationControllerLazy: Lazy<com.raulshma.jellyplay.feature.player.video.session.SessionRestorationController>,
    // Whether the LAUNCH intent classified to an explicit destination (the
    // IncomingIntentRequest fold run in onCreate, before this bundle is built):
    // the cold-start restoration's skip signal — an explicit destination is
    // never hijacked by a "resume last watched?" prompt. Eager like
    // [keyDispatcher]: a launch fact, not a Koin service.
    val launchedWithExplicitDestination: Boolean,
    val userMessageBusLazy: Lazy<UserMessageBus>,
    val externalPlayerReportsLazy: Lazy<com.raulshma.jellyplay.navigation.playbackhost.ExternalPlayerReports>,
    val localLibraryRepositoryLazy: Lazy<com.raulshma.jellyplay.core.data.local.LocalLibraryRepository>,
    val keyDispatcher: (Int) -> Boolean,
)
