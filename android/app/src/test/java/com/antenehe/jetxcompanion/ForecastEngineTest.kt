package com.antenehe.jetxcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastEngineTest {
    @Test fun doesNotShowEstimateBeforeFortyRounds() {
        assertNull(ForecastEngine.estimate((1..39).map { it.toDouble() }))
    }

    @Test fun appliesFiniteSampleConformalOrderStatisticCorrection() {
        val estimate = ForecastEngine.estimate((1..40).map { it.toDouble() })!!
        assertEquals(4.0, estimate.lower, 0.0001)
        assertEquals(37.0, estimate.upper, 0.0001)
        assertEquals(40, estimate.sampleCount)
        assertEquals(80, estimate.nominalCoveragePercent)
    }

    @Test fun usesOnlyMostRecentTwoHundredRounds() {
        val estimate = ForecastEngine.estimate((1..250).map { it.toDouble() })!!
        assertEquals(200, estimate.sampleCount)
        assertEquals("recent-window lower bound; estimate=$estimate", 70.0, estimate.lower, 0.0001)
        assertEquals(231.0, estimate.upper, 0.0001)
    }

    @Test fun walkForwardBacktestUsesOnlyEarlierRounds() {
        val result = ForecastEngine.walkForwardBacktest(List(45) { 2.0 })
        assertEquals(5, result.tested)
        assertEquals(5, result.covered)
        assertEquals(100.0, result.coveragePercent, 0.0001)
    }

    @Test fun backtestHasNoResultWithoutEnoughPriorRounds() {
        val result = ForecastEngine.walkForwardBacktest(List(39) { 2.0 })
        assertEquals(0, result.tested)
        assertEquals(0, result.covered)
    }

    @Test fun rejectsInvalidMisCoverage() {
        assertNull(ForecastEngine.estimate(List(50) { 2.0 }, misCoverage = 0.0))
        assertNull(ForecastEngine.estimate(List(50) { 2.0 }, misCoverage = 1.0))
    }

    @Test fun ignoresInvalidAndOutOfRangeObservations() {
        val values = List(40) { 2.0 } + listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.5, 1_000_001.0)
        val estimate = ForecastEngine.estimate(values)!!
        assertEquals(40, estimate.sampleCount)
        assertEquals(2.0, estimate.lower, 0.0001)
        assertEquals(2.0, estimate.upper, 0.0001)
    }

    @Test fun rejectsInsufficientWindowEvenWhenTotalHistoryIsLonger() {
        assertNull(ForecastEngine.estimate((1..100).map { it.toDouble() }, windowSize = 20))
    }
}
