package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 3.4 folds: household average, rating validity, kind parsing. */
class SocialModelsTest {

    private fun review(id: String, rating: Double?) =
        UserReview(id = id, userId = "u$id", itemId = "item-1", rating = rating)

    @Test
    fun householdAverage_ScalesStarsToTen() {
        assertNull(householdAverageOf(emptyList()))
        assertNull(householdAverageOf(listOf(review("1", null))))
        assertEquals(9.0, householdAverageOf(listOf(review("1", 5.0), review("2", 4.0))))
        assertEquals(8.5, householdAverageOf(listOf(review("1", 5.0), review("2", 3.5))))
        assertEquals(8.3, householdAverageOf(listOf(review("1", 4.5), review("2", 4.0), review("3", 4.0))))
    }

    @Test
    fun ratingValidity_StepsAndBand() {
        assertTrue(isValidReviewRating(null))
        assertTrue(isValidReviewRating(1.0))
        assertTrue(isValidReviewRating(4.5))
        assertTrue(isValidReviewRating(5.0))
        assertFalse(isValidReviewRating(0.5))
        assertFalse(isValidReviewRating(5.5))
        assertFalse(isValidReviewRating(4.3))
    }

    @Test
    fun kindWireRoundTrip() {
        assertEquals(ActivityKind.WATCHED, ActivityKind.fromWireKey("watched"))
        assertEquals(ActivityKind.FAVORITED, ActivityKind.fromWireKey("Favorited"))
        assertEquals(ActivityKind.REVIEWED, ActivityKind.fromWireKey("reviewed"))
        assertNull(ActivityKind.fromWireKey("bogus"))
    }

    @Test
    fun stepsCoverTheContractBand() {
        assertEquals(9, USER_REVIEW_RATING_STEPS.size)
        assertEquals(1.0, USER_REVIEW_RATING_STEPS.first())
        assertEquals(5.0, USER_REVIEW_RATING_STEPS.last())
        assertTrue(USER_REVIEW_RATING_STEPS.all { isValidReviewRating(it) })
    }
}
