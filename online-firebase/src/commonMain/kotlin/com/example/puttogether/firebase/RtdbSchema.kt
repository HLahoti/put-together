package com.example.puttogether.firebase

/**
 * Every Realtime Database path and field name, in one place. Must match
 * database.rules.json and tools/room-cleanup.
 *
 *   rooms/{code}/meta          host, createdAt, lastActive, status (preparing|open), chunks, bytes, v
 *   rooms/{code}/spec          json (PuzzleSpec), rows, cols, pieces
 *   rooms/{code}/seats/{0..7}  uid: claimed only while empty, a hard cap of 8 players
 *   rooms/{code}/members/{uid} name, seat, joinedAt
 *   rooms/{code}/pause         by, at: there while the puzzle is paused for everyone
 *   images/{code}/{i}          base64 chunks of the shared picture (members read)
 *   ops/{code}/{pushKey}       by, k (d=drop, t=tray), p, x, y, o, w ("1,2"), l
 *   presence/{code}/{uid}      name, seat, h (held piece), x, y, o (live drag), at
 *
 * Images, ops and presence live outside rooms/ so anyone with a code can read
 * the room to join, while only members can read the picture and the moves.
 */
internal object RtdbSchema {
    const val SCHEMA_VERSION = 1
    const val MAX_SEATS = 8

    fun room(code: String) = "rooms/$code"
    fun images(code: String) = "images/$code"
    fun ops(code: String) = "ops/$code"
    fun presence(code: String) = "presence/$code"

    const val META = "meta"
    const val SPEC = "spec"
    const val SEATS = "seats"
    const val MEMBERS = "members"
    const val PAUSE = "pause"

    // meta
    const val HOST = "host"
    const val CREATED_AT = "createdAt"
    const val LAST_ACTIVE = "lastActive"
    const val STATUS = "status"
    const val CHUNKS = "chunks"
    const val BYTES = "bytes"
    const val VERSION = "v"
    const val PREPARING = "preparing"
    const val OPEN = "open"

    // spec
    const val JSON = "json"
    const val ROWS = "rows"
    const val COLS = "cols"
    const val PIECES = "pieces"

    // members and presence
    const val NAME = "name"
    const val SEAT = "seat"
    const val JOINED_AT = "joinedAt"
    const val HOLD = "h"
    const val AT = "at"

    // ops
    const val BY = "by"
    const val KIND = "k"
    const val KIND_DROP = "d"
    const val KIND_TRAY = "t"
    const val PIECE = "p"
    const val X = "x"
    const val Y = "y"
    const val ROT = "o"
    const val WITH = "w"
    const val LOCK = "l"
}
