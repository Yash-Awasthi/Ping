package com.ping.app.room

import android.content.ContextWrapper
import com.ping.app.data.ProfileRepository
import com.ping.app.data.local.ProfileDao
import com.ping.app.model.Profile
import com.ping.app.room.RoomProtocol.FileMeta
import com.ping.app.service.NearbyTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections
import kotlin.random.Random

/**
 * The download state machine, from the file system's point of view: a cut leaves a `.part` whose
 * length is the resume offset, a retry continues it and renames it into place, and an explicit leave
 * discards it. The bytes-level assertions live in `RoomHubTest`; these are about what survives what.
 */
class RoomResumeTest {
    @TempDir lateinit var tmp: File

    private val hubs = mutableListOf<RoomHub>()
    private val air = LevelAir()
    private val data = Random(7).nextBytes(200_000)

    private fun newHub(
        id: String,
        name: String,
    ): RoomHub {
        val root = File(tmp, id).apply { mkdirs() }
        val context =
            object : ContextWrapper(null) {
                override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                override fun getFilesDir() = File(root, "files").apply { mkdirs() }

                override fun getExternalFilesDir(type: String?) = File(root, "ext").apply { mkdirs() }
            }
        val dao =
            object : ProfileDao {
                override fun observe(id: String): Flow<Profile?> = MutableStateFlow(null)

                override suspend fun get(id: String) = Profile(displayName = name)

                override suspend fun upsert(profile: Profile) {}
            }
        return RoomHub(context, air.endpoint(id), ProfileRepository(dao)).also { hubs += it }
    }

    @AfterEach fun tearDown() {
        hubs.forEach { it.leave() }
        hubs.forEach { hub ->
            val end = System.currentTimeMillis() + 5_000
            while (hub.state.value != RoomState() && System.currentTimeMillis() < end) Thread.sleep(10)
        }
    }

