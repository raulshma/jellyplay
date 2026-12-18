package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.BadgeHd
import com.composables.icons.tabler.outline.Check
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.Subtitles
import com.composables.icons.tabler.outline.WaveSine
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.SelectionFillKind
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.flatPanels
import com.raulshma.jellyplay.core.designsystem.theme.panelHairline
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.model.DetailPreferences
import com.raulshma.jellyplay.core.model.LocalSubtitleOption
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.isLanguageMatch
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.ifElse
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.player.video.engine.TrackBadge
import com.raulshma.jellyplay.feature.player.video.engine.TrackLabelFormatter
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_audio_channels_format
import com.raulshma.jellyplay.feature.details.generated.resources.detail_audio_track_format
import com.raulshma.jellyplay.feature.details.generated.resources.detail_local_subtitle_off
import com.raulshma.jellyplay.feature.details.generated.resources.detail_local_subtitles
import com.raulshma.jellyplay.feature.details.generated.resources.detail_select_audio
import com.raulshma.jellyplay.feature.details.generated.resources.detail_select_subtitle
import com.raulshma.jellyplay.feature.details.generated.resources.detail_stream_auto
import com.raulshma.jellyplay.feature.details.generated.resources.detail_stream_default
import com.raulshma.jellyplay.feature.details.generated.resources.detail_stream_default_badge
import com.raulshma.jellyplay.feature.details.generated.resources.detail_stream_subtitle_off
import com.raulshma.jellyplay.feature.details.generated.resources.detail_subtitle_off
import com.raulshma.jellyplay.feature.details.generated.resources.detail_subtitle_track_format
import org.jetbrains.compose.resources.stringResource

// The shipped stagger step (the DEFAULT DetailStaggerStyle's step, mirrored
// here as the outside-provider default). The shared driver is designsystem's
// rememberDetailEntrance; the capped expressive stagger remaps the same
// scalar per delayIndex (decision 9), so every section settles at alpha 1.
internal const val DETAIL_STAGGER_STEP = 0.045f
// Highest delayIndex the body uses: content sections run 0–14, the download
// info footer (moved to the end of the body) is 15.
internal const val DETAIL_MAX_STAGGER_INDEX = 15

/**
 * Compact quality pill label ("<bucket> <RANGE>") for a video stream — the 4K/HD/SD
 * bucket from the frame's resolution tier plus the HDR/SDR/Dolby Vision suffix.
 * Extracted from
 * [MediaInfoSection] so the read-only [LocalStreamBadges] (offline) reuses the
 * exact same formatting. Synchronous and pure → directly unit-testable.
 *
 * The formatting lives in core/model ([com.raulshma.jellyplay.core.model.mediaQualityLabel])
 * so the version pickers derive identical labels from the same code; this
 * alias keeps the detail-screen call sites unchanged.
 */
internal fun mediaQualityLabel(video: MediaStream?): String =
    com.raulshma.jellyplay.core.model.mediaQualityLabel(video)

/**
 * Compact audio pill label ("<LANG> · <CHANNELS>") for the selected/default
 * audio stream. [channelsFormat] is the resource template for uncommon channel
 * counts (hoisted by callers since `stringResource` is composable-only). Returns
 * "AUTO" when there is no audio stream. Extracted from [MediaInfoSection] for
 * reuse by the offline [LocalStreamBadges].
 *
 * The separator and the 1ch/2ch words are abbreviated (V-26): "UND - STEREO"
 * ellipsized mid-word inside its third-of-row pill ("UND - …"); "UND · 2.0"
 * fits whole at the same weight.
 */
internal fun mediaAudioLabel(audio: MediaStream?, channelsFormat: String): String = buildString {
    append(
        audio
            ?.language?.uppercase()?.take(3)
            ?: audio?.displayTitle?.take(3)?.uppercase()
            ?: "AUTO"
    )
    audio?.channels?.let { channels ->
        append(" · ")
        append(
            when (channels) {
                1 -> "1.0"
                2 -> "2.0"
                6 -> "5.1"
                8 -> "7.1"
                else -> channelsFormat.format(channels)
            }
        )
    }
}

