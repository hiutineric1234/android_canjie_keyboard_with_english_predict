package com.cangjievoice.ime.ime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.cangjievoice.ime.R
import com.cangjievoice.ime.prefs.KeyboardStyle

/** Shared by the keyboard and Settings previews. Insets are visual only. */
class KeyboardSkin(context: Context, private val style: KeyboardStyle) {
    private val density = context.resources.displayMetrics.density
    private data class Palette(val background: Int, val key: Int, val action: Int, val accent: Int)

    private val colors = when (style) {
        KeyboardStyle.CLASSIC -> Palette(R.color.kb_bg, R.color.key_normal_bg, R.color.key_action_bg, R.color.accent_blue)
        KeyboardStyle.JADE -> Palette(R.color.jade_background, R.color.jade_key, R.color.jade_action, R.color.jade_accent)
        KeyboardStyle.SAKURA -> Palette(R.color.sakura_background, R.color.sakura_key, R.color.sakura_action, R.color.sakura_accent)
        KeyboardStyle.AMBER -> Palette(R.color.amber_background, R.color.amber_key, R.color.amber_action, R.color.amber_accent)
    }
    val background = context.getColor(colors.background)
    private val normal = context.getColor(colors.key)
    private val action = context.getColor(colors.action)
    val accent = context.getColor(colors.accent)

    private val primary = context.getColor(R.color.text_primary)
    val hint = if (style == KeyboardStyle.CLASSIC) context.getColor(R.color.text_hint)
        else ColorUtils.blendARGB(normal, primary, 0.72f)
    val suggestionText = if (style == KeyboardStyle.CLASSIC) context.getColor(R.color.accent_soft_text)
        else primary

    fun applySuggestion(view: View) {
        if (style == KeyboardStyle.CLASSIC) {
            view.setBackgroundResource(R.drawable.bg_candidate_english)
        } else {
            view.background = GradientDrawable().apply {
                cornerRadius = density * 12
                setColor(action)
            }
        }
    }

    fun applyToKeyboard(root: View) {
        if (style == KeyboardStyle.CLASSIC) return
        root.setBackgroundColor(background)
        root.findViewById<android.widget.TextView>(R.id.tvComposing).let {
            applySuggestion(it)
            it.setTextColor(primary)
        }
        for (id in listOf(
            R.id.imeContent, R.id.topStripContainer, R.id.quickPunctBar, R.id.numpadCalcBar,
            R.id.toolsPanel, R.id.handwritingPanel, R.id.candidateGridOverlay, R.id.clipboardPanel, R.id.emojiPanel,
        )) root.findViewById<View>(id).setBackgroundColor(background)
    }

    fun applyKey(view: View, @DrawableRes key: Int) {
        if (style == KeyboardStyle.CLASSIC) {
            view.setBackgroundResource(key)
            return
        }
        val fill = when (key) {
            R.drawable.bg_key_normal -> normal
            R.drawable.bg_key_enter -> accent
            R.drawable.bg_key_action_active -> ColorUtils.blendARGB(action, accent, 0.25f)
            else -> action
        }
        val radius = when (style) {
            KeyboardStyle.JADE -> 18f
            KeyboardStyle.SAKURA -> 9f
            else -> 6f
        }
        fun shape(pressed: Boolean) = GradientDrawable().apply {
            cornerRadius = density * radius
            val tint = if (key == R.drawable.bg_key_enter) background else accent
            setColor(if (pressed) ColorUtils.blendARGB(fill, tint, 0.32f) else fill)
            if (style == KeyboardStyle.SAKURA && key != R.drawable.bg_key_enter) {
                setStroke(density.toInt().coerceAtLeast(1), ColorUtils.blendARGB(fill, accent, 0.42f))
            }
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(true))
            addState(intArrayOf(), shape(false))
        }
        val x = (2 * density).toInt()
        val y = (2.5f * density).toInt()
        view.background = InsetDrawable(states, x, y, x, y)
    }
}
