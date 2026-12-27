package com.cangjievoice.ime.engine

import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private val correction = QueryOptions(cangjieCorrectionEnabled = true)
    private val versions = listOf(InputMode.CANGJIE_3, InputMode.CANGJIE_5)

    @Test fun offersYouForOnrOnlyWhenEnabledAndPreservesSpace() {
        for (mode in versions) {
            val normal = engine.query("onr", mode)
            assertTrue(normal.none { it.type == CandidateType.CANGJIE_CORRECTION })
            val enabled = engine.query("onr", mode, correction)
            val guesses = enabled.filter { it.type == CandidateType.CANGJIE_CORRECTION }
            assertTrue(guesses.size in 1..4)
            assertEquals(Candidate("你", CandidateType.CANGJIE_CORRECTION, "≈人弓火"), guesses.first())
            assertEquals(normal, enabled - guesses.toSet())
            assertEquals(normal.first(), enabled.spaceCandidate(mode))
            assertEquals(normal, engine.query("onr", mode))
        }
    }

    @Test fun exactMatchesStayAheadOfCorrectionsAndInlineEnglishKeepsItsDefault() {
        for (mode in versions) {
            for (code in listOf("onf", "ond", "onr", "one", "onfs", "apple", "oiar", "hello")) {
                val base = engine.query(code, mode)
                val enabled = engine.query(code, mode, correction)
                assertEquals(code, base.firstOrNull(), enabled.spaceCandidate(mode))
                val exact = base.takeWhile { it.type == CandidateType.CANGJIE_EXACT }
                assertEquals(exact, enabled.take(exact.size))
                for (item in enabled.filter { it.type == CandidateType.CANGJIE_CORRECTION }) {
                    assertFalse(item.appendSpace)
                    assertEquals(1, enabled.count { it.text == item.text })
                }
            }
            val precise = engine.query("ond", mode, correction)
            assertEquals("仔", precise.first().text)
            assertTrue(precise.any { it.text == "你" && it.type == CandidateType.CANGJIE_CORRECTION })
        }
    }

    @Test fun correctionsRespectPanelLimitsAndNeverBecomeAnAutomaticChoice() {
        for (mode in versions) {
            val only = engine.query("onfx", mode, correction.copy(inlineEnglishEnabled = false))
            assertTrue(only.isNotEmpty() && only.all { it.type == CandidateType.CANGJIE_CORRECTION })
            assertNull(only.spaceCandidate(mode))
            assertTrue(only.any { it.text == "氣" })
            val simplified = engine.query("onfx", mode, correction.copy(outputSimplified = true))
            assertTrue(simplified.any { it.text == "气" && it.hint == "≈人弓火木" })
            for (limit in 0..3) {
                val rows = engine.query("onf", mode, correction.copy(limit = limit))
                assertTrue(rows.size <= limit)
                if (limit > 0) assertEquals("你", rows.first().text)
            }
        }
    }

    @Test fun correctionSkipsOtherModesWildcardsAndIncompleteOrInvalidCodes() {
        for (mode in versions) {
            for (raw in listOf("o", "on", "o*r", "on*f", "on*r", "ON!R", "abcdef")) {
                assertEquals(raw, engine.query(raw, mode), engine.query(raw, mode, correction))
            }
        }
        for (mode in listOf(InputMode.QUICK, InputMode.ENGLISH)) {
            assertEquals(engine.query("onr", mode), engine.query("onr", mode, correction))
        }
    }

    @Test
    fun dictionaryAssetIsCompleteAndCurrent() {
        assertEquals(AndroidSqliteDataSource.DB_ASSET_VERSION, ds.dictionaryVersion())
        assertTrue(ds.loadEnglishVocabulary().all { row -> row.key.isNotEmpty() && row.key.all { it in 'a'..'z' } })
    }

    @Test
    fun spellingIndexPrunesCandidatesWithoutDuplicatesOrReordering() {
        val words = ds.loadEnglishVocabulary()
        val index = EnglishVocabulary(words)
        val keys = listOf("teh", "form", "hellp", "simlar", "recieve", "xeyboard", "tommorow")
        var scanned = 0
        var indexed = 0
        for (key in keys) {
            val range = if (key.length >= 6) 2 else 1
            val original = words.filter { kotlin.math.abs(key.length - it.key.length) <= range }
            val expected = original.sortedBy { it.key.length }.filter {
                val width = if (it.key.length >= 6) 2 else 1
                it.key.startsWith(key.take(width)) || it.key.endsWith(key.takeLast(width))
            }
            val actual = mutableListOf<EnglishRow>()
            index.forEachMatch(key, range) { actual.add(it) }
            assertEquals(key, expected, actual)
            scanned += original.size
            indexed += actual.size
        }
        assertTrue("Examined $indexed of $scanned rows", indexed * 5 < scanned)
    }

    @Test
    fun spellingIndexPreservesEditsOnEitherEdgeAndAcrossTheMiddle() {
        for (word in listOf("the", "form", "horse", "friend", "keyboard")) {
            val original = EnglishRow(word, word, 1)
            val index = EnglishVocabulary(listOf(original))
            fun verify(key: String) {
                if (key.length < 3) return
                val results = mutableListOf<EnglishRow>()
                index.forEachMatch(key, if (key.length >= 6) 2 else 1) { results.add(it) }
                assertEquals("$word from $key", listOf(original), results)
            }
            for (i in word.indices) {
                verify(word.removeRange(i, i + 1))
                verify(word.replaceRange(i, i + 1, "z"))
                verify(word.replaceRange(i, i, "z"))
                if (i < word.lastIndex) verify(word.replaceRange(i, i + 2, word.substring(i, i + 2).reversed()))
            }
            verify(word + "z")
            if (word.length >= 6) {
                verify("zz" + word.drop(2))
                verify(word.dropLast(2) + "zz")
            }
        }
    }

    @Test
    fun traditionalPredictionsRespectDistinctMeanings() {
        for ((context, word) in mapOf("發" to "現", "髮" to "型", "鍾" to "意", "鐘" to "頭",
            "乾" to "淨", "幹" to "部", "後" to "面", "后" to "冠")) {
            assertEquals(context, word, engine.predictNext(context).first().text)
        }
        assertFalse(engine.predictNext("頭髮", limit = 12).any { it.text == "了瘋" })
        assertTrue(engine.predictNext("发", true).any { it.text == "现" })
    }

    @Test
    fun everydayCantonesePredictionsUseLongestMatch() {
        for ((context, word) in mapOf("今朝" to "早", "瞓醒" to "未", "香港國際" to "機場",
            "返到屋企" to "未", "你幾點" to "放工")) {
            assertEquals(context, word, engine.predictNext(context).first().text)
        }
    }

    @Test
    fun predictionChainsWithoutRepeatingThePrefix() {
        val choices = engine.predictNext("你")
        assertEquals("好", choices.first().text)
        assertTrue(choices.any { it.text == "哋" })
        assertTrue(choices.all { it.type == CandidateType.NEXT_WORD && !it.appendSpace })
        assertEquals("嗎", engine.predictNext("你好").first().text)
        assertEquals("快樂", engine.predictNext("祝你生日").first().text)
        assertEquals("問題", engine.predictNext("冇").first().text)
    }

    @Test
    fun simplifiedPredictionAndBoundaries() {
        assertEquals("好", engine.predictNext("你们", true).first().text)
        assertEquals("吗", engine.predictNext("你好", true).first().text)
        assertEquals("快乐", engine.predictNext("生日", true).first().text)
        for (context in listOf("", "你 ", "你，", "abc")) {
            assertTrue(engine.predictNext(context).isEmpty())
        }
    }

    @Test
    fun dictionaryCompletionsAreDistinctAndBounded() {
        val words = engine.predictNext("學").map { it.text }
        assertTrue("校" in words)
        assertEquals(words.distinct(), words)
        assertTrue(words.size <= 6)
    }

    @Test
    fun indexedPredictionsCoverHongKongChatAndLongerContexts() {
        for ((context, expected) in mapOf(
            "其實我想問下" to "你", "可唔可以" to "幫我", "食咗飯" to "未",
            "我哋一齊" to "去", "你食咗飯" to "未", "香港國際" to "機場",
            "圖書" to "館", "天氣" to "預報", "手提" to "電話", "我想" to "book",
            "佢話，返工" to "未", "打電" to "話",
        )) {
            assertEquals(context, expected, engine.predictNext(context).first().text)
        }
        assertEquals("問", engine.predictNext("我想", hongKong = false).first().text)
        assertEquals("预报", engine.predictNext("天气", true).first().text)
        assertEquals("帮我", engine.predictNext("可唔可以", true).first().text)
    }

    @Test
    fun scrollableChoicesAreUniqueAndRespectBoundaries() {
        val days = engine.predictNext("星期", limit = 12).map { it.text }
        assertEquals(listOf("一", "二", "三", "四", "五", "六", "日"), days.take(7))
        assertEquals(days.distinct(), days)
        assertEquals(12, engine.predictNext("你", limit = 12).size)
        assertEquals(engine.predictNext("想"), engine.predictNext("我，想"))
        assertTrue(engine.predictNext("你好😀").isEmpty())
        assertTrue(engine.predictNext("我", limit = 0).isEmpty())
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
    fun englishSpellingCorrectionsAreVisibleAndKeepOriginal() {
        val failures = mutableListOf<String>()
        for ((typed, expected) in mapOf("teh" to "the", "hellp" to "hello", "recieve" to "receive",
            "frend" to "friend", "simlar" to "similar", "definately" to "definitely",
            "tommorow" to "tomorrow", "xeyboard" to "keyboard", "wrold" to "world",
            "hllo" to "hello", "speling" to "spelling", "wierd" to "weird", "helo" to "hello",
            "becuase" to "because", "thier" to "their", "happyness" to "happiness",
            "langauge" to "language", "restaraunt" to "restaurant", "tomorow" to "tomorrow",
            "yuo" to "you", "keybaord" to "keyboard", "writting" to "writing")) {
            val choices = engine.query(typed, InputMode.ENGLISH)
            if (choices.take(2).none { it.text == expected && it.hint == "✓" }) {
                failures.add("$typed -> $expected got " + choices.take(6).map { it.text })
            }
            assertTrue(choices.any { it.text == typed })
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

    @Test
    fun validWordsWithSwappedLettersStayFirst() {
        val choices = engine.query("form", InputMode.ENGLISH)
        assertEquals("form", choices.first().text)
        assertTrue(choices.take(3).any { it.text == "from" && it.hint == "✓" })
    }

    @Test
    fun englishNextWordsChainAndRespectBoundaries() {
        for ((context, next) in mapOf("Good " to "morning", "thank " to "you",
            "thank you " to "so", "How are " to "you", "I’m on my " to "way",
            "see you " to "tomorrow", "can you please " to "send", "hello " to "world")) {
            val choices = engine.predictEnglish(context)
            assertEquals(context, next, choices.first().text)
            assertTrue(choices.all { it.appendSpace })
            assertEquals(choices.size, choices.map { it.text.lowercase() }.distinct().size)
        }
        for (s in listOf("hello", "hello. ", "hello\n", "你好 ", "")) assertTrue(engine.predictEnglish(s).isEmpty())
        assertTrue(engine.predictEnglish("good ", 0).isEmpty())
    }

    @Test
    fun englishContextPromotesMatchingCompletions() {
        assertEquals("morning", engine.query("m", InputMode.ENGLISH, beforeCursorText = "good ").first().text)
        assertEquals("hello", engine.query("hel", InputMode.ENGLISH).first().text)
        assertEquals("help", engine.query("help", InputMode.ENGLISH).first().text)
        assertEquals("hello", engine.query("helo", InputMode.ENGLISH).first().text)
        assertEquals("similar", engine.query("simlar", InputMode.ENGLISH).first().text)
        assertEquals("you", engine.query("yuo", InputMode.ENGLISH, beforeCursorText = "thank ").first().text)
        assertEquals("the", engine.query("teh", InputMode.ENGLISH).first().text)
        assertTrue(engine.query("HELO", InputMode.ENGLISH, QueryOptions(capitalizeMode = CapitalizeMode.ALL_UPPER))
            .take(4).any { it.text == "HELLO" })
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

    @Test
    fun reverseLookup_returnsCangjieAndQuickCodes() {
        val cj = engine.reverseLookupFormatted("倉", useCj5 = false)
        assertTrue("Expected 人戈日口 in '$cj'", cj.contains("人戈日口"))
        assertTrue("Expected OIAR in '$cj'", cj.contains("OIAR"))
        assertTrue("Expected quick code 人口 in '$cj'", cj.contains("人口"))

        val rad = engine.reverseLookupRadicals("你好", useCj5 = false)
        assertTrue("Expected 人弓火 in '$rad'", rad.contains("人弓火"))
        assertTrue("Expected 女弓木 in '$rad'", rad.contains("女弓木"))
    }
}
