package com.raulshma.jellyplay.feature.shell.navigation

import androidx.compose.runtime.remember
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.feature.admin.navigation.adminSection
import com.raulshma.jellyplay.feature.arrqueue.navigation.arrQueueSection
import com.raulshma.jellyplay.feature.auth.navigation.authSection
import com.raulshma.jellyplay.feature.calendar.navigation.calendarSection
import com.raulshma.jellyplay.feature.details.navigation.detailsSection
import com.raulshma.jellyplay.feature.downloads.navigation.downloadsSection
import com.raulshma.jellyplay.feature.editor.navigation.editorSection
import com.raulshma.jellyplay.feature.home.navigation.homeSection
import com.raulshma.jellyplay.feature.insights.navigation.insightsSection
import com.raulshma.jellyplay.feature.library.navigation.librarySection
import com.raulshma.jellyplay.feature.livetv.navigation.liveTvSection
import com.raulshma.jellyplay.feature.locallibrary.navigation.localLibrarySection
import com.raulshma.jellyplay.feature.music.musichome.MusicHomeScreen
import com.raulshma.jellyplay.feature.music.musichome.MusicNavActions
import com.raulshma.jellyplay.feature.music.navigation.musicSection
import com.raulshma.jellyplay.feature.newsletter.navigation.newsletterSection
import com.raulshma.jellyplay.feature.onboarding.navigation.onboardingSection
import com.raulshma.jellyplay.feature.photos.navigation.photosSection
import com.raulshma.jellyplay.feature.player.audio.navigation.audioPlayerSection
import com.raulshma.jellyplay.feature.book.navigation.bookReaderSection
import com.raulshma.jellyplay.feature.requests.navigation.requestsSection
import com.raulshma.jellyplay.feature.search.navigation.searchSection
import com.raulshma.jellyplay.feature.settings.navigation.settingsSection
import com.raulshma.jellyplay.feature.shortcuts.navigation.shortcutsSection
import com.raulshma.jellyplay.feature.syncplay.navigation.syncPlaySection

/**
 * The canonical shared section graph: the ~20 commonMain `*Section` builders
 * (JellyPlayApp's entryProvider and DesktopAppRoot's both render this),
 * registered ONCE here. (nav3 resolves entries by key, so registration order
 * is not routing behaviour.)
 *
 * Shell-supplied inputs flow through [ShellHostHooks]; the MusicHomeScreen
 * wiring lives here because its seven navigate actions are identical per
 * shell, while the two audio-source actions come from the host. Routes that
 * cannot be registered from commonMain — the androidMain-only
 * livePlayerSection/subtitleTesterSection builders, the Android shell's
 * inline PlayOnCompanion entry, the desktop's conditional VideoPlayer entry —
 * stay in their shells and flow through [shellEntryProvider]'s
 * [ShellSections.extraSections] slot, so the ledger still sees them.
 */
