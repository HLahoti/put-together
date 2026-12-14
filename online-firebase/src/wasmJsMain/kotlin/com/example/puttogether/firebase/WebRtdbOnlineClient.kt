package com.example.puttogether.firebase

import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.core.online.OnlineError
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.SharedPuzzle
import com.example.puttogether.firebase.RtdbSchema as S
import com.example.puttogether.firebase.js.Auth
import com.example.puttogether.firebase.js.Database
import com.example.puttogether.firebase.js.connectAuthEmulator
import com.example.puttogether.firebase.js.connectDatabaseEmulator
import com.example.puttogether.firebase.js.fromJs
import com.example.puttogether.firebase.js.get
import com.example.puttogether.firebase.js.getAuth
import com.example.puttogether.firebase.js.getDatabase
import com.example.puttogether.firebase.js.goOffline
import com.example.puttogether.firebase.js.goOnline
import com.example.puttogether.firebase.js.initializeApp
import com.example.puttogether.firebase.js.ref
import com.example.puttogether.firebase.js.set
import com.example.puttogether.firebase.js.signInAnonymously
import com.example.puttogether.firebase.js.toJs
import com.example.puttogether.firebase.js.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.js.Promise

/** A Firebase web app's settings, from the Firebase console (they are not secret). */
class WebFirebaseConfig(
    val apiKey: String,
    val authDomain: String,
    val databaseUrl: String,
    val projectId: String,
    val appId: String,
    /** Set to use the local emulators instead (`firebase emulators:start --only database,auth`). */
    val emulatorHost: String? = null,
    val databasePort: Int = 9000,
    val authPort: Int = 9099,
) {
    companion object {
        /** The emulators' demo project, as FirebaseEmulator uses on Android. */
        fun emulator(host: String, databasePort: Int = 9000, authPort: Int = 9099) = WebFirebaseConfig(
            apiKey = "demo-api-key",
            authDomain = "$host:$authPort",
            databaseUrl = "http://$host:$databasePort?ns=${FIREBASE_EMULATOR_PROJECT}-default-rtdb",
            projectId = FIREBASE_EMULATOR_PROJECT,
            appId = "1:000000000000:web:0000000000000000",
            emulatorHost = host,
            databasePort = databasePort,
            authPort = authPort,
        )

        const val FIREBASE_EMULATOR_PROJECT = "demo-puttogether"
    }
}

/**
 * Rooms on Firebase Realtime Database from the browser: the twin of the
 * Android RtdbOnlineClient, over the Firebase JS SDK, with the same database
 * layout and wire format (RtdbSchema, RtdbWire). The connection opens only
 * while a room is in use, because Spark allows 100 simultaneous connections.
 */
