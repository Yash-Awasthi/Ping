package com.ping.app.room

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** How one stream ended: whole, cut short, or with a checksum that does not match. */
internal enum class Outcome { DONE, CUT, BAD }

/**
 * A relayed file growing in the cache. Readers see bytes as they land and fail at the end unless the
 * upstream's checksum held, so a forwarded copy is never better than the cache.
 */
internal class Landing(
    private val part: File,
    private val dest: File,
) {
    private var landed = 0L
    private var ok: Boolean? = null
    private var moved = false

    @Synchronized fun grew(to: Long) {
        landed = to
        (this as Object).notifyAll()
    }

    @Synchronized fun end(passed: Boolean) {
        ok = passed
        (this as Object).notifyAll()
    }

    /** Under the lock so [open] never looks for the part after it moved; open readers keep the file. */
    @Synchronized fun move() {
        Files.move(part.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        moved = true
    }

    /** The whole file from byte 0, blocking for bytes still on their way. */
    @Synchronized fun open(): InputStream {
        val channel = FileChannel.open((if (moved) dest else part).toPath(), StandardOpenOption.READ)
        return object : InputStream() {
            private var pos = 0L

            override fun read(): Int =
                ByteArray(1).let {
                    if (read(it, 0, 1) <
                        0
                    ) {
                        -1
                    } else {
                        it[0].toInt() and 0xff
                    }
                }

            override fun read(
                b: ByteArray,
                off: Int,
                len: Int,
            ): Int {
                if (len == 0) return 0
                val ready = ready(pos)
                if (ready < 0) return -1
                val n = channel.read(ByteBuffer.wrap(b, off, minOf(len.toLong(), ready).toInt()), pos)
                if (n > 0) pos += n
                return n
            }

            override fun close() = channel.close()
        }
    }

    /** Bytes readable past [pos], or -1 once a checked file ends; throws when the upstream failed. */
    @Synchronized private fun ready(pos: Long): Long {
        while (pos >= landed && ok == null) (this as Object).wait()
        return when {
            pos < landed -> landed - pos
            ok == true -> -1
            else -> throw IOException("relay upstream failed")
        }
    }
}
