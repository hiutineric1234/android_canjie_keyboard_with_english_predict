package com.cangjievoice.ime.engine

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

class AndroidSqliteDataSource(private val context: Context) : DictionaryDataSource, Closeable {

    @Volatile private var db: SQLiteDatabase? = null

    @Synchronized
    fun open() {
        if (db?.isOpen == true) return
        val dbFile = ensureAssetCopied()
        val opened = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            opened.execSQL("PRAGMA cache_size = -4000;")
            opened.execSQL("PRAGMA temp_store = MEMORY;")
        } catch (_: Exception) {
        }
        db = opened
    }

    private fun ensureAssetCopied(): File {
        val dbFile = context.getDatabasePath(DB_NAME)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val installedVersion = prefs.getInt(KEY_DB_VERSION, -1)

        if (dbFile.exists() && dbFile.length() > 1024L && installedVersion == DB_ASSET_VERSION) {
            return dbFile
        }

        dbFile.parentFile?.mkdirs()
        val tmpFile = File.createTempFile(DB_NAME, ".tmp", dbFile.parentFile)
        try {
            context.assets.open(DB_NAME).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output, 16 * 1024)
                    output.fd.sync()
                }
            }
            // Same directory, so an interrupted update leaves the previous dictionary intact.
            android.system.Os.rename(tmpFile.absolutePath, dbFile.absolutePath)
        } finally {
            tmpFile.delete()
        }

        prefs.edit().putInt(KEY_DB_VERSION, DB_ASSET_VERSION).apply()
        return dbFile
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

    override fun queryEnglishFuzzyCandidates(
        firstChar: String,
        minLen: Int,
        maxLen: Int,
        limit: Int,
    ): List<EnglishRow> {
        val sql = """
            SELECT key, word, freq FROM english
            WHERE length(key) BETWEEN ? AND ? AND substr(key, 1, 1) = ?
            ORDER BY freq DESC
            LIMIT ?
        """.trimIndent()
        val rows = ArrayList<EnglishRow>()
        requireDb().rawQuery(
            sql,
            arrayOf(minLen.toString(), maxLen.toString(), firstChar, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                rows.add(EnglishRow(c.getString(0), c.getString(1), c.getInt(2)))
            }
        }
        return rows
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
        private const val PREFS_NAME = "ime_dict_meta"
        private const val KEY_DB_VERSION = "asset_version"
        private const val DB_ASSET_VERSION = 4
    }
}
