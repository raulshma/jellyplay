package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder

/**
 * Tier classification for global parental / content ratings (US MPAA/TV, UK BBFC,
 * DE FSK, FR CSA, AU ACB, CA CHVRS/Provincial, JP Eirin, KR KMRB, NL Kijkwijzer,
 * ES ICAA, IT MiC, BR ClassInd, and numeric age labels).
 */
enum class ParentalRatingTier {
    /** All ages / children / family (G, U, TV-G, TV-Y, FSK 0/6, L, APTA, …). */
    ALL_AGES,
    /** Parental guidance suggested (PG, TV-PG, PG12, 7/9/10, …). */
    GUIDANCE,
    /** Young teen / 12–14 (PG-13, TV-14, 12/12A, FSK 12, M, 14A, …). */
    TEEN,
    /** Older teen / 15–16 (15, FSK 16, MA15+, 16, …). */
    OLDER_TEEN,
    /** Mature / adult / 17–18+ (R, NC-17, TV-MA, 18, FSK 18, R18+, X, …). */
    MATURE,
    /** Unrated / NR / Approved / unknown board code. */
    NEUTRAL,
}

@Immutable
data class ParentalRatingColors(
    val tier: ParentalRatingTier,
    val container: Color,
    val content: Color,
    val border: Color,
)

/**
 * Pure, board-aware parental rating color palette shared by poster cards,
 * detail headers, preview overlays, the Pause Details overlay, and the 5-second
 * playback-start advisory card.
 */
object ParentalRatingPalette {
    private val AllAgesColors = ParentalRatingColors(
        tier = ParentalRatingTier.ALL_AGES,
        container = Color(0xFF1B5E20).copy(alpha = 0.88f),
        content = Color(0xFFE8F5E9),
        border = Color(0xFF66BB6A).copy(alpha = 0.70f),
    )

    private val GuidanceColors = ParentalRatingColors(
        tier = ParentalRatingTier.GUIDANCE,
        container = Color(0xFF0D47A1).copy(alpha = 0.88f),
        content = Color(0xFFE3F2FD),
        border = Color(0xFF42A5F5).copy(alpha = 0.70f),
    )

    private val TeenColors = ParentalRatingColors(
        tier = ParentalRatingTier.TEEN,
        container = Color(0xFF7A4F01).copy(alpha = 0.90f),
        content = Color(0xFFFFF8E1),
        border = Color(0xFFFFCA28).copy(alpha = 0.75f),
    )

    private val OlderTeenColors = ParentalRatingColors(
        tier = ParentalRatingTier.OLDER_TEEN,
        container = Color(0xFFBF360C).copy(alpha = 0.90f),
        content = Color(0xFFFBE9E7),
        border = Color(0xFFFF7043).copy(alpha = 0.75f),
    )

    private val MatureColors = ParentalRatingColors(
        tier = ParentalRatingTier.MATURE,
        container = Color(0xFF8E0000).copy(alpha = 0.92f),
        content = Color(0xFFFFEBEE),
        border = Color(0xFFEF5350).copy(alpha = 0.80f),
    )

    private val NeutralColors = ParentalRatingColors(
        tier = ParentalRatingTier.NEUTRAL,
        container = Color(0xFF37474F).copy(alpha = 0.86f),
        content = Color(0xFFECEFF1),
        border = Color(0xFF90A4AE).copy(alpha = 0.55f),
    )

    private val ALL_AGES_CODES = setOf(
        "G", "TV-G", "TV-Y", "TV-Y7", "TV-Y7-FV", "U", "UC", "TP", "AL", "L",
        "APTA", "ALL", "T", "BA", "FSK 0", "FSK0",
        "0", "0+", "3", "3+", "4", "4+", "C", "C8", "E", "E10+",
        "G/PG", "GENERAL", "K-7", "S", "B",
    )

    private val GUIDANCE_CODES = setOf(
        "PG", "TV-PG", "PG12", "PG-12", "PG 12", "FSK 6", "FSK6",
        "6", "6+", "7", "7+", "8", "8+",
        "9", "9+", "10", "10+", "11", "11+", "6A", "BTL", "P",
    )

    private val TEEN_CODES = setOf(
        "PG-13", "PG13", "PG 13", "TV-14", "12", "12+", "12A", "12PG", "13", "13+",
        "14", "14+", "14A", "FSK 12", "FSK12", "M", "VM14", "M/12", "M/14",
        "K-12", "R12", "R-12", "B15",
    )

    private val OLDER_TEEN_CODES = setOf(
        "15", "15+", "15A", "16", "16+", "FSK 16", "FSK16", "MA", "MA 15+",
        "MA15+", "MA-15+", "R15+", "R-15+", "R15", "M/16", "K-16", "VM16",
    )

