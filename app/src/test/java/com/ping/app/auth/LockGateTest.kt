package com.ping.app.auth

import com.ping.app.auth.LockGate.Decision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LockGateTest {

    private val peace = GestureFingerprint(fingerMask = 0b00110, angleBucket = 0, gaps = 1)

    @Test
    fun `a confident lock pairs`() {
        assertEquals(Decision.Locked(peace), LockGate().decide(peace, 0.9f))
    }

    @Test
    fun `a low lock asks for the gesture again`() {
        assertEquals(Decision.AskAgain(peace), LockGate().decide(peace, 0.5f))
    }

    @Test
    fun `a second low lock is refused`() {
        val gate = LockGate()
        gate.decide(peace, 0.5f)
        assertEquals(Decision.Refused(peace), gate.decide(peace, 0.5f))
    }

    @Test
    fun `after clear a low lock asks again`() {
        val gate = LockGate()
        gate.decide(peace, 0.5f)
        gate.clear()
        assertEquals(Decision.AskAgain(peace), gate.decide(peace, 0.5f))
    }

    @Test
    fun `a confident lock after an ask pairs and clears the latch`() {
        val gate = LockGate()
        gate.decide(peace, 0.5f)
        assertEquals(Decision.Locked(peace), gate.decide(peace, 0.9f))
        // The latch is gone, so the next shaky hold gets its own ask instead of a refusal.
        assertEquals(Decision.AskAgain(peace), gate.decide(peace, 0.5f))
    }

    @Test
    fun `exactly at the threshold pairs`() {
        assertEquals(Decision.Locked(peace), LockGate().decide(peace, LockGate.MIN_CONFIDENCE))
    }
}
