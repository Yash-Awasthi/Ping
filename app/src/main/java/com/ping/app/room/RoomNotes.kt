package com.ping.app.room

import com.ping.app.room.RoomProtocol.Note
import com.ping.app.service.NearbyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The room's chat: short notes the host shares with everyone and a guest sends up for the host to
 * share. Bounded on purpose — a note list that grows without limit is a memory leak with a nicer
 * name.
 */
internal class RoomNotes(
    private val transport: NearbyTransport,
    private val scope: CoroutineScope,
    private val host: Host,
) {
    internal interface Host {
        fun state(): RoomState

        fun update(f: (RoomState) -> RoomState)

        fun myName(): String

        fun hostEndpoint(): String?

        /** Host: the endpoints that may be sent a note, which are the approved guests. */
        fun audience(): Collection<String>
    }

    /** Posts [text] to the room: the host shares it at once, a guest sends it up for the host to share. */
    fun post(text: String) {
        scope.launch {
            if (!RoomProtocol.noteFits(text)) return@launch
            val s = host.state()
            when {
                s.role == RoomRole.HOST -> share(Note(host.myName(), text))
                s.phase == RoomPhase.IN_ROOM -> host.hostEndpoint()?.let { send(it, Note(host.myName(), text)) }
            }
        }
    }

    // ponytail: no rate limit, a guest can flood notes; per-guest throttle if rooms get hostile.

    /** Host: a note from a guest becomes everyone's, named after the guest that sent it. */
    fun share(note: Note) {
        host.update { it.copy(notes = (it.notes + note).takeLast(RoomHub.MAX_NOTES)) }
        host.audience().forEach { send(it, note) }
    }

    /** Sends [list] to one endpoint: the notes someone missed before they were let in. */
    fun sendTo(
        endpointId: String,
        list: List<Note>,
    ) = list.forEach { send(endpointId, it) }

    private fun send(
        endpointId: String,
        note: Note,
    ) = transport.sendBytes(endpointId, RoomProtocol.frameText(RoomProtocol.T_NOTE, RoomProtocol.encodeNote(note)))
}
