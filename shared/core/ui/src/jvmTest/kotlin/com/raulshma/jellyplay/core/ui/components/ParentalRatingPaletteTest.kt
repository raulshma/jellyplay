package com.raulshma.jellyplay.core.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class ParentalRatingPaletteTest {

    @Test
    fun classifiesGlobalRatingBoards() {
        // US MPAA & TV
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("G"))
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("TV-Y"))
        assertEquals(ParentalRatingTier.GUIDANCE, ParentalRatingPalette.classify("PG"))
        assertEquals(ParentalRatingTier.GUIDANCE, ParentalRatingPalette.classify("TV-PG"))
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("PG-13"))
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("TV-14"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("R"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("TV-MA"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("NC-17"))

        // UK BBFC
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("U"))
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("12A"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("15"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("18"))

        // DE FSK
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("FSK 0"))
        assertEquals(ParentalRatingTier.GUIDANCE, ParentalRatingPalette.classify("FSK 6"))
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("FSK 12"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("FSK 16"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("FSK 18"))

        // AU ACB / FR / JP / BR
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("MA15+"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("R18+"))
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("TP"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("R15+"))
        assertEquals(ParentalRatingTier.ALL_AGES, ParentalRatingPalette.classify("L"))
    }

    @Test
    fun stripsIsoCountryPrefixAndFallsBackToNumericAge() {
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("US-PG-13"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("GB-15"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("DE-FSK 16"))
        assertEquals(ParentalRatingTier.TEEN, ParentalRatingPalette.classify("13+"))
        assertEquals(ParentalRatingTier.OLDER_TEEN, ParentalRatingPalette.classify("16+"))
        assertEquals(ParentalRatingTier.MATURE, ParentalRatingPalette.classify("18+"))
    }

    @Test
    fun neutralForBlankOrUnrated() {
        assertEquals(ParentalRatingTier.NEUTRAL, ParentalRatingPalette.classify(null))
        assertEquals(ParentalRatingTier.NEUTRAL, ParentalRatingPalette.classify(""))
        assertEquals(ParentalRatingTier.NEUTRAL, ParentalRatingPalette.classify("NR"))
        assertEquals(ParentalRatingTier.NEUTRAL, ParentalRatingPalette.classify("Unrated"))
    }
}
