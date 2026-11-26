// SPDX-License-Identifier: MIT
package com.ping.app.data.local

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.ping.app.model.Profile
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {

    @Query("SELECT * FROM profile WHERE id = :id LIMIT 1")
    fun observe(id: String = Profile.LOCAL_ID): Flow<Profile?>

    @Query("SELECT * FROM profile WHERE id = :id LIMIT 1")
    suspend fun get(id: String = Profile.LOCAL_ID): Profile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: Profile)
}
