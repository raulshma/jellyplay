package com.raulshma.jellyplay.core.ui.animation

import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.contentSizeSpringSpec

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntSize

/**
 * No-clip content-size morph (ADR-0025 decision 11): with no explicit
 * [animationSpec] the settle character follows the dial via
 * [contentSizeSpringSpec] (calm / bouncy / snap per level).
 */
@Composable
fun Modifier.animateContentSizeNoClip(
    animationSpec: FiniteAnimationSpec<IntSize>? = null,
    alignment: Alignment = Alignment.TopCenter,
    isClipped: Boolean = false,
    finishedListener: ((initialValue: IntSize, targetValue: IntSize) -> Unit)? = null,
): Modifier {
    val resolvedSpec = animationSpec
        ?: contentSizeSpringSpec(LocalThemeAppearance.current.motion.level)
    return this
        .then(if (isClipped) Modifier.clipToBounds() else Modifier)
        .then(
            animateContentSize(
                animationSpec = resolvedSpec,
                alignment = alignment,
                finishedListener = finishedListener,
            )
        )
}
