package com.cangjievoice.ime.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class InputPrivacyTest {
    @Test
    fun passwordOverridesOtherFlags() {
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) {
            val type = InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            assertEquals(InputPrivacy.PASSWORD, InputPrivacy.classify(type, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        }
    }

    @Test
    fun pinAndUriHaveDifferentClassesDespiteSameVariation() {
        val pin = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val uri = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        assertEquals(InputPrivacy.PASSWORD, InputPrivacy.classify(pin, 0))
        assertEquals(InputPrivacy.NORMAL, InputPrivacy.classify(uri, 0))
    }

    @Test
    fun privateEditorRequestsAndOrdinaryFields() {
        val text = InputType.TYPE_CLASS_TEXT
        assertEquals(InputPrivacy.PRIVATE, InputPrivacy.classify(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertEquals(InputPrivacy.PRIVATE, InputPrivacy.classify(text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0))
        assertEquals(InputPrivacy.PRIVATE, InputPrivacy.classify(InputType.TYPE_NULL, 0))
        assertEquals(InputPrivacy.NORMAL, InputPrivacy.classify(text, 0))
    }
}
