package com.example.ui.screens.speeddial

import android.content.Context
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

data class SpeedDialUiState(
    val slotsByDigit: Map<Int, SpeedDialSlotEntity> = emptyMap(),
    val contacts: List<ContactSummary> = emptyList(),
    val hasContactsPermission: Boolean = false,
    val searchQuery: String = "",
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val pendingSimPromptNumber: String? = null,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class SpeedDialViewModel(
    private val appContext: Context,
    private val speedDialRepository: SpeedDialRepository,
    private val contactsRepository: ContactsRepository,
    private val dualSimRepository: DualSimRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)
    private val searchQuery = MutableStateFlow("")
    private val pendingSimPromptNumber = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val contactsFlow = refreshTrigger.flatMapLatest {
        contactsRepository.observeContactsChanges().map {
            contactsRepository.getAllContacts() to dualSimRepository.getActiveSimAccounts()
        }
    }.flowOn(Dispatchers.IO)

    val uiState: StateFlow<SpeedDialUiState> = combine(
        speedDialRepository.slots,
        contactsFlow,
        preferencesRepository.preferences,
        searchQuery,
        pendingSimPromptNumber,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val slots = values[0] as List<SpeedDialSlotEntity>
        @Suppress("UNCHECKED_CAST")
        val contactsAndSims = values[1] as Pair<List<ContactSummary>, List<SimAccountInfo>>
        val prefs = values[2] as UserPreferences
        val query = values[3] as String
        val simNumber = values[4] as String?
        val msg = values[5] as String?

        val allContacts = contactsAndSims.first.filter { it.phones.isNotEmpty() }
        val filteredContacts = if (query.isBlank()) {
            allContacts
        } else {
            allContacts.filter { contact ->
                PhoneNumberHelper.matchesDialQuery(
                    displayName = contact.displayName,
                    phoneNumbers = contact.phones.map { it.number },
                    queryDigitsOrText = query
                )
            }
        }

        SpeedDialUiState(
            slotsByDigit = slots.associateBy { it.digit },
            contacts = filteredContacts,
            hasContactsPermission = contactsRepository.hasReadPermission(),
            searchQuery = query,
            simAccounts = contactsAndSims.second,
            preferences = prefs,
            pendingSimPromptNumber = simNumber,
            statusMessage = msg
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SpeedDialUiState(
                hasContactsPermission = contactsRepository.hasReadPermission()
            )
        )

    fun refresh() {
        refreshTrigger.update { it + 1 }
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun assignContact(digit: Int, contact: ContactSummary, phoneNumber: String) {
        viewModelScope.launch {
            speedDialRepository.assignContact(digit, contact, phoneNumber)
            statusMessage.value = "Assigned ${contact.displayName} to key $digit"
        }
    }

    fun assignCustomNumber(digit: Int, label: String, phoneNumber: String) {
        viewModelScope.launch {
            speedDialRepository.assignCustomNumber(digit, label, phoneNumber)
            statusMessage.value = "Assigned speed dial key $digit"
        }
    }

    fun clearDigit(digit: Int) {
        viewModelScope.launch {
            speedDialRepository.clearDigit(digit)
            statusMessage.value = "Cleared speed dial key $digit"
        }
    }

    fun callNumber(number: String, explicitSim: SimAccountInfo? = null) {
        val state = uiState.value
        val sims = state.simAccounts
        val chosenHandle: PhoneAccountHandle? = when {
            explicitSim != null -> explicitSim.phoneAccountHandle
            sims.size > 1 && state.preferences.askSimEveryCall -> {
                pendingSimPromptNumber.value = number
                return
            }
            sims.size > 1 && !state.preferences.preferredSimAccountId.isNullOrBlank() -> {
                sims.firstOrNull { it.accountId == state.preferences.preferredSimAccountId }?.phoneAccountHandle
            }
            else -> null
        }

        when (val result = RoleAndPermissionHelper.placeRealCall(appContext, number, chosenHandle)) {
            PlaceCallResult.Success -> Unit
            PlaceCallResult.MissingCallPermission ->
                statusMessage.value = "Phone call permission is required"
            PlaceCallResult.NoTelephonyHardware ->
                statusMessage.value = "Cellular calling unavailable on this device"
            PlaceCallResult.AirplaneModeActive ->
                statusMessage.value = "Turn off Airplane Mode to place a call"
            PlaceCallResult.InvalidNumber ->
                statusMessage.value = "Invalid phone number"
            is PlaceCallResult.Failure ->
                statusMessage.value = result.message
        }
    }

    fun confirmSimForPendingCall(sim: SimAccountInfo) {
        val num = pendingSimPromptNumber.value ?: return
        pendingSimPromptNumber.value = null
        callNumber(num, explicitSim = sim)
    }

    fun dismissSimPrompt() {
        pendingSimPromptNumber.value = null
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val app = context.applicationContext as RealCallerApp
            val c = app.container
            return SpeedDialViewModel(
                appContext = app,
                speedDialRepository = c.speedDialRepository,
                contactsRepository = c.contactsRepository,
                dualSimRepository = c.dualSimRepository,
                preferencesRepository = c.preferencesRepository
            ) as T
        }
    }
}
