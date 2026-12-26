package com.cangjievoice.ime.currency

import com.cangjievoice.ime.ime.SimpleCalculator
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** A fresh pad for each opening. Do not persist amounts or read them from an editor. */
internal class MoneyEntry(var rates: RateTable) {
    var from = "USD"
        private set
    var to = "HKD"
        private set
    var amount = "1"
        private set
    var error: String? = null
        private set
    private var value: BigDecimal? = BigDecimal.ONE
    private enum class Mode { EXAMPLE, EDITING, TOTAL }
    private var mode = Mode.EXAMPLE
    private data class Carry(val display: String, val exact: BigDecimal)
    private var carry: Carry? = null
    val canInsert get() = value != null

    fun input(key: String) {
        if (key == "=") {
            val total = value ?: return
            // Collapse the display only. Converting the same total must not lose precision.
            amount = total.round(MathContext.DECIMAL64).setScale(18, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
            // Leave two guard digits for division noise, e.g. 1÷3 followed by ×3.
            // Exact displayed totals, including zero, need no hidden operand.
            carry = if (total.round(CARRY_CHECK).compareTo(BigDecimal(amount)) == 0) null
            else Carry(amount, total)
            mode = Mode.TOTAL
            return
        }
        val next = when (key) {
            "C" -> "0"
            "⌫" -> amount.dropLast(1).ifEmpty { "0" }
            "+", "-", "×", "÷" -> when {
                amount == "-" -> return
                amount.last() in OPERATORS -> amount.dropLast(1) + key
                (mode == Mode.EXAMPLE || amount == "0") && key == "-" -> "-"
                else -> amount + key
            }
            else -> appendNumber(if (mode == Mode.EDITING) amount else "", key) ?: return
        }
        if (next.length > MAX_LENGTH || (next.length == MAX_LENGTH && next.last() in OPERATORS)) {
            reject("算式過長")
            return
        }
        // Keep the unrounded first operand only while it is still intact and unedited.
        carry = carry?.takeIf { (display) ->
            key != "C" && (mode != Mode.TOTAL || key.first() in OPERATORS) &&
                next.startsWith(display) && (next == display || next[display.length] in OPERATORS)
        }
        amount = next
        mode = Mode.EDITING
        error = null
        value = if (next.last() in OPERATORS) null else evaluate(next)
    }

    private fun reject(message: String) {
        error = message
        value = null
    }

    private fun appendNumber(text: String, key: String): String? {
        if (key != "." && key != "00" && (key.length != 1 || key[0] !in '0'..'9')) return null
        val start = text.indexOfLast { it in OPERATORS } + 1
        val operand = text.substring(start)
        val next = when {
            key == "." -> if ('.' in operand) return null else operand.ifEmpty { "0" } + "."
            '.' in operand -> operand + key
            else -> (operand + key).trimStart('0').ifEmpty { "0" }
        }
        if (next.substringBefore('.').length > 10 || next.substringAfter('.', "").length > 4) {
            reject(if ('.' in next) "小數最多 4 位" else "整數最多 10 位")
            return null
        }
        return text.substring(0, start) + next
    }

    private fun evaluate(expression: String): BigDecimal? {
        val total = try {
            val exact = carry?.let { it.exact.toPlainString() + expression.removePrefix(it.display) }
            SimpleCalculator.calculate(exact ?: expression)
        } catch (_: ArithmeticException) {
            error = "不能除以零"
            return null
        } catch (_: IllegalArgumentException) {
            error = "算式有誤"
            return null
        }
        if (total.abs() >= LIMIT) {
            error = "金額過大"
            return null
        }
        if (total.signum() != 0 && total.abs() < MIN_AMOUNT) {
            error = "金額過小"
            return null
        }
        return total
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
        val source = value ?: return ""
        return rates.convert(source, from, to)
            .setScale(CurrencyCatalog.decimals(to), RoundingMode.HALF_UP).toPlainString()
    }

    fun formatted() = if (canInsert) unit(to) + result else ""

    companion object {
        private const val OPERATORS = "+-×÷"
        private const val MAX_LENGTH = 24
        private val CARRY_CHECK = MathContext(MathContext.DECIMAL128.precision - 2, RoundingMode.HALF_EVEN)
        private val LIMIT = BigDecimal.TEN.pow(14)
        private val MIN_AMOUNT = BigDecimal.ONE.movePointLeft(18)

        fun unit(code: String): String = CurrencyCatalog.unit(code)
    }
}
