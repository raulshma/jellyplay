package com.raulshma.jellyplay.feature.shell.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import com.raulshma.jellyplay.core.designsystem.theme.LocalPerformanceConfig
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.ui.animation.NavDirection
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.resolveNavTransition
import com.raulshma.jellyplay.core.ui.message.LocalUserMessageBus
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.rememberNavigationState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.auth.navigation.authSection
import com.raulshma.jellyplay.feature.book.navigation.bookReaderSection
import com.raulshma.jellyplay.feature.insights.reading.ReadingStatsScreen
import com.raulshma.jellyplay.feature.locallibrary.navigation.localLibrarySection
import com.raulshma.jellyplay.feature.settings.RestoreWizardScreen

/**
 * The signed-out half of the shell session gate, SHARED by both shells —
 * one composable beside the rest of the shared shell wiring ([appSections],
 * [ShellHostHooks]). One top-level route, [Route.ServerList], with
 * authSection's five entries
 * (ServerList/AddServer/Login/QuickConnect/UserSelection) stacked on it, plus
 * [Route.RestoreWizard] — the ServerList's restore-from-backup affordances
 * open the settings wizard here so a fresh install can restore a backup
 * before any sign-in.
 *
 * The seed is deliberately ServerList, NOT a Login prefilled with the last
 * server address: landing on the picker is strictly stronger for the common
 * home-server case (server card → user card → in, no password), and an
 * in-memory currentServer prefill would be null in every
 * state this host composes in — boot after a signed-out shutdown
 * (restoreSession published nothing) and after a mid-session logout
 * (disconnect publishes the null pair).
 *
 * Success needs no callback wiring of its own: [onAuthenticated] defaults to
 * a no-op — the caller's isAuthenticated
 * observer flips, its session gate swaps this host out for the signed-in
 * shell, and the flip disposes the stack. (A signed-in shell's own
 * authSection registration passes goBack instead, because there the section
 * only manages servers while the shell stays composed.) Sign-out is the
 * mirror image: the observer swaps this host back in, freshly seeded.
 *
 * [content] is the per-shell frame around the display: the default renders
 * the [NavDisplay] bare (Android), while desktop passes its Esc / Alt+Left
 * back-key [androidx.compose.ui.input.key.onPreviewKeyEvent] chrome, which
 * needs the [Navigator] and the live stack depth that live inside the host.
 * [savedStateConfiguration] stays a parameter because the saved-state
 * serializer seam is genuinely platform-specific (see
 * rememberNavigationState): Android must pass null (routing through the
 * reflection overload), desktop passes its Route-serializer
 * configuration.
 *
 * Session policy is NOT shared here: each shell's gate decides
 * when this host composes, and the host is UI seeding only.
 *
 * @param savedStateConfiguration `null` on Android; desktop passes its
 *   NavKey-polymorphic serializer configuration.
 * @param onAuthenticated empty in both shells today (see above).
 * @param supportsPredictivePop phone passes true (the predictive-pop
 *   scrub); desktop passes false (Esc/Alt+Left commit, decision 16). TV
 *   tempers regardless via `LocalTvMode` (decision 15).
 * @param content `(navigator, backStackDepth, display) -> Unit` — compose
 *   [NavDisplay]-provided `display` inside any per-shell chrome.
 */
@Composable
fun SignedOutAuthHost(
    modifier: Modifier = Modifier,
    savedStateConfiguration: SavedStateConfiguration? = null,
    onAuthenticated: () -> Unit = {},
    // Phone supports the predictive-pop scrub; desktop commits back
    // (Esc/Alt+Left, ADR-0025 decision 16) and passes false. TV tempers
    // regardless (decision 15, read from LocalTvMode below).
    supportsPredictivePop: Boolean = true,
    content: @Composable (navigator: Navigator, backStackDepth: () -> Int, display: @Composable () -> Unit) -> Unit =
        { _, _, display -> display() },
) {
    val navigationState = rememberNavigationState(
        startRoute = Route.ServerList,
        topLevelRoutes = setOf(Route.ServerList),
        savedStateConfiguration = savedStateConfiguration,
    )
    val navigator = Navigator(navigationState)
    val backStack = checkNotNull(navigationState.backStacks[Route.ServerList]) {
        "no signed-out back stack for ${Route.ServerList}"
    }
    // Explicit holder + decorator: the no-arg
    // overload only resolves through the desktop
    // app's fork substitution, which this module's own compilations cannot
    // depend on.
    val saveableStateHolder = rememberSaveableStateHolder()

    // This branch has no snackbar surface, but the restore wizard (reachable
    // from the ServerList affordances below) posts its summaries to the
    // app-wide bus — a buffered Channel. Left uncollected they would sit
    // undelivered and replay as a stale snackbar the moment the user signs in
    // and the authenticated scaffold starts collecting. Drain while composed.
    val userMessageBus = LocalUserMessageBus.current
    LaunchedEffect(userMessageBus) {
        userMessageBus.messages.collect { }
    }

    // Read @Composable values ONCE — the spec lambdas below are not
    // composable scopes (the MainNavDisplay pattern). Same resolution as
    // the signed-in shell: the ONE shared resolver + policy, so the
    // sign-in flow animates on the identical tokenized M3 Expressive
    // vocabulary instead of Nav3's library defaults (ADR-0025 d17/d20).
    val motionScheme = MaterialTheme.motionScheme
    val motionLevel = LocalThemeAppearance.current.motion.level
    val isTv = LocalTvMode.current
    val reducedMotion = isMotionSuppressed() ||
        LocalPerformanceConfig.current.navTransitionsInstant
    val supportsPredictive = supportsPredictivePop && !isTv

    content(navigator, { backStack.size }) {
        NavDisplay(
            backStack = backStack,
            onBack = { navigator.goBack() },
            transitionSpec = {
                resolveNavTransition(
                    motionScheme, motionLevel, isTv, reducedMotion,
                    supportsPredictive, NavDirection.FORWARD,
                )
            },
            popTransitionSpec = {
                resolveNavTransition(
                    motionScheme, motionLevel, isTv, reducedMotion,
                    supportsPredictive, NavDirection.POP,
                )
            },
            predictivePopTransitionSpec = { _ ->
                resolveNavTransition(
                    motionScheme, motionLevel, isTv, reducedMotion,
                    supportsPredictive, NavDirection.PREDICTIVE_POP,
                )
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(saveableStateHolder),
            ),
            entryProvider = entryProvider {
                authSection(
                    navigator,
                    onAuthenticated,
                    onRestoreBackup = { navigator.navigate(Route.RestoreWizard()) },
                    onBrowseLocalLibrary = { navigator.navigate(Route.LocalLibrary) },
                )
                entry<Route.RestoreWizard> { entry ->
                    RestoreWizardScreen(
                        onBack = { navigator.goBack() },
                        uri = entry.uri,
                        snapshotId = entry.snapshotId,
                    )
                }
                localLibrarySection(
                    navigator = navigator,
                    onOpenReadingStats = { navigator.navigate(Route.ReadingStats) },
                )
                bookReaderSection(navigator)
                entry<Route.ReadingStats> {
                    ReadingStatsScreen(onBack = { navigator.goBack() })
                }
            },
        )
    }
}
