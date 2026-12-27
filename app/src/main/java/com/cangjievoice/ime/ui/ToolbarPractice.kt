package com.cangjievoice.ime.ui

import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.widget.LinearLayout
import androidx.core.view.isInvisible
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.ToolbarPracticeBinding
import kotlin.math.hypot

/** Local practice only. No editor, drag payload, or keyboard preferences are involved. */
internal class ToolbarPractice(private val host: LinearLayout) {
    private enum class Phase { READY, WAITING, MOVING, EXAMPLE, PLACED }
    private var phase = Phase.READY
    private var panel: ToolbarPracticeBinding? = null
    private var startX = 0f
    private var startY = 0f
    private val origin = IntArray(2)
    private val density = host.resources.displayMetrics.density
    private val lift = Runnable {
        val ui = panel ?: return@Runnable
        if (phase == Phase.WAITING && ui.tool.isShown) {
            phase = Phase.MOVING
            ui.tool.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            ui.tool.scaleX = 1.06f
            ui.tool.scaleY = 1.06f
            ui.tool.translationY = -6 * density
            ui.message.setText(R.string.practice_move)
        }
    }

    fun show() {
        close()
        host.removeAllViews()
        host.contentDescription = null
        host.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        host.background = GradientDrawable().apply {
            setColor(host.context.getColor(R.color.kb_bg))
            cornerRadius = 16 * density
        }
        val pad = (10 * density).toInt()
        host.setPadding(pad, pad / 2, pad, pad)
        val ui = ToolbarPracticeBinding.inflate(LayoutInflater.from(host.context), host, true)
        panel = ui
        ui.demo.setOnClickListener { ui.demonstrate() }
        ui.retry.setOnClickListener { ui.reset() }
        ui.tool.setOnClickListener { ui.reset(R.string.practice_short) }
        ui.tool.setOnTouchListener { view, event -> ui.touch(event) { view.performClick() } }
        ui.reset()
    }

    fun close() {
        val ui = panel ?: return
        // The activity owns cleanup. On recreation the panel starts out detached.
        panel = null
        ui.tool.removeCallbacks(lift)
        ui.tool.animate().cancel()
        host.requestDisallowInterceptTouchEvent(false)
        host.removeView(ui.root)
    }

    private fun ToolbarPracticeBinding.reset(note: Int = R.string.practice_hold) {
        phase = Phase.READY
        tool.removeCallbacks(lift)
        host.requestDisallowInterceptTouchEvent(false)
        tool.isPressed = false
        tool.translationX = 0f
        tool.translationY = 0f
        tool.scaleX = 1f
        tool.scaleY = 1f
        tool.isClickable = true
        demo.isEnabled = true
        toolbarLabel.isInvisible = false
        target.isInvisible = false
        retry.isInvisible = true
        message.setText(note)
    }

    // Mirror the regular keyboard's hold time and movement tolerance.
    private inline fun ToolbarPracticeBinding.touch(event: MotionEvent, click: () -> Unit): Boolean {
        if (phase == Phase.EXAMPLE || phase == Phase.PLACED) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                phase = Phase.WAITING
                demo.isEnabled = false
                tool.isPressed = true
                startX = event.rawX
                startY = event.rawY
                stage.getLocationOnScreen(origin)
                host.requestDisallowInterceptTouchEvent(true)
                tool.postDelayed(lift, 320L)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val dx = event.rawX - startX
                val dy = event.rawY - startY
                val up = event.actionMasked == MotionEvent.ACTION_UP
                if (phase == Phase.WAITING) {
                    if (hypot(dx, dy) > 18 * density) reset(R.string.practice_short)
                    else if (up) click()
                } else if (phase == Phase.MOVING) {
                    tool.translationX = dx.coerceIn(-tool.left.toFloat(), (stage.width - tool.right).toFloat())
                    tool.translationY = (dy - 6 * density).coerceIn(-tool.top.toFloat(), 0f)
                    val hit = event.rawX - origin[0] in 0f..stage.width.toFloat() &&
                        event.rawY - origin[1] in (-12 * density)..(toolbar.height + 12 * density)
                    if (up) {
                        if (hit) place() else reset(R.string.practice_missed)
                    } else if (hit != target.isInvisible) {
                        target.isInvisible = hit
                        message.setText(if (hit) R.string.practice_release else R.string.practice_move)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> reset()
        }
        return true
    }

    private val ToolbarPracticeBinding.dockX get() = stage.width - tool.right - 10 * density
    private val ToolbarPracticeBinding.dockY get() = (toolbar.height - tool.height) / 2f - tool.top

    private fun ToolbarPracticeBinding.place() {
        val example = phase == Phase.EXAMPLE
        phase = Phase.PLACED
        host.requestDisallowInterceptTouchEvent(false)
        tool.isPressed = false
        tool.isClickable = false
        tool.scaleX = 1f
        tool.scaleY = 1f
        tool.translationX = dockX
        tool.translationY = dockY
        toolbarLabel.isInvisible = tool.x < toolbarLabel.right + 4 * density
        target.isInvisible = true
        demo.isEnabled = true
        message.setText(if (example) R.string.practice_example else R.string.practice_success)
        retry.setText(if (example) R.string.practice_your_turn else R.string.practice_retry)
        retry.isInvisible = false
    }

    private fun ToolbarPracticeBinding.demonstrate() {
        reset()
        phase = Phase.EXAMPLE
        demo.isEnabled = false
        tool.isClickable = false
        tool.isPressed = true
        message.setText(R.string.practice_demo_hold)
        tool.animate().scaleX(1.06f).scaleY(1.06f).setDuration(700).withEndAction {
            if (panel !== this) return@withEndAction
            target.isInvisible = true
            message.setText(R.string.practice_demo_drag)
            tool.animate().translationX(dockX).translationY(dockY).setDuration(1200)
                .withEndAction { if (panel === this) place() }.start()
        }.start()
    }
}
