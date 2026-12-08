package com.raulshma.jellyplay.feature.shell.navigation

import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.feature.home.navigation.HomePlayOnRedirect
import com.raulshma.jellyplay.feature.library.random.RandomPickerRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The shell-supplied surface behind [appSections]: everything the shared
 * section graph needs that genuinely differs per shell — by source-set
 * availability (each shell reads its own audio core) or by state owner
 * (Android wires MainViewModel, desktop wires AuthRepository + stores).
 *
 * Its members are consumed by
 * disjoint sections, so each cohesive group is its own pre-assembled value
 * bundle — [home] for homeSection, [audio] for the music home cards (the
 * rememberShellAudioClicks output), [settings] for settingsSection, [admin]
 * for adminSection, [search] for searchSection — and [ShellAdminHooks]'s
 * reads stay lazy (admin refreshes don't
 * rebuild the graph). A constructor-arg bundle (the
 * HomeCallbacks / SettingsNavActions idiom), not an interface: shells build
 * it inside `remember` (through [rememberShellHost]), and the bundle fields
 * reference the shell's own locals without any member-name shadowing.
 */
class ShellHostHooks(
    /** homeSection's inputs — see [ShellHomeHooks]. */
    val home: ShellHomeHooks,
    /** The music home cards' push pair — see [ShellAudioClicks]. */
    val audio: ShellAudioClicks,
    /** settingsSection's logout + update check — see [ShellSettingsHooks]. */
    val settings: ShellSettingsHooks,
    /** adminSection's access gate — see [ShellAdminHooks]. */
    val admin: ShellAdminHooks,
    /** searchSection's prefill channel — see [ShellSearchHooks]. */
    val search: ShellSearchHooks,
    /** The Random Picker's request stream + header entry point — see [ShellRandomPickerHooks]. */
    val randomPicker: ShellRandomPickerHooks,
)

/**
 * The Library-Wide Random Picker's shell bundle. Unlike the other groups
 * nothing here differs per shell: the shared composition owns the request
 * stream ([rememberShellComposition]) and every shell composes ONE
 * library-feature `RandomPickerSheetHost` over it, so the shortcut action and
 * the header entry points reach the picker from every screen.
 *
 * @param requests the request stream the shell-rooted host collects — the
 *   shortcut surface's RANDOM_PICK arm (a direct pick) and [openPicker] both
 *   emit into it.
 * @param openPicker arms a sheet-open request — the Library / Home header
 *   entry points' path (configuration + Pick).
 */
data class ShellRandomPickerHooks(
    val requests: Flow<RandomPickerRequest>,
    val openPicker: () -> Unit,
)

/**
 * homeSection's hook bundle. A data class so the remember-key discipline of
 * [rememberShellHost] works on the WHOLE bundle: shells may build it fresh
 * per recomposition and still compare equal (all members remembered/stable),
 * while a mode flip changes [homeMode]'s value and rebuilds the hooks.
 *
 * @param homeMode Home's Video/Music mode. Android derives it from
 *   MainViewModel's persisted preferences; desktop from HomeDiscoveryStore —
 *   same persisted pref either way. A mode flip rebuilds the hooks.
 * @param onHomeModeChange the persistence callback — pass a remembered
 *   reference (Android remembers the model's method reference; desktop the
 *   session controller's).
 * @param playOnRedirect homeSection's Play-On redirect — the "remote session
 *   is the current player" cast surface behind the HomePlayOnRedirect seam.
 *   Only the Android shell has a cast strategy to adapt; shells without one
 *   keep null (no redirect offered).
 * @param surpriseRequests homeSection's "Surprise Me" signal flow, armed from
 *   the Android launcher-shortcut intent and the desktop's own Surprise Me
 *   shell action. Shells without the seam pass
 *   [kotlinx.coroutines.flow.emptyFlow] (an identity-stable singleton).
 * @param shortcutActions the shell's shortcut-action execution surface
 *   ([ShortcutActionSurface]) — the ONE dispatcher for the header shortcut
 *   actions (Surprise Me / Random Pick / Play On / offline toggle) behind
 *   every action surface: the home dock's header pills, the Android overflow
 *   menu's action fold, and — through [ShortcutActionSurface.supportedActions] —
 *   the shortcuts-customize editor's picker. Required, with no default: a shell
 *   that cannot run an action arms the surface accordingly (null arm) instead
 *   of passing a silent no-op lambda — a shell must never make a pinned
 *   action click do nothing.
 */
data class ShellHomeHooks(
    val homeMode: HomeMode,
    val onHomeModeChange: (HomeMode) -> Unit,
    val playOnRedirect: HomePlayOnRedirect?,
    val surpriseRequests: Flow<Unit>,
    val shortcutActions: ShortcutActionSurface,
)

/**
 * adminSection's access-gate bundle: the two LAZY reads (built by the shared
 * rememberShellAdminGate — admin refreshes re-compose entries through them
 * without rebuilding the hooks or either section graph) plus the refresh arm,
 * which stays per shell (each wraps its own session owner: Android
 * MainViewModel, desktop the shared ShellSessionController).
 */
data class ShellAdminHooks(
    val isAdmin: () -> Boolean,
    val isRefreshingAdmin: () -> Boolean,
    val onRefreshAdmin: () -> Unit,
)

/**
 * settingsSection's hook bundle.
 *
 * @param onLogout logout (revoke=true also revokes the server session).
 *   Android: SessionCoordinator; desktop: AuthRepository.
 * @param onCheckForUpdates the About-row update check. Android: the
 *   flavor-bound AppUpdateCoordinator's manual check; desktop:
 *   AppUpdateRepository + shell snackbar (no self-update on desktop).
 * @param selfUpdateSupported whether the shell can self-update at all.
 *   `false` on fdroid — hides the Settings → About update rows (auto-check /
 *   auto-download toggles, the manual check row, and the dismiss-period row);
 *   `true` (the default) everywhere self-update exists. Desktop never binds a
 *   `false`, so its call sites compile and behave unchanged.
 */
data class ShellSettingsHooks(
    val onLogout: (Boolean) -> Unit,
    val onCheckForUpdates: () -> Unit,
    val selfUpdateSupported: Boolean = true,
)

/**
 * searchSection's prefill bundle: the pending-query channel the shell arms
 * (Android: launcher-shortcut/shared-text intents), which SearchScreen fires
 * as a search and then clears through [onConsumeSearchQuery]. The query flow
 * is a StateFlow on purpose — the armed value must survive until the search
 * screen consumes it. Shells without a prefill source keep a never-armed
 * MutableStateFlow(null).
 */
data class ShellSearchHooks(
    val pendingSearchQuery: StateFlow<String?>,
    val onConsumeSearchQuery: () -> Unit,
)
