// SPDX-License-Identifier: MIT
package com.ping.app.room

import com.ping.app.room.RoomProtocol.HOST_KEY
import com.ping.app.room.RoomProtocol.Manifest
import com.ping.app.room.RoomProtocol.RoomFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoomPeersTest {
    private fun file(
        ownerKey: String,
        ownerName: String,
        size: Long,
    ) = RoomFile(
        id = "$ownerKey:1",
        name = "$ownerKey.bin",
        size = size,
        ownerKey = ownerKey,
        ownerName = ownerName,
    )

    @Test
    fun `three peers keep their own progress`() {
        val files = listOf(file("a", "Ada", 100), file("b", "Bob", 200), file("c", "Cy", 300))
        val state =
            RoomState(
                role = RoomRole.HOST,
                myKey = HOST_KEY,
                manifest = Manifest(files, listOf("Hana", "Ada", "Bob", "Cy")),
                transfers =
                    mapOf(
                        "a:1" to Transfer(Transfer.Status.RECEIVING, 40, 100),
                        "b:1" to Transfer(Transfer.Status.RECEIVING, 50, 200),
                        "c:1" to Transfer(Transfer.Status.DONE, 300, 300),
                    ),
            )

        val peers = RoomPeers.of(state)

        assertEquals(listOf("Ada", "Bob", "Cy"), peers.map { it.name })
        assertEquals(listOf(40, 25, 100), peers.map { it.percent })
        assertEquals(listOf(40L, 50L, 300L), peers.map { it.bytes })
        assertEquals(listOf(100L, 200L, 300L), peers.map { it.total })
        assertEquals(
            listOf(RoomPeer.State.SENDING, RoomPeer.State.SENDING, RoomPeer.State.DONE),
            peers.map { it.state },
        )
    }

    @Test
    fun `one done one receiving one failed read apart`() {
        val files =
            listOf(
                file("me", "Me", 10),
                file("a", "Ada", 100),
                file("b", "Bob", 200),
                file("c", "Cy", 300),
            )
        val state =
            RoomState(
                role = RoomRole.GUEST,
                myKey = "me",
                manifest = Manifest(files, listOf("Hana", "Me", "Ada", "Bob", "Cy")),
                transfers =
                    mapOf(
                        "a:1" to Transfer(Transfer.Status.DONE, 100, 100),
                        "b:1" to Transfer(Transfer.Status.RECEIVING, 50, 200),
                        "c:1" to Transfer(Transfer.Status.FAILED, 25, 300),
                    ),
            )

        val peers = RoomPeers.of(state)

        // Our own row is left out, so the host and the three guests remain.
        assertEquals(listOf("Ada", "Bob", "Cy", "Hana"), peers.map { it.name })
        assertEquals(RoomPeer.State.DONE, peers.single { it.name == "Ada" }.state)
        assertEquals(RoomPeer.State.RECEIVING, peers.single { it.name == "Bob" }.state)
        assertEquals(RoomPeer.State.FAILED, peers.single { it.name == "Cy" }.state)
        assertEquals(RoomPeer.State.IN_ROOM, peers.single { it.name == "Hana" }.state)
        assertEquals(100, peers.single { it.name == "Ada" }.percent)
        assertEquals(25, peers.single { it.name == "Bob" }.percent)
        assertEquals(8, peers.single { it.name == "Cy" }.percent)
    }

    @Test
    fun `percent clamps and a zero total never divides`() {
        val files = listOf(file("a", "Ada", 100), file("b", "Bob", 100), file("c", "Cy", 0))
        val state =
            RoomState(
                role = RoomRole.HOST,
                myKey = HOST_KEY,
                manifest = Manifest(files, listOf("Hana", "Ada", "Bob", "Cy")),
                transfers =
                    mapOf(
                        "a:1" to Transfer(Transfer.Status.RECEIVING, 250, 100),
                        "b:1" to Transfer(Transfer.Status.RECEIVING, -10, 100),
                        "c:1" to Transfer(Transfer.Status.RECEIVING, 50, 0),
                    ),
            )

        val peers = RoomPeers.of(state)

        assertEquals(listOf(100, 0, 0), peers.map { it.percent })
        assertEquals(listOf(100L, 0L, 0L), peers.map { it.bytes })
        assertEquals(listOf(100L, 100L, 0L), peers.map { it.total })
    }

    @Test
    fun `rows sort by name and stay put between calls`() {
        val files = listOf(file("b", "bob", 20), file("A", "Ada", 10))
        val state =
            RoomState(
                role = RoomRole.HOST,
                myKey = HOST_KEY,
                pending = listOf(PendingGuest("z", "zoe")),
                manifest = Manifest(files, listOf("Hana", "bob", "Zoe", "Ada")),
                transfers = mapOf("A:1" to Transfer(Transfer.Status.DONE, 10, 10)),
            )

        val first = RoomPeers.of(state).map { it.name }
        val second = RoomPeers.of(state).map { it.name }

        assertEquals(listOf("Ada", "bob", "zoe"), first)
        assertEquals(first, second)
        assertEquals(RoomPeer.State.WAITING, RoomPeers.of(state).single { it.name == "zoe" }.state)
        assertTrue(
            RoomPeers
                .of(state)
                .map { it.key }
                .toSet()
                .size == 3,
            "each peer keeps its own key",
        )
    }
}
