package com.cangjievoice.ime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPunctuationTest {
    private fun resolve(symbol: String, before: String) = SmartPunctuation.resolve(symbol, before)

    @Test fun supportsOnlyTheSixPairsInEitherWidth() {
        for ((latin, chinese) in ",.!?;:".zip("，。！？；：")) {
            for (key in listOf(latin.toString(), chinese.toString())) {
                assertTrue(SmartPunctuation.supports(key))
                assertEquals(chinese.toString(), resolve(key, "幫我 check 吓"))
                assertEquals(latin.toString(), resolve(key, "幫我 check"))
            }
        }
        for (literal in listOf("", "/", "*", "@", "、", "「", "…", "...", "！？", "\n", "🎉")) {
            assertFalse(SmartPunctuation.supports(literal))
            assertEquals(literal, resolve(literal, "你好"))
            assertEquals(literal, resolve(literal, "Hello"))
        }
    }

    @Test fun nearestScriptWinsAcrossWhitespaceEmojiAndClosingQuotes() {
        assertEquals("！", resolve("!", "book 咗喇 👍🏽 "))
        assertEquals("?", resolve("？", "去「café」"))
        assertEquals("。", resolve(".", "你好「香港」"))
        assertEquals("，", resolve(",", "ok𠮶"))
        assertEquals("!", resolve("！", "好 ＯＫ"))
    }

    @Test fun numbersUseAsciiEvenOnChineseLayout() {
        assertEquals(".", resolve("。", "價錢 $12"))
        assertEquals(",", resolve("，", "共 123"))
        assertEquals(":", resolve("：", "時間 17"))
        assertEquals(".", resolve("。", "版本 v1.6"))
        assertEquals("。", resolve(".", "共 123 個"))
    }

    @Test fun addressesUseAsciiUntilTheTokenEnds() {
        assertEquals(".", resolve("。", "電郵 alex@example"))
        assertEquals(".", resolve("。", "alex@香港"))
        assertEquals("?", resolve("？", "參考 https://example.hk/香港"))
        assertEquals("?", resolve("？", "example.hk/香港"))
        assertEquals("？", resolve("?", "https://example.hk/香港，得唔得"))
        assertEquals("。", resolve(".", "alex@example.hk 收到"))
    }

    @Test fun ambiguousContextKeepsTheOriginalKeyAndDoesNotCrossLines() {
        for (before in listOf("", "   ", "🦆", "OK\n", "中文\r\n🚀", "OK\u2028 ",
            "中文 한글", "hello" + " ".repeat(SmartPunctuation.CONTEXT))) {
            assertEquals("。", resolve("。", before))
            assertEquals(".", resolve(".", before))
        }
    }
}
