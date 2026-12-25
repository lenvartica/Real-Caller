package com.example.data.blocked

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import com.example.data.local.BlockedNumberDao
import com.example.data.local.BlockedNumberEntity
import com.example.telephony.PhoneNumberHelper
import com.example.telephony.RoleAndPermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class BlockedNumbersRepository(
    private val context: Context,
    private val dao: BlockedNumberDao
) {
    val blockedNumbers: Flow<List<BlockedNumberEntity>> = dao.observeAll()

    suspend fun isBlocked(rawNumber: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = PhoneNumberHelper.normalizeNumber(rawNumber)
        if (normalized.isBlank()) return@withContext false
        if (dao.isBlocked(normalized)) return@withContext true
        if (RoleAndPermissionHelper.isDefaultDialer(context)) {
            runCatching {
                BlockedNumberContract.isBlocked(context, rawNumber)
            }.getOrDefault(false)
        } else {
            false
        }
    }

    suspend fun blockNumber(rawNumber: String, label: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmed = rawNumber.trim()
        if (trimmed.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid phone number"))
        }
        val normalized = PhoneNumberHelper.normalizeNumber(trimmed)
        runCatching {
            dao.insert(
                BlockedNumberEntity(
                    rawNumber = trimmed,
                    normalizedNumber = normalized,
                    label = label?.takeIf { it.isNotBlank() }
                )
            )
            if (RoleAndPermissionHelper.isDefaultDialer(context)) {
                runCatching {
                    if (!BlockedNumberContract.isBlocked(context, trimmed)) {
                        val values = ContentValues().apply {
                            put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, trimmed)
                        }
                        context.contentResolver.insert(
                            BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                            values
                        )
                    }
                }
            }
        }
    }

    suspend fun unblockNumber(entity: BlockedNumberEntity): Unit = withContext(Dispatchers.IO) {
        dao.deleteById(entity.id)
        if (RoleAndPermissionHelper.isDefaultDialer(context)) {
            runCatching {
                BlockedNumberContract.unblock(context, entity.rawNumber)
            }
        }
    }

    suspend fun syncFromSystemIfDefaultDialer() = withContext(Dispatchers.IO) {
        if (!RoleAndPermissionHelper.isDefaultDialer(context)) return@withContext
        runCatching {
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(
                    BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                    BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val origIdx = cursor.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER)
                val e164Idx = cursor.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER)
                while (cursor.moveToNext()) {
                    val raw = if (origIdx >= 0) cursor.getString(origIdx).orEmpty() else ""
                    val e164 = if (e164Idx >= 0) cursor.getString(e164Idx).orEmpty() else ""
                    val display = raw.ifBlank { e164 }
                    val normalized = e164.ifBlank { PhoneNumberHelper.normalizeNumber(display) }
                    if (display.isNotBlank() && normalized.isNotBlank() && !dao.isBlocked(normalized)) {
                        dao.insert(
                            BlockedNumberEntity(
                                rawNumber = display,
                                normalizedNumber = normalized
                            )
                        )
                    }
                }
            }
        }
    }
}
