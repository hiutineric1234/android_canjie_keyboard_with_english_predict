package com.cangjievoice.ime.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

internal enum class InputPrivacy {
    NORMAL, PRIVATE, PASSWORD;

    companion object {
        fun classify(type: Int, options: Int): InputPrivacy {
            val variation = type and InputType.TYPE_MASK_VARIATION
            val password = when (type and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> when (variation) {
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> true
                    else -> false
                }
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> false
                // Flags alone do not establish that the editor is safe for history or previews.
                else -> return PRIVATE
            }
            return when {
                password -> PASSWORD
                options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 -> PRIVATE
                else -> NORMAL
            }
        }
    }
}
