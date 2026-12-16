package com.example.puttogether.firebase

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.online.Member
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.RoomState
import com.example.puttogether.core.online.RoomStatus
import com.example.puttogether.core.session.Peer
import com.example.puttogether.core.session.TablePause
import com.example.puttogether.firebase.RtdbSchema as S
import com.example.puttogether.firebase.js.DataSnapshot
import com.example.puttogether.firebase.js.Database
import com.example.puttogether.firebase.js.Query
import com.example.puttogether.firebase.js.callJs
import com.example.puttogether.firebase.js.fromJs
import com.example.puttogether.firebase.js.get
import com.example.puttogether.firebase.js.onChildAdded
import com.example.puttogether.firebase.js.onDisconnect
import com.example.puttogether.firebase.js.onValue
import com.example.puttogether.firebase.js.orderByKey
import com.example.puttogether.firebase.js.push
import com.example.puttogether.firebase.js.query
import com.example.puttogether.firebase.js.ref
import com.example.puttogether.firebase.js.remove
import com.example.puttogether.firebase.js.set
import com.example.puttogether.firebase.js.toJs
import com.example.puttogether.firebase.js.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.await
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One joined room, from the browser. The twin of the Android RtdbRoomSession:
 * the page's single thread is where Firebase calls back and where the play
 * screen calls in, so no locking.
 *
 * Listeners stay attached for the life of the room: re-attaching would
 * download everything again and spend the free tier's bandwidth.
 */
