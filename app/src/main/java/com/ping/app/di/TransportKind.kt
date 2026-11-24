// SPDX-License-Identifier: MIT
package com.ping.app.di

import android.os.Build

/**
 * Which radio stack a build uses, decided from two facts only: the API level and whether Play
 * Services is usable. Kept as data so the rule can be read and tested without a phone.
 */
internal enum class TransportKind {
    /** Google Nearby Connections: BLE discovery, then Wi-Fi Direct (or its star/hotspot fallback) for bytes. */
    NEARBY,

    /** Ping's own BLE L2CAP link: no Play Services, so no Wi-Fi Direct either; every byte goes over BLE. */
    BLE_L2CAP,

    /** API 26-28 without Play Services: L2CAP needs API 29, so there is no transport at all. */
    NONE,
}

/**
 * The selection rule, in one place:
 *
 *  - Play Services present -> [TransportKind.NEARBY]. Nearby picks Wi-Fi Direct when both phones can
 *    use it and quietly falls back to Bluetooth otherwise, which is the behaviour we want and cannot
 *    improve on from here.
 *  - No Play Services and API 29+ -> [TransportKind.BLE_L2CAP]. Slower, but it is ours, and it works
 *    on a phone with no Google account.
 *  - No Play Services and API 26-28 -> [TransportKind.NONE]: BLE L2CAP channels need API 29.
 *
 * Only the play flavour asks the device about Play Services; the foss flavour cannot, because it
 * ships no Play Services dependency at all.
 */
internal fun chooseTransport(
    sdkInt: Int,
    playServices: Boolean,
): TransportKind =
    when {
        playServices -> TransportKind.NEARBY
        sdkInt >= Build.VERSION_CODES.Q -> TransportKind.BLE_L2CAP
        else -> TransportKind.NONE
    }
