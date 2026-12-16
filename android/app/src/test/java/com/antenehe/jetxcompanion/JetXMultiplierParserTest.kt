package com.antenehe.jetxcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JetXMultiplierParserTest {
    @Test fun parsesVisibleMultiplierWithX() {
        assertEquals(1.15, parse("1.15x").value, 0.0001)
    }

    @Test fun parsesDecimalCommaAndMultiplicationSign() {
        assertEquals(2.16, parse("2,16×").value, 0.0001)
    }

    @Test fun ignoresBetAmountAndCurrency() {
        assertNull(JetXMultiplierParser.parseLine("50.00 ETB", 0.5, 0.4, 30, 300, 300))
    }

    @Test fun ignoresHistoryChipOutsideCentralCrop() {
        assertNull(JetXMultiplierParser.parseLine("3.13x", 0.5, 0.05, 30, 300, 300))
    }

    @Test fun ignoresTextOutsideHorizontalFlightArea() {
        assertNull(JetXMultiplierParser.parseLine("3.13x", 0.95, 0.4, 30, 300, 300))
    }

    @Test fun ignoresValuesBelowOne() {
        assertNull(JetXMultiplierParser.parseLine("0.85x", 0.5, 0.4, 30, 300, 300))
    }

    private fun parse(text: String) =
        JetXMultiplierParser.parseLine(text, 0.5, 0.38, 30, 300, 300)!!
}
