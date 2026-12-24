package com.cangjievoice.ime.prefs

import android.content.res.Configuration

enum class KeyboardTheme(val id: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    fun nightMode(systemUiMode: Int): Int = when (this) {
        SYSTEM -> systemUiMode and Configuration.UI_MODE_NIGHT_MASK
        LIGHT -> Configuration.UI_MODE_NIGHT_NO
        DARK -> Configuration.UI_MODE_NIGHT_YES
    }

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}
