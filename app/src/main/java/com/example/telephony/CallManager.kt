package com.example.telephony

import android.content.Context
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.contacts.ContactsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class CallManager(
    private val context: Context,
    private val contactsRepository: ContactsRepository,
    private val dualSimRepository: DualSimRepository,
    private val notificationManager: CallNotificationManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var inCallService: InCallService? = null
    private val liveCalls = ConcurrentHashMap<String, Call>()
    private val callIdsByInstance = ConcurrentHashMap<Call, String>()
    private val callCallbacks = ConcurrentHashMap<String, Call.Callback>()
    private val resolvedContacts = ConcurrentHashMap<String, Pair<String?, String?>>()

    // API 34+ CallEndpoint state
    private var currentEndpointApi34: Any? = null
    private var availableEndpointsApi34: List<Any> = emptyList()

    private val _snapshot = MutableStateFlow(CallUiSnapshot())
    val snapshot: StateFlow<CallUiSnapshot> = _snapshot.asStateFlow()

    fun attachInCallService(service: InCallService) {
        inCallService = service
        refreshAudioStateFromService()
        publishSnapshot()
    }

    fun detachInCallService() {
        inCallService = null
        liveCalls.clear()
        callIdsByInstance.clear()
        callCallbacks.clear()
        notificationManager.cancelCallNotification()
        publishSnapshot()
    }

    fun onCallAdded(call: Call) {
        val callId = callIdsByInstance[call] ?: UUID.randomUUID().toString()
        callIdsByInstance[call] = callId
        liveCalls[callId] = call

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                handleCallUpdated(callId, call)
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                handleCallUpdated(callId, call)
            }

            override fun onCannedTextResponsesLoaded(
                call: Call,
                cannedTextResponses: List<String>
            ) {
                handleCallUpdated(callId, call)
            }
        }
        callCallbacks[callId] = callback
        call.registerCallback(callback)

        val number = extractNumber(call)
        if (number.isNotBlank()) {
            scope.launch {
                val lookup = contactsRepository.lookupCallerByNumber(number)
                if (lookup != null) {
                    resolvedContacts[callId] = lookup.displayName to lookup.photoUri
                    publishSnapshot()
                    syncNotification()
                }
            }
        }

        refreshAudioStateFromService()
        publishSnapshot()
        syncNotification()
    }

    fun onCallRemoved(call: Call) {
        val callId = callIdsByInstance.remove(call) ?: return
        callCallbacks.remove(callId)?.let { call.unregisterCallback(it) }
        val lastInfo = buildActiveCallInfo(callId, call)
        liveCalls.remove(callId)
        resolvedContacts.remove(callId)

        if (lastInfo.isIncoming && lastInfo.connectTimeMillis == 0L &&
            call.details?.disconnectCause?.code == android.telecom.DisconnectCause.MISSED
        ) {
            notificationManager.showMissedCallNotification(lastInfo)
        }

        publishSnapshot()
        syncNotification()
    }

    fun onCanAddCallChanged(canAddCall: Boolean) {
        _snapshot.update { it.copy(canAddCall = canAddCall) }
        publishSnapshot()
    }

    @Suppress("DEPRECATION")
    fun onCallAudioStateChangedLegacy(audioState: CallAudioState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val endpoints = buildLegacyEndpoints(audioState)
        val activeRoute = mapLegacyRoute(audioState.route)
        _snapshot.update {
            it.copy(
                isMuted = audioState.isMuted,
                activeAudioRoute = activeRoute,
                availableAudioEndpoints = endpoints
            )
        }
    }

    fun onMuteStateChangedApi34(isMuted: Boolean) {
        _snapshot.update { it.copy(isMuted = isMuted) }
    }

    fun onCallEndpointChangedApi34(endpoint: Any) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        currentEndpointApi34 = endpoint
        updateApi34AudioSnapshot()
    }

    fun onAvailableCallEndpointsChangedApi34(endpoints: List<Any>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        availableEndpointsApi34 = endpoints
        updateApi34AudioSnapshot()
    }

    fun answerCall(callId: String? = null) {
        val call = resolveCall(callId) ?: return
        call.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun declineCall(callId: String? = null) {
        val call = resolveCall(callId) ?: return
        call.reject(false, null)
    }

    fun declineWithSms(callId: String? = null, message: String): Result<Unit> {
        val call = resolveCall(callId) ?: return Result.failure(IllegalStateException("No active incoming call"))
        val number = extractNumber(call)
        val smsSent = if (number.isNotBlank() &&
            RoleAndPermissionHelper.hasPermission(context, android.Manifest.permission.SEND_SMS)
        ) {
            sendSmsInternal(number, message)
        } else {
            Result.failure(SecurityException("Missing SEND_SMS permission"))
        }
        call.reject(false, null)
        return smsSent
    }

    fun sendSmsDirect(number: String, message: String): Result<Unit> {
        if (!RoleAndPermissionHelper.hasPermission(context, android.Manifest.permission.SEND_SMS)) {
            return Result.failure(SecurityException("SEND_SMS permission is required"))
        }
        return sendSmsInternal(number, message)
    }

    private fun sendSmsInternal(number: String, message: String): Result<Unit> {
        return runCatching {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: throw IllegalStateException("SMS service unavailable")
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(number, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(number, null, message, null, null)
            }
        }
    }

    fun endCall(callId: String? = null) {
        val call = resolveCall(callId) ?: return
        call.disconnect()
    }

    fun toggleHold(callId: String? = null) {
        val call = resolveCall(callId) ?: return
        val canHold = (call.details?.callCapabilities ?: 0) and Call.Details.CAPABILITY_HOLD != 0
        if (!canHold) {
            setFeedback("Hold is not supported by this carrier or call")
            return
        }
        val state = CallLifecycleState.fromTelecomState(getCallStateCompat(call))
        if (state == CallLifecycleState.HOLDING) {
            call.unhold()
        } else if (state == CallLifecycleState.ACTIVE) {
            call.hold()
        }
    }

    fun toggleMute() {
        val service = inCallService ?: run {
            setFeedback("In-call audio control unavailable")
            return
        }
        val nextMuted = !_snapshot.value.isMuted
        service.setMuted(nextMuted)
        _snapshot.update { it.copy(isMuted = nextMuted) }
    }

    @Suppress("DEPRECATION")
    fun selectAudioEndpoint(option: AudioEndpointOption) {
        val service = inCallService ?: return
        if (option.routeType == AudioRouteType.BLUETOOTH &&
            !RoleAndPermissionHelper.hasBluetoothConnectPermission(context)
        ) {
            setFeedback("Bluetooth permission is required to switch to a headset")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val target = availableEndpointsApi34
                .filterIsInstance<CallEndpoint>()
                .firstOrNull { it.identifier.toString() == option.id }
            if (target != null) {
                service.requestCallEndpointChange(
                    target,
                    ContextCompat.getMainExecutor(context),
                    object : OutcomeReceiver<Void, CallEndpointException> {
                        override fun onResult(result: Void?) {
                            currentEndpointApi34 = target
                            updateApi34AudioSnapshot()
                        }

                        override fun onError(error: CallEndpointException) {
                            setFeedback(error.localizedMessage ?: "Failed to switch audio route")
                        }
                    }
                )
            }
        } else {
            val legacyMask = when (option.routeType) {
                AudioRouteType.SPEAKER -> CallAudioState.ROUTE_SPEAKER
                AudioRouteType.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
                AudioRouteType.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
                else -> CallAudioState.ROUTE_EARPIECE
            }
            service.setAudioRoute(legacyMask)
        }
    }

    @Suppress("DEPRECATION")
    fun toggleSpeakerQuick() {
        val endpoints = _snapshot.value.availableAudioEndpoints
        val isSpeaker = _snapshot.value.activeAudioRoute == AudioRouteType.SPEAKER
        val target = if (isSpeaker) {
            endpoints.firstOrNull { it.routeType == AudioRouteType.WIRED_HEADSET }
                ?: endpoints.firstOrNull { it.routeType == AudioRouteType.EARPIECE }
                ?: endpoints.firstOrNull { it.routeType != AudioRouteType.SPEAKER }
        } else {
            endpoints.firstOrNull { it.routeType == AudioRouteType.SPEAKER }
        }
        if (target != null) {
            selectAudioEndpoint(target)
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            inCallService?.setAudioRoute(
                if (isSpeaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER
            )
        }
    }

    fun playDtmf(digit: Char, callId: String? = null) {
        val call = resolveCall(callId) ?: return
        call.playDtmfTone(digit)
        call.stopDtmfTone()
    }

    fun mergeActiveCalls() {
        val primaryId = _snapshot.value.primaryCall?.callId ?: return
        val secondaryId = _snapshot.value.secondaryCall?.callId ?: return
        val primary = liveCalls[primaryId] ?: return
        val secondary = liveCalls[secondaryId] ?: return
        val canMerge = (primary.details?.callCapabilities ?: 0) and
            Call.Details.CAPABILITY_MERGE_CONFERENCE != 0 ||
            primary.conferenceableCalls.contains(secondary)
        if (canMerge) {
            primary.conference(secondary)
        } else {
            setFeedback("Carrier does not support merging these calls")
        }
    }

    fun swapCalls() {
        val primaryId = _snapshot.value.primaryCall?.callId ?: return
        val secondaryId = _snapshot.value.secondaryCall?.callId ?: return
        val primary = liveCalls[primaryId]
        val secondary = liveCalls[secondaryId]
        if (primary != null && secondary != null) {
            val secState = CallLifecycleState.fromTelecomState(getCallStateCompat(secondary))
            if (secState == CallLifecycleState.HOLDING) {
                secondary.unhold()
            } else {
                primary.hold()
            }
        }
    }

    fun clearFeedback() {
        _snapshot.update { it.copy(lastActionFeedback = null) }
    }

    private fun setFeedback(message: String) {
        _snapshot.update { it.copy(lastActionFeedback = message) }
    }

    private fun handleCallUpdated(callId: String, call: Call) {
        publishSnapshot()
        syncNotification()
    }

    private fun resolveCall(callId: String?): Call? {
        if (callId != null) return liveCalls[callId]
        val primaryId = _snapshot.value.primaryCall?.callId
        return if (primaryId != null) liveCalls[primaryId] else liveCalls.values.firstOrNull()
    }

    @Suppress("DEPRECATION")
    private fun refreshAudioStateFromService() {
        val service = inCallService ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            service.callAudioState?.let { onCallAudioStateChangedLegacy(it) }
        }
    }

    private fun updateApi34AudioSnapshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val current = currentEndpointApi34 as? CallEndpoint
        val list = availableEndpointsApi34.filterIsInstance<CallEndpoint>()
        val hasBtPerm = RoleAndPermissionHelper.hasBluetoothConnectPermission(context)
        val mapped = list.mapNotNull { ep ->
            val routeType = mapEndpointTypeApi34(ep.endpointType)
            if (routeType == AudioRouteType.BLUETOOTH && !hasBtPerm) {
                null
            } else {
                AudioEndpointOption(
                    id = ep.identifier.toString(),
                    name = ep.endpointName.toString().ifBlank { routeType.label },
                    routeType = routeType,
                    isActive = current?.identifier == ep.identifier
                )
            }
        }
        val activeType = current?.let { mapEndpointTypeApi34(it.endpointType) } ?: AudioRouteType.EARPIECE
        _snapshot.update {
            it.copy(
                activeAudioRoute = activeType,
                availableAudioEndpoints = mapped
            )
        }
    }

    private fun mapEndpointTypeApi34(type: Int): AudioRouteType {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return AudioRouteType.EARPIECE
        return when (type) {
            CallEndpoint.TYPE_EARPIECE -> AudioRouteType.EARPIECE
            CallEndpoint.TYPE_SPEAKER -> AudioRouteType.SPEAKER
            CallEndpoint.TYPE_BLUETOOTH -> AudioRouteType.BLUETOOTH
            CallEndpoint.TYPE_WIRED_HEADSET -> AudioRouteType.WIRED_HEADSET
            CallEndpoint.TYPE_STREAMING -> AudioRouteType.STREAMING
            else -> AudioRouteType.UNKNOWN
        }
    }

    @Suppress("DEPRECATION")
    private fun buildLegacyEndpoints(audioState: CallAudioState): List<AudioEndpointOption> {
        val mask = audioState.supportedRouteMask
        val active = audioState.route
        val options = mutableListOf<AudioEndpointOption>()
        if (mask and CallAudioState.ROUTE_EARPIECE != 0) {
            options.add(
                AudioEndpointOption(
                    id = "earpiece",
                    name = "Phone",
                    routeType = AudioRouteType.EARPIECE,
                    isActive = active == CallAudioState.ROUTE_EARPIECE
                )
            )
        }
        if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) {
            options.add(
                AudioEndpointOption(
                    id = "wired",
                    name = "Wired headset",
                    routeType = AudioRouteType.WIRED_HEADSET,
                    isActive = active == CallAudioState.ROUTE_WIRED_HEADSET
                )
            )
        }
        if (mask and CallAudioState.ROUTE_SPEAKER != 0) {
            options.add(
                AudioEndpointOption(
                    id = "speaker",
                    name = "Speaker",
                    routeType = AudioRouteType.SPEAKER,
                    isActive = active == CallAudioState.ROUTE_SPEAKER
                )
            )
        }
        if (mask and CallAudioState.ROUTE_BLUETOOTH != 0 &&
            RoleAndPermissionHelper.hasBluetoothConnectPermission(context)
        ) {
            val btName = audioState.supportedBluetoothDevices.firstOrNull()?.name ?: "Bluetooth"
            options.add(
                AudioEndpointOption(
                    id = "bluetooth",
                    name = btName,
                    routeType = AudioRouteType.BLUETOOTH,
                    isActive = active == CallAudioState.ROUTE_BLUETOOTH
                )
            )
        }
        return options
    }

    @Suppress("DEPRECATION")
    private fun mapLegacyRoute(route: Int): AudioRouteType = when (route) {
        CallAudioState.ROUTE_SPEAKER -> AudioRouteType.SPEAKER
        CallAudioState.ROUTE_BLUETOOTH -> AudioRouteType.BLUETOOTH
        CallAudioState.ROUTE_WIRED_HEADSET -> AudioRouteType.WIRED_HEADSET
        else -> AudioRouteType.EARPIECE
    }

    private fun publishSnapshot() {
        val infos = liveCalls.entries.map { (id, call) -> buildActiveCallInfo(id, call) }
            .sortedBy { it.connectTimeMillis }
        val serviceCanAdd = inCallService?.canAddCall() ?: false
        _snapshot.update {
            it.copy(
                calls = infos,
                canAddCall = serviceCanAdd
            )
        }
    }

    private fun buildActiveCallInfo(callId: String, call: Call): ActiveCallInfo {
        val details = call.details
        val state = CallLifecycleState.fromTelecomState(getCallStateCompat(call))
        val rawNumber = extractNumber(call)
        val countryIso = PhoneNumberHelper.getDeviceCountryIso(context)
        val formatted = PhoneNumberHelper.formatForDisplay(rawNumber, countryIso)
        val resolved = resolvedContacts[callId]
        val callerName = resolved?.first
            ?: details?.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: details?.contactDisplayName?.takeIf { it.isNotBlank() }
        val photoUri = resolved?.second
            ?: details?.contactPhotoUri?.toString()

        val capsMask = details?.callCapabilities ?: 0
        val canHold = (capsMask and Call.Details.CAPABILITY_HOLD) != 0 ||
            (capsMask and Call.Details.CAPABILITY_SUPPORT_HOLD) != 0
        val canMute = (capsMask and Call.Details.CAPABILITY_MUTE) != 0 || state == CallLifecycleState.ACTIVE
        val canAddCall = inCallService?.canAddCall() == true
        val canMerge = (capsMask and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0 ||
            call.conferenceableCalls.isNotEmpty()
        val canSms = (capsMask and Call.Details.CAPABILITY_RESPOND_VIA_TEXT) != 0 || rawNumber.isNotBlank()

        val hasBtPerm = RoleAndPermissionHelper.hasBluetoothConnectPermission(context)
        val btReason = if (!hasBtPerm) "Grant Bluetooth permission to route audio to headsets" else null

        val isIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            details?.callDirection == Call.Details.DIRECTION_INCOMING
        } else {
            state == CallLifecycleState.RINGING
        }

        val simLabel = details?.accountHandle?.id?.let { id ->
            dualSimRepository.resolveLabelForAccountId(id)
        }

        val disconnectReason = if (state == CallLifecycleState.DISCONNECTED) {
            details?.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() }
                ?: details?.disconnectCause?.reason?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val propsMask = details?.callProperties ?: 0
        val isWifiCall = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (propsMask and Call.Details.PROPERTY_WIFI) != 0
        } else {
            false
        }
        val isHdAudio = (propsMask and Call.Details.PROPERTY_HIGH_DEF_AUDIO) != 0

        return ActiveCallInfo(
            callId = callId,
            number = rawNumber,
            formattedNumber = formatted,
            callerName = callerName,
            photoUri = photoUri,
            state = state,
            connectTimeMillis = details?.connectTimeMillis ?: 0L,
            isIncoming = isIncoming,
            simLabel = simLabel,
            cannedTextResponses = runCatching { call.cannedTextResponses.orEmpty() }.getOrDefault(emptyList()),
            capabilities = CallCapabilities(
                canHold = canHold && (state == CallLifecycleState.ACTIVE || state == CallLifecycleState.HOLDING),
                canMute = canMute,
                canAddCall = canAddCall,
                canMerge = canMerge,
                canRespondViaSms = canSms,
                holdUnsupportedReason = if (!canHold) "Hold unavailable for this call" else null,
                addCallUnsupportedReason = if (!canAddCall) "Carrier limit reached or no secondary line available" else null,
                bluetoothUnsupportedReason = btReason
            ),
            disconnectReason = disconnectReason,
            isWifiCall = isWifiCall,
            isHdAudio = isHdAudio
        )
    }

    private fun syncNotification() {
        val current = _snapshot.value.primaryCall
        if (current == null || current.state.isTerminal) {
            notificationManager.cancelCallNotification()
            return
        }
        if (current.state == CallLifecycleState.RINGING) {
            notificationManager.showIncomingCallNotification(current)
        } else {
            notificationManager.showOngoingCallNotification(current)
        }
    }

    private fun extractNumber(call: Call): String {
        return call.details?.handle?.schemeSpecificPart?.trim().orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun getCallStateCompat(call: Call): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details?.state ?: call.state
        } else {
            call.state
        }
    }
}
