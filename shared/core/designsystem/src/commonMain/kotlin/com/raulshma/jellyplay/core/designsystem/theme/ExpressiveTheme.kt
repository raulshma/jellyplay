package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The design-system colors that sit above the M3 roles (the design's `colors:`
 * accent block). [accent] is the sky-blue `#8EC4EC` (both modes' primary
 * container); [ctaNeutral] with [onCtaNeutral] ink is reserved for primary
 * Play pills and active track chips; [badgeAdmin]/[onBadgeAdmin] is the
 * muted-plum administrative badge (Admin / Direct Play); [statusOnline] is
 * the live-server green. Constant across light/dark, per the design tokens.
 */
object ExpressiveColors {
    val accent: Color = Color(0xFF8EC4EC)
    val ctaNeutral: Color = Color(0xFFD5D7D8)
    val onCtaNeutral: Color = Color(0xFF141516)
    val statusOnline: Color = Color(0xFF4CAF50)
    val badgeAdmin: Color = Color(0xFF342C46)
    val onBadgeAdmin: Color = Color(0xFFE1D4F7)
}

/** The design's 4px-base spacing scale (`spacing:` tokens). */
object ExpressiveSpacing {
    val gutterXs: Dp = 4.dp
    val gutterSm: Dp = 8.dp
    val gutterMd: Dp = 12.dp
    val gutterLg: Dp = 16.dp
    val gutterXl: Dp = 24.dp
    val section: Dp = 28.dp
    val pageMargin: Dp = 16.dp
}

/**
 * The design's motion durations (`motion:` tokens). Easings live on
 * [ExpressiveEmphasizedEasing] / [ExpressiveEmphasizedExitEasing].
 */
object ExpressiveMotionTokens {
    const val STATE_CHANGE_MILLIS: Int = 120
    const val SURFACE_ENTER_MILLIS: Int = 280
    const val SURFACE_EXIT_MILLIS: Int = 180
    const val SCRUBBER_WAVE_MILLIS: Int = 400
}

/** `cubic-bezier(0.2, 0, 0, 1)` — state-change and surface-enter. */
val ExpressiveEmphasizedEasing: CubicBezierEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** `cubic-bezier(0.3, 0, 1, 1)` — surface-exit. */
val ExpressiveEmphasizedExitEasing: CubicBezierEasing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

/**
 * The variant's [MotionScheme]: every slot is the design's tween curve at its
 * token duration (state-change 120ms fast, surface-enter 280ms default,
 * surface-exit 180ms slow), selected only while motion is not reduced (the
 * [motionSchemeFor] fold keeps [ReducedMotionScheme] winning).
 */
@Suppress("UNCHECKED_CAST")
internal val DesignSystemMotionScheme: MotionScheme = object : MotionScheme {
    private val defaultSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_ENTER_MILLIS,
        easing = ExpressiveEmphasizedEasing,
    )
    private val fastSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.STATE_CHANGE_MILLIS,
        easing = ExpressiveEmphasizedEasing,
    )
    private val slowSpec = tween<Any>(
        durationMillis = ExpressiveMotionTokens.SURFACE_EXIT_MILLIS,
        easing = ExpressiveEmphasizedExitEasing,
    )

    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        defaultSpec as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        fastSpec as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        slowSpec as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        defaultSpec as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        fastSpec as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        slowSpec as FiniteAnimationSpec<T>
}

/**
 * The Expressive variant's fixed schemes — the design's light/dark palettes
 * role-for-role (no generator, no accent picker: the sky primary, plum
 * tertiary and neutral CTA are the identity). Dark is the OLED-first canvas:
 * `#121314` base with `#0D0E0F`–`#343536` tonal containers.
 */
