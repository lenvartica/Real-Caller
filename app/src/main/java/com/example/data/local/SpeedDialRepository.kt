package com.example.data.local

import com.example.data.contacts.ContactSummary
import kotlinx.coroutines.flow.Flow

class SpeedDialRepository(
    private val dao: SpeedDialDao
) {
    companion object {
        val CONFIGURABLE_DIGITS = 2..9
    }

    val slots: Flow<List<SpeedDialSlotEntity>> = dao.observeAll()

    suspend fun getForDigit(digit: Int): SpeedDialSlotEntity? {
        if (digit !in CONFIGURABLE_DIGITS) return null
        return dao.getForDigit(digit)
    }

    suspend fun assignContact(
        digit: Int,
        contact: ContactSummary,
        phoneNumber: String
    ) {
        if (digit !in CONFIGURABLE_DIGITS) return
        val cleaned = phoneNumber.trim()
        if (cleaned.isEmpty()) return
        dao.upsert(
            SpeedDialSlotEntity(
                digit = digit,
                contactId = contact.id,
                contactLookupKey = contact.lookupKey,
                contactName = contact.displayName.ifBlank { cleaned },
                phoneNumber = cleaned,
                photoUri = contact.photoUri
            )
        )
    }

    suspend fun assignCustomNumber(
        digit: Int,
        label: String,
        phoneNumber: String
    ) {
        if (digit !in CONFIGURABLE_DIGITS) return
        val cleaned = phoneNumber.trim()
        if (cleaned.isEmpty()) return
        dao.upsert(
            SpeedDialSlotEntity(
                digit = digit,
                contactId = null,
                contactLookupKey = null,
                contactName = label.trim().ifBlank { cleaned },
                phoneNumber = cleaned,
                photoUri = null
            )
        )
    }

    suspend fun clearDigit(digit: Int) {
        if (digit !in CONFIGURABLE_DIGITS) return
        dao.deleteForDigit(digit)
    }
}
