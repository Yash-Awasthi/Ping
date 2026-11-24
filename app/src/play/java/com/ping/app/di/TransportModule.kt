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
 * The play build's transport: Nearby Connections when Play Services is usable, our own BLE L2CAP
 * link when it is not, following [chooseTransport].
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
