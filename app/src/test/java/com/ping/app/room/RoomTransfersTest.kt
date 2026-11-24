package com.ping.app.room

import com.ping.app.room.RoomProtocol.Manifest
import com.ping.app.room.RoomProtocol.RoomFile
import com.ping.app.service.NearbyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream

/**
 * The transfer machine's half of the digest resume: which offset it asks for when the bytes survive
 * under a hash but the global id does not. The disk rules are pinned in `RoomFilesTest`; this drives
 * [RoomTransfers] directly with a fake radio and no hub.
 */
class RoomTransfersTest {
    @TempDir lateinit var tmp: File

    private fun cacheRoot() = File(tmp, "cache").apply { mkdirs() }

    private fun files() = RoomFiles(cacheRoot(), { File(tmp, "ext").apply { mkdirs() } }, { emptyList() })

    private fun transfers(
        role: RoomRole,
        manifest: Manifest,
        guest: (String) -> Boolean = { false },
    ): Pair<RoomTransfers, RecordingAir> {
        val air = RecordingAir()
        val state =
            RoomState(
                role = role,
                myKey = if (role == RoomRole.HOST) RoomProtocol.HOST_KEY else "me",
                manifest = manifest,
            )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val room =
            RoomTransfers(
                transport = air,
                scope = scope,
                io = scope,
                cacheRoot = cacheRoot(),
                downloadRoot = { File(tmp, "ext").apply { mkdirs() } },
                host = FakeHost(state, guest),
            )
        return room to air
    }

    private fun keep(
        sha: String,
        size: Long,
        bytes: Int,
    ) = files()
        .hashPart(sha, size)!!
        .apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(bytes))
        }

    @Test
    fun aRejoinedGuestAsksForTheKeptOffsetNotZero() {
        val sha = "1".repeat(64)
        val gid = "new-owner:file"
        keep(sha, 1_000, 400)
        val file = RoomFile(gid, "big.bin", 1_000, "new-owner", "Hana", "", sha)
        val (room, air) = transfers(RoomRole.GUEST, Manifest(listOf(file), listOf("Hana", "me")))

        room.download(gid)

        assertEquals(
            listOf("$gid 400"),
            air.texts(RoomProtocol.T_REQUEST),
            "the request resumes from the kept bytes",
        )
        assertEquals(400L, File(tmp, "ext/Ping/big.bin.part").length())
    }

    @Test
    fun aHostPushesFromTheKeptOffsetAfterTheOwnerKeyChanged() {
        val sha = "2".repeat(64)
        val gid = "new-owner:file"
        keep(sha, 1_000, 300)
        val file = RoomFile(gid, "big.bin", 1_000, "new-owner", "Guest", "", sha)
        val (room, air) =
            transfers(
                RoomRole.HOST,
                Manifest(listOf(file), listOf("Hana", "Guest")),
                guest = { it == "new-owner" },
            )

        room.serve("me", gid, 0)

        assertEquals(
            listOf("file 300"),
            air.texts(RoomProtocol.T_PUSH),
            "the relay asks the guest to resume, not restart",
        )
        assertEquals("new-owner", air.frames.single().to)
        val cached = files().cacheFile(gid)
        assertEquals(300L, files().partOf(cached).length())
    }

    @Test
    fun anOverLongKeptPartLeavesTheGuestAskingFromZero() {
        val sha = "3".repeat(64)
        val gid = "new-owner:file"
        keep(sha, 1_000, 2_000)
        val file = RoomFile(gid, "big.bin", 1_000, "new-owner", "Hana", "", sha)
        val (room, air) = transfers(RoomRole.GUEST, Manifest(listOf(file), listOf("Hana", "me")))

        room.download(gid)

        assertEquals(listOf(gid), air.texts(RoomProtocol.T_REQUEST), "a whole-file request after the discard")
        assertEquals(0L, File(tmp, "ext/Ping/big.bin.part").length())
    }
}

private class FakeHost(
    private val room: RoomState,
    private val guest: (String) -> Boolean,
) : RoomTransfers.Host {
    override fun state() = room

    override fun epoch() = 0

    override fun setTransfer(
        gid: String,
        t: Transfer,
    ) {}

    override fun isGuest(endpointId: String) = guest(endpointId)

    override fun sharedOpener(localId: String): InputStream? = null

    override fun hostEndpoint() = "h0"
}

private class RecordingAir : NearbyTransport {
    data class Frame(
        val to: String,
        val type: Byte,
        val text: String,
    )

    val frames = mutableListOf<Frame>()

    fun texts(type: Byte) = frames.filter { it.type == type }.map { it.text }

    override fun sendBytes(
        endpointId: String,
        data: ByteArray,
    ) {
        if (data.isEmpty()) return
        frames += Frame(endpointId, data[0], data.copyOfRange(1, data.size).toString(Charsets.UTF_8))
    }

    override var onPayloadReceived: ((String, ByteArray) -> Unit)? = null
    override var onConnected: ((String, String, Boolean) -> Unit)? = null
    override var onDisconnected: ((String) -> Unit)? = null
    override var onEndpointFound: ((String, String) -> Unit)? = null
    override var onConnectionInitiated: ((String, String) -> Unit)? = null

    override fun startAdvertising(
        localName: String,
        serviceId: String,
        star: Boolean,
    ) {}

    override fun startDiscovery(
        serviceId: String,
        star: Boolean,
    ) {}

    override fun requestConnection(
        localName: String,
        endpointId: String,
    ) {}

    override fun acceptConnection(endpointId: String) {}

    override fun rejectConnection(endpointId: String) {}

    override fun stopAdvertising() {}

    override fun stopDiscovery() {}

    override fun stopAllEndpoints() {}
}
