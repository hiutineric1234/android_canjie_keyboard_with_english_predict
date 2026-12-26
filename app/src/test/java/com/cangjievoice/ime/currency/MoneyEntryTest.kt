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
            assertEquals(if (code in listOf("JPY","KRW")) 0 else 2, pad.result.substringAfter('.', "").length)
        }
    }
}
