package com.cangjievoice.ime.voice

/** Format one complete recognition hypothesis, never the field or a previous partial result. */
internal object SpokenPunctuation {
    private val commands = mapOf(
        "句號" to "。", "逗號" to "，", "逗點" to "，", "頓號" to "、",
        "問號" to "？", "感嘆號" to "！", "感歎號" to "！", "驚嘆號" to "！", "驚歎號" to "！",
        "冒號" to "：", "分號" to "；", "省略號" to "……", "刪節號" to "……", "破折號" to "——",
        "換行" to "\n", "另起一行" to "\n", "另起一段" to "\n\n",
    )
    // Some recognizers split a Chinese command with a space or mix the two writing systems.
    private val aliases = mapOf(
        '号' to '號', '点' to '點', '顿' to '頓', '问' to '問', '叹' to '嘆',
        '惊' to '驚', '删' to '刪', '节' to '節', '换' to '換',
    )
    private val pattern = Regex(commands.keys.joinToString("|") { name ->
        name.map { ch ->
            val simplified = aliases.entries.firstOrNull { it.value == ch }?.key
            if (simplified == null) ch.toString() else "[$ch$simplified]"
        }.joinToString("[ \t　]*")
    })

    private fun Char.horizontalSpace() = this == ' ' || this == '\t' || this == '　'

    fun format(text: String, language: VoiceLanguage, enabled: Boolean): String {
        if (!enabled || language == VoiceLanguage.ENGLISH_US) return text
        var match = pattern.find(text) ?: return text
        val result = StringBuilder(text.length)
        var offset = 0
        while (true) {
            val command = buildString {
                for (ch in match.value) if (!ch.horizontalSpace()) append(aliases[ch] ?: ch)
            }
            val mark = commands.getValue(command)
            // Android may supply formatted results such as 「你好，句號。」. Remove only
            // punctuation attached to this command, leaving other text and line breaks intact.
            var left = match.range.first
            while (left > offset && text[left - 1].horizontalSpace()) left--
            if (!mark.startsWith('\n') && left > offset && text[left - 1] in "，,。.!！?？:：;；、") {
                left--
                while (left > offset && text[left - 1].horizontalSpace()) left--
            }
            result.append(text, offset, left).append(mark)
            offset = match.range.last + 1
            while (offset < text.length && text[offset].horizontalSpace()) offset++
            if (offset < text.length && text[offset] in "，,。.!！?？:：;；、") {
                offset++
                while (offset < text.length && text[offset].horizontalSpace()) offset++
            }
            match = match.next() ?: break
        }
        return result.append(text, offset, text.length).toString()
    }
}
