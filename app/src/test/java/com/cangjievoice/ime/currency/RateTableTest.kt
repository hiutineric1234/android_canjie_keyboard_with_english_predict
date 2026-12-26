package com.cangjievoice.ime.currency

import java.math.BigDecimal
import java.math.MathContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class RateTableTest {
    private val base = RateTable.bundled
    private val today = "2026-12-26"

    // ECB daily feed for 24 December 2026.
    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gesmes:Envelope xmlns:gesmes="http://www.gesmes.org/xml/2002-08-01" xmlns="http://www.ecb.int/vocabulary/2002-08-01/eurofxref">
          <gesmes:subject>Reference rates</gesmes:subject>
          <gesmes:Sender><gesmes:name>European Central Bank</gesmes:name></gesmes:Sender>
          <Cube>
            <Cube time='2026-12-24'>
              <Cube currency='USD' rate='1.0695'/>
              <Cube currency='JPY' rate='173.21'/>
              <Cube currency='CZK' rate='24.493'/>
              <Cube currency='DKK' rate='7.4748'/>
              <Cube currency='GBP' rate='0.83718'/>
              <Cube currency='HUF' rate='365.58'/>
              <Cube currency='PLN' rate='4.4243'/>
              <Cube currency='RON' rate='5.3489'/>
              <Cube currency='SEK' rate='11.2380'/>
              <Cube currency='CHF' rate='0.9249'/>
              <Cube currency='ISK' rate='135.80'/>
              <Cube currency='NOK' rate='10.6640'/>
              <Cube currency='TRY' rate='55.1905'/>
              <Cube currency='AUD' rate='1.6412'/>
              <Cube currency='BRL' rate='6.0418'/>
              <Cube currency='CAD' rate='1.5362'/>
              <Cube currency='CNY' rate='7.1433'/>
              <Cube currency='HKD' rate='8.3825'/>
              <Cube currency='IDR' rate='19709.66'/>
              <Cube currency='ILS' rate='3.5323'/>
              <Cube currency='INR' rate='99.3505'/>
              <Cube currency='KRW' rate='1427.52'/>
              <Cube currency='MXN' rate='21.3220'/>
              <Cube currency='MYR' rate='4.4481'/>
              <Cube currency='NZD' rate='1.9855'/>
              <Cube currency='PHP' rate='68.560'/>
              <Cube currency='SGD' rate='1.3894'/>
              <Cube currency='THB' rate='36.267'/>
              <Cube currency='ZAR' rate='18.9841'/>
            </Cube>
          </Cube>
        </gesmes:Envelope>
    """.trimIndent()

    private fun parse(xml: String) = EcbDaily.parse(xml, base, today)

    @Test fun bundledRatesMatchTheDatedEcbSample() {
        assertEquals("2026-12-24", base.date)
        assertEquals(30, RateTable.codes.size)
        assertEquals(RateTable.codes.toSet() - "EUR", Regex("currency='(...)'").findAll(sample)
            .map { it.groupValues[1] }.toSet())
        assertEquals(base, parse(sample))
        assertEquals(base, parse(sample.replace("'", "\"")))
    }

    @Test fun acceptsAdditionalFeedCurrenciesButNeverDropsARequiredRate() {
        val entry = "<Cube currency='INR' rate='99.3505'/>"
        val unknown = "<Cube currency='XYZ' rate='12.3'/>"
        assertEquals(base, parse(sample.replace(entry, entry + unknown)))
        assertThrows(Exception::class.java) { parse(sample.replace(entry, unknown)) }
    }

    @Test fun oldSixteenCodeCacheFallsBackAsOneTableEvenIfItHasANewerDate() {
        val old = base.encode().split('|').take(17).joinToString("|")
            .replace(base.date, "2026-12-25").replace("USD=1.0695", "USD=1.1")
        assertSame(base, RateTable.cached(old, today))
    }

    @Test fun cacheBoundAllowsTheLargestValidRatesInAllThirtyCurrencies() {
        val largest = RateTable(base.date, RateTable.codes.associateWith {
            if (it == "EUR") BigDecimal.ONE else BigDecimal("12345678.12345678")
        })
        assertEquals(largest, RateTable.cached(largest.encode(), today))
    }

    @Test fun euroAndCrossRatesRoundOnlyAfterDivision() {
        assertEquals(0, BigDecimal("8.3825").compareTo(base.convert(BigDecimal.ONE, "EUR", "HKD")))
        assertEquals(0, BigDecimal.ONE.compareTo(base.convert(BigDecimal("8.3825"), "HKD", "EUR")))
        val expected = BigDecimal("83825").divide(BigDecimal("10695"), MathContext.DECIMAL128)
        assertEquals(0, expected.compareTo(base.convert(BigDecimal.ONE, "USD", "HKD")))
        assertEquals(0, BigDecimal("173.21").compareTo(base.convert(BigDecimal("8.3825"), "HKD", "JPY")))
        val amount = BigDecimal("0.000123456789")
        assertEquals(amount, base.convert(amount, "CNY", "CNY"))
        assertThrows(IllegalArgumentException::class.java) { base.convert(amount, "BAD", "BAD") }
    }

    @Test fun convertsTurkishLiraAndHongKongDollarsBothWays() {
        val lira = BigDecimal("55.1905")
        val dollars = BigDecimal("8.3825")
        for (rates in listOf(base, parse(sample), RateTable.cached(base.encode(), today))) {
            assertEquals(0, dollars.compareTo(rates.convert(lira, "TRY", "HKD")))
            assertEquals(0, lira.compareTo(rates.convert(dollars, "HKD", "TRY")))
        }
    }

    @Test fun retainsOnlyCompleteValidCacheSnapshots() {
        val updated = parse(sample.replace(base.date, "2026-12-25"))
        val raw = updated.encode()
        assertEquals(updated, RateTable.cached(raw, today))
        for (bad in listOf(null, "", raw.dropLast(12), raw.replace("USD", "CAD"),
            raw.replace("EUR=1", "EUR=7"), raw.replace("1.0695", "0"),
            raw.replace(updated.date, "2026-01-05"), raw.replace(updated.date, "2027-01-01"))) {
            assertSame(base, RateTable.cached(bad, today))
        }
    }

    @Test fun refusesStaleFutureAndImpossibleDates() {
        val updated = parse(sample.replace(base.date, "2026-12-25"))
        assertThrows(Exception::class.java) { EcbDaily.parse(sample, updated, today) }
        assertThrows(Exception::class.java) { parse(sample.replace(base.date, "2026-12-27")) }
        assertThrows(Exception::class.java) {
            EcbDaily.parse(sample.replace(base.date, "2027-02-29"), base, "2027-03-10")
        }
    }

    @Test fun refusesIncompleteDuplicateOrUnsafeRates() {
        for (bad in listOf("0", "-1", "1e99", "NaN", "", "0.000000001", "123456789")) {
            assertThrows(Exception::class.java) { parse(sample.replace("1.0695", bad)) }
        }
        for (bad in listOf("EUR", "IDR", "HKD", "A", "not-a-code")) {
            assertThrows(Exception::class.java) { parse(sample.replace("USD", bad)) }
        }
    }

    @Test fun rejectsForeignXmlAndTruncation() {
        for (bad in listOf(sample.dropLast(9), sample.replace("eurofxref", "other"),
            sample.replace("<Cube>", "<!DOCTYPE Cube><Cube>"), sample.replace("1.0695", "&#49;"),
            sample.replace("<Cube>", "<Cube><Cube>"))) {
            assertThrows(Exception::class.java) { parse(bad) }
        }
    }

    @Test fun enforcesSizeAndElapsedTimeOnInputStreams() {
        assertEquals(sample, EcbDaily.read(sample.byteInputStream()))
        assertThrows(Exception::class.java) {
            EcbDaily.read(ByteArray(EcbDaily.MAX_BYTES + 1).inputStream())
        }
        assertThrows(Exception::class.java) {
            EcbDaily.read(sample.byteInputStream(), System.nanoTime() - 10_000_000_000L)
        }
    }
}
