package com.ping.app.room

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.ping.app.data.ProfileRepository
import com.ping.app.room.RoomProtocol.FileMeta
import com.ping.app.room.RoomProtocol.HOST_KEY
import com.ping.app.room.RoomProtocol.Note
import com.ping.app.service.AttemptBudget
import com.ping.app.service.NearbyTransport
import com.ping.app.service.Pairing
import com.ping.app.utils.Pake
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The file room: one host phone at the centre of a star, guests as spokes.
 *
 * Everyone shares only file names and sizes; bytes move on request. Guests join by holding
 * the host's gesture, proved by the same [Pake] exchange as a swap, and the host must then let
 * each guest in, so a stranger who guesses the gesture still sees nothing. A guest's file goes
 * to the host first and is relayed onward, because guests only ever connect to the host.
 */
@Singleton
class RoomHub
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val transport: NearbyTransport,
        private val profileRepo: ProfileRepository,
        private val budget: AttemptBudget = AttemptBudget.None,
    ) {
        // Control state is mutated on this one thread; the maps are concurrent so stream readers can peek.
        private val controlThread =
            Executors.newSingleThreadExecutor {
                Thread(
                    it,
                    "room-hub",
                ).apply { isDaemon = true }
            }
        private val scope = CoroutineScope(SupervisorJob() + controlThread.asCoroutineDispatcher())
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _state = MutableStateFlow(RoomState())
        val state: StateFlow<RoomState> = _state

        // Every half-finished link, knock and search timer lives in RoomLinks.
        private val links =
            RoomLinks(
                transport = transport,
                scope = scope,
                session = { session },
                host =
                    object : RoomLinks.Host {
                        override fun state() = _state.value

                        override fun update(f: (RoomState) -> RoomState) = _state.update(f)

                        override fun code() = code

                        override fun localAdvert() = localAdvert

                        override fun myName() = myName

                        override fun verifyMs() = this@RoomHub.verifyMs

                        override fun hostEndpoint() = this@RoomHub.hostEndpoint

                        override fun setHostEndpoint(endpointId: String?) {
                            this@RoomHub.hostEndpoint = endpointId
                        }

                        override fun guestCount() = roster.size()

                        override fun addGuest(endpointId: String) = roster.add(endpointId)

                        override fun removeGuest(endpointId: String) {
                            roster.remove(endpointId)
                        }

                        override fun guestVerified() = roster.refreshPending()

                        override fun hostVerified(endpointId: String) {
                            transport.stopDiscovery()
                            _state.update { it.copy(phase = RoomPhase.WAITING_APPROVAL) }
                            transport.sendBytes(endpointId, RoomProtocol.frameText(RoomProtocol.T_HELLO, myName))
                        }

                        override fun spendGuess() = guessSpent()

                        override fun noRoom() = stopRadio()

                        override fun onSearchTimeout(block: () -> Unit) = Unit
                    },
            )

        /** Bumped on every reset so work from an earlier room drops its results. */
        @Volatile private var epoch = 0
        private var session = SupervisorJob()

        @Volatile private var code = ""

        @Volatile private var myName = ""

        @Volatile private var hostEndpoint: String? = null
        private var localAdvert = ""

        internal var idleMs: Long
            get() = transfers.idleMs
            set(value) {
                transfers.idleMs = value
            }

        internal var relayCap: Long
            get() = transfers.relayCap
            set(value) {
                transfers.relayCap = value
            }

        internal var verifyMs = VERIFY_MS
        internal var searchMs = SEARCH_MS

        /** Runs everything already queued on the control thread, so tests can assert on what did not happen. */
        internal fun flush() = runBlocking { scope.launch {}.join() }

        /** [flush], after every stream being read has finished. */
        internal fun drain() =
            runBlocking {
                io.coroutineContext.job.children
                    .toList()
                    .forEach { it.join() }
                scope.launch {}.join()
            }

        fun host(gestureCode: String) = begin(RoomRole.HOST, gestureCode)

        fun join(gestureCode: String) = begin(RoomRole.GUEST, gestureCode)

        /** A guest starts listening for rooms before the gesture locks, so joining is near-instant. */
        fun prewarm() {
            scope.launch {
                if (_state.value.role != null) return@launch
                links.stopSearch()
                transport.onEndpointFound = onFound
                transport.onEndpointLost = onLost
                transport.startDiscovery(SERVICE_ID, star = true)
            }
        }

        fun cancelPrewarm() {
            scope.launch { if (_state.value.role == null) dropPrewarm() }
        }

        private fun dropPrewarm() {
            links.stopSearch()
            if (transport.onEndpointFound !== onFound) return
            unwireCallbacks()
            runCatching { transport.stopDiscovery() }
        }

        private fun begin(
            role: RoomRole,
            gestureCode: String,
        ) {
            scope.launch {
                resetLocal()
                code = gestureCode
                myName =
                    profileRepo
                        .getOrCreate()
                        .displayName
                        .trim()
                        .take(MAX_NAME)
                        .ifBlank { if (role == RoomRole.HOST) "Host" else "Guest" }
                localAdvert = Pairing.advertisement(gestureCode, UUID.randomUUID().toString().take(8))
                wireCallbacks()
                launch(session) {
                    while (true) {
                        delay(IDLE_TICK_MS)
                        transfers.checkIdle()
                    }
                }
                if (role == RoomRole.HOST) {
                    // A restart must not refund the guesses this window already spent.
                    val spent = links.seedGuesses(budget.failures(System.currentTimeMillis()))
                    _state.value = RoomState(role = role, phase = RoomPhase.OPEN, myKey = HOST_KEY, guessing = spent)
                    if (!spent) transport.startAdvertising(localAdvert, SERVICE_ID, star = true)
                } else {
                    _state.value = RoomState(role = role, phase = RoomPhase.SEARCHING)
                    transport.startDiscovery(SERVICE_ID, star = true)
                    links.knockNext()
                    links.startSearch(searchMs)
                }
            }
        }

        /**
         * Leaves or closes the room and forgets everything except files already downloaded. Outside a
         * room it only stops a prewarm, so the screen and the service may both call it.
         */
        fun leave() {
            scope.launch {
                if (_state.value.role == null) return@launch dropPrewarm()
                stopRadio()
                resetLocal()
                io.coroutineContext.cancelChildren()
                _state.value = RoomState()
            }
        }

        private fun stopRadio() {
            runCatching {
                transport.stopAdvertising()
                transport.stopDiscovery()
                transport.stopAllEndpoints()
            }
        }

        private fun resetLocal() {
            epoch++
            session.cancel()
            session = SupervisorJob()
            unwireCallbacks()
            roster.reset()
            sharing.reset()
            transfers.reset()
            links.reset()
            hostEndpoint = null
        }

        /** The files this phone offers; the listing itself lives in RoomSharing. */
        fun addFiles(uris: List<Uri>) = sharing.addFiles(uris)

        fun addFolder(tree: Uri) = sharing.addFolder(tree)

        internal fun addShared(
            meta: FileMeta,
            opener: () -> InputStream?,
        ) = sharing.addShared(meta, opener)

        fun removeShared(localId: String) = sharing.removeShared(localId)

        private fun sharedChanged() {
            when (_state.value.role) {
                RoomRole.HOST -> roster.broadcast(_state.value.shared)
                RoomRole.GUEST -> hostEndpoint?.let { roster.sendUp(it, _state.value.shared) }
                null -> Unit
            }
        }

        // Host decisions live in RoomRoster; a guest catching up on the notes is a room concern.

        fun decide(
            endpointId: String,
            allow: Boolean,
        ) = roster.decide(endpointId, allow)

        /** Host: let every waiting guest in at once. */
        fun approveAll() = roster.approveAll()

        /** Guest or host: queue every room file not already here or on its way. */
        fun downloadAll() {
            scope.launch {
                val s = _state.value
                s.manifest.files
                    .filter {
                        it.ownerKey != s.myKey &&
                            s.transfers[it.id]?.status !in RoomTransfers.ACTIVE + Transfer.Status.DONE
                    }.forEach { download(it.id) }
            }
        }

        /** Posts [text] to the room; the notes themselves live in RoomNotes. */
        fun postNote(text: String) = notes.post(text)

        private val notes: RoomNotes =
            RoomNotes(
                transport = transport,
                scope = scope,
                host =
                    object : RoomNotes.Host {
                        override fun state() = _state.value

                        override fun update(f: (RoomState) -> RoomState) = _state.update(f)

                        override fun myName() = myName

                        override fun hostEndpoint() = this@RoomHub.hostEndpoint

                        override fun audience() = roster.audience()
                    },
            )

        private val sharing =
            RoomSharing(
                resolver = { context.contentResolver },
                scope = scope,
                host =
                    object : RoomSharing.Host {
                        override fun state() = _state.value

                        override fun setShared(shared: List<FileMeta>) = _state.update { it.copy(shared = shared) }

                        override fun listingChanged() = sharedChanged()
                    },
            )

        private val roster: RoomRoster =
            RoomRoster(
                transport = transport,
                scope = scope,
                host =
                    object : RoomRoster.Host {
                        override fun state() = _state.value

                        override fun update(f: (RoomState) -> RoomState) = _state.update(f)

                        override fun myName() = myName

                        override fun verified(endpointId: String) = links.verified(endpointId)

                        override fun hangUp(endpointId: String) {
                            runCatching { transport.disconnect(endpointId) }
                        }

                        override fun admitted(endpointId: String) {
                            notes.sendTo(endpointId, _state.value.notes)
                        }
                    },
            )

        private val transfers =
            RoomTransfers(
                transport = transport,
                scope = scope,
                io = io,
                cacheRoot = context.cacheDir,
                downloadRoot = { context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir },
                host = TransferHost(),
            )

        /** The room as the transfer state machine sees it. */
        private inner class TransferHost : RoomTransfers.Host {
            override fun state() = _state.value

            override fun epoch() = epoch

            override fun setTransfer(
                gid: String,
                t: Transfer,
            ) = _state.update { it.copy(transfers = it.transfers + (gid to t)) }

            override fun isGuest(endpointId: String) = roster.member(endpointId) != null

            override fun sharedOpener(localId: String) = sharing.opener(localId)

            override fun hostEndpoint() = this@RoomHub.hostEndpoint
        }

        /** Ask for [globalId]; the file arrives as a stream and lands in [RoomState.transfers]. */
        fun download(globalId: String) = transfers.download(globalId)
        // Incoming. The transport is shared with the swap, so these are fixed objects reset can recognise.

        private val onFound: (String, String) -> Unit = { endpointId, remoteName ->
            scope.launch { links.onFound(endpointId, remoteName) }
        }
        private val onLost: (String) -> Unit = { links.onLost(it) }
        private val onToken: (String, ByteArray) -> Unit = { endpointId, token -> links.token(endpointId, token) }
        private val onInitiated: (String, String) -> Unit = { endpointId, remoteName ->
            scope.launch { links.initiated(endpointId, remoteName) }
        }
        private val onLinked: (String, String, Boolean) -> Unit = { endpointId, remoteName, _ ->
            scope.launch { links.connected(endpointId, remoteName) }
        }
        private val onDropped: (String) -> Unit = { scope.launch { onGone(it) } }
        private val onBytes: (
            String,
            ByteArray,
        ) -> Unit = { endpointId, data -> scope.launch { onMessage(endpointId, data) } }
        private val onStreamIn: (
            String,
            InputStream,
        ) -> Unit = { endpointId, stream -> io.launch { transfers.onStream(endpointId, stream) } }

        private fun wireCallbacks() {
            transport.onEndpointLost = onLost
            transport.onEndpointFound = onFound
            transport.onAuthToken = onToken
            transport.onConnectionInitiated = onInitiated
            transport.onConnected = onLinked
            transport.onDisconnected = onDropped
            transport.onPayloadReceived = onBytes
            transport.onStreamReceived = onStreamIn
        }

        /** Clears only the callbacks still ours, so a swap that took the transport over keeps its own. */
        private fun unwireCallbacks() =
            runCatching {
                transport.apply {
                    if (onEndpointLost === onLost) onEndpointLost = null
                    if (onEndpointFound === onFound) onEndpointFound = null
                    if (onAuthToken === onToken) onAuthToken = null
                    if (onConnectionInitiated === onInitiated) onConnectionInitiated = null
                    if (onConnected === onLinked) onConnected = null
                    if (onDisconnected === onDropped) onDisconnected = null
                    if (onPayloadReceived === onBytes) onPayloadReceived = null
                    if (onStreamReceived === onStreamIn) onStreamReceived = null
                }
            }

        /** Host: too many failed gesture checks, so the room stops taking knocks. */
        private fun guessSpent() {
            // Survives process death, so a restart does not buy five more knocks.
            budget.record(System.currentTimeMillis())
            if (!links.spentGuess()) return
            Timber.w("Room stopped advertising: too many failed gesture checks")
            runCatching { transport.stopAdvertising() }
            _state.update { it.copy(guessing = true) }
        }

        private fun onGone(endpointId: String) {
            val s = _state.value
            val unproven = s.role == RoomRole.HOST && links.unproven(endpointId)
            val mismatch = links.forget(endpointId)
            if (s.role == RoomRole.HOST) {
                if (unproven) guessSpent()
                val g = roster.remove(endpointId) ?: return
                transfers.dropEndpoint(endpointId)
                roster.refreshPending()
                if (g.approved) roster.broadcast(_state.value.shared)
            } else if (endpointId == hostEndpoint && s.phase == RoomPhase.SEARCHING) {
                links.knockFailed(endpointId, mismatch)
            } else if (endpointId == hostEndpoint && s.phase != RoomPhase.DENIED) {
                _state.update { st -> st.copy(phase = RoomPhase.CLOSED, transfers = transfers.abandonAll()) }
            }
        }

        private fun onMessage(
            endpointId: String,
            data: ByteArray,
        ) {
            if (data.isEmpty()) return
            val body = data.copyOfRange(1, data.size)
            when (data[0]) {
                RoomProtocol.T_SHARE -> {
                    if (links.awaiting(endpointId) != null) {
                        links.onShare(endpointId, body)
                    } else if (body.size == Pake.SHARE_SIZE) {
                        links.earlyShare(endpointId, body)
                    }
                    return
                }
                RoomProtocol.T_CONFIRM -> {
                    links.onConfirm(endpointId, body)
                    return
                }
            }
            if (!links.verified(endpointId)) return
            val text = body.toString(Charsets.UTF_8)
            if (_state.value.role ==
                RoomRole.HOST
            ) {
                hostMessage(endpointId, data[0], text)
            } else {
                guestMessage(endpointId, data[0], text)
            }
        }

        private fun hostMessage(
            endpointId: String,
            type: Byte,
            text: String,
        ) {
            val g = roster.member(endpointId) ?: return
            when (type) {
                RoomProtocol.T_HELLO -> roster.named(endpointId, text)
                RoomProtocol.T_MANIFEST_UP ->
                    if (roster.collectMeta(endpointId, text)) roster.broadcast(_state.value.shared)
                RoomProtocol.T_REQUEST ->
                    if (g.approved) {
                        RoomProtocol.parseRequest(text)?.let { (gid, offset) ->
                            transfers.serve(endpointId, gid, offset)
                        }
                    }
                RoomProtocol.T_FAILED ->
                    if (g.approved &&
                        RoomProtocol.ownerOf(text) == endpointId
                    ) {
                        transfers.relayFailed(text)
                    }
                // The host names the author; a guest cannot post as someone else.
                RoomProtocol.T_NOTE ->
                    if (g.approved) {
                        RoomProtocol
                            .decodeNote(
                                text,
                            )?.let { notes.share(Note(g.name, it.text)) }
                    }
            }
        }

        private fun guestMessage(
            endpointId: String,
            type: Byte,
            text: String,
        ) {
            if (endpointId != hostEndpoint) return
            when (type) {
                RoomProtocol.T_APPROVED -> {
                    _state.update { it.copy(phase = RoomPhase.IN_ROOM, myKey = text) }
                    hostEndpoint?.let { roster.sendUp(it, _state.value.shared) }
                }
                RoomProtocol.T_DENIED -> _state.update { it.copy(phase = RoomPhase.DENIED) }
                RoomProtocol.T_MANIFEST_DOWN ->
                    if (_state.value.phase == RoomPhase.IN_ROOM) {
                        val m = roster.collectManifest(text) ?: return
                        _state.update { it.copy(manifest = m) }
                    }
                RoomProtocol.T_PUSH ->
                    if (_state.value.phase == RoomPhase.IN_ROOM) {
                        val s = _state.value
                        val (localId, offset) = RoomProtocol.parseRequest(text) ?: return
                        transfers.sendShared(endpointId, RoomProtocol.globalId(s.myKey, localId), offset)
                    }
                RoomProtocol.T_FAILED -> if (transfers.isWanted(text)) transfers.failTransfer(text)
                RoomProtocol.T_NOTE ->
                    if (_state.value.phase == RoomPhase.IN_ROOM) {
                        val note = RoomProtocol.decodeNote(text) ?: return
                        _state.update { it.copy(notes = (it.notes + note).takeLast(MAX_NOTES)) }
                    }
            }
        }

        /** Runs [block] on the control thread unless the room was reset since [e]. */
        private fun onControl(
            e: Int,
            block: () -> Unit,
        ) {
            scope.launch { if (e == epoch) block() }
        }

        internal companion object {
            const val SERVICE_ID = "com.ping.app.room.v2"

            /** Rooms a guest may fail the gesture check with per search; each is an online guess. */
            const val MAX_JOIN_ATTEMPTS = 3

            /** Failed gesture checks a host takes before it stops advertising. */
            const val MAX_GUESSES = 5

            /** A connection must prove the gesture within this long, so silent links free their slot. */
            const val VERIFY_MS = 10_000L
            const val MAX_NAME = 30
            const val MAX_NOTES = 50
            const val SEARCH_MS = 30_000L

            const val IDLE_TICK_MS = 1_000L

            const val DISCONNECT_GRACE_MS = 500L
        }
    }
