package com.ping.app

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The code-level half of the storage promise: the app may only write where it does not need a
 * permission. `RoomStorageBoundaryTest` runs a transfer and watches where the bytes land; this one
 * reads the sources, because a path that is only reachable from a screen would never be covered by
 * that transfer.
 */
class StorageBoundaryTest {

    private val module: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "src/main/java").isDirectory }
            ?: error("cannot find the module from ${File("").absolutePath}")

    private val sources: List<File> =
        File(module, "src/main/java")
            .walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .toList()

    private fun filesMentioning(text: String) = sources.filter { it.readText().contains(text) }

    private fun relative(file: File) = file.relativeTo(File(module, "src/main/java")).invariantSeparatorsPath

    @Test
    fun noSourceTouchesSharedStorage() {
        // APIs that reach outside app-private storage, plus the paths people hard-code instead.
        val forbidden =
            listOf(
                "getExternalStoragePublicDirectory",
                "getExternalStorageDirectory",
                "getExternalStorageState",
                "MediaStore",
                "MANAGE_EXTERNAL_STORAGE",
                "WRITE_EXTERNAL_STORAGE",
                "READ_EXTERNAL_STORAGE",
                "/sdcard",
                "/storage/emulated",
            )
        val offenders =
            forbidden.flatMap { text -> filesMentioning(text).map { "$text in ${relative(it)}" } }
        assertTrue(offenders.isEmpty(), "shared storage is reachable from: ${offenders.joinToString(", ")}")
    }

    /**
     * `getExternalFilesDir` is app-private and needs no permission, so it is allowed — but only in
     * the one place that writes a downloaded room file, and only under a `Ping` folder the user can
     * find and delete.
     */
    @Test
    fun appPrivateExternalStorageIsUsedInOneReviewedPlace() {
        // The download root moved into RoomFiles when the file rules were extracted from RoomHub. The
        // context call stays in the host, which hands RoomFiles a directory rather than a Context.
        val users = filesMentioning("getExternalFilesDir").map { relative(it) }
        assertTrue(users == listOf("com/ping/app/room/RoomHub.kt"), "getExternalFilesDir moved: $users")
        val rules = File(module, "src/main/java/com/ping/app/room/RoomFiles.kt").readText()
        assertTrue(
            rules.contains("downloadRoot().resolve(PING)"),
            "a room download no longer lands in a Ping folder under the app's own files dir",
        )
        val hub = File(module, "src/main/java/com/ping/app/room/RoomHub.kt").readText()
        assertTrue(
            hub.contains("getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)"),
            "RoomHub must pass the downloads directory into RoomFiles rather than invent one",
        )
    }
}
