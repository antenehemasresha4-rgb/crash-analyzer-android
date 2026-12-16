package com.antenehe.jetxcompanion

import android.content.Context
import java.util.Locale

object RangeStore {
    private const val PREFS = "jx_range_local"
    private const val KEY_VALUES = "round_values"
    private const val LIMIT = 5000
    private const val MINIMUM = ForecastEngine.MINIMUM_SAMPLES

    fun values(context: Context): List<Double> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_VALUES, "").orEmpty()
        return raw.split(",").mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it.isFinite() && it >= 1.0 && it <= 1000000.0 }.takeLast(LIMIT)
    }

    fun append(context: Context, additions: List<Double>) {
        val valid = additions.filter { it.isFinite() && it >= 1.0 && it <= 1000000.0 }
        if (valid.isEmpty()) return
        val all = (values(context) + valid).takeLast(LIMIT)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_VALUES, all.joinToString(",")).apply()
    }

    fun undo(context: Context) {
        val all = values(context).dropLast(1)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_VALUES, all.joinToString(",")).apply()
    }

    fun count(context: Context): Int = values(context).size

    fun line(context: Context): String {
        val all = values(context)
        val estimate = ForecastEngine.estimate(all)
            ?: return "40 ዙር ያስፈልጋል (" + all.size + "/40)"
        return "የታሪክ 80% ክልል: " + format(estimate.lower) + "–" + format(estimate.upper)
    }

    fun panelRange(context: Context): String {
        val estimate = ForecastEngine.estimate(values(context))
            ?: return "40 ዙር እስኪሞላ ይጠብቁ"
        return "ከ " + format(estimate.lower) + " እስከ " + format(estimate.upper)
    }

    fun panelStatus(context: Context): String {
        val all = values(context)
        val estimate = ForecastEngine.estimate(all)
            ?: return "LIVE READING • CALIBRATING ${all.size}/${MINIMUM}"
        return "FORECAST ACTIVE • HISTORICAL 80% RANGE • n=${estimate.sampleCount}"
    }

    fun panelSubtext(context: Context): String {
        val all = values(context)
        val estimate = ForecastEngine.estimate(all)
            ?: return "የተመዘገቡ ዙሮች: ${all.size} / ${MINIMUM} • በቂ የcalibration ውሂብ ያስፈልጋል"
        val backtest = ForecastEngine.walkForwardBacktest(all)
        val coverage = if (backtest.tested > 0) {
            " • የታሪክ walk-forward ሽፋን: " +
                String.format(Locale.US, "%.1f", backtest.coveragePercent) +
                "% (n=${backtest.tested})"
        } else {
            " • የwalk-forward ሙከራ ገና አልበቃም"
        }
        return "FORECAST ACTIVE • 80% የታሪክ ክልል • ${estimate.sampleCount} ዙሮች" + coverage
    }

    fun validationLine(context: Context): String {
        val all = values(context)
        if (all.size < 50) return "የholdout ሙከራ: 50 ዙር ያስፈልጋል (" + all.size + "/50)"
        val split = (all.size * 0.70).toInt().coerceAtLeast(1)
        val train = all.take(split)
        val test = all.drop(split)
        val estimate = ForecastEngine.estimate(train) ?: return "የholdout ሙከራ ገና አልበቃም"
        val coverage = test.count { it >= estimate.lower && it <= estimate.upper }.toDouble() / test.size * 100.0
        return "70/30 holdout ሽፋን: " + String.format(Locale.US, "%.1f", coverage) +
            "% (" + test.size + " test rounds)"
    }

    private fun format(value: Double): String = String.format(Locale.US, "%.2f×", value)
}
