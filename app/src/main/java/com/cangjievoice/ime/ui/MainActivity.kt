package com.cangjievoice.ime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.databinding.ActivityMainBinding
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.prefs.KeyboardHeight
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.prefs.KeyboardTheme
import com.cangjievoice.ime.prefs.KeyboardStyle
import com.cangjievoice.ime.ime.KeyboardSkin
import com.cangjievoice.ime.voice.VoiceLanguage

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: KeyboardPrefs

    private val requestMicLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Toast.makeText(
                this,
                if (granted) "已允許麥克風權限" else "需要麥克風權限才能使用語音輸入",
                Toast.LENGTH_SHORT
            ).show()
            refreshStatusChecklist()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = KeyboardPrefs(this)

        setupButtons()
        setupSettings()
        if (offlineBuild) {
            binding.tvSubtitle.text = "離線版 · 無網絡及麥克風權限 · 不記錄剪貼簿"
            (binding.tvStatusMic.parent as View).visibility = View.GONE
            binding.spVoiceLang.visibility = View.GONE
            binding.tvVoiceLabel.visibility = View.GONE
            binding.swClipboard.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusChecklist()
        refreshEnabledModesUi()
        syncSwitchStates()
    }

    private fun setupButtons() {
        binding.rowManageModes.setOnClickListener {
            startActivity(Intent(this, KeyboardModesActivity::class.java))
        }

        binding.btnEnableIme.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        binding.btnSelectIme.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        binding.btnGrantMic.setOnClickListener {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                Toast.makeText(this, "麥克風權限已啟用", Toast.LENGTH_SHORT).show()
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
        for (pair in KeyboardStyle.entries.chunked(2)) {
            val row = LinearLayout(this)
            choices.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            for ((index, style) in pair.withIndex()) {
                val skin = KeyboardSkin(preview, style)
                val selected = prefs.keyboardStyle == style
                val card = LinearLayout(preview).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(8))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(skin.background)
                        if (selected) setStroke(dp(2), skin.accent)
                    }
                    contentDescription = style.label
                    isSelected = selected
                    isFocusable = true
                    setOnClickListener {
                        if (prefs.keyboardStyle != style) {
                            prefs.keyboardStyle = style
                            showStyleChoices()
                        }
                    }
                }
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (index == 1) marginStart = dp(8)
                })
                val keys = LinearLayout(preview)
                card.addView(keys, LinearLayout.LayoutParams(-1, dp(38)))
                for (label in listOf("日", "A", "↵")) {
                    val enter = label == "↵"
                    val key = if (enter) ImageView(preview).apply {
                        setImageResource(R.drawable.ic_enter)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        setColorFilter(preview.getColor(R.color.accent_blue_text))
                    } else TextView(preview).apply {
                        text = label
                        gravity = Gravity.CENTER
                        textSize = 15f
                        setTextColor(preview.getColor(R.color.text_primary))
                    }
                    key.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    skin.applyKey(key, if (enter) R.drawable.bg_key_enter else R.drawable.bg_key_normal)
                    keys.addView(key, LinearLayout.LayoutParams(0, -1, 1f))
                }
                card.addView(TextView(preview).apply {
                    text = if (selected) "✓  ${style.label}" else style.label
                    gravity = Gravity.CENTER
                    textSize = 13f
                    setPadding(0, dp(3), 0, 0)
                    setTextColor(preview.getColor(R.color.text_primary))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            }
        }
    }

    private fun setupSettings() {
        refreshEnabledModesUi()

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
        showStyleChoices()

        val heights = KeyboardHeight.entries
        binding.spKeyboardHeight.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            heights.map { it.label }
        )
        binding.spKeyboardHeight.setSelection(heights.indexOf(prefs.keyboardHeight).coerceAtLeast(0))
        binding.spKeyboardHeight.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.keyboardHeight = heights[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val voiceModes = listOf(VoiceLanguage.CANTONESE_HK, VoiceLanguage.MANDARIN_TW)
        val voiceLabels = voiceModes.map { it.label }
        binding.spVoiceLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, voiceLabels)
        binding.spVoiceLang.setSelection(voiceModes.indexOf(prefs.defaultChineseVoice).coerceAtLeast(0))
        binding.spVoiceLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.defaultChineseVoice = voiceModes[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        syncSwitchStates()
        binding.swInlineEnglish.setOnCheckedChangeListener { _, checked ->
            prefs.inlineEnglishEnabled = checked
        }

        binding.swEnToZh.setOnCheckedChangeListener { _, checked ->
            prefs.enToZhHintsEnabled = checked
        }

        binding.swSimplifiedOutput.setOnCheckedChangeListener { _, checked ->
            prefs.simplifiedOutputEnabled = checked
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
        binding.swInlineEnglish.isChecked = prefs.inlineEnglishEnabled
        binding.swEnToZh.isChecked = prefs.enToZhHintsEnabled
        binding.swSimplifiedOutput.isChecked = prefs.simplifiedOutputEnabled
        binding.swClipboard.isChecked = prefs.clipboardEnabled
        binding.swKeyPreview.isChecked = prefs.keyPreviewEnabled
        binding.swNumberRow.isChecked = prefs.numberRowEnabled
        binding.swSimpleLayout.isChecked = prefs.simpleLayoutEnabled
        binding.swAutoCap.isChecked = prefs.autoCapitalize
        binding.swHaptic.isChecked = prefs.hapticFeedback
    }

    private fun refreshEnabledModesUi() {
        val enabled = prefs.enabledModes
        binding.tvEnabledModesSummary.text = enabled.joinToString(" · ") { it.spaceLabel }

        val zhModes = enabled.filter { it.isChinese }.ifEmpty {
            listOf(InputMode.CANGJIE_3, InputMode.CANGJIE_5, InputMode.QUICK)
        }
        val zhLabels = zhModes.map { it.spaceLabel }
        binding.spDefaultMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, zhLabels)
        binding.spDefaultMode.setSelection(zhModes.indexOf(prefs.defaultChineseMode).coerceAtLeast(0))
        binding.spDefaultMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosen = zhModes[position]
                prefs.defaultChineseMode = chosen
                if (prefs.lastActiveMode.isChinese) prefs.lastActiveMode = chosen
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun refreshStatusChecklist() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val isSelected = defaultIme.startsWith("$packageName/")
        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val okColor = ContextCompat.getColor(this, R.color.status_ok)
        val warnColor = ContextCompat.getColor(this, R.color.status_warn)

        binding.tvStatusEnabled.text = if (isEnabled) "✓ 1. 已啟用鍵盤" else "1. 啟用鍵盤"
        binding.tvStatusEnabled.setTextColor(if (isEnabled) okColor else warnColor)

        binding.tvStatusSelected.text = if (isSelected) "✓ 2. 已切換為目前鍵盤" else "2. 切換為預設鍵盤"
        binding.tvStatusSelected.setTextColor(if (isSelected) okColor else warnColor)

        binding.tvStatusMic.text = if (micGranted) "✓ 3. 已允許麥克風權限" else "3. 允許麥克風（免彈窗語音）"
        binding.tvStatusMic.setTextColor(if (micGranted) okColor else warnColor)
        binding.btnGrantMic.isEnabled = !micGranted
    }
}
