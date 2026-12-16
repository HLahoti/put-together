package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import kotlinx.coroutines.flow.StateFlow

/**
 * One puzzle being played. The play screen only talks to this, so solo and
 * Together share every line of UI code: [LocalPuzzleSession] applies ops
 * straight away; an online session sends them to the room and folds the shared
 * log.
 */
interface PuzzleSession {
    val spec: PuzzleSpec
    val cut: PuzzleCut

    /** Current board. Read it after [version] changes; don't keep references across changes. */
    val board: BoardView

    /** Bumped after every change to [board]. Collect it to redraw. */
    val version: StateFlow<Long>

    /** Other people at the table. Always empty in solo play. */
    val peers: StateFlow<List<Peer>>

    /** Puts a change on the board (and, online, in the room's log). */
    fun submit(op: BoardOp)

    /** Tells others which piece this player is holding; null when they let go. */
    fun hold(piece: Int?) {}

    /** Shares where the held group is right now, for live drag; null when not dragging. */
    fun dragTo(t: Transform?) {}

    /**
     * Together: the pause everyone at the table shares, null until the room
     * has said. Solo play has none (this property is null): pausing there is
     * the player's own business.
     */
    val sharedPause: StateFlow<TablePause?>? get() = null

    /** Together: pauses or continues the puzzle for everyone at the table. */
    fun setPaused(paused: Boolean) {}

    /** Stops listening and saves; idempotent. */
    fun close()
}

/** Whether the table is paused; [byName] is who paused it, null when it was this player. */
data class TablePause(val paused: Boolean, val byName: String? = null)

/** Someone else at the table. */
data class Peer(
    val id: String,
    val name: String,
    /** 0..7; picks their colour. */
    val seat: Int,
    /** The piece they're holding, if any. */
    val holding: Int? = null,
    /** Where their held group is right now, if they share live drag. */
    val drag: Transform? = null,
)
