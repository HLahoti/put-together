package com.example.puttogether.online

import androidx.compose.ui.graphics.ImageBitmap
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.image.PictureCodec
import com.example.puttogether.ui.play.progress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps a copy of a room's puzzle in the player's library. */
class LibraryRoomKeeper(private val library: PuzzleLibrary, private val codec: PictureCodec) : RoomKeeper {

    override suspend fun keep(spec: PuzzleSpec, imageBytes: ByteArray, image: ImageBitmap, board: BoardState) {
        val thumb = withContext(Dispatchers.Default) {
            codec.encodeWebp(codec.scaleDown(image, AppConfig.Image.THUMB_EDGE), AppConfig.Image.THUMB_WEBP_QUALITY)
        }
        val record = library.create(spec, imageBytes, thumb, source = "room")
        library.saveBoard(record.id, board.toSaved(), board.progress(), board.isSolved(spec.frame), 0)
    }
}
