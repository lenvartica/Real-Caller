package com.example.ui.screens.keypad

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.telecom.PhoneAccountHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.RealCallerApp
import com.example.data.contacts.ContactSummary
import com.example.data.contacts.ContactsRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.SpeedDialRepository
import com.example.data.local.SpeedDialSlotEntity
import com.example.data.local.UserPreferences
import com.example.telephony.DualSimRepository
import com.example.telephony.PhoneNumberHelper
import com.example.telephony.PlaceCallResult
import com.example.telephony.RoleAndPermissionHelper
import com.example.telephony.SimAccountInfo
import com.example.telephony.TelephonyEnvironmentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KeypadUiState(
    val rawDigits: String = "",
    val formattedDigits: String = "",
    val matchedContacts: List<ContactSummary> = emptyList(),
    val speedDialSlots: Map<Int, SpeedDialSlotEntity> = emptyMap(),
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val selectedSim: SimAccountInfo? = null,
    val environmentStatus: TelephonyEnvironmentStatus? = null,
    val preferences: UserPreferences = UserPreferences(),
    val pendingSimPromptNumber: String? = null,
    val statusMessage: String? = null,
    val unassignedSpeedDialHintDigit: Int? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class KeypadViewModel(
    private val appContext: Context,
    private val contactsRepository: ContactsRepository,
    private val dualSimRepository: DualSimRepository,
    private val speedDialRepository: SpeedDialRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val rawDigits = MutableStateFlow("")
    private val refreshTrigger = MutableStateFlow(0)
    private val selectedSimId = MutableStateFlow<String?>(null)
    private val pendingSimPromptNumber = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val unassignedSpeedDialHintDigit = MutableStateFlow<Int?>(null)

    @Volatile
    private var toneGenerator: ToneGenerator? = null
    @Volatile
    private var toneInitAttempted = false

    private val contactsFlow = refreshTrigger.flatMapLatest {
        contactsRepository.observeContactsChanges().map {
            contactsRepository.getAllContacts() to dualSimRepository.getEnvironmentStatus()
        }
    }.flowOn(Dispatchers.IO)

    val uiState: StateFlow<KeypadUiState> = combine(
        rawDigits,
        contactsFlow,
        speedDialRepository.slots,
        preferencesRepository.preferences,
        selectedSimId,
        pendingSimPromptNumber,
        statusMessage,
        unassignedSpeedDialHintDigit
    ) { values ->
        val digits = values[0] as String
        @Suppress("UNCHECKED_CAST")
        val contactsAndEnv = values[1] as Pair<List<ContactSummary>, TelephonyEnvironmentStatus>
        @Suppress("UNCHECKED_CAST")
        val slots = values[2] as List<SpeedDialSlotEntity>
        val prefs = values[3] as UserPreferences
        val simIdOverride = values[4] as String?
        val simPromptNum = values[5] as String?
        val message = values[6] as String?
        val hintDigit = values[7] as Int?

        val contacts = contactsAndEnv.first
        val env = contactsAndEnv.second
        val countryIso = PhoneNumberHelper.getDeviceCountryIso(appContext)
        val formatted = PhoneNumberHelper.formatForDisplay(digits, countryIso)

        val matches = if (digits.isBlank()) {
            emptyList()
        } else {
            contacts.asSequence()
                .filter { contact ->
                    PhoneNumberHelper.matchesDialQuery(
                        displayName = contact.displayName,
                        phoneNumbers = contact.phones.map { it.number },
                        queryDigitsOrText = digits
                    )
                }
                .take(8)
                .toList()
        }

        val activeSimId = simIdOverride ?: prefs.preferredSimAccountId
        val resolvedSim = env.simAccounts.firstOrNull { it.accountId == activeSimId }
            ?: env.simAccounts.firstOrNull()

        KeypadUiState(
            rawDigits = digits,
            formattedDigits = formatted,
            matchedContacts = matches,
            speedDialSlots = slots.associateBy { it.digit },
            simAccounts = env.simAccounts,
            selectedSim = resolvedSim,
            environmentStatus = env,
            preferences = prefs,
            pendingSimPromptNumber = simPromptNum,
            statusMessage = message,
            unassignedSpeedDialHintDigit = hintDigit
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KeypadUiState()
        )

    fun refresh() {
        refreshTrigger.update { it + 1 }
    }

    fun appendDigit(digit: Char) {
        rawDigits.update { current ->
            if (current.length >= 30) current else current + digit
        }
        if (uiState.value.preferences.dialpadTonesEnabled) {
            playToneAsync(digit)
        }
    }

    fun deleteLastDigit() {
        rawDigits.update { current ->
            if (current.isEmpty()) current else current.dropLast(1)
        }
    }

    fun clearAllDigits() {
        rawDigits.value = ""
    }

    fun pasteNumber(text: String) {
        val cleaned = text.filter { it.isDigit() || it == '+' || it == '*' || it == '#' || it == ',' || it == ';' }
        if (cleaned.isNotEmpty()) {
            rawDigits.value = cleaned.take(30)
        } else {
            statusMessage.value = "Clipboard has no dialable phone number"
        }
    }

    fun setInitialNumber(number: String) {
        if (number.isNotBlank()) {
            rawDigits.value = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }.take(30)
        }
    }

    fun selectSim(sim: SimAccountInfo) {
        selectedSimId.value = sim.accountId
    }

    fun callVoicemail() {
        val vmNum = RoleAndPermissionHelper.getVoicemailNumber(appContext)
        if (!vmNum.isNullOrBlank()) {
            placeCallToNumber(vmNum)
        } else {
            statusMessage.value = "No voicemail number configured by your carrier"
        }
    }

    fun triggerSpeedDial(digit: Int) {
        val slot = uiState.value.speedDialSlots[digit]
        if (slot == null) {
            unassignedSpeedDialHintDigit.value = digit
            return
        }
        placeCallToNumber(slot.phoneNumber)
    }

    fun placeCall(explicitSim: SimAccountInfo? = null, videoCall: Boolean = false) {
        val number = uiState.value.rawDigits.trim()
        if (number.isEmpty()) {
            statusMessage.value = "Enter a number to call"
            return
        }
        placeCallToNumber(number, explicitSim, videoCall)
    }

    private fun placeCallToNumber(
        number: String,
        explicitSim: SimAccountInfo? = null,
        videoCall: Boolean = false
    ) {
        val state = uiState.value
        val sims = state.simAccounts
        val chosenHandle: PhoneAccountHandle? = when {
            explicitSim != null -> explicitSim.phoneAccountHandle
            sims.size > 1 && state.preferences.askSimEveryCall && selectedSimId.value == null -> {
                pendingSimPromptNumber.value = number
                return
            }
            else -> state.selectedSim?.phoneAccountHandle
        }

        when (val result = RoleAndPermissionHelper.placeRealCall(appContext, number, chosenHandle, videoCall)) {
            PlaceCallResult.Success -> Unit
            PlaceCallResult.MissingCallPermission ->
                statusMessage.value = "Allow Phone Call permission to dial"
            PlaceCallResult.NoTelephonyHardware ->
                statusMessage.value = "Cellular voice calling is unavailable on this device"
            PlaceCallResult.AirplaneModeActive ->
                statusMessage.value = "Turn off Airplane Mode (or enable Wi-Fi Calling) to dial"
            PlaceCallResult.InvalidNumber ->
                statusMessage.value = "Enter a valid phone number"
            is PlaceCallResult.Failure ->
                statusMessage.value = result.message
        }
    }

    fun confirmSimAndCall(sim: SimAccountInfo) {
        val num = pendingSimPromptNumber.value ?: return
        pendingSimPromptNumber.value = null
        placeCallToNumber(num, explicitSim = sim)
    }

    fun dismissSimPrompt() {
        pendingSimPromptNumber.value = null
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun clearUnassignedSpeedDialHint() {
        unassignedSpeedDialHintDigit.value = null
    }

    private fun playToneAsync(digit: Char) {
        val tone = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        viewModelScope.launch(Dispatchers.Default) {
            if (!toneInitAttempted) {
                toneInitAttempted = true
                toneGenerator = runCatching {
                    ToneGenerator(AudioManager.STREAM_DTMF, 55)
                }.getOrNull()
            }
            runCatching { toneGenerator?.startTone(tone, 90) }
        }
    }

    override fun onCleared() {
        val tg = toneGenerator
        toneGenerator = null
        runCatching { tg?.release() }
        super.onCleared()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val app = context.applicationContext as RealCallerApp
            val c = app.container
            return KeypadViewModel(
                appContext = app,
                contactsRepository = c.contactsRepository,
                dualSimRepository = c.dualSimRepository,
                speedDialRepository = c.speedDialRepository,
                preferencesRepository = c.preferencesRepository
            ) as T
        }
    }
}
