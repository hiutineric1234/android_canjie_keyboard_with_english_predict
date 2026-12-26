package com.cangjievoice.ime.ime

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.text.inSpans
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.currency.CurrencyCatalog
import com.cangjievoice.ime.databinding.CurrencyPickerBinding
import com.cangjievoice.ime.engine.InputMode
import kotlinx.coroutines.CoroutineScope
import kotlin.math.roundToInt

/** Search is local to this picker. It never focuses an EditText or borrows the editor's input connection. */
internal class CurrencyPicker(
    private val host: ViewGroup,
    private val skin: KeyboardSkin,
    private val selected: String,
    source: Boolean,
    private val mode: InputMode,
    scope: CoroutineScope,
    lookup: suspend (String, InputMode) -> List<String>,
    private val valid: () -> Boolean,
    private val feedback: () -> Unit,
    back: () -> Unit,
    private val choose: (String) -> Unit,
) {
    private val context = host.context
    private val ui = CurrencyPickerBinding.inflate(LayoutInflater.from(context), host, true)
    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()
    private val grid = GridLayoutManager(context, (host.width / dp(82)).coerceIn(3, 8))
    private val adapter = Currencies()
    private val search = PanelSearchKeys(
        ui.searchKeys, ui.candidateScroll, ui.choices, skin, mode, scope, lookup,
        { ui.root.isShown && valid() }, feedback, ::update,
    )

    init {
        skin.applyCard(ui.searchBox)
        skin.applyChip(ui.switchLanguage, false)
        ui.selection.text = context.getString(if (source) R.string.currency_from else R.string.currency_to, selected)
        ui.currencies.layoutManager = grid
        ui.currencies.itemAnimator = null
        ui.currencies.adapter = adapter
        ui.back.tap(back)
        ui.query.tap { showKeys(true) }
        ui.expandResults.tap { showKeys(false) }
        ui.clearQuery.tap { search.clear(); showKeys(true) }
        ui.switchLanguage.tap { search.toggleLanguage() }
        update("")
        grid.scrollToPosition(CurrencyCatalog.codes.indexOf(selected))
    }

    fun close() {
        search.close()
        ui.query.text = ""
        ui.currencies.adapter = null
        host.removeView(ui.root)
    }

    private fun View.tap(action: () -> Unit) = setOnClickListener {
        if (it.isShown && valid()) { feedback(); action() }
    }

    private fun showKeys(show: Boolean) {
        if (show && ui.searchKeys.childCount == 0) search.build()
        ui.searchKeys.isVisible = show
        ui.selection.isVisible = !show
        ui.switchLanguage.isVisible = show
        ui.expandResults.isVisible = show
        ui.candidateScroll.isVisible = show && search.chinese
        skin.applyCard(ui.searchBox, highlighted = show)
    }

    private fun update(query: String?) {
        ui.query.text = search.display
        ui.query.setHint(if (search.chinese) R.string.emoji_type_code else R.string.currency_search)
        ui.switchLanguage.text = if (search.chinese) "ABC" else mode.shortLabel
        ui.clearQuery.isVisible = search.display.isNotEmpty()
        ui.query.setPaddingRelative(dp(10), 0, if (ui.clearQuery.isVisible) ui.clearQuery.layoutParams.width else dp(10), 0)
        ui.candidateScroll.isVisible = ui.searchKeys.isVisible && search.chinese
        val codes = if (query == null) emptyList() else CurrencyCatalog.search(query)
        ui.noMatches.isVisible = query != null && codes.isEmpty()
        adapter.replace(codes)
        grid.scrollToPositionWithOffset(0, 0)
    }

    private class Tile(val label: AppCompatTextView) : RecyclerView.ViewHolder(label)

    private inner class Currencies : RecyclerView.Adapter<Tile>() {
        private var codes = emptyList<String>()

        fun replace(next: List<String>) {
            if (next == codes) return
            val oldSize = codes.size
            codes = next
            val shared = minOf(oldSize, codes.size)
            notifyItemRangeChanged(0, shared)
            if (oldSize > shared) notifyItemRangeRemoved(shared, oldSize - shared)
            if (codes.size > shared) notifyItemRangeInserted(shared, codes.size - shared)
        }

        override fun getItemCount() = codes.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Tile {
            val label = AppCompatTextView(context).apply {
                layoutParams = GridLayoutManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
                setPadding(dp(4), dp(3), dp(4), dp(3))
                isSaveEnabled = false
                isFocusable = true
                typeface = skin.typeface
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = 2
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
            }
            return Tile(label)
        }

        override fun onBindViewHolder(holder: Tile, position: Int) {
            val code = codes[position]
            val unit = CurrencyCatalog.unit(code).trim()
            val active = code == selected
            val label = holder.label
            skin.applyKey(label, if (active) R.drawable.bg_key_enter else R.drawable.bg_key_normal)
            label.isSelected = active
            label.setTextColor(if (active) skin.onAccent else context.getColor(R.color.text_primary))
            label.text = SpannableStringBuilder().apply {
                inSpans(StyleSpan(Typeface.BOLD)) {
                    append(code)
                    if (unit != code) append("  ").append(unit)
                }
                append('\n')
                inSpans(RelativeSizeSpan(0.85f), ForegroundColorSpan(if (active) skin.onAccent else skin.hint)) {
                    append(CurrencyCatalog.name(code))
                }
            }
            label.tap {
                if (codes.getOrNull(holder.bindingAdapterPosition) == code) choose(code)
            }
        }
    }
}
