package com.ping.app.room

import com.ping.app.room.RoomProtocol.FileMeta
import com.ping.app.room.RoomProtocol.GuestShare
import com.ping.app.room.RoomProtocol.Manifest
import com.ping.app.room.RoomProtocol.RoomFile
import com.ping.app.service.NearbyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Who is in the room and what each of them offers: the guest roster, the paged listings, and the
 * merged manifest both sides read.
 *
 * The setting is a star, so the host is the only one who merges anything: a guest sends its own
 * listing up and reads the whole room back down. Keeping the paging here means the protocol's page
 * numbers have exactly one owner.
 */
internal class RoomRoster(
    private val transport: NearbyTransport,
    private val scope: CoroutineScope,
    private val host: Host,
) {
    internal interface Host {
        fun state(): RoomState

        fun update(f: (RoomState) -> RoomState)

        fun myName(): String

        /** A link that has proved the gesture: only its guest may be shown in the pending list. */
        fun verified(endpointId: String): Boolean

        /** The host stopped waiting for this guest to prove itself. */
        fun hangUp(endpointId: String)

        /** A guest was let in, so it misses the notes posted before it arrived. */
        fun admitted(endpointId: String)
    }

    /** One guest of this room: its name, whether it was let in, and its listing pages so far. */
    internal class Member(
        var name: String,
        var approved: Boolean = false,
        var files: List<FileMeta> = emptyList(),
    ) {
        var named = false
        val pages = RoomProtocol.PageSet<FileMeta>()
    }

    private val members = ConcurrentHashMap<String, Member>()

    /** Revision of the listing this phone last sent, so receivers can tell its pages apart. */
    private var listingRev = 0
    private var manifestPages = RoomProtocol.PageSet<RoomFile>()

    fun size() = members.size

    fun member(endpointId: String): Member? = members[endpointId]

    fun add(endpointId: String) {
        members[endpointId] = Member(name = "…")
    }

    fun remove(endpointId: String): Member? = members.remove(endpointId)

    fun approved(): Map<String, Member> = members.filterValues { it.approved }

    /** The guests a note may reach: approved, and with a link that proved the gesture. */
    fun audience(): Collection<String> = members.filter { it.value.approved && host.verified(it.key) }.keys

    fun reset() {
        members.clear()
        listingRev = 0
        manifestPages = RoomProtocol.PageSet()
    }

    /** Host: shows the guests that are waiting to be let in, in the order they arrived. */
    fun refreshPending() {
        val pending =
            members
                .filter { !it.value.approved && host.verified(it.key) }
                .map { PendingGuest(it.key, it.value.name) }
        host.update { it.copy(pending = pending) }
    }

    /** Host: the merged listing changed, so it is rebuilt and re-paged to every approved guest. */
    fun broadcast(shared: List<FileMeta>) {
        val approved = approved()
        val manifest =
            RoomProtocol.merge(
                host.myName(),
                shared,
                approved.map { GuestShare(it.key, it.value.name, it.value.files) },
            )
        host.update { it.copy(manifest = manifest) }
        val frames =
            RoomProtocol
                .manifestPages(manifest, ++listingRev)
                .map { RoomProtocol.frameText(RoomProtocol.T_MANIFEST_DOWN, it) }
        approved.keys.forEach { id -> frames.forEach { transport.sendBytes(id, it) } }
    }

    /** Guest: tells the host what this phone is offering, as pages under a fresh revision. */
    fun sendUp(
        hostEndpoint: String,
        shared: List<FileMeta>,
    ) {
        RoomProtocol
            .metaPages(shared, ++listingRev)
            .forEach { transport.sendBytes(hostEndpoint, RoomProtocol.frameText(RoomProtocol.T_MANIFEST_UP, it)) }
    }

    /** Host: a guest named itself. */
    fun named(
        endpointId: String,
        text: String,
    ) {
        val g = members[endpointId] ?: return
        if (g.named) return
        g.named = true
        g.name = RoomProtocol.safeName(text).take(RoomHub.MAX_NAME)
        refreshPending()
    }

    /** Host: another page of a guest's listing arrived; true once the listing it belongs to is whole. */
    fun collectMeta(
        endpointId: String,
        text: String,
    ): Boolean {
        val g = members[endpointId] ?: return false
        if (!g.approved) return false
        val listing = RoomProtocol.decodeMetaPage(text)?.let(g.pages::add) ?: return false
        g.files = listing.files.take(RoomProtocol.MAX_FILES_PER_MEMBER)
        return true
    }

    /** Guest: the room's listing, page by page. */
    fun collectManifest(text: String): Manifest? {
        val listing = RoomProtocol.decodeManifestPage(text)?.let(manifestPages::add) ?: return null
        return Manifest(listing.files.take(RoomProtocol.MAX_ROOM_FILES), listing.members)
    }

    /**
     * Host: lets [endpointId] in or turns it away. A refusal waits for the frame to land before the
     * disconnect, so the guest hears why it was turned away.
     */
    fun decide(
        endpointId: String,
        allow: Boolean,
    ) {
        scope.launch {
            val g = members[endpointId] ?: return@launch
            if (!host.verified(endpointId)) return@launch
            if (allow) {
                g.approved = true
                transport.sendBytes(endpointId, RoomProtocol.frameText(RoomProtocol.T_APPROVED, endpointId))
                refreshPending()
                broadcast(host.state().shared)
                host.admitted(endpointId)
            } else {
                transport.sendBytes(endpointId, RoomProtocol.frame(RoomProtocol.T_DENIED))
                remove(endpointId)
                refreshPending()
                kotlinx.coroutines.delay(RoomHub.DISCONNECT_GRACE_MS)
                host.hangUp(endpointId)
            }
        }
    }

    /** Host: let every waiting guest in at once. */
    fun approveAll() {
        scope.launch { members.filterValues { !it.approved }.keys.forEach { decide(it, true) } }
    }
}
