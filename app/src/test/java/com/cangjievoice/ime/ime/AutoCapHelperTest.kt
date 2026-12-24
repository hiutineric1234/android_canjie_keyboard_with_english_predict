package com.cangjievoice.ime.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCapHelperTest {

    @Test
    fun disabledAutoCapReturnsFalse() {
        assertFalse(AutoCapHelper.shouldAutoCapitalize("", autoCapEnabled = false))
        assertFalse(AutoCapHelper.shouldAutoCapitalize("Hello. ", autoCapEnabled = false))
        assertFalse(AutoCapHelper.shouldAutoCapitalize("Hello\n", autoCapEnabled = false))
    }

    @Test
    fun emailOrUriReturnsFalse() {
        assertFalse(AutoCapHelper.shouldAutoCapitalize("", autoCapEnabled = true, isEmailOrUri = true))
        assertFalse(AutoCapHelper.shouldAutoCapitalize("a. ", autoCapEnabled = true, isEmailOrUri = true))
    }

    @Test
    fun capitalizesAtStartNewlineAndAfterSentenceEndSpace() {
        assertTrue(AutoCapHelper.shouldAutoCapitalize("", autoCapEnabled = true))
        assertTrue(AutoCapHelper.shouldAutoCapitalize("   ", autoCapEnabled = true))
        assertTrue(AutoCapHelper.shouldAutoCapitalize("Hello\n", autoCapEnabled = true))
        assertTrue(AutoCapHelper.shouldAutoCapitalize("Hello. ", autoCapEnabled = true))
        assertTrue(AutoCapHelper.shouldAutoCapitalize("What? ", autoCapEnabled = true))
        assertTrue(AutoCapHelper.shouldAutoCapitalize("Hi! ", autoCapEnabled = true))
    }

    @Test
    fun doesNotCapitalizeMidWordOrAfterBarePeriod() {
        assertFalse(AutoCapHelper.shouldAutoCapitalize("google.", autoCapEnabled = true))
        assertFalse(AutoCapHelper.shouldAutoCapitalize("hello", autoCapEnabled = true))
        assertFalse(AutoCapHelper.shouldAutoCapitalize("hello ", autoCapEnabled = true))
    }
}