    private val MATURE_CODES = setOf(
        "R", "NC-17", "NC17", "TV-MA", "X", "XXX", "17", "17+", "18", "18+",
        "18A", "19", "19+", "21", "21+", "FSK 18", "FSK18", "R18", "R18+",
        "R 18+", "R-18", "R-18+", "X 18+", "X18+", "VM18", "M/18", "K-18",
        "ADULT", "MATURE", "AO", "C18", "D",
    )

    /**
     * Classifies an arbitrary Jellyfin `OfficialRating` string (optionally
     * prefixed with a country/board tag such as `"US-PG-13"`, `"GB-15"`,
     * `"DE-FSK 12"`, `"AU-MA 15+"`) into its [ParentalRatingTier].
     */
    fun classify(rating: String?): ParentalRatingTier {
        val raw = rating?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return ParentalRatingTier.NEUTRAL
        val normalized = raw
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
        classifyExact(normalized)?.let { return it }

        // Strip common ISO-2 / board prefixes like "US-", "GB-", "DE-", "AU-", "CA-", "FR-", "JP-", "KR-", "NL-", "BR-", "ES-", "IT-"
        val stripped = normalized
            .replace(Regex("^(US|UK|GB|DE|FR|AU|CA|JP|KR|NL|ES|IT|BR|NZ|SE|NO|DK|FI|PL|PT|IE|BE|CH|AT|IN|SG|HK|TW|MX|AR|ZA)[\\s:-]+"), "")
            .trim()
        if (stripped != normalized) {
            classifyExact(stripped)?.let { return it }
        }

        // Numeric fallback for ratings containing an explicit minimum age (e.g. "FSK ab 16", "14 anos")
        val ageMatch = Regex("\\b(\\d{1,2})\\+?\\b").find(stripped)?.groupValues?.get(1)?.toIntOrNull()
        if (ageMatch != null) {
            return when {
                ageMatch <= 6 -> ParentalRatingTier.ALL_AGES
                ageMatch <= 11 -> ParentalRatingTier.GUIDANCE
                ageMatch <= 14 -> ParentalRatingTier.TEEN
                ageMatch <= 16 -> ParentalRatingTier.OLDER_TEEN
                else -> ParentalRatingTier.MATURE
            }
        }
        return ParentalRatingTier.NEUTRAL
    }

    private fun classifyExact(code: String): ParentalRatingTier? = when {
        code in MATURE_CODES -> ParentalRatingTier.MATURE
        code in OLDER_TEEN_CODES -> ParentalRatingTier.OLDER_TEEN
        code in TEEN_CODES -> ParentalRatingTier.TEEN
        code in GUIDANCE_CODES -> ParentalRatingTier.GUIDANCE
        code in ALL_AGES_CODES -> ParentalRatingTier.ALL_AGES
        else -> null
    }

    fun colorsFor(rating: String?): ParentalRatingColors = when (classify(rating)) {
        ParentalRatingTier.ALL_AGES -> AllAgesColors
        ParentalRatingTier.GUIDANCE -> GuidanceColors
        ParentalRatingTier.TEEN -> TeenColors
        ParentalRatingTier.OLDER_TEEN -> OlderTeenColors
        ParentalRatingTier.MATURE -> MatureColors
        ParentalRatingTier.NEUTRAL -> NeutralColors
    }
}

/**
 * Compact parental-rating pill that renders either board-aware semantic colors
 * (when [colored] is true) or a quiet neutral chrome pill (when [colored] is
 * false). [colored] defaults to the `colored_ratings_enabled` pref
 * ([LocalColoredRatingsEnabled], provided at the theme root), so every pill
 * site — detail header, player OSD, pause details, advisory card — follows
 * the one setting; only a site with its own reason passes the flag.
 */
@Composable
fun ParentalRatingPill(
    rating: String,
    colored: Boolean = LocalColoredRatingsEnabled.current,
    modifier: Modifier = Modifier,
) {
    val trimmed = rating.trim()
    if (trimmed.isEmpty()) return
    val colors = remember(trimmed, colored) {
        if (colored) ParentalRatingPalette.colorsFor(trimmed) else null
    }
    val containerColor = colors?.container ?: MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
    val contentColor = colors?.content ?: MaterialTheme.colorScheme.onSurface
    // 0.75 (not the shipped 0.45): over artwork the neutral pill's outline
    // nearly vanished, leaving the text floating on the container fill.
    val borderColor = colors?.border ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)

    Surface(
        modifier = modifier,
        shape = ShapeCache.smooth8,
        color = containerColor,
        border = LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, borderColor)),
    ) {
        Text(
            text = trimmed,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}
