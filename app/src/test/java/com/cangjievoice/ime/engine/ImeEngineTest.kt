package com.cangjievoice.ime.engine

import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class ImeEngineTest {

    companion object {
        private lateinit var ds: JdbcSqliteDataSource
        private lateinit var engine: ImeEngine

        @JvmStatic
        @BeforeClass
        fun setUp() {
            val dbFile = File("src/main/assets/ime_dict.db")
            ds = JdbcSqliteDataSource(dbFile)
            engine = ImeEngine(ds, BasicRecommendationStrategy())
        }

        @JvmStatic
        @AfterClass
        fun tearDown() {
            ds.close()
        }
    }

    @Test
    fun cangjie3_exactLookups() {
        assertEquals("倉", engine.query("oiar", InputMode.CANGJIE_3).first().text)
        assertEquals("你", engine.query("onf", InputMode.CANGJIE_3).first().text)
        assertEquals("好", engine.query("vnd", InputMode.CANGJIE_3).first().text)
        assertEquals("日", engine.query("a", InputMode.CANGJIE_3).first().text)
    }

    @Test
    fun cangjie5_exactLookups() {
        assertEquals("倉", engine.query("oiar", InputMode.CANGJIE_5).first().text)
        assertEquals("日", engine.query("a", InputMode.CANGJIE_5).first().text)
    }

    @Test
    fun quick_lookups() {
        assertTrue(engine.query("or", InputMode.QUICK).any { it.text == "倉" })
        assertTrue(engine.query("of", InputMode.QUICK).any { it.text == "你" })
        assertTrue(engine.query("vd", InputMode.QUICK).any { it.text == "好" })
    }

    @Test
    fun wildcard_lookup() {
        val matches = engine.query("o*r", InputMode.CANGJIE_3)
        assertTrue("Expected o*r to include 倉", matches.any { it.text == "倉" })
        assertTrue(matches.all { it.hint.isNotEmpty() })
    }

    @Test
    fun english_prediction_caps_and_typo() {
        val hel = engine.query("hel", InputMode.ENGLISH)
        assertTrue(hel.any { it.text == "hello" })
        assertTrue(hel.any { it.text == "help" })

        val caps = engine.query(
            "Hel",
            InputMode.ENGLISH,
            QueryOptions(capitalizeMode = CapitalizeMode.FIRST_UPPER)
        )
        assertTrue(caps.any { it.text == "Hello" })

        val typo = engine.query("teh", InputMode.ENGLISH)
        assertTrue("Expected typo 'teh' to suggest 'the', got ${typo.map { it.text }}", typo.any { it.text == "the" })

        val contraction = engine.query("dont", InputMode.ENGLISH)
        assertTrue(contraction.any { it.text == "don't" })
    }

    @Test
    fun inlineEnglish_inCangjieMode() {
        val apple = engine.query("apple", InputMode.CANGJIE_3)
        assertTrue(apple.any { it.type == CandidateType.ENGLISH_WORD && it.text == "apple" })
        val zhApple = apple.firstOrNull { it.type == CandidateType.EN_TO_ZH && it.text == "蘋果" }
        assertTrue("Expected 蘋果 EN_TO_ZH hint for 'apple'", zhApple != null && zhApple.hint.isNotEmpty())

        val hello = engine.query("hello", InputMode.CANGJIE_3)
        assertTrue(hello.any { it.type == CandidateType.ENGLISH_WORD && it.text == "hello" })
    }

    @Test
    fun inlineEnglish_inQuickMode() {
        val hello = engine.query("hello", InputMode.QUICK)
        assertTrue(
            "Expected English word first when Quick input > 2 chars",
            hello.isNotEmpty() && hello.first().type == CandidateType.ENGLISH_WORD
        )
        assertTrue(hello.any { it.text == "你好" && it.type == CandidateType.EN_TO_ZH })

        val quickOr = engine.query("or", InputMode.QUICK)
        assertEquals(CandidateType.CANGJIE_EXACT, quickOr.first().type)
        assertTrue(quickOr.any { it.type == CandidateType.ENGLISH_WORD })
    }

    @Test
    fun simplifiedOutput_convertsCangjieAndEnToZh() {
        val simpCj = engine.query("oiar", InputMode.CANGJIE_3, QueryOptions(outputSimplified = true))
        assertEquals("仓", simpCj.first().text)

        val simpApple = engine.query("apple", InputMode.CANGJIE_3, QueryOptions(outputSimplified = true))
        assertTrue(simpApple.any { it.type == CandidateType.EN_TO_ZH && it.text == "苹果" })
        assertTrue(simpApple.any { it.type == CandidateType.ENGLISH_WORD && it.text == "apple" })

        assertEquals("体", engine.toSimplified("體"))
        assertEquals("键盘", engine.toSimplified("鍵盤"))
        assertEquals("电脑", engine.toSimplified("電腦"))
    }
}
