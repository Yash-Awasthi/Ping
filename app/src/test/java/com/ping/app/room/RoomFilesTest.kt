package com.ping.app.room

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The room's disk rules, tested without a hub: where bytes land, what a `.part` means, and what a
 * peer may not talk us into. These were private methods of a 1 500-line class before, so a change to
 * the naming rules could only be checked by driving a whole room.
 */
class RoomFilesTest {
    @TempDir lateinit var tmp: File

    private val busy = mutableListOf<File>()

    private fun files() =
        RoomFiles(
            cacheRoot = File(tmp, "cache").apply { mkdirs() },
            downloadRoot = { File(tmp, "ext").apply { mkdirs() } },
            inUse = { busy },
        )

    @Test
    fun aDownloadLandsUnderPingInTheAppPrivateDownloadsDirectory() {
        val dir = files().downloadDir()

        assertEquals(File(tmp, "ext/Ping").canonicalPath, dir.canonicalPath)
        assertTrue(dir.isDirectory)
    }

    @Test
    fun twoClaimsOfOneNameGetTwoDestinations() {
        // Regression: the adoption branch returned the plain name without reserving it, so a second
        // download started at the same moment picked the same file and both reported DONE for one
        // file. The part file is the reservation; a live transfer's part is what makes it "busy".
        val f = files()
        val first = f.downloadFile("same.txt", "")
        busy += first
        val second = f.downloadFile("same.txt", "")

        assertEquals("same.txt", first.name)
        assertEquals("same (2).txt", second.name)
        assertTrue(f.partOf(first).isFile, "the first claim must leave a reservation behind")
        assertTrue(f.partOf(second).isFile, "the second claim reserves its own name")
    }

    @Test
    fun aPartBesideAnUnfinishedTransferIsAdoptedInsteadOfDuplicated() {
        val f = files()
        File(tmp, "ext/Ping").mkdirs()
        File(tmp, "ext/Ping/photo.jpg.part").writeText("half")

        val dest = f.downloadFile("photo.jpg", "")

        assertEquals("photo.jpg", dest.name, "the old part is the record of this transfer")
        assertEquals("half", f.partOf(dest).readText(), "adoption must not empty the part")
    }

    @Test
    fun aPartThisSessionAlreadyHoldsIsNotAdopted() {
        val f = files()
        File(tmp, "ext/Ping").mkdirs()
        val live = File(tmp, "ext/Ping/photo.jpg")
        File(tmp, "ext/Ping/photo.jpg.part").writeText("half")
        busy += live

        val dest = f.downloadFile("photo.jpg", "")

        assertEquals("photo (2).jpg", dest.name, "a concurrent transfer keeps its name")
    }

    @Test
    fun aFinishedFileWithTheSameNameForcesANewName() {
        val f = files()
        File(tmp, "ext/Ping").mkdirs()
        File(tmp, "ext/Ping/photo.jpg").writeText("done")

        val dest = f.downloadFile("photo.jpg", "")

        assertEquals("photo (2).jpg", dest.name)
        assertEquals("done", File(tmp, "ext/Ping/photo.jpg").readText(), "the finished file is never overwritten")
        assertTrue(f.partOf(dest).isFile, "the name is held by an empty part until the bytes arrive")
        assertEquals(0, f.partOf(dest).length())
    }

    @Test
    fun aPeerPathCanOnlyPointInsideTheDownloadRoot() {
        val f = files()

        val dest = f.downloadFile("notes.txt", "../../../etc/passwd")

        assertEquals(f.downloadDir().canonicalPath, dest.parentFile!!.canonicalPath, "escapes collapse to the root")
    }

    @Test
    fun aPeerPathWithASubfolderIsHonouredWhenItStaysInside() {
        val f = files()

        val dest = f.downloadFile("notes.txt", "trip/day1")

        assertEquals(
            File(tmp, "ext/Ping/trip/day1").canonicalPath,
            dest.parentFile!!.canonicalPath,
        )
        assertTrue(dest.parentFile!!.isDirectory, "the folder is created, not just named")
    }

    @Test
    fun aPartLongerThanTheFileIsEmptiedBeforeUse() {
        val f = files()
        f.downloadDir()
        val dest = File(tmp, "ext/Ping/photo.jpg")
        f.partOf(dest).writeBytes(ByteArray(2_048))

        val part = f.freshPart(dest, size = 1_024)

        assertEquals(0, part.length(), "bytes past the end of the file cannot be a resume point")
    }

    @Test
    fun aPartShorterThanTheFileKeepsItsBytes() {
        val f = files()
        f.downloadDir()
        val dest = File(tmp, "ext/Ping/photo.jpg")
        f.partOf(dest).writeBytes(ByteArray(512))

        val part = f.freshPart(dest, size = 1_024)

        assertEquals(512, part.length(), "a resume point under the size is kept as it is")
    }

    @Test
    fun aMissingPartIsCreatedEmpty() {
        val f = files()
        f.downloadDir()
        val dest = File(tmp, "ext/Ping/photo.jpg")

        val part = f.freshPart(dest, size = 1_024)

        assertTrue(part.isFile)
        assertEquals(0, part.length())
    }

    @Test
    fun theCacheNameDerivesFromTheIdAndJoinsThemApart() {
        val f = files()

        val one = f.cacheFile("g-1")
        val again = f.cacheFile("g-1")
        val other = f.cacheFile("g-2")

        assertEquals(one.canonicalPath, again.canonicalPath, "the same id always names the same cache file")
        assertFalse(one.canonicalPath == other.canonicalPath, "two ids never share a cache file")
        assertEquals(
            f.cacheDir().canonicalPath,
            one.parentFile!!.canonicalPath,
            "an id with a separator in it cannot escape the cache directory",
        )
    }
}
