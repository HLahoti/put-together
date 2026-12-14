package com.example.puttogether.core.board

import com.example.puttogether.core.model.Box
import com.example.puttogether.core.model.Point
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.StartLayout
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.rng.SplitMix64
import kotlin.math.max

/**
 * Where pieces start: scattered in a ring around the frame, from the spec's
 * layout seed, so every device computes the same start without any ops.
 */
object ScatterLayout {

    /** Spacing between scattered pieces, in cells. Leaves room for tabs. */
    private const val SLOT = 1.4

    /**
     * The table: everything a piece may be dropped on. The frame plus a
     * margin large enough for any scatter.
     */
    fun table(cut: PuzzleCut): Box = cut.frame.inflate(max(cut.width, cut.height) + 3.0)

    /** A fresh board for [spec]: scattered, or everything in the tray. */
    fun initialBoard(cut: PuzzleCut, spec: PuzzleSpec): BoardState {
        val rng = SplitMix64(spec.layoutSeed)
        val order = IntArray(cut.pieceCount) { it }.also { rng.shuffle(it) }
        val placements = place(cut, spec.rotation, rng, order)
        return BoardState.create(placements, inTray = spec.start == StartLayout.TRAY, order = order)
    }

    private fun place(cut: PuzzleCut, rotation: Boolean, rng: SplitMix64, order: IntArray): List<Transform> {
        val cellH = cut.height / cut.rows
        val slot = SLOT * max(1.0, cellH)
        val keepOut = cut.frame.inflate(slot * 0.6)

        // Grow the ring until it has a slot for every piece.
        var margin = slot
        var slots: List<Point>
        while (true) {
            slots = slotsAround(cut.frame, margin, slot, keepOut)
            if (slots.size >= cut.pieceCount || margin > max(cut.width, cut.height) + 2) break
            margin += slot / 2
        }
        // Nearest the frame first, so the ring stays compact.
        val chosen = slots
            .sortedBy { distanceTo(cut.frame, it) }
            .let { if (it.size >= cut.pieceCount) it.take(cut.pieceCount) else it }

        return List(cut.pieceCount) { piece ->
            val base = chosen[order[piece] % chosen.size]
            val at = Point(
                base.x + rng.nextSigned() * slot * 0.15,
                base.y + rng.nextSigned() * slot * 0.15,
            )
            val r = if (rotation) rng.nextInt(4) else 0
            Transform.placing(cut[piece].center, at, r)
        }
    }

    private fun slotsAround(frame: Box, margin: Double, slot: Double, keepOut: Box): List<Point> {
        val area = frame.inflate(margin)
        val out = ArrayList<Point>()
        var y = area.top + slot / 2
        while (y < area.bottom) {
            var x = area.left + slot / 2
            while (x < area.right) {
                if (!keepOut.contains(x, y)) out += Point(x, y)
                x += slot
            }
            y += slot
        }
        return out
    }

    /** Squared distance: exact arithmetic only, so every device sorts slots the same way. */
    private fun distanceTo(b: Box, p: Point): Double {
        val dx = max(max(b.left - p.x, 0.0), p.x - b.right)
        val dy = max(max(b.top - p.y, 0.0), p.y - b.bottom)
        return dx * dx + dy * dy
    }
}
