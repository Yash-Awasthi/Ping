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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Downloads land in the app's own external files directory, never in shared storage. A fake "shared
 * storage" tree next to the app roots is snapshotted before and after a real transfer: if a path
 * ever escapes `getExternalFilesDir`, this is what notices. The sources are checked separately by
 * `StorageBoundaryTest`, because a test cannot see the API a missing permission would have blocked.
 */
class RoomStorageBoundaryTest {
    @TempDir lateinit var tmp: File

    private val hubs = mutableListOf<RoomHub>()
    private val air = FakeAir()

    @AfterEach fun tearDown() {
        hubs.forEach { it.leave() }
        hubs.forEach { hub ->
            val end = System.currentTimeMillis() + 5_000
            while (hub.state.value != RoomState() && System.currentTimeMillis() < end) Thread.sleep(10)
        }
    }

    private fun newHub(
        id: String,
        name: String,
        root: File,
    ): RoomHub {
        val home = File(root, id).apply { mkdirs() }
        val context =
            object : ContextWrapper(null) {
                override fun getCacheDir() = File(home, "cache").apply { mkdirs() }

                override fun getFilesDir() = File(home, "files").apply { mkdirs() }

                override fun getExternalFilesDir(type: String?) = File(home, "ext").apply { mkdirs() }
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
        cond: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + 5_000
        while (!cond()) {
            if (System.currentTimeMillis() > end) throw AssertionError("timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    private fun snapshot(dir: File) =
        dir
            .walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(dir).invariantSeparatorsPath to "${it.length()}:${it.readText().take(64)}" }
            .sortedBy { it.first }
            .toList()

    @Test
    fun `a room transfer writes nothing outside the app's own directories`() {
        val sharedRoot = File(tmp, "shared").apply { mkdirs() }
        val download = File(sharedRoot, "Download").apply { mkdirs() }
        File(download, "keep.txt").writeText("untouched")
        val before = snapshot(sharedRoot)

        val apps = File(tmp, "apps").apply { mkdirs() }
        val host = newHub("h", "Hana", apps)
        val guest = newHub("g", "Gus", apps)
        host.host("F0A0")
        await("room open") { host.state.value.phase == RoomPhase.OPEN }
        val content = "sixteen bytes!!\n"
        host.addShared(FileMeta("", "notes.txt", content.length.toLong())) {
            ByteArrayInputStream(content.toByteArray())
        }
        guest.join("F0A0")
        repeat(8) {
            host.flush()
            guest.flush()
        }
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
        await("manifest") {
            guest.state.value.manifest.files
                .isNotEmpty()
        }

        val gid =
            guest.state.value.manifest.files
                .single()
                .id
        guest.download(gid)
        await("download") {
            guest.state.value.transfers[gid]
                ?.status == Transfer.Status.DONE
        }

        val done =
            guest.state.value.transfers
                .getValue(gid)
        assertEquals(Transfer.Status.DONE, done.status)
        assertEquals(content, File(done.path!!).readText())

        // The interesting assertion: shared storage is byte for byte what it was.
        assertEquals(before, snapshot(sharedRoot), "the transfer touched shared storage")

        // The same claim from the other side: nothing appeared beside the three private roots —
        // cache (staging and exports), files (the database), ext (what the user asked for).
        apps
            .walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                val parts = file.relativeTo(apps).invariantSeparatorsPath.split('/')
                assertTrue(
                    parts.first() == "h" || parts.first() == "g",
                    "wrote ${file.relativeTo(apps)} outside the app roots",
                )
                assertTrue(
                    parts.getOrNull(1) in setOf("cache", "files", "ext"),
                    "wrote ${file.relativeTo(apps)} outside cache/files/ext",
                )
            }
    }
}
