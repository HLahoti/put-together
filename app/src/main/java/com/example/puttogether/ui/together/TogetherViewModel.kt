package com.example.puttogether.ui.together

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.core.online.OnlineError
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.SharedPuzzle
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.PuzzleRecord
import com.example.puttogether.data.UserSettings
import com.example.puttogether.image.ImageNormalizer
import com.example.puttogether.online.RoomHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hosting and joining rooms. */
class TogetherViewModel(
    val online: OnlineClient,
    private val library: PuzzleLibrary,
    private val rooms: RoomHolder,
    private val settings: UserSettings,
) : ViewModel() {

    /** What's happening right now ("Sending the picture…"), or null when idle. */
    var busy by mutableStateOf<String?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var job: Job? = null

    private fun name() = settings.playerName.value.ifBlank { "Player" }

    fun clearError() {
        error = null
    }

    fun cancel() {
        job?.cancel()
        busy = null
    }

    /** Hosts a library puzzle, then [onReady] with the room code. */
    fun host(record: PuzzleRecord, onReady: (String) -> Unit) {
        if (busy != null) return
        run(onReady) {
            if (record.spec.pieceCount > AppConfig.Pieces.MAX_ONLINE) throw OnlineError.TooLarge(AppConfig.Pieces.MAX_ONLINE)
            busy = "Preparing the picture…"
            val shared = withContext(Dispatchers.Default) {
                val bitmap = ImageNormalizer.decodeFile(library.imageFile(record.id).path)
                    ?: throw OnlineError.Failed("Couldn't open this puzzle's photo.")
                // A smaller copy for the room: quicker to join and light on the free tier.
                val small = ImageNormalizer.scaleDown(bitmap, AppConfig.Image.MAX_SHARED_EDGE)
                val bytes = ImageNormalizer.encodeWebp(small, AppConfig.Image.SHARED_WEBP_QUALITY)
                SharedPuzzle(record.spec.copy(imageHash = ImageNormalizer.sha256(bytes)), bytes)
            }
            busy = "Sending the picture…"
            online.createRoom(shared, name()) { progress = it }
        }
    }

    /** Hosts a puzzle by library id (right after creating one). */
    fun hostById(id: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val record = library.record(id)
            if (record == null) error = "That puzzle couldn't be found." else host(record, onReady)
        }
    }

    fun join(code: String, onReady: (String) -> Unit) {
        if (busy != null) return
        val c = RoomCodes.normalize(code)
        if (c == null) {
            error = "Room codes are 6 letters and numbers."
            return
        }
        run(onReady) {
            busy = "Joining…"
            online.joinRoom(c, name()) { p ->
                busy = "Getting the picture…"
                progress = p
            }
        }
    }

    private fun run(onReady: (String) -> Unit, block: suspend () -> com.example.puttogether.core.online.RoomSession) {
        progress = 0f
        error = null
        job = viewModelScope.launch {
            try {
                val room = block()
                rooms.put(room)
                busy = null
                onReady(room.code)
            } catch (e: CancellationException) {
                busy = null
                throw e
            } catch (e: OnlineError) {
                busy = null
                error = e.message
            } catch (e: Exception) {
                busy = null
                error = "Something went wrong. Try again."
            }
        }
    }
}
