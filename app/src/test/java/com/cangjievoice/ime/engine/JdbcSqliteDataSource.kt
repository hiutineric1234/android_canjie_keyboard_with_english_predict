package com.cangjievoice.ime.engine

import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

class JdbcSqliteDataSource(dbFile: File) : DictionaryDataSource, Closeable {

    private val conn: Connection

    init {
        require(dbFile.exists()) { "Missing test DB file: ${dbFile.absolutePath}" }
        conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    }

    fun dictionaryVersion(): Int? = conn.createStatement().use { statement ->
        statement.executeQuery(DICTIONARY_VERSION_SQL).use { rows ->
            if (rows.next()) rows.getInt(1) else null
        }
    }

    override fun queryContinuations(suffixes: Array<String>): List<String> = buildList {
        conn.prepareStatement(PREDICTION_SQL).use { statement ->
            suffixes.forEachIndexed { index, suffix -> statement.setString(index + 1, suffix) }
            statement.executeQuery().use { rows ->
                while (rows.next()) add(rows.getString(1))
            }
        }
    }

    override fun queryCangjieExact(table: String, code: String, limit: Int): List<CangjieRow> {
        val sql = "SELECT code, ch, score FROM $table WHERE code = ? ORDER BY score DESC, ord ASC LIMIT ?"
        val out = mutableListOf<CangjieRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, code)
            ps.setInt(2, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(CangjieRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
        return out
    }

    override fun queryCangjieAlternatives(table: String, codes: Array<String>): List<CangjieRow> = buildList {
        conn.prepareStatement(CangjieCorrections.querySql(table, codes.size)).use { statement ->
            codes.forEachIndexed { i, code -> statement.setString(i + 1, code) }
            statement.executeQuery().use { rows ->
                while (rows.next()) add(CangjieRow(rows.getString(1), rows.getString(2), rows.getInt(3)))
            }
        }
    }

    override fun queryCangjiePrefix(table: String, prefix: String, limit: Int): List<CangjieRow> {
        val upper = CangjieRadicals.nextPrefix(prefix)
        val sql = """
            SELECT code, ch, score FROM $table
            WHERE code >= ? AND code < ?
            ORDER BY length(code) ASC, score DESC, ord ASC
            LIMIT ?
        """.trimIndent()
        val out = mutableListOf<CangjieRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, prefix)
            ps.setString(2, upper)
            ps.setInt(3, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(CangjieRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
        return out
    }

    override fun queryCangjieWildcard(table: String, likePattern: String, limit: Int): List<CangjieRow> {
        val sql = """
            SELECT code, ch, score FROM $table
            WHERE code LIKE ?
            ORDER BY length(code) ASC, score DESC, ord ASC
            LIMIT ?
        """.trimIndent()
        val out = mutableListOf<CangjieRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, likePattern)
            ps.setInt(2, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(CangjieRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
        return out
    }

    override fun queryEnglishExact(key: String, limit: Int): List<EnglishRow> {
        val sql = "SELECT key, word, freq FROM english WHERE key = ? ORDER BY freq DESC LIMIT ?"
        val out = mutableListOf<EnglishRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, key)
            ps.setInt(2, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(EnglishRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
        return out
    }

    override fun queryEnglishPrefix(prefix: String, limit: Int): List<EnglishRow> {
        val upper = CangjieRadicals.nextPrefix(prefix)
        val sql = """
            SELECT key, word, freq FROM english
            WHERE key >= ? AND key < ?
            ORDER BY freq DESC
            LIMIT ?
        """.trimIndent()
        val out = mutableListOf<EnglishRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, prefix)
            ps.setString(2, upper)
            ps.setInt(3, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(EnglishRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
        return out
    }

    override fun loadEnglishVocabulary(): List<EnglishRow> = buildList {
        conn.createStatement().use { statement ->
            statement.executeQuery("SELECT key, word, freq FROM english").use { rs ->
                while (rs.next()) add(EnglishRow(rs.getString(1), rs.getString(2), rs.getInt(3)))
            }
        }
    }

    override fun queryEnZhExact(term: String, limit: Int): List<EnZhRow> {
        val sql = """
            SELECT term, trad, cj3_radicals, cj5_radicals, score
            FROM en_zh
            WHERE term = ?
            ORDER BY score DESC
            LIMIT ?
        """.trimIndent()
        val out = mutableListOf<EnZhRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, term)
            ps.setInt(2, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    out.add(EnZhRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDouble(5)))
                }
            }
        }
        return out
    }

    override fun queryEnZhPrefix(prefix: String, limit: Int): List<EnZhRow> {
        val upper = CangjieRadicals.nextPrefix(prefix)
        val sql = """
            SELECT term, trad, cj3_radicals, cj5_radicals, score
            FROM en_zh
            WHERE term >= ? AND term < ?
            ORDER BY score DESC
            LIMIT ?
        """.trimIndent()
        val out = mutableListOf<EnZhRow>()
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, prefix)
            ps.setString(2, upper)
            ps.setInt(3, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    out.add(EnZhRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDouble(5)))
                }
            }
        }
        return out
    }

    override fun loadTradToSimpMap(): Map<Char, Char> {
        val map = HashMap<Char, Char>(4096)
        conn.prepareStatement("SELECT trad, simp FROM trad_simp").use { ps ->
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val t = rs.getString(1)
                    val s = rs.getString(2)
                    if (t.length == 1 && s.length == 1) {
                        map[t[0]] = s[0]
                    }
                }
            }
        }
        return map
    }

    override fun lookupCangjieCode(table: String, ch: String): String? {
        val sql = "SELECT code FROM $table WHERE ch = ? ORDER BY is_primary DESC, ord ASC LIMIT 1"
        conn.prepareStatement(sql).use { ps ->
            ps.setString(1, ch)
            ps.executeQuery().use { rs ->
                return if (rs.next()) rs.getString(1) else null
            }
        }
    }

    override fun close() {
        conn.close()
    }
}
