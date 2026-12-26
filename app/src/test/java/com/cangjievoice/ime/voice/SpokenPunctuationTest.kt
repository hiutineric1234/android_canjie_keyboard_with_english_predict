package com.cangjievoice.ime.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenPunctuationTest {
    private fun format(value: String) = SpokenPunctuation.format(value, VoiceLanguage.CANTONESE_HK, true)

    @Test fun cantoneseCommandsWorkStandaloneAndInsideSentences() {
        assertEquals("。", format("句號"))
        assertEquals("你好，今日好嗎？我好好！", format("你好逗號今日好嗎問號我好好感嘆號"))
        assertEquals("清單：甲、乙；丙。", format("清單冒號甲頓號乙分號丙句號"))
    }

    @Test fun mandarinAndMixedWritingSystems() {
        assertEquals("你好，今天天氣好嗎？", SpokenPunctuation.format(
            "你好逗号今天天氣好嗎问號", VoiceLanguage.MANDARIN_TW, true))
        assertEquals("甲、乙……真好！", format("甲顿号乙省略号真好惊叹号"))
        assertEquals("！……——", format("感歎號刪節號破折号"))
    }

    @Test fun providerFormattingDoesNotDoublePunctuate() {
        assertEquals("你好。", format("你好。 句號。"))
        assertEquals("你好？", format("你好，問號。"))
        assertEquals("甲，乙。", format("甲 逗 號, 乙 句　号 ."))
        assertEquals("？！", format("問號 感嘆號"))
        assertEquals("價錢 3.14 元。", format("價錢 3.14 元句號"))
    }

    @Test fun eachPartialIsReevaluatedFromScratch() {
        assertEquals("你好句", format("你好句"))
        assertEquals("你好。", format("你好句號"))
        assertEquals("你好。我係小明。", format("你好句號我係小明句號"))
        assertEquals("你好。我係小明。", format("你好句號我係小明句號"))
    }

    @Test fun preservesLiteralTextAndEnglishWhenDisabled() {
        val input = "這個句號怎樣讀？"
        assertEquals(input, SpokenPunctuation.format(input, VoiceLanguage.CANTONESE_HK, false))
        assertEquals(input, SpokenPunctuation.format(input, VoiceLanguage.ENGLISH_US, true))
        for (value in listOf("", "hello  world!", "英文 3.14", "a@example.com", "號碼，句子！", "你好。")) {
            assertEquals(value, format(value))
        }
    }

    @Test fun lineAndParagraphBreaks() {
        assertEquals("甲\n乙\n丙\n\n丁", format("甲換行乙换行丙另起一段丁"))
        assertEquals("第一句。\n第二句。", format("第一句。 換行 第二句句號"))
        assertEquals("Hello world\n第二行", format("Hello world 另起一行 第二行"))
    }
}
