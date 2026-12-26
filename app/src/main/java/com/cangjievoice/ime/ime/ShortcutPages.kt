package com.cangjievoice.ime.ime

import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import java.util.Date
import java.util.TimeZone
import kotlin.math.roundToInt

/** The host owns page lifetime and rechecks editor access before applying a shortcut. */
internal class ShortcutPages(private val skin: KeyboardSkin) {
    fun phrases(body: LinearLayout, words: List<String>, commit: (String) -> Unit) {
        if (words.isEmpty()) {
            body.addView(TextView(body.context).apply {
                gravity = Gravity.CENTER
                typeface = skin.typeface
                textSize = 15f
                setTextColor(context.getColor(R.color.text_secondary))
                setText(R.string.tools_empty_phrases)
            }, MATCH_PARENT, MATCH_PARENT)
            return
        }
        grid(body, words.toList(), commit)
    }

    fun symbols(
        body: LinearLayout,
        favourites: List<String>,
        commit: (String) -> Unit,
        canSave: Boolean,
        toggle: (String) -> Unit,
    ) {
        val first = favourites.filter { it in ToolContents.symbols }.distinct().take(12)
        val symbols = first + ToolContents.symbols.filterNot { it in first }
        grid(body, symbols, commit, highlighted = first.size, symbols = true,
            toggle = if (canSave) toggle else null)
    }

    fun dateTime(body: LinearLayout, commit: (String) -> Unit) {
        fun current() = ToolContents.dateTime(Date(), TimeZone.getDefault())
        grid(body, current(), commit, refresh = ::current)
    }

    private class Cell(val label: TextView) : RecyclerView.ViewHolder(label)

    private fun grid(
        body: LinearLayout,
        initial: List<String>,
        commit: (String) -> Unit,
        highlighted: Int = 0,
        symbols: Boolean = false,
        toggle: ((String) -> Unit)? = null,
        refresh: (() -> List<String>)? = null,
    ) {
        val columns = if (symbols) 8 else 2
        val density = body.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val margin = dp(if (symbols) 2 else 3)
        val press = ColorStateList.valueOf(ColorUtils.setAlphaComponent(skin.accent, 44))
        val layout = GridLayoutManager(body.context, columns)
        if (refresh != null) {
            // The last two choices combine a date with a time.
            layout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (position >= initial.size - 2) columns else 1
            }
        }
        val list = RecyclerView(body.context).apply {
            layoutManager = layout
            itemAnimator = null
            isVerticalScrollBarEnabled = true
            isSaveEnabled = false
            setHasFixedSize(true)
        }
        list.adapter = object : RecyclerView.Adapter<Cell>() {
            private var values = initial

            override fun getItemCount() = values.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
                val label = AppCompatTextView(parent.context).apply {
                    layoutParams = GridLayoutManager.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                        setMargins(margin, margin, margin, margin)
                    }
                    minHeight = dp(48)
                    typeface = skin.typeface
                    gravity = Gravity.CENTER
                    isFocusable = true
                    isSaveEnabled = false
                    setTextColor(context.getColor(R.color.text_primary))
                    if (symbols) {
                        maxLines = 1
                        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                            this, 10, 21, 1, TypedValue.COMPLEX_UNIT_SP,
                        )
                    } else {
                        setPadding(dp(8), dp(5), dp(8), dp(5))
                        textSize = 14.5f
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    }
                }
                return Cell(label)
            }

            override fun onBindViewHolder(holder: Cell, position: Int) {
                val label = holder.label
                val saved = position < highlighted
                skin.applyCard(label, highlighted = saved)
                label.background = RippleDrawable(press, label.background, null)
                label.isSelected = saved
                label.text = values[position]
                label.setOnClickListener {
                    if (!it.isShown || holder.bindingAdapterPosition != position) return@setOnClickListener
                    // Re-read both the instant and zone on tap, even if the panel stayed open
                    // across midnight. No timers or detached callbacks hold on to the editor.
                    if (refresh != null) {
                        values = refresh()
                        notifyItemRangeChanged(0, values.size)
                    }
                    commit(values[position])
                }
                if (toggle != null) {
                    val hint = if (saved) "長按取消收藏" else "長按收藏"
                    label.contentDescription = values[position] + "，" + hint
                    label.setOnLongClickListener {
                        if (it.isShown && holder.bindingAdapterPosition == position) toggle(values[position])
                        true
                    }
                }
            }

            override fun onViewRecycled(holder: Cell) {
                holder.label.text = null
                holder.label.contentDescription = null
                holder.label.setOnClickListener(null)
                holder.label.setOnLongClickListener(null)
            }
        }
        body.addView(list, MATCH_PARENT, MATCH_PARENT)
    }
}