fun getExpressiveColorScheme(isDark: Boolean): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = Color(0xFFB6DFFF),
        onPrimary = Color(0xFF00344D),
        primaryContainer = Color(0xFF8EC4EC),
        onPrimaryContainer = Color(0xFF0E5274),
        secondary = Color(0xFFB5C9DB),
        onSecondary = Color(0xFF1F3240),
        secondaryContainer = Color(0xFF384B5A),
        onSecondaryContainer = Color(0xFFA7BBCC),
        tertiary = Color(0xFFE1D4F7),
        onTertiary = Color(0xFF342C46),
        tertiaryContainer = Color(0xFFC4B9DA),
        onTertiaryContainer = Color(0xFF514864),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF121314),
        onBackground = Color(0xFFE3E2E3),
        surface = Color(0xFF121314),
        onSurface = Color(0xFFE3E2E3),
        surfaceVariant = Color(0xFF41484E),
        onSurfaceVariant = Color(0xFFC1C7CE),
        surfaceDim = Color(0xFF121314),
        surfaceBright = Color(0xFF38393A),
        outline = Color(0xFF8B9198),
        outlineVariant = Color(0xFF41484E),
        surfaceContainerLowest = Color(0xFF0D0E0F),
        surfaceContainerLow = Color(0xFF1B1C1D),
        surfaceContainer = Color(0xFF1F2021),
        surfaceContainerHigh = Color(0xFF292A2B),
        surfaceContainerHighest = Color(0xFF343536),
        inverseSurface = Color(0xFFE3E2E3),
        inverseOnSurface = Color(0xFF303031),
        inversePrimary = Color(0xFF296487),
        scrim = Color(0xFF000000),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF296487),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF8EC4EC),
        onPrimaryContainer = Color(0xFF0E5274),
        secondary = Color(0xFF4D6170),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFCEE2F4),
        onSecondaryContainer = Color(0xFF526574),
        tertiary = Color(0xFF635A77),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFC4B9DA),
        onTertiaryContainer = Color(0xFF514864),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        background = Color(0xFFFAF9FA),
        onBackground = Color(0xFF1B1C1D),
        surface = Color(0xFFFAF9FA),
        onSurface = Color(0xFF1B1C1D),
        surfaceVariant = Color(0xFFDDE3EB),
        onSurfaceVariant = Color(0xFF41484E),
        surfaceDim = Color(0xFFDBDADB),
        surfaceBright = Color(0xFFFAF9FA),
        outline = Color(0xFF6E747A),
        outlineVariant = Color(0xFFC1C7CE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF5F3F4),
        surfaceContainer = Color(0xFFEFEDEE),
        surfaceContainerHigh = Color(0xFFE9E8E9),
        surfaceContainerHighest = Color(0xFFE3E2E3),
        inverseSurface = Color(0xFF303031),
        inverseOnSurface = Color(0xFFF2F0F1),
        inversePrimary = Color(0xFF97CDF5),
        scrim = Color(0xFF000000),
    )
}

/**
 * Expressive typography — Radio Canada Big display/headline, Plus Jakarta
 * Sans title/body/label, at the design's sizes, weights and tracking
 * token-for-token. MD3 slot mapping: displayLarge=display-lg (44/48),
 * displayMedium=display-md (36/40), displaySmall=display-lg-mobile (32/36,
 * the hero-title token), then headline/title/body/label straight across.
 * [variantTypography] seats display/headline on the display family and
 * body/label on the body family; the tweak re-seats title on the body
 * family (the design's title face) and stamps every token's metrics.
 */
val ExpressiveTypography: Typography
    @Composable get() = expressiveTypography(JellyPlayTypography, expressiveDisplayFontFamily, expressiveBodyFontFamily)

/**
 * The pure builder behind [ExpressiveTypography] (the [variantTypography]
 * pattern): base and families arrive as parameters so the token metrics
 * stay unit-testable without a composition.
 */
internal fun expressiveTypography(base: Typography, display: FontFamily, body: FontFamily): Typography =
    variantTypography(base, display, body) {
            copy(
                displayLarge = displayLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 44.sp,
                    lineHeight = 48.sp,
                    letterSpacing = (-0.5).sp,
                    textGeometricTransform = null,
                ),
                displayMedium = displayMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    letterSpacing = (-0.4).sp,
                    textGeometricTransform = null,
                ),
                displaySmall = displaySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    letterSpacing = (-0.4).sp,
                ),
                headlineLarge = headlineLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-0.2).sp,
                ),
                headlineMedium = headlineMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    letterSpacing = (-0.15).sp,
                ),
                headlineSmall = headlineSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    letterSpacing = 0.sp,
                ),
                titleLarge = titleLarge.copy(
                    fontFamily = body,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    letterSpacing = 0.sp,
                ),
                titleMedium = titleMedium.copy(
                    fontFamily = body,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    letterSpacing = 0.sp,
                ),
                titleSmall = titleSmall.copy(
                    fontFamily = body,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.1.sp,
                ),
                bodyLarge = bodyLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    letterSpacing = 0.sp,
                ),
                bodyMedium = bodyMedium.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.1.sp,
                ),
                bodySmall = bodySmall.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.15.sp,
                ),
                labelLarge = labelLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.1.sp,
                ),
                labelMedium = labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.2.sp,
                ),
                labelSmall = labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.25.sp,
                ),
            )
    }

/**
 * The design's mono token (`mono-sm`: Fira Code 12/16 regular) — stream
 * specs, server URLs and tabular playback timestamps. MD3 has no mono slot,
 * so consumers apply this style (or copy a typography slot's metrics onto
 * [expressiveMonoFontFamily]) under the Expressive variant.
 */
val ExpressiveMonoStyle: TextStyle
    @Composable get() = expressiveMonoStyle(expressiveMonoFontFamily)

/** The pure builder behind [ExpressiveMonoStyle] (testable without composition). */
internal fun expressiveMonoStyle(family: FontFamily): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.sp,
)
