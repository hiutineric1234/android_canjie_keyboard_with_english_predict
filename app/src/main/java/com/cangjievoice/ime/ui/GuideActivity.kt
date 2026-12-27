package com.cangjievoice.ime.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.ActivityGuideBinding
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.prefs.KeyboardPrefs

internal data class KeyboardSetup(val enabled: Boolean, val selected: Boolean) {
    val ready get() = enabled && selected
}

/** The Standard and Online apps can be installed together. Check this package only. */
internal fun Context.keyboardSetup(): KeyboardSetup {
    val imm = getSystemService(InputMethodManager::class.java)
    val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
    val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    return KeyboardSetup(enabled, current?.startsWith("$packageName/") == true)
}

class GuideActivity : AppCompatActivity() {
    private lateinit var ui: ActivityGuideBinding
    private lateinit var prefs: KeyboardPrefs
    private lateinit var flow: GuideFlow
    private lateinit var examples: GuideIllustrations
    private var practice: ToolbarPractice? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityGuideBinding.inflate(layoutInflater)
        setContentView(ui.root)
        prefs = KeyboardPrefs(this)
        examples = GuideIllustrations(ui.illustration)
        flow = GuideFlow(
            includeSetup = savedInstanceState?.getBoolean(INCLUDE_SETUP) ?: !keyboardSetup().ready,
            toolbarOnly = intent.getBooleanExtra(TOOLBAR_ONLY, false),
            restorePage = savedInstanceState?.getString(PAGE),
        )
        listOf(ui.headline, ui.firstTitle, ui.secondTitle).forEach { ViewCompat.setAccessibilityHeading(it, true) }
        ui.skip.setOnClickListener { exitGuide(tryTyping = false) }
        ui.back.setOnClickListener {
            if (flow.page == GuidePage.SETUP) nextPage() else goBack()
        }
        onBackPressedDispatcher.addCallback(this) { goBack() }
        ui.next.setOnClickListener { advance() }
        ui.chooseTools.setOnClickListener { showToolbarChoices(prefs) }
        render()
    }

    private fun advance() {
        if (flow.page == GuidePage.SETUP) {
            val state = keyboardSetup()
            if (!state.enabled) {
                try {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.guide_setup_unavailable, Toast.LENGTH_LONG).show()
                }
                return
            }
            if (!state.selected) {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
                return
            }
        }
        if (flow.last) exitGuide(tryTyping = !flow.toolbarOnly && keyboardSetup().ready)
        else nextPage()
    }

    private fun nextPage() {
        flow.next()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(INCLUDE_SETUP, flow.includeSetup)
        outState.putString(PAGE, flow.page.name)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        updateSetup()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::flow.isInitialized) updateSetup()
    }

    override fun onDestroy() {
        practice?.close()
        super.onDestroy()
    }

    private fun goBack() {
        if (flow.first) exitGuide(tryTyping = false)
        else {
            flow.back()
            render()
        }
    }

    private fun exitGuide(tryTyping: Boolean) {
        if (!flow.toolbarOnly) prefs.guideDismissed = true
        if (tryTyping) setResult(RESULT_OK)
        finish()
    }

    private fun render() = with(ui) {
        practice?.close()
        practice = null
        pageScroll.scrollTo(0, 0)
        position.text = getString(R.string.guide_position, flow.number, flow.total)
        progress.max = flow.total
        progress.progress = flow.number
        guideHeader.setText(if (flow.toolbarOnly) R.string.guide_toolbar_short else R.string.guide_title)
        skip.isVisible = !flow.toolbarOnly
        position.isVisible = !flow.toolbarOnly
        progress.isVisible = !flow.toolbarOnly
        back.isVisible = !flow.first
        back.setText(R.string.guide_back)
        next.setText(R.string.guide_next)
        firstNote.isVisible = true
        chooseTools.isVisible = flow.page == GuidePage.TOOLBAR
        illustration.isVisible = flow.page != GuidePage.SETUP
        when (flow.page) {
            GuidePage.SETUP -> headline.setText(R.string.guide_intro)
            GuidePage.TYPING -> showTyping()
            GuidePage.TOOLBAR -> {
                headline.setText(R.string.guide_toolbar)
                intro.setText(R.string.guide_toolbar_steps)
                practice = ToolbarPractice(illustration).also { it.show() }
                firstTitle.setText(R.string.guide_toolbar_choose)
                firstNote.setText(if (prefs.simpleLayoutEnabled) R.string.guide_toolbar_simple
                    else R.string.guide_toolbar_choose_body)
                secondTitle.setText(R.string.guide_toolbar_remove)
                secondNote.setText(R.string.guide_toolbar_remove_body)
            }
            GuidePage.SPACEBAR -> {
                headline.setText(R.string.guide_gestures)
                intro.setText(R.string.guide_gestures_body)
                examples.showSpacebar()
                firstTitle.setText(R.string.guide_swipe)
                firstNote.setText(R.string.guide_swipe_body)
                secondTitle.setText(R.string.guide_drag)
                secondNote.setText(R.string.guide_drag_body)
            }
            GuidePage.TOOLS -> {
                headline.setText(R.string.guide_tools)
                intro.setText(R.string.guide_tools_body)
                examples.showTools(offlineBuild)
                firstTitle.setText(R.string.guide_customize)
                firstNote.setText(R.string.guide_customize_body)
                secondTitle.setText(if (offlineBuild) R.string.guide_offline else R.string.guide_privacy)
                secondNote.setText(if (offlineBuild) R.string.settings_offline_note else R.string.guide_privacy_body)
            }
        }
        updateSetup()
    }

    private fun showTyping() = with(ui) {
        val mode = prefs.lastActiveMode
        examples.showTyping(mode)
        if (mode == InputMode.ENGLISH) {
            headline.setText(R.string.guide_type_en)
            intro.setText(R.string.guide_type_en_body)
            firstTitle.setText(R.string.guide_en_word)
            firstNote.setText(R.string.guide_en_word_body)
            secondTitle.setText(R.string.guide_en_next)
            secondNote.setText(R.string.guide_en_next_body)
        } else {
            val quick = mode == InputMode.QUICK
            headline.setText(R.string.guide_type)
            intro.text = if (quick) getString(R.string.guide_type_quick)
                else getString(R.string.guide_type_cj, mode.spaceLabel)
            firstTitle.setText(R.string.guide_predict)
            firstNote.setText(R.string.guide_predict_body)
            secondTitle.setText(if (quick) R.string.guide_quick_more else R.string.guide_typo)
            secondNote.setText(if (quick) R.string.guide_quick_more_body else R.string.guide_typo_body)
        }
    }

    private fun updateSetup() = with(ui) {
        if (flow.page == GuidePage.SETUP) {
            val state = keyboardSetup()
            intro.text = getString(R.string.guide_intro_body, getString(R.string.app_name))
            firstTitle.setText(if (state.enabled) R.string.settings_enabled else R.string.settings_enable)
            firstNote.text = getString(R.string.guide_setup_enable, getString(R.string.app_name))
            firstNote.isVisible = !state.enabled
            secondTitle.setText(if (state.ready) R.string.settings_selected else R.string.settings_select)
            secondNote.text = when {
                state.ready -> getString(R.string.guide_setup_done)
                !state.enabled -> getString(R.string.guide_setup_return)
                else -> getString(R.string.guide_setup_select, getString(R.string.app_name))
            }
            back.isVisible = !state.ready
            back.setText(R.string.guide_later)
            next.setText(when {
                !state.enabled -> R.string.settings_open_settings
                !state.selected -> R.string.settings_select_keyboard
                else -> R.string.guide_next
            })
        } else if (flow.last) {
            next.setText(if (!flow.toolbarOnly && keyboardSetup().ready) R.string.guide_try else R.string.guide_finish)
        }
    }

    companion object {
        internal const val TOOLBAR_ONLY = "toolbar_only"
        private const val INCLUDE_SETUP = "include_setup"
        private const val PAGE = "guide_page"
    }
}
