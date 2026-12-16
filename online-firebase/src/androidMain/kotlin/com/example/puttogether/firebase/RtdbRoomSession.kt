package com.example.puttogether.firebase

import android.os.Handler
import android.os.Looper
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
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One joined room on Realtime Database. Firebase calls back on the main
 * thread, which is also where the play screen calls in, so no locking.
 *
 * Listeners stay attached for the life of the room: re-attaching would
 * download everything again and spend the free tier's bandwidth.
 */
internal class RtdbRoomSession(
    private val db: FirebaseDatabase,
    override val code: String,
    override val selfId: String,
    override val seat: Int,
    override val spec: PuzzleSpec,
    override val image: ByteArray,
    private val name: String,
    private val heartbeatMs: Long,
    private val onClosed: () -> Unit,
) : RoomSession {

    private val main = Handler(Looper.getMainLooper())
    private val roomRef = db.getReference(S.room(code))
    private val opsRef = db.getReference(S.ops(code))
    private val presenceRef = db.getReference(S.presence(code))
    private val myPresence = presenceRef.child(selfId)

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
    private val attached = ArrayList<Pair<Query, Any>>()
    private var onRejected: ((String) -> Unit)? = null
    private var holding: Int? = null
    private var drag: Transform? = null
    private var closed = false

    /** True while leave() runs: a close() meanwhile waits for it (closing may take the connection offline). */
    private var leaving = false

    private val heartbeat = object : Runnable {
        override fun run() {
            if (closed) return
            roomRef.child(S.META).child(S.LAST_ACTIVE).setValue(ServerValue.TIMESTAMP)
            main.postDelayed(this, heartbeatMs)
        }
    }

    init {
        value(db.getReference(".info/connected")) { snap ->
            val connected = snap.getValue(Boolean::class.java) == true
            _state.update { it.copy(connected = connected) }
            // Presence is re-written on every reconnect, with its removal armed for the next drop.
            if (connected) {
                myPresence.onDisconnect().removeValue()
                writePresence()
            }
        }
        value(roomRef.child(S.MEMBERS)) { snap ->
            members = RtdbWire.members(snap.value)
            publish()
        }
        value(roomRef.child(S.META)) { snap ->
            if (!snap.exists()) _state.update { it.copy(status = RoomStatus.CLOSED) }
        }
        value(presenceRef) { snap ->
            presence = RtdbWire.presences(snap.value)
            publish()
        }
        value(roomRef.child(S.PAUSE)) { snap ->
            pausedBy = RtdbWire.pausedBy(snap.value)
            pauseKnown = true
            publish()
        }
        main.postDelayed(heartbeat, heartbeatMs)
    }

    override fun listen(onOp: (key: String, op: BoardOp) -> Unit, onRejected: (key: String) -> Unit) {
        this.onRejected = onRejected
        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                if (closed) return
                val key = snapshot.key ?: return
                RtdbWire.decode(snapshot.value)?.let { onOp(key, it) }
            }
            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onChildRemoved(snapshot: DataSnapshot) = Unit
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onCancelled(error: DatabaseError) {
                // Reading ops was refused: this player is no longer a member.
                _state.update { it.copy(status = RoomStatus.CLOSED) }
            }
        }
        val q = opsRef.orderByKey()
        q.addChildEventListener(listener)
        attached += q to listener
    }

    override fun send(op: BoardOp): String {
        val ref = opsRef.push()
        val key = ref.key ?: error("push key")
        ref.setValue(RtdbWire.encode(op, selfId)).addOnFailureListener {
            main.post { if (!closed) onRejected?.invoke(key) }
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
        myPresence.updateChildren(RtdbWire.drag(t))
    }

    override fun setPaused(paused: Boolean) {
        if (closed) return
        val ref = roomRef.child(S.PAUSE)
        if (paused) ref.setValue(RtdbWire.pause(selfId)) else ref.removeValue()
    }

    override suspend fun pauseIfAlone() {
        if (closed) return
        val snap = withTimeoutOrNull(5_000) { presenceRef.get().await() } ?: return
        if (!RtdbWire.othersPresent(snap.value, selfId)) setPaused(true)
    }

    override suspend fun leave() {
        if (closed || leaving) return
        leaving = true
        try {
            val seats = withTimeoutOrNull(10_000) { roomRef.child(S.SEATS).get().await() }
            // Unknown (timed out): assume others are there, so nobody's room is deleted by mistake.
            val othersSeated = seats == null || RtdbWire.othersSeated(RtdbWire.seats(mapOf(S.SEATS to seats.value)), selfId)
            val update = RtdbWire.leave(code, selfId, seat, othersSeated)
            // Write before closing: closing the last room takes the connection offline.
            withTimeoutOrNull(10_000) { db.reference.updateChildren(update).await() }
        } finally {
            leaving = false
            close()
        }
    }

    override fun close() {
        if (closed || leaving) return
        closed = true
        main.removeCallbacks(heartbeat)
        for ((q, l) in attached) {
            when (l) {
                is ValueEventListener -> q.removeEventListener(l)
                is ChildEventListener -> q.removeEventListener(l)
            }
        }
        attached.clear()
        myPresence.removeValue()
        myPresence.onDisconnect().cancel()
        onClosed()
    }

    private fun writePresence() {
        myPresence.setValue(RtdbWire.presence(name, seat, holding, drag))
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

    private fun value(ref: DatabaseReference, onData: (DataSnapshot) -> Unit) {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!closed) onData(snapshot)
            }
            override fun onCancelled(error: DatabaseError) = Unit
        }
        ref.addValueEventListener(listener)
        attached += ref to listener
    }
}
