package com.cangjievoice.ime.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillFieldTest {
    private val field = AutofillField("example.app", 42, "login", 129)

    @Test fun requiresMatchingAppAndField() {
        assertTrue(field.sameFieldAs(field.copy()))
        assertFalse(field.sameFieldAs(null))
        assertFalse(field.sameFieldAs(field.copy(packageName = "other.app")))
        assertFalse(field.sameFieldAs(field.copy(id = 43)))
        assertFalse(field.sameFieldAs(field.copy(name = "password")))
        assertFalse(field.sameFieldAs(field.copy(inputType = 1)))
    }

    @Test fun anonymousFieldsCannotRetainOldChips() {
        for (unknown in listOf(field.copy(packageName = null), field.copy(packageName = " "),
            field.copy(id = 0, name = null), field.copy(id = -1, name = ""))) {
            assertFalse(unknown.sameFieldAs(unknown))
        }
        val named = field.copy(id = 0)
        assertTrue(named.sameFieldAs(named))
    }
}
