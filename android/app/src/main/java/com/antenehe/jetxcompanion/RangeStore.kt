package com.antenehe.jetxcompanion

import android.content.Context
import java.util.Locale

object RangeStore {
    private const val PREFS = "jx_range_local"
    private const val KEY_VALUES = "round_values"
    private const val LIMIT = 5000
    private const val MINIMUM = 30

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
        val latest = values(context).takeLast(200)
        if (latest.size < MINIMUM) return "30 ዙር ያስፈልጋል (" + latest.size + "/30)"
        val sorted = latest.sorted()
        return "የታሪክ ክልል: " + format(quantile(sorted, 0.10)) + "–" + format(quantile(sorted, 0.90))
    }

    fun panelRange(context: Context): String {
        val all = values(context)
        val estimate = ForecastEngine.estimate(all) ?: return "30 ዙር እስኪሞላ ይጠብቁ"
        return "ከ " + format(estimate.lower) + " እስከ " + format(estimate.upper)
    }

    fun panelSubtext(context: Context): String {
        val all = values(context)
        val estimate = ForecastEngine.estimate(all)
            ?: return "የተመዘገቡ ዙሮች: ${all.size} / ${ForecastEngine.MINIMUM_SAMPLES}  •  ግምት ለማሳየት ተጨማሪ ውሂብ ያስፈልጋል"
        val backtest = ForecastEngine.walkForwardBacktest(all)
        val coverage = if (backtest.tested > 0)
            " •  የቀድሞ የwalk-forward ሽፋን: " + String.format(Locale.US, "%.1f", backtest.coveragePercent) + "% (n=${backtest.tested})"
        else
            " •  የbacktest ውሂብ ገና አልበቃም"
        return "የተጠቀሙ ዙሮች: ${estimate.sampleCount} • 10ኛ–90ኛ percentile" + coverage
    }

    fun validationLine(context: Context): String {
        val all = values(context)
        if (all.size < 50) return "የholdout ሙከራ: 50 ዙር ያስፈልጋል (" + all.size + "/50)"
        val split = (all.size * 0.70).toInt().coerceAtLeast(1)
        val train = all.take(split).sorted()
        val test = all.drop(split)
        if (train.size < MINIMUM || test.isEmpty()) return "የholdout ሙከራ ገና አልበቃም"
        val low = quantile(train, 0.10)
        val high = quantile(train, 0.90)
        val coverage = test.count { it >= low && it <= high }.toDouble() / test.size * 100.0
        return "70/30 holdout ሽፋን: " + String.format(Locale.US, "%.1f", coverage) + "% (" + test.size + " test rounds)"
    }

    private fun quantile(sorted: List<Double>, probability: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val position = (sorted.size - 1) * probability
        val lower = position.toInt()
        val fraction = position - lower
        val upper = minOf(lower + 1, sorted.lastIndex)
        return sorted[lower] * (1.0 - fraction) + sorted[upper] * fraction
    }

    private fun format(value: Double): String = String.format(Locale.US, "%.2f×", value)
}
