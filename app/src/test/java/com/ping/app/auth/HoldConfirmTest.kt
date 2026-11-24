// SPDX-License-Identifier: MIT
package com.ping.app.auth

import com.ping.app.auth.HoldConfirm.Side
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HoldConfirmTest {

    private fun confirmed(side: Side): HoldConfirm.Session =
        HoldConfirm.Session().apply {
            press(side, 0)
            assertTrue(release(side, HoldConfirm.MIN_HOLD_MS))
        }

    @Test
    fun `one side alone does not proceed`() {
        val session = confirmed(Side.THIS_PHONE)
        assertTrue(session.isConfirmed(Side.THIS_PHONE, HoldConfirm.MIN_HOLD_MS))
        assertFalse(session.mayProceed(HoldConfirm.MIN_HOLD_MS))
    }

    @Test
    fun `both sides proceed`() {
        val session = confirmed(Side.THIS_PHONE)
        session.press(Side.OTHER_PHONE, 0)
        assertTrue(session.release(Side.OTHER_PHONE, HoldConfirm.MIN_HOLD_MS))
        assertTrue(session.mayProceed(HoldConfirm.MIN_HOLD_MS))
    }

    @Test
    fun `a hold released too early does not confirm`() {
        val session = HoldConfirm.Session()
        session.press(Side.THIS_PHONE, 0)
        assertFalse(session.release(Side.THIS_PHONE, HoldConfirm.MIN_HOLD_MS - 1))
        assertFalse(session.isConfirmed(Side.THIS_PHONE, HoldConfirm.MIN_HOLD_MS - 1))
        assertFalse(session.mayProceed(HoldConfirm.MIN_HOLD_MS - 1))
    }

    @Test
    fun `a late confirmation expires`() {
        val session = HoldConfirm.Session()
        session.confirm(Side.THIS_PHONE, 0)
        session.confirm(Side.OTHER_PHONE, 0)
        assertTrue(session.mayProceed(HoldConfirm.HOLD_TTL_MS))
        assertFalse(session.isConfirmed(Side.THIS_PHONE, HoldConfirm.HOLD_TTL_MS + 1))
        assertFalse(session.mayProceed(HoldConfirm.HOLD_TTL_MS + 1))
    }

    @Test
    fun `the password is the same in both directions`() {
        val a = HoldConfirm.Session()
        val b = HoldConfirm.Session()
        assertEquals(HoldConfirm.CODE, a.password)
        assertEquals(a.password, b.password)
    }

    @Test
    fun `the weaker marker is set`() {
        assertTrue(HoldConfirm.strength.weaker)
        assertTrue(HoldConfirm.strength.reason.isNotBlank())
        assertEquals("public-code", HoldConfirm.strength.reason)
    }
}
