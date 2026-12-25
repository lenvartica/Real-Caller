package com.example.ui.screens.settings

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.RealCallerApp
import com.example.data.blocked.BlockedNumbersRepository
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.ContactNameFormat
import com.example.data.local.ContactSortOrder
import com.example.data.local.PreferencesRepository
import com.example.data.local.QuickReplyDao
import com.example.data.local.QuickReplyEntity
import com.example.data.local.SpeedDialRepository
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.telephony.CallNotificationManager
import com.example.telephony.DualSimRepository
import com.example.telephony.RoleAndPermissionHelper
import com.example.telephony.SimAccountInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val isDefaultDialer: Boolean = false,
    val isCallScreeningHeld: Boolean = false,
    val canUseFullScreenIntent: Boolean = true,
    val isWifiConnected: Boolean = false,
    val voicemailNumber: String? = null,
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val blockedNumbers: List<BlockedNumberEntity> = emptyList(),
    val quickReplies: List<QuickReplyEntity> = emptyList(),
    val speedDialCount: Int = 0,
    val appVersionName: String = "1.0",
    val statusMessage: String? = null
)

class SettingsViewModel(
    private val appContext: Context,
    private val preferencesRepository: PreferencesRepository,
    private val dualSimRepository: DualSimRepository,
    private val blockedNumbersRepository: BlockedNumbersRepository,
    private val quickReplyDao: QuickReplyDao,
    private val callNotificationManager: CallNotificationManager,
    speedDialRepository: SpeedDialRepository
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val appVersion: String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageInfo(
                appContext.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        }
        "${info.versionName ?: "1.0"} (${info.longVersionCode})"
    }.getOrDefault("1.0")

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferences,
        blockedNumbersRepository.blockedNumbers,
        quickReplyDao.observeAll(),
        speedDialRepository.slots,
        refreshTick,
        statusMessage
    ) { values ->
        val prefs = values[0] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val blocked = values[1] as List<BlockedNumberEntity>
        @Suppress("UNCHECKED_CAST")
        val replies = values[2] as List<QuickReplyEntity>
        @Suppress("UNCHECKED_CAST")
        val speedDials = values[3] as List<*>
        val msg = values[5] as String?
        SettingsUiState(
            preferences = prefs,
            isDefaultDialer = RoleAndPermissionHelper.isDefaultDialer(appContext),
            isCallScreeningHeld = RoleAndPermissionHelper.isCallScreeningRoleHeld(appContext),
            canUseFullScreenIntent = RoleAndPermissionHelper.canUseFullScreenIntent(appContext),
            isWifiConnected = RoleAndPermissionHelper.isWifiConnected(appContext),
            voicemailNumber = RoleAndPermissionHelper.getVoicemailNumber(appContext),
            simAccounts = dualSimRepository.getActiveSimAccounts(),
            blockedNumbers = blocked,
            quickReplies = replies,
            speedDialCount = speedDials.size,
            appVersionName = appVersion,
            statusMessage = msg
        )
    }.flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsUiState(appVersionName = appVersion)
        )

    fun refreshSystemStatus() {
        refreshTick.update { it + 1 }
        viewModelScope.launch {
            blockedNumbersRepository.syncFromSystemIfDefaultDialer()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setOledDarkMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOledDarkMode(enabled) }
    }

    fun setAccentColorArgb(argb: Long) {
        viewModelScope.launch { preferencesRepository.setAccentColorArgb(argb) }
    }

    fun setRingtone(uriString: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val title = RoleAndPermissionHelper.resolveRingtoneTitle(appContext, uriString)
            preferencesRepository.setRingtone(uriString, title)
            callNotificationManager.ensureChannelsCreated(uriString)
            statusMessage.value = "Ringtone set to $title"
        }
    }

    fun setDialpadTones(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDialpadTones(enabled) }
    }

    fun setDialpadHaptics(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDialpadHaptics(enabled) }
    }

    fun setAskSimEveryCall(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAskSimEveryCall(enabled) }
    }

    fun setPreferredSim(accountId: String?) {
        viewModelScope.launch { preferencesRepository.setPreferredSimAccountId(accountId) }
    }

    fun setContactSortOrder(order: ContactSortOrder) {
        viewModelScope.launch { preferencesRepository.setContactSortOrder(order) }
    }

    fun setContactNameFormat(format: ContactNameFormat) {
        viewModelScope.launch { preferencesRepository.setContactNameFormat(format) }
    }

    fun setGroupCallsByContact(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setGroupCallsByContact(enabled) }
    }

    fun setShowCallDuration(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowCallDurationInHistory(enabled) }
    }

    fun setIncomingVibrate(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setIncomingCallVibrate(enabled) }
    }

    fun setMissedCallNotifications(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setMissedCallNotifications(enabled) }
    }

    fun blockNumber(rawNumber: String, label: String?) {
        viewModelScope.launch {
            blockedNumbersRepository.blockNumber(rawNumber, label)
                .onSuccess { statusMessage.value = "Number blocked" }
                .onFailure { statusMessage.value = it.localizedMessage ?: "Failed to block number" }
        }
    }

    fun unblockNumber(entity: BlockedNumberEntity) {
        viewModelScope.launch {
            blockedNumbersRepository.unblockNumber(entity)
            statusMessage.value = "Unblocked ${entity.rawNumber}"
        }
    }

    fun addQuickReply(message: String) {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            quickReplyDao.insert(
                QuickReplyEntity(
                    message = trimmed,
                    sortOrder = uiState.value.quickReplies.size
                )
            )
            statusMessage.value = "Quick reply added"
        }
    }

    fun updateQuickReply(entity: QuickReplyEntity, newMessage: String) {
        val trimmed = newMessage.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            quickReplyDao.update(entity.copy(message = trimmed))
            statusMessage.value = "Quick reply updated"
        }
    }

    fun deleteQuickReply(entity: QuickReplyEntity) {
        viewModelScope.launch {
            quickReplyDao.deleteById(entity.id)
            statusMessage.value = "Quick reply removed"
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val app = context.applicationContext as RealCallerApp
            val c = app.container
            return SettingsViewModel(
                appContext = app,
                preferencesRepository = c.preferencesRepository,
                dualSimRepository = c.dualSimRepository,
                blockedNumbersRepository = c.blockedNumbersRepository,
                quickReplyDao = c.database.quickReplyDao(),
                callNotificationManager = c.callNotificationManager,
                speedDialRepository = c.speedDialRepository
            ) as T
        }
    }
}