fun EntryProviderScope<NavKey>.appSections(
    navigator: Navigator,
    host: ShellHostHooks,
) {
    homeSection(
        navigator = navigator,
        homeMode = host.home.homeMode,
        onModeChange = host.home.onHomeModeChange,
        playOnStrategy = host.home.playOnRedirect,
        surpriseRequests = host.home.surpriseRequests,
        // The home dock's action pills dispatch through the shell's execution
        // surface; the home module's `onShortcutAction` lambda keeps its
        // `(ShortcutAction) -> Unit` shape.
        onShortcutAction = host.home.shortcutActions::execute,
        onOpenRandomPicker = host.randomPicker.openPicker,
        musicContent = {
            // Build the facade once per navigator/host lifetime so the music
            // subtree sees a single stable MusicNavActions instance (treated
            // as @Immutable by the Compose compiler) instead of fresh lambda
            // allocations on every recomposition — the same deal as
            // homeSection's HomeCallbacks above.
            val navActions = remember(navigator, host) {
                MusicNavActions(
                    onItemClick = { itemId -> navigator.navigate(Route.MediaDetail(itemId)) },
                    onAlbumClick = { albumId -> navigator.navigate(Route.AlbumDetail(albumId)) },
                    onArtistClick = { artistId -> navigator.navigate(Route.ArtistDetail(artistId)) },
                    onArtistsClick = { navigator.navigate(Route.Artists) },
                    onAlbumsClick = { navigator.navigate(Route.Albums) },
                    onTracksClick = { navigator.navigate(Route.Tracks) },
                    onGenresClick = { navigator.navigate(Route.Genres) },
                    onPlaylistsClick = { navigator.navigate(Route.Playlists) },
                    onNowPlayingClick = host.audio.onNowPlayingClick,
                    onAmbientClick = host.audio.onAmbientClick,
                )
            }
            MusicHomeScreen(navActions = navActions)
        },
    )
    // The Library header's Random Picker entry opens the shell-rooted picker
    // sheet (the request stream the shared composition owns — the shortcut
    // action reaches the same host from every screen).
    librarySection(navigator, onOpenRandomPicker = host.randomPicker.openPicker)
    // The photo suite's Route.PhotoAlbum/Route.PhotoViewer entries
    // (feature/photos).
    photosSection(navigator)
    searchSection(
        navigator = navigator,
        pendingSearchQuery = host.search.pendingSearchQuery,
        onConsumeSearchQuery = host.search.onConsumeSearchQuery,
    )
    liveTvSection(navigator)
    detailsSection(navigator)
    editorSection(navigator)
    audioPlayerSection(navigator)
    bookReaderSection(navigator)
    downloadsSection(navigator)
    localLibrarySection(
        navigator = navigator,
        onOpenReadingStats = { navigator.navigate(Route.ReadingStats) },
    )
    authSection(navigator, onAuthenticated = { navigator.goBack() })
    settingsSection(
        navigator = navigator,
        onLogout = host.settings.onLogout,
        onSetupWizard = { navigator.navigate(Route.Onboarding) },
        onCheckForUpdates = host.settings.onCheckForUpdates,
        selfUpdateSupported = host.settings.selfUpdateSupported,
    )
    adminSection(
        navigator = navigator,
        isAdmin = host.admin.isAdmin,
        isRefreshingAdmin = host.admin.isRefreshingAdmin,
        onRefreshAdmin = host.admin.onRefreshAdmin,
    )
    musicSection(navigator)
    syncPlaySection(navigator)
    onboardingSection { navigator.goBack() }
    newsletterSection(navigator)
    insightsSection(navigator)
    requestsSection(navigator)
    arrQueueSection(navigator)
    calendarSection(navigator)
    // The editor's target picker filters its action rows to the shell's
    // supported actions (ShortcutActionSurface.supportedActions) — an action
    // this shell cannot execute is never offered for pinning.
    shortcutsSection(
        navigator = navigator,
        supportedActions = host.home.shortcutActions.supportedActions,
    )
    // N.B. the shortcut surface's RANDOM_PICK arm is armed by the shared
    // composition for every shell (nothing per shell to decide), so the
    // Random Pick action is offered on Android and desktop alike.
}

/**
 * What a shell consumes from [shellEntryProvider]: the entry provider the
 * shell's NavDisplay renders with, and the [ShellSectionRegistry] ledger over
 * the same graph.
 */
class ShellSections(
    val entryProvider: (NavKey) -> NavEntry<NavKey>,
    val registry: ShellSectionRegistry,
)

/**
 * Builds the shared shell graph in one call: [appSections] plus the shell's
 * own [extraSections], behind the sentinel fallback the registry ledger
 * distinguishes. Shells remember the result and pass `entryProvider` to
 * NavDisplay; a dead-end guard consults the registry.
 *
 * The default fallback only ever sees keys the guard should have swallowed
 * (shells without a guard register everything they push); it returns a
 * content-less [NavEntry] rather than nav3's throwing default so a stray
 * unregistered key renders blank instead of crashing the composition.
 */
fun shellEntryProvider(
    navigator: Navigator,
    host: ShellHostHooks,
    registry: ShellSectionRegistry = ShellSectionRegistry(),
    extraSections: EntryProviderScope<NavKey>.() -> Unit = {},
): ShellSections {
    val resolve: (NavKey) -> NavEntry<NavKey> = entryProvider(
        fallback = { key ->
            NavEntry(key, UnregisteredEntryContentKey, emptyMap<String, Any>(), {})
        },
    ) {
        appSections(navigator, host)
        extraSections()
    }
    registry.attach(resolve)
    return ShellSections(resolve, registry)
}
