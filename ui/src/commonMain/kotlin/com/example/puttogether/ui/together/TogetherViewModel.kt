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
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.SharedPuzzle
import com.example.puttogether.data.UserSettings
import com.example.puttogether.online.RoomHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hosting and joining rooms. Where the picture to host comes from is the
 * caller's business (the Android library; nothing yet in the browser).
 */
class TogetherViewModel(
    val online: OnlineClient,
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

    /** Shows [message] the way a failed join or host is shown. */
    fun showError(message: String) {
        error = message
    }

    fun cancel() {
        job?.cancel()
        busy = null
    }

    /**
     * Hosts a puzzle of [pieces] pieces whose picture [prepare] makes (off the
     * main thread), then [onReady] with the room code.
     */
    fun host(pieces: Int, prepare: suspend () -> SharedPuzzle, onReady: (String) -> Unit) {
        if (busy != null) return
        run(onReady) {
            if (pieces > AppConfig.Pieces.MAX_ONLINE) throw OnlineError.TooLarge(AppConfig.Pieces.MAX_ONLINE)
            busy = "Preparing the picture…"
            val shared = withContext(Dispatchers.Default) { prepare() }
            busy = "Sending the picture…"
            online.createRoom(shared, name()) { progress = it }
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

    private fun run(onReady: (String) -> Unit, block: suspend () -> RoomSession) {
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
