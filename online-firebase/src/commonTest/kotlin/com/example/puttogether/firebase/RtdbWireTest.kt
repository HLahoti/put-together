package com.example.puttogether.firebase

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.model.Transform
import com.example.puttogether.firebase.RtdbSchema as S
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RtdbWireTest {

    @Test
    fun opsRoundTrip() {
        val drop = BoardOp.Drop(7, Transform(0.1 + 0.2, -3.25, 3), listOf(2, 9), lock = true)
        assertEquals(drop, RtdbWire.decode(RtdbWire.encode(drop, "me")))
        val tray = BoardOp.ToTray(4)
        assertEquals(tray, RtdbWire.decode(RtdbWire.encode(tray, "me")))
    }

    @Test
    fun opsReadWhateverNumberTypeTheSdkGives() {
        // Android gives Longs for whole numbers; the browser gives Doubles.
        val fromAndroid = mapOf(S.KIND to S.KIND_DROP, S.PIECE to 3L, S.X to 1L, S.Y to 2.5, S.ROT to 1L, S.WITH to "", S.LOCK to false)
        val fromWeb = mapOf(S.KIND to S.KIND_DROP, S.PIECE to 3.0, S.X to 1.0, S.Y to 2.5, S.ROT to 1.0, S.WITH to "", S.LOCK to false)
        val expected = BoardOp.Drop(3, Transform(1.0, 2.5, 1), emptyList(), lock = false)
        assertEquals(expected, RtdbWire.decode(fromAndroid))
        assertEquals(expected, RtdbWire.decode(fromWeb))
    }

    @Test
    fun malformedOpsAreSkipped() {
        assertNull(RtdbWire.decode(null))
        assertNull(RtdbWire.decode(mapOf(S.KIND to S.KIND_DROP, S.PIECE to 1)))
        assertNull(RtdbWire.decode(mapOf(S.KIND to "?", S.PIECE to 1)))
    }

    @Test
    fun seatsReadAsListOrMap() {
        // Seats 0 and 1 taken: the SDKs hand that over as a list.
        assertEquals(listOf("a", "b", null, null, null, null, null, null), RtdbWire.seats(mapOf(S.SEATS to listOf("a", "b"))))
        // Seat 0 empty and 3 taken: a map.
        assertEquals("c", RtdbWire.seats(mapOf(S.SEATS to mapOf("3" to "c")))[3])
        assertTrue(RtdbWire.seats(null).all { it == null })
    }

    @Test
    fun lastOneOutDeletesTheRoom() {
        assertFalse(RtdbWire.othersSeated(listOf("me", null), "me"))
        assertTrue(RtdbWire.othersSeated(listOf("me", "you"), "me"))
        assertEquals(setOf(S.room("ABCDEF"), S.images("ABCDEF"), S.ops("ABCDEF"), S.presence("ABCDEF")), RtdbWire.leave("ABCDEF", "me", 0, false).keys)
        assertEquals(3, RtdbWire.leave("ABCDEF", "me", 2, true).size)
    }

    @Test
    fun presenceWithAndWithoutDrag() {
        val p = RtdbWire.presences(
            mapOf(
                "u1" to mapOf(S.HOLD to 5.0, S.X to 1.0, S.Y to 2.0, S.ROT to 2.0),
                "u2" to mapOf(S.NAME to "x"),
            ),
        )
        assertEquals(5, p.getValue("u1").holding)
        assertEquals(Transform(1.0, 2.0, 2), p.getValue("u1").drag)
        assertNull(p.getValue("u2").drag)
    }

    @Test
    fun pauseSaysWhoPausedAndWhetherOthersAreHere() {
        assertEquals("u1", RtdbWire.pausedBy(RtdbWire.pause("u1")))
        assertNull(RtdbWire.pausedBy(null))
        assertEquals("", RtdbWire.pausedBy(mapOf("odd" to 1)))
        assertFalse(RtdbWire.othersPresent(null, "me"))
        assertFalse(RtdbWire.othersPresent(mapOf("me" to mapOf(S.SEAT to 0L)), "me"))
        assertTrue(RtdbWire.othersPresent(mapOf("me" to mapOf(S.SEAT to 0L), "you" to mapOf(S.SEAT to 1L)), "me"))
    }
}
