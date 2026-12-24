package com.cangjievoice.ime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimpleCalculatorTest {
    @Test
    fun replacementPreservesSpacesAndEarlierNumbers() {
        val source = "order 42 12 + 3  "
        val match = requireNotNull(SimpleCalculator.extractTrailingExpression(source))
        assertEquals("order 42 15  ", source.dropLast(match.sourceLength) + match.replacement)
        assertEquals("15", match.result)
    }

    @Test
    fun ignoresTruncatedExpressionButAcceptsShortSuffix() {
        val long = "1+".repeat(40) + "1"
        assertNull(SimpleCalculator.extractTrailingExpression(long))
        assertEquals(CalcMatch("3+4", "7"), SimpleCalculator.extractTrailingExpression("$long: 3+4"))
    }


    @Test
    fun respectsOperatorPrecedenceAndParentheses() {
        assertEquals(CalcMatch("12+34*2", "80"), SimpleCalculator.extractTrailingExpression("12+34*2"))
        assertEquals(CalcMatch("(12+34)*2", "92"), SimpleCalculator.extractTrailingExpression("(12+34)*2"))
    }

    @Test
    fun handlesExactDecimalsAndDivisionRounding() {
        assertEquals(CalcMatch("0.1+0.2", "0.3"), SimpleCalculator.extractTrailingExpression("0.1+0.2"))
        assertEquals(CalcMatch("10/4", "2.5"), SimpleCalculator.extractTrailingExpression("10/4"))
        assertEquals(CalcMatch("10/3", "3.33333333"), SimpleCalculator.extractTrailingExpression("10/3"))
    }

    @Test
    fun extractsTrailingExpressionFromProse() {
        assertEquals(
            CalcMatch("120+35*2", "190"),
            SimpleCalculator.extractTrailingExpression("Total is 120+35*2"),
        )
    }

    @Test
    fun handlesNegativeStartAndUnicodeOperators() {
        assertEquals(CalcMatch("-5+12", "7"), SimpleCalculator.extractTrailingExpression("-5+12"))
        assertEquals(CalcMatch("6×7÷2", "21"), SimpleCalculator.extractTrailingExpression("6×7÷2"))
    }

    @Test
    fun rejectsPlainNumbersIncompleteAndInvalidExpressions() {
        assertNull(SimpleCalculator.extractTrailingExpression("91234567"))
        assertNull(SimpleCalculator.extractTrailingExpression("-5"))
        assertNull(SimpleCalculator.extractTrailingExpression("12+"))
        assertNull(SimpleCalculator.extractTrailingExpression("10/0"))
        assertNull(SimpleCalculator.extractTrailingExpression("hello"))
    }
}
