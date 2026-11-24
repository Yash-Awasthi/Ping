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

    @Test
    fun aKeptPartIsFoundByDigestAfterTheGlobalIdChanges() {
        val sha = "a".repeat(64)
        val before = files()
        val old = File(tmp, "ext/Ping/big.bin")
        before.partOf(old).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(512) { 7 })
        }
        before.keepPart(old, sha, 1_024)

        // A rejoin builds new RoomFiles state and a new global id, so only the digest still matches.
        val after = files()
        val dest = File(tmp, "ext/Ping/big-again.bin")
        val part = after.resumePart(dest, sha, 1_024)

        assertEquals(512L, part.length(), "the kept bytes are the resume offset")
        assertEquals(after.partOf(dest).canonicalPath, part.canonicalPath)
        assertEquals(512, part.readBytes().count { it == 7.toByte() }, "the kept bytes themselves are copied")
    }

    @Test
    fun aHashPartLongerThanTheFileIsThrownAway() {
        val sha = "b".repeat(64)
        val f = files()
        val kept = f.hashPart(sha, 1_024)!!
        kept.parentFile!!.mkdirs()
        kept.writeBytes(ByteArray(2_048))
        val dest = File(tmp, "ext/Ping/big.bin")

        val part = f.resumePart(dest, sha, 1_024)

        assertEquals(0L, part.length(), "bytes past the end cannot be a resume point")
        assertFalse(kept.exists(), "an over-long kept part is discarded, not trusted")
    }

    @Test
    fun aHashPartKeptForAnotherSizeIsNotAdopted() {
        val sha = "c".repeat(64)
        val f = files()
        val old = File(tmp, "ext/Ping/old.bin")
        f.partOf(old).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(512))
        }
        f.keepPart(old, sha, 1_024)

        val dest = File(tmp, "ext/Ping/new.bin")
        val part = f.resumePart(dest, sha, 2_048)

        assertEquals(0L, part.length(), "a part for a different length is a different file")
        assertTrue(f.hashPart(sha, 1_024)!!.isFile, "the part kept for the old size is left alone")
    }

    @Test
    fun twoLiveTransfersNeverAdoptTheSameHashPart() {
        val sha = "d".repeat(64)
        val f = files()
        val old = File(tmp, "ext/Ping/old.bin")
        f.partOf(old).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(256))
        }
        f.keepPart(old, sha, 1_024)

        val one = File(tmp, "ext/Ping/one.bin")
        val two = File(tmp, "ext/Ping/two.bin")
        val first = f.resumePart(one, sha, 1_024)
        val second = f.resumePart(two, sha, 1_024)

        assertEquals(256L, first.length())
        assertEquals(0L, second.length(), "the hash part already has a live user")
        assertFalse(first.canonicalPath == second.canonicalPath, "the two transfers keep separate parts")

        f.release(one)
        assertEquals(256L, f.resumePart(two, sha, 1_024).length(), "the claim is released with the attempt")
    }

    @Test
    fun aFileWithoutADigestStillResumesFromItsOwnPart() {
        val f = files()
        val dest = File(tmp, "ext/Ping/photo.jpg")
        f.partOf(dest).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(321) { 3 })
        }

        val part = f.resumePart(dest, "", 1_024)

        assertEquals(321L, part.length(), "no digest means the name-based part is all there is")
        val kept = f.hashDir().listFiles()
        assertEquals(0, kept?.size ?: 0)
    }

    @Test
    fun aCorruptDigestFallsBackToTheNameBasedPart() {
        val f = files()
        val dest = File(tmp, "ext/Ping/photo.jpg")
        f.partOf(dest).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(64))
        }

        val part = f.resumePart(dest, "g".repeat(64), 1_024)

        assertEquals(64L, part.length())
        val kept = f.hashDir().listFiles()
        assertEquals(0, kept?.size ?: 0)
    }

    @Test
    fun aLiveAttemptGrowsItsKeptPartWithTheNewBytes() {
        val sha = "f".repeat(64)
        val f = files()
        val kept = f.hashPart(sha, 1_024)!!
        kept.parentFile!!.mkdirs()
        kept.writeBytes(ByteArray(128) { 1 })
        val dest = File(tmp, "ext/Ping/big.bin")
        assertEquals(128L, f.resumePart(dest, sha, 1_024).length())

        // The attempt that adopted the part keeps downloading, then fails.
        f.partOf(dest).writeBytes(ByteArray(400) { 1 })
        f.keepPart(dest, sha, 1_024)
        f.release(dest)

        assertEquals(400L, f.hashPart(sha, 1_024)!!.length(), "the last acknowledged block is the one kept")
    }

    @Test
    fun anOverLongPartIsNeverKeptForAResume() {
        val sha = "e".repeat(64)
        val f = files()
        val dest = File(tmp, "ext/Ping/big.bin")
        f.partOf(dest).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(2_048))
        }

        f.keepPart(dest, sha, 1_024)

        assertFalse(f.hashPart(sha, 1_024)!!.exists(), "bytes past the end are not a prefix of anything")
    }
}
