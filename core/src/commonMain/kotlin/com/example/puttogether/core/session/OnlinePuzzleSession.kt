package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.online.RoomSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToLong

/**
 * Together play: every op goes into the room's shared log, and the board is
 * that log folded through the deterministic reducer. Own ops apply at once
 * (optimistic); ops from others slot in by key, re-folding if one arrives
 * late. Every device folds the same log, so every board ends up the same.
 *
 * Call from the room's callback thread only (the main thread on Android).
 */
class OnlinePuzzleSession(
    override val spec: PuzzleSpec,
    override val cut: PuzzleCut,
    private val room: RoomSession,
    base: BoardState,
) : PuzzleSession {

    private val log = OpLog(base)
    private var closed = false

    override val board: BoardView get() = log.board

    private val _version = MutableStateFlow(0L)
    override val version: StateFlow<Long> = _version.asStateFlow()

    override val peers: StateFlow<List<Peer>> get() = room.peers

    /** Number of ops in the shared log. */
    val opCount: Int get() = log.size

    init {
        room.listen(
            onOp = { key, op -> if (!closed && log.add(key, op)) _version.value++ },
            onRejected = { key ->
                if (!closed) {
                    log.remove(key)
                    _version.value++
                }
            },
        )
    }

    override fun submit(op: BoardOp) {
        if (closed) return
        val q = quantize(op)
        // Check locally first, so an invalid op never reaches the room.
        if (!log.board.copy().apply(q)) return
        val key = room.send(q)
        if (log.add(key, q)) _version.value++
    }

    override fun hold(piece: Int?) {
        if (!closed) room.hold(piece)
    }

    override fun dragTo(t: Transform?) {
        if (!closed) room.dragTo(t?.let { Transform(q(it.x), q(it.y), it.rot) })
    }

    override val sharedPause: StateFlow<TablePause?> get() = room.pause

    override fun setPaused(paused: Boolean) {
        if (!closed) room.setPaused(paused)
    }

    /** A copy of the board as it stands, e.g. to keep a solo copy. */
    fun snapshot(): BoardState = log.board.copy()

    override fun close() {
        if (closed) return
        closed = true
        room.close()
    }

    private companion object {
        /** 1/1024 of a cell: invisible, exactly representable, and short on the wire. */
        fun q(v: Double): Double = (v * 1024.0).roundToLong() / 1024.0

        fun quantize(op: BoardOp): BoardOp = when (op) {
            is BoardOp.Drop -> op.copy(t = Transform(q(op.t.x), q(op.t.y), op.t.rot))
            is BoardOp.ToTray -> op
        }
    }
}
