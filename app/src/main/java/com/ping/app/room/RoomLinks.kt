package com.ping.app.room

import com.ping.app.service.NearbyTransport
import com.ping.app.service.Pairing
import com.ping.app.utils.Pake
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/**
 * Getting a peer through the door: the gesture check, the knock a guest makes, and the timers that
 * keep a silent link from holding a slot forever.
 *
 * One gesture check per connection, proved with the same PAKE exchange a swap uses. A host must also
 * approve the guest by hand, so a stranger who guessed the gesture still sees nothing. The hub keeps
 * the room state; this keeps the half-finished links and the search.
 */
internal class RoomLinks(
    private val transport: NearbyTransport,
    private val scope: CoroutineScope,
    private val session: () -> Job,
    private val host: Host,
) {
    /** What the handshake needs to know about the room it is letting people into. */
    internal interface Host {
        fun state(): RoomState

        fun update(f: (RoomState) -> RoomState)

        fun code(): String

        fun localAdvert(): String

        fun myName(): String

        fun verifyMs(): Long

        fun hostEndpoint(): String?

        fun setHostEndpoint(endpointId: String?)

        /** Host: guests already connected, which counts toward the cap. */
        fun guestCount(): Int

        /** Host: a link just connected and waits to prove the gesture. */
        fun addGuest(endpointId: String)

        fun removeGuest(endpointId: String)

        /** Host: a guest proved the gesture, so the pending list changed. */
        fun guestVerified()

        /** Guest: the host proved the gesture; searching is over and approval is not. */
        fun hostVerified(endpointId: String)

        /** Host: a link spent a guess, so the room may decide to stop advertising. */
        fun spendGuess()

        /** Guest: no room holds this gesture. */
        fun noRoom()

        /** The search timer belongs to the search, so it is cancelled with it. */
        fun onSearchTimeout(block: () -> Unit)
    }

    /** One gesture check per connection; [verified] once the peer's tag checked out. */
    private class Link(
        val session: Pake.Session,
        val context: ByteArray,
    ) {
        var keys: Pake.Keys? = null
        var verified = false
    }

    private val links = ConcurrentHashMap<String, Link>()
    private val linkTokens = ConcurrentHashMap<String, ByteArray>()

    /**
     * The token of the connection we are accepting, captured when it was initiated. The PAKE context
     * is built from it rather than from [linkTokens], because a disconnect from the *previous*
     * connection to the same endpoint can arrive late and wipe that map — which used to change one
     * side's context, make the handshake disagree, and report a slow link as a different gesture.
     */
    private val acceptTokens = ConcurrentHashMap<String, ByteArray>()
    private val earlyShares = ConcurrentHashMap<String, ByteArray>()

    /** Host: links accepted but not yet connected, which count toward [RoomProtocol.MAX_GUESTS]. */
    private val accepting: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Guest: rooms already heard while the guest was still making the gesture; endpointId to advertisement. */
    private val seen = ConcurrentHashMap<String, String>()

    /** Guest: rooms whose gesture check failed, never retried this search. */
    private val tried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Guest: rooms that went quiet or dropped once without a gesture check, which get one more knock. */
    private val missed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Guest: bumped per knock and per connect, so only the latest timer may hang up. */
    private var knock = 0

    private var searchJob: Job? = null

    /** Host: gesture checks failed in this room. */
    private var guesses = 0

    /** Guest: some room this search reached held a different gesture. */
    private var mismatched = false

    fun token(
        endpointId: String,
        token: ByteArray,
    ) {
        linkTokens[endpointId] = token
    }

    fun onFound(
        endpointId: String,
        remoteName: String,
    ) {
        seen[endpointId] = remoteName
        if (host.state().role == RoomRole.GUEST) knockNext()
    }

    fun onLost(endpointId: String) {
        seen.remove(endpointId)
    }

    /** Host: a search with a time limit, so a phone nobody answers does not search forever. */
    fun startSearch(searchMs: Long) {
        searchJob?.cancel()
        searchJob =
            scope.launch(session()) {
                delay(searchMs)
                if (host.state().phase == RoomPhase.SEARCHING) noRoom()
            }
    }

    /** Guest: connect to the first room in our gesture's bucket we have not already failed with. */
    fun knockNext() {
        if (host.hostEndpoint() != null || host.state().phase != RoomPhase.SEARCHING) return
        val (id, _) = Pairing.firstMatch(host.code(), seen, tried) ?: return
        host.setHostEndpoint(id)
        val k = ++knock
        transport.requestConnection(host.localAdvert(), id)
        // A request that fails never calls back, so a silent knock counts as a failed one.
        watch(id) { knock == k && host.hostEndpoint() == id && host.state().phase == RoomPhase.SEARCHING }
    }

    /** Hangs up on [endpointId] unless its gesture checked out within [RoomHub.VERIFY_MS]; [still] says it did not. */
    private fun watch(
        endpointId: String,
        still: () -> Boolean,
    ) {
        scope.launch(session()) {
            delay(host.verifyMs())
            if (still()) gestureFailed(endpointId)
        }
    }

    fun initiated(
        endpointId: String,
        remoteName: String,
    ) {
        val s = host.state()
        val ok =
            Pairing.matches(host.code(), remoteName) &&
                when (s.role) {
                    // Accepted links count before they connect, or a burst of knocks could pass the cap.
                    RoomRole.HOST -> !s.guessing && host.guestCount() + accepting.size < RoomProtocol.MAX_GUESTS
                    RoomRole.GUEST -> endpointId == host.hostEndpoint() && endpointId !in tried
                    null -> false
                }
        if (!ok) return transport.rejectConnection(endpointId)
        // The token this connection was announced with, kept until it is connected: see [acceptTokens].
        acceptTokens[endpointId] = linkTokens[endpointId] ?: ByteArray(0)
        if (s.role == RoomRole.HOST) {
            accepting += endpointId
            watch(endpointId) { endpointId in accepting }
        }
        transport.acceptConnection(endpointId)
    }

    fun connected(
        endpointId: String,
        remoteName: String,
    ) {
        val role = host.state().role
        when (role) {
            RoomRole.HOST ->
                if (accepting.remove(endpointId)) {
                    host.addGuest(endpointId)
                } else {
                    return
                }
            RoomRole.GUEST -> if (endpointId != host.hostEndpoint()) return
            null -> return
        }
        val link =
            Link(
                Pake.Session(Pake.generator(host.code())),
                Pake.context(host.localAdvert(), remoteName, acceptTokens.remove(endpointId) ?: linkTokens[endpointId]),
            )
        links[endpointId] = link
        if (role == RoomRole.HOST) {
            watch(endpointId) { links[endpointId] === link && !link.verified }
        } else {
            // The knock's timer covered reaching the room; the gesture check gets its own full window.
            val k = ++knock
            watch(endpointId) {
                knock == k && host.hostEndpoint() == endpointId && host.state().phase == RoomPhase.SEARCHING
            }
        }
        transport.sendBytes(endpointId, RoomProtocol.frame(RoomProtocol.T_SHARE, link.session.share))
        earlyShares.remove(endpointId)?.let { onShare(endpointId, link, it) }
    }

    /** An early share that arrived before the connection did. */
    fun earlyShare(
        endpointId: String,
        share: ByteArray,
    ) {
        earlyShares[endpointId] = share
    }

    /** True while the connection has a gesture check in flight, so an early share has somewhere to land. */
    fun awaiting(endpointId: String): Boolean = links.containsKey(endpointId)

    fun verified(endpointId: String): Boolean = links[endpointId]?.verified == true

    fun onShare(
        endpointId: String,
        share: ByteArray,
    ) {
        val link = links[endpointId] ?: return
        onShare(endpointId, link, share)
    }

    private fun onShare(
        endpointId: String,
        link: Link,
        share: ByteArray,
    ) {
        if (link.keys != null) return
        val keys = link.session.finish(share, link.context) ?: return gestureFailed(endpointId, wrongGesture = true)
        link.keys = keys
        transport.sendBytes(endpointId, RoomProtocol.frame(RoomProtocol.T_CONFIRM, keys.myTag))
    }

    fun onConfirm(
        endpointId: String,
        tag: ByteArray,
    ) {
        val link = links[endpointId] ?: return
        val keys = link.keys ?: return
        if (link.verified) return
        if (!keys.verify(tag)) return gestureFailed(endpointId, wrongGesture = true)
        link.verified = true
        if (host.state().role == RoomRole.HOST) {
            host.guestVerified()
        } else {
            searchJob?.cancel()
            host.hostVerified(endpointId)
        }
    }

    // Host: any link let in that never proved the gesture spent a guess, however it ended, or a silent
    // peer could re-knock and hold guest slots without ever tripping [spendGuess].
    fun unproven(endpointId: String): Boolean = endpointId in accepting || links[endpointId]?.verified == false

    /** Drops what we kept for one link; true when it swapped keys but never verified, a wrong gesture. */
    fun forget(endpointId: String): Boolean {
        // The link token is deliberately kept. A teardown can arrive after the peer has already dialled
        // again, and deleting the token then left the fresh handshake without one: the two ends derived
        // different keys and a slow link was reported as a different gesture (2 of 3 full-suite runs).
        // The next connection overwrites its own token, and a relay's mismatched one still fails the check.
        earlyShares.remove(endpointId)
        accepting.remove(endpointId)
        val link = links.remove(endpointId)
        return link?.keys != null && !link.verified
    }

    /** The peer does not hold this room's gesture, or is guessing it: hang up, and a guest tries elsewhere. */
    fun gestureFailed(
        endpointId: String,
        wrongGesture: Boolean = false,
    ) {
        Timber.w("Gesture check with %s failed", endpointId)
        val unproven = unproven(endpointId)
        // A link that got the peer's share but never its tag is a slow link, not a wrong gesture: the
        // guest used to read that timeout as "different gesture" and gave up on the right room.
        val mismatch = forget(endpointId) && wrongGesture
        runCatching { transport.disconnect(endpointId) }
        if (host.state().role == RoomRole.HOST) {
            host.removeGuest(endpointId)
            if (unproven) host.spendGuess()
            host.guestVerified()
        } else if (endpointId == host.hostEndpoint()) {
            knockFailed(endpointId, mismatch)
        }
    }

    // Several guests can drop on their own threads at once, so the count needs a lock or two
    // failures collapse into one and the budget never runs out.

    /** Host: start from the failures the phone already spent in this window; true when they are all spent. */
    @Synchronized
    fun seedGuesses(spent: Int): Boolean {
        guesses = maxOf(guesses, spent)
        return guesses >= RoomHub.MAX_GUESSES
    }

    /** Host: counts one failed gesture check; true when that was the one that spends the room's budget. */
    @Synchronized
    fun spentGuess(): Boolean {
        if (++guesses < RoomHub.MAX_GUESSES || host.state().guessing) return false
        Timber.w("Room stopped advertising after %d failed gesture checks", guesses)
        return true
    }

    /** Guest: this room did not let us in; try the next, or give up after [RoomHub.MAX_JOIN_ATTEMPTS]. */
    fun knockFailed(
        endpointId: String,
        mismatch: Boolean,
    ) {
        if (mismatch) mismatched = true
        host.setHostEndpoint(null)
        // Only a failed gesture check is final; a slow or dropped link to the right room gets another go.
        if (mismatch || !missed.add(endpointId)) tried += endpointId
        if (tried.size >= RoomHub.MAX_JOIN_ATTEMPTS) noRoom() else knockNext()
    }

    private fun noRoom() {
        host.update { it.copy(phase = RoomPhase.NO_ROOM, gestureMismatch = mismatched) }
        host.noRoom()
    }

    /** A new room: forget every half-finished link, but keep what this phone offers. */
    fun reset() {
        links.clear()
        linkTokens.clear()
        acceptTokens.clear()
        earlyShares.clear()
        accepting.clear()
        tried.clear()
        missed.clear()
        seen.clear()
        searchJob?.cancel()
        searchJob = null
        guesses = 0
        mismatched = false
    }

    /** Stops a search without ending the room, for a prewarm that only warmed the radio. */
    fun stopSearch() {
        searchJob?.cancel()
        searchJob = null
        seen.clear()
    }
}
