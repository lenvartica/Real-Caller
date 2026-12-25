package com.example.ui.screens.recents

import android.content.Context
import android.telecom.PhoneAccountHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.blocked.BlockedNumbersRepository
import com.example.data.calllog.CallDirection
import com.example.data.calllog.CallHistoryFilter
import com.example.data.calllog.CallLogEntry
import com.example.data.calllog.CallLogRepository
import com.example.data.contacts.ContactSummary
import com.example.data.contacts.ContactsRepository
import com.example.data.local.PreferencesRepository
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

data class RecentsUiState(
    val isLoading: Boolean = true,
    val hasCallLogPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val searchQuery: String = "",
    val selectedFilter: CallHistoryFilter = CallHistoryFilter.ALL,
    val favorites: List<ContactSummary> = emptyList(),
    val entries: List<CallLogEntry> = emptyList(),
    val matchingContacts: List<ContactSummary> = emptyList(),
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val environmentStatus: TelephonyEnvironmentStatus? = null,
    val preferences: UserPreferences = UserPreferences(),
    val pendingSimPromptNumber: String? = null,
    val statusMessage: String? = null,
    val totalCount: Int = 0,
    val incomingCount: Int = 0,
    val outgoingCount: Int = 0,
    val missedCount: Int = 0,
    val contactsCount: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class RecentsViewModel(
    private val appContext: Context,
    private val callLogRepository: CallLogRepository,
    private val contactsRepository: ContactsRepository,
    private val dualSimRepository: DualSimRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)
    private val searchQuery = MutableStateFlow("")
    private val selectedFilter = MutableStateFlow(CallHistoryFilter.ALL)
    private val pendingSimPromptNumber = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val rawCallsFlow = refreshTrigger.flatMapLatest {
        callLogRepository.observeCallLogChanges().map {
            val env = dualSimRepository.getEnvironmentStatus()
            val simLabelMap = dualSimRepository.buildAccountLabelMap(env.simAccounts)
            val calls = callLogRepository.getRecentCalls(limit = 1000).map { entry ->
                val label = entry.phoneAccountId?.let { simLabelMap[it] }
                if (label != null) entry.copy(simLabel = label) else entry
            }
            calls to env
        }
    }.flowOn(Dispatchers.IO)

    private val rawContactsFlow = refreshTrigger.flatMapLatest {
        contactsRepository.observeContactsChanges().map {
            contactsRepository.getAllContacts()
        }
    }.flowOn(Dispatchers.IO)

    val uiState: StateFlow<RecentsUiState> = combine(
        rawCallsFlow,
        rawContactsFlow,
        preferencesRepository.preferences,
        searchQuery,
        selectedFilter,
        pendingSimPromptNumber,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val callsAndEnv = values[0] as Pair<List<CallLogEntry>, TelephonyEnvironmentStatus>
        @Suppress("UNCHECKED_CAST")
        val contacts = values[1] as List<ContactSummary>
        val prefs = values[2] as UserPreferences
        val query = values[3] as String
        val filter = values[4] as CallHistoryFilter
        val simPromptNumber = values[5] as String?
        val message = values[6] as String?

        val calls = callsAndEnv.first
        val env = callsAndEnv.second

        // O(1) contact matching using pure-Kotlin fastMatchKey
        val contactsByNumber = HashMap<String, ContactSummary>(contacts.size * 2)
        for (contact in contacts) {
            for (phone in contact.phones) {
                val key = PhoneNumberHelper.fastMatchKey(phone.number)
                if (key.isNotEmpty() && !contactsByNumber.containsKey(key)) {
                    contactsByNumber[key] = contact
                }
            }
        }

        var incomingCount = 0
        var outgoingCount = 0
        var missedCount = 0

        val enrichedCalls = ArrayList<CallLogEntry>(calls.size)
        for (entry in calls) {
            when (entry.direction) {
                CallDirection.INCOMING -> incomingCount++
                CallDirection.OUTGOING -> outgoingCount++
                CallDirection.MISSED, CallDirection.REJECTED -> missedCount++
                else -> Unit
            }
            val key = PhoneNumberHelper.fastMatchKey(entry.number)
            val matched = if (key.isNotEmpty()) contactsByNumber[key] else null
            if (matched != null) {
                enrichedCalls.add(
                    entry.copy(
                        cachedName = entry.cachedName ?: matched.displayName,
                        photoUri = entry.photoUri ?: matched.photoUri,
                        contactId = matched.id
                    )
                )
            } else {
                enrichedCalls.add(entry)
            }
        }

        val filteredByType = when (filter) {
            CallHistoryFilter.ALL -> enrichedCalls
            CallHistoryFilter.INCOMING -> enrichedCalls.filter { it.direction == CallDirection.INCOMING }
            CallHistoryFilter.OUTGOING -> enrichedCalls.filter { it.direction == CallDirection.OUTGOING }
            CallHistoryFilter.MISSED -> enrichedCalls.filter {
                it.direction == CallDirection.MISSED || it.direction == CallDirection.REJECTED
            }
        }

        val filteredCalls = if (query.isBlank()) {
            filteredByType
        } else {
            val q = query.trim()
            filteredByType.filter { entry ->
                entry.displayTitle.contains(q, ignoreCase = true) ||
                    entry.number.contains(q, ignoreCase = true) ||
                    entry.formattedNumber.contains(q, ignoreCase = true)
            }
        }

        val finalCalls = if (prefs.groupCallsByContact && query.isBlank()) {
            val grouped = ArrayList<CallLogEntry>(filteredCalls.size)
            for (item in filteredCalls) {
                val prev = grouped.lastOrNull()
                if (prev != null &&
                    PhoneNumberHelper.fastMatchKey(prev.number) == PhoneNumberHelper.fastMatchKey(item.number) &&
                    prev.direction == item.direction
                ) {
                    grouped[grouped.lastIndex] = prev.copy(groupedCount = prev.groupedCount + 1)
                    continue
                }
                grouped.add(item)
            }
            grouped
        } else {
            filteredCalls
        }

        val matchingContacts = if (query.isBlank()) {
            emptyList()
        } else {
            contacts.asSequence()
                .filter { contact ->
                    PhoneNumberHelper.matchesDialQuery(
                        displayName = contact.displayName,
                        phoneNumbers = contact.phones.map { it.number },
                        queryDigitsOrText = query
                    )
                }
                .take(10)
                .toList()
        }

        val favorites = contacts.filter { it.starred }

        RecentsUiState(
            isLoading = false,
            hasCallLogPermission = callLogRepository.hasReadPermission(),
            hasContactsPermission = contactsRepository.hasReadPermission(),
            isDefaultDialer = RoleAndPermissionHelper.isDefaultDialer(appContext),
            searchQuery = query,
            selectedFilter = filter,
            favorites = favorites,
            entries = finalCalls,
            matchingContacts = matchingContacts,
            simAccounts = env.simAccounts,
            environmentStatus = env,
            preferences = prefs,
            pendingSimPromptNumber = simPromptNumber,
            statusMessage = message,
            totalCount = calls.size,
            incomingCount = incomingCount,
            outgoingCount = outgoingCount,
            missedCount = missedCount,
            contactsCount = contacts.size
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = RecentsUiState(
                isLoading = true,
                hasCallLogPermission = callLogRepository.hasReadPermission(),
                hasContactsPermission = contactsRepository.hasReadPermission(),
                isDefaultDialer = RoleAndPermissionHelper.isDefaultDialer(appContext)
            )
        )

    fun refresh(forceReloadData: Boolean = false) {
        if (forceReloadData) {
            callLogRepository.invalidateCache()
            contactsRepository.invalidateCache()
        }
        refreshTrigger.update { it + 1 }
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: CallHistoryFilter) {
        selectedFilter.value = filter
    }

    fun requestCall(
        number: String,
        explicitSim: SimAccountInfo? = null,
        videoCall: Boolean = false
    ) {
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

        when (val result = RoleAndPermissionHelper.placeRealCall(appContext, number, chosenHandle, videoCall)) {
            PlaceCallResult.Success -> Unit
            PlaceCallResult.MissingCallPermission ->
                statusMessage.value = "Phone call permission is required to place calls"
            PlaceCallResult.NoTelephonyHardware ->
                statusMessage.value = "This device does not support cellular voice calls"
            PlaceCallResult.AirplaneModeActive ->
                statusMessage.value = "Turn off Airplane Mode (or enable Wi-Fi Calling) to dial"
            PlaceCallResult.InvalidNumber ->
                statusMessage.value = "Invalid phone number"
            is PlaceCallResult.Failure ->
                statusMessage.value = result.message
        }
    }

    fun confirmSimForPendingCall(sim: SimAccountInfo) {
        val num = pendingSimPromptNumber.value ?: return
        pendingSimPromptNumber.value = null
        requestCall(num, explicitSim = sim)
    }

    fun dismissSimPrompt() {
        pendingSimPromptNumber.value = null
    }

    fun deleteEntry(entryId: Long) {
        viewModelScope.launch {
            val ok = callLogRepository.deleteCallEntry(entryId)
            if (ok) {
                refresh(forceReloadData = true)
            } else {
                statusMessage.value = "Unable to delete call log entry (check Call Log permission)"
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            val ok = callLogRepository.clearAllCallHistory()
            if (ok) {
                statusMessage.value = "Call history cleared"
                refresh(forceReloadData = true)
            } else {
                statusMessage.value = "Permission required to clear call history"
            }
        }
    }

    fun blockNumber(number: String, name: String?) {
        viewModelScope.launch {
            blockedNumbersRepository.blockNumber(number, name)
                .onSuccess { statusMessage.value = "$number added to blocked numbers" }
                .onFailure { statusMessage.value = it.localizedMessage ?: "Unable to block number" }
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val app = context.applicationContext as com.example.RealCallerApp
            val c = app.container
            return RecentsViewModel(
                appContext = app,
                callLogRepository = c.callLogRepository,
                contactsRepository = c.contactsRepository,
                dualSimRepository = c.dualSimRepository,
                blockedNumbersRepository = c.blockedNumbersRepository,
                preferencesRepository = c.preferencesRepository
            ) as T
        }
    }
}
