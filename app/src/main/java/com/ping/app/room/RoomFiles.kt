package com.ping.app.room

import java.io.File
import java.util.UUID

/**
 * Where the room puts bytes on disk, and the naming rules that keep one transfer from colliding with
 * another. Extracted from [RoomHub] because it is the one part of the room that is pure file logic:
 * no radio, no coroutines, no state flow, and therefore testable without a hub.
 *
 * Two rules matter and both are pinned by `RoomFilesTest`:
 *  - a `.part` file *is* the record of an unfinished transfer, so it is adopted rather than renamed
 *    away when the same file is requested again, even after a restart;
 *  - a peer-supplied path may only ever point inside the download root.
 */
internal class RoomFiles(
    private val cacheRoot: File,
    private val downloadRoot: () -> File,
    /** Files this session's transfers already hold, so adoption never steals a live `.part`. */
    private val inUse: () -> Collection<File>,
) {
    private val downloadLock = Any()

    fun cacheDir(): File = File(cacheRoot, "room").apply { mkdirs() }

    /** Peer-chosen ids never reach the file system; the cache name only derives from them. */
    fun cacheFile(gid: String): File = File(cacheDir(), UUID.nameUUIDFromBytes(gid.toByteArray()).toString())

    fun partOf(dest: File): File = File(dest.path + ".part")

    /** [dest]'s part file, emptied when it is longer than the file can be. */
    fun freshPart(
        dest: File,
        size: Long,
    ): File =
        partOf(dest).apply {
            if (!exists() || length() > size) writeBytes(ByteArray(0))
        }

    fun downloadDir(): File = downloadRoot().resolve(PING).apply { mkdirs() }

    /**
     * A path inside [downloadDir], under the file's folder [path] when it has one, that no earlier or
     * concurrent download uses. The empty part file created here holds the name until the transfer
     * completes or gives up.
     */
    fun downloadFile(
        name: String,
        path: String,
    ): File =
        synchronized(downloadLock) {
            val root = downloadDir()
            val dir =
                RoomProtocol
                    .safePath(path)
                    .takeIf { it.isNotEmpty() }
                    ?.let { File(root, it) }
                    ?.takeIf {
                        it.canonicalPath.startsWith(root.canonicalPath + File.separator) &&
                            (it.isDirectory || it.mkdirs())
                    }
                    ?: root
            val files = dir.list().orEmpty().toSet()
            val taken = files.map { it.removeSuffix(PART) }.toSet()
            // An unfinished transfer of this exact name resumes where it stopped, even after the app was
            // restarted: the part file is the record of it. Only a transfer this session is already using
            // is off limits, and only a finished file with that name forces a new one.
            val adopted = RoomProtocol.safeName(name)
            val busy = inUse().mapTo(HashSet()) { partOf(it).canonicalPath }
            val part = File(dir, adopted + PART)
            if (adopted !in files && part.canonicalPath !in busy) {
                // Claim the name even when there is nothing to resume: the part file is what stops a
                // second, concurrent download of the same name from picking the same destination. Two
                // finished transfers used to report DONE for one file because only the collision
                // branch reserved anything.
                if (!part.isFile) part.createNewFile()
                return File(dir, adopted)
            }
            File(
                dir,
                RoomProtocol.uniqueName(adopted, taken),
            ).also { partOf(it).createNewFile() }
        }

    private companion object {
        const val PING = "Ping"
        const val PART = ".part"
    }
}
