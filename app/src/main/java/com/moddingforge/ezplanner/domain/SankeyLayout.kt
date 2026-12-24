package com.moddingforge.ezplanner.domain

/** Vertical arrangement of the money flow chart: bars to scale, but each with room for its label. */
object SankeyLayout {
    /** A bar and the least height it needs, i.e. that of its label. */
    data class Slot(val key: String, val value: Long, val minHeight: Float)

    private fun slotHeight(s: Slot, scale: Double) = maxOf(s.value * scale, s.minHeight.toDouble())

    private fun columnHeight(column: List<Slot>, gap: Float, scale: Double) = column.sumOf { slotHeight(it, scale) } + gap * (column.size - 1)

    /** Largest scale (pixels per cent) at which every column fits into [height]. */
    fun scale(columns: List<List<Slot>>, height: Float, gap: Float): Double {
        val filled = columns.filter { it.isNotEmpty() }
        val biggest = filled.maxOfOrNull { col -> col.sumOf { it.value } }?.coerceAtLeast(1) ?: return 0.0
        var low = 0.0
        var high = height.toDouble() / biggest
        repeat(50) {
            val mid = (low + high) / 2
            if (filled.all { columnHeight(it, gap, mid) <= height }) low = mid else high = mid
        }
        return low
    }

    fun barHeight(value: Long, scale: Double): Float = (value * scale).toFloat().coerceAtLeast(2f)

    /** Top of each bar: centered in its slot, each column centered vertically. */
    fun tops(columns: List<List<Slot>>, height: Float, gap: Float, scale: Double): Map<String, Float> = buildMap {
        columns.forEach { col ->
            var y = (height - columnHeight(col, gap, scale)) / 2
            col.forEach { s ->
                val slot = slotHeight(s, scale)
                put(s.key, (y + (slot - barHeight(s.value, scale)) / 2).toFloat())
                y += slot + gap
            }
        }
    }
}
