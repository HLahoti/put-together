package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.board.SnapEngine
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.RoomState
import com.example.puttogether.core.rng.SplitMix64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Several [OnlinePuzzleSession]s on a fake room: keys from skewed clocks,
 * deliveries late and shuffled, own ops echoed back, one op refused by the
 * "server". All boards must end up identical.
 */
class OnlinePuzzleSessionTest {

    private val spec = PuzzleSpec(
        imageHash = "test", aspect = 4.0 / 3, rows = 6, cols = 8,
        cut = CutSpec(seed = 5, variation = 0.7), rotation = false, layoutSeed = 9,
    )
    private val cut = CutGenerators.default().generate(spec)

    /** The "server": every op, delivered to each client whenever the test decides. */
    private class FakeServer(val rng: SplitMix64) {
        val clients = ArrayList<FakeRoom>()
        val rejectPieces = HashSet<Int>()

        fun publish(from: FakeRoom, key: String, op: BoardOp) {
            val refused = op is BoardOp.Drop && op.piece in rejectPieces
            if (refused) {
                from.pendingRejects += key
                return
            }
            clients.forEach { it.inbox += key to op }
        }

        /** Delivers a random share of each client's inbox, shuffled. */
        fun pump(all: Boolean = false) {
            for (c in clients) {
                c.pendingRejects.toList().forEach { k -> c.pendingRejects.remove(k); c.onRejected?.invoke(k) }
                val take = c.inbox.filter { all || rng.nextInt(3) != 0 }
                c.inbox.removeAll(take.toSet())
                val order = IntArray(take.size) { it }.also { rng.shuffle(it) }
                for (i in order) c.onOp?.invoke(take[i].first, take[i].second)
            }
        }
    }

    private class FakeRoom(val server: FakeServer, val id: String, val skew: Int) : RoomSession {
        override val code = "ABCDEF"
        override val selfId = id
        override val seat = 0
        override val spec get() = error("unused")
        override val image = ByteArray(0)
        override val state: StateFlow<RoomState> = MutableStateFlow(RoomState())
        override val peers: StateFlow<List<Peer>> = MutableStateFlow(emptyList())
        val inbox = ArrayList<Pair<String, BoardOp>>()
        val pendingRejects = ArrayList<String>()
        var onOp: ((String, BoardOp) -> Unit)? = null
        var onRejected: ((String) -> Unit)? = null
        var clock = 0
        var held: Int? = null

        override fun listen(onOp: (String, BoardOp) -> Unit, onRejected: (String) -> Unit) {
            this.onOp = onOp
            this.onRejected = onRejected
        }

        override fun send(op: BoardOp): String {
            clock++
            val key = "${pad(clock * 10 + skew, 8)}-$id-${pad(clock, 4)}"
            server.publish(this, key, op)
            return key
        }

        override fun hold(piece: Int?) { held = piece }
        override fun dragTo(t: Transform?) {}
        override val pause: StateFlow<TablePause?> = MutableStateFlow(null)
        override fun setPaused(paused: Boolean) {}
        override suspend fun pauseIfAlone() {}
        override suspend fun leave() {}
        override fun close() { onOp = null }
    }

    @Test
    fun sessionsConvergeWithEchoesLateOpsAndRefusals() {
        repeat(10) { round ->
            val rng = SplitMix64(500L + round)
            val server = FakeServer(rng)
            server.rejectPieces += 7
            val base = ScatterLayout.initialBoard(cut, spec)
            val rooms = List(3) { FakeRoom(server, "p$it", skew = rng.nextInt(25)) }
            server.clients += rooms
            val sessions = rooms.map { OnlinePuzzleSession(spec, cut, it, base.copy()) }
            val snap = SnapEngine(cut)

            repeat(200) {
                val who = rng.nextInt(sessions.size)
                val s = sessions[who]
                val b = s.board
                val piece = rng.nextInt(cut.pieceCount)
                val g = b.groupOf(piece)
                if (b.isLocked(g)) return@repeat
                val n = cut[piece].neighbors.filter { it >= 0 }.let { it[rng.nextInt(it.size)] }
                val target = b.transform(b.groupOf(n))
                val t = if (rng.nextInt(3) == 0) Transform(rng.nextSigned() * 6, rng.nextSigned() * 6, 0)
                else target.moved(rng.nextSigned() * 0.05, rng.nextSigned() * 0.05)
                s.submit(snap.drop(b, piece, t, 0.12, frame = rng.nextBoolean()))
                server.pump()
            }
            server.pump(all = true)
            server.pump(all = true)

            val first = (sessions[0].board as BoardState).toSaved()
            for (s in sessions.drop(1)) assertEquals(first, (s.board as BoardState).toSaved(), "round $round")
            // The refused piece never moved anywhere but its start.
            val start = base.transform(base.groupOf(7))
            val g7 = sessions[0].board.groupOf(7)
            if (sessions[0].board.members(g7).size == 1) assertEquals(start, sessions[0].board.transform(g7))
        }
    }

    @Test
    fun ownEchoDoesNotBumpTwice() {
        val server = FakeServer(SplitMix64(1))
        val room = FakeRoom(server, "solo", 0)
        server.clients += room
        val s = OnlinePuzzleSession(spec, cut, room, ScatterLayout.initialBoard(cut, spec))
        s.submit(BoardOp.Drop(0, Transform(1.0, 1.0, 0)))
        assertEquals(1L, s.version.value)
        server.pump(all = true)
        assertEquals(1L, s.version.value)
        assertEquals(1, s.opCount)
    }

    @Test
    fun invalidOpsNeverReachTheRoom() {
        val server = FakeServer(SplitMix64(1))
        val room = FakeRoom(server, "solo", 0)
        server.clients += room
        val s = OnlinePuzzleSession(spec, cut, room, ScatterLayout.initialBoard(cut, spec))
        s.submit(BoardOp.Drop(9999, Transform.IDENTITY))
        assertTrue(room.inbox.isEmpty())
        assertEquals(0L, s.version.value)
    }

    @Test
    fun holdIsForwardedAndCloseStopsEverything() {
        val server = FakeServer(SplitMix64(1))
        val room = FakeRoom(server, "solo", 0)
        server.clients += room
        val s = OnlinePuzzleSession(spec, cut, room, ScatterLayout.initialBoard(cut, spec))
        s.hold(4)
        assertEquals(4, room.held)
        s.close()
        assertNull(room.onOp)
        s.submit(BoardOp.Drop(0, Transform(1.0, 1.0, 0)))
        assertEquals(0L, s.version.value)
    }

    @Test
    fun roomCodes() {
        val code = RoomCodes.generate(kotlin.random.Random(3))
        assertEquals(6, code.length)
        assertEquals(code, RoomCodes.normalize(code.lowercase().chunked(3).joinToString(" - ")))
        assertNull(RoomCodes.normalize("ABCDE"))
        assertNull(RoomCodes.normalize("ABCDE0"))
        assertNull(RoomCodes.normalize("ABCDEI"))
        assertNotNull(RoomCodes.normalize("abc def"))
        assertFalse(RoomCodes.ALPHABET.any { it in "IL01O" })
    }
}
