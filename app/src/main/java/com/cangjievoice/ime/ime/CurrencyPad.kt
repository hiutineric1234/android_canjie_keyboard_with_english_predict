package com.cangjievoice.ime.ime

import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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
    private val pick: (String, Boolean, (String) -> Unit) -> Unit,
    private val insert: (String) -> Unit,
) {
    private val money = MoneyEntry(rates)
    private val context = body.context
    private lateinit var source: TextView
    private lateinit var target: TextView
    private lateinit var insertKey: TextView
    private lateinit var numberKey: TextView
    private lateinit var equalsKey: TextView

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
            handleKeyTaps()
        }

    // Dispatch on release like the main number row. A delayed pressed-state reset from
    // the previous tap must not cancel the next digit when entering e.g. 1000 quickly.
    private fun View.handleKeyTaps() {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var armed = false
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    armed = view.isEnabled
                    view.isPressed = armed
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    if (event.x < -slop || event.y < -slop ||
                        event.x >= view.width + slop || event.y >= view.height + slop) {
                        armed = false
                        view.isPressed = false
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        val click = armed && view.isEnabled
                        armed = false
                        view.isPressed = false
                        if (click) {
                            val held = event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
                            if (!held || !view.isLongClickable || !view.performLongClick()) view.performClick()
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    armed = false
                    view.isPressed = false
                }
            }
            true
        }
    }

    private fun row(weight: Float) = LinearLayout(context).apply {
        body.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, 0, weight))
    }

    private fun LinearLayout.cell(child: View, weight: Float = 1f) {
        addView(child, LinearLayout.LayoutParams(0, MATCH_PARENT, weight))
    }

    fun show() {
        body.removeAllViews()
        row(1.36f).apply {
            cell(amountCard(true), 3.6f)
            cell(key("⇄", R.drawable.bg_key_action, 20) { money.swap(); redraw() }.apply {
                contentDescription = "對調貨幣"
            })
            cell(amountCard(false), 3.6f)
        }
        val keys = listOf(
            "1", "2", "3", "+", "⌫",
            "4", "5", "6", "-", "C",
            "7", "8", "9", "×", "只插數字",
            ".", "0", "=", "÷", "插入",
        )
        for (line in keys.chunked(5)) {
            val row = row(1f)
            for ((column, token) in line.withIndex()) {
                val bg = when {
                    token == "插入" -> R.drawable.bg_key_enter
                    token == "=" -> R.drawable.bg_key_action_active
                    column >= 3 -> R.drawable.bg_key_action
                    else -> R.drawable.bg_key_normal
                }
                val caption = if (token == "-") "−" else token
                val button = key(caption, bg, if (token.length > 1) 14 else 18) {
                    when (token) {
                        "插入" -> if (money.canInsert) insert(money.formatted())
                        "只插數字" -> if (money.canInsert) insert(money.result)
                        else -> { money.input(token); redraw() }
                    }
                }
                when (token) {
                    "插入" -> insertKey = button
                    "只插數字" -> numberKey = button
                    "=" -> equalsKey = button
                    "0" -> {
                        button.contentDescription = "0，長按輸入兩個零"
                        button.setOnLongClickListener {
                            if (it.isShown && valid()) { feedback(); money.input("00"); redraw() }
                            true
                        }
                    }
                    "⌫" -> button.contentDescription = "刪除上一個字元"
                    "C" -> button.contentDescription = "清除金額"
                }
                row.cell(button, if (column == 4) 1.38f else 1f)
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
            setOnClickListener {
                if (it.isShown && valid()) {
                    feedback()
                    pick(if (isSource) money.from else money.to, isSource) { code ->
                        money.select(code, isSource)
                        redraw()
                    }
                }
            }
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
            maxLines = 2
            includeFontPadding = false
            setTypeface(skin.typeface, Typeface.BOLD)
            setTextColor(context.getColor(R.color.text_primary))
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 18, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        card.addView(code, MATCH_PARENT, dp(18))
        card.addView(amount, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (isSource) source = amount else target = amount
        return card
    }

    private fun redraw() {
        fun draw(label: TextView, code: String, amount: String) {
            val card = label.parent as LinearLayout
            (card.getChildAt(0) as TextView).text = context.getString(R.string.tools_currency_selector, code)
            label.text = amount
            card.contentDescription = "選擇貨幣 " + code + " " + amount
        }
        draw(source, money.from, MoneyEntry.unit(money.from) + money.amount)
        draw(target, money.to, money.error ?: money.formatted().ifEmpty { "…" })
        insertKey.text = context.getString(R.string.tools_currency_insert, MoneyEntry.unit(money.to).trim())
        for (button in listOf(insertKey, numberKey, equalsKey)) {
            button.isEnabled = money.canInsert
            button.alpha = if (money.canInsert) 1f else 0.45f
        }
    }

    fun updateRates(table: RateTable) {
        money.rates = table
        redraw()
    }
}
