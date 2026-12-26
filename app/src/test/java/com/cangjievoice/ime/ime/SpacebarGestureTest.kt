package com.cangjievoice.ime.ime

import com.cangjievoice.ime.ime.SpacebarGesture.Action
import com.cangjievoice.ime.prefs.CursorSensitivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpacebarGestureTest {
    private val gesture = SpacebarGesture()
    private fun press() = gesture.press(CursorSensitivity.NORMAL.stepDp)

    @Test fun shortPressAndSmallDriftProduceExactlyOneTap() {
        press()
        assertEquals(Action.None, gesture.move(4f, -3f))
        assertEquals(Action.Tap, gesture.release())
        assertEquals(Action.None, gesture.release())
        assertFalse(gesture.hold())
    }

    @Test fun holdWaitsForReleaseBeforeShowingPicker() {
        assertEquals(350L, SpacebarGesture.HOLD_MS)
        press()
        gesture.move(3f, 0f)
        assertTrue(gesture.hold())
        assertEquals(Action.None, gesture.move(6f, -3f))
        assertEquals(Action.Picker, gesture.release())
        assertFalse(gesture.held)
    }

    @Test fun swipeCanOnlyChangeModesOnceAndCannotTurnIntoAHold() {
        for (sign in listOf(1, -1)) {
            press()
            assertEquals(Action.None, gesture.move(15f * sign, 3f))
            assertFalse(gesture.hold())
            assertEquals(Action.Switch(sign), gesture.move(44f * sign, 4f))
            assertEquals(Action.None, gesture.move(-90f * sign, 2f))
            assertEquals(Action.None, gesture.release())
        }
    }

    @Test fun longDragIsContinuousAndCanReverseWithoutSwitchingOrOpeningPicker() {
        press()
        gesture.hold()
        assertEquals(Action.Move(-1), gesture.move(-14f, 0f))
        assertEquals(Action.Move(-3), gesture.move(-57f, 9f))
        assertEquals(Action.None, gesture.move(-49f, 10f))
        assertEquals(Action.Move(4), gesture.move(0f, 10f))
        assertEquals(Action.Move(8), gesture.move(96f, 22f))
        assertEquals(Action.None, gesture.release())
    }

    @Test fun sensitivityAndHoldAnchorDetermineDistance() {
        for ((setting, steps) in listOf(
            CursorSensitivity.SLOW to 4, CursorSensitivity.NORMAL to 6, CursorSensitivity.FAST to 9,
        )) {
            gesture.press(setting.stepDp)
            gesture.move(6f, 0f)
            gesture.hold()
            assertEquals(Action.Move(steps), gesture.move(78f, 0f))
            assertEquals(Action.None, gesture.release())
        }
    }

    @Test fun cancellationAndEditorChangesNeverProduceAnAction() {
        for (held in listOf(false, true)) {
            press()
            if (held) gesture.hold()
            gesture.cancel()
            assertFalse(gesture.hold())
            assertEquals(Action.None, gesture.move(90f, 0f))
            assertEquals(Action.None, gesture.release())
        }
        press()
        assertEquals(Action.Tap, gesture.release())
    }

    @Test fun shortOrVerticalDragsDoNotTriggerAnUnintendedSpaceOrPicker() {
        press()
        gesture.move(18f, 0f)
        assertEquals(Action.None, gesture.release())
        press()
        gesture.move(4f, 35f)
        assertEquals(Action.None, gesture.release())
        press()
        gesture.hold()
        gesture.move(-9f, 0f)
        gesture.move(0f, 0f)
        assertEquals(Action.None, gesture.release())
    }
}
