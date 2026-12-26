package com.cangjievoice.ime.ime

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.cangjievoice.ime.R

/** Hosts Android's remote views. Only the framework and autofill provider handle the credentials. */
internal class InlineAutofillController(
    private val service: InputMethodService,
    private val changed: () -> Unit,
    private val canDisplay: () -> Boolean,
) {
    private var container: LinearLayout? = null
    private var generation = 0L
    val visible: Boolean get() = (container?.childCount ?: 0) > 0

    fun attach(row: LinearLayout) {
        clear()
        container = row
    }

    fun clear() {
        generation++
        container?.removeAllViews()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun request(isDark: Boolean): InlineSuggestionsRequest {
        val density = service.resources.displayMetrics.density
        val minHeight = (30 * density).toInt()
        val maxHeight = (38 * density).toInt()
        val minWidth = (48 * density).toInt()
        val maxWidth = service.resources.displayMetrics.widthPixels.coerceAtLeast(minWidth)

        val textPrimary = if (isDark) 0xFFF1F3F5.toInt() else 0xFF1F2329.toInt()
        val textSecondary = if (isDark) 0xFFB0B7C3.toInt() else 0xFF5F6672.toInt()

        val styles = UiVersions.newStylesBuilder()
            .addStyle(
                InlineSuggestionUi.newStyleBuilder()
                    .setTitleStyle(
                        TextViewStyle.Builder()
                            .setTextColor(textPrimary)
                            .setTextSize(12.5f)
                            .build()
                    )
                    .setSubtitleStyle(
                        TextViewStyle.Builder()
                            .setTextColor(textSecondary)
                            .setTextSize(11f)
                            .build()
                    )
                    .build()
            )
            .build()

        val spec = InlinePresentationSpec.Builder(
            Size(minWidth, minHeight),
            Size(maxWidth, maxHeight)
        )
            .setStyle(styles)
            .build()

        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(MAX_SUGGESTIONS)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun show(response: InlineSuggestionsResponse, isDark: Boolean): Boolean {
        val row = container ?: return false
        clear()
        changed()
        val suggestions = response.inlineSuggestions
        if (suggestions.isEmpty()) return false

        val requestGeneration = generation
        val density = service.resources.displayMetrics.density
        val maxHeight = (38 * density).toInt()
        val sideMargin = (3 * density).toInt()

        for ((index, suggestion) in suggestions.take(MAX_SUGGESTIONS).withIndex()) {
            suggestion.inflate(
                service,
                Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                service.mainExecutor
            ) { contentView ->
                if (generation != requestGeneration || contentView == null || !canDisplay()) return@inflate
                contentView.isZOrderedOnTop = true
                val existingLp = contentView.layoutParams
                val chipW = existingLp?.width?.takeIf { it > 0 } ?: ViewGroup.LayoutParams.WRAP_CONTENT
                val chipH = existingLp?.height?.takeIf { it > 0 } ?: maxHeight
                val host = FrameLayout(row.context).apply {
                    tag = index
                    setBackgroundResource(if (isDark) R.drawable.bg_autofill_chip_dark else R.drawable.bg_autofill_chip_light)
                    val pad = (10 * density).toInt()
                    setPadding(pad, 0, pad, 0)
                    addView(contentView, FrameLayout.LayoutParams(chipW, chipH, Gravity.CENTER))
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, maxHeight).apply {
                    marginStart = sideMargin
                    marginEnd = sideMargin
                }
                // Inflation callbacks can arrive out of order. Keep the provider's ranking.
                val position = (0 until row.childCount).firstOrNull {
                    (row.getChildAt(it).tag as Int) > index
                } ?: row.childCount
                row.addView(host, position, lp)
                changed()
            }
        }
        return true
    }

    private companion object {
        const val MAX_SUGGESTIONS = 12
    }
}
