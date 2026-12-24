package com.cangjievoice.ime.voice

import android.speech.SpeechRecognizer
import com.cangjievoice.ime.engine.InputMode

enum class VoiceLanguage(
    val tag: String,
    val label: String,
) {
    AUTO("auto", "自動"),
    CANTONESE_HK("yue-Hant-HK", "廣東話"),
    MANDARIN_TW("zh-TW", "繁體中文"),
    ENGLISH_US("en-US", "English");

    fun resolveLocale(mode: InputMode, defaultChineseVoice: VoiceLanguage): String {
        return when (this) {
            AUTO -> {
                if (!mode.isChinese) ENGLISH_US.tag
                else if (defaultChineseVoice == MANDARIN_TW) MANDARIN_TW.tag
                else CANTONESE_HK.tag
            }
            else -> tag
        }
    }

    companion object {
        fun fromTag(tag: String?): VoiceLanguage =
            entries.firstOrNull { it.tag == tag } ?: AUTO
    }
}

object VoiceConfig {
    const val COMPLETE_SILENCE_MS = 2500L
    const val POSSIBLY_COMPLETE_SILENCE_MS = 1800L
    const val MIN_SPEECH_LENGTH_MS = 3000L
    const val MAX_SILENT_RETRIES = 1

    fun retryBasic(error: Int, alreadyBasic: Boolean): Boolean = !alreadyBasic && when (error) {
        SpeechRecognizer.ERROR_CLIENT,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> true
        else -> false
    }

    fun allowedSwitchLanguages(
        primaryLocale: String,
        fallbackChineseLocale: String,
    ): ArrayList<String> {
        val secondary = if (primaryLocale == VoiceLanguage.ENGLISH_US.tag) {
            fallbackChineseLocale
        } else {
            VoiceLanguage.ENGLISH_US.tag
        }
        return ArrayList(listOf(primaryLocale, secondary).distinct())
    }
}
