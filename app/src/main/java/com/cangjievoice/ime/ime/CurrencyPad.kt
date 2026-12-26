package com.cangjievoice.ime.ime

import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.widget.TextViewCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.currency.MoneyEntry
import com.cangjievoice.ime.currency.RateTable

/** The keypad edits only its local amount. Only the two Insert buttons touch the host editor. */
internal class CurrencyPad(
    private val body: LinearLayout,
    private val skin: KeyboardSkin,
    rates: RateTable,
    private val valid: () -> Boolean,
    private val feedback: () -> Unit,
    private val insert: (String) -> Unit,
) {
    private val money = MoneyEntry(rates)
    private val context = body.context
    private var selecting = false
    private lateinit var source: TextView
    private lateinit var target: TextView
    private lateinit var insertKey: TextView

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun key(caption: String, bg: Int, font: Int, action: () -> Unit): TextView =
        AppCompatTextView(context).apply {
            gravity = Gravity.CENTER
            isFocusable = true
            isSaveEnabled = false
            setSingleLine()
            setHorizontallyScrolling(false)
            setTypeface(skin.typeface, Typeface.BOLD)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 10, font, 1, TypedValue.COMPLEX_UNIT_SP)
            skin.applyKey(this, bg)
            setTextColor(if (bg == R.drawable.bg_key_enter) skin.onAccent else context.getColor(R.color.text_primary))
            setPadding(dp(5), 0, dp(5), 0)
            text = caption
            setOnClickListener { if (it.isShown && valid()) { feedback(); action() } }
        }

    private fun row(weight: Float) = LinearLayout(context).apply {
        body.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, 0, weight))
    }

    private fun LinearLayout.cell(child: View, weight: Float = 1f) {
        addView(child, LinearLayout.LayoutParams(0, MATCH_PARENT, weight))
    }

    fun show() {
        selecting = false
        body.removeAllViews()
        row(1.5f).apply {
            cell(amountCard(true), 3.6f)
            cell(key("⇄", R.drawable.bg_key_action, 22, ::swap).apply {
                contentDescription = "對調貨幣"
            })
            cell(amountCard(false), 3.6f)
        }
        val keys = listOf("1", "2", "3", "⌫", "4", "5", "6", "C", "7", "8", "9", "只插數字", ".", "0", "00", "插入")
        for (line in keys.chunked(4)) {
            val row = row(1f)
            for ((column, token) in line.withIndex()) {
                val bg = when {
                    token == "插入" -> R.drawable.bg_key_enter
                    column == 3 -> R.drawable.bg_key_action
                    else -> R.drawable.bg_key_normal
                }
                val button = key(token, bg, if (token.length > 2 || token == "插入") 14 else 19) {
                    when (token) {
                        "插入" -> insert(money.formatted())
                        "只插數字" -> insert(money.result)
                        else -> { money.input(token); redraw() }
                    }
                }
                when (token) {
                    "插入" -> insertKey = button
                    "⌫" -> button.contentDescription = "刪除一位數字"
                    "C" -> button.contentDescription = "清除金額"
                }
                row.cell(button, if (column == 3) 1.3f else 1f)
            }
        }
        redraw()
    }

    private fun amountCard(isSource: Boolean): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            skin.applyKey(this, if (isSource) R.drawable.bg_key_normal else R.drawable.bg_key_action_active)
            setPadding(dp(5), dp(4), dp(5), dp(4))
            isFocusable = true
            setOnClickListener { if (it.isShown && valid()) { feedback(); pick(isSource) } }
        }
        val code = TextView(context).apply {
            textSize = 12f
            setTextColor(skin.hint)
            gravity = Gravity.CENTER
            setTypeface(skin.typeface, Typeface.BOLD)
        }
        val amount = AppCompatTextView(context).apply {
            gravity = Gravity.CENTER
            isSaveEnabled = false
            maxLines = 1
            setTypeface(skin.typeface, Typeface.BOLD)
            setTextColor(context.getColor(R.color.text_primary))
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 20, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        card.addView(code, MATCH_PARENT, dp(20))
        card.addView(amount, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (isSource) source = amount else target = amount
        return card
    }

    private fun redraw() {
        if (selecting) return
        fun draw(label: TextView, code: String, amount: String) {
            val card = label.parent as LinearLayout
            (card.getChildAt(0) as TextView).text = context.getString(R.string.tools_currency_selector, code)
            label.text = amount
            card.contentDescription = "選擇貨幣 " + code + " " + amount
        }
        draw(source, money.from, MoneyEntry.unit(money.from) + money.amount)
        draw(target, money.to, money.formatted())
        insertKey.text = context.getString(R.string.tools_currency_insert, MoneyEntry.unit(money.to))
    }

    private fun swap() {
        money.swap()
        redraw()
    }

    fun updateRates(table: RateTable) {
        money.rates = table
        redraw()
    }

    private fun pick(isSource: Boolean) {
        selecting = true
        body.removeAllViews()
        val selected = if (isSource) money.from else money.to
        for (line in RateTable.codes.chunked(4)) {
            val row = row(1f)
            for (code in line) {
                val bg = if (code == selected) R.drawable.bg_key_enter else R.drawable.bg_key_normal
                row.cell(key(code + "  " + MoneyEntry.unit(code), bg, 15) {
                    money.select(code, isSource)
                    show()
                }.apply { isSelected = code == selected })
            }
        }
    }

    fun back(): Boolean {
        if (!selecting) return false
        show()
        return true
    }
}
