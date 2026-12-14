package com.example.puttogether.core.board

import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.StartLayout
import com.example.puttogether.core.model.Transform
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class BoardTest {

    private val spec = PuzzleSpec(
        imageHash = "test", aspect = 1.0, rows = 4, cols = 4,
        cut = CutSpec(seed = 5), rotation = false, frame = true, layoutSeed = 77,
    )
    private val cut: PuzzleCut = CutGenerators.default().generate(spec)
    private val snap = SnapEngine(cut)

    private fun fresh() = ScatterLayout.initialBoard(cut, spec)

    @Test
    fun scatterKeepsEveryPieceOffTheFrameAndOnTheTable() {
        val board = fresh()
        val table = ScatterLayout.table(cut)
        assertEquals(cut.pieceCount, board.groupCount)
        for (p in 0 until cut.pieceCount) {
            val c = board.transform(board.groupOf(p)).apply(cut[p].center)
            assertTrue(table.contains(c.x, c.y))
            assertFalse(cut.frame.contains(c.x, c.y), "piece $p starts inside the frame")
        }
    }

    @Test
    fun scatterIsDeterministic() {
        assertTrue(fresh().sameAs(fresh()))
    }

    /**
     * Every player computes the starting scatter themselves, so it must be
     * bit-identical on every platform (phones and browsers) and app version.
     * The slot sort has many ties, so this also pins the sort's stability.
     */
    @Test
    fun scatterOutputIsFrozen() {
        assertEquals(GOLDEN_SCATTER, layoutHash(frozenScatterSpec), "actual: ${layoutHash(frozenScatterSpec)}")
    }

    @Test
    fun trayStartPutsEverythingInTheTray() {
        val board = ScatterLayout.initialBoard(cut, spec.copy(start = StartLayout.TRAY))
        assertTrue(board.groups().all { board.isInTray(it) })
    }

    @Test
    fun droppingNextToANeighbourJoinsThem() {
        val board = fresh()
        val a = 0
        val b = cut[a].neighbors[1] // right-hand neighbour
        val tb = board.transform(board.groupOf(b))
        // Put a almost exactly where it belongs relative to b.
        val op = snap.drop(board, a, tb.moved(0.05, -0.04), tolerance = 0.2, frame = true)
        assertEquals(listOf(b), op.with)
        assertEquals(tb, op.t)
        assertTrue(board.apply(op))
        assertEquals(board.groupOf(a), board.groupOf(b))
        assertEquals(cut.pieceCount - 1, board.groupCount)
    }

    @Test
    fun droppingTooFarAwayOrTurnedDoesNotJoin() {
        val board = fresh()
        val b = cut[0].neighbors[1]
        val tb = board.transform(board.groupOf(b))
        assertTrue(snap.drop(board, 0, tb.moved(0.5, 0.0), 0.2, true).with.isEmpty())
        assertTrue(snap.drop(board, 0, tb.copy(rot = 1), 0.2, true).with.isEmpty())
    }

    @Test
    fun droppingAtTheSolvedSpotLocksIntoTheFrame() {
        val board = fresh()
        val op = snap.drop(board, 5, Transform(0.03, 0.02, 0), 0.2, frame = true)
        assertTrue(op.lock)
        assertEquals(Transform.IDENTITY, op.t)
        board.apply(op)
        assertTrue(board.isLocked(board.groupOf(5)))
        // Locked groups don't move any more.
        assertFalse(board.apply(BoardOp.Drop(5, Transform(3.0, 3.0))))
    }

    @Test
    fun withoutAFrameNothingLocks() {
        val board = fresh()
        assertFalse(snap.drop(board, 5, Transform(0.03, 0.02, 0), 0.2, frame = false).lock)
    }

    @Test
    fun joiningALockedGroupLocksTheResult() {
        val board = fresh()
        board.apply(BoardOp.Drop(0, Transform.IDENTITY, lock = true))
        val b = cut[0].neighbors[1]
        val op = snap.drop(board, b, Transform(0.05, 0.0), 0.2, frame = true)
        board.apply(op)
        assertTrue(board.isLocked(board.groupOf(b)))
        assertEquals(board.groupOf(0), board.groupOf(b))
    }

    @Test
    fun invalidOpsChangeNothing() {
        val board = fresh()
        val before = board.toSaved()
        assertFalse(board.apply(BoardOp.Drop(999, Transform.IDENTITY)))
        assertFalse(board.apply(BoardOp.Drop(0, Transform(Double.NaN, 0.0))))
        assertFalse(board.apply(BoardOp.Drop(0, Transform(0.0, 0.0, rot = 5))))
        assertFalse(board.apply(BoardOp.Drop(0, Transform.IDENTITY, with = listOf(-1))))
        assertEquals(before, board.toSaved())
    }

    @Test
    fun onlySingleLoosePiecesGoBackToTheTray() {
        val board = fresh()
        assertTrue(board.apply(BoardOp.ToTray(3)))
        assertTrue(board.isInTray(board.groupOf(3)))
        assertFalse(board.apply(BoardOp.ToTray(3)))
        val b = cut[0].neighbors[1]
        board.apply(snap.drop(board, 0, board.transform(board.groupOf(b)), 0.2, false))
        assertFalse(board.apply(BoardOp.ToTray(0)))
    }

    @Test
    fun solvingEverythingIsDetected() {
        val board = fresh()
        for (p in 0 until cut.pieceCount) {
            board.apply(snap.drop(board, p, Transform(0.01, 0.0), 0.2, frame = true))
        }
        assertEquals(1, board.groupCount)
        assertTrue(board.isSolved(frame = true))
    }

    @Test
    fun saveRoundTrips() {
        val board = fresh()
        board.apply(snap.drop(board, 0, board.transform(board.groupOf(1)), 0.2, true))
        board.apply(BoardOp.ToTray(7))
        val restored = BoardState.fromSaved(board.toSaved(), cut.pieceCount)
        assertNotNull(restored)
        assertTrue(board.sameAs(restored!!))
    }

    @Test
    fun corruptSavesAreRejected() {
        val saved = fresh().toSaved()
        assertNull(BoardState.fromSaved(saved, cut.pieceCount + 1))
        val duplicated = saved.copy(groups = saved.groups + saved.groups.first())
        assertNull(BoardState.fromSaved(duplicated, cut.pieceCount))
        val missing = saved.copy(groups = saved.groups.drop(1))
        assertNull(BoardState.fromSaved(missing, cut.pieceCount))
    }

    @Test
    fun turningKeepsThePivotInPlace() {
        val t = Transform(3.0, -2.0, 1)
        val pivot = cut[6].center
        val before = t.apply(pivot)
        val after = t.rotatedAbout(pivot, 1).apply(pivot)
        assertEquals(before.x, after.x, 1e-12)
        assertEquals(before.y, after.y, 1e-12)
        for (r in 0..3) {
            val tr = Transform(1.5, 2.5, r)
            val p = tr.apply(0.3, 0.7)
            val back = tr.invert(p.x, p.y)
            assertEquals(0.3, back.x, 1e-12)
            assertEquals(0.7, back.y, 1e-12)
        }
    }

    private companion object {
        /** A 500-piece puzzle with rotation, the online maximum. */
        val frozenScatterSpec = PuzzleSpec(
            imageHash = "test", aspect = 4.0 / 3, rows = 20, cols = 25,
            cut = CutSpec(seed = 20261214, variation = 0.6), rotation = true, layoutSeed = 77,
        )

        /** Hash of every starting transform's exact bits and the stacking order. */
        fun layoutHash(spec: PuzzleSpec): Long {
            val board = ScatterLayout.initialBoard(CutGenerators.default().generate(spec), spec)
            var h = 1125899906842597L
            for (g in board.groups()) {
                val t = board.transform(g)
                h = 31 * h + t.x.toRawBits()
                h = 31 * h + t.y.toRawBits()
                h = 31 * h + t.rot
                h = 31 * h + board.z(g)
            }
            return h
        }

        // Pinned from the JVM (what shipped Android builds compute). Never update it to make the test pass.
        const val GOLDEN_SCATTER = -5304232292209154069L
    }
}
