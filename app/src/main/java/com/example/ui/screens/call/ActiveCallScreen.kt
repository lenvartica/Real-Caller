package com.example.ui.screens.call

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.telephony.ActiveCallInfo
import com.example.telephony.AudioEndpointOption
import com.example.telephony.AudioRouteType
import com.example.telephony.CallLifecycleState
import com.example.telephony.CallUiSnapshot
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.WifiCallBadge
import com.example.ui.theme.CallAmber
import com.example.ui.theme.CallRed
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveCallScreen(
    snapshot: CallUiSnapshot,
    primaryCall: ActiveCallInfo,
    oledDarkMode: Boolean = false,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onSelectAudioEndpoint: (AudioEndpointOption) -> Unit,
    onToggleHold: () -> Unit,
    onPlayDtmf: (Char) -> Unit,
    onAddCall: () -> Unit,
    onSwapCalls: () -> Unit,
    onMergeCalls: () -> Unit,
    onEndCall: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showDtmfKeypad by remember { mutableStateOf(false) }
    var dtmfBuffer by remember { mutableStateOf("") }
    var showAudioSheet by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableLongStateOf(0L) }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showAudioSheet = true
        }
    }

    LaunchedEffect(primaryCall.connectTimeMillis, primaryCall.state) {
        if (primaryCall.state == CallLifecycleState.ACTIVE && primaryCall.connectTimeMillis > 0L) {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - primaryCall.connectTimeMillis) / 1000L)
                    .coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSeconds = 0L
        }
    }

    LaunchedEffect(snapshot.lastActionFeedback) {
        val msg = snapshot.lastActionFeedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Audio output",
                    style = MaterialTheme.typography.titleLarge
                )
                val endpoints = snapshot.availableAudioEndpoints
                if (endpoints.isEmpty()) {
                    Text(
                        text = "Only default phone audio is currently available.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    endpoints.forEach { option ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showAudioSheet = false
                                    onSelectAudioEndpoint(option)
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (option.isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (option.routeType) {
                                        AudioRouteType.SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp
                                        AudioRouteType.BLUETOOTH -> Icons.Filled.BluetoothAudio
                                        AudioRouteType.WIRED_HEADSET -> Icons.Filled.Headset
                                        else -> Icons.Filled.PhoneInTalk
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = option.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                if (option.isActive) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    !RoleAndPermissionHelper.hasBluetoothConnectPermission(context)
                ) {
                    TextButton(
                        onClick = {
                            btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    ) {
                        Text("Allow Bluetooth audio routing")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        val accentColor = MaterialTheme.colorScheme.primary
        val accentLightTint = lerp(accentColor, Color.White, 0.55f)
        val bgColors = if (oledDarkMode) {
            listOf(
                Color.Black,
                Color(0xFF040609),
                Color(0xFF090C12)
            )
        } else {
            listOf(
                Color(0xFF0F172A),
                Color(0xFF111827),
                Color(0xFF151C28)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(colors = bgColors))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (primaryCall.isWifiCall) {
                        WifiCallBadge()
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (primaryCall.isHdAudio) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "HD",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (!primaryCall.simLabel.isNullOrBlank()) {
                        val slotNum = primaryCall.simLabel.filter { it.isDigit() }.toIntOrNull() ?: 1
                        com.example.ui.components.SimBadge(slotNumber = slotNum)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Icon(
                        imageVector = Icons.Filled.SignalCellularAlt,
                        contentDescription = "Cellular signal",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Secondary call banner when multiple calls exist
                snapshot.secondaryCall?.let { secondary ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 10.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = secondary.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = secondary.state.displayLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CallAmber
                                )
                            }
                            TextButton(onClick = onSwapCalls) {
                                Icon(Icons.Filled.SwapCalls, contentDescription = null, tint = accentLightTint)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Swap", color = accentLightTint)
                            }
                            if (primaryCall.capabilities.canMerge) {
                                TextButton(onClick = onMergeCalls) {
                                    Icon(Icons.Filled.Merge, contentDescription = null, tint = accentLightTint)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Merge", color = accentLightTint)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(106.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                    ContactAvatar(
                        name = primaryCall.displayName,
                        photoUri = primaryCall.photoUri,
                        size = 92.dp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = primaryCall.displayName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                if (primaryCall.callerName != null && primaryCall.formattedNumber.isNotBlank()) {
                    Text(
                        text = primaryCall.formattedNumber,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                        color = Color(0xFFCBD5E1)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                val statusText = when {
                    primaryCall.state == CallLifecycleState.ACTIVE && primaryCall.connectTimeMillis > 0L ->
                        formatElapsedTimer(elapsedSeconds)
                    primaryCall.state == CallLifecycleState.DISCONNECTED && !primaryCall.disconnectReason.isNullOrBlank() ->
                        "${primaryCall.state.displayLabel} · ${primaryCall.disconnectReason}"
                    else -> primaryCall.state.displayLabel
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (primaryCall.state == CallLifecycleState.HOLDING) {
                        CallAmber.copy(alpha = 0.22f)
                    } else {
                        accentColor.copy(alpha = 0.24f)
                    }
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = if (primaryCall.state == CallLifecycleState.HOLDING) CallAmber else accentLightTint,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Expandable DTMF Keypad
                AnimatedVisibility(visible = showDtmfKeypad) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (dtmfBuffer.isNotEmpty()) {
                            Text(
                                text = dtmfBuffer,
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                                color = Color.White,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        val rows = listOf(
                            listOf('1', '2', '3'),
                            listOf('4', '5', '6'),
                            listOf('7', '8', '9'),
                            listOf('*', '0', '#')
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)
                                ) {
                                    row.forEach { digit ->
                                        Surface(
                                            onClick = {
                                                dtmfBuffer += digit
                                                onPlayDtmf(digit)
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color.White.copy(alpha = 0.1f),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(52.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = digit.toString(),
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Unsupported capability explanation notice if user inspects disabled control
                var capabilityHint by remember { mutableStateOf<String?>(null) }
                if (!capabilityHint.isNullOrBlank()) {
                    Text(
                        text = capabilityHint!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = CallAmber,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                // In-call controls grid (2 rows x 3 cols)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        InCallControlTile(
                            icon = if (snapshot.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (snapshot.isMuted) "Muted" else "Mute",
                            active = snapshot.isMuted,
                            enabled = primaryCall.capabilities.canMute,
                            onClick = onToggleMute,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_mute_button")
                        )
                        InCallControlTile(
                            icon = Icons.Filled.Dialpad,
                            label = "Keypad",
                            active = showDtmfKeypad,
                            enabled = true,
                            onClick = { showDtmfKeypad = !showDtmfKeypad },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_keypad_button")
                        )
                        InCallControlTile(
                            icon = when (snapshot.activeAudioRoute) {
                                AudioRouteType.BLUETOOTH -> Icons.Filled.BluetoothAudio
                                AudioRouteType.WIRED_HEADSET -> Icons.Filled.Headset
                                else -> Icons.AutoMirrored.Filled.VolumeUp
                            },
                            label = if (snapshot.activeAudioRoute == AudioRouteType.SPEAKER) "Speaker on" else "Speaker",
                            active = snapshot.activeAudioRoute == AudioRouteType.SPEAKER,
                            enabled = true,
                            onClick = onToggleSpeaker,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_speaker_button")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val isOnHold = primaryCall.state == CallLifecycleState.HOLDING
                        InCallControlTile(
                            icon = if (isOnHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            label = if (isOnHold) "Resume" else "Hold",
                            active = isOnHold,
                            enabled = primaryCall.capabilities.canHold,
                            disabledReason = primaryCall.capabilities.holdUnsupportedReason,
                            onDisabledClick = { capabilityHint = primaryCall.capabilities.holdUnsupportedReason },
                            onClick = onToggleHold,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_hold_button")
                        )
                        InCallControlTile(
                            icon = Icons.Filled.AddIcCall,
                            label = "Add call",
                            active = false,
                            enabled = primaryCall.capabilities.canAddCall,
                            disabledReason = primaryCall.capabilities.addCallUnsupportedReason,
                            onDisabledClick = { capabilityHint = primaryCall.capabilities.addCallUnsupportedReason },
                            onClick = onAddCall,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_add_call_button")
                        )
                        InCallControlTile(
                            icon = if (snapshot.activeAudioRoute == AudioRouteType.BLUETOOTH) {
                                Icons.Filled.BluetoothAudio
                            } else {
                                Icons.Filled.MoreHoriz
                            },
                            label = if (snapshot.activeAudioRoute == AudioRouteType.BLUETOOTH) {
                                "Bluetooth"
                            } else {
                                "Audio"
                            },
                            active = snapshot.activeAudioRoute == AudioRouteType.BLUETOOTH,
                            enabled = true,
                            onClick = { showAudioSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("incall_audio_route_button")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Surface(
                    onClick = onEndCall,
                    shape = CircleShape,
                    color = CallRed,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .size(76.dp)
                        .testTag("incall_end_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = "End call",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun InCallControlTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    disabledReason: String? = null,
    onDisabledClick: (() -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.primary
    val circleBg = when {
        !enabled -> Color.White.copy(alpha = 0.05f)
        active -> accent
        else -> Color.White.copy(alpha = 0.14f)
    }
    val contentColor = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        active -> if (accent.luminance() > 0.52f) Color(0xFF0F172A) else Color.White
        else -> Color.White
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (enabled) onClick() else onDisabledClick?.invoke()
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(58.dp),
            shape = CircleShape,
            color = circleBg,
            border = BorderStroke(
                1.dp,
                if (active) accent else Color.White.copy(alpha = 0.14f)
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = disabledReason ?: label,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (enabled) Color(0xFFE2E8F0) else Color.White.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatElapsedTimer(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}
