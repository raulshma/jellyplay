package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.chipContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.chipContentColor
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.designsystem.theme.topSheetShape
import com.raulshma.jellyplay.core.model.seerr.SeerrQuota
import com.raulshma.jellyplay.core.model.seerr.SeerrQuotaReset
import com.raulshma.jellyplay.core.model.seerr.SeerrQuotaSide
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSnapshot
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import com.raulshma.jellyplay.core.model.seerr.seerrQuotaResetAt
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmPanel
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.ui.components.SheetDragHandle
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.jellyPlayExposedDropdownMenu
import com.raulshma.jellyplay.core.ui.components.logUiDebug
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.core.ui.generated.resources.core_close
import com.raulshma.jellyplay.core.ui.generated.resources.core_done
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_all_seasons
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_destination_server_radarr
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_destination_server_sonarr
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_episodes
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_loading_options
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_loading_seasons
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quality_profile
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_exceeded_body
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_exceeded_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_remaining
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_reset_now
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_resets_in_days
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_resets_in_hours
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_quota_resets_in_minutes
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_request
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_request_success
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_root_folder
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_season
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tags
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tvdb_automatic
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tvdb_manual_hint
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tvdb_match_body
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_tvdb_match_title
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_select
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import kotlin.time.Clock
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource

private const val TAG = "SeerrRequestDialog"

/**
 * The request dialog's static inputs — everything the sheet renders options
 * FROM, bundled so the item/server/season/anime fields no longer travel as
 * five loose parameters through every layer and call site. The request
 * lifecycle fields (loading services / requesting / success / error) and the
 * confirm callback are deliberately NOT here: they change on a different
 * cadence than the inputs.
 *
 * The media-type gates stay in [SeerrRequestPanel] (the one place that owns
 * `item.mediaType`); callers pass the raw lists and flag undecorated.
 * [SeerrRequestDialog] constructs it from the holder's [SeerrRequestSnapshot]
 * on each composition — cheap value construction, no `remember` needed.
 */
data class SeerrRequestInputs(
    val item: SeerrSearchItem,
    val radarrServers: List<SeerrRadarrServiceDetail> = emptyList(),
    val sonarrServers: List<SeerrSonarrServiceDetail> = emptyList(),
    val seasons: List<SeerrSeason> = emptyList(),
    val tvIsAnime: Boolean = false,
    /** The viewer's quota behind the chip; null hides it. */
    val quota: SeerrQuota? = null,
    /** Whether the quota chip shows at all (the `showQuotaInfo` preference). */
    val showQuotaInfo: Boolean = true,
    /** Caps partial TV requests at one season (the `singleSeasonRequestOnly` preference). */
    val singleSeasonRequestOnly: Boolean = false,
    /** Sonarr's candidates for the manual TVDB match. */
    val tvdbCandidates: List<SeerrTvdbCandidate> = emptyList(),
    /** Whether this TV item still needs a manual TVDB match. */
    val needsTvdbMatch: Boolean = false,
)

/**
 * What a confirmed request submits — the exact tuple the panel's Request
 * button used to emit as a five-parameter `onConfirm` call, now one value so
 * a new request option is a field here instead of an edit in every layer and
 * call site. Field order mirrors the old tuple, so call sites destructure
 * positionally and their lambda bodies stay untouched. `null` keeps the old
 * absent-value semantics (movies submit `seasons = null`; an empty tag
 * selection submits `tags = null`).
 */
data class SeerrRequestSelection(
    val serverId: Int? = null,
    val profileId: Int? = null,
    val rootFolder: String? = null,
    val tags: List<Int>? = null,
    val seasons: List<Int>? = null,
    /** Manual TVDB match (TV only): the id Seerr hands Sonarr; null lets Seerr resolve it. */
    val tvdbId: Int? = null,
)

