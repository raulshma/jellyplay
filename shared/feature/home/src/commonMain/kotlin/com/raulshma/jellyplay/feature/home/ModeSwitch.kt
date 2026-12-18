package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.a11y_mode_music
import com.raulshma.jellyplay.feature.home.generated.resources.a11y_mode_video
import com.raulshma.jellyplay.feature.home.generated.resources.home_search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.chromeBorder
import com.raulshma.jellyplay.core.designsystem.theme.ExpressiveColors
import com.raulshma.jellyplay.core.model.HomeMode
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*

import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

private fun lerp(start: Float, stop: Float, fraction: Float): Float {
    return start + fraction * (stop - start)
}

/**
 * A beautiful canvas-drawn icon that mathematically morphs between a Music Note 
 * and a Movie Camera based on the transition progress.
 */
@Composable
fun MorphingMusicVideoIcon(
    progress: Float, // 0.0 (Music) to 1.0 (Video)
    color: Color,
    modifier: Modifier = Modifier,
) {
    val morphPath = remember { Path() }

    Canvas(modifier = modifier) {
        val W = size.width
        val H = size.height

        val cx1 = W * 0.34f
        val cy1 = lerp(H * 0.70f, H * 0.32f, progress)
        val r1 = W * 0.12f
        val musicStroke1 = r1 // filled circle
        val videoStroke1 = 2.2f.dp.toPx()
        val strokeWidth1 = lerp(musicStroke1, videoStroke1, progress)
        
        if (progress == 0f) {
            drawCircle(
                color = color,
                radius = r1,
                center = Offset(cx1, cy1)
            )
        } else {
            drawCircle(
                color = color,
                radius = r1 - strokeWidth1 / 2f,
                center = Offset(cx1, cy1),
                style = Stroke(width = strokeWidth1)
            )
        }

        val cx2 = W * 0.66f
        val cy2 = lerp(H * 0.60f, H * 0.32f, progress)
        val r2 = W * 0.12f
        val musicStroke2 = r2 // filled circle
        val videoStroke2 = 2.2f.dp.toPx()
        val strokeWidth2 = lerp(musicStroke2, videoStroke2, progress)
        
        if (progress == 0f) {
            drawCircle(
                color = color,
                radius = r2,
                center = Offset(cx2, cy2)
            )
        } else {
            drawCircle(
                color = color,
                radius = r2 - strokeWidth2 / 2f,
                center = Offset(cx2, cy2),
                style = Stroke(width = strokeWidth2)
            )
        }

        val cornerRadius = CornerRadius(lerp(1.dp.toPx(), 3.5f.dp.toPx(), progress))
        drawRoundRect(
            color = color,
            topLeft = Offset(
                x = lerp(cx1 - 1.1f.dp.toPx(), W * 0.22f, progress),
                y = lerp(H * 0.22f, H * 0.52f, progress)
            ),
            size = Size(
                width = lerp(cx1 + 1.1f.dp.toPx(), W * 0.45f, progress) - lerp(cx1 - 1.1f.dp.toPx(), W * 0.22f, progress),
                height = lerp(cy1, H * 0.84f, progress) - lerp(H * 0.22f, H * 0.52f, progress)
            ),
            cornerRadius = cornerRadius
        )

        drawRoundRect(
            color = color,
            topLeft = Offset(
                x = lerp(cx2 - 1.1f.dp.toPx(), W * 0.45f, progress),
                y = lerp(H * 0.12f, H * 0.52f, progress)
            ),
            size = Size(
                width = lerp(cx2 + 1.1f.dp.toPx(), W * 0.68f, progress) - lerp(cx2 - 1.1f.dp.toPx(), W * 0.45f, progress),
                height = lerp(cy2, H * 0.84f, progress) - lerp(H * 0.12f, H * 0.52f, progress)
            ),
            cornerRadius = cornerRadius
        )

        // A 4-point polygon connecting the two stems in Music mode,
        // and collapsing into a triangle in Video mode.
        morphPath.rewind()
        val path = morphPath.apply {
            moveTo(
                lerp(cx1, W * 0.68f, progress),
                lerp(H * 0.22f, H * 0.60f, progress)
            )
            lineTo(
                lerp(cx1, W * 0.68f, progress),
                lerp(H * 0.32f, H * 0.60f, progress)
            )
            lineTo(
                lerp(cx2, W * 0.68f, progress),
                lerp(H * 0.22f, H * 0.76f, progress)
            )
            lineTo(
                lerp(cx2, W * 0.85f, progress),
                lerp(H * 0.12f, H * 0.68f, progress)
            )
            close()
        }
        drawPath(
            path = path,
            color = color
        )
    }
}

/**
 * A highly refined, responsive, glassmorphic mode switch that toggles between
 * Video and Music modes. Features custom spring animations, dynamic glow,
 * and pure mathematical vector morphing of the icons on slide.
 */
