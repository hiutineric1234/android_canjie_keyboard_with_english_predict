package com.cangjievoice.ime.prefs

import com.cangjievoice.ime.engine.InputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnabledModesHelperTest {

    @Test
    fun parseAndSerialize_preservesCanonicalOrderAndFallback() {
        assertEquals(EnabledModesHelper.canonicalOrder, EnabledModesHelper.parse(null))
        assertEquals(EnabledModesHelper.canonicalOrder, EnabledModesHelper.parse("   "))
        assertEquals(EnabledModesHelper.canonicalOrder, EnabledModesHelper.parse("bogus"))

        val parsed = EnabledModesHelper.parse("en,cj3,en")
        assertEquals(listOf(InputMode.CANGJIE_3, InputMode.ENGLISH), parsed)
        assertEquals("cj3,en", EnabledModesHelper.serialize(parsed))
    }

    @Test
    fun toggle_preventsDisablingLastMode() {
        val onlyCj3 = listOf(InputMode.CANGJIE_3)
        assertNull(EnabledModesHelper.toggle(onlyCj3, InputMode.CANGJIE_3, enable = false))

        val added = EnabledModesHelper.toggle(onlyCj3, InputMode.QUICK, enable = true)!!
        assertEquals(listOf(InputMode.CANGJIE_3, InputMode.QUICK), added)

        val removed = EnabledModesHelper.toggle(added, InputMode.CANGJIE_3, enable = false)!!
        assertEquals(listOf(InputMode.QUICK), removed)
    }

    @Test
    fun nextMode_cyclesStrictlyWithinEnabledSet() {
        val subset = listOf(InputMode.CANGJIE_3, InputMode.ENGLISH)
        assertEquals(InputMode.ENGLISH, EnabledModesHelper.nextMode(subset, InputMode.CANGJIE_3, +1))
        assertEquals(InputMode.CANGJIE_3, EnabledModesHelper.nextMode(subset, InputMode.ENGLISH, +1))
        assertEquals(InputMode.ENGLISH, EnabledModesHelper.nextMode(subset, InputMode.CANGJIE_3, -1))
        // If current mode was disabled, fall back to first enabled mode
        assertEquals(InputMode.CANGJIE_3, EnabledModesHelper.nextMode(subset, InputMode.QUICK, +1))
    }
}
