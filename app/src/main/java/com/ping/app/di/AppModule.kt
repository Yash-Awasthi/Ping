// SPDX-License-Identifier: MIT
package com.ping.app.di

import android.content.Context
import com.ping.app.data.ContactRepository
import com.ping.app.data.local.ContactDao
import com.ping.app.service.AttemptBudget
import com.ping.app.service.PrefsAttemptBudget
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Hilt module providing application-wide singletons. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideContactRepository(contactDao: ContactDao): ContactRepository = ContactRepository(contactDao)

    /** Room failures go in their own file so they do not burn a swap's guesses, and the reverse. */
    @Provides
    @Singleton
    fun provideRoomAttemptBudget(
        @ApplicationContext context: Context,
    ): AttemptBudget = PrefsAttemptBudget(context.getSharedPreferences("ping_room_attempts", Context.MODE_PRIVATE))
}
