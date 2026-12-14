package com.example.puttogether.online

import com.example.puttogether.core.online.RoomSession

/**
 * Joined rooms, by code. The lobby joins and puts the session here; the room
 * screen takes it. After process death the room screen finds nothing and
 * rejoins with the same code (the seat is kept).
 */
class RoomHolder {
    private val rooms = HashMap<String, RoomSession>()

    fun put(room: RoomSession) {
        rooms[room.code] = room
    }

    fun get(code: String): RoomSession? = rooms[code]

    fun remove(code: String): RoomSession? = rooms.remove(code)
}
