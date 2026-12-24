package com.cangjievoice.ime.prefs

enum class KeyboardStyle(val id: String, val label: String) {
    CLASSIC("classic", "經典"),
    JADE("jade", "翡翠圓角"),
    SAKURA("sakura", "櫻花描邊"),
    AMBER("amber", "琥珀極簡");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}
