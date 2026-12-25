package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface QuickReplyDao {
    @Query("SELECT * FROM quick_replies ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<QuickReplyEntity>>

    @Query("SELECT * FROM quick_replies ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllOnce(): List<QuickReplyEntity>

    @Query("SELECT COUNT(*) FROM quick_replies")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: QuickReplyEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<QuickReplyEntity>)

    @Update
    suspend fun update(entity: QuickReplyEntity)

    @Query("DELETE FROM quick_replies WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FavoriteMetadataDao {
    @Query("SELECT * FROM favorite_metadata ORDER BY pinnedOrder ASC, id ASC")
    fun observeAll(): Flow<List<FavoriteMetadataEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteMetadataEntity)

    @Query("DELETE FROM favorite_metadata WHERE contactLookupKey = :lookupKey")
    suspend fun deleteByLookupKey(lookupKey: String)
}

@Dao
interface BlockedNumberDao {
    @Query("SELECT * FROM blocked_numbers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BlockedNumberEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM blocked_numbers WHERE normalizedNumber = :normalizedNumber)")
    suspend fun isBlocked(normalizedNumber: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BlockedNumberEntity): Long

    @Query("DELETE FROM blocked_numbers WHERE normalizedNumber = :normalizedNumber")
    suspend fun deleteByNormalizedNumber(normalizedNumber: String)

    @Query("DELETE FROM blocked_numbers WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SpeedDialDao {
    @Query("SELECT * FROM speed_dial_slots ORDER BY digit ASC")
    fun observeAll(): Flow<List<SpeedDialSlotEntity>>

    @Query("SELECT * FROM speed_dial_slots WHERE digit = :digit LIMIT 1")
    suspend fun getForDigit(digit: Int): SpeedDialSlotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SpeedDialSlotEntity)

    @Query("DELETE FROM speed_dial_slots WHERE digit = :digit")
    suspend fun deleteForDigit(digit: Int)
}
