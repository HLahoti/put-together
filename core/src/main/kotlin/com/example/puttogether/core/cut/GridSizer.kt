package com.example.puttogether.core.cut

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Rows × columns for a wanted piece count, keeping pieces close to square. */
object GridSizer {

    /** The piece counts the slider snaps to. */
    val PRESETS: List<Int> = listOf(12, 24, 48, 96, 150, 252, 400, 600, 800, 1000)

    data class Grid(val rows: Int, val cols: Int) {
        val pieces: Int get() = rows * cols
    }

    /**
     * @param target the wanted number of pieces
     * @param aspect image width / height
     */
    fun grid(target: Int, aspect: Double): Grid {
        require(aspect > 0) { "aspect must be positive" }
        val t = max(target, 1).toDouble()
        val guess = sqrt(t * aspect)
        var best = Grid(2, 2)
        var bestCost = Double.MAX_VALUE
        // Try grids around the ideal and keep the best trade-off between
        // square-ish pieces and hitting the wanted count.
        for (cols in max(2, floor(guess).toInt() - 2)..(ceil(guess).toInt() + 2)) {
            for (rows in max(2, floor(t / cols).toInt() - 1)..(ceil(t / cols).toInt() + 1)) {
                val cellAspect = aspect / cols * rows
                val cost = 2 * abs(ln(cellAspect)) + abs(rows * cols - t) / t
                if (cost < bestCost - 1e-12) {
                    bestCost = cost
                    best = Grid(rows, cols)
                }
            }
        }
        return best
    }

    /** Presets up to [max], always keeping at least the smallest. */
    fun presetsUpTo(max: Int): List<Int> = PRESETS.filter { it <= max }.ifEmpty { listOf(PRESETS.first()) }
}
