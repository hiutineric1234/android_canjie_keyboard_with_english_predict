package com.cangjievoice.ime.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorPolicyTest {
    @Test fun smartInputOnlyRunsInOrdinaryProse() {
        val normal = InputType.TYPE_CLASS_TEXT
        assertTrue(EditorPolicy(normal, 0).allowSmartInput)
        assertTrue(EditorPolicy(normal or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, 0).allowSmartInput)
        for (type in listOf(0, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            normal or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            normal or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            normal or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            normal or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            normal or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            normal or InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            normal or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
            normal or InputType.TYPE_TEXT_VARIATION_URI,
            normal or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            assertFalse(EditorPolicy(type, 0).allowSmartInput)
        }
        assertFalse(EditorPolicy(normal, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING).allowSmartInput)
        assertFalse(EditorPolicy(normal, 0, deviceLocked = true).allowSmartInput)
    }

    @Test fun lockedQuickReplyDisablesPrivateDataWithoutBlockingLocalConversion() {
        for (type in listOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            val locked = EditorPolicy(type, 0, deviceLocked = true)
            assertTrue(locked.privacy == InputPrivacy.PRIVATE)
            assertFalse(locked.allowPersonal)
            assertFalse(locked.prose)
            assertTrue(locked.directTyping(chinese = false))
            assertFalse(locked.directTyping(chinese = true))
            assertTrue(EditorPolicy(type, 0, deviceLocked = false).allowPersonal)
        }
    }

    @Test fun lockedPasswordAndPinStillBypassComposition() {
        for (type in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            val locked = EditorPolicy(type, 0, deviceLocked = true)
            assertTrue(locked.privacy == InputPrivacy.PASSWORD)
            assertTrue(locked.directTyping(chinese = true))
            assertFalse(locked.allowPersonal)
        }
    }

    @Test fun personalSuggestionsOnlyInOrdinaryTextOrEmailFields() {
        val ordinary = InputType.TYPE_CLASS_TEXT
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_NORMAL)) {
            val field = ordinary or variation
            assertTrue(EditorPolicy(field, 0).allowPersonal)
            assertFalse(EditorPolicy(field, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING).allowPersonal)
            assertFalse(EditorPolicy(field or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0).allowPersonal)
        }
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            ordinary or InputType.TYPE_TEXT_VARIATION_URI, ordinary or InputType.TYPE_TEXT_VARIATION_FILTER,
            ordinary or InputType.TYPE_TEXT_VARIATION_PASSWORD, ordinary or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            ordinary or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) {
            assertFalse(EditorPolicy(type, 0).allowPersonal)
        }
    }

    private val text = InputType.TYPE_CLASS_TEXT

    @Test fun ordinaryTextSupportsPredictionsAndConversion() {
        val policy = EditorPolicy(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0)
        assertTrue(policy.prose)
        assertFalse(policy.directTyping(chinese = false))
        assertFalse(policy.directTyping(chinese = true))
    }

    @Test fun privateEditorsSuppressEnglishButRetainCangjieConversion() {
        for (policy in listOf(
            EditorPolicy(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING),
            EditorPolicy(text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0),
            EditorPolicy(text or InputType.TYPE_TEXT_VARIATION_FILTER, 0),
            EditorPolicy(InputType.TYPE_NULL, 0),
        )) {
            assertFalse(policy.prose)
            assertTrue(policy.directTyping(chinese = false))
            assertFalse(policy.directTyping(chinese = true))
        }
    }

    @Test fun addressFieldsSkipCorrectionsAndSentenceShortcuts() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI)) {
            val policy = EditorPolicy(text or variation, 0)
            assertTrue(policy.address)
            assertFalse(policy.numeric)
            assertFalse(policy.prose)
            assertTrue(policy.directTyping(chinese = false))
        }
    }

    @Test fun passwordsAndPinsAlwaysBypassComposition() {
        val pin = EditorPolicy(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0)
        assertTrue(pin.numeric)
        assertFalse(pin.address)
        for (policy in listOf(pin, EditorPolicy(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0))) {
            assertTrue(policy.directTyping(chinese = true))
            assertTrue(policy.directTyping(chinese = false))
            assertFalse(policy.prose)
        }
    }
}
