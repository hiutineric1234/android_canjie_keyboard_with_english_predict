package com.cangjievoice.ime.engine

import java.io.File
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CangjieCorrectionsTest {
    private val dbFile = File("src/main/assets/ime_dict.db")
    private val tables = listOf("cangjie3", "cangjie5")

    @Test fun everyPositionAllowsOneSubstitutionAndKeepsCommonCharactersFirst() {
        JdbcSqliteDataSource(dbFile).use { ds ->
            for (table in tables) {
                for ((input, expected) in listOf(
                    "znf" to "你", "omf" to "你", "onr" to "你", "ong" to "你",
                    "hapo" to "的", "yfiki" to "就",
                )) {
                    val results = CangjieCorrections.lookup(ds, table, input)
                    assertEquals("$table $input", expected, results.first().ch)
                    assertTrue(results.size <= 16)
                    assertEquals(results.size, results.distinctBy { it.ch }.size)
                    for (row in results) {
                        assertEquals(input.length, row.code.length)
                        assertEquals(1, input.indices.count { row.code[it] != input[it] })
                    }
                }
            }
        }
    }

    @Test fun oneReadBindsAllAlternativesAndRejectsInvalidCodesBeforeQuerying() {
        JdbcSqliteDataSource(dbFile).use { ds ->
            val calls = mutableListOf<Array<String>>()
            val counting = object : DictionaryDataSource by ds {
                override fun queryCangjieAlternatives(table: String, codes: Array<String>): List<CangjieRow> {
                    calls.add(codes)
                    return emptyList()
                }
            }
            for (code in listOf("", "a", "on", "abcdef", "on*", "a_B", "ONF", "你ab", "onf ")) {
                assertTrue(CangjieCorrections.lookup(counting, "cangjie3", code).isEmpty())
            }
            assertTrue(CangjieCorrections.lookup(counting, "quick", "onr").isEmpty())
            assertTrue(calls.isEmpty())
            for (input in listOf("onr", "aaaa", "zzzzz")) {
                CangjieCorrections.lookup(counting, "cangjie5", input)
                val codes = calls.single()
                assertEquals(input.length * 25, codes.size)
                assertEquals(codes.size, codes.distinct().size)
                for (code in codes) {
                    assertEquals(input.length, code.length)
                    assertTrue(code.all { it in 'a'..'z' })
                    assertEquals(1, code.indices.count { code[it] != input[it] })
                }
                calls.clear()
            }
        }
    }

    @Test fun nearbyKeysBoostComparableFrequenciesAndOnlyTheBestCodeForACharacterSurvives() {
        JdbcSqliteDataSource(dbFile).use { ds ->
            val source = object : DictionaryDataSource by ds {
                override fun queryCangjieAlternatives(table: String, codes: Array<String>) = listOf(
                    CangjieRow("onp", "甲", 120), CangjieRow("onf", "甲", 100),
                    CangjieRow("onl", "乙", 130), CangjieRow("ona", "丙", 1000),
                    CangjieRow("onx", "╘", 50),
                )
            }
            val result = CangjieCorrections.lookup(source, "cangjie3", "onr")
            assertEquals(listOf("丙", "甲", "乙"), result.map { it.ch })
            assertEquals("onf", result[1].code)
        }
    }

    @Test fun packagedDictionaryUsesItsCodeIndexForEachBatchSize() {
        assertTrue(dbFile.isFile)
        DriverManager.getConnection("jdbc:sqlite:" + dbFile.absolutePath).use { db ->
            for (table in tables) for (size in listOf(75, 100, 125)) {
                val sql = CangjieCorrections.querySql(table, size)
                assertEquals(size, sql.count { it == '?' })
                db.prepareStatement("EXPLAIN QUERY PLAN $sql").use { statement ->
                    repeat(size) { statement.setString(it + 1, "onf") }
                    statement.executeQuery().use { rows ->
                        assertTrue(rows.next())
                        val detail = rows.getString(4)
                        assertTrue(detail, "SEARCH $table USING INDEX" in detail && "code=?" in detail)
                        assertFalse(rows.next())
                    }
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java) { CangjieCorrections.querySql("other", 75) }
        assertThrows(IllegalArgumentException::class.java) { CangjieCorrections.querySql("cangjie3", 126) }
    }
}
