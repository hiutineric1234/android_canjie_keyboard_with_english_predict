package com.cangjievoice.ime.emoji

import com.cangjievoice.ime.engine.CangjieRadicals
import com.cangjievoice.ime.engine.InputMode

/** The emoji search editor is deliberately independent of the host InputConnection. */
internal class EmojiSearch {
    var text = ""
        private set
    var code = ""
        private set
    var chinese = false
        private set
    val display get() = text + CangjieRadicals.codeToRadicals(code)

    fun toggleLanguage() {
        chinese = !chinese
        code = ""
    }

    fun type(letter: Char, mode: InputMode) {
        if (letter !in 'a'..'z' || text.length >= LIMIT) return
        if (!chinese) text += letter
        else if (code.length < (if (mode == InputMode.QUICK) 2 else 5)) code += letter
    }

    fun accept(candidate: String?) {
        if (chinese && code.isNotEmpty() && !candidate.isNullOrBlank()) {
            if (text.length + candidate.length <= LIMIT) text += candidate
            code = ""
        } else if (!chinese && text.isNotEmpty() && !text.endsWith(' ') && text.length < LIMIT) {
            text += " "
        }
    }

    fun delete() {
        if (code.isNotEmpty()) code = code.dropLast(1)
        else if (text.isNotEmpty()) text = text.substring(0, text.offsetByCodePoints(text.length, -1))
    }

    fun clear() {
        text = ""
        code = ""
    }

    private companion object {
        const val LIMIT = 36
    }
}
