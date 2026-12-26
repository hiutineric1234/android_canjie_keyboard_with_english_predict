package com.cangjievoice.ime.ime

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.prefs.FunctionKey
import com.cangjievoice.ime.prefs.ToolbarTool

internal fun ToolbarTool.icon(history: Boolean): Int = when (this) {
    ToolbarTool.TRAD_SIMP -> 0
    ToolbarTool.HANDWRITING -> R.drawable.ic_draw
    ToolbarTool.NUMPAD -> R.drawable.ic_numpad
    ToolbarTool.EMOJI -> R.drawable.ic_emoji
    ToolbarTool.CLIPBOARD -> if (history) R.drawable.ic_clipboard else R.drawable.ic_paste
    ToolbarTool.SETTINGS -> R.drawable.ic_settings
}

/** A rendering snapshot, with no editor or clipboard contents. */
data class FunctionKeyFace(
    val key: FunctionKey,
    val label: String,
    val icon: Int,
    val badge: String,
) {
    companion object {
        fun of(key: FunctionKey, history: Boolean, simplified: Boolean): FunctionKeyFace {
            val label = if (key == FunctionKey.CLIPBOARD && !history) "直接貼上" else key.label
            val icon = when (key) {
                FunctionKey.ALL -> R.drawable.ic_function
                FunctionKey.VOICE -> R.drawable.ic_mic
                else -> key.tool?.icon(history) ?: 0
            }
            val badge = when (key) {
                FunctionKey.CLIPBOARD -> if (history) "" else "貼上"
                FunctionKey.LANGUAGE -> "中/英"
                FunctionKey.TRAD_SIMP -> if (simplified) "簡" else "繁"
                else -> ""
            }
            return FunctionKeyFace(key, label, icon, badge)
        }
    }
}

/** The normal folder retains drag-and-drop. The other two pages are independent of pin order. */
internal class ToolGrid(root: View, private val skin: KeyboardSkin) {
    enum class Page { FOLDER, ALL, ASSIGN }
    private val container = root.findViewById<LinearLayout>(R.id.toolsFolderGrid)
    private val title = root.findViewById<TextView>(R.id.tvToolsTitle)
    private val hint = root.findViewById<TextView>(R.id.tvToolsHint)
    private val context = root.context
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()

    var page = Page.FOLDER
        private set

    fun render(
        target: Page,
        faces: List<FunctionKeyFace>,
        selected: FunctionKey,
        active: (ToolbarTool) -> Boolean,
        description: (ToolbarTool) -> String,
        bind: (View, FunctionKeyFace) -> Unit,
    ) {
        page = target
        val folder = target == Page.FOLDER
        val assigning = target == Page.ASSIGN
        title.text = when (target) {
            Page.FOLDER -> "工具箱"
            Page.ALL -> "全部工具"
            Page.ASSIGN -> "自訂功能鍵"
        }
        hint.text = when (target) {
            Page.FOLDER -> "長按拖曳到工具列或排序"
            Page.ALL -> "長按工具設為功能鍵"
            Page.ASSIGN -> "點選工具設為功能鍵"
        }
        container.removeAllViews()
        if (faces.isEmpty()) {
            if (folder) container.addView(label("所有工具已移至工具列\n長按工具列圖示並拖回此處可還原", 13f).apply {
                maxLines = 2
            }, MATCH_PARENT, MATCH_PARENT)
            return
        }
        val rows = maxOf(2, (faces.size + 2) / 3)
        val margin = dp(if (rows == 3) 3 else 4)
        for (r in 0 until rows) {
            val row = LinearLayout(context)
            container.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            for (c in 0..2) {
                val params = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                    setMargins(margin, margin, margin, margin)
                }
                val face = faces.getOrNull(r * 3 + c)
                if (face == null) {
                    row.addView(View(context), params)
                    continue
                }
                val tool = face.key.tool
                val highlighted = if (assigning) face.key == selected else tool?.let(active) == true
                val configure = target == Page.ALL && face.key == FunctionKey.ALL
                val text = if (configure) "自訂功能鍵" else face.label
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isFocusable = true
                    isSelected = highlighted
                    contentDescription = text
                    skin.applyCard(this, highlighted)
                    setPadding(dp(4), dp(4), dp(4), dp(5))
                }
                val tint = if (highlighted) skin.accent else context.getColor(R.color.text_primary)
                val symbol = if (face.icon != 0) {
                    ImageView(context).apply {
                        setImageResource(face.icon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setColorFilter(tint)
                        setPadding(0, dp(3), 0, dp(3))
                    }
                } else {
                    label(if (face.key == FunctionKey.TRAD_SIMP) "繁 / 簡" else face.badge, 17f).apply {
                        setTextColor(tint)
                    }
                }
                tile.addView(symbol, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                val caption = if (highlighted && assigning) "✓ $text" else text
                tile.addView(label(caption, 12.5f), MATCH_PARENT, WRAP_CONTENT)
                if (folder && tool != null) {
                    tile.addView(label(description(tool), 10.5f).apply {
                        setTextColor(context.getColor(R.color.text_secondary))
                    }, MATCH_PARENT, WRAP_CONTENT)
                }
                bind(tile, face)
                row.addView(tile, params)
            }
        }
    }

    private fun label(value: String, size: Float) = TextView(context).apply {
        text = value
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        textSize = size
        setTextColor(context.getColor(R.color.text_primary))
        if (size >= 12f) setTypeface(null, Typeface.BOLD)
    }
}
