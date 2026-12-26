package com.cangjievoice.ime.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EmojiDataTest {
    private val example = EmojiData.read(
        listOf(
            "ANIMALS\t🐱\tcat face\t貓臉\t猫脸 kitten meow",
            "ANIMALS\t🐈\tcat\t貓\t猫 kitten",
            "ANIMALS\t🐈‍⬛\tblack cat\t黑貓\t黑猫",
            "TRAVEL\t📍\tround pushpin\t圖釘\tlocation",
            "PEOPLE\t👍\tthumbs up\t讚好\tlike\t👍🏻 👍🏼 👍🏽 👍🏾 👍🏿",
            "SMILEYS\t❤️\tred heart\t紅心\t红心\t",
        ).joinToString("\n").reader()
    )

    @Test fun categoriesPreserveSourceOrderAndHideVariants() {
        assertEquals(listOf("🐱", "🐈", "🐈‍⬛"), example.emojisFor(EmojiCategory.ANIMALS))
        assertEquals(listOf("👍"), example.emojisFor(EmojiCategory.PEOPLE))
        assertTrue(example.emojisFor(EmojiCategory.RECENT).isEmpty())
        assertTrue(example.emojisFor(EmojiCategory.FREQUENT).isEmpty())
        assertTrue(example.variants("❤️").isEmpty())
        assertTrue(example.variants("unknown").isEmpty())
    }

    @Test fun englishSearchPrioritizesExactNamesThenPrefixesAndKeywords() {
        assertEquals(listOf("🐈", "🐱", "🐈‍⬛"), example.search(" CAT "))
        assertEquals(listOf("🐈‍⬛"), example.search("cat  bla"))
        assertEquals(listOf("🐱", "🐈"), example.search("kitt"))
        assertEquals(listOf("🐱"), example.search("MeOw"))
        assertTrue(example.search(" \n ").isEmpty())
        assertTrue(example.search("???").isEmpty())
        assertTrue(example.search("kitten airplane").isEmpty())
    }

    @Test fun chineseSearchMatchesSubstringsAndMixedQueries() {
        assertEquals(listOf("🐈", "🐱", "🐈‍⬛"), example.search("貓"))
        assertEquals(listOf("🐈‍⬛"), example.search("黑猫"))
        assertEquals(listOf("🐱"), example.search("臉"))
        assertEquals(listOf("🐱"), example.search("猫 face"))
        assertEquals(listOf("❤️"), example.search("愛心"))
        assertEquals(listOf("👍"), example.search("撳讚"))
    }

    @Test fun exactEmojiAndVariantLookupsPreserveCodePoints() {
        val forms = listOf("👍", "👍🏻", "👍🏼", "👍🏽", "👍🏾", "👍🏿")
        for (form in forms) {
            assertEquals(forms, example.variants(form))
            assertEquals(listOf(form), example.search(form))
        }
        assertEquals("讚好、中等膚色", example.label("👍🏽"))
        assertEquals("黑貓", example.label("🐈‍⬛"))
        assertEquals("unknown", example.label("unknown"))
        assertEquals(listOf("❤️"), example.search("❤"))
        assertEquals(listOf("🐈‍⬛"), example.search("🐈‍⬛"))
    }

    @Test fun allQualifiedEmojiAreReachableFromOneCategoryOrVariantPanel() {
        val bases = EmojiCategory.entries.flatMap { catalog.emojisFor(it) }
        assertEquals(1923, bases.size)
        val all = bases.flatMap { base ->
            val variants = catalog.variants(base)
            if (variants.isNotEmpty()) assertEquals(base, variants.first())
            variants.ifEmpty { listOf(base) }
        }
        assertEquals(3963, all.size)
        val history = EmojiHistory()
        for (form in all) assertTrue("Cannot save $form", history.record(form))
        assertEquals(all.size, all.toSet().size)
        assertTrue(catalog.variants("🤝").contains("🫱🏻‍🫲🏿"))
        assertEquals(catalog.variants("🤝"), catalog.variants("🫱🏻‍🫲🏿"))
        assertTrue("👨‍👩‍👧‍👦" in catalog.emojisFor(EmojiCategory.PEOPLE))
        assertTrue("🇭🇰" in catalog.emojisFor(EmojiCategory.FLAGS))
    }

    @Test fun realCatalogSupportsEnglishChineseAndCantonese() {
        for ((query, glyph) in mapOf(
            "hk" to "🇭🇰", "Hong Kong" to "🇭🇰", "香港" to "🇭🇰",
            "heart" to "❤️", "愛心" to "❤️", "happy" to "😀",
            "喊" to "😭", "讚" to "👍", "贊" to "👍", "飲茶" to "🍵",
            "cat" to "🐱", "狗" to "🐶", "🚀" to "🚀",
        )) {
            assertTrue(query, glyph in catalog.search(query).take(5))
        }
        assertTrue("🦒" in catalog.search("長頸鹿"))
        assertTrue("🦒" in catalog.search("长颈鹿"))
        assertTrue("🦒" in catalog.search("giraff"))
    }

    private companion object {
        val catalog by lazy { EmojiData.read(File("src/main/assets/emoji/catalog.tsv").reader()) }
    }
}
