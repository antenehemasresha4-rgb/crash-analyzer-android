package com.antenehe.jetxcompanion

/**
 * A historical quantile interval from previously observed rounds.
 * It is a descriptive estimate only; it cannot observe or predict JetX's RNG.
 */
object ForecastEngine {
    data class Estimate(
        val lower: Double,
        val upper: Double,
        val sampleCount: Int
    )

    data class Backtest(
        val covered: Int,
        val tested: Int
    ) {
        val coveragePercent: Double
            get() = if (tested == 0) 0.0 else covered.toDouble() * 100.0 / tested
    }

    const val MINIMUM_SAMPLES = 30
    const val WINDOW_SIZE = 200

    fun estimate(
        chronologicalValues: List<Double>,
        minimumSamples: Int = MINIMUM_SAMPLES,
        windowSize: Int = WINDOW_SIZE
    ): Estimate? {
        val recent = chronologicalValues
            .filter { it.isFinite() && it >= 1.0 && it <= 1_000_000.0 }
            .takeLast(windowSize.coerceAtLeast(1))
        if (recent.size < minimumSamples) return null

        val sorted = recent.sorted()
        return Estimate(
            lower = quantile(sorted, 0.10),
            upper = quantile(sorted, 0.90),
            sampleCount = recent.size
        )
    }

    /**
     * Walk-forward test: each outcome is checked against an interval built only
     * from earlier outcomes. No future values are used to build that interval.
     */
    fun walkForwardBacktest(
        chronologicalValues: List<Double>,
        minimumTrainingSamples: Int = MINIMUM_SAMPLES,
        windowSize: Int = WINDOW_SIZE
    ): Backtest {
        val valid = chronologicalValues.filter {
            it.isFinite() && it >= 1.0 && it <= 1_000_000.0
        }
        var covered = 0
        var tested = 0
        for (index in minimumTrainingSamples.coerceAtLeast(1) until valid.size) {
            val start = (index - windowSize.coerceAtLeast(1)).coerceAtLeast(0)
            val estimate = estimate(
                valid.subList(start, index),
                minimumSamples = minimumTrainingSamples,
                windowSize = windowSize
            ) ?: continue
            val actual = valid[index]
            if (actual >= estimate.lower && actual <= estimate.upper) covered++
            tested++
        }
        return Backtest(covered, tested)
    }

    private fun quantile(sorted: List<Double>, probability: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val position = (sorted.size - 1) * probability.coerceIn(0.0, 1.0)
        val lowerIndex = position.toInt()
        val fraction = position - lowerIndex
        val upperIndex = minOf(lowerIndex + 1, sorted.lastIndex)
        return sorted[lowerIndex] * (1.0 - fraction) + sorted[upperIndex] * fraction
    }
}
