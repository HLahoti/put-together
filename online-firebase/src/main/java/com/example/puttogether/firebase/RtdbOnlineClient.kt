package com.example.puttogether.firebase

import android.content.Context
import android.util.Base64
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.core.online.OnlineError
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.SharedPuzzle
import com.example.puttogether.firebase.RtdbSchema as S
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Rooms on Firebase Realtime Database with anonymous Auth: everything fits the
 * free Spark plan (no Storage, no Functions). The connection opens only while a
 * room is in use, because Spark allows 100 simultaneous connections in total.
 */
class RtdbOnlineClient private constructor(
    private val context: Context,
    private val databaseUrl: String?,
    private val maxPieces: Int,
    private val chunkChars: Int,
    private val heartbeatMs: Long,
) : OnlineClient {

    override val isConfigured: Boolean = true

    private val db: FirebaseDatabase by lazy {
        if (databaseUrl.isNullOrBlank()) FirebaseDatabase.getInstance() else FirebaseDatabase.getInstance(databaseUrl)
    }
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheDir = File(context.cacheDir, "room-images").apply { mkdirs() }
    private var openRooms = 0

    override suspend fun createRoom(puzzle: SharedPuzzle, name: String, onProgress: (Float) -> Unit): RoomSession {
        val spec = puzzle.spec
        if (spec.pieceCount > maxPieces) throw OnlineError.TooLarge(maxPieces)
        return online {
            val uid = signIn()
            val chunks = Base64.encodeToString(puzzle.image, Base64.NO_WRAP).chunked(chunkChars)
            val code = claimCode(uid, name, spec, chunks.size, puzzle.image.size)
            for ((i, chunk) in chunks.withIndex()) {
                timed { db.getReference(S.images(code)).child(i.toString()).setValue(chunk).await() }
                onProgress((i + 1f) / chunks.size)
            }
            timed { db.getReference(S.room(code)).child(S.META).child(S.STATUS).setValue(S.OPEN).await() }
            cache(spec.imageHash, puzzle.image)
            open(code, uid, 0, spec, puzzle.image, name)
        }
    }

    override suspend fun joinRoom(code: String, name: String, onProgress: (Float) -> Unit): RoomSession {
        val c = RoomCodes.normalize(code) ?: throw OnlineError.NotFound()
        return online {
            val uid = signIn()
            val room = timed { db.getReference(S.room(c)).get().await() }
            if (!room.exists()) throw OnlineError.NotFound()
            when (room.child(S.META).child(S.STATUS).getValue(String::class.java)) {
                S.OPEN -> Unit
                S.PREPARING -> throw OnlineError.Failed("The host is still sending the picture. Try again in a moment.")
                else -> throw OnlineError.Closed()
            }
            val spec = room.child(S.SPEC).child(S.JSON).getValue(String::class.java)
                ?.let { runCatching { json.decodeFromString(PuzzleSpec.serializer(), it) }.getOrNull() }
                ?: throw OnlineError.Failed("That room's puzzle couldn't be read.")
            val seat = claimSeat(c, uid, name, room)
            val image = cached(spec.imageHash) ?: download(c, room, spec.imageHash, onProgress)
            open(c, uid, seat, spec, image, name)
        }
    }

    /** Opens the connection for the duration of [block]; closes it again if nothing came of it. */
    private suspend fun <T> online(block: suspend () -> T): T {
        db.goOnline()
        try {
            return block()
        } catch (e: OnlineError) {
            idle()
            throw e
        } catch (e: TimeoutCancellationException) {
            idle()
            throw OnlineError.Offline()
        } catch (e: CancellationException) {
            idle()
            throw e
        } catch (e: Exception) {
            idle()
            throw OnlineError.Failed()
        }
    }

    private fun idle() {
        if (openRooms == 0) db.goOffline()
    }

    private suspend fun <T> timed(block: suspend () -> T): T = withTimeout(TIMEOUT_MS) { block() }

    private suspend fun signIn(): String = timed {
        auth.currentUser?.uid ?: auth.signInAnonymously().await().user?.uid ?: throw OnlineError.Failed("Couldn't sign in.")
    }

    /** Creates the room under a fresh code. Rules refuse a code that's taken, so retry on refusal. */
    private suspend fun claimCode(uid: String, name: String, spec: PuzzleSpec, chunks: Int, bytes: Int): String {
        repeat(6) {
            val code = RoomCodes.generate()
            val room = mapOf(
                S.META to mapOf(
                    S.HOST to uid,
                    S.CREATED_AT to ServerValue.TIMESTAMP,
                    S.LAST_ACTIVE to ServerValue.TIMESTAMP,
                    S.STATUS to S.PREPARING,
                    S.CHUNKS to chunks,
                    S.BYTES to bytes,
                    S.VERSION to S.SCHEMA_VERSION,
                ),
                S.SPEC to mapOf(
                    S.JSON to json.encodeToString(PuzzleSpec.serializer(), spec),
                    S.ROWS to spec.rows,
                    S.COLS to spec.cols,
                    S.PIECES to spec.pieceCount,
                ),
                S.SEATS to mapOf("0" to uid),
                S.MEMBERS to mapOf(uid to mapOf(S.NAME to name, S.SEAT to 0, S.JOINED_AT to ServerValue.TIMESTAMP)),
            )
            val ok = try {
                timed { db.getReference(S.room(code)).setValue(room).await() }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) return code
        }
        throw OnlineError.Failed("Couldn't create a room. Check that the database rules are deployed.")
    }

    /** Takes a free seat (or the one this player already has). Two joiners racing for a seat: one is refused and tries the next. */
    private suspend fun claimSeat(code: String, uid: String, name: String, room: DataSnapshot): Int {
        val seats = (0 until S.MAX_SEATS).map { room.child(S.SEATS).child(it.toString()).getValue(String::class.java) }
        val mine = seats.indexOf(uid)
        val ref = db.getReference(S.room(code))
        if (mine >= 0) {
            timed { ref.child(S.MEMBERS).child(uid).child(S.NAME).setValue(name).await() }
            return mine
        }
        for (i in 0 until S.MAX_SEATS) {
            if (seats[i] != null) continue
            val update = mapOf(
                "${S.SEATS}/$i" to uid,
                "${S.MEMBERS}/$uid" to mapOf(S.NAME to name, S.SEAT to i, S.JOINED_AT to ServerValue.TIMESTAMP),
            )
            val ok = try {
                timed { ref.updateChildren(update).await() }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) return i
        }
        throw OnlineError.Full()
    }

    private suspend fun download(code: String, room: DataSnapshot, hash: String, onProgress: (Float) -> Unit): ByteArray {
        val n = (room.child(S.META).child(S.CHUNKS).value as? Number)?.toInt() ?: throw OnlineError.BadImage()
        val sb = StringBuilder()
        for (i in 0 until n) {
            val chunk = timed { db.getReference(S.images(code)).child(i.toString()).get().await() }.getValue(String::class.java)
                ?: throw OnlineError.BadImage()
            sb.append(chunk)
            onProgress((i + 1f) / n)
        }
        val bytes = runCatching { Base64.decode(sb.toString(), Base64.NO_WRAP) }.getOrNull() ?: throw OnlineError.BadImage()
        if (sha256(bytes) != hash) throw OnlineError.BadImage()
        cache(hash, bytes)
        return bytes
    }

    private suspend fun cached(hash: String): ByteArray? = withContext(Dispatchers.IO) {
        val f = File(cacheDir, "$hash.webp")
        if (!f.exists()) return@withContext null
        f.readBytes().takeIf { sha256(it) == hash }
    }

    private suspend fun cache(hash: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        runCatching { File(cacheDir, "$hash.webp").writeBytes(bytes) }
    }

    private fun open(code: String, uid: String, seat: Int, spec: PuzzleSpec, image: ByteArray, name: String): RoomSession {
        openRooms++
        return RtdbRoomSession(db, code, uid, seat, spec, image, name, heartbeatMs) {
            openRooms = (openRooms - 1).coerceAtLeast(0)
            idle()
        }
    }

    companion object {
        private const val TIMEOUT_MS = 20_000L

        /** Null when this build has no Firebase project (no google-services.json). */
        fun createOrNull(
            context: Context,
            databaseUrl: String?,
            maxPieces: Int,
            chunkChars: Int,
            heartbeatMs: Long,
        ): OnlineClient? {
            if (FirebaseApp.getApps(context).isEmpty()) return null
            return RtdbOnlineClient(context.applicationContext, databaseUrl, maxPieces, chunkChars, heartbeatMs)
        }

        internal fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
