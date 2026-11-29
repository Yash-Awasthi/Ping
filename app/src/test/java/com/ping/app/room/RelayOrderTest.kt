package com.ping.app.room

import android.content.ContextWrapper
import com.ping.app.data.ProfileRepository
import com.ping.app.data.local.ProfileDao
import com.ping.app.model.Profile
import com.ping.app.room.RoomProtocol.FileMeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import kotlin.random.Random

/**
 * Guest-to-guest files are carried by the host; these tests pin what that costs and what it shows:
 * one leg per guest file, in push order, named with the guests the room knows, with bytes and time
 * on the same [Transfer] the rest of the screen reads.
 */
class RelayOrderTest {

    @TempDir lateinit var tmp: File

    private val hubs = mutableListOf<RoomHub>()
    private lateinit var air: FakeAir

    @BeforeEach fun setUp() {
        air = FakeAir()
    }

    @AfterEach fun tearDown() {
        hubs.forEach { it.leave() }
        hubs.forEach { hub -> await("leave") { hub.state.value == RoomState() } }
    }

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

    private fun await(
        what: String,
        ms: Long = 10_000,
        detail: (() -> String)? = null,
        cond: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            if (System.currentTimeMillis() > end) {
                throw AssertionError("timed out waiting for $what" + (detail?.let { ": ${it()}" } ?: ""))
            }
            Thread.sleep(10)
        }
    }

    private fun hostOpen(
        host: RoomHub,
        code: String = "R01A",
    ) {
        host.host(code)
        await("room open") { host.state.value.phase == RoomPhase.OPEN }
    }

    private fun admitted(
        host: RoomHub,
        guest: RoomHub,
    ) {
        await("guest knocks") {
            host.state.value.pending
                .isNotEmpty()
        }
        host.decide(
            host.state.value.pending
                .single()
                .endpointId,
            true,
        )
        await("guest in room") { guest.state.value.phase == RoomPhase.IN_ROOM }
    }

    private fun RoomHub.share(
        name: String,
        content: ByteArray,
    ) {
        addShared(FileMeta("", name, content.size.toLong())) { ByteArrayInputStream(content) }
    }

    @Test
    fun `two relayed guest files get increasing legs in the order the host pushed them`() {
        val host = newHub("h", "Hana")
        val ada = newHub("a", "Ada")
        val bob = newHub("b", "Bob")
        val cy = newHub("c", "Cy")
        hostOpen(host)
        ada.join("R01A")
        admitted(host, ada)
        ada.share("ada.bin", Random(1).nextBytes(4_096))
        bob.join("R01A")
        admitted(host, bob)
        bob.share("bob.bin", "bob".toByteArray())
        await("bob listed at the host") {
            host.state.value.manifest.files
                .any { it.ownerKey == "b" }
        }
        cy.join("R01A")
        admitted(host, cy)
        cy.share("cy.bin", Random(2).nextBytes(4_096))
        await("every file listed at bob") { bob.state.value.manifest.files.size == 3 }

        val adaGid =
            bob.state.value.manifest.files
                .single { it.name == "ada.bin" }
                .id
        val cyGid =
            bob.state.value.manifest.files
                .single { it.name == "cy.bin" }
                .id
        bob.download(adaGid)
        await("ada relayed") {
            bob.state.value.transfers[adaGid]
                ?.status == Transfer.Status.DONE
        }
        bob.download(cyGid)
        await("cy relayed") {
            bob.state.value.transfers[cyGid]
                ?.status == Transfer.Status.DONE
        }

        val first =
            host.state.value.transfers
                .getValue(adaGid)
        val second =
            host.state.value.transfers
                .getValue(cyGid)
        assertEquals(1, first.relayOrder, "the first file pushed is the first leg")
        assertEquals(2, second.relayOrder, "the next one waits behind it")
    }

    @Test
    fun `a relay leg names its owner and the guest it feeds`() {
        val host = newHub("h", "Hana")
        val ada = newHub("a", "Ada")
        val bob = newHub("b", "Bob")
        hostOpen(host, "R02A")
        ada.join("R02A")
        admitted(host, ada)
        ada.share("ada.bin", Random(3).nextBytes(1_024))
        bob.join("R02A")
        admitted(host, bob)
        bob.share("bob.bin", "bob".toByteArray())
        await("bob listed at the host") {
            host.state.value.manifest.files
                .any { it.ownerKey == "b" }
        }
        await("ada listed at bob") {
            bob.state.value.manifest.files
                .any { it.name == "ada.bin" }
        }

        val gid =
            bob.state.value.manifest.files
                .single { it.name == "ada.bin" }
                .id
        bob.download(gid)
        await("relayed") {
            bob.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }

        val leg =
            host.state.value.transfers
                .getValue(gid)
        assertEquals("Ada", leg.relayFrom)
        assertEquals("Bob", leg.relayTo)
        assertEquals(1, leg.relayOrder)
    }

    @Test
    fun `a relay leg measures bytes against its own start while it lands`() {
        val host = newHub("h", "Hana")
        val ada = newHub("a", "Ada")
        val bob = newHub("b", "Bob")
        val data = Random(4).nextBytes(1 shl 20)
        val gate = CountDownLatch(1)
        hostOpen(host, "R03A")
        ada.join("R03A")
        admitted(host, ada)
        ada.addShared(FileMeta("", "ada.bin", data.size.toLong())) { RelayHalf(data, gate) }
        bob.join("R03A")
        admitted(host, bob)
        await("ada listed at bob") {
            bob.state.value.manifest.files
                .any { it.name == "ada.bin" }
        }
        val gid =
            bob.state.value.manifest.files
                .single { it.name == "ada.bin" }
                .id

        try {
            bob.download(gid)
            // The first half lands and the owner stalls, so the leg must show counted bytes at that point.
            await("leg mid-flight") {
                host.state.value.transfers[gid]?.let {
                    it.status == Transfer.Status.RECEIVING && it.bytes > 0 && it.bytes < it.total
                } == true
            }
            val mid =
                host.state.value.transfers
                    .getValue(gid)
            assertEquals(data.size.toLong(), mid.total)
            assertTrue(mid.startedAt > 0, "the leg stamps when its bytes started moving")
            assertTrue(mid.bytes >= data.size / 4L, "progress is reported before the file ends")
        } finally {
            gate.countDown()
        }
        await("leg done") {
            host.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }
        val done =
            host.state.value.transfers
                .getValue(gid)
        assertEquals(data.size.toLong(), done.bytes)
        assertEquals(1, done.relayOrder)
    }
}

/** The first half of [data] at once, the rest once [gate] opens. */
private class RelayHalf(
    private val data: ByteArray,
    private val gate: CountDownLatch,
) : InputStream() {
    private var pos = 0

    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int {
        if (pos >= data.size) return -1
        if (pos >= data.size / 2) gate.await()
        val end = if (pos < data.size / 2) data.size / 2 else data.size
        val n = minOf(len, end - pos)
        System.arraycopy(data, pos, b, off, n)
        pos += n
        return n
    }
}