    private fun await(
        what: String,
        ms: Long = 5_000,
        cond: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            if (System.currentTimeMillis() > end) throw AssertionError("timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    private fun downloads(id: String) = File(tmp, "$id/ext/Ping").listFiles().orEmpty().toList()

    private fun settled() = Thread.sleep(50)

    /** Opens a room with [name] shared, cuts the first stream after [cut], and returns guest + gid. */
    private fun joinedWithCut(
        name: String,
        cut: Int,
    ): Pair<RoomHub, String> {
        val host = newHub("h", "Hana")
        val guest = newHub("g", "Gus")
        var opens = 0
        host.host("F0A0")
        await("open") { host.state.value.phase == RoomPhase.OPEN }
        host.addShared(FileMeta("", name, data.size.toLong())) {
            if (opens++ == 0) CutAfter(data, cut) else ByteArrayInputStream(data)
        }
        guest.join("F0A0")
        await("knock") {
            host.state.value.pending
                .isNotEmpty()
        }
        host.decide(
            host.state.value.pending
                .single()
                .endpointId,
            true,
        )
        await("manifest") {
            guest.state.value.manifest.files
                .isNotEmpty()
        }
        val gid =
            guest.state.value.manifest.files
                .single()
                .id
        guest.download(gid)
        await("cut") {
            guest.state.value.transfers[gid]
                ?.status == Transfer.Status.FAILED
        }
        return guest to gid
    }

    @Test
    fun aCutLeavesOnePartWithTheBytesItGotAndNoFinishedFile() {
        val (guest, gid) = joinedWithCut("big.bin", cut = 70_000)

        val files = downloads("g").map { it.name }
        assertEquals(listOf("big.bin.part"), files)
        assertEquals(70_000L, downloads("g").single().length())
        assertEquals(
            70_000L,
            guest.state.value.transfers
                .getValue(gid)
                .bytes,
        )
        assertFalse(
            guest.state.value.transfers
                .getValue(gid)
                .path != null,
            "a failed transfer must not hand out a path",
        )
    }

    @Test
    fun aRetryContinuesTheSamePartAndRenamesItIntoPlace() {
        val (guest, gid) = joinedWithCut("big.bin", cut = 70_000)
        val part = downloads("g").single()

        guest.download(gid)
        await("done") {
            guest.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }

        assertEquals(listOf("big.bin"), downloads("g").map { it.name }, "the part becomes the file, not a copy")
        assertArrayEquals(
            data,
            File(
                guest.state.value.transfers
                    .getValue(gid)
                    .path!!,
            ).readBytes(),
        )
        assertEquals(listOf("0", "70000"), air.requests("g", "h", gid))
        assertTrue(part.length() == 0L || !part.exists(), "the part is gone once it is renamed")
    }

    @Test
    fun aPartLeftByAnEarlierRunIsResumedInsteadOfDuplicated() {
        val root = File(tmp, "g").apply { mkdirs() }
        File(root, "ext/Ping").mkdirs()
        // A previous run died mid-transfer: the part is there, the file is not.
        File(root, "ext/Ping/big.bin.part").writeBytes(data.copyOf(120_000))
        val guest = newHub("g", "Gus")
        val host = newHub("h", "Hana")
        host.host("F0A1")
        await("open") { host.state.value.phase == RoomPhase.OPEN }
        host.addShared(FileMeta("", "big.bin", data.size.toLong())) { ByteArrayInputStream(data) }
        guest.join("F0A1")
        await("knock") {
            host.state.value.pending
                .isNotEmpty()
        }
        host.decide(
            host.state.value.pending
                .single()
                .endpointId,
            true,
        )
        await("manifest") {
            guest.state.value.manifest.files
                .isNotEmpty()
        }
        val gid =
            guest.state.value.manifest.files
                .single()
                .id
        guest.download(gid)
        await("done") {
            guest.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }

        assertEquals(listOf("big.bin"), downloads("g").map { it.name }, "no second copy beside the old part")
        assertArrayEquals(
            data,
            File(
                guest.state.value.transfers
                    .getValue(gid)
                    .path!!,
            ).readBytes(),
        )
        assertEquals(listOf("120000"), air.requests("g", "h", gid), "it asked for the rest, not the whole file")
    }

    @Test
    fun leavingDiscardsAnUnfinishedPart() {
        val (guest, _) = joinedWithCut("big.bin", cut = 70_000)
        assertEquals(1, downloads("g").size)

        guest.leave()
        await("left") { guest.state.value == RoomState() }
        settled()

        // Deliberate: leaving a room is the user saying they are done, so nothing half-downloaded stays.
        assertEquals(emptyList<String>(), downloads("g").map { it.name })
    }

    @Test
    fun aFinishedFileWinsOverAnOldPartOfTheSameName() {
        val root = File(tmp, "g").apply { mkdirs() }
        File(root, "ext/Ping").mkdirs()
        // Someone already has a finished big.bin; a stale part beside it must not be resumed into it.
        File(root, "ext/Ping/big.bin").writeText("old copy")
        File(root, "ext/Ping/big.bin.part").writeBytes(data.copyOf(1_000))
        val guest = newHub("g", "Gus")
        val host = newHub("h", "Hana")
        host.host("F0A2")
        await("open") { host.state.value.phase == RoomPhase.OPEN }
        host.addShared(FileMeta("", "big.bin", data.size.toLong())) { ByteArrayInputStream(data) }
        guest.join("F0A2")
        await("knock") {
            host.state.value.pending
                .isNotEmpty()
        }
        host.decide(
            host.state.value.pending
                .single()
                .endpointId,
            true,
        )
        await("manifest") {
            guest.state.value.manifest.files
                .isNotEmpty()
        }
        val gid =
            guest.state.value.manifest.files
                .single()
                .id
        guest.download(gid)
        await("done") {
            guest.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }

        assertEquals("old copy", File(root, "ext/Ping/big.bin").readText(), "the finished file is never overwritten")
        assertEquals(
            listOf("big (2).bin", "big.bin", "big.bin.part"),
            downloads("g").map { it.name }.sorted(),
        )
        assertEquals(listOf("0"), air.requests("g", "h", gid), "a new name starts from zero")
        assertArrayEquals(
            data,
            File(
                guest.state.value.transfers
                    .getValue(gid)
                    .path!!,
            ).readBytes(),
        )
    }
}

/** One radio for one test: frames are delivered in-process, and requests are recorded per type. */
private class LevelAir {
    private val nodes = mutableMapOf<String, Node>()
    private val frames: MutableList<Triple<String, String, ByteArray>> = Collections.synchronizedList(mutableListOf())

    fun endpoint(id: String): NearbyTransport = Node(id).also { nodes[id] = it }

    /** The offsets the guest asked for, in order, read back from its own T_REQUEST frames. */
    fun requests(
        from: String,
        to: String,
        gid: String,
    ): List<String> =
        synchronized(frames) {
            frames
                .filter { it.first == from && it.second == to && it.third.firstOrNull() == RoomProtocol.T_REQUEST }
                .map {
                    it.third
                        .copyOfRange(
                            1,
                            it.third.size,
                        ).toString(Charsets.UTF_8)
                        .removePrefix(gid)
                        .trim()
                        .ifBlank { "0" }
                }
        }

    inner class Node(
        val id: String,
    ) : NearbyTransport {
        override var onPayloadReceived: ((String, ByteArray) -> Unit)? = null
        override var onConnected: ((String, String, Boolean) -> Unit)? = null
        override var onDisconnected: ((String) -> Unit)? = null
        override var onEndpointFound: ((String, String) -> Unit)? = null
        override var onEndpointLost: ((String) -> Unit)? = null
        override var onConnectionInitiated: ((String, String) -> Unit)? = null
        override var onStreamReceived: ((String, java.io.InputStream) -> Unit)? = null
        override var onAuthToken: ((String, ByteArray) -> Unit)? = null

        var advertised: String? = null
        private val accepted: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        private val names = mutableMapOf<String, String>()

        override fun startAdvertising(
            localName: String,
            serviceId: String,
            star: Boolean,
        ) {
            advertised = localName
        }

        override fun stopAdvertising() {
            advertised = null
        }

        override fun startDiscovery(
            serviceId: String,
            star: Boolean,
        ) {
            nodes.values.filter { it !== this }.forEach { n ->
                n.advertised?.let { onEndpointFound?.invoke(n.id, it) }
            }
        }

        override fun stopDiscovery() {}

        override fun requestConnection(
            localName: String,
            endpointId: String,
        ) {
            val peer = nodes[endpointId] ?: return
            names[endpointId] = peer.advertised.orEmpty()
            peer.names[id] = localName
            onAuthToken?.invoke(endpointId, byteArrayOf(4, 8, 2, 1))
            peer.onAuthToken?.invoke(id, byteArrayOf(4, 8, 2, 1))
            onConnectionInitiated?.invoke(endpointId, peer.advertised.orEmpty())
            peer.onConnectionInitiated?.invoke(id, localName)
        }

        override fun acceptConnection(endpointId: String) {
            synchronized(this@LevelAir) {
                accepted += endpointId
                val peer = nodes[endpointId] ?: return
                if (id in peer.accepted) {
                    onConnected?.invoke(endpointId, names[endpointId].orEmpty(), false)
                    peer.onConnected?.invoke(id, peer.names[id].orEmpty(), true)
                }
            }
        }

        override fun rejectConnection(endpointId: String) {}

        override fun sendBytes(
            endpointId: String,
            data: ByteArray,
        ) {
            frames += Triple(id, endpointId, data)
            nodes[endpointId]?.onPayloadReceived?.invoke(id, data)
        }

        override fun sendStream(
            endpointId: String,
            inputStream: java.io.InputStream,
            lengthHint: Long,
        ): Boolean {
            nodes[endpointId]?.onStreamReceived?.invoke(id, inputStream) ?: return false
            return true
        }

        override fun disconnect(endpointId: String) {
            synchronized(this@LevelAir) {
                accepted -= endpointId
                nodes[endpointId]?.accepted?.remove(id)
            }
            nodes[endpointId]?.onDisconnected?.invoke(id)
        }

        override fun stopAllEndpoints() {
            accepted.filter { nodes[it]?.accepted?.contains(id) == true }.forEach { peer ->
                nodes[peer]?.onDisconnected?.invoke(id)
            }
            accepted.clear()
        }
    }
}
