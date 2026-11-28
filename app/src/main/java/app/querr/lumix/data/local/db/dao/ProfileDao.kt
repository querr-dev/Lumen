package app.querr.lumix.data.local.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.querr.lumix.data.local.db.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {

    @Query("SELECT * FROM profiles ORDER BY created_at ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE subscription_id = :subscriptionId ORDER BY created_at ASC")
    fun observeBySubscription(subscriptionId: String): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE subscription_id IS NULL ORDER BY created_at DESC")
    fun observeStandalone(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles")
    suspend fun getAll(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE latency_ms >= 0 ORDER BY latency_ms ASC LIMIT 1")
    suspend fun getFastestReachable(): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Upsert
    suspend fun upsertAll(profiles: List<ProfileEntity>)

    @Query("UPDATE profiles SET latency_ms = :latencyMs WHERE id = :profileId")
    suspend fun updateLatency(profileId: String, latencyMs: Int?)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM profiles WHERE subscription_id = :subscriptionId")
    suspend fun deleteBySubscriptionId(subscriptionId: String)

    @Transaction
    suspend fun replaceForSubscription(
        subscriptionId: String,
        newProfiles: List<ProfileEntity>,
    ) {
        deleteBySubscriptionId(subscriptionId)
        if (newProfiles.isNotEmpty()) {
            upsertAll(newProfiles)
        }
    }
}
