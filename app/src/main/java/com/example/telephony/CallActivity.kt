package com.example.telephony

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.MainActivity
import com.example.ui.screens.call.ActiveCallScreen
import com.example.ui.screens.call.CallScreenViewModel
import com.example.ui.screens.call.IncomingCallScreen
import com.example.ui.theme.RealCallerTheme
import kotlinx.coroutines.delay

class CallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenBehavior()
        enableEdgeToEdge()

        setContent {
            val vm: CallScreenViewModel = viewModel(factory = CallScreenViewModel.Factory(this))
            val state by vm.uiState.collectAsStateWithLifecycle()
            val primary = state.snapshot.primaryCall

            LaunchedEffect(state.snapshot.calls, primary?.state) {
                if (state.snapshot.calls.isEmpty() || (primary != null && primary.state.isTerminal)) {
                    delay(850L)
                    if (!vm.uiState.value.snapshot.hasLiveCall) {
                        finish()
                    }
                }
            }

            RealCallerTheme(
                themeMode = state.preferences.themeMode,
                oledDarkMode = state.preferences.oledDarkMode,
                accentColorArgb = state.preferences.accentColorArgb,
                forceDarkSystemBars = true
            ) {
                when {
                    primary == null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Call ended", color = Color.Gray)
                        }
                    }
                    primary.state == CallLifecycleState.RINGING -> {
                        IncomingCallScreen(
                            call = primary,
                            quickReplies = state.quickReplies,
                            oledDarkMode = state.preferences.oledDarkMode,
                            onAnswer = {
                                dismissKeyguardIfNeeded()
                                vm.answerCall(primary.callId)
                            },
                            onDecline = { vm.declineCall(primary.callId) },
                            onDeclineWithSms = { msg -> vm.declineWithSms(primary.callId, msg) }
                        )
                    }
                    else -> {
                        ActiveCallScreen(
                            snapshot = state.snapshot,
                            primaryCall = primary,
                            oledDarkMode = state.preferences.oledDarkMode,
                            onToggleMute = { vm.toggleMute() },
                            onToggleSpeaker = { vm.toggleSpeakerQuick() },
                            onSelectAudioEndpoint = { vm.selectAudioEndpoint(it) },
                            onToggleHold = { vm.toggleHold(primary.callId) },
                            onPlayDtmf = { digit -> vm.playDtmf(digit, primary.callId) },
                            onAddCall = {
                                val dialIntent = Intent(this@CallActivity, MainActivity::class.java).apply {
                                    action = Intent.ACTION_DIAL
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                }
                                startActivity(dialIntent)
                            },
                            onSwapCalls = { vm.swapCalls() },
                            onMergeCalls = { vm.mergeCalls() },
                            onEndCall = { vm.endCall(primary.callId) },
                            onClearFeedback = { vm.clearFeedback() }
                        )
                    }
                }
            }
        }
    }

    private fun configureLockScreenBehavior() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun dismissKeyguardIfNeeded() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, null)
        }
    }
}
