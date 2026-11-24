// SPDX-License-Identifier: MIT
package com.ping.app.service

import com.ping.app.R
import com.ping.app.model.Contact
import com.ping.app.model.ExchangeSession
import com.ping.app.model.ExchangeSession.Reason
import com.ping.app.model.ExchangeSession.State
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Runs whole swaps in-process: engines talk through [FakeAir] instead of Nearby Connections. */
class ExchangeEngineTest {

    private val air = FakeAir()
    private val executors = mutableListOf<ExecutorService>()
    private val code = "F3A0"

    private class Peer(
        val engine: ExchangeEngine,
        val scope: CoroutineScope,
    ) {
        val saved: MutableList<Contact> = Collections.synchronizedList(mutableListOf())
        val stopped = AtomicBoolean()
        val state get() = engine.session.value?.state
    }

    @AfterEach fun tearDown() {
        executors.forEach { it.shutdownNow() }
    }

    private fun peer(
        id: String,
        card: String = """{"name":"User $id"}""",
        saveDelayMs: Long = 0,
        windowMs: Long = 30_000,
        budget: AttemptBudget = AttemptBudget.None,
    ): Peer {
        val exec = Executors.newSingleThreadExecutor().also { executors += it }
        val scope = CoroutineScope(SupervisorJob() + exec.asCoroutineDispatcher())
        lateinit var p: Peer
        val engine =
            ExchangeEngine(
                transport = air.endpoint(id),
                scope = scope,
                cardProvider = { card.toByteArray() },
                saveContact = {
                    delay(saveDelayMs)
                    p.saved += it
                    it
                },
                onStop = { p.stopped.set(true) },
                windowMs = windowMs,
                budget = budget,
            )
        p = Peer(engine, scope)
        return p
    }

    private fun Peer.go(gesture: String = code) =
        apply {
            engine.scan()
            engine.begin(gesture)
        }

    private fun Peer.hold() =
        apply {
            engine.scan()
            engine.beginHold()
        }

