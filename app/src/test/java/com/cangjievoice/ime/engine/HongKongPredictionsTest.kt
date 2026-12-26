package com.cangjievoice.ime.engine

import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class HongKongPredictionsTest {
    companion object {
        private lateinit var source: JdbcSqliteDataSource
        private lateinit var predictor: ChinesePredictor

        @JvmStatic @BeforeClass
        fun setUp() {
            source = JdbcSqliteDataSource(File("src/main/assets/ime_dict.db"))
            val converter = TradSimpConverter(source.loadTradToSimpMap())
            predictor = ChinesePredictor(source, converter::toSimplified)
        }

        @JvmStatic @AfterClass
        fun tearDown() = source.close()
    }

    private fun words(
        context: String,
        simplified: Boolean = false,
        hongKong: Boolean = true,
        limit: Int = 12,
    ) = predictor.predict(context, simplified, limit, hongKong).map { it.text }

    @Test fun prioritizesCantoneseAndMixedPhrases() {
        val examples = mapOf(
            "我聽日" to listOf("返工", "放假", "得閒"),
            "你食" to listOf("咗飯", "咩", "唔食"),
            "幫我" to listOf("check", "睇下", "搵下"),
            "我想" to listOf("book", "買", "問"),
            "唔該" to listOf("晒", "你", "幫手"),
            "放工" to listOf("未", "啦", "之後"),
        )
        for ((context, expected) in examples) {
            assertEquals(context, expected, words(context).take(3))
        }
    }

    @Test fun followsLongestSuffixAndPreservesDictionaryFallback() {
        assertEquals("睇下", words("幫手").first())
        assertEquals("check", words("可唔可以幫我").first())
        assertEquals("下", words("幫我睇").first())
        assertEquals("飯", words("你食咗").first())
        assertEquals("未", words("你食咗飯").first())
        for (context in listOf("你", "你好", "我，想", "圖書", "香港國際", "頭髮")) {
            assertEquals(context, words(context, hongKong = false), words(context))
        }
    }

    @Test fun disablingRestoresExistingOrderingAndStopsEnglishFollowUps() {
        assertEquals("問", words("我想", hongKong = false).first())
        assertEquals("睇下", words("幫我", hongKong = false).first())
        assertTrue(words("幫我check", hongKong = false).isEmpty())
    }

    @Test fun usesTraditionalAndSimplifiedAliasesWithRequestedOutput() {
        assertEquals(listOf("返工", "放假", "得闲"), words("我听日", simplified = true).take(3))
        assertEquals("check", words("帮我", simplified = true).first())
        assertEquals("帮手", words("唔該", simplified = true)[2])
        assertEquals("得閒", words("我听日")[2])
    }

    @Test fun englishPhrasesAreSingleCandidatesAndCanLeadBackToChinese() {
        val meeting = predictor.predict("我哋開完會", simplified = false, limit = 1).single()
        assertEquals(Candidate("follow up", CandidateType.NEXT_WORD), meeting)
        assertEquals("一下", words("開完會follow up").first())
        assertEquals("下", words("幫我CHECK").first())
        assertEquals("下", words("幫我 check").first())
        assertEquals("咗", words("我想book").first())
        assertTrue("一份" in words("幫我print"))
    }

    @Test fun disablingEnglishLeavesCantonesePhrasesAndRemovesMixedResults() {
        fun chineseOnly(context: String) = predictor.predict(context, false, 12, includeEnglish = false)
        assertEquals("睇下", chineseOnly("幫我").first().text)
        assertEquals("買", chineseOnly("我想").first().text)
        assertTrue(chineseOnly("幫我check").isEmpty())
        for (q in listOf("幫我", "我想", "傳畀我", "畀我", "幫手")) {
            assertTrue(chineseOnly(q).none { c -> c.text.any { it in 'a'..'z' || it in 'A'..'Z' } })
        }
    }

    @Test fun rejectsUnrelatedEnglishAndBoundaryCrossings() {
        for (context in listOf(
            "book", "notebook", "我想notebook", "幫我，check", "幫我\ncheck", "幫我check ",
            "我想  book", "你😀book", "電郵a@book", "你https://book", "幫我check!", "你食。",
        )) {
            assertTrue(context, words(context).isEmpty())
        }
    }

    @Test fun respectsLimitAndDeduplicatesBeforeFillingFromDictionary() {
        assertTrue(words("幫我", limit = 0).isEmpty())
        assertTrue(words("我想book", limit = -1).isEmpty())
        assertEquals(listOf("book", "買"), words("我想", limit = 2))
        val choices = words("我想")
        assertTrue("知" in choices)
        assertEquals(choices.distinct(), choices)
        assertTrue(choices.size <= 12)
    }
}
