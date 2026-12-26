package com.cangjievoice.ime.handwriting

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.cangjievoice.ime.R
import com.google.mlkit.vision.digitalink.recognition.Ink

/**
 * Smooth multi-stroke handwriting pad that builds Google ML Kit [Ink] objects
 * and fires [onInkReady] shortly after the user lifts their finger.
 */
class HandwritingCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var revision = 0L
        private set
    var onStrokeStarted: (() -> Unit)? = null
    var onInkReady: ((Ink) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.divider_subtle)
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 6f * density), 0f)
    }

    private val displayPath = Path()
    private var inkBuilder: Ink.Builder = Ink.builder()
    private var currentStrokeBuilder: Ink.Stroke.Builder? = null
    private var strokeCount = 0

    private val recognizeRunnable = Runnable {
        if (strokeCount > 0) {
            onInkReady?.invoke(inkBuilder.build())
        }
    }

    fun hasStrokes(): Boolean = strokeCount > 0 || currentStrokeBuilder != null

    /** Ink may have been entered before the recognition model finished loading. */
    fun retryPendingInk() {
        if (currentStrokeBuilder != null || strokeCount == 0) return
        mainHandler.removeCallbacks(recognizeRunnable)
        mainHandler.post(recognizeRunnable)
    }

    fun applyStyle(strokeColor: Int, guideColor: Int) {
        strokePaint.color = strokeColor
        guidePaint.color = guideColor
        invalidate()
    }

    fun clear() {
        revision++
        mainHandler.removeCallbacks(recognizeRunnable)
        displayPath.reset()
        inkBuilder = Ink.builder()
        currentStrokeBuilder = null
        strokeCount = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w > 0f && h > 0f) {
            canvas.drawLine(w * 0.08f, h * 0.5f, w * 0.92f, h * 0.5f, guidePaint)
            canvas.drawLine(w * 0.5f, h * 0.12f, w * 0.5f, h * 0.88f, guidePaint)
        }
        canvas.drawPath(displayPath, strokePaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val t = System.currentTimeMillis()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                revision++
                onStrokeStarted?.invoke()
                parent?.requestDisallowInterceptTouchEvent(true)
                mainHandler.removeCallbacks(recognizeRunnable)
                displayPath.moveTo(x, y)
                currentStrokeBuilder = Ink.Stroke.builder().apply {
                    addPoint(Ink.Point.create(x, y, t))
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                displayPath.lineTo(x, y)
                currentStrokeBuilder?.addPoint(Ink.Point.create(x, y, t))
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                displayPath.lineTo(x, y)
                currentStrokeBuilder?.let { sb ->
                    sb.addPoint(Ink.Point.create(x, y, t))
                    inkBuilder.addStroke(sb.build())
                    strokeCount++
                }
                currentStrokeBuilder = null
                invalidate()
                mainHandler.removeCallbacks(recognizeRunnable)
                mainHandler.postDelayed(recognizeRunnable, RECOGNIZE_DEBOUNCE_MS)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                // A partial stroke must never be displayed as part of another character.
                clear()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        private const val RECOGNIZE_DEBOUNCE_MS = 220L
    }
}
