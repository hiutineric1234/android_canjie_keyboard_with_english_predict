package com.cangjievoice.ime.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class EmojiPreviewsTest {
    private val directory = File("src/main/assets/emoji")
    private val previews = EmojiPreviews.read(File(directory, "fallback.tsv").reader())

    @Test fun everySelectableEmojiHasAFontPreview() {
        val catalog = EmojiData.read(File(directory, "catalog.tsv").reader())
        val all = EmojiCategory.entries.flatMap(catalog::emojisFor).flatMap {
            catalog.variants(it).ifEmpty { listOf(it) }
        }
        assertEquals(3963, all.size)
        for (emoji in all) {
            val preview = previews.fallbackFor(emoji)
            assertNotNull("Missing preview for $emoji", preview)
            assertEquals(1, preview!!.codePointCount(0, preview.length))
        }
        assertNull(previews.fallbackFor("abc"))
    }

    @Test fun previewScanHonoursInputBoundsAndMatchesWholeFamiliesAndTones() {
        for (emoji in listOf("👩🏽‍🔬", "👨‍👩‍👧‍👦", "🫱🏻‍🫲🏿", "🇭🇰", "#️⃣", "🫹🏽")) {
            val sample = "你" + emoji + "好"
            assertEquals(emoji, previews.matchAt(sample, 1, sample.length))
            assertNull(previews.matchAt(sample, 0, sample.length))
            assertNull(previews.matchAt(sample, 1, 2))
        }
    }

    @Test fun newestGlyphsResolveToTheirExpectedFontSlots() {
        val expected = mapOf(
            0x1FAEB to 0xF0FD7, 0x1FACC to 0xF0FD5,
            0x1FAF9 to 0xF0FD8, 0x1FAFA to 0xF0FDE,
        )
        for ((code, slot) in expected) {
            val emoji = String(Character.toChars(code))
            assertEquals(slot, previews.fallbackFor(emoji)?.codePointAt(0))
        }
    }
}
