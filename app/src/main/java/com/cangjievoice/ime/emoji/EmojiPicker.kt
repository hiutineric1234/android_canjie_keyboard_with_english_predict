package com.cangjievoice.ime.emoji

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.EmojiPanelBinding
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.ime.KeyboardSkin
import com.cangjievoice.ime.prefs.KeyboardPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All temporary state belongs to this view and is cleared when switching fields or tools. */
internal class EmojiPicker(
    panel: View,
    private val skin: KeyboardSkin,
    private val prefs: KeyboardPrefs,
    private val scope: CoroutineScope,
    private val catalog: Deferred<EmojiAssets>,
    private val lookup: suspend (String, InputMode) -> List<String>,
    private val feedback: () -> Unit,
    private val backToKeys: () -> Unit,
    private val deleteInEditor: () -> Unit,
    private val commit: (String) -> Boolean,
) {
    private val ui = EmojiPanelBinding.bind(panel)
    private val context = panel.context
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (density * value + 0.5f).toInt()
    private val grid = GridLayoutManager(context, 8)
    private val adapter = EmojiAdapter(skin.accent, ::choose, ::openTones)
    private var history = false
    private var category = EmojiCategory.SMILEYS
    private var mode = InputMode.CANGJIE_3
    private var search: EmojiSearch? = null
    private var expanded = false
    private var confirming = false
    private var toneBase: String? = null
    private var savedPosition = 0
    private var candidates = emptyList<String>()
    private var acceptWhenReady = false
    private var loadingResults = false
    private var gridWidth = 0
    private var results = emptyList<String>()
    private var queryJob: Job? = null
    private var openJob: Job? = null

    init {
        ui.rvEmoji.layoutManager = grid
        ui.rvEmoji.adapter = adapter
        ui.rvEmoji.itemAnimator = null
        ui.rvEmoji.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            gridWidth = right - left
            updateColumns()
        }
        skin.applyChip(ui.btnEmojiBack, active = false)
        skin.applyKey(ui.btnEmojiBackspace, R.drawable.bg_key_action)
        skin.applyCard(ui.startSearch)
        skin.applyChip(ui.switchLanguage, active = false)
        skin.applyChip(ui.confirmClear, active = true)
        ui.btnEmojiBack.tap(backToKeys)
        ui.btnEmojiBackspace.tap(deleteInEditor)
        ui.startSearch.tap {
            search = EmojiSearch()
            expanded = false
            buildKeys()
            updateSearch()
        }
        ui.clearHistory.tap {
            savedPosition = grid.findFirstVisibleItemPosition().coerceAtLeast(0)
            confirming = true
            render(savedPosition)
        }
        ui.confirmClear.tap {
            if (history && confirming) prefs.clearEmojiHistory()
            confirming = false
            selectCategory(EmojiCategory.SMILEYS)
        }
        ui.contextBack.tap { back() }
        ui.clearQuery.tap { search?.clear(); expanded = false; updateSearch() }
        ui.switchLanguage.tap {
            search?.toggleLanguage()
            expanded = false
            buildKeys()
            updateSearch()
        }
        ui.expandResults.tap { expanded = !expanded; render() }
        ui.query.tap { if (expanded) { expanded = false; render() } }
    }

    private fun View.tap(action: () -> Unit) = setOnClickListener {
        if (ui.root.isVisible) { feedback(); action() }
    }

    fun open(allowHistory: Boolean, chineseMode: InputMode) {
        close()
        history = allowHistory
        mode = chineseMode
        category = if (history && prefs.recentEmojis.isNotEmpty()) EmojiCategory.RECENT else EmojiCategory.SMILEYS
        ui.root.isVisible = true
        buildTabs()
        render()
        if (adapter.catalog != null) return
        openJob = scope.launch {
            try {
                adapter.assets = catalog.await()
                render()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                ui.tvEmojiEmpty.setText(R.string.emoji_unavailable)
            }
        }
    }

    fun close() {
        openJob?.cancel()
        resetSearch()
        confirming = false
        history = false
        toneBase = null
        ui.query.text = ""
        ui.categoryTabs.removeAllViews()
        ui.root.isVisible = false
        adapter.submitList(emptyList())
    }

    private fun resetSearch() {
        queryJob?.cancel()
        acceptWhenReady = false
        loadingResults = false
        search = null
        results = emptyList()
        candidates = emptyList()
        ui.query.text = ""
        ui.choices.removeAllViews()
        ui.searchKeys.removeAllViews()
    }

    fun back(): Boolean {
        if (!ui.root.isVisible) return false
        when {
            toneBase != null -> { toneBase = null; render(savedPosition) }
            confirming -> { confirming = false; render(savedPosition) }
            search != null && expanded -> { expanded = false; render() }
            search != null -> { resetSearch(); render() }
            else -> backToKeys()
        }
        return true
    }

    private fun updateColumns() {
        if (gridWidth <= 0) return
        val normal = (gridWidth / dp(44)).coerceIn(5, 16)
        grid.spanCount = if (adapter.largeTones) 6 else normal
    }

    private fun choose(emoji: String) {
        if (confirming || !ui.root.isVisible) return
        feedback()
        if (!commit(emoji)) return
        // Leave the grid stationary under the finger until the next tab change.
        if (toneBase != null) back()
    }

    private fun openTones(emoji: String) {
        if (confirming || !ui.root.isVisible) return
        feedback()
        savedPosition = grid.findFirstVisibleItemPosition().coerceAtLeast(0)
        toneBase = emoji
        render()
    }

    private val EmojiCategory.isHistory get() = this == EmojiCategory.RECENT || this == EmojiCategory.FREQUENT

    private fun buildTabs() {
        for (tab in EmojiCategory.entries) {
            if (tab.isHistory && !history) continue
            val item = TextView(context).apply {
                tag = tab
                text = tab.icon
                textSize = 19f
                contentDescription = tab.label
                gravity = Gravity.CENTER
                tap { selectCategory(tab) }
            }
            ui.categoryTabs.addView(item, LinearLayout.LayoutParams(dp(35), dp(38), 1f))
        }
        ui.categoryScroll.scrollTo(0, 0)
    }

    private fun selectCategory(tab: EmojiCategory) {
        category = tab
        render()
    }

    private fun showTabs() {
        for (index in 0 until ui.categoryTabs.childCount) {
            val tab = ui.categoryTabs.getChildAt(index) as TextView
            tab.isSelected = tab.tag == category
            if (tab.isSelected) {
                skin.applyChip(tab, active = false)
                ui.categoryScroll.post {
                    if (tab.parent != null && tab.isSelected) {
                        ui.categoryScroll.smoothScrollTo(tab.left - (ui.categoryScroll.width - tab.width) / 2, 0)
                    }
                }
            } else tab.background = null
        }
    }

    private fun categoryItems(data: EmojiData): List<String> = when (category) {
        EmojiCategory.RECENT -> if (history) prefs.recentEmojis else emptyList()
        EmojiCategory.FREQUENT -> if (history) prefs.frequentEmojis else emptyList()
        else -> data.emojisFor(category)
    }

    private fun render(position: Int = 0) {
        val data = adapter.catalog
        val base = toneBase
        val input = search
        val searching = input != null && base == null
        val browsing = !searching && base == null && !confirming
        ui.categoryScroll.isVisible = browsing
        ui.actions.isVisible = browsing
        ui.startSearch.isEnabled = data != null
        ui.clearHistory.isVisible = browsing && history && category.isHistory
        ui.contextBar.isVisible = !browsing
        ui.confirmClear.isVisible = confirming
        ui.searchKeys.isVisible = searching && !expanded
        ui.candidateScroll.isVisible = searching && !expanded && input?.chinese == true
        ui.clearQuery.isVisible = searching && !input?.display.isNullOrEmpty()
        ui.expandResults.isVisible = searching
        ui.expandResults.rotation = if (expanded) 180f else 0f
        ui.expandResults.contentDescription = context.getString(
            if (expanded) R.string.emoji_show_keys else R.string.emoji_show_grid,
        )
        ui.switchLanguage.isVisible = searching
        ui.switchLanguage.text = if (input?.chinese == true) "ABC" else mode.shortLabel
        ui.query.setHint(if (input?.chinese == true) R.string.emoji_type_code else R.string.emoji_search)
        ui.query.text = when {
            base != null -> context.getString(R.string.emoji_tone_title) + "  " + data?.label(base)
            confirming -> context.getString(R.string.emoji_clear_question)
            else -> input?.display.orEmpty()
        }
        if (browsing) showTabs()
        val items = when {
            data == null -> emptyList()
            base != null -> data.variants(base)
            input != null && input.display.isNotBlank() -> results
            else -> categoryItems(data)
        }
        adapter.inTonePicker = base != null
        adapter.submitList(items)
        updateColumns()
        grid.scrollToPositionWithOffset(position, 0)
        ui.tvEmojiEmpty.isVisible = items.isEmpty() && !loadingResults
        ui.tvEmojiEmpty.setText(when {
            data == null -> R.string.emoji_loading
            !input?.display.isNullOrEmpty() -> R.string.emoji_no_matches
            category == EmojiCategory.FREQUENT -> R.string.emoji_no_frequent
            else -> R.string.emoji_no_recent
        })
    }

    private fun buildKeys() {
        val input = search ?: return
        ui.searchKeys.removeAllViews()
        for ((index, letters) in listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").withIndex()) {
            val row = LinearLayout(context)
            ui.searchKeys.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            if (index == 1) row.setPadding(dp(16), 0, dp(16), 0)
            if (index == 2) {
                val space = key(context.getString(if (input.chinese) R.string.emoji_select else R.string.emoji_space), true)
                space.tap {
                    if (input.chinese && candidates.isEmpty()) {
                        // The first candidate may still be arriving from the local dictionary.
                        acceptWhenReady = input.code.isNotEmpty() && loadingResults
                    } else {
                        input.accept(candidates.firstOrNull())
                        updateSearch()
                    }
                }
                row.addView(space, LinearLayout.LayoutParams(0, MATCH_PARENT, 1.5f))
            }
            for (letter in letters) {
                val label = if (input.chinese) CangjieRadicals.radicalFor(letter) else letter
                val key = key(label.toString(), false)
                key.tap { input.type(letter, mode); updateSearch() }
                row.addView(key, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            }
            if (index == 2) {
                val delete = ImageButton(context).apply {
                    setImageResource(R.drawable.ic_backspace)
                    setColorFilter(context.getColor(R.color.text_primary))
                    contentDescription = context.getString(R.string.emoji_delete)
                    skin.applyKey(this, R.drawable.bg_key_action)
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    tap { input.delete(); updateSearch() }
                    setOnLongClickListener { input.clear(); updateSearch(); true }
                }
                row.addView(delete, LinearLayout.LayoutParams(0, MATCH_PARENT, 1.5f))
            }
        }
    }

    private fun key(label: String, action: Boolean) = TextView(context).apply {
        skin.applyKey(this, if (action) R.drawable.bg_key_action else R.drawable.bg_key_normal)
        text = label
        typeface = skin.typeface
        gravity = Gravity.CENTER
        textSize = if (action) 13f else 19f
        setTextColor(context.getColor(R.color.text_primary))
    }

    private fun updateSearch() {
        val input = search ?: return
        val data = adapter.catalog ?: return
        queryJob?.cancel()
        val text = input.text
        val code = input.code
        acceptWhenReady = false
        loadingResults = text.isNotEmpty() || code.isNotEmpty()
        candidates = emptyList()
        results = emptyList()
        ui.choices.removeAllViews()
        ui.candidateScroll.scrollTo(0, 0)
        render()
        if (!loadingResults) return
        queryJob = scope.launch {
            if (code.isNotEmpty()) {
                candidates = lookup(code, mode)
                if (acceptWhenReady && candidates.isNotEmpty()) {
                    input.accept(candidates.first())
                    updateSearch()
                    return@launch
                }
                for (word in candidates) {
                    val item = TextView(context).apply {
                        this.text = word
                        gravity = Gravity.CENTER
                        textSize = 19f
                        setTextColor(context.getColor(R.color.text_primary))
                        tap { input.accept(word); updateSearch() }
                    }
                    ui.choices.addView(item, dp(44), MATCH_PARENT)
                }
            }
            val preview = text + candidates.firstOrNull().orEmpty()
            results = withContext(Dispatchers.Default) { data.search(preview) }
            loadingResults = false
            render()
        }
    }
}
