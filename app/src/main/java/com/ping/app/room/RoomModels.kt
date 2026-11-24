package com.ping.app.room

import com.ping.app.room.RoomProtocol.FileMeta
import com.ping.app.room.RoomProtocol.Manifest
import com.ping.app.room.RoomProtocol.Note

/** The state [RoomHub] exposes and the types that describe it, kept apart from the machine itself. */
enum class RoomRole { HOST, GUEST }

enum class RoomPhase {
    IDLE,

    /** Host: advertising, guests may knock. */
    OPEN,

    /** Guest: looking for a room holding the same gesture. */
    SEARCHING,

    /** Guest: connected, waiting for the host to let us in. */
    WAITING_APPROVAL,
    IN_ROOM,
    DENIED,
    NO_ROOM,

    /** The host closed the room or the link dropped. */
    CLOSED,
}

/** A guest that proved the room's gesture and waits for the host's decision. */
data class PendingGuest(
    val endpointId: String,
    val name: String,
)

data class Transfer(
    val status: Status,
    val bytes: Long = 0,
    val total: Long = 0,
    val path: String? = null,
    /** When bytes started arriving, for speed and time left. */
    val startedAt: Long = 0,
    /** Bytes already on disk when this attempt started; a failed transfer with bytes can resume. */
    val from: Long = 0,
    /** DONE: the SHA-256 verified while the bytes arrived, lowercase hex; "" when it was not computed. */
    val sha256: String = "",
    /** FAILED: the bytes did not match the checksum the sender sent, so they were thrown away. */
    val mismatch: Boolean = false,
    /** Host relay: the guest that owns the file, as the listing names it. */
    val relayFrom: String? = null,
    /** Host relay: the guest the bytes are passed on to, as the host can name it. */
    val relayTo: String? = null,
    /** Host relay: 1-based order among the legs this room's host has carried; 0 for anything else. */
    val relayOrder: Int = 0,
) {
    enum class Status { QUEUED, RECEIVING, DONE, FAILED }
}

data class RoomState(
    val role: RoomRole? = null,
    val phase: RoomPhase = RoomPhase.IDLE,
    /** Our owner key in the manifest: [HOST_KEY] for the host, the endpoint id the host gave us otherwise. */
    val myKey: String = "",
    /** Host only: guests that connected and wait for a decision. */
    val pending: List<PendingGuest> = emptyList(),
    val manifest: Manifest = Manifest(emptyList(), emptyList()),
    /** Files this phone offers to the room. */
    val shared: List<FileMeta> = emptyList(),
    val transfers: Map<String, Transfer> = emptyMap(),
    /** Guest, with [RoomPhase.NO_ROOM]: a room was reached but its gesture check failed. */
    val gestureMismatch: Boolean = false,
    /** Host: too many failed gesture checks, so the room stopped advertising. */
    val guessing: Boolean = false,
    val notes: List<Note> = emptyList(),
)

/** Guests the published manifest lists; the host is the first member, so it never counts itself. */
val RoomState.guestCount: Int
    get() = (manifest.members.size - 1).coerceAtLeast(0)

/** Host only: the manifest already lists everyone the room takes, so no guest is let in. */
val RoomState.isFull: Boolean
    get() = role == RoomRole.HOST && guestCount >= RoomProtocol.MAX_GUESTS
