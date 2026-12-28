package com.cangjievoice.ime.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.cangjievoice.ime.engine.ImeEngine
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.engine.JdbcSqliteDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NextWordRequestTest {
    private val google = "com.google.android.googlequicksearchbox"
    // Gemini's multiline chat composer and an ordinary chat composer on the same phone.
    private fun field(
        type: Int = 0x2ac001, options: Int = 0x40000006, locked: Boolean = false, app: String? = google,
    ) = EditorPolicy(type, options, locked, app)
    private val prompt = field()
    private val chat = field(0x22c001, 0x10000006, app = "com.whatsapp")

    private fun request(
        word: String = "我", mode: InputMode = InputMode.QUICK, policy: EditorPolicy = prompt,
        start: Int = 0,
    ) = NextWordRequest.afterCommit(word, mode, policy, start)

    @Test fun quickAndCangjieProduceChineseContinuationsWithoutReadingThePrompt() {
        JdbcSqliteDataSource(File("src/main/assets/ime_dict.db")).use { source ->
            val engine = ImeEngine(source)
            for ((mode, code) in listOf(InputMode.QUICK to "hi", InputMode.CANGJIE_3 to "hqi",
                InputMode.CANGJIE_5 to "hqi")) {
                val selected = engine.query(code, mode).first { it.text == "我" }
                val pending = requireNotNull(request(selected.text, mode))
                assertTrue(pending.dictionaryOnly)
                val context = pending.context(4) { error("Must not read Gemini text") }
                val words = engine.predictNext(requireNotNull(context), hongKong = false, includeEnglish = false)
                assertEquals(listOf("哋", "們", "係", "想"), words.take(4).map { it.text })
            }
        }
    }

    @Test fun restrictsTheExceptionToMatchingGooglePrompts() {
        assertTrue(request(policy = field(app = "com.google.android.apps.bard"))!!.dictionaryOnly)
        for (app in listOf(null, "", "chat.example", "com.whatsapp", "$google.example")) {
            assertNull(request(policy = field(app = app)))
        }
        assertNull(request(policy = field(options = EditorInfo.IME_ACTION_SEARCH)))
        assertNull(request(policy = field(type = 0x28c001)))
        assertFalse(request(policy = field(type = 0x20001))!!.dictionaryOnly)
    }

    @Test fun chainsOnlyConsecutivePicksAndCapsTheDictionaryKey() {
        val first = requireNotNull(request())
        fun pick(word: String, start: Int, previous: NextWordRequest) = requireNotNull(
            NextWordRequest.afterCommit(word, InputMode.QUICK, prompt, start, previous)
        )
        val second = pick("哋", 1, first)
        val context = requireNotNull(second.context(4) { error("No app text reads") })
        assertEquals("我哋", context)
        JdbcSqliteDataSource(File("src/main/assets/ime_dict.db")).use { source ->
            val words = ImeEngine(source).predictNext(context, hongKong = false, includeEnglish = false)
            assertEquals(listOf("一齊", "去", "可以"), words.take(3).map { it.text })
        }
        val third = pick("一齊", 2, second)
        assertTrue(third.acceptsSelection(4, 4))
        assertEquals("哋一齊去", pick("去", 4, third).seed)
        assertEquals("去", pick("去", 5, third).seed)
        assertEquals("去", request("去", start = 4)!!.seed)
    }

    @Test fun noPersonalizationOrContextFeaturesAreEnabledInPrompts() {
        assertFalse(prompt.prose)
        assertFalse(prompt.allowPersonal)
        assertFalse(prompt.allowSmartInput)
        assertTrue(prompt.directTyping(chinese = false))
        assertFalse(prompt.directTyping(chinese = true))
        assertNull(request(mode = InputMode.ENGLISH))
        for (text in listOf("", "user@example.com", "1234", "hello", "我1", " ")) {
            assertNull(request(text))
        }
    }

    @Test fun neverExtendsTheExceptionToOtherFieldTypesOrPrivateEditors() {
        assertNull(request(policy = field(locked = true)))
        assertNull(request(policy = field(options = 0x40000006 or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)))
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_FILTER,
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME, InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)) {
            assertNull(request(policy = field(type = 0x2ac001 or variation)))
        }
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)) {
            assertNull(request(policy = field(type = 0x2ac000 or type)))
        }
    }

    @Test fun acceptsOnlyThePositionAfterTheActualChineseCommit() {
        val first = requireNotNull(request())
        assertTrue(first.acceptsSelection(1, 1))
        assertFalse(first.acceptsSelection(2, 2))
        assertFalse(first.acceptsSelection(0, 0))
        assertFalse(first.acceptsSelection(0, 1))
        val next = requireNotNull(request("知道", start = 6))
        assertTrue(next.acceptsSelection(8, 8))
        assertFalse(next.acceptsSelection(6, 6))
        assertNull(request(start = -1))
        assertNull(request(start = Int.MAX_VALUE))
    }

    @Test fun normalChatKeepsItsExistingContextAndRejectsStaleResults() {
        val ordinary = requireNotNull(request(policy = chat))
        assertFalse(ordinary.dictionaryOnly)
        assertTrue(chat.allowSmartInput)
        assertEquals("請幫我", ordinary.context(16) { "請幫我" })
        assertNull(ordinary.context(16) { "請幫你" })
        assertNull(ordinary.context(16) { "" })
        assertEquals("我", ordinary.context(16) { null })
        assertFalse(ordinary.acceptsSelection(1, 3))
        val english = requireNotNull(request("good ", InputMode.ENGLISH, chat))
        assertEquals("a good ", english.context(48) { "a good " })
    }
}
