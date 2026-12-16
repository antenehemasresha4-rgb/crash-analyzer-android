package com.antenehe.jetxcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastEngineTest {
    @Test fun doesNotShowEstimateBeforeThirtyRounds() {
        assertNull(ForecastEngine.estimate((1..29).map { it.toDouble() }))
    }

    @Test fun buildsTenToNinetyPercentileIntervalFromHistory() {
        val estimate = ForecastEngine.estimate((1..30).map { it.toDouble() })!!
        assertEquals(3.9, estimate.lower, 0.0001)
        assertEquals(27.1, estimate.upper, 0.0001)
        assertEquals(30, estimate.sampleCount)
    }

    @Test fun usesOnlyMostRecentTwoHundredRounds() {
        val values = (1..250).map { it.toDouble() }
        val estimate = ForecastEngine.estimate(values)!!
        assertEquals(200, estimate.sampleCount)
        assertEquals(55.9, estimate.lower, 0.0001)
        assertEquals(235.1, estimate.upper, 0.0001)
    }

    @Test fun walkForwardBacktestUsesOnlyEarlierRounds() {
        val values = List(35) { 2.0 }
        val result = ForecastEngine.walkForwardBacktest(values)
        assertEquals(5, result.tested)
        assertEquals(5, result.covered)
        assertEquals(100.0, result.coveragePercent, 0.0001)
    }

    @Test fun backtestHasNoResultWithoutEnoughPriorRounds() {
        val result = ForecastEngine.walkForwardBacktest(List(29) { 2.0 })
        assertEquals(0, result.tested)
        assertEquals(0, result.covered)
    }
}
