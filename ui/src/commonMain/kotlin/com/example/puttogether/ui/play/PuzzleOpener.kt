package com.example.puttogether.ui.play

import androidx.compose.ui.graphics.ImageBitmap
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.session.PuzzleSession

/** A message the play screen can show as-is. */
class PlayException(message: String) : Exception(message)

/** Everything the play screen needs once a puzzle is open. */
class OpenedPuzzle(
    val session: PuzzleSession,
    /** The puzzle's photo, at the size it was stored. */
    val image: ImageBitmap,
    /** Time already spent on this puzzle. */
    val elapsedMs: Long,
    /** Saves progress. Call on the main thread; it snapshots the board before going off-thread. */
    val save: suspend (elapsedMs: Long) -> Unit = {},
    /** Forgets progress, for "Play again". */
    val reset: suspend () -> Unit = {},
    /** Whether "Play again" makes sense (not in a room). */
    val canRestart: Boolean = true,
    /** Saves the puzzle and the board as it stands to the library (rooms only). */
    val keepCopy: (suspend () -> Unit)? = null,
)

/**
 * Where a puzzle comes from. The play screen doesn't care: solo puzzles come
 * from the library, Together puzzles from a room.
 */
fun interface PuzzleOpener {
    suspend fun open(): OpenedPuzzle
}

/** Share of joins made, 0..1. */
fun BoardView.progress(): Float =
    if (pieceCount <= 1) 1f else ((pieceCount - groupCount).toFloat() / (pieceCount - 1)).coerceIn(0f, 1f)
