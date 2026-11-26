// SPDX-License-Identifier: MIT
package com.ping.app.di

import android.content.Context
import android.os.Build
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.ping.app.service.BleL2capTransport
import com.ping.app.service.NearbyConnectionsTransport
import com.ping.app.service.NearbyTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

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
 *  - Play Services present → [TransportKind.NEARBY]. Nearby picks Wi-Fi Direct when both phones can
 *    use it and quietly falls back to Bluetooth otherwise, which is the behaviour we want and cannot
 *    improve on from here.
 *  - No Play Services and API 29+ → [TransportKind.BLE_L2CAP]. Slower, but it is ours, and it works on
 *    a phone with no Google account.
 *  - No Play Services and API 26-28 → [TransportKind.NONE]: BLE L2CAP channels need API 29.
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

/**
 * Binds the [NearbyTransport] used by [com.ping.app.service.NearbyExchangeService] and the room,
 * following [chooseTransport].
 */
@Module
@InstallIn(SingletonComponent::class)
object TransportModule {
    @Provides
    @Singleton
    fun provideNearbyTransport(
        @ApplicationContext context: Context,
    ): NearbyTransport =
        when (
            chooseTransport(
                sdkInt = Build.VERSION.SDK_INT,
                playServices = hasPlayServices(context),
            )
        ) {
            // A phone with no usable radio stack still needs *a* transport object; the screens fail
            // closed on it rather than the app crashing at startup.
            TransportKind.NEARBY, TransportKind.NONE -> NearbyConnectionsTransport(context)
            // The guard is repeated here on purpose: chooseTransport already knows L2CAP needs API 29,
            // but this is where the constructor is called, so the check is visible both to lint and to
            // anyone reading it.
            TransportKind.BLE_L2CAP ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    BleL2capTransport(context)
                } else {
                    NearbyConnectionsTransport(context)
                }
        }

    private fun hasPlayServices(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
}
