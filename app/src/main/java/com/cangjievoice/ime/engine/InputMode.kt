package com.cangjievoice.ime.engine

enum class InputMode(
    val id: String,
    val shortLabel: String,
    val spaceLabel: String,
    val isChinese: Boolean,
) {
    CANGJIE_3("cj3", "倉3", "倉頡三代", true),
    CANGJIE_5("cj5", "倉5", "倉頡五代", true),
    QUICK("quick", "速成", "速成", true),
    ENGLISH("en", "EN", "English", false);

    companion object {
        fun fromId(id: String?): InputMode =
            entries.firstOrNull { it.id == id } ?: CANGJIE_3
    }
}