class WebRtdbOnlineClient(
    private val config: WebFirebaseConfig,
    private val maxPieces: Int,
    private val chunkChars: Int,
    private val heartbeatMs: Long,
) : OnlineClient {

    override val isConfigured: Boolean = true

    private val app by lazy {
        initializeApp(
            toJs(
                mapOf(
                    "apiKey" to config.apiKey,
                    "authDomain" to config.authDomain,
                    "databaseURL" to config.databaseUrl,
                    "projectId" to config.projectId,
                    "appId" to config.appId,
                ),
            )!!,
            "put-together",
        )
    }
    private val db: Database by lazy {
        getDatabase(app, config.databaseUrl).also { db ->
            config.emulatorHost?.let { connectDatabaseEmulator(db, it, config.databasePort) }
        }
    }
    private val auth: Auth by lazy {
        getAuth(app).also { auth ->
            // Without its warning banner: it is an extra element over the page, and this is only ever local testing.
            config.emulatorHost?.let { connectAuthEmulator(auth, "http://$it:${config.authPort}", toJs(mapOf("disableWarnings" to true))) }
        }
    }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var openRooms = 0

    override suspend fun createRoom(puzzle: SharedPuzzle, name: String, onProgress: (Float) -> Unit): RoomSession {
        val spec = puzzle.spec
        if (spec.pieceCount > maxPieces) throw OnlineError.TooLarge(maxPieces)
        return online {
            val uid = signIn()
            val chunks = Base64.encode(puzzle.image).chunked(chunkChars)
            val code = claimCode(uid, name, spec, chunks.size, puzzle.image.size)
            for ((i, chunk) in chunks.withIndex()) {
                timed { set(ref(db, "${S.images(code)}/$i"), toJs(chunk)).await() }
                onProgress((i + 1f) / chunks.size)
            }
            timed { set(ref(db, "${S.room(code)}/${S.META}/${S.STATUS}"), toJs(S.OPEN)).await() }
            open(code, uid, 0, spec, puzzle.image, name)
        }
    }

    override suspend fun joinRoom(code: String, name: String, onProgress: (Float) -> Unit): RoomSession {
        val c = RoomCodes.normalize(code) ?: throw OnlineError.NotFound()
        return online {
            val uid = signIn()
            val snap = timed { get(ref(db, S.room(c))).await() }
            if (!snap.exists()) throw OnlineError.NotFound()
            val room = fromJs(snap.`val`())
            val meta = RtdbWire.child(room, S.META)
            when (RtdbWire.child(meta, S.STATUS) as? String) {
                S.OPEN -> Unit
                S.PREPARING -> throw OnlineError.Failed("The host is still sending the picture. Try again in a moment.")
                else -> throw OnlineError.Closed()
            }
            val spec = (RtdbWire.child(RtdbWire.child(room, S.SPEC), S.JSON) as? String)
                ?.let { runCatching { json.decodeFromString(PuzzleSpec.serializer(), it) }.getOrNull() }
                ?: throw OnlineError.Failed("That room's puzzle couldn't be read.")
            val seat = claimSeat(c, uid, name, room)
            val chunks = RtdbWire.int(RtdbWire.child(meta, S.CHUNKS)) ?: throw OnlineError.BadImage()
            val image = download(c, chunks, spec.imageHash, onProgress)
            open(c, uid, seat, spec, image, name)
        }
    }

    /** Opens the connection for the duration of [block]; closes it again if nothing came of it. */
    private suspend fun <T> online(block: suspend () -> T): T {
        goOnline(db)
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
        } catch (e: Throwable) {
            idle()
            throw OnlineError.Failed()
        }
    }

    private fun idle() {
        if (openRooms == 0) goOffline(db)
    }

    private suspend fun <T> timed(block: suspend () -> T): T = withTimeout(TIMEOUT_MS) { block() }

    private suspend fun signIn(): String = timed {
        // A browser keeps its anonymous user between visits, so a reload rejoins the same seat.
        auth.authStateReady().await<JsAny?>()
        auth.currentUser?.uid ?: signInAnonymously(auth).await().user.uid
    }

    /** Creates the room under a fresh code. Rules refuse a code that's taken, so retry on refusal. */
    private suspend fun claimCode(uid: String, name: String, spec: PuzzleSpec, chunks: Int, bytes: Int): String {
        repeat(6) {
            val code = RoomCodes.generate()
            val room = RtdbWire.newRoom(uid, name, json.encodeToString(PuzzleSpec.serializer(), spec), spec, chunks, bytes)
            if (attempt { set(ref(db, S.room(code)), toJs(room)).await() }) return code
        }
        throw OnlineError.Failed("Couldn't create a room. Check that the database rules are deployed.")
    }

    /** Takes a free seat (or the one this player already has). Two joiners racing for a seat: one is refused and tries the next. */
    private suspend fun claimSeat(code: String, uid: String, name: String, room: Any?): Int {
        val seats = RtdbWire.seats(room)
        val mine = seats.indexOf(uid)
        if (mine >= 0) {
            timed { set(ref(db, "${S.room(code)}/${S.MEMBERS}/$uid/${S.NAME}"), toJs(name)).await() }
            return mine
        }
        for (i in 0 until S.MAX_SEATS) {
            if (seats[i] != null) continue
            if (attempt { update(ref(db, S.room(code)), toJs(RtdbWire.claimSeat(i, uid, name))!!).await() }) return i
        }
        throw OnlineError.Full()
    }

    /** True if the write went through, false if it was refused. */
    private suspend fun attempt(write: suspend () -> JsAny?): Boolean = try {
        timed { write() }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        false
    }

    private suspend fun download(code: String, chunks: Int, hash: String, onProgress: (Float) -> Unit): ByteArray {
        val sb = StringBuilder()
        for (i in 0 until chunks) {
            val chunk = timed { get(ref(db, "${S.images(code)}/$i")).await() }.`val`()?.let { fromJs(it) } as? String
                ?: throw OnlineError.BadImage()
            sb.append(chunk)
            onProgress((i + 1f) / chunks)
        }
        val bytes = runCatching { Base64.decode(sb.toString()) }.getOrNull() ?: throw OnlineError.BadImage()
        if (sha256Hex(bytes) != hash) throw OnlineError.BadImage()
        return bytes
    }

    private fun open(code: String, uid: String, seat: Int, spec: PuzzleSpec, image: ByteArray, name: String): RoomSession {
        openRooms++
        return WebRtdbRoomSession(db, code, uid, seat, spec, image, name, heartbeatMs) {
            openRooms = (openRooms - 1).coerceAtLeast(0)
            idle()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}

/** The browser's SHA-256, as lowercase hex (what `spec.imageHash` holds). */
private suspend fun sha256Hex(bytes: ByteArray): String {
    val data = toUint8Array(bytes.size)
    for (i in bytes.indices) setByte(data, i, bytes[i].toInt())
    return digestHex(data).await<JsString>().toString()
}

private fun toUint8Array(size: Int): JsAny = js("new Uint8Array(size)")

private fun setByte(a: JsAny, i: Int, v: Int): Unit = js("{ a[i] = v & 255; }")

private fun digestHex(data: JsAny): Promise<JsString> = js(
    "crypto.subtle.digest('SHA-256', data).then(h => Array.from(new Uint8Array(h)).map(b => b.toString(16).padStart(2, '0')).join(''))",
)