internal class WebRtdbRoomSession(
    private val db: Database,
    override val code: String,
    override val selfId: String,
    override val seat: Int,
    override val spec: PuzzleSpec,
    override val image: ByteArray,
    private val name: String,
    private val heartbeatMs: Long,
    private val onClosed: () -> Unit,
) : RoomSession {

    private val roomPath = S.room(code)
    private val opsRef = ref(db, S.ops(code))
    private val myPresence = ref(db, "${S.presence(code)}/$selfId")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(RoomState())
    override val state: StateFlow<RoomState> = _state.asStateFlow()

    private val _peers = MutableStateFlow<List<Peer>>(emptyList())
    override val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    private val _pause = MutableStateFlow<TablePause?>(null)
    override val pause: StateFlow<TablePause?> = _pause.asStateFlow()

    private var members = emptyMap<String, RtdbWire.Seat>()

    /** Who paused the room ("" if unknown), null while it runs; [pauseKnown] once the room has said. */
    private var pausedBy: String? = null
    private var pauseKnown = false
    private var presence = emptyMap<String, RtdbWire.Presence>()

    /** Detach functions of the listeners. */
    private val attached = ArrayList<JsAny>()
    private var onRejected: ((String) -> Unit)? = null
    private var holding: Int? = null
    private var drag: Transform? = null
    private var closed = false

    /** True while leave() runs: a close() meanwhile waits for it (closing may take the connection offline). */
    private var leaving = false

    init {
        value(ref(db, ".info/connected")) { snap ->
            val connected = fromJs(snap.`val`()) == true
            _state.update { it.copy(connected = connected) }
            // Presence is re-written on every reconnect, with its removal armed for the next drop.
            if (connected) {
                onDisconnect(myPresence).remove()
                writePresence()
            }
        }
        value(ref(db, "$roomPath/${S.MEMBERS}")) { snap ->
            members = RtdbWire.members(fromJs(snap.`val`()))
            publish()
        }
        value(ref(db, "$roomPath/${S.META}")) { snap ->
            if (!snap.exists()) _state.update { it.copy(status = RoomStatus.CLOSED) }
        }
        value(ref(db, S.presence(code))) { snap ->
            presence = RtdbWire.presences(fromJs(snap.`val`()))
            publish()
        }
        value(ref(db, "$roomPath/${S.PAUSE}")) { snap ->
            pausedBy = RtdbWire.pausedBy(fromJs(snap.`val`()))
            pauseKnown = true
            publish()
        }
        scope.launch {
            while (isActive) {
                delay(heartbeatMs)
                if (closed) break
                set(ref(db, "$roomPath/${S.META}/${S.LAST_ACTIVE}"), toJs(RtdbWire.SERVER_TIME))
            }
        }
    }

    override fun listen(onOp: (key: String, op: BoardOp) -> Unit, onRejected: (key: String) -> Unit) {
        this.onRejected = onRejected
        attached += onChildAdded(
            query(opsRef, orderByKey()),
            { snapshot, _ ->
                if (!closed) {
                    val key = snapshot.key
                    if (key != null) RtdbWire.decode(fromJs(snapshot.`val`()))?.let { onOp(key, it) }
                }
            },
            {
                // Reading ops was refused: this player is no longer a member.
                _state.update { it.copy(status = RoomStatus.CLOSED) }
            },
        )
    }

    override fun send(op: BoardOp): String {
        val child = push(opsRef)
        val key = child.key ?: error("push key")
        // Written now, not in the coroutine, so it goes out before a release that follows it.
        val write = set(child, toJs(RtdbWire.encode(op, selfId)))
        scope.launch {
            try {
                write.await<JsAny?>()
            } catch (e: Throwable) {
                if (!closed) onRejected?.invoke(key)
            }
        }
        return key
    }

    override fun hold(piece: Int?) {
        if (closed || piece == holding) return
        holding = piece
        if (piece == null) drag = null
        writePresence()
    }

    override fun dragTo(t: Transform?) {
        if (closed || t == drag) return
        drag = t
        update(myPresence, toJs(RtdbWire.drag(t))!!)
    }

    override fun setPaused(paused: Boolean) {
        if (closed) return
        val pauseRef = ref(db, "$roomPath/${S.PAUSE}")
        if (paused) set(pauseRef, toJs(RtdbWire.pause(selfId))) else remove(pauseRef)
    }

    override suspend fun pauseIfAlone() {
        if (closed) return
        val snap = withTimeoutOrNull(5_000) { get(ref(db, S.presence(code))).await() } ?: return
        if (!RtdbWire.othersPresent(fromJs(snap.`val`()), selfId)) setPaused(true)
    }

    override suspend fun leave() {
        if (closed || leaving) return
        leaving = true
        try {
            val seats = withTimeoutOrNull(10_000) { get(ref(db, "$roomPath/${S.SEATS}")).await() }
            // Unknown (timed out): assume others are there, so nobody's room is deleted by mistake.
            val othersSeated = seats == null ||
                RtdbWire.othersSeated(RtdbWire.seats(mapOf(S.SEATS to fromJs(seats.`val`()))), selfId)
            val update = RtdbWire.leave(code, selfId, seat, othersSeated)
            // Write before closing: closing the last room takes the connection offline.
            withTimeoutOrNull(10_000) { update(ref(db, "/"), toJs(update)!!).await<JsAny?>() }
        } finally {
            leaving = false
            close()
        }
    }

    override fun close() {
        if (closed || leaving) return
        closed = true
        scope.cancel()
        attached.forEach(::callJs)
        attached.clear()
        remove(myPresence)
        onDisconnect(myPresence).cancel()
        onClosed()
    }

    private fun writePresence() {
        set(myPresence, toJs(RtdbWire.presence(name, seat, holding, drag)))
    }

    private fun publish() {
        _peers.value = presence.entries
            .filter { it.key != selfId }
            .mapNotNull { (uid, p) ->
                val m = members[uid] ?: return@mapNotNull null
                Peer(uid, m.name, m.seat, p.holding, p.drag)
            }
            .sortedBy { it.seat }
        _state.update { s ->
            s.copy(
                members = members.map { (uid, m) -> Member(uid, m.name, m.seat, uid == selfId || presence.containsKey(uid)) }
                    .sortedBy { it.seat },
            )
        }
        if (pauseKnown) {
            val by = pausedBy
            _pause.value = TablePause(by != null, if (by == null || by == selfId) null else members[by]?.name ?: "Someone")
        }
    }

    private fun value(q: Query, onData: (DataSnapshot) -> Unit) {
        attached += onValue(q, { snap -> if (!closed) onData(snap) }, { })
    }
}
