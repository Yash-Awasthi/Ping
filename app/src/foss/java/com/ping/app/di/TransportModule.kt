// SPDX-License-Identifier: MIT
package com.ping.app.di

import android.content.Context
import com.ping.app.service.BleL2capTransport
import com.ping.app.service.NearbyTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The F-Droid build has one transport: our BLE L2CAP link. It carries no Play Services code, which
 * is why this flavour sets minSdk 29 - L2CAP channels arrived in Android 10, and below that there is
 * no Nearby Connections to fall back to.
 */
@Module
@InstallIn(SingletonComponent::class)
object TransportModule {
    @Provides
    @Singleton
    fun provideNearbyTransport(
        @ApplicationContext context: Context,
    ): NearbyTransport = BleL2capTransport(context)
}
