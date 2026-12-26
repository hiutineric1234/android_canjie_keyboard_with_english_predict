package com.cangjievoice.ime.ime

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.cangjievoice.ime.R
import com.cangjievoice.ime.currency.CurrencyRates
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.personal.PersonalStore
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.prefs.ToolbarTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The panel never owns an InputConnection. All taps expire with the current editor or page. */
internal class UtilityPanel(
    private val host: LinearLayout,
    private val skin: KeyboardSkin,
    private val prefs: KeyboardPrefs,
    private val scope: CoroutineScope,
    private val allowed: (ToolbarTool) -> Boolean,
    private val ordinary: () -> Boolean,
    private val feedback: () -> Unit,
    private val exit: () -> Unit,
    private val insert: (String) -> Boolean,
    private val manage: () -> Unit,
    private val protect: () -> Unit,
) {
    private val title = host.findViewById<TextView>(R.id.utilityTitle)
    private val note = host.findViewById<TextView>(R.id.utilityNote)
    private val action = host.findViewById<TextView>(R.id.utilityAction)
    private val body = host.findViewById<LinearLayout>(R.id.utilityBody)
    private val pages = ShortcutPages(skin)
    private val app = host.context.applicationContext
    private val rates by lazy { CurrencyRates(app) }
    private var task: Job? = null
    private var pad: CurrencyPad? = null
    private var generation = 0L
    var active: ToolbarTool? = null
        private set
    var showingPersonal = false
        private set

    init {
        host.setBackgroundColor(skin.background)
        skin.applyChip(action, false)
        host.findViewById<View>(R.id.utilityBack).setOnClickListener {
            if (host.isShown) { feedback(); back() }
        }
    }

    fun back() {
        if (pad?.back() == true) return
        if (showingPersonal && allowed(ToolbarTool.PHRASES)) open(ToolbarTool.PHRASES)
        else exit()
    }

    fun close() {
        if (active == null) return
        generation++
        task?.cancel()
        task = null
        active = null
        pad = null
        host.visibility = View.GONE
        body.removeAllViews()
        note.text = ""
        action.visibility = View.GONE
        action.setOnClickListener(null)
        if (showingPersonal) {
            showingPersonal = false
            protect()
        }
    }

    private fun valid(expected: Long): Boolean {
        val tool = active ?: return false
        return expected == generation && host.isShown && allowed(tool)
    }

    private fun button(label: String, click: () -> Unit) {
        val expected = generation
        action.text = label
        action.visibility = View.VISIBLE
        action.isEnabled = true
        action.setOnClickListener { if (valid(expected)) { feedback(); click() } }
    }

    fun open(tool: ToolbarTool) {
        if (!allowed(tool)) return
        close()
        val expected = ++generation
        active = tool
        title.text = tool.label
        action.visibility = View.GONE
        host.visibility = View.VISIBLE
        fun commit(value: String) {
            if (!valid(expected)) return
            feedback()
            if (insert(value) && tool != ToolbarTool.SYMBOLS) exit()
        }
        when (tool) {
            ToolbarTool.DATE_TIME -> {
                note.text = "按裝置時間插入"
                pages.dateTime(body, ::commit)
            }
            ToolbarTool.PHRASES -> {
                pages.phrases(body, ToolContents.phrases, ::commit)
                if (ordinary()) button("我的短語") { personalPhrases() }
            }
            ToolbarTool.SYMBOLS -> {
                val canSave = ordinary()
                val pins = if (canSave) ToolContents.favourites(prefs.favouriteSymbols) else emptyList()
                note.text = if (canSave) "長按收藏或移除 · 最多 12 個" else "點選插入"
                pages.symbols(body, pins, ::commit, canSave) { symbol ->
                    if (valid(expected) && ordinary()) {
                        feedback()
                        prefs.favouriteSymbols = ToolContents.toggleFavourite(pins, symbol).joinToString("|")
                        open(tool)
                    }
                }
            }
            ToolbarTool.CURRENCY -> {
                val table = rates.current()
                val converter = CurrencyPad(body, skin, table, { valid(expected) }, feedback) { value ->
                    if (valid(expected) && insert(value)) exit()
                }
                pad = converter
                converter.show()
                note.text = app.getString(R.string.tools_rates_date, table.date)
                if (!offlineBuild && ordinary()) button("更新") { refreshRates(expected, converter) }
            }
            else -> error("Unsupported utility")
        }
    }

    private fun personalPhrases() {
        if (!ordinary() || active != ToolbarTool.PHRASES) return
        showingPersonal = true
        protect()
        val expected = ++generation
        body.removeAllViews()
        title.text = "我的短語"
        button("新增或編輯") { if (ordinary()) manage() }
        note.text = "讀取中…"
        task = scope.launch {
            try {
                val (revision, words) = withContext(Dispatchers.IO) {
                    val revision = PersonalStore.revision(app)
                    val words = PersonalStore(app).load().filter { !it.isEmail && it.shortcut.isNotEmpty() }
                        .map { it.text }.distinct()
                    revision to words
                }
                if (!valid(expected) || !ordinary() || revision != PersonalStore.revision(app)) return@launch
                note.text = "來自個人建議"
                pages.phrases(body, words) { value ->
                    if (valid(expected) && ordinary() && revision == PersonalStore.revision(app)) {
                        feedback()
                        if (insert(value)) exit()
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (valid(expected)) note.text = "暫時無法讀取"
            }
        }
    }

    private fun refreshRates(expected: Long, converter: CurrencyPad) {
        if (offlineBuild || !ordinary() || task?.isActive == true) return
        action.isEnabled = false
        action.text = "更新中"
        val provider = rates
        task = scope.launch {
            val fresh = try {
                withContext(Dispatchers.IO) { provider.refresh() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            if (!valid(expected) || !ordinary()) return@launch
            val table = fresh ?: rates.current()
            converter.updateRates(table)
            note.text = app.getString(R.string.tools_rates_date, table.date)
            action.isEnabled = true
            action.text = "更新"
            val message = if (fresh == null) R.string.tools_rates_failed else R.string.tools_rates_ok
            Toast.makeText(app, app.getString(message, table.date), Toast.LENGTH_LONG).show()
        }
    }
}
