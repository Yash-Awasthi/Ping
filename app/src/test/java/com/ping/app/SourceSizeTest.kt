package com.ping.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A file nobody can read in one sitting is a file nobody reviews. The room's collaborators are the
 * reason this exists: `RoomHub` used to be 1,439 lines of radio, routing, handshake and transfer
 * state, and splitting it is only worth anything if it stays split.
 *
 * The cap is generous on purpose — a screen and its layout helpers are legitimately long — so the
 * test bites when a file doubles in size, not when it grows a function.
 */
class SourceSizeTest {
    private fun kotlinSources(): List<File> {
        // Gradle runs unit tests with the module directory as the working directory.
        val root = File("src/main/java")
        assertTrue("source tree not found from ${File(".").absolutePath}", root.isDirectory)
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun `no source file is over 600 lines`() {
        val over = kotlinSources().map { it to it.readLines().size }.filter { it.second > MAX_LINES }
        assertTrue(
            "these files are over $MAX_LINES lines; split them rather than growing them:\n" +
                over.joinToString("\n") { (file, lines) -> "${file.path}: $lines" },
            over.isEmpty(),
        )
    }

    @Test
    fun `the scan finds the room, so an empty result cannot pass`() {
        val files = kotlinSources()
        assertTrue("the scan found ${files.size} files", files.size > 40)
        assertTrue("RoomHub is missing from the scan", files.any { it.name == "RoomHub.kt" })
        // The collaborators that make the room readable, each in its own file.
        listOf("RoomTransfers.kt", "RoomLinks.kt", "RoomRoster.kt", "RoomSharing.kt", "RoomNotes.kt", "RoomFiles.kt")
            .forEach { name -> assertTrue("$name is missing", files.any { it.name == name }) }
    }

    private companion object {
        const val MAX_LINES = 600
    }
}
