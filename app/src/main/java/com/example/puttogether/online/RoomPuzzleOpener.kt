package com.example.puttogether.online

import android.graphics.BitmapFactory
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.core.session.OnlinePuzzleSession
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.image.ImageNormalizer
import com.example.puttogether.ui.play.OpenedPuzzle
import com.example.puttogether.ui.play.PlayException
import com.example.puttogether.ui.play.PuzzleOpener
import com.example.puttogether.ui.play.progress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opens a room's puzzle for the play screen: the board is the room's shared op
 * log folded on top of the spec's starting layout. Rejoins if this process
 * doesn't hold the room any more (e.g. after Android reclaimed it).
 */
class RoomPuzzleOpener(
    private val code: String,
    private val rooms: RoomHolder,
    private val online: OnlineClient,
    private val cuts: CutGenerators,
    private val library: PuzzleLibrary,
    private val playerName: () -> String,
) : PuzzleOpener {

    override suspend fun open(): OpenedPuzzle {
        val room = rooms.get(code) ?: online.joinRoom(code, playerName()).also { rooms.put(it) }
        val spec = room.spec
        if (!cuts.supports(spec.cut)) throw PlayException("This room's puzzle needs a newer version of the app.")
        val (cut, base, bitmap) = withContext(Dispatchers.Default) {
            val cut = cuts.generate(spec)
            val bitmap = BitmapFactory.decodeByteArray(room.image, 0, room.image.size)
                ?: throw PlayException("Couldn't open the room's picture.")
            Triple(cut, ScatterLayout.initialBoard(cut, spec), bitmap)
        }
        // On the main thread: the room delivers ops there.
        val session = OnlinePuzzleSession(spec, cut, room, base)
        return OpenedPuzzle(
            session = session,
            image = bitmap,
            elapsedMs = 0,
            canRestart = false,
            keepCopy = {
                val board = session.snapshot()
                val thumb = withContext(Dispatchers.Default) {
                    ImageNormalizer.scaleDown(bitmap.copy(bitmap.config ?: android.graphics.Bitmap.Config.ARGB_8888, false), AppConfig.Image.THUMB_EDGE)
                }
                val record = library.create(spec, room.image, thumb, source = "room")
                library.saveBoard(record.id, board.toSaved(), board.progress(), board.isSolved(spec.frame), 0)
            },
        )
    }
}
