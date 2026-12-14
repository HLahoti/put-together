package com.example.puttogether.core.board

import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.Transform

/**
 * Decides what a drop does. Runs on the device that dropped the piece and turns
 * the gesture into one [BoardOp.Drop].
 *
 * Because every group carries one transform of the solved layout, two
 * neighbouring pieces fit exactly when their groups have the same rotation and
 * (nearly) the same translation. The dropped group then takes the stationary
 * group's transform. This repeats, since one drop can close several gaps.
 */
class SnapEngine(private val cut: PuzzleCut) {

    /**
     * @param piece any piece in the group being dropped
     * @param t where the player let go of the group
     * @param tolerance how close counts as a fit, in puzzle units
     * @param frame whether pieces lock into the frame at the identity transform
     */
    fun drop(board: BoardView, piece: Int, t: Transform, tolerance: Double, frame: Boolean): BoardOp.Drop {
        val first = board.groupOf(piece)
        var current = t
        val joined = HashSet<Int>().apply { add(first) }
        val pieces = ArrayList<Int>().apply { board.members(first).forEach { add(it) } }
        val with = ArrayList<Int>()
        var joinedLocked = false

        while (true) {
            var bestDistance = tolerance
            var bestPiece = -1
            var bestGroup = -1
            for (p in pieces) {
                for (q in cut[p].neighbors) {
                    if (q < 0) continue
                    val gq = board.groupOf(q)
                    if (gq in joined || board.isInTray(gq)) continue
                    val tq = board.transform(gq)
                    if (tq.rot != current.rot) continue
                    val d = tq.distanceTo(current)
                    if (d < bestDistance) {
                        bestDistance = d
                        bestPiece = q
                        bestGroup = gq
                    }
                }
            }
            if (bestPiece < 0) break
            current = board.transform(bestGroup)
            if (board.isLocked(bestGroup)) joinedLocked = true
            joined += bestGroup
            with += bestPiece
            board.members(bestGroup).forEach { pieces += it }
        }

        val lock = joinedLocked ||
            (frame && current.rot == 0 && current.distanceTo(Transform.IDENTITY) < tolerance)
        return BoardOp.Drop(piece, if (lock) Transform.IDENTITY else current, with, lock)
    }
}
