package com.cangjievoice.ime.engine

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

class AndroidSqliteDataSource(private val context: Context) : DictionaryDataSource, Closeable {

    @Volatile private var db: SQLiteDatabase? = null

    @Synchronized
    fun open() {
        if (db?.isOpen == true) return
        val dbFile = context.getDatabasePath(DB_NAME)
        // The .db asset is packaged uncompressed. Its length catches interrupted copies
        // without reading the whole dictionary on every keyboard start.
        val expectedBytes = context.assets.openFd(DB_NAME).use { it.length }
        val cached = if (dbFile.isFile && dbFile.length() == expectedBytes) {
            try {
                openValidated(dbFile)
            } catch (_: SQLiteException) {
                // This file contains only reproducible bundled data. Retry once from the APK.
                null
            }
        } else null
        db = cached ?: run {
            copyAsset(dbFile, expectedBytes)
            openValidated(dbFile)
        }
    }

    private fun openValidated(file: File): SQLiteDatabase {
        val opened = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            opened.rawQuery(DICTIONARY_VERSION_SQL, null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getInt(0) != DB_ASSET_VERSION) {
                    throw SQLiteException("Stale or incomplete bundled dictionary")
                }
            }
            return opened
        } catch (error: Exception) {
            opened.close()
            throw error
        }
    }

    private fun copyAsset(dbFile: File, expectedBytes: Long) {
        dbFile.parentFile?.mkdirs()
        val tmpFile = File.createTempFile(DB_NAME, ".tmp", dbFile.parentFile)
        try {
            context.assets.open(DB_NAME).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    check(input.copyTo(output, 16 * 1024) == expectedBytes) { "Incomplete dictionary copy" }
                    output.fd.sync()
                }
            }
            // Same directory, so an interrupted update leaves the previous dictionary intact.
            android.system.Os.rename(tmpFile.absolutePath, dbFile.absolutePath)
        } finally {
            tmpFile.delete()
        }
    }

    private fun requireDb(): SQLiteDatabase {
        return db?.takeIf { it.isOpen } ?: run {
            open()
            requireNotNull(db) { "Failed to open $DB_NAME" }
        }
    }

    override fun queryContinuations(suffixes: Array<String>): List<String> = buildList {
        requireDb().rawQuery(PREDICTION_SQL, suffixes).use { rows ->
            while (rows.moveToNext()) add(rows.getString(0))
        }
    }

    override fun queryCangjieExact(table: String, code: String, limit: Int): List<CangjieRow> {
        val safeTable = sanitizeTable(table)
        val sql = "SELECT code, ch, score FROM $safeTable WHERE code = ? ORDER BY score DESC, ord ASC LIMIT ?"
        val rows = ArrayList<CangjieRow>()
        requireDb().rawQuery(sql, arrayOf(code, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(CangjieRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
    }

    override fun queryCangjieAlternatives(table: String, codes: Array<String>): List<CangjieRow> = buildList {
        val sql = CangjieCorrections.querySql(table, codes.size)
        requireDb().rawQuery(sql, codes).use { rows ->
            while (rows.moveToNext()) add(CangjieRow(rows.getString(0), rows.getString(1), rows.getInt(2)))
        }
    }

    override fun queryCangjiePrefix(table: String, prefix: String, limit: Int): List<CangjieRow> {
        val safeTable = sanitizeTable(table)
        val upper = CangjieRadicals.nextPrefix(prefix)
        val sql = """
            SELECT code, ch, score FROM $safeTable
            WHERE code >= ? AND code < ?
            ORDER BY length(code) ASC, score DESC, ord ASC
            LIMIT ?
        """.trimIndent()
        val rows = ArrayList<CangjieRow>()
        requireDb().rawQuery(sql, arrayOf(prefix, upper, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(CangjieRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
    }

    override fun queryCangjieWildcard(table: String, likePattern: String, limit: Int): List<CangjieRow> {
        val safeTable = sanitizeTable(table)
        val sql = """
            SELECT code, ch, score FROM $safeTable
            WHERE code LIKE ?
            ORDER BY length(code) ASC, score DESC, ord ASC
            LIMIT ?
        """.trimIndent()
        val rows = ArrayList<CangjieRow>()
        requireDb().rawQuery(sql, arrayOf(likePattern, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(CangjieRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
    }

    override fun queryEnglishExact(key: String, limit: Int): List<EnglishRow> {
        val sql = "SELECT key, word, freq FROM english WHERE key = ? ORDER BY freq DESC LIMIT ?"
        val rows = ArrayList<EnglishRow>()
        requireDb().rawQuery(sql, arrayOf(key, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(EnglishRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
    }

    override fun queryEnglishPrefix(prefix: String, limit: Int): List<EnglishRow> {
        val upper = CangjieRadicals.nextPrefix(prefix)
        val sql = """
            SELECT key, word, freq FROM english
            WHERE key >= ? AND key < ?
            ORDER BY freq DESC
            LIMIT ?
        """.trimIndent()
        val rows = ArrayList<EnglishRow>()
        requireDb().rawQuery(sql, arrayOf(prefix, upper, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(EnglishRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
    }

    override fun loadEnglishVocabulary(): List<EnglishRow> = buildList {
        requireDb().rawQuery("SELECT key, word, freq FROM english", null).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                val word = c.getString(1)
                // Preserve contractions and proper names, reuse identical strings.
                add(EnglishRow(key, if (key == word) key else word, c.getInt(2)))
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
        val rows = ArrayList<EnZhRow>()
        requireDb().rawQuery(sql, arrayOf(term, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    EnZhRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getDouble(4))
                )
            }
        }
        return rows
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
        val rows = ArrayList<EnZhRow>()
        requireDb().rawQuery(sql, arrayOf(prefix, upper, limit.toString())).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    EnZhRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getDouble(4))
                )
            }
        }
        return rows
    }

    override fun loadTradToSimpMap(): Map<Char, Char> {
        val map = HashMap<Char, Char>(4096)
        requireDb().rawQuery("SELECT trad, simp FROM trad_simp", null).use { c ->
            while (c.moveToNext()) {
                val t = c.getString(0)
                val s = c.getString(1)
                if (t.length == 1 && s.length == 1) {
                    map[t[0]] = s[0]
                }
            }
        }
        return map
    }

    override fun lookupCangjieCode(table: String, ch: String): String? {
        val safeTable = sanitizeTable(table)
        val sql = "SELECT code FROM $safeTable WHERE ch = ? ORDER BY is_primary DESC, ord ASC LIMIT 1"
        requireDb().rawQuery(sql, arrayOf(ch)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun sanitizeTable(table: String): String = when (table) {
        "cangjie3", "cangjie5", "quick" -> table
        else -> throw IllegalArgumentException("Unsupported table: $table")
    }

    @Synchronized
    override fun close() {
        db?.close()
        db = null
    }

    companion object {
        private const val DB_NAME = "ime_dict.db"
        internal const val DB_ASSET_VERSION = 5
    }
}
