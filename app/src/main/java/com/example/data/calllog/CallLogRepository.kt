package com.example.data.calllog

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import androidx.core.content.ContextCompat
import com.example.telephony.PhoneNumberHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

class CallLogRepository(private val context: Context) {

    @Volatile
    private var cachedEntries: List<CallLogEntry>? = null

    fun hasReadPermission(): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun hasWritePermission(): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun invalidateCache() {
        cachedEntries = null
    }

    fun observeCallLogChanges(): Flow<Unit> = callbackFlow {
        trySend(Unit)
        if (!hasReadPermission()) {
            awaitClose { }
            return@callbackFlow
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                cachedEntries = null
                trySend(Unit)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)
        awaitClose {
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun getRecentCalls(
        limit: Int = 1000,
        forceRefresh: Boolean = false
    ): List<CallLogEntry> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) {
            cachedEntries = null
            return@withContext emptyList()
        }
        val existing = cachedEntries
        if (!forceRefresh && existing != null && existing.size <= limit) {
            return@withContext existing
        }

        val countryIso = PhoneNumberHelper.getDeviceCountryIso(context)
        val formatCache = HashMap<String, String>(128)
        val entries = ArrayList<CallLogEntry>(256)
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.CACHED_PHOTO_URI,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.PHONE_ACCOUNT_ID,
            CallLog.Calls.FEATURES,
            CallLog.Calls.CACHED_NUMBER_LABEL
        )

        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CallLog.Calls._ID)
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val photoIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_PHOTO_URI)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                val accIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                val featIdx = cursor.getColumnIndex(CallLog.Calls.FEATURES)
                val labelIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NUMBER_LABEL)

                while (cursor.moveToNext() && entries.size < limit) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else entries.size.toLong()
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val formatted = if (number.isNotBlank()) {
                        formatCache.getOrPut(number) {
                            PhoneNumberHelper.formatForDisplay(number, countryIso)
                        }
                    } else {
                        ""
                    }
                    val features = if (featIdx >= 0) cursor.getInt(featIdx) else 0
                    val isWifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        (features and CallLog.Calls.FEATURES_WIFI) != 0
                    } else {
                        false
                    }
                    val isHd = (features and CallLog.Calls.FEATURES_HD_CALL) != 0
                    val isVideo = (features and CallLog.Calls.FEATURES_VIDEO) != 0

                    entries.add(
                        CallLogEntry(
                            id = id,
                            number = number,
                            formattedNumber = formatted,
                            cachedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null,
                            photoUri = if (photoIdx >= 0) cursor.getString(photoIdx)?.takeIf { it.isNotBlank() } else null,
                            direction = if (typeIdx >= 0) CallDirection.fromCallLogType(cursor.getInt(typeIdx)) else CallDirection.UNKNOWN,
                            timestampMillis = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L,
                            durationSeconds = if (durIdx >= 0) cursor.getLong(durIdx) else 0L,
                            phoneAccountId = if (accIdx >= 0) cursor.getString(accIdx)?.takeIf { it.isNotBlank() } else null,
                            isWifiCall = isWifi,
                            isHdAudio = isHd,
                            isVideoCall = isVideo,
                            numberLabel = if (labelIdx >= 0) cursor.getString(labelIdx)?.takeIf { it.isNotBlank() } else null
                        )
                    )
                }
            }
        }
        cachedEntries = entries
        entries
    }

    suspend fun deleteCallEntry(id: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        val ok = runCatching {
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} = ?",
                arrayOf(id.toString())
            ) > 0
        }.getOrDefault(false)
        if (ok) cachedEntries = null
        ok
    }

    suspend fun clearAllCallHistory(): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        val ok = runCatching {
            context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null) >= 0
        }.getOrDefault(false)
        if (ok) cachedEntries = null
        ok
    }
}