/**
 * Request dialog entry that mirrors the Seerr web UI request options. For
 * movies: shows destination server, quality profile, root folder, tags. For
 * TV: shows all of the above plus season selection.
 *
 * The single home for the [SeerrRequestSnapshot] → dialog-fields fold (a new
 * snapshot field lands here once instead of once per screen) and for the
 * sheet shells; the body itself is [SeerrRequestPanel], extracted so UI tests
 * can drive the selection logic without a separate sheet window (same pattern
 * as ConfirmPanel/ConfirmDialog). [onConfirm] receives the panel's resolved
 * [SeerrRequestSelection].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SeerrRequestDialog(
    item: SeerrSearchItem,
    snapshot: SeerrRequestSnapshot,
    onConfirm: (SeerrRequestSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val inputs = SeerrRequestInputs(
        item = item,
        radarrServers = snapshot.radarrServers,
        sonarrServers = snapshot.sonarrServers,
        seasons = snapshot.tvSeasons,
        tvIsAnime = snapshot.tvIsAnime,
        quota = snapshot.quota,
        showQuotaInfo = snapshot.showQuotaInfo,
        singleSeasonRequestOnly = snapshot.singleSeasonRequestOnly,
        tvdbCandidates = snapshot.tvdbCandidates,
        needsTvdbMatch = snapshot.needsTvdbMatch,
    )
    val isRequesting = snapshot.requestResult?.isLoading == true
    val colorScheme = MaterialTheme.colorScheme
    val isTvDevice = LocalTvMode.current

    val content: @Composable ColumnScope.() -> Unit = {
        SeerrRequestPanel(
            inputs = inputs,
            isLoadingServices = snapshot.isLoadingServices,
            isRequesting = isRequesting,
            requestSuccess = snapshot.requestResult?.success,
            requestError = snapshot.requestResult?.error,
            quotaExceeded = snapshot.requestResult?.quotaExceeded == true,
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

    if (isTvDevice) {
        TvSafeSheet(
            onDismissRequest = { if (!isRequesting) onDismiss() },
            content = content,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = { if (!isRequesting) onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = LocalThemeAppearance.current.topSheetShape(ShapeCache.smoothTop28),
            containerColor = colorScheme.surface,
            dragHandle = { SheetDragHandle() },
            content = content,
        )
    }
}

/**
 * In-window request sheet body; see [SeerrRequestDialog] for the sheet shells.
 * Extracted so UI tests can drive the selection logic without a separate
 * sheet window (same pattern as ConfirmPanel/ConfirmDialog).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SeerrRequestPanel(
    inputs: SeerrRequestInputs,
    isLoadingServices: Boolean,
    isRequesting: Boolean,
    requestSuccess: Boolean?,
    requestError: String?,
    onConfirm: (SeerrRequestSelection) -> Unit,
    onDismiss: () -> Unit,
    quotaExceeded: Boolean = false,
) {
    // Unpack the inputs once — the body below predates the [SeerrRequestInputs]
    // bundle and reads the same names it always has.
    val item = inputs.item
    val radarrServers = inputs.radarrServers
    val sonarrServers = inputs.sonarrServers
    val seasons = inputs.seasons
    val singleSeasonOnly = inputs.singleSeasonRequestOnly

    // Selection state lives in [SeerrRequestSelectionSession], remembered per
    // item exactly as the former `remember(item.id)` vars were keyed (manual
    // picks still die with the composition — no saved-state, unchanged). The
    // media-type gates are derived inside the session from the fed inputs;
    // callers still pass the raw seasons list and tvIsAnime flag undecorated.
    val session = remember(item.id) { SeerrRequestSelectionSession(item) }
    // Sync during composition, not in a LaunchedEffect (the HomeHeroController
    // precedent): the single onInputs transition applies each field's default
    // in the same frame the inputs change, and the session's per-field
    // applied-keys make replays no-ops. INVARIANT: `inputs` never derives
    // from session output (it is folded from the holder snapshot upstream),
    // so the snapshot writes inside onInputs cannot feed back into this key.
    // The pure default rules stay in [SeerrRequestDefaults]; the per-field
    // re-application guards are preserved in the session (see its KDoc).
    remember(inputs) { session.onInputs(inputs) }

    val isTv = session.isTv
    val effectiveSeasons = session.effectiveSeasons
    val currentProfiles = session.currentProfiles
    val currentRootFolders = session.currentRootFolders
    val currentTags = session.currentTags
    val sortedSeasons = session.sortedSeasons

    // Debug log
    LaunchedEffect(radarrServers, sonarrServers) {
        logUiDebug(TAG, "Dialog state: isTv=$isTv, radarrServers=${radarrServers.size}, sonarrServers=${sonarrServers.size}, " +
                "isLoadingServices=$isLoadingServices, seasons=${seasons.size}")
        if (radarrServers.isNotEmpty()) {
            logUiDebug(TAG, "Radarr[0]: profiles=${radarrServers[0].profiles.size}, rootFolders=${radarrServers[0].rootFolders.size}, tags=${radarrServers[0].tags.size}")
        }
        if (sonarrServers.isNotEmpty()) {
            logUiDebug(TAG, "Sonarr[0]: profiles=${sonarrServers[0].profiles.size}, rootFolders=${sonarrServers[0].rootFolders.size}, tags=${sonarrServers[0].tags.size}")
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    // The quota side this request draws from (movie or TV); a limited side
    // only — an unlimited/absent side hides the chip.
    val quotaSide = if (isTv) inputs.quota?.tv else inputs.quota?.movie
    val quotaSideLimited = quotaSide?.takeIf { it.limit > 0 }
    val quotaNow = remember(quotaSideLimited?.nextResetAt) { Clock.System.now() }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
    ) {
        LazyColumn(
                modifier = Modifier.tvFocusGroupRestorer(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // ── Header ──
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (isTv) Tabler.Outline.DeviceTv else Tabler.Outline.Movie,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.displayName,
                                style = typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            item.year?.let {
                                Text(
                                    text = it.toString(),
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // ── Quota chip ──
                if (inputs.showQuotaInfo && quotaSideLimited != null && requestSuccess == null && requestError == null) {
                    item {
                        QuotaChipRow(side = quotaSideLimited, now = quotaNow)
                    }
                }

                // ── Success state ──
                item {
                    AnimatedVisibility(
                        visible = requestSuccess == true,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                Tabler.Outline.Check,
                                contentDescription = null,
                                tint = StatusColors.success,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(Res.string.core_ui_seerr_request_success),
                                style = typography.bodyMedium,
                                color = StatusColors.success,
                            )
                        }
                    }
                }

                // ── Error state ──
                item {
                    AnimatedVisibility(
                        visible = requestError != null,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    ) {
                        if (quotaExceeded) {
                            // A spent quota gets the quota panel, not the raw refusal.
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Tabler.Outline.Clock,
                                        contentDescription = null,
                                        tint = StatusColors.warning,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(Res.string.core_ui_seerr_quota_exceeded_title),
                                        style = typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = StatusColors.warning,
                                    )
                                }
                                Text(
                                    text = stringResource(Res.string.core_ui_seerr_quota_exceeded_body),
                                    style = typography.bodySmall,
                                    color = colorScheme.error,
                                )
                                quotaSideLimited?.let { side ->
                                    seerrQuotaResetLabel(side.nextResetAt, quotaNow)?.let { reset ->
                                        Text(
                                            text = reset,
                                            style = typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    Tabler.Outline.X,
                                    contentDescription = null,
                                    tint = colorScheme.error,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = requestError ?: "",
                                    style = typography.bodySmall,
                                    color = colorScheme.error,
                                )
                            }
                        }
                    }
                }

                // ── Loading progress bar ──
                item {
                    AnimatedVisibility(
                        visible = isRequesting,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    ) {
                        JellyPlayLinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = colorScheme.primary,
                        )
                    }
                }

                // ── Request options (only show when not in success/error state) ──
                if (requestSuccess == null && requestError == null) {
                    // Show loading indicator while service details are being fetched
                    if (isLoadingServices) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                JellyPlayCircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = stringResource(Res.string.core_ui_seerr_loading_options),
                                    style = typography.bodyMedium,
                                    color = colorScheme.onSurface.copy(alpha = 0.6f),
                                )
                            }
                        }
                    }

                    // Destination Server
                    val serverNames = if (isTv) {
                        sonarrServers.map { server -> server.server?.name ?: server.name }
                    } else {
                        radarrServers.map { server -> server.server?.name ?: server.name }
                    }
                    if (serverNames.isNotEmpty()) {
                        item {
                            LabeledDropdown(
                                label = if (isTv) stringResource(Res.string.core_ui_seerr_destination_server_sonarr) else stringResource(Res.string.core_ui_seerr_destination_server_radarr),
                                options = serverNames,
                                selectedIndex = session.selectedServerIndex,
                                onSelected = { session.selectServer(it) },
                            )
                        }
                    }

                    // Quality Profile
                    if (!currentProfiles.isNullOrEmpty()) {
                        item {
                            LabeledDropdown(
                                label = stringResource(Res.string.core_ui_seerr_quality_profile),
                                options = currentProfiles.map { it.name },
                                selectedIndex = session.selectedProfileIndex.coerceAtMost(currentProfiles.size - 1),
                                onSelected = { session.selectProfile(it) },
                            )
                        }
                    }

                    // Root Folder
                    if (!currentRootFolders.isNullOrEmpty()) {
                        item {
                            LabeledDropdown(
                                label = stringResource(Res.string.core_ui_seerr_root_folder),
                                options = currentRootFolders.map { it.path },
                                selectedIndex = session.selectedRootFolderIndex.coerceAtMost(currentRootFolders.size - 1),
                                onSelected = { session.selectRootFolder(it) },
                            )
                        }
                    }

                    // Tags
                    if (!currentTags.isNullOrEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(Res.string.core_ui_seerr_tags),
                                    style = typography.labelLarge,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    currentTags.forEach { tag ->
                                        val isSelected = tag.id in session.selectedTags
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = { session.toggleTag(tag.id) },
                                            label = {
                                                Text(
                                                    text = tag.label,
                                                    style = typography.bodySmall,
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = LocalThemeAppearance.current.chipContainerColor(
                                                    selected = true,
                                                    legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                                                    legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                                                ),
                                                selectedLabelColor = LocalThemeAppearance.current.chipContentColor(
                                                    selected = true,
                                                    legacySelectedContent = colorScheme.primary,
                                                ),
                                                containerColor = LocalThemeAppearance.current.chipContainerColor(
                                                    selected = false,
                                                    legacyUnselected = colorScheme.onSurface.copy(alpha = 0.08f),
                                                    legacySelected = colorScheme.primary.copy(alpha = 0.2f),
                                                ),
                                                labelColor = LocalThemeAppearance.current.chipContentColor(
                                                    selected = false,
                                                    legacyUnselectedContent = colorScheme.onSurfaceVariant,
                                                ),
                                            ),
                                            border = null,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Season Selection (TV only)
                    if (isTv) {
                        if (effectiveSeasons.isNotEmpty()) {
                            if (!singleSeasonOnly) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusIndicator()
                                        .clip(ShapeCache.smooth12)
                                        .clickable {
                                            session.setAllSeasonsSelected(!session.selectAllSeasons)
                                        },
                                ) {
                                    Switch(
                                        checked = session.selectAllSeasons,
                                        onCheckedChange = { session.setAllSeasonsSelected(it) },
                                        colors = settingsSwitchColors(),
                                        modifier = Modifier.height(24.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(Res.string.core_ui_seerr_all_seasons),
                                        style = typography.labelLarge,
                                        color = colorScheme.onSurface,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            }
                            items(sortedSeasons, key = { it.seasonNumber }, contentType = { "season" }) { season ->
                                val seasonNumber = season.seasonNumber
                                val isSelected = session.selectAllSeasons || seasonNumber in session.selectedSeasonNumbers
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusIndicator()
                                        .clip(ShapeCache.smooth12)
                                        // Under the cap the session treats this as a radio pick.
                                        .clickable { session.toggleSeason(seasonNumber) }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        // The former checkbox callback's cap arm: only a check
                                        // radio-picks under the cap — unchecking is a no-op there
                                        // (the row tap above always re-picks). Guard stays here.
                                        onCheckedChange = { checked ->
                                            if (!singleSeasonOnly || checked) session.toggleSeason(seasonNumber)
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = season.name.ifBlank { stringResource(Res.string.core_ui_seerr_season, season.seasonNumber) },
                                            style = typography.bodyMedium,
                                            color = colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(Res.string.core_ui_seerr_episodes, season.episodeCount),
                                            style = typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else if (isLoadingServices) {
                            // Show loading while services/seasons are being fetched
                            item {
                                JellyPlayLinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colorScheme.primary,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(Res.string.core_ui_seerr_loading_seasons),
                                    style = typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Manual TVDB match (TV items Seerr could not match to TheTVDB)
                        if (inputs.needsTvdbMatch) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(Res.string.core_ui_seerr_tvdb_match_title),
                                        style = typography.labelLarge,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = stringResource(Res.string.core_ui_seerr_tvdb_match_body),
                                        style = typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (inputs.tvdbCandidates.isNotEmpty()) {
                                item {
                                    LabeledDropdown(
                                        label = stringResource(Res.string.core_ui_seerr_tvdb_match_title),
                                        options = inputs.tvdbCandidates.map { candidate ->
                                            candidate.year?.let { "${candidate.title} ($it)" } ?: candidate.title
                                        },
                                        selectedIndex = session.selectedTvdbIndex,
                                        onSelected = { session.selectTvdbCandidate(it) },
                                        emptyLabel = stringResource(Res.string.core_ui_seerr_tvdb_automatic),
                                    )
                                }
                            }
                            item {
                                OutlinedTextField(
                                    value = session.manualTvdbId,
                                    onValueChange = { text -> session.setManualTvdb(text) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusIndicator(),
                                    label = { Text(stringResource(Res.string.core_ui_seerr_tvdb_manual_hint)) },
                                    singleLine = true,
                                    enabled = !isRequesting,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = ShapeCache.smooth12,
                                    colors = houseTextFieldColors(),
                                    textStyle = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }

                // ── Action Buttons ──
                item {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (requestSuccess == true || requestError != null) {
                            TextButton(onClick = onDismiss) {
                                Text(
                                    if (requestSuccess == true) stringResource(Res.string.core_done) else stringResource(Res.string.core_close),
                                    color = colorScheme.onSurface,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDismiss,
                                enabled = !isRequesting,
                                shape = ShapeCache.smooth12,
                            ) {
                                Text(stringResource(Res.string.core_cancel), color = colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            Button(
                                onClick = { onConfirm(session.selection()) },
                                enabled = !isRequesting && (!isTv || (effectiveSeasons.isNotEmpty() && (if (singleSeasonOnly) session.selectedSeasonNumbers.size == 1 else (session.selectAllSeasons || session.selectedSeasonNumbers.isNotEmpty())))),
                                shape = ShapeCache.smooth12,
                                colors = primaryButtonColors(),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            ) {
                                if (isRequesting) {
                                    JellyPlayCircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    stringResource(Res.string.core_ui_seerr_request),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

/**
 * The Seerr sheets' labelled picker: a caption over a chip that opens the
 * [options] list, the [selectedIndex] entry highlighted. An index outside the
 * list reads as nothing picked — [emptyLabel] where a sheet names that state
 * ("Keep current"), else "Select…".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LabeledDropdown(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    emptyLabel: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme

    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            SuggestionChip(
                onClick = { expanded = true },
                label = {
                    Text(
                        text = options.getOrNull(selectedIndex) ?: emptyLabel ?: stringResource(Res.string.core_ui_select),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = colorScheme.onSurface.copy(alpha = 0.1f),
                    labelColor = colorScheme.onSurface,
                ),
                border = null,
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            jellyPlayExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = colorScheme.surfaceContainerHigh,
            ) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option,
                                color = if (index == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            onSelected(index)
                            expanded = false
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/**
 * The request dialog's quota chip: how many requests of the rolling-window
 * allowance remain, and when the next slot frees (the derived reset).
 * A spent side reads in the warning accent; a null reset simply omits it.
 */
