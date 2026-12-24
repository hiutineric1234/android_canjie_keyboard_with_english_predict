package com.cangjievoice.ime.voice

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
