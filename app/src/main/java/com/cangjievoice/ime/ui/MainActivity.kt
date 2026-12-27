package com.cangjievoice.ime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.cangjievoice.ime.R
import com.cangjievoice.ime.learning.AdaptiveLearning
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.cangjievoice.ime.emoji.EmojiAssets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cangjievoice.ime.clipboard.ClipboardExpiry
import com.cangjievoice.ime.databinding.ActivityMainBinding
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.ime.KeyboardSkin
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.prefs.ClipboardRetention
import com.cangjievoice.ime.prefs.CursorSensitivity
import com.cangjievoice.ime.prefs.FunctionKey
import com.cangjievoice.ime.prefs.KeyboardHeight
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.prefs.KeyboardStyle
import com.cangjievoice.ime.prefs.KeyboardTheme
import com.cangjievoice.ime.voice.VoiceLanguage

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: KeyboardPrefs
    private var stopObservingFunctionKey: (() -> Unit)? = null

    private var setupExpanded = false

    private val guideLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK && keyboardSetup().ready) {
            binding.settingsScroll.scrollTo(0, 0)
            val input = binding.etTestInput
            input.requestFocus()
            input.post {
                if (input.hasFocus() && input.isAttachedToWindow) {
                    WindowCompat.getInsetsController(window, input).show(WindowInsetsCompat.Type.ime())
                }
            }
        }
    }

    private fun openGuide() = guideLauncher.launch(Intent(this, GuideActivity::class.java))

    private val requestMicLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Toast.makeText(
                this,
                if (granted) R.string.settings_mic_granted else R.string.settings_mic_note,
                Toast.LENGTH_SHORT
            ).show()
            refreshStatusChecklist()
        }

    private val testScope = MainScope()

    override fun onDestroy() {
        testScope.cancel()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = KeyboardPrefs(this)

        setupExpanded = savedInstanceState?.getBoolean(SETUP_EXPANDED) ?: false
        with(binding) {
            listOf(settingsTitle, setupHeading, appearanceHeading, languageHeading, smartHeading, layoutHeading, voiceHeading)
                .forEach { ViewCompat.setAccessibilityHeading(it, true) }
            onlineSettings.isVisible = !offlineBuild
            tvSubtitle.isVisible = offlineBuild
            if (offlineBuild) settingsTitle.setText(R.string.settings_offline_title)
        }
        setupButtons()
        setupSettings()
        if (savedInstanceState == null && !prefs.guideDismissed) openGuide()
        testScope.launch {
            val emoji = try {
                withContext(Dispatchers.IO) { EmojiAssets.load(assets) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // The optional emoji preview must never prevent access to settings.
                return@launch
            }
            val input = binding.etTestInput
            input.filters = input.filters + TestEmojiFilter(emoji, input.paint)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(SETUP_EXPANDED, setupExpanded)
        super.onSaveInstanceState(outState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The system IME picker can close without triggering onResume.
        if (hasFocus && ::binding.isInitialized) refreshStatusChecklist()
    }

    override fun onStart() {
        super.onStart()
        // The test field can show the keyboard without leaving this activity.
        stopObservingFunctionKey = prefs.observeFunctionKey(::refreshFunctionKey)
        refreshFunctionKey()
    }

    override fun onStop() {
        stopObservingFunctionKey?.invoke()
        stopObservingFunctionKey = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshStatusChecklist()
        refreshEnabledModesUi()
        syncSwitchStates()
    }

    private fun setupButtons() {
        binding.openGuide.setOnClickListener { openGuide() }
        binding.editToolbar.setOnClickListener { showToolbarChoices(prefs) }
        binding.toolbarLesson.setOnClickListener {
            startActivity(Intent(this, GuideActivity::class.java).putExtra(GuideActivity.TOOLBAR_ONLY, true))
        }
        binding.toggleSetup.setOnClickListener {
            setupExpanded = !setupExpanded
            refreshStatusChecklist()
        }
        binding.rowManageModes.setOnClickListener {
            startActivity(Intent(this, KeyboardModesActivity::class.java))
        }
        binding.rowPersonalSuggestions.setOnClickListener {
            startActivity(Intent(this, PersonalSuggestionsActivity::class.java))
        }

        binding.btnEnableIme.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        binding.btnSelectIme.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        if (!offlineBuild) {
            binding.btnGrantMic.setOnClickListener {
                requestMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun showStyleChoices() {
        val mode = prefs.keyboardTheme.nightMode(resources.configuration.uiMode)
        val preview = ContextThemeWrapper(this, R.style.Theme_CangjieVoiceKeyboard).apply {
            applyOverrideConfiguration(Configuration().apply { uiMode = mode })
        }
        val choices = binding.styleChoices
        choices.removeAllViews()
        fun dp(size: Int) = (size * resources.displayMetrics.density).toInt()
        val config = resources.configuration
        val columns = if (config.screenWidthDp < 340 && config.fontScale > 1.3f) 1 else 2
        val rounded = prefs.roundedFontEnabled
        val selectedStyle = prefs.keyboardStyle
        for (pair in KeyboardStyle.entries.chunked(columns)) {
            val row = LinearLayout(this)
            choices.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            for ((index, style) in pair.withIndex()) {
                val skin = KeyboardSkin(preview, style, rounded)
                if (style == KeyboardStyle.CLASSIC) binding.fontSample.typeface = skin.typeface
                val selected = selectedStyle == style
                val card = LinearLayout(preview).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(8))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(skin.background)
                        if (selected) setStroke(dp(2), skin.accent)
                    }
                    contentDescription = style.label
                    tag = style
                    isSelected = selected
                    isFocusable = true
                    setOnClickListener {
                        if (prefs.keyboardStyle != style) {
                            prefs.keyboardStyle = style
                            val restoreFocus = isFocused
                            showStyleChoices()
                            if (restoreFocus) choices.findViewWithTag<View>(style)?.requestFocus()
                        }
                    }
                }
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (index == 1) marginStart = dp(8)
                })
                val keys = LinearLayout(preview)
                val keyHeight = (30 * config.fontScale).toInt().coerceAtLeast(42)
                card.addView(keys, LinearLayout.LayoutParams(-1, dp(keyHeight)))
                for (label in listOf("日", "A", "↵")) {
                    val enter = label == "↵"
                    val key = if (enter) ImageView(preview).apply {
                        setImageResource(R.drawable.ic_enter)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        setColorFilter(preview.getColor(R.color.accent_blue_text))
                    } else TextView(preview).apply {
                        text = label
                        gravity = Gravity.CENTER
                        textSize = 18f
                        typeface = skin.typeface
                        setTextColor(preview.getColor(R.color.text_primary))
                    }
                    key.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    skin.applyKey(key, if (enter) R.drawable.bg_key_enter else R.drawable.bg_key_normal)
                    keys.addView(key, LinearLayout.LayoutParams(0, -1, 1f))
                }
                card.addView(TextView(preview).apply {
                    text = if (selected) getString(R.string.settings_selected_style, style.label) else style.label
                    gravity = Gravity.CENTER
                    textSize = 14f
                    setPadding(0, dp(3), 0, 0)
                    setTextColor(preview.getColor(R.color.text_primary))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            }
        }
    }

    private fun setupSettings() {
        val themes = mapOf(
            R.id.themeSystem to KeyboardTheme.SYSTEM,
            R.id.themeLight to KeyboardTheme.LIGHT,
            R.id.themeDark to KeyboardTheme.DARK,
        )
        binding.keyboardTheme.check(themes.entries.first { it.value == prefs.keyboardTheme }.key)
        binding.keyboardTheme.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                prefs.keyboardTheme = themes.getValue(id)
                showStyleChoices()
            }
        }
        binding.fontChoice.check(if (prefs.roundedFontEnabled) R.id.fontRounded else R.id.fontSystem)
        binding.fontChoice.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                prefs.roundedFontEnabled = id == R.id.fontRounded
                showStyleChoices()
            }
        }
        showStyleChoices()

        bindChoices(binding.spKeyboardHeight, KeyboardHeight.entries, prefs.keyboardHeight, { it.label }) {
            prefs.keyboardHeight = it
        }
        bindChoices(
            binding.spCursorSensitivity,
            CursorSensitivity.entries,
            prefs.cursorSensitivity,
            { sensitivity ->
                getString(when (sensitivity) {
                    CursorSensitivity.SLOW -> R.string.settings_cursor_slow
                    CursorSensitivity.NORMAL -> R.string.settings_cursor_normal
                    CursorSensitivity.FAST -> R.string.settings_cursor_fast
                })
            }
        ) { prefs.cursorSensitivity = it }
        if (!offlineBuild) {
            bindChoices(
                binding.spVoiceLang,
                listOf(VoiceLanguage.CANTONESE_HK, VoiceLanguage.MANDARIN_TW),
                prefs.defaultChineseVoice,
                { voice ->
                    val title = if (voice == VoiceLanguage.CANTONESE_HK) R.string.settings_cantonese
                        else R.string.settings_mandarin
                    getString(title)
                }
            ) { prefs.defaultChineseVoice = it }
            bindChoices(
                binding.spClipboardRetention,
                ClipboardRetention.entries,
                prefs.clipboardRetention,
                { retention ->
                    getString(when (retention) {
                        ClipboardRetention.FIFTEEN_MINUTES -> R.string.settings_clipboard_15_minutes
                        ClipboardRetention.THIRTY_MINUTES -> R.string.settings_clipboard_30_minutes
                        ClipboardRetention.ONE_HOUR -> R.string.settings_clipboard_hour
                        ClipboardRetention.SIX_HOURS -> R.string.settings_clipboard_6_hours
                        ClipboardRetention.ONE_DAY -> R.string.settings_clipboard_day
                        ClipboardRetention.NEVER -> R.string.settings_clipboard_never
                    })
                }
            ) { retention ->
                prefs.clipboardRetention = retention
                ClipboardExpiry.reschedule(applicationContext)
            }
        }

        syncSwitchStates()
        binding.swHongKong.setOnCheckedChangeListener { _, checked ->
            prefs.hongKongPredictions = checked
        }
        binding.swCangjieCorrection.setOnCheckedChangeListener { _, checked ->
            prefs.cangjieCorrectionEnabled = checked
        }
        binding.swSmartPunctuation.setOnCheckedChangeListener { _, checked ->
            prefs.smartPunctuation = checked
        }
        binding.swAdaptive.setOnCheckedChangeListener { _, checked ->
            if (prefs.adaptiveSuggestions != checked) {
                if (!checked) AdaptiveLearning.get(this).pause()
                prefs.adaptiveSuggestions = checked
            }
        }
        binding.clearLearning.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_learning_clear)
                .setMessage(R.string.settings_learning_confirm)
                .setNegativeButton(R.string.personal_cancel, null)
                .setPositiveButton(R.string.settings_learning_clear) { _, _ ->
                    binding.clearLearning.isEnabled = false
                    // Deletion continues even when the user immediately leaves this screen.
                    val deletion = AdaptiveLearning.get(this).clear()
                    testScope.launch {
                        val message = if (deletion.await()) R.string.settings_learning_cleared
                            else R.string.settings_learning_failed
                        binding.clearLearning.isEnabled = true
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                    }
                }.show()
        }
        binding.swInlineEnglish.setOnCheckedChangeListener { _, checked ->
            prefs.inlineEnglishEnabled = checked
            binding.swEnToZh.isEnabled = checked
        }

        binding.swEnToZh.setOnCheckedChangeListener { _, checked ->
            prefs.enToZhHintsEnabled = checked
        }

        binding.swSimplifiedOutput.setOnCheckedChangeListener { _, checked ->
            prefs.simplifiedOutputEnabled = checked
        }

        binding.swSpokenPunctuation.setOnCheckedChangeListener { _, checked ->
            prefs.spokenPunctuationEnabled = checked
        }

        binding.swClipboard.setOnCheckedChangeListener { _, checked ->
            prefs.clipboardEnabled = checked
        }

        binding.swKeyPreview.setOnCheckedChangeListener { _, checked ->
            prefs.keyPreviewEnabled = checked
        }

        binding.swNumberRow.setOnCheckedChangeListener { _, checked ->
            prefs.numberRowEnabled = checked
        }

        binding.swSimpleLayout.setOnCheckedChangeListener { _, checked ->
            prefs.simpleLayoutEnabled = checked
        }

        binding.swAutoCap.setOnCheckedChangeListener { _, checked ->
            prefs.autoCapitalize = checked
        }

        binding.swHaptic.setOnCheckedChangeListener { _, checked ->
            prefs.hapticFeedback = checked
        }
    }

    private fun syncSwitchStates() {
        binding.swHongKong.isChecked = prefs.hongKongPredictions
        binding.swCangjieCorrection.isChecked = prefs.cangjieCorrectionEnabled
        binding.swSmartPunctuation.isChecked = prefs.smartPunctuation
        binding.swAdaptive.isChecked = prefs.adaptiveSuggestions
        binding.swInlineEnglish.isChecked = prefs.inlineEnglishEnabled
        binding.swEnToZh.isChecked = prefs.enToZhHintsEnabled
        binding.swEnToZh.isEnabled = prefs.inlineEnglishEnabled
        binding.swSimplifiedOutput.isChecked = prefs.simplifiedOutputEnabled
        binding.swSpokenPunctuation.isChecked = prefs.spokenPunctuationEnabled
        binding.swClipboard.isChecked = prefs.clipboardEnabled
        binding.swKeyPreview.isChecked = prefs.keyPreviewEnabled
        binding.swNumberRow.isChecked = prefs.numberRowEnabled
        binding.swSimpleLayout.isChecked = prefs.simpleLayoutEnabled
        binding.swAutoCap.isChecked = prefs.autoCapitalize
        binding.swHaptic.isChecked = prefs.hapticFeedback
    }

    // Ignore the initial callback that Spinner posts after binding or restoring its adapter.
    private fun <T> bindChoices(
        spinner: Spinner,
        choices: List<T>,
        current: T,
        label: (T) -> String,
        onChange: (T) -> Unit,
    ) {
        spinner.onItemSelectedListener = null
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map(label))
        var selected = choices.indexOf(current).coerceAtLeast(0)
        spinner.setSelection(selected)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position == selected || position !in choices.indices) return
                selected = position
                onChange(choices[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun refreshFunctionKey() {
        val choices = FunctionKey.options(offlineBuild)
        val current = FunctionKey.effective(prefs.functionKey, offlineBuild, false)
        val spinner = binding.spFunctionKey
        if (spinner.adapter != null && choices.getOrNull(spinner.selectedItemPosition) == current) return
        bindChoices(spinner, choices, current, { it.label }) { prefs.functionKey = it }
    }

    private fun refreshEnabledModesUi() {
        val enabled = prefs.enabledModes
        binding.tvEnabledModesSummary.text = enabled.joinToString(" · ") { it.spaceLabel }
        refreshTestHint()

        val zhModes = enabled.filter { it.isChinese }
        binding.spDefaultMode.isVisible = zhModes.isNotEmpty()
        binding.defaultModeLabel.isVisible = zhModes.isNotEmpty()
        if (zhModes.isEmpty()) return
        bindChoices(binding.spDefaultMode, zhModes, prefs.defaultChineseMode, { it.spaceLabel }) { chosen ->
            prefs.defaultChineseMode = chosen
            if (prefs.lastActiveMode.isChinese) {
                prefs.lastActiveMode = chosen
                refreshTestHint()
            }
        }
    }

    private fun refreshTestHint() {
        binding.testField.placeholderText = getString(when (prefs.lastActiveMode) {
            InputMode.ENGLISH -> R.string.settings_try_english
            InputMode.QUICK -> R.string.settings_try_quick
            else -> R.string.settings_try_cangjie
        })
    }

    private fun refreshStatusChecklist() = with(binding) {
        val setup = keyboardSetup()
        val ready = setup.ready
        setupSteps.isVisible = !ready || setupExpanded
        toggleSetup.isVisible = ready
        toggleSetup.setText(if (setupExpanded) R.string.settings_hide else R.string.settings_manage)
        toggleSetup.icon = if (setupExpanded) null else ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_expand)
        setupHeading.setText(if (ready) R.string.settings_ready else R.string.settings_setup)
        tvStatusEnabled.setText(if (setup.enabled) R.string.settings_enabled else R.string.settings_enable)
        tvStatusSelected.setText(if (setup.selected) R.string.settings_selected else R.string.settings_select)
        if (!offlineBuild) {
            val granted = ContextCompat.checkSelfPermission(
                this@MainActivity, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            tvStatusMic.setText(if (granted) R.string.settings_mic_granted else R.string.settings_mic)
            btnGrantMic.isVisible = !granted
            micNote.isVisible = !granted
        }
    }

    private companion object {
        const val SETUP_EXPANDED = "setupExpanded"
    }
}
