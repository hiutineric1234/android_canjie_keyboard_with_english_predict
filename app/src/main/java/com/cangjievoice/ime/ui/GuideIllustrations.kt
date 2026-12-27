package com.cangjievoice.ime.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.widget.TextViewCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.ime.KeyboardSkin
import com.cangjievoice.ime.ime.icon
import com.cangjievoice.ime.prefs.KeyboardStyle
import com.cangjievoice.ime.prefs.ToolbarTool
import kotlin.math.roundToInt

/** Static examples with one accessible description per diagram, independent of any editor. */
internal class GuideIllustrations(private val host: LinearLayout) {
    private val context = host.context
    private val skin = KeyboardSkin(context, KeyboardStyle.CLASSIC)
    private val primary = context.getColor(R.color.text_primary)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private fun reset(description: String) {
        host.removeAllViews()
        host.background = GradientDrawable().apply {
            setColor(skin.background)
            cornerRadius = dp(16).toFloat()
        }
        host.setPadding(dp(8), dp(12), dp(8), dp(12))
        host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        host.contentDescription = description
    }

    private fun row(height: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        host.addView(this, MATCH_PARENT, dp(height))
    }

    private fun LinearLayout.tile(accent: Boolean = false) = LinearLayout(context).also { tile ->
        tile.orientation = LinearLayout.VERTICAL
        tile.gravity = Gravity.CENTER
        tile.setBackgroundResource(if (accent) R.drawable.bg_key_enter else R.drawable.bg_key_normal)
        addView(tile, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
    }

    private fun label(value: String, size: Int, color: Int = primary) = AppCompatTextView(context).apply {
        text = value
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        setTypeface(skin.typeface, Typeface.BOLD)
        setTextColor(color)
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            this, 9, size, 1, TypedValue.COMPLEX_UNIT_DIP,
        )
    }

    private fun LinearLayout.arrow(right: Boolean) {
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(skin.accent)
            if (right) rotation = 180f
        }, dp(32), dp(24))
    }

    fun showTyping(mode: InputMode) {
        val code = if (mode == InputMode.QUICK) "OF" else "ONF"
        val english = mode == InputMode.ENGLISH
        reset(if (english) context.getString(R.string.settings_try_english)
            else context.getString(R.string.guide_keys_description, code.toList().joinToString(" ")))
        with(row(72)) {
            if (english) {
                tile().addView(label("simlar", 19), MATCH_PARENT, dp(32))
            } else {
                for (key in code) {
                    val cap = tile()
                    cap.addView(label(CangjieRadicals.radicalFor(key).toString(), 24), MATCH_PARENT, dp(32))
                    cap.addView(label(key.toString(), 13, skin.hint), MATCH_PARENT, dp(20))
                }
            }
            arrow(right = true)
            val output = if (english) "similar" else "你"
            tile(accent = true).addView(label(output, if (english) 19 else 26, skin.onAccent), MATCH_PARENT, dp(36))
        }
    }

    fun showSpacebar() {
        reset(context.getString(R.string.spacebar_gesture_description))
        with(row(32)) {
            addView(label("你", 21), dp(28), MATCH_PARENT)
            addView(View(context).apply { setBackgroundColor(skin.accent) }, dp(2), dp(23))
            addView(label("好", 21), dp(28), MATCH_PARENT)
        }
        with(row(50)) {
            arrow(right = false)
            val space = label(context.getString(R.string.guide_spacebar_label), 16)
            space.setBackgroundResource(R.drawable.bg_key_space)
            addView(space, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            arrow(right = true)
        }
    }

    fun showTools(offline: Boolean) {
        val tools = listOf(ToolbarTool.EMOJI, ToolbarTool.CURRENCY,
            if (offline) ToolbarTool.DATE_TIME else ToolbarTool.HANDWRITING)
        val toolbox = context.getString(R.string.guide_toolbox_label)
        reset(context.getString(R.string.guide_toolbox_description, tools.joinToString("、") { it.label }))
        val strip = row(72)
        fun show(icon: Int, title: String, selected: Boolean) {
            val color = if (selected) skin.onAccent else primary
            val cap = strip.tile(selected)
            cap.addView(ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(color)
            }, dp(26), dp(30))
            cap.addView(label(title, 13, color), MATCH_PARENT, dp(22))
        }
        show(R.drawable.ic_apps, toolbox, true)
        for (tool in tools) show(tool.icon(history = false), tool.label, false)
    }
}
