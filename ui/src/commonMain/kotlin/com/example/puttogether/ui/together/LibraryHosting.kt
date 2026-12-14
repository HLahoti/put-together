package com.example.puttogether.ui.together

import androidx.lifecycle.viewModelScope
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.hash.Sha256
import com.example.puttogether.core.online.OnlineError
import com.example.puttogether.core.online.SharedPuzzle
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.PuzzleRecord
import com.example.puttogether.image.PictureCodec
import kotlinx.coroutines.launch

/** Hosts a library puzzle, then [onReady] with the room code. */
fun TogetherViewModel.host(library: PuzzleLibrary, codec: PictureCodec, record: PuzzleRecord, onReady: (String) -> Unit) =
    host(record.spec.pieceCount, prepare = { roomPicture(library, codec, record) }, onReady)

/** Hosts a puzzle by library id (right after creating one). */
fun TogetherViewModel.hostById(library: PuzzleLibrary, codec: PictureCodec, id: String, onReady: (String) -> Unit) {
    viewModelScope.launch {
        val record = library.record(id)
        if (record == null) showError("That puzzle couldn't be found.") else host(library, codec, record, onReady)
    }
}

/** A smaller copy of the puzzle's photo for the room: quicker to join and light on the free tier. */
private suspend fun roomPicture(library: PuzzleLibrary, codec: PictureCodec, record: PuzzleRecord): SharedPuzzle {
    val stored = library.imageBytes(record.id) ?: throw OnlineError.Failed("Couldn't open this puzzle's photo.")
    val bitmap = codec.decode(stored) ?: throw OnlineError.Failed("Couldn't open this puzzle's photo.")
    val small = codec.scaleDown(bitmap, AppConfig.Image.MAX_SHARED_EDGE)
    val bytes = codec.encodeWebp(small, AppConfig.Image.SHARED_WEBP_QUALITY)
    return SharedPuzzle(record.spec.copy(imageHash = Sha256.hex(bytes)), bytes)
}
