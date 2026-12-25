package com.example.ui.screens.call

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.RealCallerApp
import com.example.data.local.PreferencesRepository
import com.example.data.local.QuickReplyDao
import com.example.data.local.QuickReplyEntity
import com.example.data.local.UserPreferences
import com.example.telephony.AudioEndpointOption
import com.example.telephony.CallManager
import com.example.telephony.CallUiSnapshot
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class CallScreenUiState(
    val snapshot: CallUiSnapshot = CallUiSnapshot(),
    val quickReplies: List<QuickReplyEntity> = emptyList(),
    val preferences: UserPreferences = UserPreferences()
)

class CallScreenViewModel(
    private val callManager: CallManager,
    quickReplyDao: QuickReplyDao,
    preferencesRepository: PreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<CallScreenUiState> = combine(
        callManager.snapshot,
        quickReplyDao.observeAll(),
        preferencesRepository.preferences
    ) { snapshot, replies, prefs ->
        CallScreenUiState(
            snapshot = snapshot,
            quickReplies = replies,
            preferences = prefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CallScreenUiState(snapshot = callManager.snapshot.value)
    )

    fun answerCall(callId: String? = null) = callManager.answerCall(callId)
    fun declineCall(callId: String? = null) = callManager.declineCall(callId)
    fun declineWithSms(callId: String? = null, message: String) =
        callManager.declineWithSms(callId, message)

    fun endCall(callId: String? = null) = callManager.endCall(callId)
    fun toggleHold(callId: String? = null) = callManager.toggleHold(callId)
    fun toggleMute() = callManager.toggleMute()
    fun toggleSpeakerQuick() = callManager.toggleSpeakerQuick()
    fun selectAudioEndpoint(option: AudioEndpointOption) = callManager.selectAudioEndpoint(option)
    fun playDtmf(digit: Char, callId: String? = null) = callManager.playDtmf(digit, callId)
    fun mergeCalls() = callManager.mergeActiveCalls()
    fun swapCalls() = callManager.swapCalls()
    fun clearFeedback() = callManager.clearFeedback()

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val app = context.applicationContext as RealCallerApp
            val c = app.container
            return CallScreenViewModel(
                callManager = c.callManager,
                quickReplyDao = c.database.quickReplyDao(),
                preferencesRepository = c.preferencesRepository
            ) as T
        }
    }
}
