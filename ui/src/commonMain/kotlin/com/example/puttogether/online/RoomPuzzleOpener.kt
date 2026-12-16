package com.example.puttogether.online

import androidx.compose.ui.graphics.ImageBitmap
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.core.session.OnlinePuzzleSession
import com.example.puttogether.image.ImageDecoder
import com.example.puttogether.ui.play.OpenedPuzzle
import com.example.puttogether.ui.play.PlayException
import com.example.puttogether.ui.play.PuzzleOpener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Keep a copy": saves a room's puzzle, as it stands, where this player keeps their own. */
fun interface RoomKeeper {
    suspend fun keep(spec: PuzzleSpec, imageBytes: ByteArray, image: ImageBitmap, board: BoardState)
}

/**
 * Opens a room's puzzle for the play screen: the board is the room's shared op
 * log folded on top of the spec's starting layout. Rejoins if this process
 * doesn't hold the room any more (e.g. after Android reclaimed it, or a reload
 * in the browser).
 */
class RoomPuzzleOpener(
    private val code: String,
    private val rooms: RoomHolder,
    private val online: OnlineClient,
    private val cuts: CutGenerators,
    private val decoder: ImageDecoder,
    /** Null where there's no library to keep a copy in (the browser, for now). */
    private val keeper: RoomKeeper?,
    private val playerName: () -> String,
) : PuzzleOpener {

    override suspend fun open(): OpenedPuzzle {
        val room = rooms.get(code) ?: online.joinRoom(code, playerName()).also { rooms.put(it) }
        val spec = room.spec
        if (!cuts.supports(spec.cut)) throw PlayException("This room's puzzle needs a newer version of the app.")
        val (cut, base, image) = withContext(Dispatchers.Default) {
            val cut = cuts.generate(spec)
            val image = decoder.decode(room.image) ?: throw PlayException("Couldn't open the room's picture.")
            Triple(cut, ScatterLayout.initialBoard(cut, spec), image)
        }
        // Alone here: the puzzle waits paused for friends, like solo play.
        room.pauseIfAlone()
        // On the main thread: the room delivers ops there.
        val session = OnlinePuzzleSession(spec, cut, room, base)
        return OpenedPuzzle(
            session = session,
            image = image,
            elapsedMs = 0,
            canRestart = false,
            keepCopy = keeper?.let { k -> { k.keep(spec, room.image, image, session.snapshot()) } },
        )
    }
}
