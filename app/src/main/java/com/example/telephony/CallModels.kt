package com.example.telephony

import android.telecom.Call

enum class CallLifecycleState {
    DIALING,
    RINGING,
    CONNECTING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED;

    val isTerminal: Boolean
        get() = this == DISCONNECTED

    val isRinging: Boolean
        get() = this == RINGING

    val displayLabel: String
        get() = when (this) {
            DIALING -> "Dialing..."
            RINGING -> "Incoming call"
            CONNECTING -> "Connecting..."
            ACTIVE -> "Connected"
            HOLDING -> "On hold"
            DISCONNECTING -> "Ending call..."
            DISCONNECTED -> "Call ended"
        }

    companion object {
        fun fromTelecomState(state: Int): CallLifecycleState = when (state) {
            Call.STATE_NEW,
            Call.STATE_DIALING -> DIALING
            Call.STATE_RINGING -> RINGING
            Call.STATE_CONNECTING,
            Call.STATE_SELECT_PHONE_ACCOUNT -> CONNECTING
            Call.STATE_ACTIVE -> ACTIVE
            Call.STATE_HOLDING -> HOLDING
            Call.STATE_DISCONNECTING -> DISCONNECTING
            Call.STATE_DISCONNECTED -> DISCONNECTED
            else -> CONNECTING
        }
    }
}

enum class AudioRouteType(val label: String) {
    EARPIECE("Phone"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    WIRED_HEADSET("Headset"),
    STREAMING("Streaming"),
    UNKNOWN("Audio")
}

data class AudioEndpointOption(
    val id: String,
    val name: String,
    val routeType: AudioRouteType,
    val isActive: Boolean
)

data class CallCapabilities(
    val canHold: Boolean = false,
    val canMute: Boolean = true,
    val canAddCall: Boolean = false,
    val canMerge: Boolean = false,
    val canRespondViaSms: Boolean = true,
    val holdUnsupportedReason: String? = null,
    val addCallUnsupportedReason: String? = null,
    val bluetoothUnsupportedReason: String? = null
)

data class ActiveCallInfo(
    val callId: String,
    val number: String,
    val formattedNumber: String,
    val callerName: String?,
    val photoUri: String?,
    val state: CallLifecycleState,
    val connectTimeMillis: Long,
    val isIncoming: Boolean,
    val simLabel: String?,
    val cannedTextResponses: List<String>,
    val capabilities: CallCapabilities,
    val disconnectReason: String? = null,
    val isWifiCall: Boolean = false,
    val isHdAudio: Boolean = false
) {
    val displayName: String
        get() = callerName?.takeIf { it.isNotBlank() }
            ?: formattedNumber.takeIf { it.isNotBlank() }
            ?: "Unknown caller"
}

data class CallUiSnapshot(
    val calls: List<ActiveCallInfo> = emptyList(),
    val isMuted: Boolean = false,
    val activeAudioRoute: AudioRouteType = AudioRouteType.EARPIECE,
    val availableAudioEndpoints: List<AudioEndpointOption> = emptyList(),
    val canAddCall: Boolean = false,
    val lastActionFeedback: String? = null
) {
    val primaryCall: ActiveCallInfo?
        get() = calls.firstOrNull { it.state == CallLifecycleState.RINGING }
            ?: calls.firstOrNull { it.state == CallLifecycleState.ACTIVE }
            ?: calls.firstOrNull { !it.state.isTerminal }
            ?: calls.firstOrNull()

    val secondaryCall: ActiveCallInfo?
        get() {
            val primaryId = primaryCall?.callId ?: return null
            return calls.firstOrNull { it.callId != primaryId && !it.state.isTerminal }
        }

    val hasLiveCall: Boolean
        get() = calls.any { !it.state.isTerminal }
}
