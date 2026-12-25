package com.cangjievoice.ime.ime

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.cangjievoice.ime.R
import com.cangjievoice.ime.prefs.KeyboardStyle

/** Shared by the keyboard and Settings previews. Insets are visual only. */
class KeyboardSkin(context: Context, private val style: KeyboardStyle, roundedFontEnabled: Boolean = true) {
    val typeface: Typeface = if (roundedFontEnabled) {
        ResourcesCompat.getFont(context, R.font.huninn) ?: Typeface.DEFAULT
    } else Typeface.DEFAULT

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
    val hint = ColorUtils.blendARGB(normal, primary, 0.68f)
    val suggestionText = if (style == KeyboardStyle.CLASSIC) context.getColor(R.color.accent_soft_text)
        else primary
    val onAccent: Int = if (style == KeyboardStyle.CLASSIC) {
        context.getColor(R.color.chip_active_text)
    } else if (ColorUtils.calculateLuminance(accent) > 0.45) {
        context.getColor(android.R.color.black)
    } else {
        context.getColor(android.R.color.white)
    }

    private fun styleRadiusDp(): Float = when (style) {
        KeyboardStyle.JADE -> 18f
        KeyboardStyle.SAKURA -> 9f
        else -> 6f
    }

    fun applyCard(view: View, highlighted: Boolean = false) {
        if (style == KeyboardStyle.CLASSIC) {
            view.setBackgroundResource(if (highlighted) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card)
            return
        }
        view.background = GradientDrawable().apply {
            cornerRadius = density * styleRadiusDp()
            setColor(
                when {
                    highlighted -> ColorUtils.blendARGB(action, accent, 0.22f)
                    style == KeyboardStyle.AMBER -> ColorUtils.blendARGB(background, action, 0.45f)
                    else -> normal
                }
            )
            when {
                highlighted -> setStroke((1.5f * density).toInt().coerceAtLeast(1), accent)
                style == KeyboardStyle.SAKURA -> setStroke(
                    density.toInt().coerceAtLeast(1),
                    ColorUtils.blendARGB(normal, accent, 0.42f),
                )
            }
        }
    }

    fun applyChip(view: android.widget.TextView, active: Boolean) {
        if (style == KeyboardStyle.CLASSIC) {
            view.setBackgroundResource(if (active) R.drawable.bg_toolbar_chip_active else R.drawable.bg_toolbar_chip)
            view.setTextColor(view.context.getColor(if (active) R.color.chip_active_text else R.color.chip_text))
            return
        }
        view.background = GradientDrawable().apply {
            cornerRadius = density * styleRadiusDp().coerceAtMost(13f)
            setColor(if (active) accent else action)
        }
        view.setTextColor(if (active) onAccent else primary)
    }

    fun applyHandwriting(root: View) {
        root.findViewById<View>(R.id.handwritingCanvasContainer)?.let { applyCard(it, highlighted = false) }
        root.findViewById<com.cangjievoice.ime.handwriting.HandwritingCanvasView>(R.id.handwritingCanvas)
            ?.applyStyle(primary, ColorUtils.blendARGB(normal, accent, 0.35f))
        root.findViewById<View>(R.id.lookupBoxContainer)?.let { applyCard(it, highlighted = false) }
        root.findViewById<android.widget.TextView>(R.id.tvLookupBadge)?.let { applyChip(it, active = false) }
        root.findViewById<android.widget.TextView>(R.id.btnHandwritingRetry)?.let { applyChip(it, active = true) }
        for (id in listOf(R.id.btnHwClear, R.id.btnHwComma, R.id.btnHwPeriod, R.id.btnHwBackspace)) {
            root.findViewById<View>(id)?.let { applyKey(it, R.drawable.bg_key_action) }
        }
        root.findViewById<View>(R.id.btnHwSpace)?.let { applyKey(it, R.drawable.bg_key_space) }
        root.findViewById<android.widget.ImageButton>(R.id.btnHwEnter)?.let {
            applyKey(it, R.drawable.bg_key_enter)
            it.setColorFilter(onAccent)
        }
    }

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
        for (id in intArrayOf(R.id.tvComposing, R.id.keyPreviewBubble, R.id.tvLookupBadge,
                R.id.tvVoiceStatus, R.id.tvLookupInput, R.id.btnHwSpace, R.id.tvCalcPreview)) {
            root.findViewById<android.widget.TextView>(id)?.typeface = typeface
        }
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
        applyHandwriting(root)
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
        val radius = styleRadiusDp()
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
