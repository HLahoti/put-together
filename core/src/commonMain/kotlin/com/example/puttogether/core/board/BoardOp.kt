package com.example.puttogether.core.board

import com.example.puttogether.core.model.Transform
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One change to the board. Solo play applies ops straight away; in a room they
 * form the shared log every device folds through [BoardState.apply].
 *
 * Ops name a *member piece* rather than a group id, because groups merge
 * underneath players who are acting at the same time.
 */
@Serializable
sealed interface BoardOp {

    /**
     * The group holding [piece] was put down at [t]: a move, a turn, a pull
     * from the tray, or a snap. [with] lists pieces whose groups it joined
     * (one neighbour per joined group); [lock] says it locked into the frame.
     * One drop is one op, however many groups it joined.
     */
    @Serializable
    @SerialName("drop")
    data class Drop(
        val piece: Int,
        val t: Transform,
        val with: List<Int> = emptyList(),
        val lock: Boolean = false,
    ) : BoardOp

    /** A single loose piece went back into the tray. */
    @Serializable
    @SerialName("tray")
    data class ToTray(val piece: Int) : BoardOp
}
