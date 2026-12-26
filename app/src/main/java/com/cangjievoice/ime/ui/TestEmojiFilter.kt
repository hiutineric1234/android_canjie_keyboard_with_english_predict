package com.cangjievoice.ime.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import com.cangjievoice.ime.emoji.EmojiAssets
import kotlin.math.ceil

/** Only attached to the settings test field. The underlying Editable retains the original Unicode. */
internal class TestEmojiFilter(
    private val assets: EmojiAssets,
    private val paint: Paint,
) : InputFilter {
    override fun filter(
        source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int,
    ): CharSequence? {
        var result: SpannableString? = null
        var pos = start
        while (pos < end) {
            val form = assets.previews.matchAt(source, pos, end)
            if (form == null) {
                pos += Character.charCount(Character.codePointAt(source, pos))
                continue
            }
            val glyph = assets.previews.fallbackFor(form)
            if (glyph != null && !paint.hasGlyph(form)) {
                if (result == null) result = SpannableString(source.subSequence(start, end))
                result.setSpan(
                    PreviewSpan(assets.previewFont, glyph), pos - start, pos - start + form.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            pos += form.length
        }
        return result
    }

    private class PreviewSpan(private val face: Typeface, private val glyph: String) : ReplacementSpan() {
        private fun font(paint: Paint) = Paint(paint).apply { typeface = face }

        override fun getSize(
            paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?,
        ): Int {
            if (fm != null) paint.getFontMetricsInt(fm)
            return ceil(font(paint).measureText(glyph)).toInt()
        }

        override fun draw(
            canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int,
            bottom: Int, paint: Paint,
        ) {
            canvas.drawText(glyph, x, y.toFloat(), font(paint))
        }
    }
}
