package com.cangjievoice.ime.emoji

import java.io.Reader

enum class EmojiCategory(val icon: String, val label: String) {
    RECENT("🕒", "最近使用"),
    FREQUENT("⭐", "常用"),
    SMILEYS("😀", "表情與情感"),
    PEOPLE("👍", "人物與手勢"),
    ANIMALS("🐻", "動物與大自然"),
    FOOD("🍜", "食物與飲品"),
    TRAVEL("✈️", "旅遊與地點"),
    ACTIVITIES("⚽", "活動"),
    OBJECTS("💡", "物件"),
    SYMBOLS("🔣", "符號"),
    FLAGS("🏁", "旗幟"),
}

/** Shared read-only catalog. Only the caller manages recent and frequent emoji. */
internal class EmojiData private constructor(private val entries: List<Entry>) {
    private class Entry(
        val category: EmojiCategory,
        val glyph: String,
        val label: String,
        val forms: List<String>,
        val english: String,
        val chinese: String,
        val keywords: String,
    ) {
        val names = " $english $chinese "
        val aliases = " " + aliasesByGlyph[glyph].orEmpty() + " "
    }

    private val byCategory = entries.groupBy({ it.category }, { it.glyph })
    private val byGlyph = buildMap<String, Entry> {
        for (entry in this@EmojiData.entries) {
            for (form in entry.forms) put(form, entry)
        }
    }

    fun emojisFor(category: EmojiCategory): List<String> = byCategory[category].orEmpty()

    fun variants(emoji: String): List<String> =
        byGlyph[emoji]?.forms?.takeIf { it.size > 1 }.orEmpty()

    fun label(emoji: String): String {
        val entry = byGlyph[emoji] ?: return emoji
        if (entry.glyph == emoji) return entry.label
        return buildString {
            append(entry.label)
            var index = 0
            while (index < emoji.length) {
                val code = emoji.codePointAt(index)
                if (code in 0x1F3FB..0x1F3FF) append("、").append(tones[code - 0x1F3FB])
                index += Character.charCount(code)
            }
        }
    }

    /** Search names first, then keywords. Preserve Unicode order within each rank. */
    fun search(query: String): List<String> {
        val input = query.trim()
        if (byGlyph.containsKey(input)) return listOf(input)
        if (byGlyph.containsKey(input + "\uFE0F")) return listOf(input + "\uFE0F")
        val phrase = normalize(input)
        if (phrase.isEmpty()) return emptyList()

        // English words match from the start ("cat" must not match "castle" or "location").
        // Chinese words can occur anywhere inside unsegmented text.
        val terms = phrase.split(' ').map { if (it.first() in 'a'..'z') " $it" else it }
        val exact = " $phrase "
        val ranked = Array(5) { mutableListOf<String>() }
        for (entry in entries) {
            val rank = when {
                phrase == entry.english || phrase == entry.chinese -> 0
                exact in entry.aliases -> 1
                entry.english.startsWith(phrase) || entry.chinese.startsWith(phrase) -> 2
                terms.all { it in entry.names } -> 3
                terms.all { it in entry.names || it in entry.aliases || it in entry.keywords } -> 4
                else -> continue
            }
            ranked[rank].add(entry.glyph)
        }
        return ranked.flatMap { it }
    }

    companion object {
        private val tones = listOf("淺膚色", "中淺膚色", "中等膚色", "中深膚色", "深膚色")
        private val separators = Regex("[^\\p{L}\\p{N}]+")
        private fun normalize(text: String) = text.lowercase().replace(separators, " ").trim()

        // Colloquial Cantonese and common short searches that CLDR may omit or rank too broadly.
        private val aliasesByGlyph = mapOf(
            "😀" to "笑 開心 开心 happy smile grin",
            "😂" to "笑死 笑喊 笑到喊 笑哭 lol",
            "🤣" to "笑死 笑到碌地 rofl",
            "😭" to "喊 大喊 爆喊 喊晒 哭 cry",
            "😢" to "喊 唔開心 唔开心 傷心 伤心 sad",
            "😡" to "嬲 嬲爆 激氣 生氣 生气 angry",
            "❤️" to "愛 爱 心 愛心 爱心 紅心 红心 heart love",
            "🫶" to "心心 比心",
            "👍" to "讚 贊 赞 正 正呀 好嘢 撳 撳讚 点赞 點讚 like thumbs up",
            "👎" to "踩 唔掂 dislike",
            "👋" to "拜拜 再見 再见 哈囉 hi hello bye",
            "🙏" to "唔該 唔该 多謝 多谢 謝謝 谢谢 thanks please",
            "👌" to "得 掂 冇問題 没问题 ok",
            "🐱" to "貓 猫 貓貓 猫猫 貓咪 猫咪 喵 cat kitty",
            "🐶" to "狗 狗仔 狗狗 汪 dog puppy",
            "🍵" to "飲茶 饮茶 茶 tea",
            "🥟" to "飲茶 饮茶 點心 点心 餃子 饺子 蝦餃 虾饺 dim sum",
            "🧋" to "珍奶 奶茶 珍珠奶茶 boba bubble tea",
            "🎉" to "恭喜 慶祝 庆祝 party",
            "🇭🇰" to "香港 港旗 hk hong kong",
            "🇲🇴" to "澳門 澳门 macau macao",
            "🇹🇼" to "台灣 臺灣 台湾 taiwan",
        )

        fun read(reader: Reader): EmojiData {
            val entries = mutableListOf<Entry>()
            reader.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val fields = line.split('\t')
                require(fields.size in 5..6) { "Invalid emoji catalog row" }
                val glyph = fields[1]
                val alternatives = fields.getOrNull(5).orEmpty()
                val forms = if (alternatives.isEmpty()) listOf(glyph) else listOf(glyph) + alternatives.split(' ')
                entries += Entry(
                    EmojiCategory.valueOf(fields[0]), glyph, fields[3].ifBlank { fields[2] },
                    forms, normalize(fields[2]), normalize(fields[3]), " " + normalize(fields[4]),
                )
            }
            return EmojiData(entries)
        }
    }
}
