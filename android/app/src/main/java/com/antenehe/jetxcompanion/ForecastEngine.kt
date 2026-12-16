package com.antenehe.jetxcompanion

/**
 * Rolling, distribution-free historical prediction interval.
 *
 * The most recent observations are treated as a calibration sample. The
 * finite-sample order-statistic correction gives marginal coverage under
 * exchangeability; it does not make an independent RNG outcome predictable.
 */
object ForecastEngine {
    data class Estimate(
        val lower: Double,
        val upper: Double,
        val sampleCount: Int,
        val nominalCoveragePercent: Int
    )

    data class Backtest(
        val covered: Int,
        val tested: Int
    ) {
        val coveragePercent: Double
            get() = if (tested == 0) 0.0 else covered.toDouble() * 100.0 / tested
    }

    const val MINIMUM_SAMPLES = 40
    const val WINDOW_SIZE = 200
    const val NOMINAL_COVERAGE_PERCENT = 80
    private const val DEFAULT_MIS_COVERAGE = 1.0 - NOMINAL_COVERAGE_PERCENT / 100.0

    fun estimate(
        chronologicalValues: List<Double>,
        minimumSamples: Int = MINIMUM_SAMPLES,
        windowSize: Int = WINDOW_SIZE,
        misCoverage: Double = DEFAULT_MIS_COVERAGE
    ): Estimate? {
        if (!misCoverage.isFinite() || misCoverage <= 0.0 || misCoverage >= 1.0) return null
        val required = minimumSamples.coerceAtLeast(1)
        val recent = chronologicalValues
            .filter(::isValidObservation)
            .takeLast(windowSize.coerceAtLeast(1))
        if (recent.size < required) return null

        val sorted = recent.sorted()
        // Split the allowed tail error evenly. The +1 is the finite-sample
        // conformal correction; floor keeps the two-sided tail error at or below alpha.
        val tailCount = kotlin.math.floor((sorted.size + 1) * misCoverage / 2.0).toInt()
        if (tailCount < 1 || tailCount * 2 > sorted.size) return null

        return Estimate(
            lower = sorted[tailCount - 1],
            upper = sorted[sorted.size - tailCount],
            sampleCount = sorted.size,
            nominalCoveragePercent = ((1.0 - misCoverage) * 100.0).toInt()
        )
    }

    /**
     * Strict chronological backtest. Each target is checked against a
     * conformal interval calibrated only on earlier observations.
     */
    fun walkForwardBacktest(
        chronologicalValues: List<Double>,
        minimumTrainingSamples: Int = MINIMUM_SAMPLES,
        windowSize: Int = WINDOW_SIZE,
        misCoverage: Double = DEFAULT_MIS_COVERAGE
    ): Backtest {
        val valid = chronologicalValues.filter(::isValidObservation)
        var covered = 0
        var tested = 0
        val startAt = minimumTrainingSamples.coerceAtLeast(1)
        for (index in startAt until valid.size) {
            val start = (index - windowSize.coerceAtLeast(1)).coerceAtLeast(0)
            val estimate = estimate(
                valid.subList(start, index),
                minimumSamples = minimumTrainingSamples,
                windowSize = windowSize,
                misCoverage = misCoverage
            ) ?: continue
            val actual = valid[index]
            if (actual >= estimate.lower && actual <= estimate.upper) covered++
            tested++
        }
        return Backtest(covered, tested)
    }

    private fun isValidObservation(value: Double): Boolean =
        value.isFinite() && value >= 1.0 && value <= 1_000_000.0
}
