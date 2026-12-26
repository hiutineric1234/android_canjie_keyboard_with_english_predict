package com.cangjievoice.ime.currency

import java.math.BigDecimal
import java.math.RoundingMode

/** A fresh pad for each opening. Do not persist amounts or read them from an editor. */
internal class MoneyEntry(var rates: RateTable) {
    var from = "USD"
        private set
    var to = "HKD"
        private set
    var amount = "1"
        private set
    private var replace = true

    fun input(key: String) {
        val old = if (replace) "" else amount
        amount = when (key) {
            "C" -> "0"
            "⌫" -> old.dropLast(1).ifEmpty { "0" }
            "." -> if ('.' in old) old else old.ifEmpty { "0" } + "."
            else -> {
                if (key != "00" && (key.length != 1 || key[0] !in '0'..'9')) return
                val digits = if ('.' in old) old + key else (old + key).trimStart('0').ifEmpty { "0" }
                if (digits.substringBefore('.').length > 10 || digits.substringAfter('.', "").length > 4) return
                digits
            }
        }
        replace = false
    }

    fun select(code: String, source: Boolean) {
        require(code in RateTable.codes)
        if (code == (if (source) to else from)) swap()
        else if (source) from = code else to = code
    }

    fun swap() {
        val previous = to
        to = from
        from = previous
    }

    val result: String get() {
        val value = rates.convert(BigDecimal(amount), from, to)
        return value.setScale(if (to == "JPY" || to == "KRW") 0 else 2, RoundingMode.HALF_UP).toPlainString()
    }

    fun formatted() = unit(to) + result

    companion object {
        fun unit(code: String): String = when (code) {
            "USD" -> "US$"
            "HKD" -> "HK$"
            "TRY" -> "₺"
            "CNY" -> "CN¥"
            "JPY" -> "JP¥"
            "EUR" -> "€"
            "GBP" -> "£"
            "AUD" -> "A$"
            "CAD" -> "CA$"
            "SGD" -> "S$"
            "KRW" -> "₩"
            "THB" -> "฿"
            "NZD" -> "NZ$"
            "MYR" -> "RM "
            "PHP" -> "₱"
            else -> code + " "
        }
    }
}
