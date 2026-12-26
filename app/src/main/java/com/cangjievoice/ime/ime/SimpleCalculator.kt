package com.cangjievoice.ime.ime

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

internal data class CalcMatch(
    val expression: String,
    val result: String,
    val trailingSpaces: String = "",
) {
    val sourceLength get() = expression.length + trailingSpaces.length
    val replacement get() = result + trailingSpaces
}

internal object SimpleCalculator {
    const val MAX_EXPRESSION_LENGTH = 80
    private const val ALLOWED_CHARS = "0123456789.+-*/×÷() "
    private const val BINARY_OPS = "+-*/×÷"
    private const val TRAILING_INVALID = "+-*/×÷("

    fun extractTrailingExpression(textBeforeCursor: String): CalcMatch? {
        if (textBeforeCursor.isEmpty()) return null

        var start = textBeforeCursor.length
        while (start > 0 && textBeforeCursor[start - 1] in ALLOWED_CHARS) {
            start--
        }
        // The editor supplies one extra character to detect a truncated expression.
        val suffix = textBeforeCursor.substring(start)
        if (suffix.length > MAX_EXPRESSION_LENGTH) return null
        val trailingSpaces = suffix.takeLastWhile { it == ' ' }
        var expr = suffix.trim(' ')
        // Never merge separate numbers (e.g. "order 42 12+3" must leave 42 intact).
        for (i in expr.lastIndex downTo 1) {
            if (expr[i - 1] == ' ' && (expr[i].isDigit() || expr[i] == '.')) {
                val prev = expr.substring(0, i).trimEnd().lastOrNull()
                if (prev != null && (prev.isDigit() || prev == '.' || prev == ')')) {
                    expr = expr.substring(i)
                    break
                }
            }
        }
        if (expr.isEmpty()) return null

        // Strip leading non-operand chars (+, *, /, ×, ÷, ))
        while (expr.isNotEmpty() && expr[0] in "+*/×÷) ") {
            expr = expr.substring(1).trimStart(' ')
        }

        // Balance extra leading '(' (e.g. "Price is (12+34")
        while (expr.isNotEmpty() && expr[0] == '(' && parenBalance(expr) > 0) {
            expr = expr.substring(1).trimStart(' ')
            while (expr.isNotEmpty() && expr[0] in "+*/×÷) ") {
                expr = expr.substring(1).trimStart(' ')
            }
        }

        if (expr.isEmpty()) return null
        if (expr.last() in TRAILING_INVALID) return null
        if (!hasBinaryOperator(expr)) return null

        val value = evaluate(expr) ?: return null
        val formatted = formatResult(value) ?: return null
        return CalcMatch(expression = expr, result = formatted, trailingSpaces = trailingSpaces)
    }

    private fun parenBalance(expr: String): Int {
        var balance = 0
        for (ch in expr) {
            if (ch == '(') balance++
            else if (ch == ')') balance--
        }
        return balance
    }

    private fun hasBinaryOperator(expr: String): Boolean {
        var seenOperand = false
        for (ch in expr) {
            when {
                ch.isDigit() || ch == '.' || ch == ')' -> seenOperand = true
                ch == '(' -> seenOperand = false
                ch == ' ' -> Unit
                ch in BINARY_OPS && seenOperand -> return true
            }
        }
        return false
    }

    /** Evaluate the entire keypad expression, without editor suffix extraction or display rounding. */
    fun calculate(expr: String): BigDecimal = Parser(expr, MathContext.DECIMAL128).parse()

    private fun evaluate(expr: String): BigDecimal? {
        return try {
            // Preserve the regular calculator's eight-place division behaviour.
            Parser(expr.filter { it != ' ' }, MathContext.DECIMAL64, divisionScale = 8).parse()
        } catch (_: Exception) {
            null
        }
    }

    private fun formatResult(value: BigDecimal): String? {
        return try {
            if (value.compareTo(BigDecimal.ZERO) == 0) {
                "0"
            } else {
                val stripped = value.stripTrailingZeros()
                if (stripped.precision() > 24 || stripped.scale() < -18 || stripped.scale() > 18) {
                    null
                } else {
                    stripped.toPlainString()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(
        private val s: String,
        private val precision: MathContext,
        private val divisionScale: Int? = null,
    ) {
        private var pos = 0

        fun parse(): BigDecimal {
            require(s.length in 1..MAX_EXPRESSION_LENGTH)
            val result = parseExpression()
            require(pos == s.length)
            return result
        }

        private fun peek(): Char? = if (pos < s.length) s[pos] else null

        private fun parseExpression(): BigDecimal {
            var left = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> {
                        pos++
                        left = left.add(parseTerm(), precision)
                    }
                    '-' -> {
                        pos++
                        left = left.subtract(parseTerm(), precision)
                    }
                    else -> return left
                }
            }
        }

        private fun parseTerm(): BigDecimal {
            var left = parseFactor()
            while (true) {
                when (peek()) {
                    '*', '×' -> {
                        pos++
                        left = left.multiply(parseFactor(), precision)
                    }
                    '/', '÷' -> {
                        pos++
                        val right = parseFactor()
                        if (right.compareTo(BigDecimal.ZERO) == 0) {
                            throw ArithmeticException("Division by zero")
                        }
                        left = if (divisionScale == null) left.divide(right, precision)
                        else left.divide(right, divisionScale, RoundingMode.HALF_UP)
                    }
                    else -> return left
                }
            }
        }

        private fun parseFactor(): BigDecimal {
            return when (peek()) {
                '+' -> {
                    pos++
                    parseFactor()
                }
                '-' -> {
                    pos++
                    parseFactor().negate()
                }
                '(' -> {
                    pos++
                    val value = parseExpression()
                    if (peek() != ')') throw IllegalArgumentException("Unclosed parenthesis")
                    pos++
                    value
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): BigDecimal {
            val start = pos
            var seenDot = false
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            if (start == pos || (pos - start == 1 && s[start] == '.')) {
                throw IllegalArgumentException("Expected number")
            }
            return BigDecimal(s.substring(start, pos), precision)
        }
    }
}
