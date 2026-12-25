package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "quick_replies")
data class QuickReplyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "favorite_metadata",
    indices = [Index(value = ["contactLookupKey"], unique = true)]
)
data class FavoriteMetadataEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactLookupKey: String,
    val speedDialDigit: Int? = null,
    val pinnedOrder: Int = 0
)

@Entity(
    tableName = "blocked_numbers",
    indices = [Index(value = ["normalizedNumber"], unique = true)]
)
data class BlockedNumberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawNumber: String,
    val normalizedNumber: String,
    val label: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "speed_dial_slots")
data class SpeedDialSlotEntity(
    @PrimaryKey val digit: Int,
    val contactId: Long? = null,
    val contactLookupKey: String? = null,
    val contactName: String,
    val phoneNumber: String,
    val photoUri: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
