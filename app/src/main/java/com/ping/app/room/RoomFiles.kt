package com.ping.app.room

import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/**
 * Where the room puts bytes on disk, and the naming rules that keep one transfer from colliding with
 * another. Extracted from [RoomHub] because it is the one part of the room that is pure file logic:
 * no radio, no coroutines, no state flow, and therefore testable without a hub.
 *
 * Three rules matter and all are pinned by `RoomFilesTest`:
 *  - a `.part` file *is* the record of an unfinished transfer, so it is adopted rather than renamed
 *    away when the same file is requested again, even after a restart;
 *  - the same bytes keep a `.part` under their SHA-256, so a rejoin that changes the global id still
 *    resumes from the last block instead of starting at zero;
 *  - a peer-supplied path may only ever point inside the download root.
 */
internal class RoomFiles(
    private val cacheRoot: File,
    private val downloadRoot: () -> File,
    /** Files this session's transfers already hold, so adoption never steals a live `.part`. */
    private val inUse: () -> Collection<File>,
) {
    private val downloadLock = Any()
    private val hashLock = Any()

    /** Hash part each destination is currently resuming from, and the ones live transfers hold. */
    private val claims = HashMap<String, String>()
    private val claimed = HashSet<String>()

    fun cacheDir(): File = File(cacheRoot, "room").apply { mkdirs() }

    /** Parts kept under their digest, beside the room cache so a room reset does not take them too. */
    fun hashDir(): File = File(cacheRoot, "room-parts").apply { mkdirs() }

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

    /**
     * A part kept under the file's digest. The size is part of the name, so bytes kept for another
     * length are a different file and are never trusted as a prefix of this one.
     */
    fun hashPart(
        sha256: String,
        size: Long,
    ): File? {
        val sha = RoomProtocol.safeSha(sha256)
        if (sha.isEmpty() || size < 0) return null
        return File(hashDir(), "$sha-$size.part")
    }

    /**
     * [dest]'s part, topped up from the bytes kept under [sha256] for the same [size]. Only the
     * missing tail is copied, and the caller still reads its resume offset from [partOf]. A hash part
     * longer than the file cannot be a prefix of it and is discarded instead of trusted.
     */
    fun resumePart(
        dest: File,
        sha256: String,
        size: Long,
    ): File =
        synchronized(hashLock) {
            val part = partOf(dest)
            val kept = hashPart(sha256, size) ?: return part
            if (!kept.isFile) return part
            if (kept.length() > size) {
                kept.delete()
                return part
            }
            if (kept.length() <= part.length()) return part
            // One live transfer per hash part: a second one keeps its own part and starts over
            // rather than appending to bytes another stream may still be writing.
            if (kept.canonicalPath in claimed) return part
            claimed += kept.canonicalPath
            claims[dest.canonicalPath] = kept.canonicalPath
            part.parentFile?.mkdirs()
            RandomAccessFile(part, "rw").use { out ->
                val from = out.length()
                out.seek(from)
                kept.inputStream().use { input ->
                    skipFully(input, from)
                    val buf = ByteArray(BUFFER)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            part
        }

    /**
     * Keeps [dest]'s unfinished bytes under [sha256], so a rejoin that changes the global id can
     * resume them. Nothing is kept for an unknown digest, over the file's size, or while another
     * live transfer holds that hash part.
     */
    fun keepPart(
        dest: File,
        sha256: String,
        size: Long,
    ) {
        val kept = hashPart(sha256, size) ?: return
        val part = partOf(dest)
        val length = if (part.isFile) part.length() else 0L
        if (length == 0L || length > size) return
        synchronized(hashLock) {
            // Our own claim may grow its kept part with the bytes this attempt acknowledged; another
            // live transfer's part stays untouched.
            if (claims[dest.canonicalPath] != kept.canonicalPath && kept.canonicalPath in claimed) return
            if (kept.isFile && kept.length() >= length) return
            val from = if (kept.isFile) kept.length() else 0L
            RandomAccessFile(kept, "rw").use { out ->
                out.setLength(from)
                RandomAccessFile(part, "r").use { input ->
                    input.seek(from)
                    val buf = ByteArray(BUFFER)
                    var copied = from
                    out.seek(from)
                    while (copied < length) {
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), length - copied).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                    }
                }
            }
        }
    }

    /** Forgets [dest]'s claim on a hash part; its bytes stay for the next attempt. */
    fun release(dest: File) {
        synchronized(hashLock) {
            claims.remove(dest.canonicalPath)?.let { claimed.remove(it) }
        }
    }

    /** Throws away the hash part [dest] was resuming from, after its bytes failed a check. */
    fun discard(dest: File) {
        synchronized(hashLock) {
            claims.remove(dest.canonicalPath)?.let {
                claimed.remove(it)
                File(it).delete()
            }
        }
    }

    /** Drops every claim of the room that just ended; kept parts survive for a rejoin. */
    fun releaseAll() {
        synchronized(hashLock) {
            claims.clear()
            claimed.clear()
        }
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

    /** Reads and drops [n] bytes of [input], so a copy starts at the offset it needs. */
    private fun skipFully(
        input: java.io.InputStream,
        n: Long,
    ) {
        var left = n
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped > 0) {
                left -= skipped
            } else if (input.read() < 0) {
                return
            } else {
                left--
            }
        }
    }

    private companion object {
        const val PING = "Ping"
        const val PART = ".part"
        const val BUFFER = RoomProtocol.BUFFER
    }
}