@Composable
private fun QuotaChipRow(
    side: SeerrQuotaSide,
    now: Instant,
) {
    val colorScheme = MaterialTheme.colorScheme
    val spent = side.remaining <= 0
    val reset = seerrQuotaResetLabel(side.nextResetAt, now)
    val text = buildString {
        append(stringResource(Res.string.core_ui_seerr_quota_remaining, side.remaining, side.limit))
        if (reset != null) {
            append(" · ")
            append(reset)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(ShapeCache.smooth12)
            .background(colorScheme.onSurface.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            Tabler.Outline.Clock,
            contentDescription = null,
            tint = if (spent) StatusColors.warning else colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (spent) StatusColors.warning else colorScheme.onSurfaceVariant,
        )
    }
}

/** The quota reset copy for [resetAt] as seen [now]; null when no reset is known. */
@Composable
private fun seerrQuotaResetLabel(resetAt: String?, now: Instant): String? =
    when (val reset = seerrQuotaResetAt(resetAt, now)) {
        null -> null
        SeerrQuotaReset.Now -> stringResource(Res.string.core_ui_seerr_quota_reset_now)
        is SeerrQuotaReset.Minutes -> stringResource(Res.string.core_ui_seerr_quota_resets_in_minutes, reset.value)
        is SeerrQuotaReset.Hours -> stringResource(Res.string.core_ui_seerr_quota_resets_in_hours, reset.value)
        is SeerrQuotaReset.Days -> stringResource(Res.string.core_ui_seerr_quota_resets_in_days, reset.value)
    }
