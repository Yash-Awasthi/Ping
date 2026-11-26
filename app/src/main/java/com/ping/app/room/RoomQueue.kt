package com.ping.app.room

import com.ping.app.room.RoomProtocol.RoomFile

/**
 * The room's download queue as one aggregate: how many files are done, moving, waiting or failed,
 * how far the bytes of the whole set have come, and which file would start next. Pure, so the
 * numbers can be checked without a radio.
 */
data class RoomQueue(
    val total: Int,
    val done: Int,
    val receiving: Int,
    val queued: Int,
    val failed: Int,
    val notStarted: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
    val next: RoomFile?,
) {
    /** Whole-queue progress in percent, never below 0 or above 100. */
    val percent: Int
        get() =
            when {
                bytesTotal > 0 -> (bytesDone.coerceAtLeast(0) * 100 / bytesTotal).coerceIn(0, 100).toInt()
                // Nothing weighs anything: the file counts are the only progress there is.
                total > 0 -> (done * 100 / total).coerceIn(0, 100)
                else -> 0
            }

    /** Files a "download all" would still ask for: never started, or failed and worth retrying. */
    val fetchable: Int get() = notStarted + failed

    companion object {
        /**
         * Folds [files], in their listing order, with the transfer each one has, if any. A file with
         * no transfer has not been asked for; downloads are queued in listing order, so that order
         * is also the age order and breaks any tie for [next].
         */
        fun of(
            files: List<RoomFile>,
            transfers: Map<String, Transfer>,
        ): RoomQueue {
            var done = 0
            var receiving = 0
            var queued = 0
            var failed = 0
            var notStarted = 0
            var bytesDone = 0L
            var bytesTotal = 0L
            var next: RoomFile? = null
            for (file in files) {
                val size = file.size.coerceAtLeast(0)
                bytesTotal += size
                when (transfers[file.id]?.status) {
                    Transfer.Status.DONE -> {
                        done++
                        bytesDone += size
                    }
                    Transfer.Status.RECEIVING -> {
                        receiving++
                        bytesDone += (transfers.getValue(file.id).bytes).coerceIn(0, size)
                    }
                    Transfer.Status.QUEUED -> {
                        queued++
                        if (next == null) next = file
                    }
                    Transfer.Status.FAILED -> failed++
                    null -> notStarted++
                }
            }
            return RoomQueue(files.size, done, receiving, queued, failed, notStarted, bytesDone, bytesTotal, next)
        }
    }
}
