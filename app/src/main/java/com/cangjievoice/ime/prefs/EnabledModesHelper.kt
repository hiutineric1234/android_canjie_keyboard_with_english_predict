package com.cangjievoice.ime.prefs

import com.cangjievoice.ime.engine.InputMode

/**
 * Pure-Kotlin helper managing which keyboard modes are enabled for
 * Spacebar swipe switching and the inline mode picker.
 */
object EnabledModesHelper {
    val canonicalOrder: List<InputMode> = listOf(
        InputMode.CANGJIE_3,
        InputMode.CANGJIE_5,
        InputMode.QUICK,
        InputMode.ENGLISH,
    )

    fun parse(encoded: String?): List<InputMode> {
        if (encoded.isNullOrBlank()) return canonicalOrder
        val selected = encoded
            .split(',')
            .mapNotNull { token ->
                val id = token.trim()
                canonicalOrder.firstOrNull { it.id == id }
            }
            .toSet()
        if (selected.isEmpty()) return canonicalOrder
        return canonicalOrder.filter { it in selected }
    }

    fun serialize(modes: List<InputMode>): String {
        val normalized = canonicalOrder.filter { it in modes }
        val safe = normalized.ifEmpty { canonicalOrder }
        return safe.joinToString(",") { it.id }
    }

    /**
     * Returns the updated enabled list in canonical order, or `null` if disabling
     * [target] would leave zero enabled keyboard modes.
     */
    fun toggle(current: List<InputMode>, target: InputMode, enable: Boolean): List<InputMode>? {
        val set = current.toMutableSet()
        if (enable) {
            set.add(target)
        } else {
            if (target in set && set.size <= 1) {
                return null
            }
            set.remove(target)
        }
        return canonicalOrder.filter { it in set }
    }

    fun nextMode(enabled: List<InputMode>, current: InputMode, direction: Int): InputMode {
        val safe = enabled.ifEmpty { canonicalOrder }
        if (safe.size == 1) return safe[0]
        val idx = safe.indexOf(current)
        if (idx < 0) return safe[0]
        val step = if (direction >= 0) 1 else -1
        val nextIdx = (idx + step + safe.size) % safe.size
        return safe[nextIdx]
    }
}
