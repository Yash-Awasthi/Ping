package com.ping.app.room

import com.ping.app.room.RoomProtocol.HOST_KEY
import com.ping.app.room.RoomProtocol.RoomFile
import com.ping.app.service.NearbyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.SequenceInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The bytes half of a room: who asked for what, which .part file is growing, and which guest waits
 * behind a relay.
 *
 * The hub keeps the radio, the gesture check and the routing; this keeps everything that only makes
 * sense once a link is up. It asks the room questions through [Host] instead of reaching into it, so
 * the state machine is readable on its own and cannot quietly grow a second copy of the room state.
 */
internal class RoomTransfers(
    private val transport: NearbyTransport,
    private val scope: CoroutineScope,
    private val io: CoroutineScope,
    cacheRoot: File,
    downloadRoot: () -> File,
    private val host: Host,
) {
    /** What the transfer state machine needs from the room it lives in. */
    internal interface Host {
        fun state(): RoomState

        /** Bumped on every reset, so a stream from an earlier room drops its result. */
        fun epoch(): Int

        fun setTransfer(
            gid: String,
            t: Transfer,
        )

        /** Host: is this endpoint a guest of this room? */
        fun isGuest(endpointId: String): Boolean

        /** Opener for a locally shared file, or null when the URI no longer reads. */
        fun sharedOpener(localId: String): InputStream?

        /** Guest: the host this room was joined through, or null before the link is up. */
        fun hostEndpoint(): String?
    }

    private val wanted: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Files asked for while [MAX_PARALLEL] were already on their way, in the order asked; control thread only. */
    private val backlog = ArrayDeque<String>()

    /** Host: guest files on their way into the cache, and who waits for them from which offset. */
    private val relay = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    /** Host: the size each relay passed the disk check at; the owner cannot grow it after. */
    private val admitted = ConcurrentHashMap<String, Long>()
    private val cache = ConcurrentHashMap<String, File>()

    /** Host: relayed files still landing in the cache, which requesters already read as they grow. */
    private val landing = ConcurrentHashMap<String, Landing>()

    /** Host: names seen while guests waited at the door, so a relay leg can show who asked. */
    private val names = ConcurrentHashMap<String, String>()

    /** Host: the relay leg each guest file travels on, in the order the host first pushed it. */
    private val legOwner = ConcurrentHashMap<String, String>()
    private val legGuest = ConcurrentHashMap<String, String>()
    private val legOrder = ConcurrentHashMap<String, Int>()
    private val legs = AtomicInteger(0)

    /** Guest: where each requested file lands; its `.part` survives a failed attempt for a resume. */
    private val partials = ConcurrentHashMap<String, File>()

    /** Files that already fell back from a resume to a full download this attempt. */
    private val restarted: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** When each wanted or relayed file last made progress, for the idle timeout. */
    private val lastBytes = ConcurrentHashMap<String, Long>()

    /** Streams being read per file; a result only counts while its stream is still the one listed. */
    private val inflight = ConcurrentHashMap<String, InputStream>()

    /** Per file: the digest a finished receive verified, and whether its stream ended with the wrong one. */
    private val shaOf = ConcurrentHashMap<String, String>()
    private val badDigest: MutableSet<String> = ConcurrentHashMap.newKeySet()

    internal var idleMs = IDLE_MS
    internal var relayCap = RELAY_CAP

    // Downloads

    /**
     * Ask for [globalId]; the file arrives as a stream and lands in [RoomState.transfers]. After a
     * failed attempt this resumes from the bytes already kept.
     */
    fun download(globalId: String) {
        scope.launch {
            val s = host.state()
            val file = s.manifest.files.firstOrNull { it.id == globalId } ?: return@launch
            if (file.ownerKey == s.myKey || s.transfers[globalId]?.status in ACTIVE) return@launch
            restarted -= globalId
            if (wanted.size < MAX_PARALLEL) return@launch fetch(file)
            backlog += globalId
            host.setTransfer(globalId, Transfer(Transfer.Status.QUEUED, keptBytes(globalId), file.size))
        }
    }

    /** Starts held-back downloads while a slot is free; a file that left the room fails instead. */
    private fun pump() {
        while (wanted.size < MAX_PARALLEL) {
            val gid = backlog.removeFirstOrNull() ?: return
            host
                .state()
                .manifest.files
                .firstOrNull { it.id == gid }
                ?.let(::fetch) ?: failTransfer(gid)
        }
    }

    private fun fetch(file: RoomFile) {
        val gid = file.id
        wanted += gid
        touch(gid)
        if (host.state().role == RoomRole.HOST) {
            host.setTransfer(gid, Transfer(Transfer.Status.QUEUED, keptBytes(gid), file.size))
            serve(HOST_KEY, gid, 0)
            return
        }
        val dest = partials.getOrPut(gid) { downloadFile(file.name, file.path) }
        // A rejoin gives the same bytes a new global id; the digest keeps the unfinished tail.
        files.resumePart(dest, file.sha256, file.size)
        val offset = freshPart(dest, file.size).length()
        host.setTransfer(gid, Transfer(Transfer.Status.QUEUED, offset, file.size))
        host.hostEndpoint()?.let {
            transport.sendBytes(
                it,
                RoomProtocol.frameText(RoomProtocol.T_REQUEST, RoomProtocol.request(gid, offset)),
            )
        }
    }

    /** Host: get [globalId] from byte [offset] to [requester] (an endpoint id, or [HOST_KEY] for the host itself). */
    fun serve(
        requester: String,
        globalId: String,
        offset: Long,
    ) {
        val file =
            host
                .state()
                .manifest.files
                .firstOrNull { it.id == globalId } ?: return refuse(requester, globalId)
        val owner = file.ownerKey
        when {
            owner == HOST_KEY -> if (requester != HOST_KEY) sendShared(requester, globalId, offset)
            cache[globalId]?.exists() == true -> deliver(requester, globalId, cache.getValue(globalId), offset)
            requester != HOST_KEY && landing[globalId] != null ->
                forward(requester, globalId, landing.getValue(globalId), admitted[globalId] ?: file.size, offset)
            host.isGuest(owner) -> {
                val fresh = relay[globalId] == null
                relay.getOrPut(globalId) { ConcurrentHashMap() }[requester] = offset
                if (fresh) {
                    if (requester != HOST_KEY) beginLeg(file, requester, globalId)
                    push(file)
                }
            }
            else -> refuse(requester, globalId)
        }
    }

    /**
     * Host: a guest's file starts its way through the host. The leg gets the next order and the names
     * the host can put on it, so the room screen can show what it is passing on and for whom.
     */
    private fun beginLeg(
        file: RoomFile,
        requester: String,
        gid: String,
    ) {
        legOrder[gid] = legs.incrementAndGet()
        legOwner[gid] = file.ownerName
        legGuest[gid] = guestName(requester)
        host.setTransfer(gid, reported(gid, Transfer.Status.QUEUED, 0, file.size))
    }

    /** Host: [endpointId]'s display name when the room knows one, else the link id it is known by. */
    private fun guestName(endpointId: String) =
        names[endpointId]
            ?: host
                .state()
                .manifest.files
                .firstOrNull { it.ownerKey == endpointId }
                ?.ownerName
            ?: endpointId

    /** The transfer the host sees for [gid], carrying its relay leg when it has one. */
    private fun reported(
        gid: String,
        status: Transfer.Status,
        bytes: Long,
        total: Long,
        path: String? = null,
        startedAt: Long = 0,
        from: Long = 0,
        sha256: String = "",
        mismatch: Boolean = false,
    ) = Transfer(
        status,
        bytes,
        total,
        path,
        startedAt,
        from,
        sha256,
        mismatch,
        relayFrom = legOwner[gid],
        relayTo = legGuest[gid],
        relayOrder = legOrder[gid] ?: 0,
    )

    /** Host: [gid] will not reach [who], which frees the download slot it holds. */
    private fun refuse(
        who: String,
        gid: String,
    ) {
        if (who == HOST_KEY) {
            failTransfer(gid)
        } else {
            transport.sendBytes(who, RoomProtocol.frameText(RoomProtocol.T_FAILED, gid))
        }
    }

    /**
     * Host: ask a guest for its file, resuming whatever part of it the cache already holds. Refused
     * when the cache would pass [relayCap] or the disk, counting what other relays still owe.
     *
     * `usableSpace` is deliberately the conservative number: bytes another app could claim today
     * are not counted, because a room stops pushing rather than promising space it cannot see.
     */
    @Suppress("UsableSpace")
    private fun push(file: RoomFile) {
        val dest = cacheFile(file.id)
        // Host side of the same rule: keep what this cache already had under the digest, so a
        // second requester whose owner key changed resumes instead of restarting its leg.
        files.resumePart(dest, file.sha256, file.size)
        val offset = freshPart(dest, file.size).length()
        val owed =
            relay.keys.sumOf { gid ->
                val size = if (gid == file.id) file.size else admitted[gid] ?: 0
                (size - partOf(cacheFile(gid)).length()).coerceAtLeast(0)
            }
        val onDisk = cacheDir().listFiles().orEmpty().sumOf { it.length() }
        if (onDisk + owed > relayCap || cacheDir().usableSpace <= owed) return relayFailed(file.id)
        admitted[file.id] = file.size
        touch(file.id)
        transport.sendBytes(
            file.ownerKey,
            RoomProtocol.frameText(
                RoomProtocol.T_PUSH,
                RoomProtocol.request(RoomProtocol.localIdOf(file.id), offset),
            ),
        )
    }

    /** Host: a relayed file will not come; everyone waiting for it hears so. */
    fun relayFailed(gid: String) {
        admitted.remove(gid)
        val file =
            host
                .state()
                .manifest
                .files
                .firstOrNull { it.id == gid }
        val dest = cacheFile(gid)
        if (file != null) files.keepPart(dest, file.sha256, file.size)
        files.release(dest)
        relay
            .remove(gid)
            ?.keys
            ?.forEach { refuse(it, gid) }
        if (legOrder.containsKey(gid)) {
            val total =
                host
                    .state()
                    .manifest.files
                    .firstOrNull { it.id == gid }
                    ?.size ?: 0
            host.setTransfer(gid, reported(gid, Transfer.Status.FAILED, keptBytes(gid), total))
        }
    }

    /** Host: stream a relayed file to [who] while it still lands; a part already gone fails instead. */
    private fun forward(
        who: String,
        gid: String,
        growing: Landing,
        size: Long,
        from: Long,
    ) {
        val input = runCatching { growing.open() }.getOrNull() ?: return refuse(who, gid)
        streamOut(who, gid, input, size, from)
    }

    private fun deliver(
        requester: String,
        globalId: String,
        file: File,
        offset: Long,
    ) {
        val e = host.epoch()
        if (requester == HOST_KEY) {
            io.launch { if (e == host.epoch()) finish(globalId, file) }
        } else {
            streamOut(requester, globalId, FileInputStream(file), file.length(), offset)
        }
    }

    /** Sends our own file; when it cannot, the other end hears so, as either end holds a slot until it does. */
    fun sendShared(
        endpointId: String,
        globalId: String,
        offset: Long,
    ) {
        val localId = RoomProtocol.localIdOf(globalId)
        val meta = host.state().shared.firstOrNull { it.id == localId }
        val input = host.sharedOpener(localId)
        if (meta == null || input == null) {
            transport.sendBytes(endpointId, RoomProtocol.frameText(RoomProtocol.T_FAILED, globalId))
            return
        }
        streamOut(endpointId, globalId, input, meta.size, offset)
    }

    private fun streamOut(
        endpointId: String,
        globalId: String,
        body: InputStream,
        size: Long,
        offset: Long,
    ) {
        val skip = offset.coerceIn(0, size)
        val stream =
            SequenceInputStream(
                ByteArrayInputStream(RoomProtocol.header(globalId, skip)),
                RoomProtocol.withDigest(body, skip),
            )
        if (!transport.sendStream(endpointId, stream, size - skip)) {
            runCatching { body.close() }
            transport.sendBytes(endpointId, RoomProtocol.frameText(RoomProtocol.T_FAILED, globalId))
        }
    }

    fun onStream(
        endpointId: String,
        stream: InputStream,
    ) {
        val e = host.epoch()
        stream.use { input ->
            val (gid, offset) = RoomProtocol.readHeader(input)?.let(RoomProtocol::parseRequest) ?: return
            val s = host.state()
            val file = s.manifest.files.firstOrNull { it.id == gid }
            if (s.role == RoomRole.GUEST) {
                if (endpointId != host.hostEndpoint() || gid !in wanted) return
                val dest = partials[gid]
                if (file == null || dest == null) return onControl(e) { failTransfer(gid) }
                inflight[gid] = input
                val outcome = receive(input, dest, gid, file.size, offset, e)
                onControl(e) {
                    if (!inflight.remove(gid, input)) return@onControl
                    when (outcome) {
                        Outcome.DONE -> {
                            partials.remove(gid)
                            finish(gid, dest)
                        }
                        Outcome.CUT -> failTransfer(gid)
                        Outcome.BAD ->
                            if (offset > 0 && restarted.add(gid)) {
                                badDigest -= gid // A stale prefix is the likely cause; one clean run decides.
                                fetch(file)
                            } else {
                                partials.remove(gid)
                                failTransfer(gid)
                            }
                    }
                }
            } else {
                if (file == null) {
                    if (endpointId == RoomProtocol.ownerOf(gid)) onControl(e) { relayFailed(gid) }
                    return
                }
                // The host only takes bytes from the guest that owns the file, and only if someone asked.
                if (endpointId != file.ownerKey || relay[gid].isNullOrEmpty()) return
                // A listing re-sent after the push could claim a larger size than the disk check allowed.
                val size = admitted[gid]?.takeIf { it == file.size } ?: return onControl(e) { relayFailed(gid) }
                val dest = cacheFile(gid)
                val growing = Landing(partOf(dest), dest)
                landing[gid] = growing
                inflight[gid] = input
                // Guests already waiting read the file as it lands instead of after it is whole.
                onControl(e) {
                    val waiting = relay[gid] ?: return@onControl
                    waiting.keys.filter { it != HOST_KEY }.forEach { who ->
                        waiting.remove(who)?.let { from -> forward(who, gid, growing, size, from) }
                    }
                }
                var outcome = Outcome.CUT
                try {
                    outcome = receive(input, dest, gid, size, offset, e, growing)
                } finally {
                    growing.end(outcome == Outcome.DONE)
                }
                onControl(e) {
                    landing.remove(gid, growing)
                    if (!inflight.remove(gid, input)) return@onControl
                    when (outcome) {
                        Outcome.DONE -> {
                            cache[gid] = dest
                            admitted.remove(gid)
                            files.release(dest)
                            val waiting = relay.remove(gid)
                            waiting?.forEach { (who, from) -> deliver(who, gid, dest, from) }
                            // With no local copy asked for, finish() never runs, so the leg ends here.
                            if (legOrder.containsKey(gid) && waiting?.containsKey(HOST_KEY) != true) {
                                host.setTransfer(
                                    gid,
                                    reported(
                                        gid,
                                        Transfer.Status.DONE,
                                        dest.length(),
                                        dest.length(),
                                        dest.path,
                                        sha256 = shaOf[gid].orEmpty(),
                                    ),
                                )
                            }
                        }
                        Outcome.CUT -> relayFailed(gid)
                        Outcome.BAD ->
                            if (offset > 0 &&
                                !relay[gid].isNullOrEmpty() &&
                                restarted.add(gid)
                            ) {
                                badDigest -= gid
                                push(file)
                            } else {
                                relayFailed(gid)
                            }
                    }
                }
            }
        }
    }

    private fun receive(
        input: InputStream,
        dest: File,
        gid: String,
        size: Long,
        offset: Long,
        e: Int,
        growing: Landing? = null,
    ): Outcome {
        // A guest hears every stream it asked for; the host hears a relay leg and its own downloads.
        val watching = host.state().role == RoomRole.GUEST || relay.containsKey(gid)
        val part = partOf(dest)
        if (offset > size || offset > part.length()) {
            part.delete()
            return Outcome.BAD
        }
        val started = System.currentTimeMillis()
        var count = offset
        val outcome =
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(BUFFER)
                RandomAccessFile(part, "rw").use { it.setLength(offset) }
                growing?.grew(offset)
                part.inputStream().use { prefix ->
                    var n = prefix.read(buf)
                    while (n >= 0) {
                        digest.update(buf, 0, n)
                        n = prefix.read(buf)
                    }
                }
                if (watching) {
                    host.setTransfer(
                        gid,
                        reported(gid, Transfer.Status.RECEIVING, count, size, startedAt = started, from = offset),
                    )
                }
                var lastReport = System.nanoTime()
                var lastCount = count
                FileOutputStream(part, true).use { out ->
                    while (count < size && e == host.epoch()) {
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), size - count).toInt())
                        if (n < 0) break
                        touch(gid)
                        count += n
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                        growing?.grew(count)
                        // Time keeps a fast link quiet; the quarter keeps a short relay visible before it ends.
                        val now = System.nanoTime()
                        if (watching &&
                            e == host.epoch() &&
                            (
                                now - lastReport >= REPORT_NANOS ||
                                    count - lastCount >= (size / REPORT_STEPS).coerceAtLeast(1)
                            )
                        ) {
                            lastReport = now
                            lastCount = count
                            host.setTransfer(
                                gid,
                                reported(
                                    gid,
                                    Transfer.Status.RECEIVING,
                                    count,
                                    size,
                                    startedAt = started,
                                    from = offset,
                                ),
                            )
                        }
                    }
                }
                val computed = digest.digest()
                when {
                    count < size || e != host.epoch() -> Outcome.CUT
                    !RoomProtocol.trailerMatches(input, computed) -> {
                        badDigest += gid
                        Outcome.BAD
                    }
                    else -> {
                        if (growing != null) {
                            growing.move()
                        } else {
                            Files.move(part.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                        shaOf[gid] = RoomProtocol.hex(computed)
                        Outcome.DONE
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Room transfer %s stopped at %d of %d", gid, count, size)
                Outcome.CUT
            }
        if (outcome == Outcome.BAD) {
            Timber.w("Room transfer %s failed its checksum", gid)
            part.delete()
            // A kept tail that failed is worse than none: drop it so the retry begins at zero.
            files.discard(dest)
        }
        return outcome
    }

    private fun finish(
        gid: String,
        file: File,
    ) {
        // The part became [file]; the digest claim has done its job.
        files.release(file)
        // Host copying a relayed file out of the cache; guests already wrote straight to the download.
        val meta =
            host
                .state()
                .manifest.files
                .firstOrNull { it.id == gid }
        val dest =
            if (file.parentFile == cacheDir()) {
                downloadFile(meta?.name ?: "file", meta?.path.orEmpty()).also {
                    val part = partOf(it).toPath()
                    // A hard link costs nothing where cache and downloads share a file system; else a native copy.
                    runCatching {
                        Files.deleteIfExists(part)
                        Files.createLink(part, file.toPath())
                    }.getOrElse { Files.copy(file.toPath(), part, StandardCopyOption.REPLACE_EXISTING) }
                    Files.move(part, it.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } else {
                file
            }
        wanted -= gid
        restarted -= gid
        val sha = shaOf[gid].orEmpty()
        host.setTransfer(
            gid,
            reported(gid, Transfer.Status.DONE, dest.length(), dest.length(), dest.path, sha256 = sha),
        )
        scope.launch { pump() }
    }

    private fun touch(gid: String) {
        lastBytes[gid] = System.currentTimeMillis()
    }

    /** Host: keeps the names of guests still at the door, in case one of them asks for a file. */
    private fun rememberNames() {
        host.state().pending.forEach { names[it.endpointId] = it.name }
    }

    /** Fails files that made no progress for [idleMs], whatever stopped them, so their slots free up. */
    fun checkIdle() {
        rememberNames()
        val stale = System.currentTimeMillis() - idleMs
        lastBytes.filterValues { it < stale }.keys.forEach { gid ->
            lastBytes.remove(gid)
            inflight.remove(gid)?.let { runCatching { it.close() } }
            if (relay.containsKey(gid)) relayFailed(gid)
            if (gid in wanted) failTransfer(gid)
        }
    }

    fun failTransfer(gid: String) {
        wanted -= gid
        val file =
            host
                .state()
                .manifest
                .files
                .firstOrNull { it.id == gid }
        // Keep the bytes under the digest before dropping the attempt, so a rejoin with a new owner
        // key finds them. The kept length is still the offset the next request asks from.
        if (host.state().role == RoomRole.GUEST) {
            partials[gid]?.let { dest ->
                files.keepPart(dest, file?.sha256.orEmpty(), file?.size ?: 0)
                files.release(dest)
            }
        }
        val total = file?.size ?: 0
        val mismatch = badDigest.remove(gid) != null
        host.setTransfer(gid, reported(gid, Transfer.Status.FAILED, keptBytes(gid), total, mismatch = mismatch))
        scope.launch { pump() }
    }

    /** Bytes of [gid] already on disk from earlier attempts. */
    private fun keptBytes(gid: String): Long {
        val dest = if (host.state().role == RoomRole.HOST) cacheFile(gid) else partials[gid] ?: return 0
        return partOf(dest).length()
    }

    // Files: the naming rules live in RoomFiles, which is pure file logic and has its own tests.

    private val files = RoomFiles(cacheRoot = cacheRoot, downloadRoot = downloadRoot, inUse = { partials.values })

    private fun cacheDir() = files.cacheDir()

    private fun cacheFile(gid: String) = files.cacheFile(gid)

    private fun partOf(dest: File) = files.partOf(dest)

    private fun freshPart(
        dest: File,
        size: Long,
    ) = files.freshPart(dest, size)

    private fun downloadDir() = files.downloadDir()

    private fun downloadFile(
        name: String,
        path: String,
    ) = files.downloadFile(name, path)

    /** Drops every part, cache file and in-flight stream of the room that just ended. */
    fun reset() {
        wanted.clear()
        backlog.clear()
        relay.clear()
        admitted.clear()
        cache.clear()
        legOwner.clear()
        legGuest.clear()
        legOrder.clear()
        legs.set(0)
        names.clear()
        landing.values.forEach { it.end(false) }
        landing.clear()
        inflight.values.forEach { runCatching { it.close() } }
        inflight.clear()
        lastBytes.clear()
        shaOf.clear()
        badDigest.clear()
        partials.values.forEach { partOf(it).delete() }
        partials.clear()
        restarted.clear()
        files.releaseAll()
        cacheDir().deleteRecursively()
    }

    /** Runs [block] on the control thread unless the room was reset since [e]. */
    private fun onControl(
        e: Int,
        block: () -> Unit,
    ) {
        scope.launch { if (e == host.epoch()) block() }
    }

    /** Host: [endpointId] left, so drop what it owed and fail the relays only it could feed. */
    fun dropEndpoint(endpointId: String) {
        relay.values.forEach { it.remove(endpointId) }
        relay.keys.filter { RoomProtocol.ownerOf(it) == endpointId }.forEach(::relayFailed)
    }

    /** Guest: the host went away, so a queued file cannot start and an in-flight one cannot finish. */
    fun abandonAll(): Map<String, Transfer> {
        backlog.clear()
        return host.state().transfers.mapValues { (_, t) ->
            if (t.status in ACTIVE) t.copy(status = Transfer.Status.FAILED) else t
        }
    }

    /** Guest: is [gid] a file this phone asked for? */
    fun isWanted(gid: String) = gid in wanted

    companion object {
        /** Downloads in flight at once: enough to hide each request's round trip, few enough to keep streams fast. */
        const val MAX_PARALLEL = 3

        const val BUFFER = RoomProtocol.BUFFER

        /** Progress by time, not bytes: a fast link would otherwise rebuild the state many times a second. */
        const val REPORT_NANOS = 200_000_000L

        /** Reports also land at every quarter of the file, so a short relay shows its bytes before it ends. */
        const val REPORT_STEPS = 4

        /** A transfer with no new bytes for this long gives up its slot. */
        const val IDLE_MS = 30_000L

        // ponytail: no eviction, the relay cache only empties when the room closes; LRU if rooms run long.
        const val RELAY_CAP = 2L shl 30

        val ACTIVE = setOf(Transfer.Status.QUEUED, Transfer.Status.RECEIVING)
    }
}
