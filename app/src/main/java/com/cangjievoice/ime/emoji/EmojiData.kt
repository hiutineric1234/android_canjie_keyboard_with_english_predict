package com.cangjievoice.ime.emoji

enum class EmojiCategory(val icon: String) {
    RECENT("🕒"),
    SMILEYS("😀"),
    GESTURES("👍"),
    FOOD("🍜"),
    TRAVEL("✈️"),
    SYMBOLS("✨"),
}

object EmojiData {
    private val map: Map<EmojiCategory, List<String>> = mapOf(
        EmojiCategory.SMILEYS to listOf(
            "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇",
            "🙂", "🙃", "😉", "😌", "😍", "🥰", "😘", "😗", "😙", "😚",
            "😋", "😛", "😝", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🤩",
            "🥳", "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️", "😣",
            "😖", "😫", "😩", "🥺", "😢", "😭", "😤", "😠", "😡", "🤬",
            "🤯", "😳", "🥵", "🥶", "😱", "😨", "😰", "😥", "😓", "🤗",
            "🤔", "🤭", "🤫", "🤥", "😶", "😐", "😑", "😬", "🙄", "😯",
            "😴", "🤤", "😪", "😵", "🤐", "🤢", "🤮", "🤧", "😷", "🤒",
            "🤕", "🤠", "🤡", "👻", "💀", "💩", "😺", "😸", "😹", "❤️",
        ),
        EmojiCategory.GESTURES to listOf(
            "👍", "👎", "👌", "🤌", "🤏", "✌️", "🤞", "🤟", "🤘", "🤙",
            "👈", "👉", "👆", "👇", "☝️", "✋", "🤚", "🖐️", "🖖", "👋",
            "👏", "🙌", "🫶", "👐", "🤲", "🤝", "🙏", "✍️", "💪", "🦾",
            "👀", "👁️", "🧠", "🫀", "🎉", "🎊", "🎈", "🎁", "🏆", "🥇",
            "🙋", "🙆", "🙅", "🤷", "🤦", "🙇", "💃", "🕺", "🏃", "🚶",
        ),
        EmojiCategory.FOOD to listOf(
            "🍜", "🥟", "🧋", "🍚", "🍛", "🍣", "🍱", "🍤", "🍲", "🥘",
            "🥢", "🍳", "🥚", "🥞", "🧇", "🍞", "🥐", "🥯", "🥖", "🧀",
            "🍔", "🍟", "🍕", "🌭", "🥪", "🌮", "🌯", "🍗", "🍖", "🥩",
            "🍎", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🫐", "🍒", "🍑",
            "🥭", "🍍", "🥝", "🍅", "🥑", "🥦", "🌽", "🥕", "🍿", "🍩",
            "🍪", "🎂", "🍰", "🧁", "🍫", "🍬", "🍦", "☕", "🍵", "🍺",
        ),
        EmojiCategory.TRAVEL to listOf(
            "✈️", "🚗", "🚕", "🚌", "🚎", "🏎️", "🚇", "🚆", "🚄", "🚢",
            "🛵", "🚲", "🛴", "🚦", "⛽", "🗺️", "🧭", "🏔️", "🏖️", "🏝️",
            "🏙️", "🌃", "🌉", "🏮", "🧧", "🏠", "🏢", "🏥", "🏫", "🏪",
            "☀️", "🌤️", "⛅", "☁️", "🌧️", "⛈️", "🌈", "❄️", "🌙", "⭐",
        ),
        EmojiCategory.SYMBOLS to listOf(
            "✨", "🔥", "💯", "⭐", "🌟", "💫", "⚡", "💥", "💢", "💦",
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🤎", "🖤", "🤍", "💔",
            "❣️", "💕", "💞", "💓", "💗", "💖", "💘", "💝", "✅", "❌",
            "❓", "❗", "‼️", "⁉️", "💤", "🎵", "🎶", "🔔", "📌", "📍",
            "📱", "💻", "⌨️", "📷", "🔑", "🔒", "🔓", "💡", "⏰", "💰",
        ),
    )

    fun emojisFor(category: EmojiCategory, recent: List<String>): List<String> {
        return if (category == EmojiCategory.RECENT) recent else map[category].orEmpty()
    }

    fun updateRecent(current: List<String>, emoji: String, maxSize: Int = 28): List<String> {
        if (emoji.isBlank()) return current
        val updated = ArrayList<String>(minOf(current.size + 1, maxSize))
        updated.add(emoji)
        for (item in current) {
            if (item != emoji) {
                updated.add(item)
                if (updated.size >= maxSize) break
            }
        }
        return updated
    }
}
