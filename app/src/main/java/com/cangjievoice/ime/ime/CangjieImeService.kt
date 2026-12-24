package com.cangjievoice.ime.ime

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.clipboard.ClipboardAdapter
import com.cangjievoice.ime.clipboard.ClipboardItem
import com.cangjievoice.ime.clipboard.ClipboardTracker
import com.cangjievoice.ime.emoji.EmojiAdapter
import com.cangjievoice.ime.emoji.EmojiCategory
import com.cangjievoice.ime.emoji.EmojiData
import com.cangjievoice.ime.engine.AndroidSqliteDataSource
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.engine.CapitalizeMode
import com.cangjievoice.ime.engine.ImeEngine
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.engine.QueryOptions
import com.cangjievoice.ime.handwriting.HandwritingCanvasView
import com.cangjievoice.ime.handwriting.HandwritingRecognizer
import com.cangjievoice.ime.prefs.EnabledModesHelper
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.ui.KeyboardModesActivity
import com.cangjievoice.ime.ui.MainActivity
import com.cangjievoice.ime.voice.VoiceLanguage
import com.cangjievoice.ime.voice.VoicePermissionActivity
import com.cangjievoice.ime.voice.VoiceState
import com.cangjievoice.ime.voice.VoiceTypingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CangjieImeService : InputMethodService(), KeyboardViewBuilder.Callbacks {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var prefs: KeyboardPrefs
    private lateinit var dataSource: AndroidSqliteDataSource
    private lateinit var engine: ImeEngine
    private lateinit var clipboardTracker: ClipboardTracker
    private lateinit var voiceController: VoiceTypingController
    private lateinit var handwritingRecognizer: HandwritingRecognizer
    private lateinit var keyboardBuilder: KeyboardViewBuilder

    private var dbReady = false
    private var queryJob: Job? = null
    private var voiceRestartRunnable: Runnable? = null

    private var rootView: View? = null
    private lateinit var idleStrip: View
    private lateinit var composingStrip: View
    private lateinit var voiceStrip: View
    private lateinit var autofillStrip: View
    private lateinit var autofillChipContainer: LinearLayout
    private lateinit var quickPunctBar: LinearLayout
    private lateinit var numpadCalcBar: View
    private lateinit var tvCalcPreview: TextView
    private lateinit var calcIdleChips: View
    private lateinit var calcResultChips: View
    private lateinit var btnCalcReplace: TextView
    private lateinit var btnCalcAppend: TextView
    private lateinit var keyboardRowsContainer: LinearLayout
    private lateinit var toolsPanel: View
    private lateinit var handwritingPanel: View
    private lateinit var candidateGridOverlay: View
    private lateinit var clipboardPanel: View
    private lateinit var emojiPanel: View

    private lateinit var btnToolsMenu: ImageButton
    private lateinit var btnTradSimpChip: TextView
    private lateinit var btnHandwriting: ImageButton
    private lateinit var btnNumpad: ImageButton
    private lateinit var btnEmoji: ImageButton
    private lateinit var btnClipboard: ImageButton
    private lateinit var btnQuickPasteChip: TextView
    private lateinit var tvComposing: TextView
    private lateinit var btnExpandCandidates: ImageButton
    private lateinit var btnVoiceLangChip: TextView
    private lateinit var tvVoiceStatus: TextView
    private lateinit var btnMicActive: ImageButton
    private lateinit var tvClipboardEmpty: TextView
    private lateinit var tvEmojiEmpty: TextView
    private var micPulseAnimator: AnimatorSet? = null

    private lateinit var handwritingCanvas: HandwritingCanvasView
    private lateinit var lookupBoxContainer: View
    private lateinit var tvLookupBadge: TextView
    private lateinit var tvLookupInput: TextView
    private lateinit var btnLookupClear: ImageButton
    private lateinit var btnHandwritingRetry: TextView
    private var isLookupOnlyMode = false
    private val lookupBuffer = StringBuilder()

    private lateinit var tileTradSimp: View
    private lateinit var tileEnZh: View
    private lateinit var tileSimpleLayout: View
    private lateinit var tileNumberRow: View
    private lateinit var tvTileTradSimpSub: TextView
    private lateinit var tvTileEnZhSub: TextView
    private lateinit var tvTileSimpleLayoutSub: TextView
    private lateinit var tvTileNumberRowSub: TextView

    private lateinit var modeOptCj3: TextView
    private lateinit var modeOptCj5: TextView
    private lateinit var modeOptQuick: TextView
    private lateinit var modeOptEn: TextView

    private lateinit var stripCandidateAdapter: CandidateAdapter
    private lateinit var gridCandidateAdapter: CandidateAdapter
    private lateinit var clipboardAdapter: ClipboardAdapter
    private lateinit var emojiAdapter: EmojiAdapter
    private var activeEmojiCategory: EmojiCategory = EmojiCategory.SMILEYS
    private lateinit var emojiTabs: List<Pair<TextView, EmojiCategory>>

    private var currentMode: InputMode = InputMode.CANGJIE_3
    private var currentPage: KeyboardPage = KeyboardPage.ALPHA
    private var shiftState: ShiftState = ShiftState.OFF
    private var shiftAutoSet: Boolean = false
    private var turnedOffAutoCapAtMs: Long = 0L
    private var lastShiftTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L

    private val composingBuffer = StringBuilder()
    private var currentCandidates: List<Candidate> = emptyList()
    private var currentCalcMatch: CalcMatch? = null
    private var privacy = InputPrivacy.PRIVATE
    private val privateField get() = privacy != InputPrivacy.NORMAL
    private val passwordField get() = privacy == InputPrivacy.PASSWORD
    private val allowTools get() = !privateField && !offlineBuild
    private val allowClipboard get() = allowTools && prefs.clipboardEnabled
    private var predictionJob: Job? = null
    private var predictionSeed: String? = null
    private var showingPredictions = false
    private var hasInlineAutofill = false
    private var autofillResponseSeq = 0
    private var isVoiceActive = false
    private var isHandwritingActive = false
    private var voicePartialText = ""
    private var activeVoiceLang: VoiceLanguage = VoiceLanguage.CANTONESE_HK
    private var currentEditorInfo: EditorInfo? = null

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPrefs(this)
        currentMode = prefs.lastActiveMode
        dataSource = AndroidSqliteDataSource(this)
        engine = ImeEngine(dataSource)
        handwritingRecognizer = HandwritingRecognizer()

        clipboardTracker = ClipboardTracker(this, prefs) {
            mainHandler.post {
                refreshClipboardUi()
                refreshQuickPasteChip()
            }
        }

        voiceController = VoiceTypingController(
            context = this,
            listener = object : VoiceTypingController.Listener {
                override fun onStateChanged(state: VoiceState) {
                    if (!isVoiceActive) return
                    when (state) {
                        VoiceState.LISTENING -> tvVoiceStatus.text = listeningPrompt()
                        VoiceState.PROCESSING -> tvVoiceStatus.text = "處理中…"
                        VoiceState.IDLE -> stopMicPulse()
                        VoiceState.ERROR -> stopMicPulse()
                    }
                }

                override fun onRmsChanged(rmsdB: Float) = Unit

                override fun onPartialResult(text: String) {
                    if (!isVoiceActive) return
                    val output = maybeConvertVoiceText(text)
                    voicePartialText = output
                    tvVoiceStatus.text = output
                    // Stream directly into the active text box (Gboard behavior — zero popup)
                    currentInputConnection?.setComposingText(output, 1)
                }

                override fun onFinalResult(text: String) {
                    if (!isVoiceActive) return
                    voicePartialText = ""
                    val committed = formatVoiceCommit(maybeConvertVoiceText(text))
                    currentInputConnection?.commitText(committed, 1)
                    tvVoiceStatus.text = listeningPrompt()
                    scheduleContinuousVoiceRestart()
                }

                override fun onError(errorCode: Int, message: String) {
                    if (!isVoiceActive) return
                    if (errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
                        errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    ) {
                        clearVoiceComposing()
                        tvVoiceStatus.text = message
                        stopVoiceTyping(keepStatusBriefly = true)
                    } else {
                        clearVoiceComposing()
                        tvVoiceStatus.text = message
                        stopVoiceTyping(keepStatusBriefly = true)
                    }
                }
            }
        )

        serviceScope.launch(Dispatchers.IO) {
            try {
                dataSource.open()
                // Pre-warm SQLite B-tree pages and Traditional->Simplified table before first tap
                dataSource.queryCangjieExact("cangjie3", "a", 1)
                dataSource.queryEnglishExact("the", 1)
                engine.toSimplified("倉")
                withContext(Dispatchers.Main) {
                    dbReady = true
                    if (composingBuffer.isNotEmpty()) refreshCandidates()
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreateInputView(): View {
        if (!::keyboardBuilder.isInitialized) {
            keyboardBuilder = KeyboardViewBuilder(this, this)
        }
        val view = LayoutInflater.from(this).inflate(R.layout.ime_root, null)
        rootView = view
        val previewBubble = view.findViewById<TextView>(R.id.keyPreviewBubble)
        if (view is ViewGroup) {
            keyboardBuilder.attachPreviewOverlay(view, previewBubble)
        }

        idleStrip = view.findViewById(R.id.idleStrip)
        composingStrip = view.findViewById(R.id.composingStrip)
        voiceStrip = view.findViewById(R.id.voiceStrip)
        autofillStrip = view.findViewById(R.id.autofillStrip)
        autofillChipContainer = view.findViewById(R.id.autofillChipContainer)
        quickPunctBar = view.findViewById(R.id.quickPunctBar)
        numpadCalcBar = view.findViewById(R.id.numpadCalcBar)
        tvCalcPreview = view.findViewById(R.id.tvCalcPreview)
        calcIdleChips = view.findViewById(R.id.calcIdleChips)
        calcResultChips = view.findViewById(R.id.calcResultChips)
        btnCalcReplace = view.findViewById(R.id.btnCalcReplace)
        btnCalcAppend = view.findViewById(R.id.btnCalcAppend)
        view.findViewById<TextView>(R.id.btnCalcLParen).setOnClickListener {
            onKeyPressFeedback()
            onSymbolKey("(")
        }
        view.findViewById<TextView>(R.id.btnCalcRParen).setOnClickListener {
            onKeyPressFeedback()
            onSymbolKey(")")
        }
        view.findViewById<TextView>(R.id.btnCalcComma).setOnClickListener {
            onKeyPressFeedback()
            onSymbolKey(",")
        }
        btnCalcReplace.setOnClickListener {
            val match = currentCalcMatch ?: return@setOnClickListener
            onKeyPressFeedback()
            applyCalcReplace(match)
        }
        btnCalcAppend.setOnClickListener {
            val match = currentCalcMatch ?: return@setOnClickListener
            onKeyPressFeedback()
            currentInputConnection?.commitText("=${match.result}", 1)
            refreshNumpadCalculator()
        }
        keyboardRowsContainer = view.findViewById(R.id.keyboardRowsContainer)
        toolsPanel = view.findViewById(R.id.toolsPanel)
        handwritingPanel = view.findViewById(R.id.handwritingPanel)
        candidateGridOverlay = view.findViewById(R.id.candidateGridOverlay)
        clipboardPanel = view.findViewById(R.id.clipboardPanel)
        emojiPanel = view.findViewById(R.id.emojiPanel)

        btnToolsMenu = view.findViewById(R.id.btnToolsMenu)
        btnTradSimpChip = view.findViewById(R.id.btnTradSimpChip)
        btnHandwriting = view.findViewById(R.id.btnHandwriting)
        btnNumpad = view.findViewById(R.id.btnNumpad)
        btnEmoji = view.findViewById(R.id.btnEmoji)
        btnClipboard = view.findViewById(R.id.btnClipboard)
        btnQuickPasteChip = view.findViewById(R.id.btnQuickPasteChip)
        tvComposing = view.findViewById(R.id.tvComposing)
        btnExpandCandidates = view.findViewById(R.id.btnExpandCandidates)
        btnVoiceLangChip = view.findViewById(R.id.btnVoiceLangChip)
        tvVoiceStatus = view.findViewById(R.id.tvVoiceStatus)
        btnMicActive = view.findViewById(R.id.btnMicActive)
        tvClipboardEmpty = view.findViewById(R.id.tvClipboardEmpty)
        tvEmojiEmpty = view.findViewById(R.id.tvEmojiEmpty)

        emojiTabs = listOf(
            view.findViewById<TextView>(R.id.tabEmojiRecent) to EmojiCategory.RECENT,
            view.findViewById<TextView>(R.id.tabEmojiSmileys) to EmojiCategory.SMILEYS,
            view.findViewById<TextView>(R.id.tabEmojiGestures) to EmojiCategory.GESTURES,
            view.findViewById<TextView>(R.id.tabEmojiFood) to EmojiCategory.FOOD,
            view.findViewById<TextView>(R.id.tabEmojiTravel) to EmojiCategory.TRAVEL,
            view.findViewById<TextView>(R.id.tabEmojiSymbols) to EmojiCategory.SYMBOLS,
        )

        handwritingCanvas = view.findViewById(R.id.handwritingCanvas)
        lookupBoxContainer = view.findViewById(R.id.lookupBoxContainer)
        tvLookupBadge = view.findViewById(R.id.tvLookupBadge)
        tvLookupInput = view.findViewById(R.id.tvLookupInput)
        btnLookupClear = view.findViewById(R.id.btnLookupClear)
        btnHandwritingRetry = view.findViewById(R.id.btnHandwritingRetry)

        tileTradSimp = view.findViewById(R.id.tileTradSimp)
        tileEnZh = view.findViewById(R.id.tileEnZh)
        tileSimpleLayout = view.findViewById(R.id.tileSimpleLayout)
        tileNumberRow = view.findViewById(R.id.tileNumberRow)
        tvTileTradSimpSub = view.findViewById(R.id.tvTileTradSimpSub)
        tvTileEnZhSub = view.findViewById(R.id.tvTileEnZhSub)
        tvTileSimpleLayoutSub = view.findViewById(R.id.tvTileSimpleLayoutSub)
        tvTileNumberRowSub = view.findViewById(R.id.tvTileNumberRowSub)

        handwritingCanvas.onInkReady = { ink ->
            handwritingRecognizer.recognize(ink) { texts ->
                if (!isHandwritingActive || !handwritingCanvas.hasStrokes()) return@recognize
                val simplified = prefs.simplifiedOutputEnabled
                val useCj5 = currentMode == InputMode.CANGJIE_5
                serviceScope.launch {
                    val mapped = withContext(Dispatchers.IO) {
                        texts.map { s ->
                            val out = if (simplified && dbReady) engine.toSimplified(s) else s
                            val hint = if (dbReady) engine.reverseLookupRadicals(out, useCj5) else ""
                            Candidate(text = out, type = CandidateType.CANGJIE_EXACT, hint = hint)
                        }.distinctBy { it.text }
                    }
                    if (!isHandwritingActive || !handwritingCanvas.hasStrokes()) return@launch
                    currentCandidates = mapped
                    tvComposing.text = if (isLookupOnlyMode) "查碼" else "手寫"
                    stripCandidateAdapter.submitList(mapped)
                    btnExpandCandidates.visibility = if (mapped.size > 6) View.VISIBLE else View.INVISIBLE
                    if (!isLookupOnlyMode && mapped.isNotEmpty() && dbReady) {
                        val formatted = withContext(Dispatchers.IO) {
                            engine.reverseLookupFormatted(mapped.first().text, useCj5)
                        }
                        if (formatted.isNotEmpty()) {
                            tvLookupInput.text = formatted
                            tvLookupInput.setTextColor(ContextCompat.getColor(this@CangjieImeService, R.color.text_primary))
                            btnLookupClear.visibility = View.VISIBLE
                        }
                    }
                    refreshTopBarState()
                }
            }
        }

        modeOptCj3 = view.findViewById(R.id.modeOptCj3)
        modeOptCj5 = view.findViewById(R.id.modeOptCj5)
        modeOptQuick = view.findViewById(R.id.modeOptQuick)
        modeOptEn = view.findViewById(R.id.modeOptEn)

        setupAdapters(view)
        setupToolbarClicks(view)
        refreshTopBarState()
        rebuildKeyboard()
        return view
    }

    private fun setupAdapters(view: View) {
        stripCandidateAdapter = CandidateAdapter(isGridMode = false) { commitCandidate(it) }
        view.findViewById<RecyclerView>(R.id.rvCandidates).apply {
            layoutManager = LinearLayoutManager(this@CangjieImeService, LinearLayoutManager.HORIZONTAL, false)
            adapter = stripCandidateAdapter
            itemAnimator = null
        }

        gridCandidateAdapter = CandidateAdapter(isGridMode = true) {
            commitCandidate(it)
            showKeyboardTray()
        }
        view.findViewById<RecyclerView>(R.id.rvCandidateGrid).apply {
            layoutManager = GridLayoutManager(this@CangjieImeService, 5)
            adapter = gridCandidateAdapter
            itemAnimator = null
        }

        clipboardAdapter = ClipboardAdapter(
            onPaste = { pasteClipboardItem(it) },
            onTogglePin = { clipboardTracker.togglePin(it.id) },
            onDelete = { clipboardTracker.delete(it.id) },
        )
        view.findViewById<RecyclerView>(R.id.rvClipboard).apply {
            layoutManager = GridLayoutManager(this@CangjieImeService, 2)
            adapter = clipboardAdapter
        }

        emojiAdapter = EmojiAdapter { emoji ->
            onKeyPressFeedback()
            if (composingBuffer.isNotEmpty()) commitRawComposing()
            currentInputConnection?.commitText(emoji, 1)
            if (!privateField && !offlineBuild) prefs.recentEmojis = EmojiData.updateRecent(prefs.recentEmojis, emoji)
            if (activeEmojiCategory == EmojiCategory.RECENT) {
                refreshEmojiGrid()
            }
        }
        view.findViewById<RecyclerView>(R.id.rvEmoji).apply {
            layoutManager = GridLayoutManager(this@CangjieImeService, 7)
            adapter = emojiAdapter
            itemAnimator = null
        }
    }

    private fun setupToolbarClicks(view: View) {
        btnToolsMenu.setOnClickListener {
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (toolsPanel.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showToolsTray()
            }
        }

        btnTradSimpChip.setOnClickListener {
            onKeyPressFeedback()
            dismissPredictions()
            prefs.simplifiedOutputEnabled = !prefs.simplifiedOutputEnabled
            refreshTopBarState()
            updateToolsPanelState()
            rebuildKeyboard()
            if (composingBuffer.isNotEmpty()) refreshCandidates()
        }

        view.findViewById<ImageButton>(R.id.btnToolsBack).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        tileTradSimp.setOnClickListener {
            onKeyPressFeedback()
            prefs.simplifiedOutputEnabled = !prefs.simplifiedOutputEnabled
            refreshTopBarState()
            updateToolsPanelState()
            rebuildKeyboard()
            if (composingBuffer.isNotEmpty()) refreshCandidates()
        }

        tileEnZh.setOnClickListener {
            onKeyPressFeedback()
            prefs.enToZhHintsEnabled = !prefs.enToZhHintsEnabled
            updateToolsPanelState()
            if (composingBuffer.isNotEmpty()) refreshCandidates()
        }

        tileSimpleLayout.setOnClickListener {
            onKeyPressFeedback()
            prefs.simpleLayoutEnabled = !prefs.simpleLayoutEnabled
            refreshTopBarState()
            updateToolsPanelState()
            rebuildKeyboard()
        }

        view.findViewById<View>(R.id.tileHandwriting).setOnClickListener {
            onKeyPressFeedback()
            showHandwritingTray()
        }

        tileNumberRow.setOnClickListener {
            onKeyPressFeedback()
            prefs.numberRowEnabled = !prefs.numberRowEnabled
            updateToolsPanelState()
            rebuildKeyboard()
        }

        view.findViewById<View>(R.id.tileClipboard).setOnClickListener {
            onKeyPressFeedback()
            clipboardTracker.captureCurrentClip()
            showClipboardTray()
        }

        view.findViewById<View>(R.id.tileManageModes).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
            startActivity(
                Intent(this, KeyboardModesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        view.findViewById<View>(R.id.tileSettings).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        btnHandwriting.setOnClickListener {
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (handwritingPanel.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showHandwritingTray()
            }
        }

        btnNumpad.setOnClickListener {
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (composingBuffer.isNotEmpty()) commitRawComposing()
            currentPage = if (keyboardRowsContainer.visibility == View.VISIBLE && currentPage == KeyboardPage.NUMPAD) {
                KeyboardPage.ALPHA
            } else {
                KeyboardPage.NUMPAD
            }
            showKeyboardTray()
            rebuildKeyboard()
            refreshTopBarState()
            refreshNumpadCalculator()
        }

        lookupBoxContainer.setOnClickListener {
            onKeyPressFeedback()
            toggleLookupOnlyMode()
        }

        btnLookupClear.setOnClickListener {
            onKeyPressFeedback()
            lookupBuffer.setLength(0)
            clearHandwritingStroke()
            updateLookupBoxUi()
        }

        btnHandwritingRetry.setOnClickListener {
            onKeyPressFeedback()
            updateLookupBoxUi()
        prepareHandwritingModel()
        }

        view.findViewById<TextView>(R.id.btnHwClear).setOnClickListener {
            onKeyPressFeedback()
            clearHandwritingStroke()
        }

        view.findViewById<TextView>(R.id.btnHwComma).setOnClickListener {
            onKeyPressFeedback()
            commitTopHandwritingIfAny()
            currentInputConnection?.commitText("，", 1)
        }

        view.findViewById<TextView>(R.id.btnHwPeriod).setOnClickListener {
            onKeyPressFeedback()
            commitTopHandwritingIfAny()
            currentInputConnection?.commitText("。", 1)
        }

        view.findViewById<TextView>(R.id.btnHwSpace).setOnClickListener {
            onKeyPressFeedback()
            if (!commitTopHandwritingIfAny()) {
                currentInputConnection?.commitText(" ", 1)
            }
        }

        view.findViewById<ImageButton>(R.id.btnHwBackspace).setOnClickListener {
            onKeyPressFeedback()
            if (handwritingCanvas.hasStrokes()) {
                clearHandwritingStroke()
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        }

        view.findViewById<ImageButton>(R.id.btnHwEnter).setOnClickListener {
            onKeyPressFeedback()
            if (!commitTopHandwritingIfAny()) {
                onEnter()
            }
        }

        btnEmoji.setOnClickListener {
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (emojiPanel.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showEmojiTray()
            }
        }

        for ((tab, category) in emojiTabs) {
            tab.setOnClickListener {
                onKeyPressFeedback()
                activeEmojiCategory = category
                refreshEmojiGrid()
            }
        }

        view.findViewById<TextView>(R.id.btnEmojiBack).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        view.findViewById<ImageButton>(R.id.btnEmojiBackspace).setOnClickListener {
            onKeyPressFeedback()
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }

        btnClipboard.setOnClickListener {
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (!allowClipboard) {
                // Ask the receiving app to paste. The IME never reads the clipboard here.
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
                return@setOnClickListener
            }
            clipboardTracker.captureCurrentClip()
            if (clipboardPanel.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showClipboardTray()
            }
        }

        btnQuickPasteChip.setOnClickListener {
            val candidate = clipboardTracker.getQuickPasteCandidate() ?: return@setOnClickListener
            onKeyPressFeedback()
            if (candidate.isSensitive) {
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
                clipboardTracker.markQuickPasteUsed(candidate.item.id)
                refreshQuickPasteChip()
            } else {
                pasteClipboardItem(candidate.item)
            }
        }

        view.findViewById<ImageButton>(R.id.btnAutofillDismiss).setOnClickListener {
            onKeyPressFeedback()
            clearAutofillStrip()
            refreshTopBarState()
        }

        val startVoiceClick = View.OnClickListener {
            onKeyPressFeedback()
            toggleVoiceTyping()
        }
        view.findViewById<ImageButton>(R.id.btnMicIdle).setOnClickListener(startVoiceClick)
        view.findViewById<ImageButton>(R.id.btnMicComposing).setOnClickListener(startVoiceClick)
        view.findViewById<ImageButton>(R.id.btnMicAutofill).setOnClickListener(startVoiceClick)
        view.findViewById<ImageButton>(R.id.btnMicActive).setOnClickListener {
            onKeyPressFeedback()
            stopVoiceTyping(keepStatusBriefly = false)
        }

        btnVoiceLangChip.setOnClickListener {
            onKeyPressFeedback()
            activeVoiceLang = when (activeVoiceLang) {
                VoiceLanguage.CANTONESE_HK -> VoiceLanguage.MANDARIN_TW
                VoiceLanguage.MANDARIN_TW -> VoiceLanguage.ENGLISH_US
                else -> VoiceLanguage.CANTONESE_HK
            }
            btnVoiceLangChip.text = voiceChipLabel(activeVoiceLang)
            tvVoiceStatus.text = listeningPrompt()
            cancelScheduledVoiceRestart()
            voiceController.start(activeVoiceLang.tag)
        }

        btnExpandCandidates.setOnClickListener {
            onKeyPressFeedback()
            if (showingPredictions) {
                dismissPredictions()
            } else if (candidateGridOverlay.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showCandidateGridTray()
            }
        }

        view.findViewById<ImageButton>(R.id.btnCloseCandidateGrid).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        view.findViewById<ImageButton>(R.id.btnClipboardBack).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        view.findViewById<TextView>(R.id.btnClearUnpinned).setOnClickListener {
            onKeyPressFeedback()
            clipboardTracker.clearUnpinned()
        }

        modeOptCj3.setOnClickListener { selectMode(InputMode.CANGJIE_3) }
        modeOptCj5.setOnClickListener { selectMode(InputMode.CANGJIE_5) }
        modeOptQuick.setOnClickListener { selectMode(InputMode.QUICK) }
        modeOptEn.setOnClickListener { selectMode(InputMode.ENGLISH) }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        privacy = InputPrivacy.classify(attribute?.inputType ?: 0, attribute?.imeOptions ?: 0)
        clipboardTracker.stop()
        if (isVoiceActive) {
            voicePartialText = ""
            stopVoiceTyping(keepStatusBriefly = false)
        }
        dismissPredictions()
        queryJob?.cancel()
        if (privateField || offlineBuild) {
            window?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentEditorInfo = info
        if (::keyboardBuilder.isInitialized) keyboardBuilder.dismissPopups()
        stripCandidateAdapter.submitList(emptyList())
        gridCandidateAdapter.submitList(emptyList())
        tvComposing.text = ""
        lastSpaceTapMs = 0L
        shiftState = ShiftState.OFF
        shiftAutoSet = false
        lastShiftTapMs = 0L
        turnedOffAutoCapAtMs = 0L
        composingBuffer.setLength(0)
        currentCandidates = emptyList()
        currentPage = KeyboardPage.ALPHA
        if (rootView != null) {
            quickPunctBar.visibility = View.GONE
        }
        if (!restarting) clearAutofillStrip()
        stopVoiceTyping(keepStatusBriefly = false)
        showKeyboardTray()

        // Smart field detection (password/email/URI -> English, number/phone -> symbols page 1)
        val inputClass = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        val variation = (info?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        when {
            inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE -> {
                currentMode = InputMode.ENGLISH
                currentPage = KeyboardPage.NUMPAD
            }
            passwordField ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI -> {
                currentMode = InputMode.ENGLISH
            }
            else -> {
                val enabled = prefs.enabledModes
                currentMode = if (prefs.lastActiveMode in enabled) prefs.lastActiveMode else enabled.first()
            }
        }

        if (allowClipboard) clipboardTracker.start()
        refreshClipboardUi()
        updateAutoCapitalization()
        refreshTopBarState()
        refreshQuickPasteChip()
        rebuildKeyboard()
        refreshNumpadCalculator()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dismissPredictions()
        clipboardTracker.stop()
        clearAutofillStrip()
        super.onFinishInputView(finishingInput)
        if (::keyboardBuilder.isInitialized) {
            keyboardBuilder.dismissPopups()
        }
        stopVoiceTyping(keepStatusBriefly = false)
        // The editor already contains the composing text. Never insert it again
        // after the framework has finished the span during a focus change.
        if (composingBuffer.isNotEmpty()) {
            clearComposing()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopMicPulse()
        cancelScheduledVoiceRestart()
        if (::keyboardBuilder.isInitialized) {
            keyboardBuilder.dismissPopups()
        }
        clipboardTracker.stop()
        voiceController.destroy()
        handwritingRecognizer.close()
        serviceScope.cancel()
        dataSource.close()
    }

    private fun selectMode(mode: InputMode) {
        if (passwordField) return
        dismissPredictions()
        if (composingBuffer.isNotEmpty()) {
            commitRawComposing()
        }
        currentMode = mode
        prefs.lastActiveMode = mode
        if (mode.isChinese) {
            prefs.defaultChineseMode = mode
        }
        currentPage = KeyboardPage.ALPHA
        showKeyboardTray()
        updateAutoCapitalization()
        refreshTopBarState()
        rebuildKeyboard()
    }

    override fun onSwitchModeQuick() {
        val enabled = prefs.enabledModes
        val next = when {
            currentMode.isChinese && InputMode.ENGLISH in enabled -> InputMode.ENGLISH
            !currentMode.isChinese && prefs.defaultChineseMode in enabled -> prefs.defaultChineseMode
            else -> EnabledModesHelper.nextMode(enabled, currentMode, direction = 1)
        }
        selectMode(next)
    }

    override fun onLetterKey(letter: Char) {
        dismissPredictions()
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        quickPunctBar.visibility = View.GONE

        val ch = if (!currentMode.isChinese && shiftState != ShiftState.OFF) {
            letter.uppercaseChar()
        } else {
            letter.lowercaseChar()
        }
        // Password characters go straight to the editor, never through the candidate pipeline.
        val direct = passwordField || (privateField && !currentMode.isChinese)
        if (direct) currentInputConnection?.commitText(ch.toString(), 1)
        else composingBuffer.append(ch)
        if (!currentMode.isChinese && shiftState == ShiftState.ON) {
            shiftState = ShiftState.OFF
            shiftAutoSet = false
            turnedOffAutoCapAtMs = 0L
            keyboardBuilder.updateShiftUi(shiftState)
        }

        if (direct) return
        syncComposingToField()
        refreshCandidates()
    }

    override fun onSymbolKey(text: String) {
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        quickPunctBar.visibility = View.GONE

        dismissPredictions()
        if (text == "*" && currentMode.isChinese && currentPage == KeyboardPage.ALPHA) {
            composingBuffer.append('*')
            syncComposingToField()
            refreshCandidates()
            return
        }

        if (composingBuffer.isNotEmpty()) {
            commitFirstOrRaw()
            dismissPredictions()
        }
        if (text == "=" && currentPage == KeyboardPage.NUMPAD && !passwordField) {
            val match = evaluateTrailingCalc()
            if (match != null) {
                applyCalcReplace(match)
                return
            }
        }
        currentInputConnection?.commitText(text, 1)
        if (!currentMode.isChinese && shiftState != ShiftState.LOCKED) {
            val prev = shiftState
            updateAutoCapitalization()
            if (shiftState != prev) keyboardBuilder.updateShiftUi(shiftState)
        }
        refreshNumpadCalculator()
    }

    override fun onBackspace() {
        dismissPredictions()
        quickPunctBar.visibility = View.GONE
        if (isVoiceActive) {
            if (voicePartialText.isNotEmpty()) {
                clearVoiceComposing()
                return
            }
            stopVoiceTyping(keepStatusBriefly = false)
        }

        if (composingBuffer.isNotEmpty()) {
            composingBuffer.deleteCharAt(composingBuffer.lastIndex)
            if (composingBuffer.isEmpty()) {
                currentCandidates = emptyList()
                currentInputConnection?.setComposingText("", 1)
                stripCandidateAdapter.submitList(emptyList())
                gridCandidateAdapter.submitList(emptyList())
                showKeyboardTray()
                refreshTopBarState()
                updateAutoCapitalization()
            } else {
                syncComposingToField()
                refreshCandidates()
            }
            return
        }

        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        if (currentPage == KeyboardPage.NUMPAD) {
            mainHandler.postDelayed({ refreshNumpadCalculator() }, 25L)
        }
    }

    override fun onBackspaceReleased() {
        if (!privateField && !currentMode.isChinese && composingBuffer.isEmpty()) {
            mainHandler.postDelayed({
                val prev = shiftState
                updateAutoCapitalization()
                if (shiftState != prev) {
                    keyboardBuilder.updateShiftUi(shiftState)
                }
            }, 25L)
        }
    }

    override fun onSpaceTap() {
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        quickPunctBar.visibility = View.GONE

        if (composingBuffer.isNotEmpty()) {
            commitFirstOrRaw()
            return
        }

        dismissPredictions()
        // Gboard double-space period shortcut in English mode
        val now = System.currentTimeMillis()
        if (!privateField && !currentMode.isChinese && now - lastSpaceTapMs < 350L) {
            val before = currentInputConnection?.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (before.endsWith(" ") && before.length >= 2 && before[before.length - 2].isLetterOrDigit()) {
                currentInputConnection?.deleteSurroundingText(1, 0)
                currentInputConnection?.commitText(". ", 1)
                lastSpaceTapMs = 0L
                updateAutoCapitalization()
                keyboardBuilder.updateShiftUi(shiftState)
                return
            }
        }
        lastSpaceTapMs = now
        currentInputConnection?.commitText(" ", 1)
        if (!privateField && !currentMode.isChinese && shiftState != ShiftState.LOCKED) {
            val prev = shiftState
            updateAutoCapitalization()
            if (shiftState != prev) keyboardBuilder.updateShiftUi(shiftState)
        }
        refreshNumpadCalculator()
    }

    override fun onEnter() {
        dismissPredictions()
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        quickPunctBar.visibility = View.GONE

        if (composingBuffer.isNotEmpty()) {
            commitRawComposing()
            return
        }

        val info = currentEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val isNoAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!isNoAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            if (!privateField && !currentMode.isChinese) {
                mainHandler.postDelayed({
                    if (composingBuffer.isEmpty()) {
                        val prev = shiftState
                        updateAutoCapitalization()
                        if (shiftState != prev) keyboardBuilder.updateShiftUi(shiftState)
                    }
                }, 25L)
            }
            if (currentPage == KeyboardPage.NUMPAD) {
                mainHandler.postDelayed({ refreshNumpadCalculator() }, 25L)
            }
        }
    }

    override fun onSpaceLongPress() {
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    override fun onSpaceSwipeMode(direction: Int) {
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        val enabled = prefs.enabledModes
        if (enabled.size <= 1) return
        val next = EnabledModesHelper.nextMode(enabled, currentMode, direction)
        if (next != currentMode) {
            selectMode(next)
        }
    }

    override fun onShiftTap() {
        val now = System.currentTimeMillis()
        shiftState = when (shiftState) {
            ShiftState.LOCKED -> {
                shiftAutoSet = false
                turnedOffAutoCapAtMs = 0L
                lastShiftTapMs = 0L
                ShiftState.OFF
            }
            ShiftState.ON -> {
                if (!shiftAutoSet && now - lastShiftTapMs <= DOUBLE_TAP_SHIFT_MS) {
                    turnedOffAutoCapAtMs = 0L
                    lastShiftTapMs = 0L
                    ShiftState.LOCKED
                } else {
                    if (shiftAutoSet) {
                        turnedOffAutoCapAtMs = now
                    }
                    shiftAutoSet = false
                    lastShiftTapMs = 0L
                    ShiftState.OFF
                }
            }
            ShiftState.OFF -> {
                if (now - turnedOffAutoCapAtMs <= DOUBLE_TAP_SHIFT_MS) {
                    turnedOffAutoCapAtMs = 0L
                    shiftAutoSet = false
                    lastShiftTapMs = 0L
                    ShiftState.LOCKED
                } else {
                    turnedOffAutoCapAtMs = 0L
                    shiftAutoSet = false
                    lastShiftTapMs = now
                    ShiftState.ON
                }
            }
        }
        keyboardBuilder.updateShiftUi(shiftState)
    }

    override fun onShiftLongPress() {
        shiftState = ShiftState.LOCKED
        shiftAutoSet = false
        turnedOffAutoCapAtMs = 0L
        lastShiftTapMs = 0L
        keyboardBuilder.updateShiftUi(shiftState)
    }

    override fun onPageChange(page: KeyboardPage) {
        dismissPredictions()
        currentPage = page
        quickPunctBar.visibility = View.GONE
        rebuildKeyboard()
        refreshTopBarState()
        refreshNumpadCalculator()
    }

    override fun onShowQuickPunctuation(items: List<String>) {
        quickPunctBar.removeAllViews()
        for (sym in items) {
            val tv = TextView(this).apply {
                text = sym
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.chip_text))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setBackgroundResource(R.drawable.bg_toolbar_chip)
                layoutParams = LinearLayout.LayoutParams(0, keyboardBuilder.dp(30f), 1f).apply {
                    marginStart = keyboardBuilder.dp(2f)
                    marginEnd = keyboardBuilder.dp(2f)
                }
                setOnClickListener {
                    onKeyPressFeedback()
                    onSymbolKey(sym)
                    quickPunctBar.visibility = View.GONE
                }
            }
            quickPunctBar.addView(tv)
        }
        quickPunctBar.visibility = View.VISIBLE
    }

    override fun onKeyPressFeedback() {
        if (prefs.hapticFeedback) {
            rootView?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    override fun isKeyPreviewEnabled(): Boolean = !privateField && prefs.keyPreviewEnabled

    private fun syncComposingToField() {
        val display = if (currentMode.isChinese) {
            CangjieRadicals.codeToRadicals(composingBuffer.toString())
        } else {
            composingBuffer.toString()
        }
        tvComposing.text = display
        currentInputConnection?.setComposingText(display, 1)
        refreshTopBarState()
    }

    private fun refreshCandidates() {
        val raw = composingBuffer.toString()
        if (passwordField || raw.isEmpty() || !dbReady) {
            currentCandidates = emptyList()
            stripCandidateAdapter.submitList(emptyList())
            gridCandidateAdapter.submitList(emptyList())
            return
        }

        val mode = currentMode
        // A fast space must never accept a result for an earlier code.
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        btnExpandCandidates.visibility = View.INVISIBLE
        val capMode = when {
            shiftState == ShiftState.LOCKED || (raw.length > 1 && raw.all { it.isUpperCase() }) -> CapitalizeMode.ALL_UPPER
            raw[0].isUpperCase() -> CapitalizeMode.FIRST_UPPER
            else -> CapitalizeMode.NONE
        }
        val options = QueryOptions(
            inlineEnglishEnabled = prefs.inlineEnglishEnabled,
            enToZhEnabled = prefs.enToZhHintsEnabled,
            outputSimplified = prefs.simplifiedOutputEnabled,
            capitalizeMode = capMode,
            limit = if (mode == InputMode.QUICK) 60 else 45,
        )

        queryJob?.cancel()
        queryJob = serviceScope.launch {
            val results = withContext(Dispatchers.IO) {
                engine.query(rawInput = raw, mode = mode, options = options)
            }
            if (composingBuffer.toString() != raw) return@launch
            currentCandidates = results
            stripCandidateAdapter.submitList(results)
            if (candidateGridOverlay.visibility == View.VISIBLE) {
                gridCandidateAdapter.submitList(results)
            }
            btnExpandCandidates.visibility = if (results.size > 6) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun commitCandidate(candidate: Candidate) {
        if (passwordField) return
        onKeyPressFeedback()
        val text = if (candidate.appendSpace) "${candidate.text} " else candidate.text
        if (isHandwritingActive && isLookupOnlyMode) {
            appendToLookupBuffer(candidate.text)
            clearHandwritingStroke()
            return
        }
        dismissPredictions()
        val committed = currentInputConnection?.commitText(text, 1) == true
        if (isHandwritingActive) {
            clearHandwritingStroke()
            return
        }
        clearComposing()
        if (committed && currentMode.isChinese && candidate.type != CandidateType.ENGLISH_WORD) {
            requestPredictions(text)
        }
        if (!currentMode.isChinese) {
            updateAutoCapitalization()
            keyboardBuilder.updateShiftUi(shiftState)
        }
    }

    private fun requestPredictions(seed: String) {
        if (privateField || currentEditorInfo?.inputType?.and(InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return
        val connection = currentInputConnection ?: return
        val simplified = prefs.simplifiedOutputEnabled
        predictionSeed = seed
        predictionJob?.cancel()
        predictionJob = serviceScope.launch {
            val results = withContext(Dispatchers.IO) {
                val context = connection.getTextBeforeCursor(3, 0)?.toString() ?: seed
                if (context.endsWith(seed.takeLast(3))) engine.predictNext(context, simplified)
                else emptyList()
            }
            if (results.isEmpty()) {
                dismissPredictions()
                return@launch
            }
            // Keep suggestions separate from composing candidates: space stays a space.
            showingPredictions = true
            tvComposing.text = if (simplified) "联想" else "聯想"
            stripCandidateAdapter.submitList(results)
            rootView?.findViewById<RecyclerView>(R.id.rvCandidates)?.scrollToPosition(0)
            btnExpandCandidates.setImageResource(R.drawable.ic_close)
            btnExpandCandidates.contentDescription = "關閉聯想"
            btnExpandCandidates.visibility = View.VISIBLE
            refreshTopBarState()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // setComposingText(..., 1) leaves the caret at the end. A tap inside
        // the word, a range selection or an editor ending composition breaks that contract.
        if (composingBuffer.isNotEmpty() &&
            (newSelStart != newSelEnd || newSelEnd != candidatesEnd || candidatesEnd < 0)
        ) {
            // Keep the displayed text and the editor's selection. Re-committing the
            // buffer here would move the caret or overwrite the selected text.
            clearComposing()
            currentInputConnection?.finishComposingText()
            return
        }
        if (composingBuffer.isEmpty() && !privateField && !currentMode.isChinese &&
            newSelStart == newSelEnd && (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
        ) {
            val prev = shiftState
            updateAutoCapitalization()
            if (shiftState != prev) keyboardBuilder.updateShiftUi(shiftState)
        }
        if (currentPage == KeyboardPage.NUMPAD) {
            refreshNumpadCalculator()
        }
        val seed = predictionSeed ?: return
        if (newSelStart != newSelEnd) dismissPredictions()
        else if (oldSelEnd != newSelEnd) requestPredictions(seed)
    }

    private fun dismissPredictions() {
        predictionSeed = null
        predictionJob?.cancel()
        predictionJob = null
        if (!showingPredictions) return
        showingPredictions = false
        stripCandidateAdapter.submitList(emptyList())
        btnExpandCandidates.setImageResource(R.drawable.ic_expand)
        btnExpandCandidates.contentDescription = "展開候選字"
        btnExpandCandidates.visibility = View.INVISIBLE
        refreshTopBarState()
    }

    private fun commitTopHandwritingIfAny(): Boolean {
        val top = currentCandidates.firstOrNull()
        if (handwritingCanvas.hasStrokes() && top != null) {
            if (isLookupOnlyMode) {
                appendToLookupBuffer(top.text)
            } else {
                currentInputConnection?.commitText(top.text, 1)
            }
            clearHandwritingStroke()
            return true
        }
        return false
    }

    private fun toggleLookupOnlyMode() {
        isLookupOnlyMode = !isLookupOnlyMode
        if (isLookupOnlyMode && lookupBuffer.isEmpty()) {
            val before = currentInputConnection?.getTextBeforeCursor(4, 0)?.toString().orEmpty()
            val tailCjk = before.filter { it.code in 0x3400..0x9FFF }
            if (tailCjk.isNotEmpty()) {
                lookupBuffer.append(tailCjk.takeLast(3))
            }
        }
        updateLookupBoxUi()
    }

    private fun appendToLookupBuffer(text: String) {
        if (lookupBuffer.length > 10) {
            lookupBuffer.setLength(0)
        }
        lookupBuffer.append(text.trim())
        updateLookupBoxUi()
    }

    private fun updateLookupBoxUi() {
        if (rootView == null || !::lookupBoxContainer.isInitialized) return
        val useCj5 = currentMode == InputMode.CANGJIE_5
        if (isLookupOnlyMode) {
            lookupBoxContainer.setBackgroundResource(R.drawable.bg_clip_card_pinned)
            tvLookupBadge.setBackgroundResource(R.drawable.bg_toolbar_chip_active)
            tvLookupBadge.setTextColor(ContextCompat.getColor(this, R.color.chip_active_text))
            tvLookupBadge.text = "查碼中"
        } else {
            lookupBoxContainer.setBackgroundResource(R.drawable.bg_clip_card)
            tvLookupBadge.setBackgroundResource(R.drawable.bg_toolbar_chip)
            tvLookupBadge.setTextColor(ContextCompat.getColor(this, R.color.chip_text))
            tvLookupBadge.text = "查碼"
        }

        val query = lookupBuffer.toString()
        if (query.isNotEmpty() && dbReady) {
            btnLookupClear.visibility = View.VISIBLE
            serviceScope.launch {
                val formatted = withContext(Dispatchers.IO) {
                    engine.reverseLookupFormatted(query, useCj5)
                }
                if (lookupBuffer.toString() != query) return@launch
                tvLookupInput.text = formatted.ifEmpty { query }
                tvLookupInput.setTextColor(ContextCompat.getColor(this@CangjieImeService, R.color.text_primary))
            }
        } else if (isLookupOnlyMode) {
            btnLookupClear.visibility = View.GONE
            tvLookupInput.text = "手寫字即可查倉頡碼（不送出）"
            tvLookupInput.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        } else {
            btnLookupClear.visibility = View.GONE
            tvLookupInput.text = "點此查碼，或直接手寫顯示倉頡碼"
            tvLookupInput.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun clearHandwritingStroke() {
        if (::handwritingCanvas.isInitialized) {
            handwritingCanvas.clear()
        }
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        btnExpandCandidates.visibility = View.INVISIBLE
        refreshTopBarState()
    }

    private fun prepareHandwritingModel() {
        if (!allowTools) return
        btnHandwritingRetry.visibility = View.GONE
        handwritingRecognizer.ensureModelReady(
            onStatus = { msg ->
                if (::tvLookupInput.isInitialized) {
                    tvLookupInput.text = msg
                    tvLookupInput.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                }
            },
            onReady = {
                btnHandwritingRetry.visibility = View.GONE
                updateLookupBoxUi()
            },
            onError = { err ->
                if (::tvLookupInput.isInitialized) {
                    tvLookupInput.text = err
                    tvLookupInput.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
                    btnHandwritingRetry.visibility = View.VISIBLE
                }
            },
        )
    }

    private fun commitFirstOrRaw() {
        val first = currentCandidates.firstOrNull()
        if (first != null && currentMode.isChinese) {
            commitCandidate(first)
        } else {
            val raw = composingBuffer.toString()
            currentInputConnection?.commitText(if (currentMode.isChinese) raw else "$raw ", 1)
            clearComposing()
        }
    }

    private fun commitRawComposing() {
        val raw = composingBuffer.toString()
        if (raw.isNotEmpty()) {
            currentInputConnection?.commitText(raw, 1)
        }
        clearComposing()
    }

    private fun clearComposing() {
        queryJob?.cancel()
        composingBuffer.setLength(0)
        tvComposing.text = ""
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        gridCandidateAdapter.submitList(emptyList())
        showKeyboardTray()
        refreshTopBarState()
    }

    // --- Inline Gboard-style voice typing (zero popup, zero overlay, zero IME switching) ---

    private fun toggleVoiceTyping() {
        if (!allowTools) return
        dismissPredictions()
        if (isVoiceActive) {
            stopVoiceTyping(keepStatusBriefly = false)
            return
        }
        if (composingBuffer.isNotEmpty()) {
            commitRawComposing()
        }

        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            startActivity(
                Intent(this, VoicePermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }

        activeVoiceLang = when (prefs.voiceLanguage) {
            VoiceLanguage.AUTO -> {
                if (!currentMode.isChinese) VoiceLanguage.ENGLISH_US
                else prefs.defaultChineseVoice
            }
            else -> prefs.voiceLanguage
        }
        isVoiceActive = true
        voicePartialText = ""
        btnVoiceLangChip.text = voiceChipLabel(activeVoiceLang)
        tvVoiceStatus.text = listeningPrompt()
        refreshTopBarState()
        startMicPulse()
        voiceController.start(activeVoiceLang.tag)
    }

    private fun stopVoiceTyping(keepStatusBriefly: Boolean) {
        stopMicPulse()
        cancelScheduledVoiceRestart()
        val wasActive = isVoiceActive
        isVoiceActive = false
        clearVoiceComposing()
        if (wasActive) {
            voiceController.cancel()
        }
        if (keepStatusBriefly) {
            mainHandler.postDelayed({ refreshTopBarState() }, 900L)
        } else {
            refreshTopBarState()
        }
    }

    private fun clearVoiceComposing() {
        if (voicePartialText.isNotEmpty()) {
            voicePartialText = ""
            currentInputConnection?.setComposingText("", 1)
        }
    }

    private fun startMicPulse() {
        if (rootView == null || !::btnMicActive.isInitialized) return
        stopMicPulse()
        val scaleX = ObjectAnimator.ofFloat(btnMicActive, View.SCALE_X, 1.0f, 1.12f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val scaleY = ObjectAnimator.ofFloat(btnMicActive, View.SCALE_Y, 1.0f, 1.12f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val alpha = ObjectAnimator.ofFloat(btnMicActive, View.ALPHA, 1.0f, 0.72f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        micPulseAnimator = AnimatorSet().apply {
            duration = 650L
            playTogether(scaleX, scaleY, alpha)
            start()
        }
    }

    private fun stopMicPulse() {
        micPulseAnimator?.cancel()
        micPulseAnimator = null
        if (::btnMicActive.isInitialized) {
            btnMicActive.scaleX = 1.0f
            btnMicActive.scaleY = 1.0f
            btnMicActive.alpha = 1.0f
        }
    }

    private fun scheduleContinuousVoiceRestart() {
        cancelScheduledVoiceRestart()
        val runnable = Runnable {
            if (isVoiceActive) {
                voiceController.start(activeVoiceLang.tag)
            }
        }
        voiceRestartRunnable = runnable
        mainHandler.postDelayed(runnable, 180L)
    }

    private fun cancelScheduledVoiceRestart() {
        voiceRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        voiceRestartRunnable = null
    }

    private fun maybeConvertVoiceText(text: String): String {
        return if (prefs.simplifiedOutputEnabled && activeVoiceLang != VoiceLanguage.ENGLISH_US && dbReady) {
            engine.toSimplified(text)
        } else {
            text
        }
    }

    private fun formatVoiceCommit(text: String): String {
        val last = text.lastOrNull() ?: return text
        val needsSpace = activeVoiceLang == VoiceLanguage.ENGLISH_US || (last.isLetterOrDigit() && last.code < 128)
        return if (needsSpace) "$text " else text
    }

    private fun voiceChipLabel(lang: VoiceLanguage): String = when (lang) {
        VoiceLanguage.CANTONESE_HK -> "廣東話"
        VoiceLanguage.MANDARIN_TW -> "繁體中文"
        VoiceLanguage.ENGLISH_US -> "EN"
        VoiceLanguage.AUTO -> "自動"
    }

    private fun listeningPrompt(): String =
        if (activeVoiceLang == VoiceLanguage.ENGLISH_US) "Listening…" else "正在聆聽…"

    // --- Clipboard ---

    private fun pasteClipboardItem(item: ClipboardItem) {
        if (!allowClipboard) return
        if (composingBuffer.isNotEmpty()) {
            commitRawComposing()
        }
        currentInputConnection?.commitText(item.text, 1)
        clipboardTracker.markQuickPasteUsed(item.id)
        refreshQuickPasteChip()
        showKeyboardTray()
    }

    private fun refreshClipboardUi() {
        if (rootView == null || !::clipboardAdapter.isInitialized || !::tvClipboardEmpty.isInitialized) return
        val items = clipboardTracker.getItems()
        clipboardAdapter.submitList(items)
        tvClipboardEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    // --- Android 11+ Inline Autofill Suggestions (Bitwarden / Google Password Manager / OTP) ---

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest {
        val density = resources.displayMetrics.density
        val minHeight = (30 * density).toInt()
        val maxHeight = (38 * density).toInt()
        val minWidth = (48 * density).toInt()
        val maxWidth = resources.displayMetrics.widthPixels.coerceAtLeast(minWidth)
        val chipPadH = (10 * density).toInt()

        val textPrimary = ContextCompat.getColor(this, R.color.chip_text)
        val textSecondary = ContextCompat.getColor(this, R.color.text_secondary)

        val styles = UiVersions.newStylesBuilder()
            .addStyle(
                InlineSuggestionUi.newStyleBuilder()
                    .setSingleIconChipStyle(
                        ViewStyle.Builder()
                            .setBackground(Icon.createWithResource(this, R.drawable.bg_autofill_chip))
                            .setPadding(chipPadH, 0, chipPadH, 0)
                            .build()
                    )
                    .setChipStyle(
                        ViewStyle.Builder()
                            .setBackground(Icon.createWithResource(this, R.drawable.bg_autofill_chip))
                            .setPadding(chipPadH, 0, chipPadH, 0)
                            .build()
                    )
                    .setTitleStyle(
                        TextViewStyle.Builder()
                            .setTextColor(textPrimary)
                            .setTextSize(12.5f)
                            .build()
                    )
                    .setSubtitleStyle(
                        TextViewStyle.Builder()
                            .setTextColor(textSecondary)
                            .setTextSize(11f)
                            .build()
                    )
                    .setStartIconStyle(
                        ImageViewStyle.Builder()
                            .setLayoutMargin(0, 0, (6 * density).toInt(), 0)
                            .build()
                    )
                    .build()
            )
            .build()

        val spec = InlinePresentationSpec.Builder(
            Size(minWidth, minHeight),
            Size(maxWidth, maxHeight)
        )
            .setStyle(styles)
            .build()

        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineSuggestionsRequest.SUGGESTION_COUNT_UNLIMITED)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val suggestions = response.inlineSuggestions
        if (rootView == null || !::autofillChipContainer.isInitialized) {
            return false
        }

        clearAutofillStrip()
        if (suggestions.isEmpty()) {
            refreshTopBarState()
            return false
        }

        val seq = autofillResponseSeq
        val density = resources.displayMetrics.density
        val maxHeight = (38 * density).toInt()
        val endMargin = (6 * density).toInt()

        for (suggestion in suggestions) {
            suggestion.inflate(
                this,
                Size(ViewGroup.LayoutParams.WRAP_CONTENT, maxHeight),
                mainExecutor
            ) { contentView ->
                if (seq != autofillResponseSeq || contentView == null) return@inflate
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    maxHeight
                ).apply {
                    marginEnd = endMargin
                }
                autofillChipContainer.addView(contentView, lp)
                hasInlineAutofill = true
                refreshTopBarState()
            }
        }
        return true
    }

    private fun clearAutofillStrip() {
        autofillResponseSeq++
        hasInlineAutofill = false
        if (::autofillChipContainer.isInitialized) {
            autofillChipContainer.removeAllViews()
        }
    }

    private fun refreshQuickPasteChip() {
        if (rootView == null || !::btnQuickPasteChip.isInitialized) return
        val candidate = if (allowClipboard) clipboardTracker.getQuickPasteCandidate() else null
        if (candidate != null && prefs.clipboardEnabled && !isVoiceActive && composingBuffer.isEmpty() && !hasInlineAutofill) {
            btnQuickPasteChip.text = if (candidate.isSensitive) {
                "🔑 ••••••••"
            } else {
                val snippet = candidate.item.text.replace('\n', ' ').trim()
                "📋 $snippet"
            }
            btnQuickPasteChip.visibility = View.VISIBLE
        } else {
            btnQuickPasteChip.text = ""
            btnQuickPasteChip.visibility = View.INVISIBLE
        }
    }

    // --- Tray & UI Helpers ---

    private fun showKeyboardTray() {
        if (rootView == null || !::keyboardRowsContainer.isInitialized) return
        val wasHw = isHandwritingActive
        isHandwritingActive = false
        isLookupOnlyMode = false
        if (wasHw) {
            clearHandwritingStroke()
        }
        keyboardRowsContainer.visibility = View.VISIBLE
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        emojiPanel.visibility = View.GONE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        refreshTopBarState()
        refreshNumpadCalculator()
    }

    private fun showToolsTray() {
        dismissPredictions()
        if (rootView == null || !::toolsPanel.isInitialized) return
        isHandwritingActive = false
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        updateToolsPanelState()
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.VISIBLE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        emojiPanel.visibility = View.GONE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.accent_blue))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnNumpad.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
    }

    private fun showHandwritingTray() {
        if (!allowTools) return
        dismissPredictions()
        if (rootView == null || !::handwritingPanel.isInitialized) return
        if (composingBuffer.isNotEmpty()) commitRawComposing()
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        isHandwritingActive = true
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.VISIBLE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        emojiPanel.visibility = View.GONE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.accent_blue))
        btnNumpad.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        updateLookupBoxUi()
        prepareHandwritingModel()
        refreshTopBarState()
    }

    private fun showEmojiTray() {
        dismissPredictions()
        if (rootView == null || !::emojiPanel.isInitialized) return
        if (composingBuffer.isNotEmpty()) commitRawComposing()
        isHandwritingActive = false
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        activeEmojiCategory = if (prefs.recentEmojis.isNotEmpty()) EmojiCategory.RECENT else EmojiCategory.SMILEYS
        refreshEmojiGrid()
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        emojiPanel.visibility = View.VISIBLE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnNumpad.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.accent_blue))
    }

    private fun refreshEmojiGrid() {
        val list = EmojiData.emojisFor(activeEmojiCategory, prefs.recentEmojis)
        emojiAdapter.submitList(list)
        tvEmojiEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        for ((tab, cat) in emojiTabs) {
            if (cat == activeEmojiCategory) {
                tab.setBackgroundResource(R.drawable.bg_toolbar_chip_active)
            } else {
                tab.background = null
            }
        }
    }

    private fun showCandidateGridTray() {
        if (rootView == null || !::keyboardRowsContainer.isInitialized) return
        numpadCalcBar.visibility = View.GONE
        gridCandidateAdapter.submitList(currentCandidates)
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.VISIBLE
        clipboardPanel.visibility = View.GONE
        emojiPanel.visibility = View.GONE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnNumpad.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
    }

    private fun showClipboardTray() {
        if (!allowClipboard) return
        dismissPredictions()
        if (rootView == null || !::clipboardPanel.isInitialized) return
        isHandwritingActive = false
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        refreshClipboardUi()
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.VISIBLE
        emojiPanel.visibility = View.GONE
        btnToolsMenu.setColorFilter(ContextCompat.getColor(this, R.color.text_primary))
        btnHandwriting.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnNumpad.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        btnEmoji.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
    }

    private fun evaluateTrailingCalc(): CalcMatch? {
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        return SimpleCalculator.extractTrailingExpression(before)
    }

    private fun applyCalcReplace(match: CalcMatch) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(match.expression.length, 0)
        ic.commitText(match.result, 1)
        ic.endBatchEdit()
        refreshNumpadCalculator()
    }

    private fun refreshNumpadCalculator() {
        if (rootView == null || !::numpadCalcBar.isInitialized) return
        if (keyboardRowsContainer.visibility != View.VISIBLE || currentPage != KeyboardPage.NUMPAD || passwordField) {
            numpadCalcBar.visibility = View.GONE
            currentCalcMatch = null
            return
        }
        numpadCalcBar.visibility = View.VISIBLE
        val match = evaluateTrailingCalc()
        currentCalcMatch = match
        if (match != null) {
            tvCalcPreview.text = "${match.expression} = ${match.result}"
            tvCalcPreview.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            btnCalcReplace.text = "= ${match.result}"
            calcIdleChips.visibility = View.GONE
            calcResultChips.visibility = View.VISIBLE
        } else {
            tvCalcPreview.text = "計算機：輸入算式（如 12+34*2）"
            tvCalcPreview.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            calcIdleChips.visibility = View.VISIBLE
            calcResultChips.visibility = View.GONE
        }
    }

    private fun refreshTopBarState() {
        if (rootView == null || !::idleStrip.isInitialized) return
        val simple = prefs.simpleLayoutEnabled
        val isSimp = prefs.simplifiedOutputEnabled
        btnTradSimpChip.text = if (isSimp) "簡" else "繁"
        btnTradSimpChip.setBackgroundResource(
            if (isSimp) R.drawable.bg_toolbar_chip_active else R.drawable.bg_toolbar_chip
        )
        btnTradSimpChip.setTextColor(
            ContextCompat.getColor(
                this,
                if (isSimp) R.color.chip_active_text else R.color.chip_text
            )
        )
        btnTradSimpChip.visibility = if (currentMode.isChinese && !simple) View.VISIBLE else View.GONE
        val mediaVisibility = if (allowTools) View.VISIBLE else View.GONE
        rootView?.findViewById<View>(R.id.btnMicIdle)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.btnMicComposing)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.btnMicAutofill)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.tileHandwriting)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.tileClipboard)?.visibility = if (allowClipboard) View.VISIBLE else View.GONE
        btnToolsMenu.visibility = if (passwordField) View.GONE else View.VISIBLE
        btnHandwriting.visibility = if (simple) View.GONE else mediaVisibility
        btnNumpad.visibility = if (simple) View.GONE else View.VISIBLE
        btnNumpad.setColorFilter(
            ContextCompat.getColor(
                this,
                if (keyboardRowsContainer.visibility == View.VISIBLE && currentPage == KeyboardPage.NUMPAD) {
                    R.color.accent_blue
                } else {
                    R.color.text_secondary
                }
            )
        )
        btnEmoji.visibility = if (simple || passwordField) View.GONE else View.VISIBLE
        btnClipboard.visibility = if (simple && !passwordField) View.GONE else View.VISIBLE
        btnClipboard.contentDescription = if (allowClipboard) "剪貼簿" else "貼上"
        btnClipboard.setImageResource(if (allowClipboard) R.drawable.ic_clipboard else R.drawable.ic_paste)

        when {
            isVoiceActive -> {
                idleStrip.visibility = View.GONE
                composingStrip.visibility = View.GONE
                voiceStrip.visibility = View.VISIBLE
                autofillStrip.visibility = View.GONE
            }
            showingPredictions || composingBuffer.isNotEmpty() || (isHandwritingActive && currentCandidates.isNotEmpty()) -> {
                if (composingStrip.visibility != View.VISIBLE) {
                    idleStrip.visibility = View.GONE
                    composingStrip.visibility = View.VISIBLE
                    voiceStrip.visibility = View.GONE
                    autofillStrip.visibility = View.GONE
                }
            }
            hasInlineAutofill -> {
                idleStrip.visibility = View.GONE
                composingStrip.visibility = View.GONE
                voiceStrip.visibility = View.GONE
                autofillStrip.visibility = View.VISIBLE
            }
            else -> {
                idleStrip.visibility = View.VISIBLE
                composingStrip.visibility = View.GONE
                voiceStrip.visibility = View.GONE
                autofillStrip.visibility = View.GONE
                refreshQuickPasteChip()
            }
        }
    }

    private fun updateToolsPanelState() {
        if (rootView == null || !::modeOptCj3.isInitialized) return
        val enabled = prefs.enabledModes
        val pairs = listOf(
            modeOptCj3 to InputMode.CANGJIE_3,
            modeOptCj5 to InputMode.CANGJIE_5,
            modeOptQuick to InputMode.QUICK,
            modeOptEn to InputMode.ENGLISH,
        )
        for ((tv, mode) in pairs) {
            tv.visibility = if (mode in enabled) View.VISIBLE else View.GONE
            val active = mode == currentMode
            tv.setBackgroundResource(if (active) R.drawable.bg_toolbar_chip_active else R.drawable.bg_toolbar_chip)
            tv.setTextColor(
                ContextCompat.getColor(this, if (active) R.color.chip_active_text else R.color.chip_text)
            )
        }

        val isSimp = prefs.simplifiedOutputEnabled
        tileTradSimp.setBackgroundResource(if (isSimp) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card)
        tvTileTradSimpSub.text = if (isSimp) "簡體" else "繁體"

        val enZhOn = prefs.enToZhHintsEnabled
        tileEnZh.setBackgroundResource(if (enZhOn) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card)
        tvTileEnZhSub.text = if (enZhOn) "已開啟" else "已關閉"

        val simpleOn = prefs.simpleLayoutEnabled
        tileSimpleLayout.setBackgroundResource(if (simpleOn) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card)
        tvTileSimpleLayoutSub.text = if (simpleOn) "已開啟" else "已關閉"

        val numOn = prefs.numberRowEnabled
        tileNumberRow.setBackgroundResource(if (numOn) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card)
        tvTileNumberRowSub.text = if (numOn) "已開啟" else "已關閉"
    }

    private fun isEmailOrUriField(): Boolean {
        val inputType = currentEditorInfo?.inputType ?: 0
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return inputClass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI
            )
    }

    private fun updateAutoCapitalization() {
        if (privateField || currentMode.isChinese) {
            shiftState = ShiftState.OFF
            shiftAutoSet = false
            return
        }
        if (shiftState == ShiftState.LOCKED) return
        if (!prefs.autoCapitalize) {
            if (shiftAutoSet) {
                shiftState = ShiftState.OFF
                shiftAutoSet = false
            }
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(4, 0)?.toString().orEmpty()
        if (AutoCapHelper.shouldAutoCapitalize(before, autoCapEnabled = true, isEmailOrUri = isEmailOrUriField())) {
            shiftState = ShiftState.ON
            shiftAutoSet = true
        } else {
            shiftState = ShiftState.OFF
            shiftAutoSet = false
        }
    }

    companion object {
        private const val DOUBLE_TAP_SHIFT_MS = 550L
    }

    private fun rebuildKeyboard() {
        if (rootView == null || !::keyboardRowsContainer.isInitialized || !::keyboardBuilder.isInitialized) return
        val (enterLabel, useIcon) = resolveEnterAction()
        val spaceLabel = if (passwordField) "密碼" else if (currentMode.isChinese && prefs.simplifiedOutputEnabled) {
            "${currentMode.spaceLabel}·簡"
        } else {
            currentMode.spaceLabel
        }
        val kbHeight = prefs.keyboardHeight
        keyboardBuilder.populateRows(
            container = keyboardRowsContainer,
            mode = currentMode,
            page = currentPage,
            shiftState = shiftState,
            enterLabel = enterLabel,
            useEnterIcon = useIcon,
            showSwipeArrows = !passwordField && prefs.enabledModes.size > 1,
            showNumberRow = prefs.numberRowEnabled,
            spaceLabel = spaceLabel,
            rowHeightDp = kbHeight.rowHeightDp,
            numberRowHeightDp = kbHeight.numberRowHeightDp,
            simpleLayout = prefs.simpleLayoutEnabled,
        )
    }

    private fun resolveEnterAction(): Pair<String, Boolean> {
        val action = (currentEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        return when (action) {
            EditorInfo.IME_ACTION_SEARCH -> "搜尋" to false
            EditorInfo.IME_ACTION_SEND -> "傳送" to false
            EditorInfo.IME_ACTION_GO -> "前往" to false
            EditorInfo.IME_ACTION_NEXT -> "下一欄" to false
            EditorInfo.IME_ACTION_DONE -> "完成" to false
            else -> "換行" to true
        }
    }
}
