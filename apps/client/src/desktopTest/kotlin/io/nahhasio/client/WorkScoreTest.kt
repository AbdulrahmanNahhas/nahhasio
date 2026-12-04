package io.nahhasio.client

import io.nahhasio.client.api.model.Scores
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkScoreTest {
    @Test
    fun installmentTotalUsesCriterionWeightsAndRoundsOnce() {
        val first = Scores(8.0, 8.5, 7.5, 8.5, 8.0, 8.5, "2026-01-01")
        val second = first.copy(story = 7.5, characters = 8.0, originality = 7.5)
        assertEquals(8.1, installmentScore(criterionScores(first)))
        assertEquals(7.9, installmentScore(criterionScores(second)))
        assertEquals(2.5, installmentScore(criterionScores(Scores(10.0, 0.0, 0.0, 0.0, 0.0, 0.0, "2026-01-01"))))
    }

    @Test
    fun missingOrInvalidValuesKeepTheOtherCriteriaButHaveNoTotal() {
        val partial = Scores(0.0, null, 11.0, Double.NaN, 7.5, 8.5, "2026-01-01")
        assertEquals(listOf(0.0, null, null, null, 7.5, 8.5), criterionScores(partial))
        assertNull(installmentScore(criterionScores(partial)))
        assertNull(installmentScore(criterionScores(null)))
    }

    @Test
    fun criterionDisplayKeepsQuarterPointsWithoutTrailingZeros() {
        assertEquals("7.75", formatCriterionScore(7.75))
        assertEquals("8.25", formatCriterionScore(8.25))
        assertEquals("8.5", formatCriterionScore(8.5))
        assertEquals("8", formatCriterionScore(8.0))
    }
}
