package com.cangjievoice.ime.ime

import kotlin.math.abs

/** One touch can either switch languages or move the cursor, never both. Distances are in dp. */
internal class SpacebarGesture {
    sealed interface Action {
        object None : Action
        object Tap : Action
        object Picker : Action
        data class Switch(val direction: Int) : Action
        data class Move(val steps: Int) : Action
    }

    private enum class Phase { IDLE, PENDING, SWIPE, HELD, DRAG }
    private var phase = Phase.IDLE
    private var lastX = 0f
    private var anchorX = 0f
    private var step = 12f
    val pending get() = phase == Phase.PENDING
    val held get() = phase == Phase.HELD || phase == Phase.DRAG

    fun press(stepDp: Float) {
        require(stepDp > 0f)
        step = stepDp
        phase = Phase.PENDING
        lastX = 0f
    }

    /** Called once the stationary hold timer expires. Small initial drift is ignored. */
    fun hold(): Boolean {
        if (!pending) return false
        phase = Phase.HELD
        anchorX = lastX
        return true
    }

    fun move(dx: Float, dy: Float): Action {
        lastX = dx
        if (held) {
            val distance = dx - anchorX
            // Releasing after a deliberate drag must never open the keyboard list,
            // even if the finger returned to its starting point or hit a text boundary.
            if (abs(distance) >= 8f || abs(dy) >= 20f) phase = Phase.DRAG
            val steps = (distance / step).toInt()
            if (steps != 0) {
                phase = Phase.DRAG
                anchorX += steps * step
                return Action.Move(steps)
            }
        } else if (pending || phase == Phase.SWIPE) {
            if (abs(dy) >= 24f && abs(dy) > abs(dx)) {
                cancel()
            } else if (abs(dx) >= 44f) {
                phase = Phase.IDLE
                return Action.Switch(if (dx > 0) 1 else -1)
            } else if (abs(dx) >= 14f) {
                phase = Phase.SWIPE
            }
        }
        return Action.None
    }

    fun release(): Action {
        val action = when (phase) {
            Phase.PENDING -> Action.Tap
            Phase.HELD -> Action.Picker
            else -> Action.None
        }
        cancel()
        return action
    }

    fun cancel() {
        phase = Phase.IDLE
    }

    companion object {
        const val HOLD_MS = 350L
    }
}
