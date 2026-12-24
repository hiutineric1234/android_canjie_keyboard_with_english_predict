package com.cangjievoice.ime.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class VoiceConfigTest {
    @Test
    fun unsupportedFeaturesGetOnlyOneBasicRetry() {
        for (error in listOf(SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
            assertTrue(VoiceConfig.retryBasic(error, false))
            assertFalse(VoiceConfig.retryBasic(error, true))
        }
        assertFalse(VoiceConfig.retryBasic(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, false))
        assertFalse(VoiceConfig.retryBasic(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, false))
    }


    @Test
    fun cantoneseSwitchesWithEnglish() {
        assertEquals(
            listOf("yue-Hant-HK", "en-US"),
            VoiceConfig.allowedSwitchLanguages("yue-Hant-HK", "zh-TW"),
        )
    }

    @Test
    fun mandarinSwitchesWithEnglish() {
        assertEquals(
            listOf("zh-TW", "en-US"),
            VoiceConfig.allowedSwitchLanguages("zh-TW", "yue-Hant-HK"),
        )
    }

    @Test
    fun englishSwitchesWithFallbackChinese() {
        assertEquals(
            listOf("en-US", "yue-Hant-HK"),
            VoiceConfig.allowedSwitchLanguages("en-US", "yue-Hant-HK"),
        )
        assertEquals(
            listOf("en-US", "zh-TW"),
            VoiceConfig.allowedSwitchLanguages("en-US", "zh-TW"),
        )
    }
}
