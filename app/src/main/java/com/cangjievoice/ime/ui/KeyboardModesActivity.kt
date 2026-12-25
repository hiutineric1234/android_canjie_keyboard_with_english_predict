package com.cangjievoice.ime.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.ActivityKeyboardModesBinding
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.google.android.material.materialswitch.MaterialSwitch

class KeyboardModesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityKeyboardModesBinding
    private lateinit var prefs: KeyboardPrefs
    private var suppressListener = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityKeyboardModesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = KeyboardPrefs(this)

        ViewCompat.setAccessibilityHeading(binding.modesTitle, true)
        binding.btnModesBack.setOnClickListener { finish() }

        bindModeSwitch(binding.swModeCj3, InputMode.CANGJIE_3)
        bindModeSwitch(binding.swModeCj5, InputMode.CANGJIE_5)
        bindModeSwitch(binding.swModeQuick, InputMode.QUICK)
        bindModeSwitch(binding.swModeEn, InputMode.ENGLISH)

        updatePreview()
    }

    private fun bindModeSwitch(sw: MaterialSwitch, mode: InputMode) {
        sw.isChecked = prefs.isModeEnabled(mode)
        sw.setOnCheckedChangeListener { _, checked ->
            if (suppressListener) return@setOnCheckedChangeListener
            val ok = prefs.setModeEnabled(mode, checked)
            if (!ok) {
                suppressListener = true
                sw.isChecked = true
                suppressListener = false
                Toast.makeText(this, R.string.settings_keep_mode, Toast.LENGTH_SHORT).show()
            }
            updatePreview()
        }
    }

    private fun updatePreview() {
        val enabled = prefs.enabledModes
        binding.tvSwipeOrderPreview.text = if (enabled.size == 1) {
            getString(R.string.settings_one_mode, enabled.first().spaceLabel)
        } else {
            enabled.joinToString(" ↔ ") { it.spaceLabel }
        }
    }
}
