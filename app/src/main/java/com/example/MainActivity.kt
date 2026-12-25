package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.UserPreferences
import com.example.ui.navigation.RealCallerNavHost
import com.example.ui.theme.RealCallerTheme

class MainActivity : ComponentActivity() {

    private var incomingDialNumber by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDialIntent(intent)

        val app = application as RealCallerApp
        val prefsFlow = app.container.preferencesRepository.preferences

        setContent {
            val prefs by prefsFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
            RealCallerTheme(
                themeMode = prefs.themeMode,
                oledDarkMode = prefs.oledDarkMode,
                accentColorArgb = prefs.accentColorArgb
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    RealCallerNavHost(
                        incomingDialNumber = incomingDialNumber,
                        onClearIncomingDialNumber = { incomingDialNumber = null },
                        callManager = app.container.callManager
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDialIntent(intent)
    }

    private fun handleDialIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val data = intent.data
        if ((action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) &&
            data?.scheme == "tel"
        ) {
            val number = data.schemeSpecificPart?.trim()
            if (!number.isNullOrBlank()) {
                incomingDialNumber = number
            }
        }
    }
}