@Composable
fun ModeSwitch(
    currentMode: HomeMode,
    onModeChange: (HomeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMusic = currentMode == HomeMode.MUSIC

    val progress by animateFloatAsState(
        targetValue = if (isMusic) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "mode_switch_progress"
    )

    val isLightTheme = com.raulshma.jellyplay.core.designsystem.theme.LocalIsLightTheme.current

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackBgColor = if (isLightTheme) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
    }

    // Dynamic background glow/shadow tint
    val glowColor = if (isMusic) primaryColor else tertiaryColor

    val interactionSource = remember { MutableInteractionSource() }
    val isTv = LocalTvMode.current
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleTransport)
    val musicModeLabel = stringResource(Res.string.a11y_mode_music)
    val videoModeLabel = stringResource(Res.string.a11y_mode_video)

    val width = 82.dp
    val height = 40.dp
    val thumbSize = 32.dp

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .tvFocusIndicator(tvFocusState, CircleShape)
            .clip(CircleShape)
            .background(trackBgColor)
            .shadow(elevation = 1.dp, shape = CircleShape)
            .then(tvFocusState.focusModifier)
            // a11y: a bare .clickable with no role/state announces this
            // Video/Music switch as an unlabeled button. toggleable with
            // Role.Switch (announces as a switch + on/off state)
            // preserving the existing interactionSource (so ripple/focus behavior
            // is unchanged) and a stateDescription naming the active mode.
            .toggleable(
                value = isMusic,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = {
                    onModeChange(if (isMusic) HomeMode.VIDEO else HomeMode.MUSIC)
                },
            )
            .semantics {
                stateDescription = if (isMusic) musicModeLabel else videoModeLabel
            }
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Underlay static background icons that reveal when the thumb slides away
        Box(modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = Tabler.Outline.Music,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 11.dp)
                    .size(18.dp)
            )
            Icon(
                imageVector = Tabler.Outline.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 11.dp)
                    .size(18.dp)
            )
        }

        Box(
            modifier = Modifier
                .offset {
                    val maxOffset = (width - thumbSize - 8.dp) // 82.dp - 32.dp - 8.dp = 42.dp
                    val xPx = progress * maxOffset.toPx()
                    // Mirror the thumb's travel in RTL: the parent Box aligns the thumb to
                    // TopStart (which becomes TopEnd visually in RTL), so a positive `x`
                    // pushes the thumb further off-screen. Negate to slide toward the visual
                    // start edge as `progress` increases — matches how CenterStart/CenterEnd
                    // icons are mirrored above.
                    val directedX = if (layoutDirection == LayoutDirection.Rtl) -xPx else xPx
                    IntOffset(
                        x = directedX.toInt(),
                        y = 0
                    )
                }
                .size(thumbSize)
                .shadow(
                    elevation = 6.dp,
                    shape = CircleShape,
                    ambientColor = glowColor.copy(alpha = 0.4f),
                    spotColor = glowColor.copy(alpha = 0.4f)
                )
                .background(
                    brush = Brush.linearGradient(
                        colors = if (isMusic) {
                            listOf(primaryColor, primaryColor.copy(alpha = 0.85f))
                        } else {
                            listOf(tertiaryColor, tertiaryColor.copy(alpha = 0.85f))
                        }
                    ),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            MorphingMusicVideoIcon(
                progress = progress,
                // The thumb fill is primary (music) / tertiary (video); the
                // glyph must ride each disc's matching on-color — onPrimary
                // on the tertiary disc vanished (V-12).
                color = if (isMusic) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onTertiary
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * The Expressive variant's floating mode switcher — the design's top-right
 * chrome pill: a translucent surfaceContainer capsule (1dp outlineVariant
 * ghost border, no shadow) holding music / movie / search segments at
 * 36dp. The active mode segment carries the neutral CTA fill; the search
 * segment expands the dock's search field (the caller keeps that state).
 * Rendered by the home dock only under the Expressive variant; every other
 * variant keeps the morphing [ModeSwitch] thumb.
 */
@Composable
fun ExpressiveModeSwitcherPill(
    currentMode: HomeMode,
    onModeChange: (HomeMode) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val musicLabel = stringResource(Res.string.a11y_mode_music)
    val videoLabel = stringResource(Res.string.a11y_mode_video)
    val searchLabel = stringResource(Res.string.home_search)
    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainer.copy(alpha = 0.8f),
        border = LocalThemeAppearance.current.chromeBorder(scheme.outlineVariant.copy(alpha = 0.4f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveModeSegment(
                selected = currentMode == HomeMode.MUSIC,
                contentDescription = musicLabel,
                onClick = { onModeChange(HomeMode.MUSIC) },
            ) {
                Icon(
                    imageVector = Tabler.Outline.Music,
                    contentDescription = null,
                    tint = if (currentMode == HomeMode.MUSIC) {
                        ExpressiveColors.onCtaNeutral
                    } else {
                        scheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            ExpressiveModeSegment(
                selected = currentMode == HomeMode.VIDEO,
                contentDescription = videoLabel,
                onClick = { onModeChange(HomeMode.VIDEO) },
            ) {
                Icon(
                    imageVector = Tabler.Outline.Movie,
                    contentDescription = null,
                    tint = if (currentMode == HomeMode.VIDEO) {
                        ExpressiveColors.onCtaNeutral
                    } else {
                        scheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            // Search segment: never selected — it expands the dock search.
            val searchFocusState = rememberTvFocusState()
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(searchFocusState.focusModifier)
                    .tvFocusIndicator(searchFocusState, CircleShape)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onSearch)
                    .semantics { contentDescription = searchLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ExpressiveModeSegment(
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val focusState = rememberTvFocusState()
    Box(
        modifier = Modifier
            .size(40.dp)
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, CircleShape)
            .clip(CircleShape)
            .background(if (selected) ExpressiveColors.ctaNeutral else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