@Composable
internal fun StaggeredDetailSection(
    visible: Boolean,
    delayIndex: Int,
    content: @Composable () -> Unit,
) {
    if (!visible) return
    // Stagger the entrance of each section against the single shared
    // entrance scalar so the detail body reveals top-to-bottom rather than
    // all at once — Modifier.detailEntrance remaps the scalar per
    // delayIndex (expressive dial only; restrained is synchronous, and the
    // stagger-style preference rides as the fold's step input).
    val entrance = LocalDetailEntranceProgress.current
    val staggerStep = LocalDetailStaggerStep.current
    // A section that mounts AFTER the shared cascade has finished is a late
    // enrichment landing (trailers/reviews/similar/…): the shared progress is
    // already 1, so without its own enter it would cut in at full alpha and
    // shove everything below it down in one frame. In the eager landscape
    // column ([LocalDetailSeamlessSectionExpand]) it instead fades and
    // EXPANDS into place, sliding the sections below smoothly; the flattened
    // portrait list rides `animateItem` placement for the same arrival (see
    // DetailBodyItems), so the expand stays off there.
    val landedLate = remember { entrance == null || entrance.value >= 1f }
    val seamlessExpand = LocalDetailSeamlessSectionExpand.current
    val seamlessEnter = landedLate && seamlessExpand
    val enter = if (seamlessEnter) {
        androidx.compose.animation.fadeIn(
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>(),
        ) + androidx.compose.animation.expandVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        ) + androidx.compose.animation.slideInVertically(
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            initialOffsetY = { it / 4 },
        )
    } else {
        androidx.compose.animation.EnterTransition.None
    }
    // Drive the enter with a real false→true flip: AnimatedVisibility mounted
    // already-visible does not reliably run its enter transition, so a late
    // section starts hidden this frame and flips visible next frame, playing
    // the fade+expand for certain. Non-late sections start visible (the
    // shared cascade above owns their entrance; enter is None there anyway).
    var entered by remember { mutableStateOf(!seamlessEnter) }
    LaunchedEffect(Unit) { entered = true }
    androidx.compose.animation.AnimatedVisibility(
        visible = entered,
        enter = enter,
        exit = androidx.compose.animation.ExitTransition.None,
    ) {
        Box(
            modifier = if (entrance != null) {
                Modifier.detailEntrance(
                    progress = { entrance.value },
                    itemIndex = delayIndex,
                    stepFraction = staggerStep,
                )
            } else {
                Modifier
            },
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaInfoSection(
    mediaStreams: List<MediaStream>,
    container: String? = null,
    selectedAudioIndex: Int?,
    selectedSubtitleIndex: Int?,
    onAudioSelect: (Int?) -> Unit,
    onSubtitleSelect: (Int?) -> Unit,
    preferences: DetailPreferences,
    horizontalPadding: androidx.compose.ui.unit.Dp = 24.dp,
) {
    // Single-pass extraction of (first video, all audio, all subtitle) replaces
    // three independent traversals per recomposition.
    val (videoStream, audioStreams, subtitleStreams) = remember(mediaStreams) {
        var firstVideo: MediaStream? = null
        val audio = mutableListOf<MediaStream>()
        val subtitle = mutableListOf<MediaStream>()
        mediaStreams.forEach { s ->
            when (s.type) {
                StreamType.VIDEO -> if (firstVideo == null) firstVideo = s
                StreamType.AUDIO -> audio += s
                StreamType.SUBTITLE -> subtitle += s
                else -> Unit
            }
        }
        Triple(firstVideo, audio, subtitle)
    }

    if (videoStream == null && audioStreams.isEmpty() && subtitleStreams.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var picker by remember { mutableStateOf<StreamPickerType?>(null) }

        val defaultAudio = audioStreams.firstOrNull { it.isDefault } ?: audioStreams.firstOrNull()
        val selectedAudio = when (selectedAudioIndex) {
            -1 -> defaultAudio
            null -> {
                // The fallback when no preferred language matched is the
                // detail_stream_fallback_language pref (the shipped "eng").
                val prefAudioLang = preferences.preferredAudioLanguage ?: preferences.streamFallbackLanguage
                audioStreams.firstOrNull { isLanguageMatch(it.language, prefAudioLang) } ?: defaultAudio
            }
            else -> audioStreams.firstOrNull { it.index == selectedAudioIndex } ?: defaultAudio
        }

        val defaultSubtitle = subtitleStreams.firstOrNull { it.isDefault }
        val selectedSubtitle = when (selectedSubtitleIndex) {
            -1 -> null // Explicitly Off
            null -> {
                val prefSubLang = preferences.preferredSubtitleLanguage ?: preferences.streamFallbackLanguage
                subtitleStreams.firstOrNull { isLanguageMatch(it.language, prefSubLang) }
            }
            else -> subtitleStreams.firstOrNull { it.index == selectedSubtitleIndex } ?: defaultSubtitle
        }

        // Hoist the per-string resources out of the remembered option builders
        // (stringResource is composable-only). The raw format templates carry no
        // args so the builders substitute the per-stream index themselves.
        val autoLabel = stringResource(Res.string.detail_stream_auto)
        val defaultLabel = stringResource(Res.string.detail_stream_default)
        val offLabel = stringResource(Res.string.detail_stream_subtitle_off)
        val audioTrackFormat = stringResource(Res.string.detail_audio_track_format)
        val subtitleTrackFormat = stringResource(Res.string.detail_subtitle_track_format)

        // Both option lists are built up front so the pills and their sheets read
        // the same rows: a pill opens its picker iff that picker lists more than
        // one row (#239). A lone audio track or an item without subtitles turns
        // its pill into a static one, identical to the quality pill.
        val audioOptions = remember(
            audioStreams,
            selectedAudioIndex,
            selectedAudio?.index,
            autoLabel,
            defaultLabel,
            audioTrackFormat,
        ) {
            buildDetailStreamPickerOptions(
                pickerType = StreamPickerType.AUDIO,
                streams = audioStreams,
                explicitSelectedIndex = selectedAudioIndex,
                effectiveActiveIndex = selectedAudio?.index,
                autoLabel = autoLabel,
                defaultLabel = defaultLabel,
                offLabel = offLabel,
                trackFallbackFormat = audioTrackFormat,
            )
        }
        val subtitleActiveIndex = selectedSubtitle?.index ?: -1
        val subtitleOptions = remember(
            subtitleStreams,
            selectedSubtitleIndex,
            subtitleActiveIndex,
            autoLabel,
            offLabel,
            subtitleTrackFormat,
        ) {
            buildDetailStreamPickerOptions(
                pickerType = StreamPickerType.SUBTITLE,
                streams = subtitleStreams,
                explicitSelectedIndex = selectedSubtitleIndex,
                effectiveActiveIndex = subtitleActiveIndex,
                autoLabel = autoLabel,
                defaultLabel = defaultLabel,
                offLabel = offLabel,
                trackFallbackFormat = subtitleTrackFormat,
            )
        }
        val canPickAudio = audioOptions.size > 1
        val canPickSubtitle = subtitleOptions.size > 1

        // The pills share a tighter rhythm than the section's own 12dp. (No
        // spec-caption row follows them any more: resolution/codec/container
        // duplicated the pills above and live in ⋮ → Technical Info.)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Remember the pill labels so the buildString allocations don't
                // repeat per recomposition.
                val audioChannelsFormat = stringResource(Res.string.detail_audio_channels_format)
                val subtitleOff = stringResource(Res.string.detail_subtitle_off)

                val qualityLabel = remember(videoStream) { mediaQualityLabel(videoStream) }

                FadingItem(modifier = Modifier.weight(0.9f)) {
                    QuickInfoPill(
                        icon = Tabler.Outline.BadgeHd,
                        text = qualityLabel,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val audioLabel = remember(selectedAudio, audioChannelsFormat) {
                    mediaAudioLabel(selectedAudio, audioChannelsFormat)
                }
                val audioOnClick: (() -> Unit)? =
                    if (canPickAudio) {
                        { picker = StreamPickerType.AUDIO }
                    } else {
                        null
                    }

                // The subtitle pill carries the widest label (full display
                // titles like "Amharic") — it takes the row's largest share
                // so it never ellipsizes mid-word; the audio label is the
                // compact "ENG · 5.1" form.
                FadingItem(modifier = Modifier.weight(1.1f)) {
                    // No forced resting tint: a tappable pill takes the
                    // actionable primary fill (see QuickInfoPill), so the
                    // row reads at a glance — vivid = pickable, muted = info
                    // only (the quality pill beside it).
                    QuickInfoPill(
                        icon = Tabler.Outline.WaveSine,
                        text = audioLabel,
                        onClick = audioOnClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val subtitleLabel = remember(selectedSubtitle, subtitleOff) {
                    // No hard 10-char cut (which rendered "Am…" on device).
                    // Long display titles ("American English", "Amharic
                    // (srt)") collapse to their first word so the pill never
                    // ellipsizes mid-word; the picker sheet shows the full
                    // title. Single-word long titles fall back to the
                    // language code.
                    val title = selectedSubtitle?.displayTitle?.takeIf { it.isNotBlank() }
                    when {
                        title == null -> selectedSubtitle?.language?.uppercase()?.take(3) ?: subtitleOff
                        title.length <= 12 -> title
                        else -> title.substringBefore(' ')
                            .takeIf { it.length >= 3 }
                            ?: selectedSubtitle?.language?.uppercase()?.take(3)
                            ?: title.take(12)
                    }
                }

                val subtitleOnClick: (() -> Unit)? =
                    if (canPickSubtitle) {
                        { picker = StreamPickerType.SUBTITLE }
                    } else {
                        null
                    }

                FadingItem(modifier = Modifier.weight(1.3f)) {
                    // No forced resting tint (see the audio pill above).
                    QuickInfoPill(
                        icon = Tabler.Outline.Subtitles,
                        text = subtitleLabel,
                        onClick = subtitleOnClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

        }

        if (picker != null) {
            val activePicker = picker ?: return@Column
            val isTv = LocalTvMode.current
            // The open sheet reads the same remembered list its pill was fed from.
            val options = if (activePicker == StreamPickerType.AUDIO) audioOptions else subtitleOptions

            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(isTv, activePicker, options) {
                if (isTv && options.isNotEmpty()) {
                    focusRequester.tryRequestFocus("stream_sheet")
                }
            }

            val sheetTitle = if (activePicker == StreamPickerType.AUDIO) {
                stringResource(Res.string.detail_select_audio)
            } else {
                stringResource(Res.string.detail_select_subtitle)
            }
            val sheetIcon = if (activePicker == StreamPickerType.AUDIO) {
                Tabler.Outline.WaveSine
            } else {
                Tabler.Outline.Subtitles
            }

            TvSafeSheet(onDismissRequest = { picker = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    SheetHeader(
                        title = sheetTitle,
                        icon = sheetIcon,
                        onClose = { picker = null },
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .tvFocusGroupRestorer(),
                        contentPadding = PaddingValues(
                            horizontal = if (isTv) 4.dp else 16.dp,
                            vertical = 4.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(
                            items = options,
                            key = { _, opt -> "${activePicker}_${opt.index}_${opt.label}" },
                            contentType = { _, _ -> "streamOption" },
                        ) { index, option ->
                            val isSelected = option.isSelected
                            val isTarget = isSelected || (options.none { it.isSelected } && index == 0)
                            val optionInteractionSource = remember { MutableInteractionSource() }
                            val optionFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCompact)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeCache.smooth12)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                    )
                                    .pressScale(
                                        interactionSource = optionInteractionSource,
                                        defaultScale = AnimationTokens.RowPressScale,
                                        spec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                    )
                                    .then(optionFocusState.focusModifier)
                                    .ifElse(isTarget, Modifier.focusRequester(focusRequester))
                                    .then(Modifier.tvFocusIndicator(optionFocusState, ShapeCache.smooth12))
                                    .clickable(
                                        interactionSource = optionInteractionSource,
                                        indication = null,
                                    ) {
                                        if (activePicker == StreamPickerType.AUDIO) {
                                            onAudioSelect(option.index)
                                        } else {
                                            onSubtitleSelect(option.index)
                                        }
                                        picker = null
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (option.isDefault && option.index != null) {
                                        Text(
                                            text = stringResource(Res.string.detail_stream_default_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                            },
                                            modifier = Modifier
                                                .clip(ShapeCache.smooth4)
                                                .background(
                                                    if (isSelected) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                                                    }
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Tabler.Outline.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Offline (local) media-info section: a single row of read-only quality + audio
 * badges (probed from the downloaded file) followed by the interactive local
 * subtitle pill, mirroring the remote [MediaInfoSection] badge row so the two
 * origins feel consistent.
 *
 * Audio is NOT interactive here — an offline file's audio is switched in the
 * player (ExoPlayer runtime track selection), not from the detail screen — so
 * the audio pill has no picker. The subtitle pill opens the manifest-backed
 * local subtitle sheet (reusing [LocalSubtitleOptionRow]). Like the remote
 * section's pill it always renders; with no local subtitles it shows the OFF
 * label without a chevron or click handling.
 * Gated by `capabilities.localStreamInfo` at the call site.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalMediaInfoSection(
    mediaStreams: List<MediaStream>,
    container: String? = null,
    subtitles: List<LocalSubtitleOption> = emptyList(),
    selectedSubtitleIndex: Int? = null,
    onSelectSubtitle: (Int?) -> Unit = {},
    horizontalPadding: androidx.compose.ui.unit.Dp = 24.dp,
) {
    val (videoStream, audioStreams) = remember(mediaStreams) {
        var firstVideo: MediaStream? = null
        val audio = mutableListOf<MediaStream>()
        mediaStreams.forEach { s ->
            when (s.type) {
                StreamType.VIDEO -> if (firstVideo == null) firstVideo = s
                StreamType.AUDIO -> audio += s
                else -> Unit
            }
        }
        firstVideo to audio
    }

    val hasStreamBadges = videoStream != null || audioStreams.isNotEmpty()
    if (!hasStreamBadges && subtitles.isEmpty()) return

    val defaultAudio = audioStreams.firstOrNull { it.isDefault } ?: audioStreams.firstOrNull()
    val audioChannelsFormat = stringResource(Res.string.detail_audio_channels_format)
    val qualityLabel = remember(videoStream) { mediaQualityLabel(videoStream) }
    val audioLabel = remember(defaultAudio, audioChannelsFormat) {
        mediaAudioLabel(defaultAudio, audioChannelsFormat)
    }

    val subtitleOff = stringResource(Res.string.detail_local_subtitle_off)
    val currentSubtitle = subtitles.firstOrNull { it.index == selectedSubtitleIndex }
    val subtitleLabel = currentSubtitle?.displayLabel() ?: subtitleOff
    var subtitleSheetOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // All badges share one Row so they align on a single line (matching
            // the remote section) rather than wrapping the subtitle onto its own
            // row.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasStreamBadges) {
                    FadingItem(modifier = Modifier.weight(0.9f)) {
                        QuickInfoPill(
                            icon = Tabler.Outline.BadgeHd,
                            text = qualityLabel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FadingItem(modifier = Modifier.weight(1.1f)) {
                        QuickInfoPill(
                            icon = Tabler.Outline.WaveSine,
                            text = audioLabel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                val subtitleOnClick: (() -> Unit)? =
                    if (subtitles.isNotEmpty()) {
                        { subtitleSheetOpen = true }
                    } else {
                        null
                    }

                FadingItem(modifier = Modifier.weight(1.3f)) {
                    // No forced resting tint (see the remote section above):
                    // tappable only when local subtitles exist, and the pill
                    // fills vivid exactly then.
                    QuickInfoPill(
                        icon = Tabler.Outline.Subtitles,
                        text = subtitleLabel,
                        onClick = subtitleOnClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

        }

        if (subtitleSheetOpen) {
            val isTv = LocalTvMode.current
            TvSafeSheet(onDismissRequest = { subtitleSheetOpen = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    SheetHeader(
                        title = stringResource(Res.string.detail_local_subtitles),
                        icon = Tabler.Outline.Subtitles,
                        onClose = { subtitleSheetOpen = false },
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .tvFocusGroupRestorer(),
                        contentPadding = PaddingValues(
                            horizontal = if (isTv) 4.dp else 16.dp,
                            vertical = 4.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = "local_sub_off", contentType = "localSubOption") {
                            LocalSubtitleOptionRow(
                                label = subtitleOff,
                                isSelected = selectedSubtitleIndex == null,
                                isDefault = false,
                                forcedBadge = false,
                                onClick = {
                                    onSelectSubtitle(null)
                                    subtitleSheetOpen = false
                                },
                            )
                        }
                        items(subtitles, key = { "local_sub_${it.index}" }, contentType = { "localSubOption" }) { option ->
                            LocalSubtitleOptionRow(
                                label = option.displayLabel(),
                                isSelected = option.index == selectedSubtitleIndex,
                                isDefault = option.isDefault,
                                forcedBadge = option.isForced,
                                onClick = {
                                    onSelectSubtitle(option.index)
                                    subtitleSheetOpen = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

internal enum class StreamPickerType {
    AUDIO,
    SUBTITLE,
}

@Immutable
internal data class StreamPickerOption(
    val index: Int?,
    val label: String,
    val isDefault: Boolean,
    val isSelected: Boolean = false,
)

/**
 * Pure row-building logic for the detail screen's Audio and Subtitle stream
 * pickers:
 *  - Audio omits any synthetic `-1` "Default" row once real streams exist so
 *    the user never sees a synthetic "Default" row duplicated above the real
 *    server-marked default track (#239).
 *  - Subtitle "Off" (`index = -1`) is never flagged [StreamPickerOption.isDefault]
 *    so it doesn't render a spurious `[Default]` badge.
 *  - Tracks flagged [MediaStream.isDefault] run through
 *    [TrackLabelFormatter.displayLabel] so `"English - Default - MOV_TEXT"`
 *    paired with the inline `[Default]` badge doesn't repeat `"Default"`.
 *  - Selection state tracks [effectiveActiveIndex] so opening the sheet before
 *    making a manual override highlights the currently active track (or Off).
 *  - The row count doubles as the pills' affordance rule: a picker that lists
 *    a single row (lone audio track without an override, no subtitles at all)
 *    gets a static pill (#239).
 */
internal fun buildDetailStreamPickerOptions(
    pickerType: StreamPickerType,
    streams: List<MediaStream>,
    explicitSelectedIndex: Int?,
    effectiveActiveIndex: Int?,
    autoLabel: String,
    defaultLabel: String,
    offLabel: String,
    trackFallbackFormat: String,
): List<StreamPickerOption> = when (pickerType) {
    StreamPickerType.AUDIO -> buildList {
        if (explicitSelectedIndex != null) {
            add(
                StreamPickerOption(
                    index = null,
                    label = autoLabel,
                    isDefault = false,
                    isSelected = false,
                ),
            )
        }
        if (streams.isEmpty()) {
            add(
                StreamPickerOption(
                    index = -1,
                    label = defaultLabel,
                    isDefault = false,
                    isSelected = true,
                ),
            )
        } else {
            val activeIndex = effectiveActiveIndex
                ?: streams.firstOrNull { it.isDefault }?.index
                ?: streams.first().index
            streams.forEach { stream ->
                val rawLabel = stream.displayTitle
                    ?: stream.title
                    ?: stream.language
                    ?: trackFallbackFormat.format(stream.index)
                val displayLabel = if (stream.isDefault) {
                    TrackLabelFormatter.displayLabel(rawLabel, listOf(TrackBadge.DEFAULT))
                } else {
                    rawLabel
                }
                add(
                    StreamPickerOption(
                        index = stream.index,
                        label = displayLabel,
                        isDefault = stream.isDefault,
                        isSelected = stream.index == activeIndex,
                    ),
                )
            }
        }
    }
    StreamPickerType.SUBTITLE -> buildList {
        if (explicitSelectedIndex != null) {
            add(
                StreamPickerOption(
                    index = null,
                    label = autoLabel,
                    isDefault = false,
                    isSelected = false,
                ),
            )
        }
        val activeIndex = effectiveActiveIndex ?: -1
        add(
            StreamPickerOption(
                index = -1,
                label = offLabel,
                isDefault = false,
                isSelected = activeIndex == -1,
            ),
        )
        streams.forEach { stream ->
            val rawLabel = stream.displayTitle
                ?: stream.title
                ?: stream.language
                ?: trackFallbackFormat.format(stream.index)
            val displayLabel = if (stream.isDefault) {
                TrackLabelFormatter.displayLabel(rawLabel, listOf(TrackBadge.DEFAULT))
            } else {
                rawLabel
            }
            add(
                StreamPickerOption(
                    index = stream.index,
                    label = displayLabel,
                    isDefault = stream.isDefault,
                    isSelected = stream.index == activeIndex,
                ),
            )
        }
    }
}

/**
 * Resting tint of an info pill that only reports a value — the look of the
 * read-only quality pill. The tint [QuickInfoPill] takes when it has no
 * [QuickInfoPill.onClick].
 *
 * Deliberately MUTED (a translucent neutral surface with variant ink): the
 * quality/audio/subtitle row must read at a glance — vivid primary fill =
 * tappable picker, washed neutral = information only. The former shared
 * 0.85-alpha surface made the two indistinguishable apart from the chevron.
 */
@Composable
internal fun restingPillContainerColor(): Color =
    if (LocalThemeAppearance.current.chips.selectionFill == SelectionFillKind.SURFACE_STEP) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    }

/** Tint of an info pill that opens a picker. */
@Composable
private fun actionablePillContainerColor(): Color =
    if (LocalThemeAppearance.current.chips.selectionFill == SelectionFillKind.SURFACE_STEP) {
        // Surface-step rows keep the vivid fill for Play alone; a picker
        // pill takes the lighter step (its chevron + hairline carry "tappable").
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
    }

/**
 * Media-info pill. An actionable pill ([onClick] set) draws the chevron and
 * takes the vivid tint; a static one takes the resting tint. The two are never
 * set independently, so a pill cannot advertise a picker it lacks.
 * [containerColor] overrides the tint only.
 */
@Composable
internal fun QuickInfoPill(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color? = null,
) {
    val pillFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    val resolvedContainerColor = containerColor
        ?: if (onClick != null) actionablePillContainerColor() else restingPillContainerColor()
    // Foreground pairs with the container: the vivid primary fill takes
    // onPrimary; a caller-overridden container keeps onSurface; a static
    // (non-tappable) pill drops to onSurfaceVariant so it never reads as a
    // control next to its tappable siblings.
    val appearance = LocalThemeAppearance.current
    val flatPanels = appearance.flatPanels
    val contentColor = when {
        flatPanels && onClick == null -> MaterialTheme.colorScheme.onSurfaceVariant
        flatPanels -> MaterialTheme.colorScheme.onSurface
        onClick != null && containerColor == null -> MaterialTheme.colorScheme.onPrimary
        onClick == null && containerColor == null -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val pillShape = appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth14)
    val panelStroke = appearance.panelHairline()

    Row(
        modifier = modifier
            .clip(pillShape)
            .background(resolvedContainerColor)
            .appearanceBorder(panelStroke, pillShape)
            .then(
                if (onClick != null) {
                    Modifier
                        .then(pillFocusState.focusModifier)
                        .then(Modifier.tvFocusIndicator(pillFocusState, pillShape))
                        .clickable { onClick() }
                } else Modifier
            )
            .padding(horizontal = 6.dp, vertical = 10.dp),
        // Centered as a group: the pill rows stretch pills to fixed shares
        // regardless of label length, so start-aligned content left a dead
        // tail inside short-label pills ("OFF" in the widest share).
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            Icon(
                imageVector = Tabler.Outline.ChevronDown,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.8f),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}
