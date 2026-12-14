package com.example.puttogether.ui.play

import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.session.LocalPuzzleSession
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.image.ImageDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens a puzzle from the player's library, with autosave back to it. */
class SoloPuzzleOpener(
    private val library: PuzzleLibrary,
    private val cuts: CutGenerators,
    private val decoder: ImageDecoder,
    private val puzzleId: String,
) : PuzzleOpener {

    override suspend fun open(): OpenedPuzzle {
        val record = library.record(puzzleId)
            ?: throw PlayException("This puzzle is no longer in your library.")
        val spec = record.spec
        if (!cuts.supports(spec.cut)) throw PlayException("This puzzle needs a newer version of the app.")
        val bytes = library.imageBytes(puzzleId) ?: throw PlayException("Couldn't open this puzzle's photo.")
        val saved = library.loadBoard(puzzleId)
        return withContext(Dispatchers.Default) {
            val image = decoder.decode(bytes) ?: throw PlayException("Couldn't open this puzzle's photo.")
            val cut = cuts.generate(spec)
            val state = saved?.let { BoardState.fromSaved(it, cut.pieceCount) } ?: ScatterLayout.initialBoard(cut, spec)
            val session = LocalPuzzleSession(spec, cut, state)
            OpenedPuzzle(
                session = session,
                image = image,
                elapsedMs = record.elapsedMs,
                save = { elapsed ->
                    // Snapshot here, on the caller's (main) thread; the write happens in the library.
                    val board = state.toSaved()
                    val progress = state.progress()
                    val solved = state.isSolved(spec.frame)
                    library.saveBoard(puzzleId, board, progress, solved, elapsed)
                },
                reset = { library.resetBoard(puzzleId) },
            )
        }
    }
}
