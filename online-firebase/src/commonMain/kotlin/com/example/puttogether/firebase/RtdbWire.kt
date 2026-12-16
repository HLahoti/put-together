package com.example.puttogether.firebase

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import com.example.puttogether.firebase.RtdbSchema as S

/**
 * What goes over the wire, shared by the Android and browser clients so they
 * always write and read the same shapes. Values are plain Kotlin: maps,
 * strings, numbers, booleans and null, as both Firebase SDKs hand them over.
 */
internal object RtdbWire {

    /** Firebase's placeholder for "the server's clock" (ServerValue.TIMESTAMP / serverTimestamp()). */
    val SERVER_TIME: Map<String, Any?> = mapOf(".sv" to "timestamp")

    /** A new room, written in one go; the rules refuse it if the code is taken. */
    fun newRoom(uid: String, name: String, specJson: String, spec: PuzzleSpec, chunks: Int, bytes: Int): Map<String, Any?> = mapOf(
        S.META to mapOf(
            S.HOST to uid,
            S.CREATED_AT to SERVER_TIME,
            S.LAST_ACTIVE to SERVER_TIME,
            S.STATUS to S.PREPARING,
            S.CHUNKS to chunks,
            S.BYTES to bytes,
            S.VERSION to S.SCHEMA_VERSION,
        ),
        S.SPEC to mapOf(
            S.JSON to specJson,
            S.ROWS to spec.rows,
            S.COLS to spec.cols,
            S.PIECES to spec.pieceCount,
        ),
        S.SEATS to mapOf("0" to uid),
        S.MEMBERS to mapOf(uid to member(name, 0)),
    )

    fun member(name: String, seat: Int): Map<String, Any?> = mapOf(S.NAME to name, S.SEAT to seat, S.JOINED_AT to SERVER_TIME)

    /** Takes seat [seat], relative to the room. Refused by the rules if someone got there first. */
    fun claimSeat(seat: Int, uid: String, name: String): Map<String, Any?> = mapOf(
        "${S.SEATS}/$seat" to uid,
        "${S.MEMBERS}/$uid" to member(name, seat),
    )

    /** Who sits where, by seat number; null for an empty seat. */
    fun seats(room: Any?): List<String?> {
        val seats = child(room, S.SEATS)
        return (0 until S.MAX_SEATS).map { child(seats, it.toString()) as? String }
    }

    /** What leaving writes, relative to the database root. */
    fun leave(code: String, selfId: String, seat: Int, othersSeated: Boolean): Map<String, Any?> =
        if (othersSeated) {
            mapOf(
                "${S.room(code)}/${S.SEATS}/$seat" to null,
                "${S.room(code)}/${S.MEMBERS}/$selfId" to null,
                "${S.presence(code)}/$selfId" to null,
            )
        } else {
            // Last one out deletes everything, so the free tier's 1 GB doesn't fill with old rooms.
            mapOf(
                S.room(code) to null,
                S.images(code) to null,
                S.ops(code) to null,
                S.presence(code) to null,
            )
        }

    fun othersSeated(seats: List<String?>, selfId: String): Boolean = seats.any { it != null && it != selfId }

    fun presence(name: String, seat: Int, holding: Int?, drag: Transform?): Map<String, Any?> = mapOf(
        S.NAME to name,
        S.SEAT to seat,
        S.HOLD to holding,
        S.X to drag?.x,
        S.Y to drag?.y,
        S.ROT to drag?.rot,
        S.AT to SERVER_TIME,
    )

    /** The live-drag part of presence, for an update. */
    fun drag(t: Transform?): Map<String, Any?> = mapOf(S.X to t?.x, S.Y to t?.y, S.ROT to t?.rot)

    /** rooms/{code}/pause while [uid]'s pause holds; removing it continues. */
    fun pause(uid: String): Map<String, Any?> = mapOf(S.BY to uid, S.AT to SERVER_TIME)

    /** Who paused the room, from rooms/{code}/pause; null when it isn't paused. */
    fun pausedBy(value: Any?): String? = if (value == null) null else child(value, S.BY) as? String ?: ""

    /** Whether anyone but [selfId] is in presence/{code}. */
    fun othersPresent(value: Any?, selfId: String): Boolean = entries(value).any { it.first != selfId }

    class Seat(val name: String, val seat: Int)
    class Presence(val holding: Int?, val drag: Transform?)

    /** rooms/{code}/members, by uid. */
    fun members(value: Any?): Map<String, Seat> = entries(value).mapNotNull { (uid, m) ->
        val seat = int(child(m, S.SEAT)) ?: return@mapNotNull null
        uid to Seat(child(m, S.NAME) as? String ?: "Player", seat)
    }.toMap()

    /** presence/{code}, by uid. */
    fun presences(value: Any?): Map<String, Presence> = entries(value).associate { (uid, p) ->
        val x = double(child(p, S.X))
        val y = double(child(p, S.Y))
        val o = int(child(p, S.ROT)) ?: 0
        uid to Presence(int(child(p, S.HOLD)), if (x != null && y != null) Transform(x, y, o and 3) else null)
    }

    fun encode(op: BoardOp, by: String): Map<String, Any?> = when (op) {
        is BoardOp.Drop -> mapOf(
            S.BY to by,
            S.KIND to S.KIND_DROP,
            S.PIECE to op.piece,
            S.X to op.t.x,
            S.Y to op.t.y,
            S.ROT to op.t.rot,
            S.WITH to op.with.joinToString(","),
            S.LOCK to op.lock,
        )
        is BoardOp.ToTray -> mapOf(S.BY to by, S.KIND to S.KIND_TRAY, S.PIECE to op.piece)
    }

    /** Null for anything that isn't a well-formed op (it is skipped). */
    fun decode(value: Any?): BoardOp? {
        val piece = int(child(value, S.PIECE)) ?: return null
        return when (child(value, S.KIND) as? String) {
            S.KIND_DROP -> {
                val x = double(child(value, S.X)) ?: return null
                val y = double(child(value, S.Y)) ?: return null
                val o = int(child(value, S.ROT)) ?: 0
                val with = (child(value, S.WITH) as? String).orEmpty()
                    .split(',').mapNotNull { it.trim().toIntOrNull() }
                val lock = child(value, S.LOCK) == true
                BoardOp.Drop(piece, Transform(x, y, o and 3), with, lock)
            }
            S.KIND_TRAY -> BoardOp.ToTray(piece)
            else -> null
        }
    }

    // ── Reading values ──
    // Both SDKs turn a node whose keys are 0, 1, 2… into a list, so every
    // lookup accepts either shape.

    fun child(value: Any?, key: String): Any? = when (value) {
        is Map<*, *> -> value[key]
        is List<*> -> key.toIntOrNull()?.let { value.getOrNull(it) }
        else -> null
    }

    fun entries(value: Any?): List<Pair<String, Any?>> = when (value) {
        is Map<*, *> -> value.entries.mapNotNull { (k, v) -> (k as? String)?.let { it to v } }
        is List<*> -> value.mapIndexedNotNull { i, v -> v?.let { i.toString() to it } }
        else -> emptyList()
    }

    fun int(v: Any?): Int? = (v as? Number)?.toInt()
    fun double(v: Any?): Double? = (v as? Number)?.toDouble()
}
