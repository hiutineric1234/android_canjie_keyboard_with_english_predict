package com.cangjievoice.ime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.InputMode

enum class KeyboardPage {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMPAD,
}

enum class ShiftState {
    OFF,
    ON,
    LOCKED,
}

/**
 * Builds Gboard-style 4-row keyboard layouts:
 * - Elevated white/dark rounded keycaps with subtle bottom shadow lip
 * - Dual-label Cangjie/Quick keys (radical + tiny QWERTY letter + 1-0 top-row hints)
 * - Long-press Q-P for digits, Z for '*' wildcard, '.'/'。' for quick punctuation strip
 * - Hold-to-repeat Backspace
 * - Quick swipes switch languages, a stationary hold arms horizontal cursor control
 * - Signature pill-shaped blue Enter key
 */
class KeyboardViewBuilder(
    private val context: Context,
    private val callbacks: Callbacks,
    private val skin: KeyboardSkin,
) {
    interface Callbacks {
        fun onLetterKey(letter: Char)
        fun onSymbolKey(text: String)
        fun onBackspace()
        fun onBackspaceReleased()
        fun onEnter()
        fun onSpaceTap()
        fun onSpacePicker()
        fun cursorStepDp(): Float
        fun onCursorMove(steps: Int)
        fun onCursorEnd(cancelled: Boolean)
        fun onSpaceSwipeMode(direction: Int)
        fun onShiftTap()
        fun onShiftLongPress()
        fun onPageChange(page: KeyboardPage)
        fun functionKeyFace(): FunctionKeyFace
        fun onFunctionKey(face: FunctionKeyFace, customize: Boolean)
        fun onShowQuickPunctuation(items: List<String>)
        fun onKeyPressFeedback()
        fun isKeyPreviewEnabled(): Boolean
    }

    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val previewPopup = KeyPreviewPopup(context)
    private var backspaceRepeatRunnable: Runnable? = null
    private var cancelSpaceTouch: (() -> Unit)? = null

    // Cached references for <0.2ms in-place Shift updates (zero view rebuilds while typing)
    private val alphaLetterViews = ArrayList<Pair<Char, TextView>>(26)
    private var shortcutFrame: FrameLayout? = null
    private var shiftFrame: FrameLayout? = null
    private var shiftIcon: ImageView? = null
    private var shiftShowsRadicals: Boolean = false

    fun attachPreviewOverlay(root: ViewGroup, bubble: TextView) {
        previewPopup.attach(root, bubble)
    }

    fun updateShiftUi(shiftState: ShiftState) {
        if (shiftShowsRadicals) return
        val upper = shiftState != ShiftState.OFF
        for ((ch, tv) in alphaLetterViews) {
            val target = if (upper) ch.uppercaseChar().toString() else ch.toString()
            if (tv.text != target) {
                tv.text = target
            }
        }
        shiftFrame?.let { frame ->
            skin.applyKey(frame, when (shiftState) {
                ShiftState.LOCKED -> R.drawable.bg_key_enter
                ShiftState.ON -> R.drawable.bg_key_action_active
                ShiftState.OFF -> R.drawable.bg_key_action
            })
        }
        shiftIcon?.let { icon ->
            icon.setImageResource(
                if (shiftState == ShiftState.LOCKED) R.drawable.ic_shift_locked else R.drawable.ic_shift
            )
            icon.setColorFilter(
                ContextCompat.getColor(
                    context,
                    when (shiftState) {
                        ShiftState.LOCKED -> R.color.accent_blue_text
                        ShiftState.ON -> R.color.chip_active_text
                        ShiftState.OFF -> R.color.text_primary
                    }
                )
            )
        }
    }

    fun dp(value: Float): Int = (value * density).toInt()

    fun dismissPopups() {
        cancelSpaceTouch?.invoke()
        handler.removeCallbacksAndMessages(null)
        previewPopup.dismiss()
        stopBackspaceRepeat()
    }

    fun populateRows(
        container: LinearLayout,
        mode: InputMode,
        page: KeyboardPage,
        shiftState: ShiftState,
        enterLabel: String,
        useEnterIcon: Boolean,
        showSwipeArrows: Boolean = true,
        showNumberRow: Boolean = true,
        spaceLabel: String = mode.spaceLabel,
        rowHeightDp: Float = 54f,
        numberRowHeightDp: Float = 41f,
        simpleLayout: Boolean = false,
        emailField: Boolean = false,
    ) {
        dismissPopups()
        cancelSpaceTouch = null
        alphaLetterViews.clear()
        shortcutFrame = null
        shiftFrame = null
        shiftIcon = null
        shiftShowsRadicals = mode.isChinese
        container.isMotionEventSplittingEnabled = true
        container.removeAllViews()

        when (page) {
            KeyboardPage.ALPHA -> buildAlphaRows(
                container, mode, shiftState, enterLabel, useEnterIcon,
                showSwipeArrows, showNumberRow, spaceLabel, rowHeightDp, numberRowHeightDp, simpleLayout, emailField,
            )
            KeyboardPage.SYMBOLS_1 -> buildSymbolRows(container, mode, page = 1, enterLabel, useEnterIcon, showSwipeArrows, spaceLabel, rowHeightDp)
            KeyboardPage.SYMBOLS_2 -> buildSymbolRows(container, mode, page = 2, enterLabel, useEnterIcon, showSwipeArrows, spaceLabel, rowHeightDp)
            KeyboardPage.NUMPAD -> buildNumpadRows(container, mode, enterLabel, useEnterIcon, rowHeightDp)
        }
    }

    private fun buildAlphaRows(
        container: LinearLayout,
        mode: InputMode,
        shiftState: ShiftState,
        enterLabel: String,
        useEnterIcon: Boolean,
        showSwipeArrows: Boolean,
        showNumberRow: Boolean,
        spaceLabel: String,
        rowHeightDp: Float,
        numberRowHeightDp: Float,
        simpleLayout: Boolean,
        emailField: Boolean,
    ) {
        val showRadicals = mode.isChinese
        val topRow = "qwertyuiop"
        val midRow = "asdfghjkl"
        val botRow = "zxcvbnm"
        val digits = "1234567890"
        val effectiveNumberRow = showNumberRow && !simpleLayout

        // Optional dedicated top Number Row (1-0) above letters (hidden in Simple Layout)
        if (effectiveNumberRow) {
            val numRow = createRow(heightDp = numberRowHeightDp)
            for (d in digits) {
                numRow.addView(createNumberKey(d.toString(), 1f))
            }
            container.addView(numRow)
        }

        // Row 1: Q-P
        val r1 = createRow(heightDp = rowHeightDp)
        for (i in topRow.indices) {
            val ch = topRow[i]
            val sym = if (effectiveNumberRow) {
                longPressSymbolFor(ch, isChinese = showRadicals)
            } else {
                digits[i].toString()
            }
            r1.addView(
                createAlphaKey(
                    letter = ch,
                    showRadicals = showRadicals,
                    shiftState = shiftState,
                    topHint = if (simpleLayout) null else sym,
                    longPressChar = sym,
                    weight = 1f,
                )
            )
        }
        container.addView(r1)

        // Row 2: A-L — A and L absorb the 0.45f stagger edges so there are ZERO dead zones!
        val r2 = createRow(heightDp = rowHeightDp)
        for (i in midRow.indices) {
            val ch = midRow[i]
            val sym = longPressSymbolFor(ch, isChinese = showRadicals)
            val edge = when (i) {
                0 -> StaggerEdge.LEFT
                midRow.lastIndex -> StaggerEdge.RIGHT
                else -> StaggerEdge.NONE
            }
            r2.addView(
                createAlphaKey(
                    letter = ch,
                    showRadicals = showRadicals,
                    shiftState = shiftState,
                    topHint = if (simpleLayout) null else sym,
                    longPressChar = if (simpleLayout) null else sym,
                    weight = if (edge == StaggerEdge.NONE) 1f else 1.45f,
                    staggerEdge = edge,
                )
            )
        }
        container.addView(r2)

        // Row 3: Chinese shortcut or English Shift, followed by Z–M and Backspace (Z keeps '*' wildcard in Chinese modes even in Simple Layout)
        val r3 = createRow(heightDp = rowHeightDp)
        r3.addView(if (showRadicals) createFunctionKey(1.45f) else createShiftKey(shiftState, 1.45f))
        for (ch in botRow) {
            val sym = longPressSymbolFor(ch, isChinese = showRadicals)
            val keepWildcard = showRadicals && ch == 'z'
            r3.addView(
                createAlphaKey(
                    letter = ch,
                    showRadicals = showRadicals,
                    shiftState = shiftState,
                    topHint = if (simpleLayout) null else sym,
                    longPressChar = if (simpleLayout && !keepWildcard) null else sym,
                    weight = 1f,
                )
            )
        }
        r3.addView(createBackspaceKey(weight = 1.45f))
        container.addView(r3)

        // Row 4: ?123 | , / ， | Spacebar | . / 。 | Enter pill
        val r4 = createRow(heightDp = rowHeightDp)
        r4.addView(createActionTextKey("?123", weight = 1.4f) {
            callbacks.onPageChange(KeyboardPage.SYMBOLS_1)
        })
        val punctuation = when {
            showRadicals -> "，"
            emailField -> "@"
            else -> ","
        }
        r4.addView(createPunctuationKey(punctuation, weight = 0.95f) {
            callbacks.onShowQuickPunctuation(
                if (punctuation == "@") listOf(",", "_", "-", "+", "@")
                else listOf("，", ",", "、", "；", "：", "（", "）", "「", "」")
            )
        })
        r4.addView(createSpacebar(spaceLabel, showSwipeArrows, weight = 4.6f))
        val periodText = if (showRadicals) "。" else "."
        r4.addView(createPunctuationKey(periodText, weight = 0.95f) {
            val list = if (showRadicals) {
                listOf("。", ".", "，", "？", "?", "！", "!", "、", "「", "」", "…")
            } else {
                listOf(".", "。", ",", "?", "？", "!", "！", "'", "-", ":", ";", "/")
            }
            callbacks.onShowQuickPunctuation(list)
        })
        r4.addView(createEnterKey(enterLabel, useEnterIcon, weight = 1.6f))
        container.addView(r4)
    }

    private fun buildSymbolRows(
        container: LinearLayout,
        mode: InputMode,
        page: Int,
        enterLabel: String,
        useEnterIcon: Boolean,
        showSwipeArrows: Boolean,
        spaceLabel: String,
        rowHeightDp: Float,
    ) {
        val isZh = mode.isChinese
        val rows = if (page == 1) {
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                if (isZh) listOf("@", "#", "$", "%", "&", "-", "+", "（", "）", "/")
                else listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
                if (isZh) listOf("*", "\"", "'", "：", "；", "！", "？")
                else listOf("*", "\"", "'", ":", ";", "!", "?"),
            )
        } else {
            listOf(
                listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△"),
                if (isZh) listOf("「", "」", "『", "』", "【", "】", "—", "…", "～", "、")
                else listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
                listOf("%", "©", "®", "™", "✓", "[", "]"),
            )
        }

        // Row 1
        val r1 = createRow(heightDp = rowHeightDp)
        for (sym in rows[0]) r1.addView(createSymbolKey(sym, 1f))
        container.addView(r1)

        // Row 2
        val r2 = createRow(heightDp = rowHeightDp)
        for (sym in rows[1]) r2.addView(createSymbolKey(sym, 1f))
        container.addView(r2)

        // Row 3: toggle page + symbols + backspace
        val r3 = createRow(heightDp = rowHeightDp)
        r3.addView(createActionTextKey(if (page == 1) "=\\<" else "?123", weight = 1.45f) {
            callbacks.onPageChange(if (page == 1) KeyboardPage.SYMBOLS_2 else KeyboardPage.SYMBOLS_1)
        })
        for (sym in rows[2]) r3.addView(createSymbolKey(sym, 1f))
        r3.addView(createBackspaceKey(weight = 1.45f))
        container.addView(r3)

        // Row 4
        val r4 = createRow(heightDp = rowHeightDp)
        val backLabel = if (isZh) "倉頡" else "ABC"
        r4.addView(createActionTextKey(backLabel, weight = 1.45f) {
            callbacks.onPageChange(KeyboardPage.ALPHA)
        })
        r4.addView(createSymbolKey(if (isZh) "，" else ",", 0.95f))
        r4.addView(createSpacebar(spaceLabel, showSwipeArrows, weight = 4.6f))
        r4.addView(createSymbolKey(if (isZh) "。" else ".", 0.95f))
        r4.addView(createEnterKey(enterLabel, useEnterIcon, weight = 1.6f))
        container.addView(r4)
    }

    private fun buildNumpadRows(
        container: LinearLayout,
        mode: InputMode,
        enterLabel: String,
        useEnterIcon: Boolean,
        rowHeightDp: Float,
    ) {
        val padHeight = rowHeightDp * 1.12f
        val backLabel = if (mode.isChinese) "倉頡" else "ABC"

        val r1 = createRow(heightDp = padHeight)
        r1.addView(createNumpadKey("1", 1.25f, false))
        r1.addView(createNumpadKey("2", 1.25f, false))
        r1.addView(createNumpadKey("3", 1.25f, false))
        r1.addView(createNumpadKey("-", 0.95f, true))
        r1.addView(createBackspaceKey(weight = 1.15f))
        container.addView(r1)

        val r2 = createRow(heightDp = padHeight)
        r2.addView(createNumpadKey("4", 1.25f, false))
        r2.addView(createNumpadKey("5", 1.25f, false))
        r2.addView(createNumpadKey("6", 1.25f, false))
        r2.addView(createNumpadKey("+", 0.95f, true))
        r2.addView(createActionTextKey("空白", weight = 1.15f) {
            callbacks.onSpaceTap()
        })
        container.addView(r2)

        val r3 = createRow(heightDp = padHeight)
        r3.addView(createNumpadKey("7", 1.25f, false))
        r3.addView(createNumpadKey("8", 1.25f, false))
        r3.addView(createNumpadKey("9", 1.25f, false))
        r3.addView(createNumpadKey("*", 0.95f, true))
        r3.addView(createNumpadKey("/", 1.15f, true))
        container.addView(r3)

        val r4 = createRow(heightDp = padHeight)
        r4.addView(createActionTextKey(backLabel, weight = 1.25f) {
            callbacks.onPageChange(KeyboardPage.ALPHA)
        })
        r4.addView(createNumpadKey("0", 1.25f, false))
        r4.addView(createNumpadKey(".", 1.25f, true))
        r4.addView(createNumpadKey("=", 0.95f, true))
        r4.addView(createEnterKey(enterLabel, useEnterIcon, weight = 1.15f))
        container.addView(r4)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createNumpadKey(label: String, weight: Float, isAction: Boolean): View {
        val tv = TextView(context).apply {
            typeface = skin.typeface
            text = label
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isAction) 19f else 23f)
            includeFontPadding = false
            skin.applyKey(this, if (isAction) R.drawable.bg_key_action else R.drawable.bg_key_normal)
            layoutParams = keyLayoutParams(weight)
        }

        tv.setOnClickListener { callbacks.onSymbolKey(label) }
        tv.isSoundEffectsEnabled = false
        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    if (callbacks.isKeyPreviewEnabled()) {
                        previewPopup.show(v, label)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    true
                }
                else -> false
            }
        }
        return tv
    }

    private fun createRow(heightDp: Float = 54f): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isMotionEventSplittingEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(heightDp)
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createNumberKey(digit: String, weight: Float): View {
        val tv = TextView(context).apply {
            typeface = skin.typeface
            text = digit
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            includeFontPadding = false
            skin.applyKey(this, R.drawable.bg_key_normal)
            layoutParams = keyLayoutParams(weight)
        }

        tv.setOnClickListener { callbacks.onSymbolKey(digit) }
        tv.isSoundEffectsEnabled = false
        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    if (callbacks.isKeyPreviewEnabled()) {
                        previewPopup.show(v, digit)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    true
                }
                else -> false
            }
        }
        return tv
    }

    private enum class StaggerEdge { NONE, LEFT, RIGHT }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAlphaKey(
        letter: Char,
        showRadicals: Boolean,
        shiftState: ShiftState,
        topHint: String?,
        longPressChar: String?,
        weight: Float,
        staggerEdge: StaggerEdge = StaggerEdge.NONE,
    ): View {
        // Outer wrapper captures the full edge-to-edge hitbox (including stagger margin on A and L)
        val visualKey = FrameLayout(context).apply {
            skin.applyKey(this, R.drawable.bg_key_normal)
            isDuplicateParentStateEnabled = true
        }

        val touchContainer: View = if (staggerEdge == StaggerEdge.NONE) {
            visualKey.layoutParams = keyLayoutParams(weight)
            visualKey.isClickable = true
            visualKey.isFocusable = true
            visualKey
        } else {
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = keyLayoutParams(weight)
                isClickable = true
                isFocusable = true
                if (staggerEdge == StaggerEdge.LEFT) {
                    addView(View(context), LinearLayout.LayoutParams(0, 1, 0.45f))
                    addView(visualKey, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f))
                } else {
                    addView(visualKey, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f))
                    addView(View(context), LinearLayout.LayoutParams(0, 1, 0.45f))
                }
            }
        }

        val displayMain = if (showRadicals) {
            CangjieRadicals.radicalFor(letter).toString()
        } else {
            if (shiftState == ShiftState.OFF) letter.toString() else letter.uppercaseChar().toString()
        }

        val mainTv = TextView(context).apply {
            typeface = skin.typeface
            text = displayMain
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (showRadicals) 21f else 23f)
            includeFontPadding = false
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                if (showRadicals) bottomMargin = dp(10f)
            }
        }
        visualKey.addView(mainTv)
        if (!showRadicals) {
            alphaLetterViews.add(letter to mainTv)
        }

        if (showRadicals) {
            val subLetter = TextView(context).apply {
                typeface = skin.typeface
                text = letter.uppercaseChar().toString()
                setTextColor(skin.hint)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                includeFontPadding = false
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply {
                    bottomMargin = dp(5f)
                }
            }
            visualKey.addView(subLetter)
        }

        if (!topHint.isNullOrEmpty()) {
            val hintTv = TextView(context).apply {
                typeface = skin.typeface
                text = topHint
                setTextColor(skin.hint)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                includeFontPadding = false
                gravity = Gravity.TOP or Gravity.END
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply {
                    topMargin = dp(3f)
                    marginEnd = dp(4f)
                }
            }
            visualKey.addView(hintTv)
        }

        var longPressTriggered = false
        val longPressRunnable = Runnable {
            if (longPressChar != null) {
                longPressTriggered = true
                callbacks.onKeyPressFeedback()
                if (callbacks.isKeyPreviewEnabled()) {
                    previewPopup.show(visualKey, longPressChar)
                }
                callbacks.onSymbolKey(longPressChar)
            }
        }

        touchContainer.setOnClickListener { callbacks.onLetterKey(letter) }
        if (showRadicals) touchContainer.contentDescription = displayMain + " " + letter.uppercaseChar()
        touchContainer.isSoundEffectsEnabled = false
        touchContainer.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressTriggered = false
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    if (callbacks.isKeyPreviewEnabled()) {
                        previewPopup.show(visualKey, mainTv.text.toString())
                    }
                    if (longPressChar != null) {
                        handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    v.isPressed = false
                    previewPopup.dismiss()
                    if (!longPressTriggered) {
                        v.performClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    v.isPressed = false
                    previewPopup.dismiss()
                    true
                }
                else -> false
            }
        }

        return touchContainer
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createSymbolKey(symbol: String, weight: Float): View {
        val tv = TextView(context).apply {
            typeface = skin.typeface
            text = symbol
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            includeFontPadding = false
            skin.applyKey(this, R.drawable.bg_key_normal)
            layoutParams = keyLayoutParams(weight)
        }

        tv.setOnClickListener { callbacks.onSymbolKey(symbol) }
        tv.isSoundEffectsEnabled = false
        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    if (callbacks.isKeyPreviewEnabled()) {
                        previewPopup.show(v, symbol)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    previewPopup.dismiss()
                    true
                }
                else -> false
            }
        }
        return tv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createPunctuationKey(
        symbol: String,
        weight: Float,
        onLongPress: () -> Unit,
    ): View {
        val tv = TextView(context).apply {
            typeface = skin.typeface
            text = symbol
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            includeFontPadding = false
            skin.applyKey(this, R.drawable.bg_key_action)
            layoutParams = keyLayoutParams(weight)
        }

        var longPressed = false
        val runnable = Runnable {
            longPressed = true
            callbacks.onKeyPressFeedback()
            previewPopup.dismiss()
            onLongPress()
        }

        tv.setOnClickListener { callbacks.onSymbolKey(symbol) }
        tv.isSoundEffectsEnabled = false
        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    handler.postDelayed(runnable, LONG_PRESS_MS)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(runnable)
                    v.isPressed = false
                    if (!longPressed) {
                        v.performClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(runnable)
                    v.isPressed = false
                    true
                }
                else -> false
            }
        }
        return tv
    }

    private fun createFunctionKey(weight: Float): View {
        val frame = FrameLayout(context).apply {
            layoutParams = keyLayoutParams(weight)
            skin.applyKey(this, R.drawable.bg_key_action)
            isFocusable = true
        }
        shortcutFrame = frame
        refreshFunctionKey()
        return frame
    }

    fun refreshFunctionKey() {
        val frame = shortcutFrame ?: return
        val face = callbacks.functionKeyFace()
        if (frame.tag == face) return
        frame.tag = face
        frame.removeAllViews()
        val tint = context.getColor(R.color.text_primary)
        val content = if (face.badge.isEmpty()) {
            ImageView(context).apply {
                setImageResource(face.icon)
                setColorFilter(tint)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        } else {
            TextView(context).apply {
                text = face.badge
                gravity = Gravity.CENTER
                setTextColor(tint)
                setTypeface(skin.typeface, Typeface.BOLD)
                textSize = if (face.badge.length > 1) 12.5f else 18f
            }
        }
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val width = if (face.badge.isNotEmpty()) ViewGroup.LayoutParams.MATCH_PARENT else dp(26f)
        frame.addView(content, FrameLayout.LayoutParams(width, dp(26f), Gravity.CENTER))
        val more = TextView(context).apply {
            text = "⋯"
            textSize = 11f
            setTextColor(skin.hint)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        frame.addView(more, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END,
        ).apply { marginEnd = dp(7f); topMargin = dp(2f) })
        frame.contentDescription = "功能鍵，" + face.label + "，長按自訂"
        fun valid() = frame === shortcutFrame && frame.isShown && frame.tag == face
        frame.setOnClickListener { if (valid()) callbacks.onFunctionKey(face, customize = false) }
        frame.setOnLongClickListener {
            if (valid()) callbacks.onFunctionKey(face, customize = true)
            true
        }
    }

    private fun createShiftKey(shiftState: ShiftState, weight: Float): View {
        val frame = FrameLayout(context).apply {
            layoutParams = keyLayoutParams(weight)
            skin.applyKey(this, when (shiftState) {
                ShiftState.LOCKED -> R.drawable.bg_key_enter
                ShiftState.ON -> R.drawable.bg_key_action_active
                ShiftState.OFF -> R.drawable.bg_key_action
            })
            contentDescription = "大寫（連按兩次或長按鎖定）"
        }
        val icon = ImageView(context).apply {
            setImageResource(
                if (shiftState == ShiftState.LOCKED) R.drawable.ic_shift_locked else R.drawable.ic_shift
            )
            setColorFilter(
                ContextCompat.getColor(
                    context,
                    when (shiftState) {
                        ShiftState.LOCKED -> R.color.accent_blue_text
                        ShiftState.ON -> R.color.chip_active_text
                        ShiftState.OFF -> R.color.text_primary
                    }
                )
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(12f), dp(11f), dp(12f), dp(11f))
        }
        frame.addView(icon, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        shiftFrame = frame
        shiftIcon = icon
        frame.setOnClickListener {
            callbacks.onKeyPressFeedback()
            callbacks.onShiftTap()
        }
        frame.setOnLongClickListener {
            callbacks.onKeyPressFeedback()
            callbacks.onShiftLongPress()
            true
        }
        return frame
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(weight: Float): View {
        val iv = ImageView(context).apply {
            setImageResource(R.drawable.ic_backspace)
            setColorFilter(ContextCompat.getColor(context, R.color.text_primary))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            skin.applyKey(this, R.drawable.bg_key_action)
            layoutParams = keyLayoutParams(weight)
            contentDescription = "刪除"
        }

        iv.setOnClickListener {
            callbacks.onBackspace()
            callbacks.onBackspaceReleased()
        }
        iv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    callbacks.onKeyPressFeedback()
                    callbacks.onBackspace()
                    startBackspaceRepeat()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    stopBackspaceRepeat()
                    callbacks.onBackspaceReleased()
                    true
                }
                else -> false
            }
        }
        return iv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createSpacebar(label: String, showSwipeArrows: Boolean, weight: Float): View {
        val tv = TextView(context).apply {
            typeface = skin.typeface
            text = if (showSwipeArrows) "‹ $label ›" else label
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            skin.applyKey(this, R.drawable.bg_key_space)
            layoutParams = keyLayoutParams(weight)
            contentDescription = context.getString(R.string.spacebar_gesture_description)
            isSingleLine = true
        }
        val normalText = tv.text
        val normalColor = tv.textColors
        val gesture = SpacebarGesture()
        var downX = 0f
        var downY = 0f
        var pointer = MotionEvent.INVALID_POINTER_ID
        var pressedAt = 0L

        val arm = Runnable {
            if (tv.isShown && gesture.hold()) {
                callbacks.onKeyPressFeedback()
                // Use the selected chip palette, not its transient pressed tint.
                tv.isPressed = false
                tv.text = context.getString(R.string.spacebar_cursor_active)
                skin.applyChip(tv, active = true)
                tv.background = InsetDrawable(tv.background, dp(2f), dp(3f), dp(2f), dp(3f))
            }
        }

        fun end(cancelled: Boolean) {
            handler.removeCallbacks(arm)
            pointer = MotionEvent.INVALID_POINTER_ID
            tv.isPressed = false
            if (gesture.held) {
                tv.text = normalText
                tv.setTextColor(normalColor)
                skin.applyKey(tv, R.drawable.bg_key_space)
                callbacks.onCursorEnd(cancelled)
            }
            if (cancelled) gesture.cancel() else when (gesture.release()) {
                SpacebarGesture.Action.Tap -> tv.performClick()
                SpacebarGesture.Action.Picker -> callbacks.onSpacePicker()
                else -> Unit
            }
        }
        cancelSpaceTouch = { end(cancelled = true) }
        tv.setOnClickListener { callbacks.onSpaceTap() }
        tv.setOnLongClickListener {
            // Accessibility long-clicks do not come with a touch sequence.
            callbacks.onSpacePicker()
            true
        }
        tv.isSoundEffectsEnabled = false
        tv.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointer = event.getPointerId(0)
                    downX = event.rawX
                    downY = event.rawY
                    pressedAt = event.eventTime
                    gesture.press(callbacks.cursorStepDp())
                    tv.isPressed = true
                    callbacks.onKeyPressFeedback()
                    handler.postAtTime(arm, pressedAt + SpacebarGesture.HOLD_MS)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    if (pointer != event.getPointerId(0)) return@setOnTouchListener true
                    if (gesture.pending && event.eventTime - pressedAt >= SpacebarGesture.HOLD_MS) {
                        arm.run()
                    }
                    // Raw coordinates stay continuous even outside the key or if suggestions change height.
                    val action = gesture.move((event.rawX - downX) / density, (event.rawY - downY) / density)
                    if (!gesture.pending) handler.removeCallbacks(arm)
                    when (action) {
                        is SpacebarGesture.Action.Move -> callbacks.onCursorMove(action.steps)
                        is SpacebarGesture.Action.Switch -> {
                            end(cancelled = true)
                            callbacks.onKeyPressFeedback()
                            callbacks.onSpaceSwipeMode(action.direction)
                        }
                        else -> Unit
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) end(cancelled = false)
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> end(cancelled = true)
            }
            true
        }
        return tv
    }

    private fun createActionTextKey(label: String, weight: Float, onClick: () -> Unit): View {
        return TextView(context).apply {
            typeface = skin.typeface
            text = label
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(skin.typeface, Typeface.BOLD)
            skin.applyKey(this, R.drawable.bg_key_action)
            layoutParams = keyLayoutParams(weight)
            setOnClickListener {
                callbacks.onKeyPressFeedback()
                onClick()
            }
        }
    }

    private fun createEnterKey(label: String, useIcon: Boolean, weight: Float): View {
        val frame = FrameLayout(context).apply {
            layoutParams = keyLayoutParams(weight)
            skin.applyKey(this, R.drawable.bg_key_enter)
            isClickable = true
            contentDescription = label
        }

        if (useIcon) {
            val iv = ImageView(context).apply {
                setImageResource(R.drawable.ic_enter)
                setColorFilter(ContextCompat.getColor(context, R.color.accent_blue_text))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            }
            frame.addView(iv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            val tv = TextView(context).apply {
                typeface = skin.typeface
                text = label
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.accent_blue_text))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(skin.typeface, Typeface.BOLD)
            }
            frame.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        frame.setOnClickListener {
            callbacks.onKeyPressFeedback()
            callbacks.onEnter()
        }
        return frame
    }

    private fun keyLayoutParams(weight: Float): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
    }

    private fun startBackspaceRepeat() {
        stopBackspaceRepeat()
        val runnable = object : Runnable {
            override fun run() {
                callbacks.onBackspace()
                handler.postDelayed(this, BACKSPACE_REPEAT_MS)
            }
        }
        backspaceRepeatRunnable = runnable
        handler.postDelayed(runnable, BACKSPACE_INITIAL_DELAY_MS)
    }

    private fun stopBackspaceRepeat() {
        backspaceRepeatRunnable?.let { handler.removeCallbacks(it) }
        backspaceRepeatRunnable = null
    }

    private fun longPressSymbolFor(letter: Char, isChinese: Boolean): String = when (letter) {
        // Row 1 (shown when dedicated 1-0 number row is visible)
        'q' -> "~"
        'w' -> "^"
        'e' -> "%"
        'r' -> "/"
        't' -> "\\"
        'y' -> "="
        'u' -> "["
        'i' -> "]"
        'o' -> "<"
        'p' -> ">"
        // Row 2 (Gboard standard)
        'a' -> "@"
        's' -> "#"
        'd' -> "$"
        'f' -> "_"
        'g' -> "&"
        'h' -> "-"
        'j' -> "+"
        'k' -> if (isChinese) "（" else "("
        'l' -> if (isChinese) "）" else ")"
        // Row 3 (Gboard standard; Z keeps '*' wildcard)
        'z' -> "*"
        'x' -> "\""
        'c' -> "'"
        'v' -> if (isChinese) "：" else ":"
        'b' -> if (isChinese) "；" else ";"
        'n' -> if (isChinese) "！" else "!"
        'm' -> if (isChinese) "？" else "?"
        else -> ""
    }

    companion object {
        private const val LONG_PRESS_MS = 380L
        private const val BACKSPACE_INITIAL_DELAY_MS = 400L
        private const val BACKSPACE_REPEAT_MS = 55L
    }
}
