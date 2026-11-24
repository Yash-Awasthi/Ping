// SPDX-License-Identifier: MIT
package com.ping.app.service

import com.ping.app.auth.HoldConfirm
import com.ping.app.model.ExchangeSession
import kotlinx.coroutines.launch

/**
 * The accessible route: the same PAKE as a hand pose, keyed by the public [HoldConfirm.CODE], and
 * no key share leaves this phone until this person held and the peer said its person held.
 *
 * The gate is its own state, never the pose's: a hold pairing neither reads nor spends the gesture
 * attempt, so it can never stand in for a proven pose.
 */
internal class HoldRoute {

    private val mine = HoldConfirm.Session()

    /** The peer's frame arrived, so its person held on that phone. */
    var peerHeld = false
        private set

    /** Our hold frame is out, so the peer can open its gate. */
    var announced = false

    /** The gate opened on this link: our share is out and the PAKE may run. */
    var opened = false

    /** Hold frames that beat onConnected, applied once the link is ours. */
    val earlyHolds = HashSet<String>()

    /** This person held; the screen only calls this after a completed long press. */
    fun thisPhone(nowMs: Long) {
        mine.confirm(HoldConfirm.Side.THIS_PHONE, nowMs)
    }

    /** The peer's hold frame. Only a frame can say this, which is why the route is weaker. */
    fun notePeerHeld() {
        peerHeld = true
    }

    /** Our own hold is recent enough to count right now. */
    fun thisPhoneHeld(nowMs: Long): Boolean = mine.isConfirmed(HoldConfirm.Side.THIS_PHONE, nowMs)

    /** Both holds are true right now, so the PAKE may carry our share. */
    fun mayShare(nowMs: Long): Boolean = peerHeld && thisPhoneHeld(nowMs)

    fun reset() {
        mine.reset()
        peerHeld = false
        announced = false
        opened = false
        earlyHolds.clear()
    }
}

/** The accessible route: the same PAKE on a public code, gated by a hold on each phone. */
internal fun ExchangeEngine.beginHold() {
    route = ExchangeSession.Route.HOLD
    hold = HoldRoute()
    begin(HoldConfirm.CODE)
}

/** This person held: record it, tell the peer, and release our share once both sides held. */
internal fun ExchangeEngine.holdThisPhone(nowMs: Long) {
    scope.launch {
        val gate = hold ?: return@launch
        gate.thisPhone(nowMs)
        update { it.copy(holdThisPhone = true) }
        if (gate.mayShare(nowMs)) openHoldGate() else announceHold()
    }
}

/**
 * The peer's hold frame: its person confirmed on that phone. Runs on the control thread it is
 * delivered on, so the gate opens before the share that follows the frame is handled.
 */
internal fun ExchangeEngine.onHoldFrame() {
    val gate = hold ?: return
    gate.notePeerHeld()
    update { it.copy(holdOtherPhone = true) }
    if (gate.mayShare(System.currentTimeMillis())) openHoldGate()
}

/** A new link on the hold route: apply an earlier hold frame, never a share before the gate. */
internal fun ExchangeEngine.startHold() {
    if (hold?.mayShare(System.currentTimeMillis()) == true) openHoldGate() else announceHold()
}

/** Tells the peer we held, once, so a peer that held first can open its gate. */
private fun ExchangeEngine.announceHold() {
    val gate = hold ?: return
    if (gate.announced || !gate.thisPhoneHeld(System.currentTimeMillis())) return
    val peer = connectedEndpoint ?: return
    gate.announced = true
    transport.sendBytes(peer, frame(ExchangeEngine.TYPE_HOLD, ByteArray(0)))
}

/** Both holds are in: our key share leaves now and the ordinary PAKE takes over. */
private fun ExchangeEngine.openHoldGate() {
    val gate = hold ?: return
    if (gate.opened) return
    val peer = connectedEndpoint ?: return
    val a = attempt ?: return
    gate.opened = true
    announceHold()
    transport.sendBytes(peer, frame(ExchangeEngine.TYPE_SHARE, a.pake.share))
    earlyShares.remove(peer)?.let { onShare(peer, it) }
}

/** The hold route has no other way in: a share that arrives before both holds is dropped. */
internal fun ExchangeEngine.shareAllowed(): Boolean = route != ExchangeSession.Route.HOLD || hold?.opened == true
