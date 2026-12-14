package com.example.puttogether.ui.play

import android.graphics.Bitmap
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.session.LocalPuzzleSession
import com.example.puttogether.core.session.PuzzleSession
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.image.ImageNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A message the play screen can show as-is. */
class PlayException(message: String) : Exception(message)

/** Everything the play screen needs once a puzzle is open. */
class OpenedPuzzle(
    val session: PuzzleSession,
    /** The puzzle's photo, at the size it was stored. */
    val image: Bitmap,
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

/** Opens a puzzle from the player's library, with autosave back to it. */
class SoloPuzzleOpener(
    private val library: PuzzleLibrary,
    private val cuts: CutGenerators,
    private val puzzleId: String,
) : PuzzleOpener {

    override suspend fun open(): OpenedPuzzle = withContext(Dispatchers.Default) {
        val record = library.record(puzzleId)
            ?: throw PlayException("This puzzle is no longer in your library.")
        val spec = record.spec
        if (!cuts.supports(spec.cut)) throw PlayException("This puzzle needs a newer version of the app.")
        val image = ImageNormalizer.decodeFile(library.imageFile(puzzleId).path)
            ?: throw PlayException("Couldn't open this puzzle's photo.")
        val cut = cuts.generate(spec)
        val state = library.loadBoard(puzzleId)?.let { BoardState.fromSaved(it, cut.pieceCount) }
            ?: ScatterLayout.initialBoard(cut, spec)
        val session = LocalPuzzleSession(spec, cut, state)
        OpenedPuzzle(
            session = session,
            image = image,
            elapsedMs = record.elapsedMs,
            save = { elapsed ->
                // Snapshot here, on the caller's (main) thread; the write happens on IO.
                val saved = state.toSaved()
                val progress = state.progress()
                val solved = state.isSolved(spec.frame)
                library.saveBoard(puzzleId, saved, progress, solved, elapsed)
            },
            reset = { library.resetBoard(puzzleId) },
        )
    }
}
