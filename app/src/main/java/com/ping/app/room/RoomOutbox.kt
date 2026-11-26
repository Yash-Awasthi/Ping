// SPDX-License-Identifier: MIT
package com.ping.app.room

import com.ping.app.room.RoomProtocol.HOST_KEY
import com.ping.app.room.RoomProtocol.RoomFile
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * The outbound half of a room transfer: the host answering a request from its cache, from a
 * file this phone shared, or from a guest file it relays, and the bytes on their way out.
 *
 * The booking (which part is landing, who waits behind which leg) stays in [RoomTransfers];
 * this file only decides what leaves the phone and from where.
 */
/** Host: get [globalId] from byte [offset] to [requester] (an endpoint id, or [HOST_KEY] for the host itself). */
internal fun RoomTransfers.serve(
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
internal fun RoomTransfers.beginLeg(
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
internal fun RoomTransfers.guestName(endpointId: String) =
    names[endpointId]
        ?: host
            .state()
            .manifest.files
            .firstOrNull { it.ownerKey == endpointId }
            ?.ownerName
        ?: endpointId

/** The transfer the host sees for [gid], carrying its relay leg when it has one. */
internal fun RoomTransfers.reported(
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
internal fun RoomTransfers.refuse(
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
internal fun RoomTransfers.push(file: RoomFile) {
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
internal fun RoomTransfers.relayFailed(gid: String) {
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
internal fun RoomTransfers.forward(
    who: String,
    gid: String,
    growing: Landing,
    size: Long,
    from: Long,
) {
    val input = runCatching { growing.open() }.getOrNull() ?: return refuse(who, gid)
    streamOut(who, gid, input, size, from)
}

internal fun RoomTransfers.deliver(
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
internal fun RoomTransfers.sendShared(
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

internal fun RoomTransfers.streamOut(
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
