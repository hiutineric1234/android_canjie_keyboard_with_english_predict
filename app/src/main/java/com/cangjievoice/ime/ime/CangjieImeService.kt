package com.cangjievoice.ime.ime

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.clipboard.ClipboardAdapter
import com.cangjievoice.ime.clipboard.PictureClipboardController
import com.cangjievoice.ime.clipboard.ClipboardExpiry
import com.cangjievoice.ime.clipboard.clipboardDelay
import com.cangjievoice.ime.clipboard.ClipboardItem
import com.cangjievoice.ime.clipboard.ClipboardPolicy
import com.cangjievoice.ime.clipboard.ClipboardTracker
import com.cangjievoice.ime.emoji.EmojiPicker
import com.cangjievoice.ime.emoji.EmojiAssets
import com.cangjievoice.ime.engine.AndroidSqliteDataSource
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.engine.CapitalizeMode
import com.cangjievoice.ime.engine.ImeEngine
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.engine.QueryOptions
import com.cangjievoice.ime.engine.spaceCandidate
import com.cangjievoice.ime.engine.PREDICTION_CONTEXT
import com.cangjievoice.ime.engine.HK_PREDICTION_CONTEXT
import com.cangjievoice.ime.learning.AdaptiveLearning
import com.cangjievoice.ime.learning.RankedSuggestions
import com.cangjievoice.ime.engine.ENGLISH_CONTEXT
import com.cangjievoice.ime.handwriting.HandwritingCanvasView
import com.cangjievoice.ime.handwriting.HandwritingRecognizer
import com.cangjievoice.ime.prefs.EnabledModesHelper
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.prefs.KeyboardStyle
import com.cangjievoice.ime.prefs.ToolbarLayoutHelper
import com.cangjievoice.ime.prefs.FunctionKey
import com.cangjievoice.ime.prefs.ToolbarTool
import com.cangjievoice.ime.ui.GuideActivity
import com.cangjievoice.ime.ui.MainActivity
import com.cangjievoice.ime.ui.PersonalSuggestionsActivity
import kotlin.math.hypot
import com.cangjievoice.ime.voice.SpokenPunctuation
import com.cangjievoice.ime.voice.VoiceConfig
import com.cangjievoice.ime.voice.VoiceLanguage
import com.cangjievoice.ime.voice.VoicePermissionActivity
import com.cangjievoice.ime.voice.VoiceState
import com.cangjievoice.ime.voice.VoiceTypingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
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
    private val learning by lazy { AdaptiveLearning.get(applicationContext) }
    private var rankedSuggestions: RankedSuggestions? = null
    private var stopObservingRanking: (() -> Unit)? = null
    private var stopObservingFunctionKey: (() -> Unit)? = null
    private var stopObservingClipboard: (() -> Unit)? = null
    private val pictures by lazy {
        PictureClipboardController(applicationContext, { allowClipboard }, ::refreshClipboardUi)
    }
    private lateinit var voiceController: VoiceTypingController
    private lateinit var handwritingRecognizer: HandwritingRecognizer
    private lateinit var keyboardBuilder: KeyboardViewBuilder
    private lateinit var currentSkin: KeyboardSkin
    private var keyboardContext: Context = this
    private var appliedRoundedFont = true
    private var appliedStyle = KeyboardStyle.CLASSIC
    private var appliedNightMode = -1
    private val desiredNightMode get() = prefs.keyboardTheme.nightMode(resources.configuration.uiMode)

    private var dbReady = false
    private var queryJob: Job? = null
    private var voiceRestartRunnable: Runnable? = null

    private var rootView: View? = null
    private lateinit var idleStrip: View
    private lateinit var composingStrip: View
    private lateinit var voiceStrip: View
    private lateinit var autofillStrip: View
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
    private lateinit var topStripContainer: View
    private lateinit var toolbarMiddleContainer: LinearLayout
    private lateinit var toolGrid: ToolGrid
    private lateinit var utility: UtilityPanel
    private lateinit var toolsFolderGrid: LinearLayout
    private lateinit var tvToolsHint: TextView
    private lateinit var dragDropIndicator: View
    private lateinit var dragGhostView: LinearLayout
    private lateinit var ivDragGhostIcon: ImageView
    private lateinit var tvDragGhostBadge: TextView
    private lateinit var tvDragGhostLabel: TextView
    private lateinit var btnQuickPasteChip: TextView
    private lateinit var tvComposing: TextView
    private lateinit var btnExpandCandidates: ImageButton
    private lateinit var btnVoiceLangChip: TextView
    private lateinit var tvVoiceStatus: TextView
    private lateinit var btnMicActive: ImageButton
    private lateinit var btnMaskedClip: View
    private lateinit var tvClipboardEmpty: TextView
    private var micPulseAnimator: AnimatorSet? = null

    private val pinnedToolViews = mutableListOf<Pair<ToolbarTool, View>>()
    private val folderToolViews = mutableListOf<Pair<ToolbarTool, View>>()
    private var isToolDragging = false
    private var draggingTool: ToolbarTool? = null
    private var dragFromToolbar = false
    private var dragDropTargetInToolbar = false
    private var dragDropTargetIndex = 0
    private var dragPendingRunnable: Runnable? = null

    private lateinit var handwritingCanvas: HandwritingCanvasView
    private lateinit var lookupBoxContainer: View
    private lateinit var tvLookupBadge: TextView
    private lateinit var tvLookupInput: TextView
    private lateinit var btnLookupClear: ImageButton
    private lateinit var btnHandwritingRetry: TextView
    private var isLookupOnlyMode = false
    private val lookupBuffer = StringBuilder()

    private lateinit var stripCandidateAdapter: CandidateAdapter
    private lateinit var gridCandidateAdapter: CandidateAdapter
    private lateinit var clipboardAdapter: ClipboardAdapter
    private var emojiPicker: EmojiPicker? = null
    private val emojiCatalog by lazy {
        serviceScope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
            EmojiAssets.load(assets)
        }
    }


    private var currentMode: InputMode = InputMode.CANGJIE_3
    private var currentPage: KeyboardPage = KeyboardPage.ALPHA
    private var shiftState: ShiftState = ShiftState.OFF
    private var shiftAutoSet: Boolean = false
    private var turnedOffAutoCapAtMs: Long = 0L
    private var lastShiftTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L

    private val composingBuffer = StringBuilder()
    private var englishContext = ""
    private var currentCandidates: List<Candidate> = emptyList()
    private var hasSelection = false
    private var currentCalcMatch: CalcMatch? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private fun isDeviceLocked(): Boolean = try {
        keyguard?.let { it.isDeviceLocked || it.isKeyguardLocked } ?: true
    } catch (_: RuntimeException) {
        true
    }

    // Screen-off can precede the framework finishing the current input view.
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && editorActive) endVisibleSession()
        }
    }

    private fun endVisibleSession() {
        window?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        finishEditorSession()
        requestHideSelf(0)
    }

    private var editor = EditorPolicy(0, 0)
    private var editorActive = false
    private var cursorConnection: InputConnection? = null
    private val privateField get() = editor.privacy != InputPrivacy.NORMAL
    private val passwordField get() = editor.privacy == InputPrivacy.PASSWORD
    private val toolAccess get() = ToolAccess(editorActive, editor.deviceLocked, editor.privacy, offlineBuild)
    private val allowTools get() = toolAccess.media
    private val allowClipboard get() = toolAccess.history(prefs.clipboardEnabled)
    private fun canUseClipboardNow() = allowClipboard && !isDeviceLocked()
    private var predictionJob: Job? = null
    private var prediction: NextWordRequest? = null
    private var insertionStart = -1
    private var showingPredictions = false
    private var autofillField: AutofillField? = null
    private val autofill = InlineAutofillController(this, ::refreshTopBarState) {
        editorActive && !editor.deviceLocked && !isDeviceLocked()
    }
    private val personal by lazy {
        PersonalCompletions(applicationContext, serviceScope, ::renderTypingStrip)
    }
    private var isVoiceActive = false
    private var isHandwritingActive = false
    private var voicePartialText = ""
    private var basicVoiceMode = false
    private var consecutiveSilentTimeouts = 0
    private var activeVoiceLang: VoiceLanguage = VoiceLanguage.CANTONESE_HK
    private var currentEditorInfo: EditorInfo? = null

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        prefs = KeyboardPrefs(this)
        ClipboardExpiry.reschedule(applicationContext)
        currentMode = prefs.lastActiveMode
        dataSource = AndroidSqliteDataSource(this)
        engine = ImeEngine(dataSource)
        handwritingRecognizer = HandwritingRecognizer()

        clipboardTracker = ClipboardTracker(this, prefs, ::canUseClipboardNow) {
            mainHandler.post {
                refreshClipboardUi()
                refreshQuickPasteChip()
            }
        }

        stopObservingRanking = prefs.observeRanking {
            rankedSuggestions = null
            if (editorActive) {
                val pending = prediction
                dismissPredictions()
                if (composingBuffer.isNotEmpty()) refreshCandidates()
                else if (pending != null && !pending.dictionaryOnly) requestPredictions(pending.seed)
            }
        }
        stopObservingFunctionKey = prefs.observeFunctionKey {
            if (editorActive && ::keyboardBuilder.isInitialized) keyboardBuilder.refreshFunctionKey()
        }
        if (!offlineBuild) stopObservingClipboard = prefs.observeClipboardSettings {
            if (editorActive) {
                if (allowClipboard) {
                    clipboardTracker.start()
                    clipboardTracker.expireNow()
                    pictures.expireNow()
                } else {
                    clipboardTracker.stop()
                    pictures.reset()
                    if (::clipboardPanel.isInitialized && clipboardPanel.visibility == View.VISIBLE) showKeyboardTray()
                }
                refreshClipboardUi()
                refreshQuickPasteChip()
                refreshTopBarState()
                keyboardBuilder.refreshFunctionKey()
                if (toolsPanel.isVisible) rebuildToolsFolder(toolGrid.page)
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
                    if (!voiceSessionAllowed()) return
                    consecutiveSilentTimeouts = 0
                    val output = maybeConvertVoiceText(text)
                    voicePartialText = output
                    tvVoiceStatus.text = output
                    // Stream directly into the active text box (Gboard behavior — zero popup)
                    currentInputConnection?.setComposingText(output, 1)
                }

                override fun onFinalResult(text: String, sessionEnded: Boolean) {
                    if (!voiceSessionAllowed()) return
                    consecutiveSilentTimeouts = 0
                    voicePartialText = ""
                    val committed = formatVoiceCommit(maybeConvertVoiceText(text))
                    currentInputConnection?.commitText(committed, 1)
                    tvVoiceStatus.text = listeningPrompt()
                    if (sessionEnded) {
                        scheduleContinuousVoiceRestart()
                    }
                }

                override fun onSessionEnded() {
                    if (!voiceSessionAllowed()) return
                    scheduleContinuousVoiceRestart(delayMs = 60L)
                }

                override fun onError(errorCode: Int, message: String) {
                    if (!isVoiceActive) return
                    if (VoiceConfig.retryBasic(errorCode, basicVoiceMode)) {
                        basicVoiceMode = true
                        clearVoiceComposing()
                        tvVoiceStatus.text = "切換至單語辨識…"
                        scheduleContinuousVoiceRestart(delayMs = 350L)
                    } else if (errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
                        errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    ) {
                        clearVoiceComposing()
                        if (consecutiveSilentTimeouts < VoiceConfig.MAX_SILENT_RETRIES) {
                            consecutiveSilentTimeouts++
                            tvVoiceStatus.text = if (activeVoiceLang == VoiceLanguage.ENGLISH_US) {
                                "Listening…"
                            } else {
                                "繼續聆聽…"
                            }
                            scheduleContinuousVoiceRestart(delayMs = 80L)
                        } else {
                            tvVoiceStatus.text = message
                            stopVoiceTyping(keepStatusBriefly = true)
                        }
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
        if (::utility.isInitialized) utility.close()
        emojiPicker?.close()
        emojiPicker = null
        if (::keyboardBuilder.isInitialized) keyboardBuilder.dismissPopups()
        // Constrain the fixed-height key rows and two-line suggestions, never the editor or settings.
        appliedNightMode = desiredNightMode
        val keyboardScale = resources.configuration.fontScale.coerceAtMost(1.12f)
        keyboardContext = ContextThemeWrapper(this, R.style.Theme_CangjieVoiceKeyboard).apply {
            applyOverrideConfiguration(Configuration().apply {
                uiMode = appliedNightMode
                fontScale = keyboardScale
            })
        }
        appliedStyle = prefs.keyboardStyle
        appliedRoundedFont = prefs.roundedFontEnabled
        val skin = KeyboardSkin(keyboardContext, appliedStyle, appliedRoundedFont)
        currentSkin = skin
        keyboardBuilder = KeyboardViewBuilder(keyboardContext, this, skin)
        val view = LayoutInflater.from(keyboardContext).inflate(R.layout.ime_root, null)
        skin.applyToKeyboard(view)
        rootView = view
        val previewBubble = view.findViewById<TextView>(R.id.keyPreviewBubble)
        if (view is ViewGroup) {
            keyboardBuilder.attachPreviewOverlay(view, previewBubble)
        }

        idleStrip = view.findViewById(R.id.idleStrip)
        composingStrip = view.findViewById(R.id.composingStrip)
        voiceStrip = view.findViewById(R.id.voiceStrip)
        autofillStrip = view.findViewById(R.id.autofillStrip)
        autofill.attach(view.findViewById(R.id.autofillChipContainer))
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
            val match = checkedCalcMatch() ?: return@setOnClickListener
            onKeyPressFeedback()
            applyCalcReplace(match)
        }
        btnCalcAppend.setOnClickListener {
            val match = checkedCalcMatch() ?: return@setOnClickListener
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
        topStripContainer = view.findViewById(R.id.topStripContainer)
        toolbarMiddleContainer = view.findViewById(R.id.toolbarMiddleContainer)
        toolGrid = ToolGrid(view, skin, ::openToolbarGuide)
        utility = UtilityPanel(
            view.findViewById(R.id.utilityPanel), skin, prefs, serviceScope,
            searchMode = ::panelSearchMode,
            lookup = ::panelSearchCandidates,
            allowed = { toolAccess.allows(it) && !isDeviceLocked() },
            ordinary = { editorActive && editor.allowSmartInput && !isDeviceLocked() },
            feedback = ::onKeyPressFeedback, exit = ::showKeyboardTray,
            insert = { value ->
                toolAccess.available && !isDeviceLocked() && currentInputConnection?.commitText(value, 1) == true
            },
            manage = {
                showKeyboardTray()
                startActivity(Intent(this, PersonalSuggestionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            protect = ::updateWindowProtection,
        )
        toolsFolderGrid = view.findViewById(R.id.toolsFolderGrid)
        tvToolsHint = view.findViewById(R.id.tvToolsHint)
        dragDropIndicator = view.findViewById(R.id.dragDropIndicator)
        dragGhostView = view.findViewById(R.id.dragGhostView)
        ivDragGhostIcon = view.findViewById(R.id.ivDragGhostIcon)
        tvDragGhostBadge = view.findViewById(R.id.tvDragGhostBadge)
        tvDragGhostLabel = view.findViewById(R.id.tvDragGhostLabel)
        btnQuickPasteChip = view.findViewById(R.id.btnQuickPasteChip)
        tvComposing = view.findViewById(R.id.tvComposing)
        btnExpandCandidates = view.findViewById(R.id.btnExpandCandidates)
        btnVoiceLangChip = view.findViewById(R.id.btnVoiceLangChip)
        tvVoiceStatus = view.findViewById(R.id.tvVoiceStatus)
        btnMicActive = view.findViewById(R.id.btnMicActive)
        tvClipboardEmpty = view.findViewById(R.id.tvClipboardEmpty)
        btnMaskedClip = view.findViewById(R.id.btnMaskedClip)
        btnMaskedClip.setOnClickListener { button ->
            val timestamp = button.tag as? Long ?: return@setOnClickListener
            onKeyPressFeedback()
            pasteMaskedClip(timestamp)
        }
        handwritingCanvas = view.findViewById(R.id.handwritingCanvas)
        lookupBoxContainer = view.findViewById(R.id.lookupBoxContainer)
        tvLookupBadge = view.findViewById(R.id.tvLookupBadge)
        tvLookupInput = view.findViewById(R.id.tvLookupInput)
        btnLookupClear = view.findViewById(R.id.btnLookupClear)
        btnHandwritingRetry = view.findViewById(R.id.btnHandwritingRetry)

        val canvas = handwritingCanvas
        canvas.onStrokeStarted = {
            currentCandidates = emptyList()
            stripCandidateAdapter.submitList(emptyList())
            gridCandidateAdapter.submitList(emptyList())
            btnExpandCandidates.visibility = View.INVISIBLE
        }
        canvas.onInkReady = onInkReady@{ ink ->
            val revision = canvas.revision
            fun currentInk() = allowTools && !isDeviceLocked() && canvas === handwritingCanvas && isHandwritingActive &&
                revision == canvas.revision && canvas.hasStrokes()
            if (!currentInk()) return@onInkReady
            handwritingRecognizer.recognize(ink) { texts ->
                if (!currentInk()) return@recognize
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
                    if (!currentInk()) return@launch
                    currentCandidates = mapped
                    tvComposing.text = if (isLookupOnlyMode) "查碼" else "手寫"
                    stripCandidateAdapter.submitList(mapped)
                    btnExpandCandidates.visibility = if (mapped.size > 6) View.VISIBLE else View.INVISIBLE
                    if (!isLookupOnlyMode && mapped.isNotEmpty() && dbReady) {
                        val formatted = withContext(Dispatchers.IO) {
                            engine.reverseLookupFormatted(mapped.first().text, useCj5)
                        }
                        if (!currentInk() || isLookupOnlyMode) return@launch
                        if (formatted.isNotEmpty()) {
                            tvLookupInput.text = formatted
                            tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_primary))
                            btnLookupClear.visibility = View.VISIBLE
                        }
                    }
                    refreshTopBarState()
                }
            }
        }

        setupAdapters(view, skin)
        setupToolbarClicks(view)
        rebuildToolsFolder()
        refreshTopBarState()
        rebuildKeyboard()
        return view
    }

    private fun setupAdapters(view: View, skin: KeyboardSkin) {
        stripCandidateAdapter = CandidateAdapter(skin, isGridMode = false) { commitCandidate(it) }
        view.findViewById<RecyclerView>(R.id.rvCandidates).apply {
            layoutManager = LinearLayoutManager(this@CangjieImeService, LinearLayoutManager.HORIZONTAL, false)
            adapter = stripCandidateAdapter
            itemAnimator = null
        }

        gridCandidateAdapter = CandidateAdapter(skin, isGridMode = true) {
            commitCandidate(it)
            closeCandidateGrid()
        }
        view.findViewById<RecyclerView>(R.id.rvCandidateGrid).apply {
            layoutManager = GridLayoutManager(this@CangjieImeService, 5)
            adapter = gridCandidateAdapter
            itemAnimator = null
        }

        clipboardAdapter = ClipboardAdapter(
            skin = skin,
            onPastePicture = { item ->
                if (canUseClipboardNow()) {
                    if (composingBuffer.isNotEmpty() && pictures.canPaste(item, currentEditorInfo)) {
                        commitRawComposing()
                    }
                    if (pictures.paste(item, currentEditorInfo, currentInputConnection)) showKeyboardTray()
                }
            },
            onCopyPicture = { if (canUseClipboardNow()) pictures.copy(it) },
            onPinPicture = { if (canUseClipboardNow()) pictures.pin(it) },
            onDeletePicture = { if (canUseClipboardNow()) pictures.delete(it) },
            onPaste = { pasteClipboardItem(it) },
            onTogglePin = { if (canUseClipboardNow()) clipboardTracker.togglePin(it.id) },
            onDelete = { if (canUseClipboardNow()) clipboardTracker.delete(it.id) },
        )
        view.findViewById<RecyclerView>(R.id.rvClipboard).apply {
            layoutManager = GridLayoutManager(this@CangjieImeService, 2)
            adapter = clipboardAdapter
            itemAnimator = null
        }
    }

    private fun setupToolbarClicks(view: View) {
        btnToolsMenu.setOnClickListener {
            if (!editorActive || editor.deviceLocked || isDeviceLocked()) return@setOnClickListener
            onKeyPressFeedback()
            if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
            if (toolsPanel.visibility == View.VISIBLE) {
                showKeyboardTray()
            } else {
                showToolsTray()
            }
        }

        view.findViewById<ImageButton>(R.id.btnToolsBack).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        lookupBoxContainer.setOnClickListener {
            onKeyPressFeedback()
            toggleLookupOnlyMode()
        }

        // The scroll container consumes taps on the hint, including its empty right edge.
        tvLookupInput.setOnClickListener { lookupBoxContainer.performClick() }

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
            if (!currentMode.isChinese) {
                val zh = prefs.enabledModes.firstOrNull { it == prefs.defaultChineseMode }
                    ?: prefs.enabledModes.firstOrNull { it.isChinese }
                    ?: InputMode.CANGJIE_3
                currentMode = zh
                prefs.lastActiveMode = zh
            }
            currentPage = KeyboardPage.ALPHA
            showKeyboardTray()
            rebuildKeyboard()
        }

        for ((id, key) in listOf(
            R.id.btnHwComma to HandwritingKey.COMMA,
            R.id.btnHwPeriod to HandwritingKey.PERIOD,
            R.id.btnHwSpace to HandwritingKey.SPACE,
            R.id.btnHwBackspace to HandwritingKey.BACKSPACE,
            R.id.btnHwEnter to HandwritingKey.ENTER,
        )) {
            view.findViewById<View>(id).setOnClickListener { onHandwritingKey(key) }
        }

        btnQuickPasteChip.setOnClickListener {
            if (!canUseClipboardNow()) return@setOnClickListener
            val imageTime = btnQuickPasteChip.tag as? Long
            if (imageTime != null) {
                if (imageTime == freshImageTime()) {
                    onKeyPressFeedback()
                    dismissedImageTime = imageTime
                    showClipboardTray()
                }
                refreshQuickPasteChip()
                return@setOnClickListener
            }
            val candidate = clipboardTracker.getQuickPasteCandidate()
            if (candidate == null || candidate != btnQuickPasteChip.tag) {
                refreshQuickPasteChip()
                return@setOnClickListener
            }
            onKeyPressFeedback()
            if (candidate.isSensitive) {
                pasteMaskedClip(candidate.item.timestamp)
            } else {
                pasteClipboardItem(candidate.item)
            }
        }

        view.findViewById<ImageButton>(R.id.btnAutofillDismiss).setOnClickListener {
            onKeyPressFeedback()
            autofill.clear()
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
            if (!voiceSessionAllowed()) return@setOnClickListener
            voiceController.cancel()
            onKeyPressFeedback()
            activeVoiceLang = when (activeVoiceLang) {
                VoiceLanguage.CANTONESE_HK -> VoiceLanguage.MANDARIN_TW
                VoiceLanguage.MANDARIN_TW -> VoiceLanguage.ENGLISH_US
                else -> VoiceLanguage.CANTONESE_HK
            }
            clearVoiceComposing()
            basicVoiceMode = false
            btnVoiceLangChip.text = voiceChipLabel(activeVoiceLang)
            tvVoiceStatus.text = listeningPrompt()
            consecutiveSilentTimeouts = 0
            cancelScheduledVoiceRestart()
            startMicPulse()
            startVoiceRecognitionSession()
        }

        btnExpandCandidates.setOnClickListener {
            onKeyPressFeedback()
            if (showingPredictions || (personal.candidates.isNotEmpty() && composingBuffer.isEmpty())) {
                dismissPredictions()
            } else if (candidateGridOverlay.visibility == View.VISIBLE) {
                closeCandidateGrid()
            } else {
                showCandidateGridTray()
            }
        }

        view.findViewById<ImageButton>(R.id.btnCloseCandidateGrid).setOnClickListener {
            onKeyPressFeedback()
            closeCandidateGrid()
        }

        view.findViewById<ImageButton>(R.id.btnClipboardBack).setOnClickListener {
            onKeyPressFeedback()
            showKeyboardTray()
        }

        view.findViewById<TextView>(R.id.btnClearUnpinned).setOnClickListener {
            if (!canUseClipboardNow()) return@setOnClickListener
            onKeyPressFeedback()
            clipboardTracker.clearUnpinned()
            pictures.clearUnpinned()
        }
    }

    private fun resetEditorTools() {
        if (::utility.isInitialized) utility.close()
        emojiPicker?.close()
        englishContext = ""
        mainHandler.removeCallbacksAndMessages(null)
        clipboardTracker.stop()
        if (!offlineBuild) pictures.reset()
        if (::clipboardAdapter.isInitialized) {
            clipboardAdapter.submitList(emptyList(), emptyList())
            // Recycle hidden rows now, so their text and bitmaps do not wait for the next layout.
            val list = rootView?.findViewById<RecyclerView>(R.id.rvClipboard)
            if (list != null && list.childCount > 0) list.adapter = clipboardAdapter
        }
        if (::tvCalcPreview.isInitialized) tvCalcPreview.text = ""
        if (::btnMaskedClip.isInitialized) {
            btnMaskedClip.tag = null
            btnMaskedClip.visibility = View.GONE
        }
        if (::btnQuickPasteChip.isInitialized) {
            btnQuickPasteChip.tag = null
            btnQuickPasteChip.text = ""
            btnQuickPasteChip.visibility = View.GONE
        }
        if (::keyboardBuilder.isInitialized) keyboardBuilder.dismissPopups()
        lookupBuffer.setLength(0)
        isHandwritingActive = false
        isLookupOnlyMode = false
        if (::handwritingCanvas.isInitialized) handwritingCanvas.clear()
        if (::tvLookupInput.isInitialized) tvLookupInput.text = ""
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        updateEditorPolicy(attribute, restarting)
    }

    private fun updateEditorPolicy(attribute: EditorInfo?, restarting: Boolean) {
        val nextEditor = EditorPolicy(
            attribute?.inputType ?: 0, attribute?.imeOptions ?: 0, isDeviceLocked(), attribute?.packageName,
        )
        val field = attribute?.let { AutofillField(it.packageName, it.fieldId, it.fieldName, it.inputType) }
        // Some editors restart input without a matching finish callback.
        val keepAutofill = restarting && editorActive && !nextEditor.deviceLocked &&
            !editor.deviceLocked && editor.privacy == nextEditor.privacy && field?.sameFieldAs(autofillField) == true
        autofillField = field
        editor = nextEditor
        if (editorActive) finishEditorSession(keepAutofill) else autofill.clear()
        updateWindowProtection()
    }

    private fun updateWindowProtection() {
        val target = window?.window ?: return
        val secure = !editorActive || privateField || offlineBuild || autofill.visible ||
            personal.candidates.isNotEmpty() ||
            (::clipboardPanel.isInitialized && clipboardPanel.isVisible) ||
            (::utility.isInitialized && utility.showingPersonal) ||
            (::btnQuickPasteChip.isInitialized && btnQuickPasteChip.isVisible && idleStrip.isVisible)
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (secure == (target.attributes.flags and flag != 0)) return
        if (secure) target.addFlags(flag) else target.clearFlags(flag)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // The same input connection can survive a lock/unlock cycle.
        if (editor.deviceLocked != isDeviceLocked()) updateEditorPolicy(info, restarting = false)
        if (appliedNightMode != desiredNightMode || appliedStyle != prefs.keyboardStyle ||
            appliedRoundedFont != prefs.roundedFontEnabled) {
            autofill.clear()
            setInputView(onCreateInputView())
        }
        cursorConnection = null
        editorActive = true
        currentEditorInfo = info
        personal.start(editor)
        hasSelection = info?.initialSelStart != info?.initialSelEnd
        insertionStart = if (editor.promptDictionary && !hasSelection) info?.initialSelEnd ?: -1 else -1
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
        rankedSuggestions = null
        currentCandidates = emptyList()
        currentPage = KeyboardPage.ALPHA
        if (rootView != null) {
            quickPunctBar.visibility = View.GONE
        }
        stopVoiceTyping(keepStatusBriefly = false)
        showKeyboardTray()

        when {
            editor.numeric -> {
                currentMode = InputMode.ENGLISH
                currentPage = KeyboardPage.NUMPAD
            }
            passwordField || editor.address -> {
                currentMode = InputMode.ENGLISH
            }
            else -> {
                val enabled = prefs.enabledModes
                currentMode = if (prefs.lastActiveMode in enabled) prefs.lastActiveMode else enabled.first()
            }
        }

        if (allowClipboard) {
            clipboardTracker.start()
        }
        refreshClipboardUi()
        updateAutoCapitalization()
        refreshTopBarState()
        rebuildKeyboard()
        refreshNumpadCalculator()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (editorActive && editor.deviceLocked != isDeviceLocked()) {
            endVisibleSession()
            return
        }
        if (allowClipboard) {
            clipboardTracker.captureCurrentClip()
            refreshClipboardUi()
            refreshQuickPasteChip()
        }
    }

    private fun finishEditorSession(keepAutofill: Boolean = false) {
        cursorConnection = null
        editorActive = false
        updateWindowProtection()
        currentEditorInfo = null
        insertionStart = -1
        rankedSuggestions = null
        personal.stop()
        cancelToolDrag()
        queryJob?.cancel()
        dismissPredictions()
        if (!keepAutofill) autofill.clear()
        resetEditorTools()
        currentCalcMatch = null
        // The framework finishes the old composing span. Never edit the incoming field here.
        voicePartialText = ""
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        composingBuffer.setLength(0)
        currentCandidates = emptyList()
        if (::tvComposing.isInitialized) tvComposing.text = ""
        if (::stripCandidateAdapter.isInitialized) stripCandidateAdapter.submitList(emptyList())
        if (::gridCandidateAdapter.isInitialized) gridCandidateAdapter.submitList(emptyList())
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        finishEditorSession()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        if (editorActive) finishEditorSession()
        super.onFinishInput()
    }

    override fun onDestroy() {
        if (::utility.isInitialized) utility.close()
        stopObservingRanking?.invoke()
        stopObservingFunctionKey?.invoke()
        stopObservingClipboard?.invoke()
        unregisterReceiver(screenOffReceiver)
        editorActive = false
        personal.stop()
        autofill.clear()
        super.onDestroy()
        stopMicPulse()
        cancelScheduledVoiceRestart()
        if (::keyboardBuilder.isInitialized) {
            keyboardBuilder.dismissPopups()
        }
        clipboardTracker.stop()
        if (!offlineBuild) pictures.reset()
        mainHandler.removeCallbacksAndMessages(null)
        voiceController.destroy()
        handwritingRecognizer.close()
        // A synchronous SQLite query may still be unwinding on an IO dispatcher.
        val serviceJob = checkNotNull(serviceScope.coroutineContext[Job])
        serviceScope.cancel()
        serviceJob.invokeOnCompletion { dataSource.close() }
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

    private fun faceFor(key: FunctionKey) =
        FunctionKeyFace.of(key, allowClipboard, prefs.simplifiedOutputEnabled)

    override fun functionKeyFace() = faceFor(toolAccess.shortcut(prefs.functionKey))

    override fun onFunctionKey(face: FunctionKeyFace, customize: Boolean) {
        if (!currentMode.isChinese || !keyboardRowsContainer.isShown || isToolDragging ||
            !toolAccess.available || isDeviceLocked() || face != functionKeyFace()
        ) return
        onKeyPressFeedback()
        if (isVoiceActive && (customize || face.key != FunctionKey.VOICE)) {
            stopVoiceTyping(keepStatusBriefly = false)
        }
        when {
            customize -> showToolsTray(ToolGrid.Page.ASSIGN)
            face.key == FunctionKey.ALL -> showToolsTray(ToolGrid.Page.ALL)
            else -> runFunction(face)
        }
    }

    private fun runFunction(face: FunctionKeyFace) {
        val key = face.key
        if (!toolAccess.allows(key) || isDeviceLocked() || face != faceFor(key)) return
        if (key == FunctionKey.ALL) {
            showToolsTray(ToolGrid.Page.ASSIGN)
            return
        }
        if (toolsPanel.isVisible) showKeyboardTray()
        when (key) {
            FunctionKey.VOICE -> toggleVoiceTyping()
            FunctionKey.LANGUAGE -> switchModeQuick()
            else -> key.tool?.let(::executeToolbarTool)
        }
    }

    private fun switchModeQuick() {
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
        val direct = editor.directTyping(currentMode.isChinese)
        if (!direct && currentMode == InputMode.ENGLISH && composingBuffer.isEmpty()) {
            englishContext = if (!hasSelection)
                currentInputConnection?.getTextBeforeCursor(ENGLISH_CONTEXT, 0)?.toString().orEmpty()
            else ""
        }
        personal.typed()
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

    override fun onSymbolKey(text: String) = insertSymbol(text, literal = false)

    private fun punctuationFor(symbol: String): String {
        if (!SmartPunctuation.supports(symbol) || currentPage != KeyboardPage.ALPHA ||
            !editorActive || !editor.allowSmartInput || hasSelection || !prefs.smartPunctuation ||
            isDeviceLocked()) return symbol
        val before = try {
            currentInputConnection?.getTextBeforeCursor(SmartPunctuation.CONTEXT, 0)?.toString()
        } catch (_: RuntimeException) {
            null
        }
        return if (before.isNullOrEmpty()) symbol else SmartPunctuation.resolve(symbol, before)
    }

    private fun insertSymbol(symbol: String, literal: Boolean) {
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        quickPunctBar.visibility = View.GONE

        dismissPredictions()
        if (symbol == "*" && currentMode.isChinese && currentPage == KeyboardPage.ALPHA) {
            composingBuffer.append('*')
            syncComposingToField()
            refreshCandidates()
            return
        }

        if (composingBuffer.isNotEmpty()) {
            if (currentMode.isChinese) commitFirstOrRaw() else commitRawComposing()
            dismissPredictions()
        }
        // Resolve after the current word is committed. A pending Cangjie code is Latin text.
        val text = if (literal) symbol else punctuationFor(symbol)
        if (text == "=" && currentPage == KeyboardPage.NUMPAD && !privateField) {
            val match = evaluateTrailingCalc()
            if (match != null) {
                applyCalcReplace(match)
                return
            }
        }
        if (text.length == 1 && (text[0].isDigit() || text[0] in "@._+-'")) personal.typed()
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
            val hadPreview = voicePartialText.isNotEmpty()
            stopVoiceTyping(keepStatusBriefly = false)
            if (hadPreview) return
        }

        personal.typed()
        if (composingBuffer.isNotEmpty()) {
            composingBuffer.deleteCharAt(composingBuffer.lastIndex)
            if (composingBuffer.isEmpty()) {
                englishContext = ""
                queryJob?.cancel()
                rankedSuggestions = null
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
        if (editor.prose && !currentMode.isChinese && !hasSelection && currentPage == KeyboardPage.ALPHA && now - lastSpaceTapMs < 350L) {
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
        if (currentInputConnection?.commitText(" ", 1) == true && currentMode == InputMode.ENGLISH &&
            currentPage == KeyboardPage.ALPHA) requestPredictions(" ")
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

    override fun cursorStepDp() = prefs.cursorSensitivity.stepDp

    override fun onCursorMove(steps: Int) {
        if (!editorActive || editor.deviceLocked || steps == 0) return
        val connection = currentInputConnection ?: return
        if (cursorConnection == null) {
            cursorConnection = connection
            lastSpaceTapMs = 0L
            quickPunctBar.visibility = View.GONE
            dismissPredictions()
            // Leave unfinished text exactly where it is. Recommitting here can replace a
            // selection, insert a candidate or cause the caret to jump back on release.
            val finishSpan = composingBuffer.isNotEmpty() || voicePartialText.isNotEmpty()
            if (isVoiceActive) {
                voicePartialText = ""
                stopVoiceTyping(keepStatusBriefly = false)
            }
            if (composingBuffer.isNotEmpty()) clearComposing()
            if (finishSpan) connection.finishComposingText()
        }
        if (connection !== cursorConnection) return
        // Let the editor handle visual direction, text boundaries and emoji clusters.
        // Never read surrounding text or calculate UTF-16 offsets to move the caret.
        val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps).coerceAtMost(64)) {
            sendDownUpKeyEvents(key)
        }
    }

    override fun onCursorEnd(cancelled: Boolean) {
        val previous = cursorConnection ?: return
        cursorConnection = null
        if (cancelled || !editorActive || previous !== currentInputConnection) return
        if (!privateField && !currentMode.isChinese && !hasSelection) {
            updateAutoCapitalization()
            keyboardBuilder.updateShiftUi(shiftState)
        }
    }

    override fun onSpacePicker() {
        if (!editorActive) return
        lastSpaceTapMs = 0L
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
            val tv = TextView(keyboardContext).apply {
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
                    insertSymbol(sym, literal = true)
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
        val raw = composingBuffer.toString()
        val display = if (currentMode.isChinese) {
            CangjieRadicals.codeToRadicals(raw)
        } else {
            raw
        }
        tvComposing.text = display
        currentInputConnection?.setComposingText(raw, 1)
        refreshTopBarState()
    }

    private fun learningGeneration(): Long? {
        if (!editorActive || !editor.allowSmartInput || isHandwritingActive || hasSelection ||
            !prefs.adaptiveSuggestions || isDeviceLocked()) return null
        return learning.generation
    }

    private suspend fun rankSuggestions(
        rows: List<Candidate>, mode: InputMode, composing: String?, generation: Long?,
    ) = if (generation == null) RankedSuggestions(rows)
        else learning.rank(rows, mode, composing, generation)

    private fun allowCangjieCorrections() = editorActive && editor.allowSmartInput &&
        !isHandwritingActive && (currentMode == InputMode.CANGJIE_3 || currentMode == InputMode.CANGJIE_5) &&
        prefs.cangjieCorrectionEnabled && !isDeviceLocked()

    private fun refreshCandidates() {
        rankedSuggestions = null
        val raw = composingBuffer.toString()
        if (passwordField || raw.isEmpty() || !dbReady) {
            currentCandidates = emptyList()
            stripCandidateAdapter.submitList(emptyList())
            gridCandidateAdapter.submitList(emptyList())
            return
        }

        val mode = currentMode
        val before = if (mode == InputMode.ENGLISH) englishContext else ""
        // A fast space must never accept a result for an earlier code.
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        gridCandidateAdapter.submitList(emptyList())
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
            cangjieCorrectionEnabled = raw.length in 3..5 && allowCangjieCorrections(),
        )

        queryJob?.cancel()
        val generation = learningGeneration()
        queryJob = serviceScope.launch {
            val base = withContext(Dispatchers.IO) {
                engine.query(rawInput = raw, mode = mode, options = options, beforeCursorText = before)
            }
            // Chinese Space always commits the dictionary's first result, even if a previous
            // selection is still being encrypted. Never wait for the learning queue to enable it.
            if (generation != null && mode.isChinese && currentMode == mode &&
                editorActive && composingBuffer.toString() == raw) currentCandidates = base.take(1)
            val batch = rankSuggestions(base, mode, raw, generation)
            if (!editorActive || currentMode != mode || composingBuffer.toString() != raw) return@launch
            rankedSuggestions = batch.takeIf { it.generation != null && it.generation == learningGeneration() }
            val results = rankedSuggestions?.rows ?: base
            currentCandidates = results
            renderTypingStrip()
            if (mode == InputMode.ENGLISH) {
                rootView?.findViewById<RecyclerView>(R.id.rvCandidates)?.scrollToPosition(0)
            }
            if (candidateGridOverlay.visibility == View.VISIBLE) {
                gridCandidateAdapter.submitList(results)
            }
            btnExpandCandidates.visibility = if (results.size > 6) View.VISIBLE else View.INVISIBLE
        }
    }

    // Keep saved suggestions separate: space always follows the normal dictionary and mode.
    private fun renderTypingStrip() {
        if (!editorActive || isHandwritingActive || showingPredictions || !::stripCandidateAdapter.isInitialized) return
        val extra = personal.candidates
        val composing = composingBuffer.isNotEmpty()
        val ordinary = if (composing) currentCandidates else emptyList()
        val rows = when {
            extra.isEmpty() -> ordinary
            currentMode.isChinese && ordinary.isNotEmpty() -> ordinary.take(1) + extra + ordinary.drop(1)
            else -> extra + ordinary
        }
        stripCandidateAdapter.submitList(rows)
        if (extra.isNotEmpty()) rootView?.findViewById<RecyclerView>(R.id.rvCandidates)?.scrollToPosition(0)
        if (!composing) {
            btnExpandCandidates.setImageResource(if (extra.isEmpty()) R.drawable.ic_expand else R.drawable.ic_close)
            btnExpandCandidates.contentDescription = if (extra.isEmpty()) "展開候選字" else "關閉個人建議"
            btnExpandCandidates.visibility = if (extra.isEmpty()) View.INVISIBLE else View.VISIBLE
        }
        refreshTopBarState()
    }

    private fun commitCandidate(candidate: Candidate, tapped: Boolean = true) {
        if (!editorActive || passwordField || isDeviceLocked()) return
        if (candidate.type == CandidateType.CANGJIE_CORRECTION &&
            (!tapped || !allowCangjieCorrections() || composingBuffer.isEmpty() ||
                currentCandidates.none { it === candidate })) return
        if (isHandwritingActive && (!allowTools || !handwritingCanvas.hasStrokes() ||
                currentCandidates.none { it === candidate })) return
        onKeyPressFeedback()
        if (candidate.type == CandidateType.PERSONAL) {
            val accepted = editor.allowPersonal && !hasSelection && personal.accept(currentInputConnection, candidate)
            personal.cancel()
            if (accepted) {
                clearComposing()
                lastSpaceTapMs = 0L
                if (!currentMode.isChinese) {
                    updateAutoCapitalization()
                    keyboardBuilder.updateShiftUi(shiftState)
                }
            }
            return
        }
        val text = if (candidate.appendSpace && editor.prose) "${candidate.text} " else candidate.text
        if (isHandwritingActive && isLookupOnlyMode) {
            appendToLookupBuffer(candidate.text)
            clearHandwritingStroke()
            return
        }
        val selected = if (tapped && !isHandwritingActive && !hasSelection) rankedSuggestions else null
        val replaceAt = insertionStart
        val previousPick = prediction?.takeIf { it.dictionaryOnly && candidate.type == CandidateType.NEXT_WORD }
        dismissPredictions()
        val committed = currentInputConnection?.commitText(text, 1) == true
        if (committed && selected != null && selected.generation == learningGeneration()) {
            learning.record(selected, candidate)
        }
        if (isHandwritingActive) {
            if (committed) clearHandwritingStroke()
            return
        }
        clearComposing()
        if (committed && ((currentMode.isChinese && candidate.type != CandidateType.ENGLISH_WORD) ||
                (currentMode == InputMode.ENGLISH && candidate.appendSpace))) {
            requestPredictions(text, replaceAt, previousPick)
        }
        if (!currentMode.isChinese) {
            updateAutoCapitalization()
            keyboardBuilder.updateShiftUi(shiftState)
        }
    }

    private fun requestPredictions(seed: String, replaceAt: Int = -1, previousPick: NextWordRequest? = null) {
        if (!editorActive || !dbReady || hasSelection || isDeviceLocked()) return
        val mode = currentMode
        val request = NextWordRequest.afterCommit(
            seed, mode, editor, replaceAt, previousPick,
        ) ?: return
        val english = mode == InputMode.ENGLISH
        val hongKong = !english && prefs.hongKongPredictions && editor.allowSmartInput
        val includeEnglish = !request.dictionaryOnly && prefs.inlineEnglishEnabled
        val windowSize = when {
            english -> ENGLISH_CONTEXT
            hongKong && includeEnglish -> HK_PREDICTION_CONTEXT
            else -> PREDICTION_CONTEXT
        }
        val generation = if (request.dictionaryOnly) null else learningGeneration()
        val connection = currentInputConnection ?: return
        val simplified = prefs.simplifiedOutputEnabled
        prediction = request
        predictionJob?.cancel()
        predictionJob = serviceScope.launch {
            val base = withContext(Dispatchers.IO) {
                val context = request.context(windowSize) { connection.getTextBeforeCursor(windowSize, 0) }
                when {
                    context == null -> emptyList()
                    english -> engine.predictEnglish(context, limit = 12)
                    else -> engine.predictNext(context, simplified, limit = 12, hongKong = hongKong,
                        includeEnglish = includeEnglish)
                }
            }
            val batch = rankSuggestions(base, mode, null, generation)
            if (!editorActive || mode != currentMode || prediction !== request || isDeviceLocked()) return@launch
            rankedSuggestions = batch.takeIf { it.generation != null && it.generation == learningGeneration() }
            val results = rankedSuggestions?.rows ?: base
            if (results.isEmpty()) {
                dismissPredictions()
                return@launch
            }
            // Keep suggestions separate from composing candidates: space stays a space.
            showingPredictions = true
            tvComposing.text = if (english) "Next" else if (simplified) "联想" else "聯想"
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
        hasSelection = newSelStart != newSelEnd
        // A conversion replaces the composing code. Its start, not the end of the Latin
        // code, is the insertion point for the selected Chinese character.
        insertionStart = when {
            !editorActive || hasSelection || !editor.promptDictionary -> -1
            composingBuffer.isNotEmpty() && candidatesStart >= 0 && newSelEnd == candidatesEnd -> candidatesStart
            else -> newSelEnd
        }
        // Skip intermediate lookups while dragging. The final position updates the shift key.
        if (cursorConnection != null) return
        if (isVoiceActive && voicePartialText.isNotEmpty() &&
            (hasSelection || (candidatesEnd >= 0 && newSelEnd != candidatesEnd))
        ) {
            // Keep the preview where it is. Clearing or committing it here could replace a selection.
            voicePartialText = ""
            stopVoiceTyping(keepStatusBriefly = false)
            currentInputConnection?.finishComposingText()
            return
        }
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
        if (editorActive && editor.allowPersonal) {
            personal.selection(currentInputConnection, newSelStart, newSelEnd)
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
        val pending = prediction ?: return
        if (!pending.acceptsSelection(newSelStart, newSelEnd)) dismissPredictions()
        else if (!pending.dictionaryOnly && oldSelEnd != newSelEnd) requestPredictions(pending.seed)
    }

    private fun dismissPredictions() {
        personal.cancel()
        prediction = null
        predictionJob?.cancel()
        predictionJob = null
        if (!showingPredictions) return
        rankedSuggestions = null
        showingPredictions = false
        stripCandidateAdapter.submitList(emptyList())
        btnExpandCandidates.setImageResource(R.drawable.ic_expand)
        btnExpandCandidates.contentDescription = "展開候選字"
        btnExpandCandidates.visibility = View.INVISIBLE
        refreshTopBarState()
    }

    private fun onHandwritingKey(key: HandwritingKey) {
        if (!allowTools || !isHandwritingActive || isDeviceLocked()) return
        onKeyPressFeedback()
        val top = currentCandidates.firstOrNull()
        val action = handwritingAction(key, isLookupOnlyMode, handwritingCanvas.hasStrokes(), top != null)
        val suffix = when (key) {
            HandwritingKey.COMMA -> "，"
            HandwritingKey.PERIOD -> "。"
            HandwritingKey.SPACE -> " "
            else -> ""
        }
        when (action) {
            HandwritingAction.IGNORE -> return
            HandwritingAction.CLEAR_INK -> clearHandwritingStroke()
            HandwritingAction.DELETE_LOOKUP -> {
                if (lookupBuffer.isNotEmpty()) {
                    lookupBuffer.setLength(Character.offsetByCodePoints(lookupBuffer, lookupBuffer.length, -1))
                    updateLookupBoxUi()
                }
            }
            HandwritingAction.DELETE -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            HandwritingAction.CHOOSE -> top?.let { commitCandidate(it, tapped = false) }
            HandwritingAction.CHOOSE_AND_PUNCTUATE -> {
                if (top != null && currentInputConnection?.commitText(top.text + suffix, 1) == true) {
                    clearHandwritingStroke()
                }
            }
            HandwritingAction.INSERT -> if (key == HandwritingKey.ENTER) onEnter()
                else currentInputConnection?.commitText(suffix, 1)
        }
    }

    private fun leaveHandwriting() {
        if (!isHandwritingActive) return
        isHandwritingActive = false
        isLookupOnlyMode = false
        lookupBuffer.setLength(0)
        tvLookupInput.text = ""
        clearHandwritingStroke()
    }

    private fun toggleLookupOnlyMode() {
        if (!isHandwritingActive || !allowTools || isDeviceLocked()) return
        isLookupOnlyMode = !isLookupOnlyMode
        if (!isLookupOnlyMode) lookupBuffer.setLength(0)
        if (!privateField && isLookupOnlyMode && lookupBuffer.isEmpty()) {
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
        currentSkin.applyCard(lookupBoxContainer, highlighted = isLookupOnlyMode)
        currentSkin.applyChip(tvLookupBadge, active = isLookupOnlyMode)
        tvLookupBadge.text = if (isLookupOnlyMode) "查碼中" else "查碼"

        val query = lookupBuffer.toString()
        if (query.isNotEmpty() && dbReady) {
            btnLookupClear.visibility = View.VISIBLE
            serviceScope.launch {
                val formatted = withContext(Dispatchers.IO) {
                    engine.reverseLookupFormatted(query, useCj5)
                }
                if (!allowTools || !isHandwritingActive || !isLookupOnlyMode || lookupBuffer.toString() != query) return@launch
                tvLookupInput.text = formatted.ifEmpty { query }
                tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_primary))
            }
        } else if (isLookupOnlyMode) {
            btnLookupClear.visibility = View.GONE
            tvLookupInput.text = "手寫字即可查倉頡碼（不送出）"
            tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
        } else {
            btnLookupClear.visibility = View.GONE
            tvLookupInput.text = "點此查碼，或直接手寫顯示倉頡碼"
            tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
        }
    }

    private fun clearHandwritingStroke() {
        if (::handwritingCanvas.isInitialized) {
            handwritingCanvas.clear()
        }
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        gridCandidateAdapter.submitList(emptyList())
        btnExpandCandidates.visibility = View.INVISIBLE
        refreshTopBarState()
    }

    private fun prepareHandwritingModel() {
        val canvas = handwritingCanvas
        fun currentPanel() = isHandwritingActive && canvas === handwritingCanvas && allowTools && !isDeviceLocked()
        if (!currentPanel()) return
        btnHandwritingRetry.visibility = View.GONE
        handwritingRecognizer.ensureModelReady(
            onStatus = { msg ->
                if (currentPanel()) {
                    tvLookupInput.text = msg
                    tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
                }
            },
            onReady = {
                if (currentPanel()) {
                    btnHandwritingRetry.visibility = View.GONE
                    updateLookupBoxUi()
                    canvas.retryPendingInk()
                }
            },
            onError = { err ->
                if (currentPanel()) {
                    tvLookupInput.text = err
                    tvLookupInput.setTextColor(ContextCompat.getColor(keyboardContext, R.color.status_warn))
                    btnHandwritingRetry.visibility = View.VISIBLE
                }
            },
        )
    }

    private fun commitFirstOrRaw() {
        val first = currentCandidates.spaceCandidate(currentMode)
        if (first != null) {
            commitCandidate(first, tapped = false)
        } else {
            val raw = composingBuffer.toString()
            val text = if (currentMode.isChinese) raw else "$raw "
            val committed = currentInputConnection?.commitText(text, 1) == true
            clearComposing()
            if (committed && currentMode == InputMode.ENGLISH) {
                lastSpaceTapMs = System.currentTimeMillis()
                requestPredictions(text)
            }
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
        rankedSuggestions = null
        personal.cancel()
        englishContext = ""
        queryJob?.cancel()
        composingBuffer.setLength(0)
        tvComposing.text = ""
        currentCandidates = emptyList()
        stripCandidateAdapter.submitList(emptyList())
        gridCandidateAdapter.submitList(emptyList())
        showKeyboardTray()
    }

    // --- Inline Gboard-style voice typing (zero popup, zero overlay, zero IME switching) ---

    private fun toggleVoiceTyping() {
        if (!allowTools || isDeviceLocked()) return
        if (!keyboardRowsContainer.isVisible) showKeyboardTray()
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
        basicVoiceMode = false
        voicePartialText = ""
        consecutiveSilentTimeouts = 0
        btnVoiceLangChip.text = voiceChipLabel(activeVoiceLang)
        tvVoiceStatus.text = listeningPrompt()
        refreshTopBarState()
        startMicPulse()
        startVoiceRecognitionSession()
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

    private fun voiceSessionAllowed(): Boolean {
        if (!isVoiceActive) return false
        if (allowTools && !isDeviceLocked()) return true
        endVisibleSession()
        return false
    }

    private fun startVoiceRecognitionSession() {
        if (!voiceSessionAllowed()) return
        voiceController.start(
            activeVoiceLang.tag,
            VoiceConfig.allowedSwitchLanguages(activeVoiceLang.tag, prefs.defaultChineseVoice.tag),
            basicMode = basicVoiceMode,
        )
    }

    private fun scheduleContinuousVoiceRestart(delayMs: Long = 60L) {
        cancelScheduledVoiceRestart()
        val runnable = Runnable {
            if (isVoiceActive) {
                if (micPulseAnimator == null) startMicPulse()
                startVoiceRecognitionSession()
            }
        }
        voiceRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledVoiceRestart() {
        voiceRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        voiceRestartRunnable = null
    }

    private fun maybeConvertVoiceText(text: String): String {
        val formatted = SpokenPunctuation.format(text, activeVoiceLang, prefs.spokenPunctuationEnabled)
        return if (prefs.simplifiedOutputEnabled && activeVoiceLang != VoiceLanguage.ENGLISH_US && dbReady) {
            engine.toSimplified(formatted)
        } else {
            formatted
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

    private fun pasteMaskedClip(timestamp: Long) {
        if (!canUseClipboardNow()) return
        if (!clipboardTracker.canPasteMasked(timestamp)) {
            clipboardTracker.captureCurrentClip()
            refreshClipboardUi()
            refreshQuickPasteChip()
            return
        }
        if (composingBuffer.isNotEmpty()) commitRawComposing()
        if (currentInputConnection?.performContextMenuAction(android.R.id.paste) != true) return
        clipboardTracker.markQuickPasteUsed(-1L)
        showKeyboardTray()
        refreshQuickPasteChip()
    }

    private fun pasteClipboardItem(item: ClipboardItem) {
        if (!canUseClipboardNow()) return
        if (clipboardTracker.getItems().none { it.id == item.id && it.timestamp == item.timestamp }) {
            refreshClipboardUi()
            refreshQuickPasteChip()
            return
        }
        if (composingBuffer.isNotEmpty()) {
            commitRawComposing()
        }
        if (currentInputConnection?.commitText(item.text, 1) != true) return
        clipboardTracker.markQuickPasteUsed(item.id)
        refreshQuickPasteChip()
        showKeyboardTray()
    }

    private val expireHistory = Runnable {
        if (allowClipboard) {
            clipboardTracker.expireNow()
            pictures.expireNow()
            refreshClipboardUi()
            refreshQuickPasteChip()
        }
    }

    private fun refreshClipboardUi() {
        mainHandler.removeCallbacks(expireHistory)
        if (rootView == null || !::clipboardAdapter.isInitialized || !::tvClipboardEmpty.isInitialized) return
        val masked = if (allowClipboard) clipboardTracker.maskedTimestamp() else null
        btnMaskedClip.tag = masked
        btnMaskedClip.visibility = if (masked != null) View.VISIBLE else View.GONE
        val items = if (allowClipboard) clipboardTracker.getItems() else emptyList()
        val images = if (allowClipboard) {
            pictures.observe(clipboardTracker.currentImageUri(), clipboardTracker.currentImageTimestamp())
            pictures.items
        } else emptyList()
        clipboardAdapter.submitList(items, images)
        // Update a panel that stays open, even if Android delays background jobs.
        val oldest = minOf(
            items.filterNot { it.isPinned }.minOfOrNull { it.timestamp } ?: Long.MAX_VALUE,
            images.filterNot { it.isPinned }.minOfOrNull { it.timestamp } ?: Long.MAX_VALUE,
            masked ?: Long.MAX_VALUE,
        )
        clipboardDelay(oldest, System.currentTimeMillis(), prefs.clipboardRetention.millis)?.let {
            mainHandler.postDelayed(expireHistory, it)
        }
        val needsHint = images.any { !pictures.canPaste(it, currentEditorInfo) }
        rootView?.findViewById<TextView>(R.id.tvPictureHint)?.visibility =
            if (needsHint) View.VISIBLE else View.GONE
        tvClipboardEmpty.visibility = if (masked == null && items.isEmpty() && images.isEmpty()) View.VISIBLE else View.GONE
    }

    // --- Android 11+ Inline Autofill Suggestions (Bitwarden / Google Password Manager / OTP) ---

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? =
        if (isDeviceLocked()) null else autofill.request(desiredNightMode == Configuration.UI_MODE_NIGHT_YES)

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean =
        editorActive && !editor.deviceLocked && !isDeviceLocked() &&
            autofill.show(response, desiredNightMode == Configuration.UI_MODE_NIGHT_YES)

    private val expireChip = Runnable { refreshQuickPasteChip() }
    private var dismissedImageTime: Long? = null

    // Opening the panel is explicit. Never expose an image preview in the default toolbar.
    private fun freshImageTime(): Long? {
        if (clipboardTracker.currentImageUri()?.authority == "$packageName.clipboard.pictures") return null
        return clipboardTracker.currentImageTimestamp()?.takeIf {
            it != dismissedImageTime && ClipboardPolicy.fresh(it, System.currentTimeMillis(), sensitive = false)
        }
    }

    private fun refreshQuickPasteChip() {
        if (rootView == null || !::btnQuickPasteChip.isInitialized || isToolDragging) return
        val canShow = allowClipboard && !isVoiceActive && composingBuffer.isEmpty() && !autofill.visible
        val candidate = if (canShow) clipboardTracker.getQuickPasteCandidate() else null
        val imageTime = if (canShow && clipboardPanel.visibility != View.VISIBLE) freshImageTime() else null
        val timestamp = candidate?.item?.timestamp ?: imageTime
        mainHandler.removeCallbacks(expireChip)
        btnQuickPasteChip.contentDescription =
            if (candidate?.isSensitive == true) getString(R.string.paste_masked_clip) else null
        if (timestamp != null) {
            btnQuickPasteChip.tag = candidate ?: imageTime
            val expires = timestamp + ClipboardPolicy.ttl(candidate?.isSensitive == true)
            mainHandler.postDelayed(expireChip, (expires - System.currentTimeMillis()).coerceAtLeast(1L))
            btnQuickPasteChip.text = when {
                candidate == null -> getString(R.string.clip_image_open)
                candidate.isSensitive -> getString(R.string.masked_clip)
                else -> {
                    val snippet = candidate.item.text.replace('\n', ' ').trim()
                    "📋 $snippet"
                }
            }
            if (::currentSkin.isInitialized) {
                currentSkin.applyChip(btnQuickPasteChip, active = false)
            }
            btnQuickPasteChip.visibility = View.VISIBLE
        } else {
            btnQuickPasteChip.tag = null
            btnQuickPasteChip.text = ""
            btnQuickPasteChip.visibility = View.GONE
        }
        updateWindowProtection()
        rebuildToolbar()
    }

    // --- Tray & UI Helpers ---

    private fun showKeyboardTray() {
        if (rootView == null || !::keyboardRowsContainer.isInitialized) return
        leaveHandwriting()
        keyboardRowsContainer.visibility = View.VISIBLE
        utility.close()
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        if (emojiPanel.isVisible) emojiPicker?.close()
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_primary))
        refreshTopBarState()
        refreshNumpadCalculator()
    }

    private fun showToolsTray(page: ToolGrid.Page = ToolGrid.Page.FOLDER) {
        if (!toolAccess.available) return
        dismissPredictions()
        if (rootView == null || !::toolsPanel.isInitialized) return
        leaveHandwriting()
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        utility.close()
        if (!isToolDragging) rebuildToolsFolder(page)
        keyboardRowsContainer.visibility = View.GONE
        toolsPanel.visibility = View.VISIBLE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        if (emojiPanel.isVisible) emojiPicker?.close()
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.accent_blue))
    }

    private fun showHandwritingTray() {
        if (!allowTools || isDeviceLocked()) return
        dismissPredictions()
        if (rootView == null || !::handwritingPanel.isInitialized) return
        if (composingBuffer.isNotEmpty()) commitRawComposing()
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        isHandwritingActive = true
        keyboardRowsContainer.visibility = View.GONE
        utility.close()
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.VISIBLE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        if (emojiPanel.isVisible) emojiPicker?.close()
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_primary))
        updateLookupBoxUi()
        prepareHandwritingModel()
        refreshTopBarState()
    }

    private fun showEmojiTray() {
        if (!toolAccess.available || isDeviceLocked()) return
        if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
        dismissPredictions()
        if (rootView == null || !::emojiPanel.isInitialized) return
        if (composingBuffer.isNotEmpty()) commitRawComposing()
        leaveHandwriting()
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        keyboardRowsContainer.visibility = View.GONE
        utility.close()
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.GONE
        val picker = emojiPicker ?: createEmojiPicker().also { emojiPicker = it }
        picker.open(allowTools, panelSearchMode())
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_primary))
        if (!isToolDragging) rebuildToolbar()
    }

    private fun panelSearchMode() = currentMode.takeIf { it.isChinese } ?: prefs.defaultChineseMode

    private suspend fun panelSearchCandidates(code: String, mode: InputMode): List<String> {
        if (!dbReady) return emptyList()
        return withContext(Dispatchers.IO) {
            val options = QueryOptions(inlineEnglishEnabled = false, enToZhEnabled = false, limit = 40)
            engine.query(code, mode, options).map { it.text }.distinct()
        }
    }

    private fun createEmojiPicker() = EmojiPicker(
        emojiPanel, currentSkin, prefs, serviceScope, emojiCatalog,
        lookup = ::panelSearchCandidates,
        feedback = ::onKeyPressFeedback,
        backToKeys = ::showKeyboardTray,
        deleteInEditor = { if (toolAccess.available && !isDeviceLocked()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) },
        commit = { emoji ->
            val ok = toolAccess.available && !isDeviceLocked() &&
                currentInputConnection?.commitText(emoji, 1) == true
            if (ok && allowTools) prefs.recordEmoji(emoji)
            ok
        },
    )

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && (emojiPanelOpen() || functionMenuOpen() || utilityOpen())) {
            if (event.repeatCount == 0) event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.isTracking && !event.isCanceled) {
            if (utilityOpen()) {
                utility.back()
                return true
            }
            if (emojiPanelOpen() && emojiPicker?.back() == true) return true
            if (functionMenuOpen()) {
                showKeyboardTray()
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun utilityOpen() = ::utility.isInitialized && utility.active != null

    private fun functionMenuOpen() = ::toolsPanel.isInitialized && toolsPanel.isVisible &&
        toolGrid.page != ToolGrid.Page.FOLDER

    private fun emojiPanelOpen() = ::emojiPanel.isInitialized && emojiPanel.isVisible

    private fun closeCandidateGrid() {
        if (isHandwritingActive && allowTools && !isDeviceLocked()) {
            candidateGridOverlay.visibility = View.GONE
            handwritingPanel.visibility = View.VISIBLE
            refreshTopBarState()
        } else {
            showKeyboardTray()
        }
    }

    private fun showCandidateGridTray() {
        if (rootView == null || !::keyboardRowsContainer.isInitialized) return
        numpadCalcBar.visibility = View.GONE
        gridCandidateAdapter.submitList(currentCandidates)
        keyboardRowsContainer.visibility = View.GONE
        utility.close()
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.VISIBLE
        clipboardPanel.visibility = View.GONE
        if (emojiPanel.isVisible) emojiPicker?.close()
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_primary))
        if (!isToolDragging) rebuildToolbar()
    }

    private fun showClipboardTray() {
        if (!canUseClipboardNow()) return
        dismissPredictions()
        if (rootView == null || !::clipboardPanel.isInitialized) return
        leaveHandwriting()
        quickPunctBar.visibility = View.GONE
        numpadCalcBar.visibility = View.GONE
        refreshClipboardUi()
        keyboardRowsContainer.visibility = View.GONE
        utility.close()
        toolsPanel.visibility = View.GONE
        handwritingPanel.visibility = View.GONE
        candidateGridOverlay.visibility = View.GONE
        clipboardPanel.visibility = View.VISIBLE
        freshImageTime()?.let { dismissedImageTime = it }
        pictures.open()
        if (emojiPanel.isVisible) emojiPicker?.close()
        btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_primary))
        refreshQuickPasteChip()
    }

    private fun evaluateTrailingCalc(): CalcMatch? {
        if (privateField || hasSelection || composingBuffer.isNotEmpty()) return null
        val before = currentInputConnection
            ?.getTextBeforeCursor(SimpleCalculator.MAX_EXPRESSION_LENGTH + 1, 0)
            ?.toString() ?: return null
        return SimpleCalculator.extractTrailingExpression(before)
    }

    private fun checkedCalcMatch(): CalcMatch? {
        val shown = currentCalcMatch ?: return null
        if (evaluateTrailingCalc() == shown) return shown
        refreshNumpadCalculator()
        return null
    }

    private fun applyCalcReplace(match: CalcMatch) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        try {
            if (ic.deleteSurroundingText(match.sourceLength, 0)) {
                ic.commitText(match.replacement, 1)
            }
        } finally {
            ic.endBatchEdit()
        }
        refreshNumpadCalculator()
    }

    private fun refreshNumpadCalculator() {
        if (rootView == null || !::numpadCalcBar.isInitialized) return
        if (keyboardRowsContainer.visibility != View.VISIBLE || currentPage != KeyboardPage.NUMPAD || privateField) {
            numpadCalcBar.visibility = View.GONE
            currentCalcMatch = null
            tvCalcPreview.text = ""
            btnCalcReplace.text = ""
            return
        }
        numpadCalcBar.visibility = View.VISIBLE
        val match = evaluateTrailingCalc()
        currentCalcMatch = match
        if (match != null) {
            tvCalcPreview.text = "${match.expression} = ${match.result}"
            tvCalcPreview.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_primary))
            btnCalcReplace.text = "= ${match.result}"
            calcIdleChips.visibility = View.GONE
            calcResultChips.visibility = View.VISIBLE
        } else {
            tvCalcPreview.text = "計算機：輸入算式（如 12+34*2）"
            tvCalcPreview.setTextColor(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
            calcIdleChips.visibility = View.VISIBLE
            calcResultChips.visibility = View.GONE
        }
    }

    private fun visibleTools(list: List<ToolbarTool>) = list.filter(toolAccess::allows)

    private fun isToolActive(tool: ToolbarTool): Boolean = when (tool) {
        ToolbarTool.TRAD_SIMP -> prefs.simplifiedOutputEnabled
        ToolbarTool.HANDWRITING -> handwritingPanel.visibility == View.VISIBLE
        ToolbarTool.NUMPAD -> keyboardRowsContainer.visibility == View.VISIBLE && currentPage == KeyboardPage.NUMPAD
        ToolbarTool.EMOJI -> emojiPanel.visibility == View.VISIBLE
        ToolbarTool.CLIPBOARD -> clipboardPanel.visibility == View.VISIBLE
        ToolbarTool.CURRENCY, ToolbarTool.PHRASES, ToolbarTool.SYMBOLS, ToolbarTool.DATE_TIME ->
            utility.active == tool
        ToolbarTool.SETTINGS -> false
    }

    private fun toolIconRes(tool: ToolbarTool) = tool.icon(allowClipboard)

    private fun toolDescription(tool: ToolbarTool): String = when (tool) {
        ToolbarTool.TRAD_SIMP -> if (prefs.simplifiedOutputEnabled) "目前：簡體" else "目前：繁體"
        ToolbarTool.CLIPBOARD -> if (allowClipboard) "剪貼簿歷史" else "直接貼上"
        else -> tool.description
    }

    private fun executeToolbarTool(tool: ToolbarTool) {
        if (!toolAccess.allows(tool) || isDeviceLocked()) return
        when (tool) {
            ToolbarTool.TRAD_SIMP -> {
                dismissPredictions()
                prefs.simplifiedOutputEnabled = !prefs.simplifiedOutputEnabled
                rebuildToolbar()
                rebuildToolsFolder()
                rebuildKeyboard()
                if (composingBuffer.isNotEmpty()) refreshCandidates()
            }
            ToolbarTool.HANDWRITING -> {
                if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
                if (handwritingPanel.visibility == View.VISIBLE) showKeyboardTray() else showHandwritingTray()
            }
            ToolbarTool.NUMPAD -> {
                if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
                if (composingBuffer.isNotEmpty()) commitRawComposing()
                currentPage = if (keyboardRowsContainer.visibility == View.VISIBLE && currentPage == KeyboardPage.NUMPAD) {
                    KeyboardPage.ALPHA
                } else {
                    KeyboardPage.NUMPAD
                }
                showKeyboardTray()
                rebuildKeyboard()
            }
            ToolbarTool.EMOJI -> {
                if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
                if (emojiPanel.visibility == View.VISIBLE) showKeyboardTray() else showEmojiTray()
            }
            ToolbarTool.CLIPBOARD -> {
                if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
                if (!allowClipboard) {
                    currentInputConnection?.performContextMenuAction(android.R.id.paste)
                } else {
                    clipboardTracker.captureCurrentClip()
                    if (clipboardPanel.visibility == View.VISIBLE) showKeyboardTray() else showClipboardTray()
                }
            }
            ToolbarTool.CURRENCY, ToolbarTool.PHRASES, ToolbarTool.SYMBOLS, ToolbarTool.DATE_TIME -> {
                if (isVoiceActive) stopVoiceTyping(keepStatusBriefly = false)
                if (utility.active == tool) {
                    showKeyboardTray()
                    return
                }
                dismissPredictions()
                // Leave any unfinished composing span in place without accepting a suggestion.
                if (composingBuffer.isNotEmpty()) {
                    currentInputConnection?.finishComposingText()
                    clearComposing()
                } else showKeyboardTray()
                quickPunctBar.visibility = View.GONE
                numpadCalcBar.visibility = View.GONE
                keyboardRowsContainer.visibility = View.GONE
                utility.open(tool)
                if (!utilityOpen()) showKeyboardTray() else refreshTopBarState()
            }
            ToolbarTool.SETTINGS -> {
                showKeyboardTray()
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun rebuildToolbar() {
        if (rootView == null || !::toolbarMiddleContainer.isInitialized || isToolDragging) return
        val quickPasteVisible = btnQuickPasteChip.visibility == View.VISIBLE &&
            !isVoiceActive && composingBuffer.isEmpty() && !autofill.visible &&
            allowClipboard && prefs.clipboardEnabled
        (btnQuickPasteChip.parent as? ViewGroup)?.removeView(btnQuickPasteChip)
        toolbarMiddleContainer.removeAllViews()
        pinnedToolViews.clear()
        if (editor.deviceLocked) return

        val dp6 = keyboardBuilder.dp(6f)
        val dp7 = keyboardBuilder.dp(7f)
        val dp9 = keyboardBuilder.dp(9f)

        if (passwordField) {
            val pasteBtn = ImageButton(keyboardContext).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setBackgroundResource(android.R.color.transparent)
                setImageResource(R.drawable.ic_paste)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp6, dp9, dp6, dp9)
                setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
                contentDescription = "貼上"
                setOnClickListener {
                    if (!editorActive || editor.deviceLocked || isDeviceLocked()) return@setOnClickListener
                    onKeyPressFeedback()
                    currentInputConnection?.performContextMenuAction(android.R.id.paste)
                }
            }
            toolbarMiddleContainer.addView(pasteBtn)
            toolbarMiddleContainer.addView(View(keyboardContext).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 4f)
            })
            return
        }

        if (quickPasteVisible) {
            btnQuickPasteChip.layoutParams = LinearLayout.LayoutParams(
                0,
                keyboardBuilder.dp(32f),
                4.3f,
            ).apply {
                marginStart = keyboardBuilder.dp(4f)
                marginEnd = keyboardBuilder.dp(2f)
            }
            toolbarMiddleContainer.addView(btnQuickPasteChip)
            val dismissBtn = ImageButton(keyboardContext).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.7f)
                val outVal = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outVal, true)
                setBackgroundResource(outVal.resourceId)
                setImageResource(R.drawable.ic_close)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val dp10 = keyboardBuilder.dp(10f)
                setPadding(dp6, dp10, dp6, dp10)
                setColorFilter(ContextCompat.getColor(keyboardContext, R.color.text_secondary))
                contentDescription = "關閉快速貼上"
                setOnClickListener {
                    onKeyPressFeedback()
                    val imageTime = btnQuickPasteChip.tag as? Long
                    if (imageTime != null) dismissedImageTime = imageTime
                    else clipboardTracker.getQuickPasteCandidate()?.let {
                        clipboardTracker.markQuickPasteUsed(it.item.id)
                    }
                    refreshQuickPasteChip()
                }
            }
            toolbarMiddleContainer.addView(dismissBtn)
            return
        }

        if (!prefs.simpleLayoutEnabled) {
            val pinned = visibleTools(prefs.toolbarLayout.pinned)
            for (tool in pinned) {
                val active = isToolActive(tool)
                val slot = FrameLayout(keyboardContext).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    val outVal = TypedValue()
                    context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outVal, true)
                    setBackgroundResource(outVal.resourceId)
                    contentDescription = tool.label
                }
                if (tool == ToolbarTool.TRAD_SIMP) {
                    val badge = TextView(keyboardContext).apply {
                        text = if (active) "簡" else "繁"
                        gravity = Gravity.CENTER
                        setTypeface(null, Typeface.BOLD)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        setBackgroundResource(if (active) R.drawable.bg_toolbar_chip_active else R.drawable.bg_toolbar_chip)
                        setTextColor(
                            ContextCompat.getColor(
                                keyboardContext,
                                if (active) R.color.chip_active_text else R.color.chip_text,
                            )
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ).apply {
                            setMargins(dp6, dp7, dp6, dp7)
                        }
                    }
                    slot.addView(badge)
                } else {
                    val iv = ImageView(keyboardContext).apply {
                        setImageResource(toolIconRes(tool))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp6, dp9, dp6, dp9)
                        setColorFilter(
                            ContextCompat.getColor(
                                keyboardContext,
                                if (active) R.color.accent_blue else R.color.text_secondary,
                            )
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                    slot.addView(iv)
                }
                attachToolDragTouchListener(slot, tool, fromToolbar = true)
                toolbarMiddleContainer.addView(slot)
                pinnedToolViews.add(tool to slot)
            }
        }

        val rem = (ToolbarTool.MAX_PINNED - pinnedToolViews.size).coerceAtLeast(0)
        if (quickPasteVisible) {
            val chipWeight = if (rem >= 2) rem.toFloat() else 2.2f
            btnQuickPasteChip.layoutParams = LinearLayout.LayoutParams(
                0,
                keyboardBuilder.dp(30f),
                chipWeight,
            ).apply {
                marginStart = keyboardBuilder.dp(4f)
                marginEnd = keyboardBuilder.dp(4f)
            }
            toolbarMiddleContainer.addView(btnQuickPasteChip)
        } else if (rem > 0) {
            toolbarMiddleContainer.addView(View(keyboardContext).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, rem.toFloat())
            })
        }
    }

    private fun openToolbarGuide() {
        if (isToolDragging || toolGrid.page != ToolGrid.Page.FOLDER ||
            !toolAccess.allows(ToolbarTool.SETTINGS) || isDeviceLocked()) return
        onKeyPressFeedback()
        showKeyboardTray()
        startActivity(Intent(this, GuideActivity::class.java)
            .putExtra(GuideActivity.TOOLBAR_ONLY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun rebuildToolsFolder(page: ToolGrid.Page = ToolGrid.Page.FOLDER) {
        if (rootView == null || !::toolGrid.isInitialized || isToolDragging) return
        folderToolViews.clear()
        val choices = when (page) {
            ToolGrid.Page.FOLDER -> visibleTools(prefs.toolbarLayout.folderItems(prefs.simpleLayoutEnabled))
                .map { FunctionKey.fromId(it.id) }
            ToolGrid.Page.ASSIGN -> toolAccess.shortcuts()
            ToolGrid.Page.ALL -> toolAccess.shortcuts().sortedBy { it == FunctionKey.ALL }
        }
        toolGrid.render(page, choices.map(::faceFor), prefs.functionKey, ::isToolActive, ::toolDescription) { tile, face ->
            val tool = face.key.tool
            if (page == ToolGrid.Page.FOLDER && tool != null) {
                attachToolDragTouchListener(tile, tool, fromToolbar = false)
                folderToolViews.add(tool to tile)
            } else {
                fun valid() = tile.isShown && !isToolDragging && toolGrid.page == page &&
                    toolAccess.allows(face.key) && !isDeviceLocked() && faceFor(face.key) == face

                fun assign() {
                    if (!valid()) return
                    onKeyPressFeedback()
                    prefs.functionKey = face.key
                    keyboardBuilder.refreshFunctionKey()
                    showKeyboardTray()
                    keyboardRowsContainer.announceForAccessibility("功能鍵已設為" + face.label)
                }
                tile.setOnClickListener {
                    if (!valid()) return@setOnClickListener
                    if (page == ToolGrid.Page.ASSIGN) assign() else {
                        onKeyPressFeedback()
                        runFunction(face)
                    }
                }
                if (page == ToolGrid.Page.ALL && face.key != FunctionKey.ALL) {
                    tile.setOnLongClickListener { assign(); true }
                }
            }
        }
    }

    private fun attachToolDragTouchListener(view: View, tool: ToolbarTool, fromToolbar: Boolean) {
        view.contentDescription = "${tool.label}，${toolDescription(tool)}"
        view.isFocusable = true
        view.setOnClickListener {
            onKeyPressFeedback()
            executeToolbarTool(tool)
        }
        view.setOnTouchListener { v, event ->
            val root = rootView ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    val downRawX = event.rawX
                    val downRawY = event.rawY
                    v.tag = floatArrayOf(downRawX, downRawY)
                    dragPendingRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (!passwordField && !prefs.simpleLayoutEnabled) {
                        val runnable = Runnable {
                            if (v.isShown && v.isPressed && !passwordField) {
                                beginToolDrag(v, tool, fromToolbar, downRawX, downRawY)
                            }
                        }
                        dragPendingRunnable = runnable
                        mainHandler.postDelayed(runnable, 320L)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val start = v.tag as? FloatArray ?: return@setOnTouchListener false
                    val dist = hypot((event.rawX - start[0]).toDouble(), (event.rawY - start[1]).toDouble())
                    if (!isToolDragging) {
                        if (dist > keyboardBuilder.dp(18f)) {
                            dragPendingRunnable?.let { mainHandler.removeCallbacks(it) }
                            dragPendingRunnable = null
                            v.isPressed = false
                        }
                    } else if (draggingTool == tool) {
                        updateToolDragPosition(root, event.rawX, event.rawY)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    dragPendingRunnable?.let { mainHandler.removeCallbacks(it) }
                    dragPendingRunnable = null
                    v.isPressed = false
                    v.alpha = 1f
                    val start = v.tag as? FloatArray
                    if (!isToolDragging) {
                        val dist = if (start != null) {
                            hypot((event.rawX - start[0]).toDouble(), (event.rawY - start[1]).toDouble())
                        } else {
                            0.0
                        }
                        if (dist <= keyboardBuilder.dp(24f)) {
                            v.performClick()
                        }
                    } else if (draggingTool == tool) {
                        updateToolDragPosition(root, event.rawX, event.rawY)
                        finishToolDrag(applyDrop = true)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragPendingRunnable?.let { mainHandler.removeCallbacks(it) }
                    dragPendingRunnable = null
                    v.isPressed = false
                    v.alpha = 1f
                    if (isToolDragging && draggingTool == tool) {
                        finishToolDrag(applyDrop = false)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun cancelToolDrag() {
        dragPendingRunnable?.let { mainHandler.removeCallbacks(it) }
        dragPendingRunnable = null
        if (isToolDragging) finishToolDrag(applyDrop = false)
    }

    private fun beginToolDrag(
        sourceView: View,
        tool: ToolbarTool,
        fromToolbar: Boolean,
        rawX: Float,
        rawY: Float,
    ) {
        val root = rootView ?: return
        dragPendingRunnable = null
        isToolDragging = true
        draggingTool = tool
        dragFromToolbar = fromToolbar
        sourceView.isPressed = false
        sourceView.alpha = 0.35f
        sourceView.parent?.requestDisallowInterceptTouchEvent(true)
        root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

        if (tool == ToolbarTool.TRAD_SIMP) {
            ivDragGhostIcon.visibility = View.GONE
            tvDragGhostBadge.visibility = View.VISIBLE
            tvDragGhostBadge.text = if (prefs.simplifiedOutputEnabled) "簡" else "繁"
        } else {
            tvDragGhostBadge.visibility = View.GONE
            ivDragGhostIcon.visibility = View.VISIBLE
            ivDragGhostIcon.setImageResource(toolIconRes(tool))
        }
        tvDragGhostLabel.text = tool.label
        dragGhostView.visibility = View.VISIBLE

        if (fromToolbar && (!toolsPanel.isVisible || functionMenuOpen())) {
            utility.close()
            dismissPredictions()
            leaveHandwriting()
            quickPunctBar.visibility = View.GONE
            numpadCalcBar.visibility = View.GONE
            rebuildToolsFolderForDrag()
            keyboardRowsContainer.visibility = View.GONE
            toolsPanel.visibility = View.VISIBLE
            handwritingPanel.visibility = View.GONE
            candidateGridOverlay.visibility = View.GONE
            clipboardPanel.visibility = View.GONE
            if (emojiPanel.isVisible) emojiPicker?.close()
            btnToolsMenu.setColorFilter(ContextCompat.getColor(keyboardContext, R.color.accent_blue))
        }

        updateToolDragPosition(root, rawX, rawY)
    }

    private fun rebuildToolsFolderForDrag() {
        val savedDragging = isToolDragging
        isToolDragging = false
        rebuildToolsFolder()
        isToolDragging = savedDragging
    }

    private fun updateToolDragPosition(root: View, rawX: Float, rawY: Float) {
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val localX = rawX - rootLoc[0]
        val localY = rawY - rootLoc[1]

        val ghostW = if (dragGhostView.width > 0) dragGhostView.width else keyboardBuilder.dp(100f)
        val ghostH = if (dragGhostView.height > 0) dragGhostView.height else keyboardBuilder.dp(36f)
        dragGhostView.x = (localX - ghostW / 2f).coerceIn(0f, (root.width - ghostW).coerceAtLeast(0).toFloat())
        dragGhostView.y = (localY - ghostH * 1.25f).coerceIn(0f, (root.height - ghostH).coerceAtLeast(0).toFloat())

        val inToolbarZone = localY <= topStripContainer.bottom + keyboardBuilder.dp(12f)
        dragDropTargetInToolbar = inToolbarZone

        val indicatorW = if (dragDropIndicator.width > 0) dragDropIndicator.width else keyboardBuilder.dp(3f)
        val indicatorH = if (dragDropIndicator.height > 0) dragDropIndicator.height else keyboardBuilder.dp(28f)

        if (inToolbarZone) {
            idleStrip.setBackgroundResource(R.drawable.bg_clip_card_pinned)
            tvToolsHint.text = "放開以移至工具列"
            var insertIdx = pinnedToolViews.size
            for ((i, pair) in pinnedToolViews.withIndex()) {
                val loc = IntArray(2)
                pair.second.getLocationOnScreen(loc)
                val midX = (loc[0] - rootLoc[0]) + pair.second.width / 2f
                if (localX < midX) {
                    insertIdx = i
                    break
                }
            }
            dragDropTargetIndex = insertIdx
            val stripLoc = IntArray(2)
            idleStrip.getLocationOnScreen(stripLoc)
            val centerY = (stripLoc[1] - rootLoc[1]) + (idleStrip.height - indicatorH) / 2f
            val indicatorX = when {
                pinnedToolViews.isEmpty() -> {
                    val midLoc = IntArray(2)
                    toolbarMiddleContainer.getLocationOnScreen(midLoc)
                    (midLoc[0] - rootLoc[0]) + keyboardBuilder.dp(8f).toFloat()
                }
                insertIdx < pinnedToolViews.size -> {
                    val loc = IntArray(2)
                    pinnedToolViews[insertIdx].second.getLocationOnScreen(loc)
                    (loc[0] - rootLoc[0]) - indicatorW / 2f
                }
                else -> {
                    val loc = IntArray(2)
                    val lastV = pinnedToolViews.last().second
                    lastV.getLocationOnScreen(loc)
                    (loc[0] - rootLoc[0]) + lastV.width - indicatorW / 2f
                }
            }
            dragDropIndicator.x = indicatorX.coerceIn(0f, (root.width - indicatorW).coerceAtLeast(0).toFloat())
            dragDropIndicator.y = centerY.coerceAtLeast(0f)
            dragDropIndicator.visibility = View.VISIBLE
        } else {
            idleStrip.background = null
            tvToolsHint.text = "放開以移回工具箱或排序"
            val gridLoc = IntArray(2)
            toolsFolderGrid.getLocationOnScreen(gridLoc)
            val gridLeft = gridLoc[0] - rootLoc[0]
            val gridTop = gridLoc[1] - rootLoc[1]
            val gridW = toolsFolderGrid.width.coerceAtLeast(1)
            val gridH = (toolsFolderGrid.height - toolsFolderGrid.paddingBottom).coerceAtLeast(1)
            val shape = ToolGridShape(folderToolViews.size)
            val drop = shape.drop((localX - gridLeft) / gridW, (localY - gridTop) / gridH)
            dragDropTargetIndex = drop.slot
            val targetX = gridLeft + drop.edge * (gridW.toFloat() / shape.columns) - indicatorW / 2f
            val targetY = gridTop + (drop.row + 0.5f) * gridH / shape.rows - indicatorH / 2f
            dragDropIndicator.x = targetX.coerceIn(0f, (root.width - indicatorW).coerceAtLeast(0).toFloat())
            dragDropIndicator.y = targetY.coerceAtLeast(0f)
            dragDropIndicator.visibility = View.VISIBLE
        }
    }

    private fun finishToolDrag(applyDrop: Boolean) {
        val tool = draggingTool
        val fromToolbar = dragFromToolbar
        val toToolbar = dragDropTargetInToolbar
        val targetVisIdx = dragDropTargetIndex

        isToolDragging = false
        draggingTool = null
        dragGhostView.visibility = View.GONE
        dragDropIndicator.visibility = View.GONE
        idleStrip.background = null
        tvToolsHint.setText(R.string.guide_toolbar_hint)

        if (applyDrop && tool != null) {
            val current = prefs.toolbarLayout
            val updated = if (toToolbar) {
                val targetList = pinnedToolViews.map { it.first }
                val mappedIdx = mapVisualDropIndex(current.pinned, targetList, tool, targetVisIdx, sameList = fromToolbar)
                if (fromToolbar) {
                    ToolbarLayoutHelper.reorderToolbar(current, tool, mappedIdx)
                } else {
                    ToolbarLayoutHelper.pinToToolbar(current, tool, mappedIdx)
                }
            } else {
                val targetList = folderToolViews.map { it.first }
                val mappedIdx = mapVisualDropIndex(current.folder, targetList, tool, targetVisIdx, sameList = !fromToolbar)
                if (!fromToolbar) {
                    ToolbarLayoutHelper.reorderFolder(current, tool, mappedIdx)
                } else {
                    ToolbarLayoutHelper.moveToFolder(current, tool, mappedIdx)
                }
            }
            prefs.toolbarLayout = updated
            onKeyPressFeedback()
        }

        rebuildToolsFolder()
        refreshTopBarState()
    }

    private fun mapVisualDropIndex(
        fullList: List<ToolbarTool>,
        visibleList: List<ToolbarTool>,
        movingTool: ToolbarTool,
        visIdx: Int,
        sameList: Boolean,
    ): Int {
        val filteredVisible = if (sameList) {
            val origVisIdx = visibleList.indexOf(movingTool)
            val adj = if (origVisIdx in 0 until visIdx) visIdx - 1 else visIdx
            visibleList.filterNot { it == movingTool } to adj.coerceIn(0, (visibleList.size - 1).coerceAtLeast(0))
        } else {
            visibleList to visIdx.coerceIn(0, visibleList.size)
        }
        val (cleanVis, idx) = filteredVisible
        val cleanFull = fullList.filterNot { it == movingTool }
        return if (idx >= cleanVis.size) {
            cleanFull.size
        } else {
            val anchor = cleanVis[idx]
            val pos = cleanFull.indexOf(anchor)
            if (pos >= 0) pos else cleanFull.size
        }
    }

    private fun refreshTopBarState() {
        if (rootView == null || !::idleStrip.isInitialized) return
        val mediaVisibility = if (allowTools) View.VISIBLE else View.GONE
        rootView?.findViewById<View>(R.id.btnMicIdle)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.btnMicComposing)?.visibility = mediaVisibility
        rootView?.findViewById<View>(R.id.btnMicAutofill)?.visibility = mediaVisibility
        btnToolsMenu.visibility = if (passwordField || editor.deviceLocked) View.GONE else View.VISIBLE
        // The idle branch refreshes the paste chip and builds the toolbar once.
        when {
            isVoiceActive -> {
                idleStrip.visibility = View.GONE
                composingStrip.visibility = View.GONE
                voiceStrip.visibility = View.VISIBLE
                autofillStrip.visibility = View.GONE
            }
            showingPredictions || personal.candidates.isNotEmpty() || composingBuffer.isNotEmpty() ||
                (isHandwritingActive && currentCandidates.isNotEmpty()) -> {
                // English already has a tappable original spelling in the candidate list.
                val hideCode = !showingPredictions && !isHandwritingActive &&
                    (currentMode == InputMode.ENGLISH || composingBuffer.isEmpty())
                tvComposing.visibility = if (hideCode) View.GONE else View.VISIBLE
                if (composingStrip.visibility != View.VISIBLE) {
                    idleStrip.visibility = View.GONE
                    composingStrip.visibility = View.VISIBLE
                    voiceStrip.visibility = View.GONE
                    autofillStrip.visibility = View.GONE
                }
            }
            autofill.visible -> {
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
                return
            }
        }
        updateWindowProtection()
    }

    private fun updateAutoCapitalization() {
        if (!editor.prose || currentMode.isChinese) {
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
        if (AutoCapHelper.shouldAutoCapitalize(before, autoCapEnabled = true, isEmailOrUri = editor.address)) {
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
            emailField = editor.email,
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
