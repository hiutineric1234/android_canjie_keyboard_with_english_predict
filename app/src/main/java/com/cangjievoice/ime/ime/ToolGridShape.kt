package com.cangjievoice.ime.ime

/** Shared by the toolbox renderer and the drag indicator. Coordinates span the visible grid. */
internal class ToolGridShape(private val count: Int) {
    init {
        require(count >= 0)
    }

    val columns = if (count <= 9) 3 else 4
    val rows = maxOf(2, 1 + (count - 1) / columns)

    data class Drop(val slot: Int, val edge: Int, val row: Int)

    fun drop(xFraction: Float, yFraction: Float): Drop {
        val row = (yFraction * rows).toInt().coerceIn(0, rows - 1)
        val edge = (xFraction * columns + 0.5f).toInt().coerceIn(0, columns)
        val start = row * columns
        val slot = start + minOf(edge, count - start)
        // The right edge of a row and the left edge of the next row share a slot.
        // Draw the indicator on the side the user touched, even when appending.
        val indicatorRow = minOf(row, slot / columns)
        return Drop(slot, slot - indicatorRow * columns, indicatorRow)
    }
}
