package com.ping.app.room

import com.ping.app.room.RoomProtocol.Manifest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The host's full-room state is derived from the manifest it already publishes: the host is the
 * first member, so everything after it is a guest, and the cap is [RoomProtocol.MAX_GUESTS].
 */
class RoomLimitTest {

    /** The manifest of a host room with [guests] guests listed after the host. */
    private fun host(guests: Int) =
        RoomState(
            role = RoomRole.HOST,
            phase = RoomPhase.OPEN,
            myKey = RoomProtocol.HOST_KEY,
            manifest = Manifest(emptyList(), List(guests + 1) { if (it == 0) RoomProtocol.HOST_KEY else "g$it" }),
        )

    @Test
    fun `an empty room is not full`() {
        val state = host(0)
        assertEquals(0, state.guestCount)
        assertFalse(state.isFull)
    }

    @Test
    fun `one seat left is not full`() {
        val state = host(15)
        assertEquals(15, state.guestCount)
        assertFalse(state.isFull)
    }

    @Test
    fun `the sixteenth guest fills the room`() {
        val state = host(16)
        assertEquals(16, state.guestCount)
        assertTrue(state.isFull)
    }

    @Test
    fun `a guest never reads itself as a full host`() {
        val state =
            RoomState(
                role = RoomRole.GUEST,
                phase = RoomPhase.IN_ROOM,
                myKey = "g1",
                manifest = Manifest(emptyList(), List(17) { if (it == 0) RoomProtocol.HOST_KEY else "g$it" }),
            )
        assertEquals(16, state.guestCount)
        assertFalse(state.isFull)
    }

    @Test
    fun `a stale listing past the cap still reads full`() {
        val state = host(18)
        assertEquals(18, state.guestCount)
        assertTrue(state.isFull)
    }

    @Test
    fun `the cap the screen names is sixteen`() {
        assertEquals(16, RoomProtocol.MAX_GUESTS)
    }
}
