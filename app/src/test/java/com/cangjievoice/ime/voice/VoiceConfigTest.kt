package com.cangjievoice.ime.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceConfigTest {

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
