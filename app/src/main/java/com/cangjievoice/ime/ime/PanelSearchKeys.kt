package com.cangjievoice.ime.ime

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.InputMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Local keyboard for picker searches. A null preview means a dictionary lookup is pending. */
internal class PanelSearchKeys(
    private val keys: LinearLayout,
    private val candidateScroll: HorizontalScrollView,
    private val choices: LinearLayout,
    private val skin: KeyboardSkin,
    private val mode: InputMode,
    private val scope: CoroutineScope,
    private val lookup: suspend (String, InputMode) -> List<String>,
    private val valid: () -> Boolean,
    private val feedback: () -> Unit,
    private val changed: (String?) -> Unit,
) {
    private val input = PanelQuery()
    private val context = keys.context
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (density * value + 0.5f).toInt()
    private var lookupJob: Job? = null
    private var acceptWhenReady = false
    private var firstCandidate: String? = null
    private var closed = false

    val chinese get() = input.chinese
    val display get() = input.display

    fun toggleLanguage() {
        if (closed || !valid()) return
        input.toggleLanguage()
        build()
        update()
    }

    fun clear() {
        if (closed || !valid()) return
        input.clear()
        update()
    }

    fun close() {
        if (closed) return
        closed = true
        resetCandidates()
        input.clear()
        keys.removeAllViews()
    }

    private fun resetCandidates() {
        lookupJob?.cancel()
        lookupJob = null
        acceptWhenReady = false
        firstCandidate = null
        choices.removeAllViews()
        candidateScroll.scrollTo(0, 0)
    }

    private fun View.tap(action: () -> Unit) = setOnClickListener {
        if (!closed && it.isShown && valid()) { feedback(); action() }
    }

    fun build() {
        if (closed) return
        keys.removeAllViews()
        for ((index, letters) in listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").withIndex()) {
            val row = LinearLayout(context)
            keys.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            if (index == 1) row.setPadding(dp(16), 0, dp(16), 0)
            if (index == 2) {
                val space = key(context.getString(if (chinese) R.string.emoji_select else R.string.emoji_space), true)
                space.tap {
                    if (chinese && firstCandidate == null) {
                        // A fast press can precede the local dictionary response.
                        acceptWhenReady = lookupJob?.isActive == true
                    } else {
                        input.accept(firstCandidate)
                        update()
                    }
                }
                row.addView(space, LinearLayout.LayoutParams(0, MATCH_PARENT, 1.5f))
            }
            for (letter in letters) {
                val label = if (chinese) CangjieRadicals.radicalFor(letter) else letter
                val key = key(label.toString(), false)
                key.tap { input.type(letter, mode); update() }
                row.addView(key, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            }
            if (index == 2) {
                val delete = ImageButton(context).apply {
                    setImageResource(R.drawable.ic_backspace)
                    setColorFilter(context.getColor(R.color.text_primary))
                    contentDescription = context.getString(R.string.emoji_delete)
                    skin.applyKey(this, R.drawable.bg_key_action)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    tap { input.delete(); update() }
                    setOnLongClickListener { if (it.isShown) clear(); true }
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

    private fun update() {
        resetCandidates()
        val code = input.code
        if (code.isEmpty()) {
            changed(input.text)
            return
        }
        changed(null)
        if (closed || !valid()) return
        lookupJob = scope.launch {
            val words = try {
                lookup(code, mode)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
            if (!isActive || closed || !valid()) return@launch
            if (acceptWhenReady && words.isNotEmpty()) {
                input.accept(words.first())
                changed(input.text)
                return@launch
            }
            firstCandidate = words.firstOrNull()
            for (word in words) {
                val item = TextView(context).apply {
                    text = word
                    gravity = Gravity.CENTER
                    textSize = 19f
                    setTextColor(context.getColor(R.color.text_primary))
                    tap { input.accept(word); update() }
                }
                choices.addView(item, dp(44), MATCH_PARENT)
            }
            changed(input.text + firstCandidate.orEmpty())
        }
    }
}
