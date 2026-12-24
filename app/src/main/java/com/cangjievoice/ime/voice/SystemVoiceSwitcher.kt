package com.cangjievoice.ime.voice

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.view.inputmethod.InputMethodManager

object SystemVoiceSwitcher {

    /**
     * Switches directly to an enabled system Voice IME subtype (e.g. Google Voice Typing)
     * when available; otherwise opens Android's input method picker.
     */
    fun switchToVoiceIme(service: InputMethodService): Boolean {
        val imm = service.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return false

        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            imm.showInputMethodPicker()
            return false
        }
        val methods = imm.enabledInputMethodList
        for (imi in methods) {
            if (imi.packageName == service.packageName) continue
            for (i in 0 until imi.subtypeCount) {
                val subtype = imi.getSubtypeAt(i)
                if (subtype.mode.equals("voice", ignoreCase = true)) {
                    return try {
                        service.switchInputMethod(imi.id, subtype)
                        true
                    } catch (_: Exception) {
                        imm.showInputMethodPicker()
                        false
                    }
                }
            }
        }

        imm.showInputMethodPicker()
        return false
    }
}
