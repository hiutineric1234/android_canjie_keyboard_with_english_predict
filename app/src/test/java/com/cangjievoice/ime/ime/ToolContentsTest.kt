package com.cangjievoice.ime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

class ToolContentsTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val hk = TimeZone.getTimeZone("Asia/Hong_Kong")

    @Test fun sameInstantUsesSuppliedTimeZoneAcrossYearBoundary() {
        val now = GregorianCalendar(utc, Locale.ROOT).apply {
            clear()
            set(2023, Calendar.DECEMBER, 31, 16, 5, 9)
        }.time
        val local = ToolContents.dateTime(now, hk)
        assertEquals(10, local.size)
        assertEquals(local.distinct(), local)
        assertTrue(local.containsAll(listOf(
            "2024-01-01", "01/01/2024", "2024年1月1日", "星期一",
            "00:05:09", "上午12:05", "2024-01-01 00:05", "1月1日（星期一） 上午12:05",
        )))
        val universal = ToolContents.dateTime(now, utc)
        assertTrue(universal.containsAll(listOf("2023-12-31", "星期日", "16:05", "下午4:05")))
    }

    @Test fun leapDayAndNoonUseGregorianAndTwelveHourConventions() {
        val now = GregorianCalendar(hk, Locale.ROOT).apply {
            clear()
            set(2024, Calendar.FEBRUARY, 29, 12, 1, 0)
        }.time
        val rows = ToolContents.dateTime(now, hk)
        assertTrue(rows.containsAll(listOf("2024-02-29", "2月29日（星期四）", "下午12:01", "12:01:00")))
    }

    @Test fun fixedContentIsDistinctAndSymbolsRoundTrip() {
        val phrases = ToolContents.phrases
        assertTrue(phrases.size in 12..16)
        assertEquals(phrases.distinct(), phrases)
        assertTrue(phrases.all { it.isNotBlank() })
        val symbols = ToolContents.symbols
        assertEquals(56, symbols.size)
        assertTrue(symbols.containsAll(listOf("$", "HK$", "₺")))
        assertEquals(symbols.distinct(), symbols)
        for (page in symbols.chunked(12)) {
            assertEquals(page, ToolContents.favourites(page.joinToString("|")))
        }
    }

    @Test fun favouritesRejectForeignDataAndDuplicates() {
        assertTrue(ToolContents.favourites(null).isEmpty())
        assertTrue(ToolContents.favourites("").isEmpty())
        val saved = listOf("★", "「」", "……")
        assertEquals(saved, ToolContents.favourites("|★|unknown|「」|★||……|"))
        assertEquals(saved, ToolContents.toggleFavourite(saved, "✓|→"))
        assertEquals(listOf("「」", "……"), ToolContents.toggleFavourite(saved + "★", "★"))
    }

    @Test fun newestFirstAndBothPathsCapAtTwelve() {
        val all = ToolContents.symbols
        assertEquals(all.take(12), ToolContents.favourites(all.joinToString("|")))
        val current = all.take(13).fold(emptyList<String>(), ToolContents::toggleFavourite)
        assertEquals(all.take(13).reversed().take(12), current)
        assertEquals(current.drop(1), ToolContents.toggleFavourite(current, current.first()))
    }
}
