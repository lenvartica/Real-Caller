package com.example.ui.screens.contacts

import android.content.Context
import android.telecom.PhoneAccountHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.RealCallerApp
import com.example.data.blocked.BlockedNumbersRepository
import com.example.data.calllog.CallLogEntry
import com.example.data.calllog.CallLogRepository
import com.example.data.contacts.ContactDraft
import com.example.data.contacts.ContactSummary
import com.example.data.contacts.ContactsRepository
import com.example.data.local.ContactSortOrder
import com.example.data.local.PreferencesRepository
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

data class ContactSection(
    val letter: Char,
    val contacts: List<ContactSummary>
)

data class ContactsUiState(
    val isLoading: Boolean = true,
    val hasReadPermission: Boolean = false,
    val hasWritePermission: Boolean = false,
    val searchQuery: String = "",
    val favorites: List<ContactSummary> = emptyList(),
    val sections: List<ContactSection> = emptyList(),
    val allContacts: List<ContactSummary> = emptyList(),
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val pendingSimPromptNumber: String? = null,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ContactsViewModel(
    private val appContext: Context,
    private val contactsRepository: ContactsRepository,
    private val callLogRepository: CallLogRepository,
    private val dualSimRepository: DualSimRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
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

    val uiState: StateFlow<ContactsUiState> = combine(
        contactsFlow,
        preferencesRepository.preferences,
        searchQuery,
        pendingSimPromptNumber,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val contactsAndSims = values[0] as Pair<List<ContactSummary>, List<SimAccountInfo>>
        val prefs = values[1] as UserPreferences
        val query = values[2] as String
        val simNumber = values[3] as String?
        val msg = values[4] as String?

        val rawContacts = contactsAndSims.first
        val sims = contactsAndSims.second
        val byLastName = prefs.contactSortOrder == ContactSortOrder.LAST_NAME

        val sorted = rawContacts.sortedBy { it.sortKey(byLastName) }
        val filtered = if (query.isBlank()) {
            sorted
        } else {
            sorted.filter { contact ->
                PhoneNumberHelper.matchesDialQuery(
                    displayName = contact.displayName,
                    phoneNumbers = contact.phones.map { it.number },
                    queryDigitsOrText = query
                ) || (contact.email?.contains(query, ignoreCase = true) == true)
            }
        }

        val sections = filtered
            .groupBy { it.sectionLetter(byLastName) }
            .entries
            .sortedWith { a, b ->
                when {
                    a.key == '#' && b.key != '#' -> 1
                    a.key != '#' && b.key == '#' -> -1
                    else -> a.key.compareTo(b.key)
                }
            }
            .map { ContactSection(it.key, it.value) }

        ContactsUiState(
            isLoading = false,
            hasReadPermission = contactsRepository.hasReadPermission(),
            hasWritePermission = contactsRepository.hasWritePermission(),
            searchQuery = query,
            favorites = if (query.isBlank()) sorted.filter { it.starred } else emptyList(),
            sections = sections,
            allContacts = sorted,
            simAccounts = sims,
            preferences = prefs,
            pendingSimPromptNumber = simNumber,
            statusMessage = msg
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ContactsUiState(
                isLoading = true,
                hasReadPermission = contactsRepository.hasReadPermission(),
                hasWritePermission = contactsRepository.hasWritePermission()
            )
        )

    fun refresh(forceReload: Boolean = false) {
        if (forceReload) contactsRepository.invalidateCache()
        refreshTrigger.update { it + 1 }
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun toggleFavorite(contact: ContactSummary) {
        viewModelScope.launch {
            val ok = contactsRepository.setStarred(contact.id, !contact.starred)
            if (ok) {
                refresh(forceReload = true)
            } else {
                statusMessage.value = "Write Contacts permission needed to update favorites"
            }
        }
    }

    fun setContactRingtone(contactId: Long, ringtoneUri: String?) {
        viewModelScope.launch {
            val ok = contactsRepository.setCustomRingtone(contactId, ringtoneUri)
            if (ok) {
                val title = RoleAndPermissionHelper.resolveRingtoneTitle(appContext, ringtoneUri)
                statusMessage.value = "Ringtone set to $title"
                refresh(forceReload = true)
            } else {
                statusMessage.value = "Write Contacts permission needed to set ringtone"
            }
        }
    }

    fun saveContact(draft: ContactDraft, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            contactsRepository.saveContact(draft)
                .onSuccess { id ->
                    statusMessage.value = if (draft.contactId == null) "Contact saved" else "Contact updated"
                    refresh(forceReload = true)
                    onSaved?.invoke(id)
                }
                .onFailure { err ->
                    statusMessage.value = err.localizedMessage ?: "Failed to save contact"
                }
        }
    }

    fun deleteContact(contactId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val ok = contactsRepository.deleteContact(contactId)
            if (ok) {
                statusMessage.value = "Contact deleted"
                refresh(forceReload = true)
                onDeleted()
            } else {
                statusMessage.value = "Unable to delete contact (check Write Contacts permission)"
            }
        }
    }

    fun blockNumber(number: String, name: String?) {
        viewModelScope.launch {
            blockedNumbersRepository.blockNumber(number, name)
                .onSuccess { statusMessage.value = "$number blocked" }
                .onFailure { statusMessage.value = it.localizedMessage ?: "Unable to block number" }
        }
    }

    suspend fun loadCallsForContact(contact: ContactSummary): List<CallLogEntry> {
        val allCalls = callLogRepository.getRecentCalls(limit = 500)
        val keys = contact.phones.map { PhoneNumberHelper.fastMatchKey(it.number) }.toHashSet()
        return allCalls.filter { entry ->
            PhoneNumberHelper.fastMatchKey(entry.number) in keys
        }
    }

    fun placeCall(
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
                statusMessage.value = "Phone call permission is required"
            PlaceCallResult.NoTelephonyHardware ->
                statusMessage.value = "Cellular calling unavailable on this device"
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
        placeCall(num, explicitSim = sim)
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
            return ContactsViewModel(
                appContext = app,
                contactsRepository = c.contactsRepository,
                callLogRepository = c.callLogRepository,
                dualSimRepository = c.dualSimRepository,
                blockedNumbersRepository = c.blockedNumbersRepository,
                preferencesRepository = c.preferencesRepository
            ) as T
        }
    }
}
