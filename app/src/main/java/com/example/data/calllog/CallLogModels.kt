package com.example.data.calllog

import android.provider.CallLog

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    BLOCKED,
    VOICEMAIL,
    UNKNOWN;

    companion object {
        fun fromCallLogType(type: Int): CallDirection = when (type) {
            CallLog.Calls.INCOMING_TYPE -> INCOMING
            CallLog.Calls.OUTGOING_TYPE -> OUTGOING
            CallLog.Calls.MISSED_TYPE -> MISSED
            CallLog.Calls.REJECTED_TYPE -> REJECTED
            CallLog.Calls.BLOCKED_TYPE -> BLOCKED
            CallLog.Calls.VOICEMAIL_TYPE -> VOICEMAIL
            else -> UNKNOWN
        }
    }
}

enum class CallHistoryFilter(val label: String) {
    ALL("All"),
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    MISSED("Missed")
}

data class CallLogEntry(
    val id: Long,
    val number: String,
    val formattedNumber: String,
    val cachedName: String?,
    val photoUri: String?,
    val direction: CallDirection,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val phoneAccountId: String?,
    val simLabel: String? = null,
    val contactId: Long? = null,
    val groupedCount: Int = 1,
    val isWifiCall: Boolean = false,
    val isHdAudio: Boolean = false,
    val isVideoCall: Boolean = false,
    val numberLabel: String? = null
) {
    val displayTitle: String
        get() = cachedName?.takeIf { it.isNotBlank() }
            ?: formattedNumber.takeIf { it.isNotBlank() }
            ?: "Private number"
}
