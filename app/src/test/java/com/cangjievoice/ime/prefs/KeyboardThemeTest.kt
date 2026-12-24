package com.cangjievoice.ime.prefs

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardThemeTest {
    @Test
    fun styleIdsAreUniqueAndMissingSettingsKeepClassicKeys() {
        assertEquals(KeyboardStyle.CLASSIC, KeyboardStyle.fromId(null))
        assertEquals(KeyboardStyle.CLASSIC, KeyboardStyle.fromId("retired"))
        for (style in KeyboardStyle.entries) assertEquals(style, KeyboardStyle.fromId(style.id))
    }

    @Test
    fun defaultsToSystemAndRestoresStoredChoice() {
        assertEquals(KeyboardTheme.SYSTEM, KeyboardTheme.fromId(null))
        assertEquals(KeyboardTheme.SYSTEM, KeyboardTheme.fromId("unknown"))
        for (theme in KeyboardTheme.entries) assertEquals(theme, KeyboardTheme.fromId(theme.id))
    }

    @Test
    fun followsOrOverridesOnlyTheNightBits() {
        val day = Configuration.UI_MODE_NIGHT_NO
        val night = Configuration.UI_MODE_NIGHT_YES
        for (mode in listOf(day, night)) {
            val system = mode or Configuration.UI_MODE_TYPE_NORMAL
            assertEquals(mode, KeyboardTheme.SYSTEM.nightMode(system))
            assertEquals(day, KeyboardTheme.LIGHT.nightMode(system))
            assertEquals(night, KeyboardTheme.DARK.nightMode(system))
        }
    }
}
