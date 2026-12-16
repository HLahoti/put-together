package com.example.puttogether.core.online

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.session.Peer
import com.example.puttogether.core.session.TablePause
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

/** Six characters from an alphabet without look-alikes (no I, L, O, 0, 1). */
object RoomCodes {
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6

    /** Drawn from the platform's cryptographic random source, so codes can't be guessed from earlier ones. */
    fun generate(random: Random = secureRandom()): String =
        CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }.concatToString()

    /** Upper-cases and strips spaces and dashes; null if what's left isn't a valid code. */
    fun normalize(input: String): String? {
        val s = input.uppercase().filter { it.isLetterOrDigit() }
        return s.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    /** "ABCDEF" → "ABC DEF", easier to read aloud. */
    fun pretty(code: String): String = if (code.length == LENGTH) code.substring(0, 3) + " " + code.substring(3) else code
}

/** A problem talking to rooms, with a message the UI can show as-is. */
sealed class OnlineError(message: String) : Exception(message) {
    class NotConfigured : OnlineError("Together isn't set up in this build yet.")
    class Offline : OnlineError("Couldn't reach rooms. Check your connection and try again.")
    class NotFound : OnlineError("There's no room with that code.")
    class Full : OnlineError("That room is full.")
    class Closed : OnlineError("That room has closed.")
    class TooLarge(max: Int) : OnlineError("Rooms take puzzles of up to $max pieces.")
    class BadImage : OnlineError("The room's picture didn't arrive intact. Try joining again.")
    class Failed(message: String = "Something went wrong with the room.") : OnlineError(message)
}

/** What a host shares: the spec, and the exact picture bytes whose SHA-256 is `spec.imageHash`. */
class SharedPuzzle(val spec: PuzzleSpec, val image: ByteArray)

/** Someone in the room, online or not. */
data class Member(val id: String, val name: String, val seat: Int, val online: Boolean)

enum class RoomStatus { OPEN, CLOSED }

/** What the room screen shows about the room itself. */
data class RoomState(
    val status: RoomStatus = RoomStatus.OPEN,
    val members: List<Member> = emptyList(),
    /** False while the connection is down; ops queue and send when it's back. */
    val connected: Boolean = true,
)

/** Connects to rooms. Swap the backend in AppContainer. */
interface OnlineClient {
    /** False when this build has no backend set up (e.g. no google-services.json). */
    val isConfigured: Boolean

    /** Creates a room for [puzzle] and joins it as the host. */
    suspend fun createRoom(puzzle: SharedPuzzle, name: String, onProgress: (Float) -> Unit = {}): RoomSession

    /** Joins (or rejoins) the room with [code]. */
    suspend fun joinRoom(code: String, name: String, onProgress: (Float) -> Unit = {}): RoomSession

    /** For builds without a backend. */
    object Unavailable : OnlineClient {
        override val isConfigured = false
        override suspend fun createRoom(puzzle: SharedPuzzle, name: String, onProgress: (Float) -> Unit): RoomSession =
            throw OnlineError.NotConfigured()
        override suspend fun joinRoom(code: String, name: String, onProgress: (Float) -> Unit): RoomSession =
            throw OnlineError.NotConfigured()
    }
}

/**
 * One joined room. Callbacks arrive on a single thread (Android's main
 * thread for Firebase), and calls must come from that same thread.
 */
interface RoomSession {
    val code: String
    val selfId: String
    val seat: Int
    val spec: PuzzleSpec

    /** The shared picture, already checked against `spec.imageHash`. */
    val image: ByteArray

    val state: StateFlow<RoomState>

    /** Other players who are online right now, with what they hold and drag. */
    val peers: StateFlow<List<Peer>>

    /**
     * Starts delivering the room's ops, oldest first, then live: every op ever
     * sent, including this player's own (as echoes with the same key).
     * [onRejected] reports an own op the server refused.
     */
    fun listen(onOp: (key: String, op: BoardOp) -> Unit, onRejected: (key: String) -> Unit)

    /**
     * Sends an op and returns its key at once. Keys sort by (server-corrected)
     * time; one that sorts before ops already seen just causes a re-fold.
     */
    fun send(op: BoardOp): String

    fun hold(piece: Int?)

    fun dragTo(t: Transform?)

    /** Whether the puzzle is paused for everyone here; null until the room has said. */
    val pause: StateFlow<TablePause?>

    /** Pauses or continues the puzzle for everyone in the room. */
    fun setPaused(paused: Boolean)

    /**
     * Pauses the room if nobody else is in it right now, so the clock waits
     * for friends. Best effort: does nothing if the room can't be read.
     */
    suspend fun pauseIfAlone()

    /** Leaves for good: frees the seat, and deletes the room if nobody else is in it. */
    suspend fun leave()

    /** Stops listening without leaving (the seat is kept for a rejoin). Idempotent. */
    fun close()
}
