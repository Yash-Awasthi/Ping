package com.ping.app.room

import com.ping.app.room.RoomProtocol.RoomFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RoomQueueTest {
    private fun file(
        id: String,
        size: Long,
    ) = RoomFile(id = id, name = id, size = size, ownerKey = "guest", ownerName = "Guest")

    private fun transfer(
        status: Transfer.Status,
        bytes: Long = 0,
        total: Long = 0,
    ) = Transfer(status = status, bytes = bytes, total = total)

    @Test
    fun `mixed states give the right counts, bytes and percent`() {
        val files = listOf(file("a", 100), file("b", 200), file("c", 300), file("d", 400))
        val queue =
            RoomQueue.of(
                files,
                mapOf(
                    "a" to transfer(Transfer.Status.DONE, 100, 100),
                    "b" to transfer(Transfer.Status.RECEIVING, 50, 200),
                    "c" to transfer(Transfer.Status.QUEUED, 0, 300),
                    "d" to transfer(Transfer.Status.FAILED, 25, 400),
                ),
            )
        assertEquals(4, queue.total)
        assertEquals(1, queue.done)
        assertEquals(1, queue.receiving)
        assertEquals(1, queue.queued)
        assertEquals(1, queue.failed)
        assertEquals(0, queue.notStarted)
        assertEquals(150L, queue.bytesDone)
        assertEquals(1000L, queue.bytesTotal)
        assertEquals(15, queue.percent)
        assertEquals("c", queue.next?.id)
        assertEquals(1, queue.fetchable)
    }

    @Test
    fun `empty queue has no bytes, no percent and no next`() {
        val queue = RoomQueue.of(emptyList(), emptyMap())
        assertEquals(0, queue.total)
        assertEquals(0L, queue.bytesTotal)
        assertEquals(0L, queue.bytesDone)
        assertEquals(0, queue.percent)
        assertEquals(0, queue.fetchable)
        assertNull(queue.next)
    }

    @Test
    fun `zero byte files fall back to the file counts`() {
        val empty = listOf(file("a", 0), file("b", 0))
        val partial = RoomQueue.of(empty, mapOf("a" to transfer(Transfer.Status.DONE)))
        assertEquals(0L, partial.bytesTotal)
        assertEquals(50, partial.percent)

        val complete =
            RoomQueue.of(
                empty,
                mapOf(
                    "a" to transfer(Transfer.Status.DONE),
                    "b" to transfer(Transfer.Status.DONE),
                ),
            )
        assertEquals(100, complete.percent)
    }

    @Test
    fun `failed files stay in the file total but not in bytes done`() {
        val queue =
            RoomQueue.of(
                listOf(file("a", 1000)),
                mapOf("a" to transfer(Transfer.Status.FAILED, 400, 1000)),
            )
        assertEquals(1, queue.total)
        assertEquals(1, queue.failed)
        assertEquals(1000L, queue.bytesTotal)
        assertEquals(0L, queue.bytesDone)
        assertEquals(0, queue.percent)
        assertEquals(1, queue.fetchable)
    }

    @Test
    fun `a missing transfer counts as not queued`() {
        val queue =
            RoomQueue.of(
                listOf(file("a", 100), file("b", 200)),
                mapOf("b" to transfer(Transfer.Status.DONE, 200, 200)),
            )
        assertEquals(1, queue.notStarted)
        assertEquals(1, queue.done)
        assertEquals(200L, queue.bytesDone)
        assertEquals(300L, queue.bytesTotal)
        assertEquals(66, queue.percent)
        assertEquals(1, queue.fetchable)
        assertNull(queue.next)
    }

    @Test
    fun `the next file is the first queued in listing order`() {
        val files = listOf(file("a", 10), file("b", 20), file("c", 30))
        // Insert the transfers in the opposite order: the listing order, not the map, decides.
        val transfers =
            linkedMapOf(
                "c" to transfer(Transfer.Status.QUEUED, 0, 30),
                "b" to transfer(Transfer.Status.QUEUED, 0, 20),
                "a" to transfer(Transfer.Status.DONE, 10, 10),
            )
        val queue = RoomQueue.of(files, transfers)
        assertEquals(2, queue.queued)
        assertEquals("b", queue.next?.id)
    }

    @Test
    fun `percent never goes over one hundred`() {
        val over =
            RoomQueue.of(
                listOf(file("a", 100)),
                mapOf("a" to transfer(Transfer.Status.RECEIVING, 250, 400)),
            )
        assertEquals(100L, over.bytesDone)
        assertEquals(100, over.percent)

        val doneWithStaleBytes =
            RoomQueue.of(
                listOf(file("a", 100)),
                mapOf("a" to transfer(Transfer.Status.DONE, 999, 100)),
            )
        assertEquals(100L, doneWithStaleBytes.bytesDone)
        assertEquals(100, doneWithStaleBytes.percent)
    }

    @Test
    fun `transfers for files outside the listing are ignored`() {
        val queue =
            RoomQueue.of(
                listOf(file("a", 100)),
                mapOf(
                    "a" to transfer(Transfer.Status.DONE, 100, 100),
                    "gone" to transfer(Transfer.Status.RECEIVING, 50, 50),
                ),
            )
        assertEquals(1, queue.total)
        assertEquals(1, queue.done)
        assertEquals(0, queue.receiving)
        assertEquals(100L, queue.bytesTotal)
        assertEquals(100L, queue.bytesDone)
    }
}