    private fun await(
        what: String,
        ms: Long = 10_000,
        cond: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            if (System.currentTimeMillis() > end) throw AssertionError("timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    @Test
    fun `the same gesture completes on both phones`() {
        val a = peer("a").go()
        val b = peer("b").go()
        await("both completed") { a.state == State.COMPLETED && b.state == State.COMPLETED }
        assertEquals(listOf("User b"), a.saved.map { it.displayName })
        assertEquals(listOf("User a"), b.saved.map { it.displayName })
        await("both stopped") { a.stopped.get() && b.stopped.get() }
    }

    /** Gestures that advertise in the same bucket as [code] but are not it: each is one guess. */
    private fun guesses(n: Int): List<String> =
        (0 until 500)
            .map { "F${it}A1" }
            .filter { it != code && Pairing.token(it) == Pairing.token(code) }
            .take(n)

    /** [a] spends [n] failed attempts on strangers, returning once the counter says so. */
    private fun Peer.spend(
        n: Int,
        from: Int = 0,
    ) {
        guesses(from + n).drop(from).forEachIndexed { i, gesture ->
            val p = peer("w${from + i}").go(gesture)
            await("attempt ${from + i + 1} failed") { engine.failures == from + i + 1 }
            p.engine.close()
            p.scope.cancel()
        }
    }

    @Test
    fun `wrong gestures up to the attempt limit end as a gesture mismatch`() {
        val a = peer("a").go()
        a.spend(ExchangeEngine.MAX_ATTEMPTS)
        await("no match") { a.state == State.NO_MATCH }
        assertEquals(
            Reason.GESTURE_MISMATCH,
            a.engine.session.value
                ?.reason,
        )
        assertTrue(a.saved.isEmpty())
        await("a stopped") { a.stopped.get() }
    }

    @Test
    fun `the limit is per engine, so a fresh search still swaps on the next gesture`() {
        val a = peer("a").go()
        a.spend(ExchangeEngine.MAX_ATTEMPTS)
        await("a gave up") { a.state == State.NO_MATCH }

        // Nothing global was spent: a new engine (what a new gesture gets) starts from zero.
        val b = peer("b").go()
        assertEquals(0, b.engine.failures)
        val c = peer("c").go()
        await("the next gesture swaps") { b.state == State.COMPLETED && c.state == State.COMPLETED }
        assertEquals(0, b.engine.failures)
    }

    @Test
    fun `asking for the same gesture again keeps the attempts already spent`() {
        val a = peer("a", windowMs = 120_000).go()
        a.spend(2)
        // The screen re-asks for the gesture it is already searching for; that is not a new search.
        a.engine.begin(code)
        Thread.sleep(200)
        assertEquals(2, a.engine.failures)
        a.spend(1, from = 2)
        await("the third guess ends it") { a.state == State.NO_MATCH }
        assertEquals(2 + 1, a.engine.failures)
    }

    @Test
    fun `a restarted search starts clean, so the limit does not survive process death`() {
        // Documents today's truth: the counter lives in the engine, so a restarted swap (a new
        // process, or the service dropping the engine) begins with a full count again.
        val first = peer("a").go()
        first.spend(ExchangeEngine.MAX_ATTEMPTS)
        await("first search gave up") { first.state == State.NO_MATCH }

        val again = peer("a").go()
        assertEquals(0, again.engine.failures)
        val partner = peer("b").go()
        await("the restarted search swaps") { again.state == State.COMPLETED && partner.state == State.COMPLETED }
    }

    @Test
    fun `a budget spent before the process died is not handed out again`() {
        // The in-memory counter alone is not a budget: force-stop and restart used to mean three
        // fresh guesses. With a store, the new engine starts spent and refuses without searching.
        val store = countedBudget()
        val first = peer("a", budget = store).go()
        first.spend(ExchangeEngine.MAX_ATTEMPTS)
        await("first search gave up") { first.state == State.NO_MATCH }
        assertEquals(ExchangeEngine.MAX_ATTEMPTS, store.failures(now()))

        // Process death: a brand new engine, the same store.
        val again = peer("a", budget = store)
        again.engine.scan()
        again.engine.begin(code)
        await("refused without searching") { again.state == State.NO_MATCH }
        assertEquals(ExchangeEngine.MAX_ATTEMPTS, again.engine.failures)
        assertTrue(again.stopped.get(), "it must not keep the radio open")
    }

    @Test
    fun `a completed swap gives the budget back`() {
        val store = countedBudget()
        val a = peer("a", budget = store).go()
        a.spend(1)
        val b = peer("b", budget = store).go()
        await("the swap completes") { a.state == State.COMPLETED && b.state == State.COMPLETED }
        assertEquals(0, store.failures(now()), "a real match resets the phone-wide budget")
    }

    /** An [AttemptBudget] double with a settable clock, standing in for the prefs-backed one. */
    private fun countedBudget(): AttemptBudget =
        object : AttemptBudget {
            var count = 0

            override fun failures(nowMs: Long) = count

            override fun record(nowMs: Long) {
                count++
            }

            override fun clear() {
                count = 0
            }
        }

    private fun now() = System.currentTimeMillis()

    @Test
    fun `a share that beats our onConnected is still used`() {
        val a = peer("a")
        air.lateConnect("a", 300)
        a.go()
        val b = peer("b").go()
        await("both completed") { a.state == State.COMPLETED && b.state == State.COMPLETED }
    }

    @Test
    fun `a verified peer that leaves without its card is an error`() {
        val a = peer("a").go()
        val b = peer("b")
        air.drop("b", ExchangeEngine.TYPE_CARD)
        b.go()
        await("a errored") { a.state == State.ERROR }
        assertTrue(a.saved.isEmpty())
        assertEquals(State.COMPLETED, b.state)
    }

    @Test
    fun `an empty card is rejected while ours still reaches the peer`() {
        val a = peer("a").go()
        val b = peer("b", card = "{}").go()
        await("a errored, b completed") { a.state == State.ERROR && b.state == State.COMPLETED }
        assertEquals(
            R.string.exchange_peer_empty_card,
            a.engine.session.value
                ?.errorRes,
        )
        assertTrue(a.saved.isEmpty())
        await("both stopped") { a.stopped.get() && b.stopped.get() }
    }

    @Test
    fun `a saver slower than the linger still completes`() {
        val a = peer("a", saveDelayMs = ExchangeEngine.LINGER_MS + 1_000).go()
        val b = peer("b").go()
        await("b completed") { b.state == State.COMPLETED }
        await("b stopped") { b.stopped.get() }
        assertTrue(a.state != State.ERROR)
        await("a completed") { a.state == State.COMPLETED }
        assertEquals(listOf("User b"), a.saved.map { it.displayName })
    }

    @Test
    fun `both sides wait for each other's done before closing`() {
        val a = peer("a", saveDelayMs = 300).go()
        val b = peer("b").go()
        await("both stopped") { a.stopped.get() && b.stopped.get() }
        assertEquals(State.COMPLETED, a.state)
        assertTrue(ExchangeEngine.TYPE_DONE in air.types("a", "b"))
        assertTrue(ExchangeEngine.TYPE_DONE in air.types("b", "a"))
    }

    @Test
    fun `a card that arrives without its tag is never saved`() {
        val a = peer("a").go()
        val b = peer("b")
        air.drop("b", ExchangeEngine.TYPE_CONFIRM)
        b.go()
        await("b sent its card") { ExchangeEngine.TYPE_CARD in air.types("b", "a") }
        Thread.sleep(ExchangeEngine.LINGER_MS + 500)
        assertTrue(a.saved.isEmpty())
        assertTrue(a.state != State.COMPLETED)
    }

    @Test
    fun `a phone on another protocol version is refused and no card is exchanged`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        // Same gesture bucket, different protocol version: it must never be dialled.
        air.endpoint("old").startAdvertising("1:${Pairing.token(code)}|nonce", ExchangeEngine.SERVICE_ID)
        await("outdated phone named") {
            a.engine.session.value
                ?.peerProtocol == 1
        }
        Thread.sleep(1_000)
        assertTrue(air.types("a", "old").isEmpty(), "frames went to a phone this build cannot talk to")
        assertTrue(a.saved.isEmpty(), "a card crossed the version gap")
        assertEquals(
            0,
            a.engine.session.value
                ?.othersNearby ?: -1,
            "an outdated phone is not a different gesture",
        )
    }

    @Test
    fun `a link stuck connecting times out`() {
        val a = peer("a", windowMs = 1_000).go()
        val b = peer("b")
        air.drop("b", ExchangeEngine.TYPE_SHARE)
        b.go()
        await("a connecting") { a.state == State.CONNECTING }
        await("a timed out") { a.state == State.NO_MATCH }
        assertEquals(
            Reason.TIMEOUT,
            a.engine.session.value
                ?.reason,
        )
        await("a stopped") { a.stopped.get() }
    }

    @Test
    fun `beginning again republishes a cleared session`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        a.engine.session.value = null
        a.engine.begin(code)
        await("republished") { a.engine.session.value != null }
        assertNotNull(a.state)
    }

