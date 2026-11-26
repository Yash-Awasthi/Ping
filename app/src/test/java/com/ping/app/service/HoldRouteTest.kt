// SPDX-License-Identifier: MIT
package com.ping.app.service

import com.ping.app.auth.HoldConfirm
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The gate in front of the public-code PAKE; ExchangeEngineTest proves the same rule on the wire. */
class HoldRouteTest {

    @Test
    fun `a hold on one phone alone opens nothing`() {
        val gate = HoldRoute()
        gate.thisPhone(1_000)
        assertFalse(gate.mayShare(1_000), "our own hold is not the pair")
    }

    @Test
    fun `the peer holding alone opens nothing`() {
        val gate = HoldRoute()
        gate.notePeerHeld()
        assertFalse(gate.mayShare(1_000), "a peer frame is not our confirmation")
    }

    @Test
    fun `both holds open the gate`() {
        val gate = HoldRoute()
        gate.thisPhone(1_000)
        gate.notePeerHeld()
        assertTrue(gate.mayShare(1_000))
    }

    @Test
    fun `a hold older than the ttl closes the gate again`() {
        val gate = HoldRoute()
        gate.thisPhone(0)
        gate.notePeerHeld()
        assertTrue(gate.mayShare(HoldConfirm.HOLD_TTL_MS))
        assertFalse(gate.mayShare(HoldConfirm.HOLD_TTL_MS + 1))
    }

    @Test
    fun `a new link needs a fresh hold`() {
        val gate = HoldRoute()
        gate.thisPhone(0)
        gate.notePeerHeld()
        gate.reset()
        assertFalse(gate.mayShare(0))
    }
}
