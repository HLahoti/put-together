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

    private class Seat(val name: String, val seat: Int)
    private class Presence(val holding: Int?, val drag: Transform?)

    private var members = emptyMap<String, Seat>()
    private var presence = emptyMap<String, Presence>()
    private val attached = ArrayList<Pair<Query, Any>>()
    private var onRejected: ((String) -> Unit)? = null
    private var holding: Int? = null
    private var drag: Transform? = null
    private var closed = false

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
            members = snap.children.mapNotNull { m ->
                val uid = m.key ?: return@mapNotNull null
                val seat = (m.child(S.SEAT).value as? Number)?.toInt() ?: return@mapNotNull null
                uid to Seat(m.child(S.NAME).getValue(String::class.java) ?: "Player", seat)
            }.toMap()
            publish()
        }
        value(roomRef.child(S.META)) { snap ->
            if (!snap.exists()) _state.update { it.copy(status = RoomStatus.CLOSED) }
        }
        value(presenceRef) { snap ->
            presence = snap.children.mapNotNull { p ->
                val uid = p.key ?: return@mapNotNull null
                val h = (p.child(S.HOLD).value as? Number)?.toInt()
                val x = (p.child(S.X).value as? Number)?.toDouble()
                val y = (p.child(S.Y).value as? Number)?.toDouble()
                val o = (p.child(S.ROT).value as? Number)?.toInt() ?: 0
                uid to Presence(h, if (x != null && y != null) Transform(x, y, o and 3) else null)
            }.toMap()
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
                decode(snapshot)?.let { onOp(key, it) }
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
        ref.setValue(encode(op)).addOnFailureListener {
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
        val update = HashMap<String, Any?>()
        update[S.X] = t?.x
        update[S.Y] = t?.y
        update[S.ROT] = t?.rot
        myPresence.updateChildren(update)
    }

    override suspend fun leave() {
        if (closed) return
        val seats = withTimeoutOrNull(10_000) { roomRef.child(S.SEATS).get().await() }
        val othersSeated = seats == null || (0 until S.MAX_SEATS).any { i ->
            val uid = seats.child(i.toString()).getValue(String::class.java)
            uid != null && uid != selfId
        }
        val update = HashMap<String, Any?>()
        if (othersSeated) {
            update["${S.room(code)}/${S.SEATS}/$seat"] = null
            update["${S.room(code)}/${S.MEMBERS}/$selfId"] = null
            update["${S.presence(code)}/$selfId"] = null
        } else {
            // Last one out deletes everything, so the free tier's 1 GB doesn't fill with old rooms.
            update[S.room(code)] = null
            update[S.images(code)] = null
            update[S.ops(code)] = null
            update[S.presence(code)] = null
        }
        // Write before closing: closing the last room takes the connection offline.
        withTimeoutOrNull(10_000) { db.reference.updateChildren(update).await() }
        close()
    }

    override fun close() {
        if (closed) return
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
        val d = drag
        myPresence.setValue(
            mapOf(
                S.NAME to name,
                S.SEAT to seat,
                S.HOLD to holding,
                S.X to d?.x,
                S.Y to d?.y,
                S.ROT to d?.rot,
                S.AT to ServerValue.TIMESTAMP,
            ),
        )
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

    private fun encode(op: BoardOp): Map<String, Any> = when (op) {
        is BoardOp.Drop -> mapOf(
            S.BY to selfId,
            S.KIND to S.KIND_DROP,
            S.PIECE to op.piece,
            S.X to op.t.x,
            S.Y to op.t.y,
            S.ROT to op.t.rot,
            S.WITH to op.with.joinToString(","),
            S.LOCK to op.lock,
        )
        is BoardOp.ToTray -> mapOf(S.BY to selfId, S.KIND to S.KIND_TRAY, S.PIECE to op.piece)
    }

    private fun decode(s: DataSnapshot): BoardOp? {
        val piece = (s.child(S.PIECE).value as? Number)?.toInt() ?: return null
        return when (s.child(S.KIND).getValue(String::class.java)) {
            S.KIND_DROP -> {
                val x = (s.child(S.X).value as? Number)?.toDouble() ?: return null
                val y = (s.child(S.Y).value as? Number)?.toDouble() ?: return null
                val o = (s.child(S.ROT).value as? Number)?.toInt() ?: 0
                val with = s.child(S.WITH).getValue(String::class.java).orEmpty()
                    .split(',').mapNotNull { it.trim().toIntOrNull() }
                val lock = s.child(S.LOCK).getValue(Boolean::class.java) == true
                BoardOp.Drop(piece, Transform(x, y, o and 3), with, lock)
            }
            S.KIND_TRAY -> BoardOp.ToTray(piece)
            else -> null
        }
    }
}
