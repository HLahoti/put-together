package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.board.SnapEngine
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.rng.SplitMix64
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Several simulated players each work on their own, possibly stale, copy of the
 * board and send ops to a shared log. Ops reach each player late and out of
 * order. Every player must still end up with exactly the same board as the
 * log folded in key order.
 */
class ConvergenceTest {

    private val spec = PuzzleSpec(
        imageHash = "test", aspect = 1.0, rows = 6, cols = 6,
        cut = CutSpec(seed = 11, variation = 0.8), rotation = true, layoutSeed = 3,
    )
    private val cut = CutGenerators.default().generate(spec)
    private val snap = SnapEngine(cut)

    @Test
    fun playersConvergeWhateverTheDeliveryOrder() {
        repeat(20) { round -> simulate(SplitMix64(1000L + round)) }
    }

    private fun simulate(rng: SplitMix64) {
        val initial = ScatterLayout.initialBoard(cut, spec)
        val players = List(4) { OpLog(initial) }
        val log = ArrayList<Pair<String, BoardOp>>()
        val inbox = List(players.size) { ArrayList<Pair<String, BoardOp>>() }
        var counter = 0

        repeat(250) {
            val who = rng.nextInt(players.size)
            val me = players[who]
            // Deliver some pending ops to this player, in a shuffled order.
            val pending = inbox[who]
            val deliver = pending.filter { rng.nextInt(3) != 0 }
            pending.removeAll(deliver.toSet())
            val order = IntArray(deliver.size) { it }.also { rng.shuffle(it) }
            for (i in order) me.add(deliver[i].first, deliver[i].second)
            // Act on what this player can see: move a random piece next to a random neighbour.
            val board = me.board
            val piece = rng.nextInt(cut.pieceCount)
            val g = board.groupOf(piece)
            if (board.isLocked(g)) return@repeat
            val neighbor = cut[piece].neighbors.filter { it >= 0 }.let { it[rng.nextInt(it.size)] }
            val target = board.transform(board.groupOf(neighbor))
            val near = if (rng.nextInt(4) == 0) Transform(rng.nextSigned() * 5, rng.nextSigned() * 5, rng.nextInt(4))
            else target.moved(rng.nextSigned() * 0.1, rng.nextSigned() * 0.1)
            val op = snap.drop(board, piece, near, tolerance = 0.2, frame = spec.frame)
            // Keys are mostly in time order, with some clock skew between players,
            // and unique like push keys.
            val key = "${pad(counter * 10 + rng.nextInt(15), 8)}-${pad(counter, 4)}"
            counter++
            me.add(key, op)
            log += key to op
            for (other in players.indices) if (other != who) inbox[other] += key to op
        }

        // Everyone eventually receives everything.
        players.forEachIndexed { i, p -> inbox[i].shuffled().forEach { p.add(it.first, it.second) } }

        val canonical = initial.copy().also { b -> log.sortedBy { it.first }.forEach { b.apply(it.second) } }
        for (p in players) assertTrue(p.board.sameAs(canonical))
        assertTrue(canonical.groupCount < cut.pieceCount)
    }

    @Test
    fun rebaseOnASnapshotKeepsTheSameBoard() {
        val initial = ScatterLayout.initialBoard(cut, spec)
        val rng = SplitMix64(9)
        val ops = (0 until 60).map { i ->
            pad(i, 5) to BoardOp.Drop(
                rng.nextInt(cut.pieceCount),
                Transform(rng.nextSigned(), rng.nextSigned(), rng.nextInt(4)),
            )
        }
        val log = OpLog(initial)
        ops.forEach { (k, op) -> log.add(k, op) }
        val before = log.board.copy()

        // A snapshot covering the first 40 ops, as a player would upload it.
        val snapshot = initial.copy().also { b -> ops.take(40).forEach { b.apply(it.second) } }
        log.rebase(snapshot, ops[39].first)

        assertEquals(20, log.size)
        assertTrue(log.board.sameAs(before))
    }

    @Test
    fun duplicateKeysAreIgnored() {
        val log = OpLog(ScatterLayout.initialBoard(cut, spec))
        assertTrue(log.add("a", BoardOp.ToTray(0)))
        assertTrue(!log.add("a", BoardOp.ToTray(0)))
        assertEquals(1, log.size)
        val fresh: BoardState = ScatterLayout.initialBoard(cut, spec)
        fresh.apply(BoardOp.ToTray(0))
        assertTrue(log.board.sameAs(fresh))
    }
}

/** Zero-padded, like "%0nd" (String.format is JVM-only). */
internal fun pad(v: Number, width: Int): String = v.toString().padStart(width, '0')
