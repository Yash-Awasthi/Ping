// SPDX-License-Identifier: MIT
package com.ping.app.room

/**
 * One row per peer, derived from the room state alone: who waits at the door, who is in, and how
 * far the bytes this phone moves for each of them have come. Nothing here assumes exactly two
 * peers; the list grows with the room.
 *
 * [bytes] is what this phone has moved for the peer, [total] what that work weighs. Once something
 * has moved the transfer totals are the yardstick; before that, the bytes the peer offers, so an
 * untouched peer still has a row to fill.
 */
data class RoomPeer(
    val key: String,
    val name: String,
    val state: State,
    val bytes: Long,
    val total: Long,
) {
    enum class State { WAITING, IN_ROOM, SENDING, RECEIVING, RELAYING, DONE, FAILED }

    /** Progress for the row's bar, clamped so a stale or negative count cannot leave it. */
    val percent: Int
        get() =
            if (total > 0) {
                (bytes.coerceAtLeast(0).toDouble() * 100 / total).toInt().coerceIn(0, 100)
            } else {
                0
            }
}

object RoomPeers {
    /** Every peer the room knows, one row each, in a stable name order. */
    fun of(state: RoomState): List<RoomPeer> {
        val drafts = LinkedHashMap<String, Draft>()

        fun draft(
            name: String,
            key: String,
        ): Draft? {
            if (name.isBlank()) return null
            return drafts.getOrPut(name.lowercase()) { Draft(name, key) }
        }

        state.pending.forEach { draft(it.name, it.endpointId)?.waiting = true }

        val selfName = selfName(state)
        state.manifest.files.forEach { file ->
            if (file.ownerKey != state.myKey && file.ownerName != selfName) {
                draft(file.ownerName, file.ownerKey)?.offered += file.size.coerceAtLeast(0)
            }
        }

        // The host is the first member and never a peer here; the rest are named before anyone moves bytes.
        state.manifest.members.forEachIndexed { index, name ->
            if (state.role == RoomRole.HOST && index == 0) return@forEachIndexed
            if (name == selfName) return@forEachIndexed
            draft(name, "member:$name")
        }

        state.transfers.forEach { (gid, transfer) ->
            val owner = RoomProtocol.ownerOf(gid)
            if (owner.isNotEmpty() && owner != state.myKey) {
                val name =
                    state.manifest.files
                        .firstOrNull { it.id == gid }
                        ?.ownerName ?: owner
                // A host pulls a guest's file, so the bytes are the guest's to send; a guest sees the
                // same stream arrive, which is receiving from its side.
                draft(name, owner)?.add(transfer, relay = false, sending = state.role == RoomRole.HOST)
            }
            if (transfer.relayOrder > 0) {
                transfer.relayTo?.takeIf { it.isNotBlank() }?.let { to ->
                    draft(to, "relay:$to")?.add(transfer, relay = true, sending = false)
                }
            }
        }

        return drafts.values
            .map { it.build() }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { peer: RoomPeer -> peer.name }.thenBy { it.key })
    }

    /** Our own display name when the room lists a file of ours; the host is simply the first member. */
    private fun selfName(state: RoomState): String? =
        when (state.role) {
            RoomRole.GUEST ->
                state.manifest.files
                    .firstOrNull { it.ownerKey == state.myKey }
                    ?.ownerName
            RoomRole.HOST, null -> null
        }

    private class Draft(
        val name: String,
        val key: String,
    ) {
        var waiting = false
        var offered = 0L
        var transferBytes = 0L
        var transferTotal = 0L
        var moved = false
        var active = 0
        var done = 0
        var failed = 0
        var relaying = false
        var sending = false

        fun add(
            transfer: Transfer,
            relay: Boolean,
            sending: Boolean,
        ) {
            moved = true
            val total = transfer.total.coerceAtLeast(0)
            transferTotal += total
            when (transfer.status) {
                Transfer.Status.DONE -> {
                    done++
                    transferBytes += total
                }
                Transfer.Status.FAILED -> {
                    failed++
                    transferBytes += transfer.bytes.coerceIn(0, total)
                }
                Transfer.Status.QUEUED, Transfer.Status.RECEIVING -> {
                    active++
                    if (relay) {
                        relaying = true
                    } else if (sending) {
                        this.sending = true
                    }
                    transferBytes += transfer.bytes.coerceIn(0, total)
                }
            }
        }

        fun build(): RoomPeer {
            val total = if (moved && transferTotal > 0) transferTotal else offered
            val state =
                when {
                    waiting -> RoomPeer.State.WAITING
                    active > 0 ->
                        when {
                            relaying -> RoomPeer.State.RELAYING
                            sending -> RoomPeer.State.SENDING
                            else -> RoomPeer.State.RECEIVING
                        }
                    failed > 0 -> RoomPeer.State.FAILED
                    done > 0 -> RoomPeer.State.DONE
                    else -> RoomPeer.State.IN_ROOM
                }
            return RoomPeer(key, name, state, transferBytes, total)
        }
    }
}
