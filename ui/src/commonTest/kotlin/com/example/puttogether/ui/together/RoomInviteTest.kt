package com.example.puttogether.ui.together

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoomInviteTest {

    @Test
    fun inviteHasTheCodeAndADirectLink() {
        assertEquals(
            "Let's do a jigsaw together in Put Together!\nJoin room ABC DEF: https://example.dev/r/ABCDEF",
            RoomInvite.text("ABCDEF", "https://example.dev/"),
        )
    }

    @Test
    fun withoutAWebsiteTheInviteIsJustTheCode() {
        assertEquals("Let's do a jigsaw together in Put Together! Room code: ABC DEF", RoomInvite.text("ABCDEF", ""))
    }

    @Test
    fun linksRoundTrip() {
        assertEquals("ABCDEF", RoomInvite.codeFromLink(RoomInvite.link("ABCDEF", "https://example.dev")))
    }

    @Test
    fun codeFromLinkTakesTheShapesPeopleSend() {
        assertEquals("ABCDEF", RoomInvite.codeFromLink("https://puttogether.pages.dev/r/ABCDEF"))
        assertEquals("ABCDEF", RoomInvite.codeFromLink("https://puttogether.pages.dev/r/abcdef/"))
        assertEquals("ABCDEF", RoomInvite.codeFromLink("https://puttogether.pages.dev/r/ABC%20DEF?utm=x#top"))
    }

    @Test
    fun codeFromLinkRefusesOtherLinks() {
        assertNull(RoomInvite.codeFromLink("https://puttogether.pages.dev/"))
        assertNull(RoomInvite.codeFromLink("https://puttogether.pages.dev/play/ABCDEF"))
        assertNull(RoomInvite.codeFromLink("https://puttogether.pages.dev/r/"))
        assertNull(RoomInvite.codeFromLink("https://puttogether.pages.dev/r/ABC"))
        assertNull(RoomInvite.codeFromLink("https://puttogether.pages.dev/x/r/ABCDEF"))
    }
}
