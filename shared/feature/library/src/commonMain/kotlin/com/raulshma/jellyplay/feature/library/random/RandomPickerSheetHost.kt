package com.raulshma.jellyplay.feature.library.random

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.data.random.RandomPickerController
import com.raulshma.jellyplay.core.model.RandomPickerConfig
import com.raulshma.jellyplay.core.model.RandomPickerContainerKind
import com.raulshma.jellyplay.core.model.RandomPickerContainerRef
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.feature.library.generated.resources.Res
import com.raulshma.jellyplay.feature.library.generated.resources.random_picker_no_match
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * A request into the shell-rooted [RandomPickerSheetHost].
 *
 * @param openSheet `true` opens the configuration sheet (the Library header
 *   button); `false` picks immediately with the saved config (the Random Pick
 *   shortcut action) and navigates to the chosen item's detail screen.
 */
data class RandomPickerRequest(val openSheet: Boolean = false)

/**
 * The picker's "currently viewed" context, derived from the navigator's active
 * route: a Collection detail page is the container the picker tries first
 * (when the saved source is [com.raulshma.jellyplay.core.model.RandomPickerSource.CURRENT_CONTEXT_FIRST]).
 * The name resolves lazily through the container list — the route only carries
 * the id.
 */
fun randomPickerActiveContext(route: Route?): RandomPickerContainerRef? = when (route) {
    is Route.CollectionDetail -> RandomPickerContainerRef(
        id = route.collectionId,
        name = "",
        kind = RandomPickerContainerKind.COLLECTION,
    )
    else -> null
}

/**
 * Item id when viewing a detail screen (`Route.MediaDetail`), so the controller
 * can recognize a currently viewed Jellyfin Playlist (which opens on
 * `MediaDetail` rather than a dedicated container route) and prioritize it
 * when `CURRENT_CONTEXT_FIRST` is active.
 */
fun randomPickerActiveItemId(route: Route?): String? = when (route) {
    is Route.MediaDetail -> route.itemId
    else -> null
}

/**
 * The shell-rooted Random Picker host — composed ONCE per shell above the
 * section graph, so the shortcut action can reach it from every screen. It
 * owns the config flow, the container list and the pick; a successful pick
 * navigates to the item's detail screen (never auto-plays).
 *
 * A direct pick that finds nothing (or fails) falls back to opening the sheet
 * with the error shown, so the shortcut can never be a silent no-op.
 *
 * @param requests the shell's request stream (the [ShellRandomPickerHooks]
 *   bundle the shared composition exposes to the header entry points and the
 *   shortcut surface).
 * @param navigator the shell's navigator — both the active-context read and
 *   the detail navigation.
 */
@Composable
fun RandomPickerSheetHost(
    requests: Flow<RandomPickerRequest>,
    navigator: Navigator,
    controller: RandomPickerController = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val config by controller.config.collectAsStateWithLifecycle(initialValue = RandomPickerConfig())
    val noMatchMessage = stringResource(Res.string.random_picker_no_match)
    var sheetVisible by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var containers by remember { mutableStateOf<List<RandomPickerContainerRef>>(emptyList()) }

    // Snapshot-backed: recomposes this host only, exactly when the active
    // route changes (the back stack and the top-level route are snapshot
    // state — see [Navigator.currentRoute]).
    val currentRoute = navigator.currentRoute() as? Route
    val activeContext = randomPickerActiveContext(currentRoute)
    val activeItemId = randomPickerActiveItemId(currentRoute)

    // ONE pick for both entry paths (the sheet's Pick button and the
    // direct-pick request): the active context is read at CALL time — the
    // request collector below outlives route changes. The state objects are
    // remembered, so the lambda captures stay valid across recompositions.
    val pickAndOpen: suspend () -> Unit = remember(controller, navigator, noMatchMessage) {
        {
            picking = true
            try {
                val routeAtPick = navigator.currentRoute() as? Route
                val outcome = controller.pickRandom(
                    activeContext = randomPickerActiveContext(routeAtPick),
                    activeItemId = randomPickerActiveItemId(routeAtPick),
                )
                outcome.fold(
                    onSuccess = { picked ->
                        sheetVisible = false
                        navigator.navigate(Route.MediaDetail(picked.item.id))
                    },
                    // The sheet is the direct path's ONLY failure surface — a
                    // shortcut that found nothing must never fail silently.
                    onFailure = {
                        error = noMatchMessage
                        sheetVisible = true
                    },
                )
            } finally {
                picking = false
            }
        }
    }

    val pendingExternalPick by controller.pendingExternalPick.collectAsStateWithLifecycle()
    LaunchedEffect(pendingExternalPick, pickAndOpen) {
        if (pendingExternalPick) {
            controller.consumeExternalPick()
            pickAndOpen()
        }
    }

    LaunchedEffect(requests, pickAndOpen) {
        requests.collect { request ->
            if (request.openSheet) {
                error = null
                sheetVisible = true
            } else {
                launch { pickAndOpen() }
            }
        }
    }

    LaunchedEffect(sheetVisible) {
        if (sheetVisible) {
            containers = controller.listContainers().getOrDefault(emptyList())
        }
    }

    if (sheetVisible) {
        RandomPickerSheet(
            config = config,
            onConfigChange = { updated -> scope.launch { controller.updateConfig(updated) } },
            containers = containers,
            hasActiveContext = activeContext != null || (activeItemId != null && containers.any { it.id == activeItemId }),
            picking = picking,
            error = error,
            onPick = { scope.launch { pickAndOpen() } },
            onDismiss = { if (!picking) sheetVisible = false },
        )
    }
}
