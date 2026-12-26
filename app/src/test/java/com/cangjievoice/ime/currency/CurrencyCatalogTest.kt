package com.cangjievoice.ime.currency

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrencyCatalogTest {
    private val catalog = CurrencyCatalog

    @Test fun emptySearchKeepsTheOriginalSixteenAtTheFront() {
        val original = "USD HKD CNY JPY EUR GBP AUD CAD SGD KRW THB NZD TRY CHF MYR PHP".split(' ')
        assertEquals(original, catalog.search("").take(16))
        assertEquals(RateTable.codes, catalog.search("   "))
        assertEquals(30, catalog.codes.distinct().size)
    }

    @Test fun everyCurrencyIsSearchableByCodeAndChineseName() {
        for (code in catalog.codes) {
            assertEquals(code, catalog.search(code.lowercase()).first())
            assertEquals(code, catalog.search(catalog.name(code)).first())
            assertTrue(catalog.unit(code).isNotBlank())
        }
    }

    @Test fun matchesPartialCodesCountriesEnglishNamesAndAliases() {
        for ((query, first) in listOf(
            "hk" to "HKD", "HONG KONG" to "HKD", "hongkongdollar" to "HKD",
            " rMb " to "CNY", "yuan" to "CNY", "人民" to "CNY", "英國" to "GBP",
            "LIRA" to "TRY", "Turkish Lira" to "TRY", "₺" to "TRY", "turk" to "TRY",
            "印度" to "INR", "rupee" to "INR", "indo" to "IDR", "rupiah" to "IDR",
            "iceland" to "ISK", "south africa" to "ZAR", "zar" to "ZAR",
        )) assertEquals(query, first, catalog.search(query).firstOrNull())
    }

    @Test fun partialMatchesFavorCodesAndPreserveOrderForTies() {
        assertEquals("INR", catalog.search("in").first())
        assertEquals(listOf("PHP", "MXN"), catalog.search("peso"))
        assertEquals(listOf("USD", "HKD", "AUD", "CAD", "SGD", "NZD"), catalog.search("dollar"))
        assertTrue(catalog.search("xyz").isEmpty())
        assertTrue(catalog.search(".*").isEmpty())
    }

    @Test fun usesIsoMinorUnitsAndDistinctCurrencyLabels() {
        assertEquals(listOf("JPY", "KRW", "ISK"), catalog.codes.filter { catalog.decimals(it) == 0 })
        assertTrue(catalog.codes.all { catalog.decimals(it) in listOf(0, 2) })
        assertEquals(catalog.codes.size, catalog.codes.map { catalog.unit(it).trim() }.distinct().size)
        assertEquals("₺", catalog.unit("TRY"))
        assertEquals("₹", catalog.unit("INR"))
        assertEquals("ISK ", catalog.unit("ISK"))
    }
}
