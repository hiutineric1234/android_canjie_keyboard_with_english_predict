package com.cangjievoice.ime.currency

import org.junit.Assert.*
import org.junit.Test

class MoneyEntryTest {
    private val pad = MoneyEntry(RateTable.bundled)
    private fun type(value: String) = value.forEach { pad.input(it.toString()) }

    @Test fun firstTapReplacesExampleAndSwapKeepsTheInput() {
        type("100")
        assertEquals("100", pad.amount)
        assertEquals("HK$783.78", pad.formatted())
        pad.swap()
        assertEquals("100", pad.amount)
        assertEquals("US$12.76", pad.formatted())
        pad.select("HKD", false)
        assertEquals("USD", pad.from)
        assertEquals("HKD", pad.to)
    }

    @Test fun decimalZeroAndDeleteAreBounded() {
        type(".1.23456")
        assertEquals("0.1234", pad.amount)
        pad.input("⌫")
        assertEquals("0.123", pad.amount)
        pad.input("C")
        pad.input("00")
        type("00001234567890123")
        assertEquals("1234567890", pad.amount)
        repeat(15) { pad.input("⌫") }
        assertEquals("0", pad.amount)
        type("1.")
        assertEquals("7.84", pad.result)
    }

    @Test fun everyCurrencyCanBeSelectedAndInsertedWithItsUnit() {
        assertEquals("₺", MoneyEntry.unit("TRY"))
        for (code in RateTable.codes) {
            pad.select(code, false)
            assertEquals(code, pad.to)
            assertNotEquals(pad.from, pad.to)
            assertTrue(pad.formatted().startsWith(MoneyEntry.unit(code)))
            assertEquals(if (code in listOf("JPY", "KRW", "ISK")) 0 else 2, pad.result.substringAfter('.', "").length)
        }
    }

    @Test fun convertsTheLiveExpressionWithPrecedenceAndContinuesAfterEquals() {
        type("12.5+17.5×5")
        assertEquals("12.5+17.5×5", pad.amount)
        assertEquals("HK$783.78", pad.formatted())
        type("=")
        assertEquals("100", pad.amount)
        assertEquals("HK$783.78", pad.formatted())
        type("÷2-10=")
        assertEquals("40", pad.amount)
        type(".5")
        assertEquals("0.5", pad.amount)
    }

    @Test fun changingCurrenciesKeepsTheExpressionAndRecalculatesTheTotal() {
        type("10+90")
        pad.swap()
        assertEquals("10+90", pad.amount)
        assertEquals("US$12.76", pad.formatted())
        pad.select("TRY", true)
        pad.select("HKD", false)
        assertEquals("10+90", pad.amount)
        assertEquals("HK$15.19", pad.formatted())
    }

    @Test fun divisionKeepsPrecisionUntilTheCurrencyIsRounded() {
        pad.select("EUR", true)
        pad.select("IDR", false)
        type("1÷3×3000000")
        assertEquals("19709660000.00", pad.result)
        type("=")
        assertEquals("1000000", pad.amount)
        assertEquals("19709660000.00", pad.result)
    }

    @Test fun incompleteOperatorsAndDivisionByZeroNeverInsert() {
        type("8+=÷")
        assertEquals("8÷", pad.amount)
        assertNull(pad.error)
        assertFalse(pad.canInsert)
        assertEquals("", pad.result)
        assertEquals("", pad.formatted())
        type("0=")
        assertEquals("8÷0", pad.amount)
        assertNotNull(pad.error)
        assertFalse(pad.canInsert)
        assertEquals("", pad.result)
        assertEquals("", pad.formatted())
        type("⌫4=")
        assertTrue(pad.canInsert)
        assertNull(pad.error)
        assertEquals("2", pad.amount)
    }

    @Test fun signedTotalsAndDecimalOperandsRemainEditable() {
        type("-")
        assertFalse(pad.canInsert)
        type("2+.1256")
        assertEquals("-2+0.1256", pad.amount)
        type("=")
        assertEquals("-1.8744", pad.amount)
        assertTrue(pad.result.startsWith("-"))
        type("1=")
        assertEquals("1", pad.amount)
        type("-2=")
        assertEquals("-1", pad.amount)
    }

    @Test fun anEqualsChainUsesTheUnroundedTotalUntilTheFirstOperandIsEdited() {
        type("1÷3=×3=")
        assertEquals("1", pad.amount)
        type("-1=")
        assertEquals("0", pad.amount)
        repeat(24) { type("×.0001=") }
        assertEquals("0", pad.amount)
        assertNull(pad.error)
        type("1÷3=×⌫⌫")
        assertEquals("0.333333333333333", pad.amount)
        type("×3=")
        assertEquals("0.999999999999999", pad.amount)
    }

    @Test fun anUnrepresentablySmallTotalDoesNotAppearAsZero() {
        type("1÷9999999999÷9999999999=")
        assertNotNull(pad.error)
        assertFalse(pad.canInsert)
        assertEquals("", pad.result)
        assertNotEquals("0", pad.amount)
    }

    @Test fun excessOperandDigitsCannotSilentlyChangeTheConvertedAmount() {
        for (expr in listOf("12345678901", "1+12345678901", "1.12345", "2×.12345")) {
            type("C" + expr)
            assertNotNull(pad.error)
            assertFalse(pad.canInsert)
            assertEquals("", pad.formatted())
            type("⌫")
            assertNull(pad.error)
            assertTrue(pad.canInsert)
        }
    }

    @Test fun rejectsOverflowAndExcessivelyLongExpressionsAndClearsErrors() {
        type("9999999999×9999999999")
        assertFalse(pad.canInsert)
        assertNotNull(pad.error)
        assertEquals("", pad.result)
        type("C")
        assertTrue(pad.canInsert)
        assertNull(pad.error)
        type("1+".repeat(12))
        assertTrue(pad.amount.length <= 24)
        assertNotNull(pad.error)
        assertFalse(pad.canInsert)
        type("C1+1=")
        assertEquals("2", pad.amount)
        assertNull(pad.error)
    }
}
