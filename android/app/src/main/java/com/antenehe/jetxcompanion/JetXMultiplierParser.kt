package com.antenehe.jetxcompanion

object JetXMultiplierParser {
    data class Candidate(val value: Double, val score: Double)

    private val multiplierPattern =
        Regex("""(?i)(\\d{1,5}(?:[.,]\\d{1,3})?)\\s*[x×]""")

    fun parseLine(
        text: String,
        centerX: Double,
        centerY: Double,
        boxHeight: Int,
        frameWidth: Int,
        frameHeight: Int
    ): Candidate? {
        if (frameWidth <= 0 || frameHeight <= 0) return null
        if (centerX !in 0.12..0.88 || centerY !in 0.12..0.88) return null
        if (boxHeight < (frameHeight * 0.018).toInt().coerceAtLeast(15)) return null

        val match = multiplierPattern.find(text) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 1.0 || value > 100000.0) return null

        val centerDistance = kotlin.math.abs(centerX - 0.5) +
            kotlin.math.abs(centerY - 0.38) * 0.80
        val score = boxHeight.toDouble() * (1.4 - centerDistance).coerceAtLeast(0.25)
        return Candidate(value, score)
    }
}
