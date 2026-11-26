// SPDX-License-Identifier: MIT
package com.ping.app.di

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The transport rule, as a table. It used to live inside a provider lambda where the only way to
 * check it was to own three phones; the fallback is the part that matters, because a phone without
 * Play Services has no Wi-Fi Direct either and must not be left thinking it can swap over it.
 */
class TransportChoiceTest {
    @Test
    fun `play services is used whenever it is there`() {
        for (sdk in listOf(26, 28, 29, 31, 34, 37)) {
            assertEquals(TransportKind.NEARBY, chooseTransport(sdk, playServices = true), "API $sdk")
        }
    }

    @Test
    fun `without play services a modern phone falls back to our own l2cap link`() {
        // API 29 is the first release with Bluetooth L2CAP channels on the public API.
        for (sdk in listOf(29, 31, 34, 37)) {
            assertEquals(TransportKind.BLE_L2CAP, chooseTransport(sdk, playServices = false), "API $sdk")
        }
    }

    @Test
    fun `an old phone without play services has no transport, and says so instead of pretending`() {
        for (sdk in listOf(26, 27, 28)) {
            assertEquals(TransportKind.NONE, chooseTransport(sdk, playServices = false), "API $sdk")
        }
    }

    @Test
    fun `the boundary is api 29 and nothing else`() {
        assertEquals(TransportKind.NONE, chooseTransport(28, playServices = false))
        assertEquals(TransportKind.BLE_L2CAP, chooseTransport(29, playServices = false))
    }
}