    @Test
    fun `a failed connection request is retried`() {
        val a = peer("a")
        val b = peer("b")
        air.failRequests("a", 1)
        air.failRequests("b", 1)
        a.go()
        b.go()
        await("both completed") { a.state == State.COMPLETED && b.state == State.COMPLETED }
    }

    @Test
    fun `the smaller advertisement dials at once and the pair never double-connects`() {
        val a = peer("a").go()
        val b = peer("b").go()
        await("both completed") { a.state == State.COMPLETED && b.state == State.COMPLETED }
        // Whichever name sorted first dialled; the other never added a second link.
        assertEquals(1, air.dials("a", "b").size + air.dials("b", "a").size, "one link per pair")
    }

    @Test
    fun `a peer announced twice is only dialled once`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        // Sorts above ours, so we are the dialler; the radio then announces it a second time.
        val name = air.node("a").advertised!! + "00"
        air.endpoint("big").startAdvertising(name, ExchangeEngine.SERVICE_ID)
        await("we dialled") { air.dials("a", "big").isNotEmpty() }
        air.endpoint("big").startAdvertising(name, ExchangeEngine.SERVICE_ID)
        Thread.sleep(500)
        assertEquals(1, air.dials("a", "big").size, "one request per peer, however often it is seen")
    }

    @Test
    fun `the larger advertisement still dials after the grace when the peer stays silent`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        val mine = air.node("a").advertised!!
        // A phone in our bucket whose name sorts below ours: it may only answer, never dial.
        air.endpoint("quiet").startAdvertising(mine.dropLast(1), ExchangeEngine.SERVICE_ID)
        val start = System.currentTimeMillis()
        await("we dialled the silent peer", ms = 10_000) { air.dials("a", "quiet").isNotEmpty() }
        val waited = air.dials("a", "quiet").first() - start
        assertTrue(waited >= 1_200, "dialled after ${waited}ms, inside the 1.5s grace")
    }

    @Test
    fun `a match we sort above dials immediately, not after the grace`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        val mine = air.node("a").advertised!!
        // Sorts above ours, so the tie-break makes us the dialler.
        air.endpoint("big").startAdvertising(mine + "00", ExchangeEngine.SERVICE_ID)
        val start = System.currentTimeMillis()
        await("we dialled at once", ms = 5_000) { air.dials("a", "big").isNotEmpty() }
        val waited = air.dials("a", "big").first() - start
        assertTrue(waited < 1_200, "dialled after ${waited}ms, so it waited for the grace")
    }

    @Test
    fun `a timeout leaves a transport another feature took over alone`() {
        val a = peer("a", windowMs = 500).go()
        await("searching") { a.state == State.SEARCHING }
        val node = air.node("a")
        a.scope.launch {
            node.onPayloadReceived = { _, _ -> }
            node.startAdvertising("room", "room")
        }
        await("a timed out") { a.stopped.get() }
        assertEquals("room", node.advertised)
    }

    @Test
    fun `an abandoned engine stops its radios but not the service`() {
        val a = peer("a").go()
        await("searching") { a.state == State.SEARCHING }
        a.engine.abandon()
        await("advertising stopped") { air.node("a").advertised == null }
        Thread.sleep(200)
        assertFalse(a.stopped.get())
    }

    @Test
    fun `the weaker route cannot skip the confirmation`() {
        val a = peer("a").hold()
        val b = peer("b").hold()
        await("linked") { a.state == State.CONNECTING && b.state == State.CONNECTING }
        val route =
            a.engine.session.value
                ?.route
        assertEquals(ExchangeSession.Route.HOLD, route)

        // One person held; the other has not. Neither phone may release a key share yet.
        a.engine.holdThisPhone(System.currentTimeMillis())
        await("a recorded its hold") {
            a.engine.session.value
                ?.holdThisPhone == true
        }
        Thread.sleep(1_000)
        assertTrue(ExchangeEngine.TYPE_SHARE !in air.types("a", "b"), "a share left before the other phone held")
        assertTrue(ExchangeEngine.TYPE_SHARE !in air.types("b", "a"), "a share left before the other phone held")
        assertTrue(a.saved.isEmpty() && b.saved.isEmpty())

        // The second person holds: only now does either side release a share.
        b.engine.holdThisPhone(System.currentTimeMillis())
        await("both completed") { a.state == State.COMPLETED && b.state == State.COMPLETED }
        assertEquals(listOf("User b"), a.saved.map { it.displayName })
        assertEquals(listOf("User a"), b.saved.map { it.displayName })
    }
}
