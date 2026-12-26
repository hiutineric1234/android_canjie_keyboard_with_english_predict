package com.cangjievoice.ime.currency

import java.math.BigDecimal
import java.math.MathContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A complete, dated set of reference units per euro. Round only at presentation. */
internal data class RateTable(val date: String, private val units: Map<String, BigDecimal>) {
    init {
        require(datePattern.matches(date) && utcFormat().parse(date) != null)
        require(units.keys == codes.toSet())
        require(units.getValue("EUR") == BigDecimal.ONE)
        require(units.values.all { it.signum() > 0 && ratePattern.matches(it.toPlainString()) })
    }

    fun convert(amount: BigDecimal, from: String, to: String): BigDecimal {
        val source = requireNotNull(units[from])
        val target = requireNotNull(units[to])
        if (from == to) return amount
        return amount.multiply(target).divide(source, MathContext.DECIMAL128)
    }

    /** Cache only the date and rates, never an amount or currency selection. */
    fun encode(): String = date + "|" + codes.joinToString("|") { it + "=" + units.getValue(it).toPlainString() }

    companion object {
        val codes = CurrencyCatalog.codes
        private val datePattern = Regex("""20[0-9]{2}-[0-9]{2}-[0-9]{2}""")
        private val ratePattern = Regex("""(?:0|[1-9][0-9]{0,7})(?:\.[0-9]{1,8})?""")
        private fun utcFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }

        fun utcToday(): String = utcFormat().format(Date())

        // European Central Bank daily reference rates, from ECB_DAILY for 2026-12-24.
        val bundled = RateTable("2026-12-24", mapOf(
            "USD" to "1.0695", "HKD" to "8.3825", "CNY" to "7.1433", "JPY" to "173.21",
            "EUR" to "1", "GBP" to "0.83718", "AUD" to "1.6412", "CAD" to "1.5362",
            "SGD" to "1.3894", "KRW" to "1427.52", "THB" to "36.267", "NZD" to "1.9855",
            "TRY" to "55.1905", "CHF" to "0.9249", "MYR" to "4.4481", "PHP" to "68.560",
            "CZK" to "24.493", "DKK" to "7.4748", "HUF" to "365.58", "PLN" to "4.4243",
            "RON" to "5.3489", "SEK" to "11.2380", "ISK" to "135.80", "NOK" to "10.6640",
            "BRL" to "6.0418", "IDR" to "19709.66", "ILS" to "3.5323", "INR" to "99.3505",
            "MXN" to "21.3220", "ZAR" to "18.9841",
        ).mapValues { BigDecimal(it.value) })

        fun parseRate(raw: String): BigDecimal {
            require(ratePattern.matches(raw))
            return BigDecimal(raw).also { require(it.signum() > 0) }
        }

        fun cached(raw: String?, today: String = utcToday()): RateTable {
            // Each field is at most "|XXX=12345678.12345678". A shorter legacy table
            // must fall back as a whole so all conversions refer to the same date.
            if (raw == null || raw.length > 10 + codes.size * 22) return bundled
            return try {
                val fields = raw.split('|')
                require(fields.size == codes.size + 1 && fields.first() in bundled.date..today)
                val rates = fields.drop(1).associate {
                    it.substringBefore('=') to parseRate(it.substringAfter('=', ""))
                }
                RateTable(fields.first(), rates)
            } catch (_: Exception) {
                bundled
            }
        }
    }
}
