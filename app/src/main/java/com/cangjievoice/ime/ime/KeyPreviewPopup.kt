package com.cangjievoice.ime.ime

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * Zero-IPC in-layout key press preview bubble.
 * Positions a single reusable overlay [TextView] inside [rootContainer] using pure integer math
 * instead of spawning a WindowManager PopupWindow (eliminates frame drops during fast typing).
 */
class KeyPreviewPopup(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val bubbleWidth = (52 * density).toInt()
    private val bubbleHeight = (54 * density).toInt()
    private val verticalGap = (6 * density).toInt()
    private val edgePad = (2 * density).toInt()

    private var rootContainer: ViewGroup? = null
    private var bubbleView: TextView? = null

    fun attach(root: ViewGroup, bubble: TextView) {
        rootContainer = root
        bubbleView = bubble
        bubble.visibility = View.GONE
    }

    fun show(anchor: View, label: String) {
        val root = rootContainer ?: return
        val bubble = bubbleView ?: return
        if (label.isEmpty() || root.width <= 0) return

        var offsetX = 0
        var offsetY = 0
        var cur: View? = anchor
        while (cur != null && cur !== root) {
            offsetX += cur.left
            offsetY += cur.top
            val p = cur.parent
            cur = if (p is View) p else null
        }

        val maxX = (root.width - bubbleWidth - edgePad).coerceAtLeast(edgePad)
        val targetX = (offsetX + (anchor.width - bubbleWidth) / 2).coerceIn(edgePad, maxX)
        val targetY = (offsetY - bubbleHeight - verticalGap).coerceAtLeast(edgePad)

        bubble.text = label
        bubble.textSize = if (label.length >= 2) 19f else 26f
        bubble.translationX = targetX.toFloat()
        bubble.translationY = targetY.toFloat()
        if (bubble.visibility != View.VISIBLE) {
            bubble.visibility = View.VISIBLE
        }
    }

    fun dismiss() {
        val bubble = bubbleView ?: return
        if (bubble.visibility != View.GONE) {
            bubble.visibility = View.GONE
        }
    }
}
