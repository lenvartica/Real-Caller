package com.example.ui.screens.keypad

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.ErrorBanner
import com.example.ui.components.RealCallerHeaderBar
import com.example.ui.components.SimNumberIcon
import com.example.ui.components.SimPickerDialog
import com.example.ui.components.WifiCallBadge
import com.example.ui.theme.CallGreen
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MonoFontFamily

data class DialKeySpec(
    val digit: Char,
    val letters: String,
    val longPressDigit: Char? = null
)

private val DIAL_ROWS = listOf(
    listOf(
        DialKeySpec('1', "∞"),
        DialKeySpec('2', "ABC"),
        DialKeySpec('3', "DEF")
    ),
    listOf(
        DialKeySpec('4', "GHI"),
        DialKeySpec('5', "JKL"),
        DialKeySpec('6', "MNO")
    ),
    listOf(
        DialKeySpec('7', "PQRS"),
        DialKeySpec('8', "TUV"),
        DialKeySpec('9', "WXYZ")
    ),
    listOf(
        DialKeySpec('*', ""),
        DialKeySpec('0', "+", longPressDigit = '+'),
        DialKeySpec('#', "")
    )
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadScreen(
    initialNumber: String?,
    onConsumeInitialNumber: () -> Unit,
    onMenuClick: () -> Unit,
    onOpenSpeedDial: () -> Unit,
    onAddContactWithNumber: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KeypadViewModel = viewModel(factory = KeypadViewModel.Factory(LocalContext.current))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val callPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        viewModel.refresh()
        if (grants[Manifest.permission.CALL_PHONE] == true && state.rawDigits.isNotBlank()) {
            viewModel.placeCall()
        }
    }

    LaunchedEffect(initialNumber) {
        if (!initialNumber.isNullOrBlank()) {
            viewModel.setInitialNumber(initialNumber)
            onConsumeInitialNumber()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(state.unassignedSpeedDialHintDigit) {
        val digit = state.unassignedSpeedDialHintDigit
        if (digit != null) {
            val res = snackbarHostState.showSnackbar(
                message = "No speed dial set for key $digit",
                actionLabel = "Configure",
                duration = SnackbarDuration.Short
            )
            viewModel.clearUnassignedSpeedDialHint()
            if (res == SnackbarResult.ActionPerformed) {
                onOpenSpeedDial()
            }
        }
    }

    if (state.pendingSimPromptNumber != null && state.simAccounts.size > 1) {
        SimPickerDialog(
            simAccounts = state.simAccounts,
            targetNumber = state.pendingSimPromptNumber!!,
            onSelectSim = { viewModel.confirmSimAndCall(it) },
            onDismiss = { viewModel.dismissSimPrompt() }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            RealCallerHeaderBar(
                title = "Keypad",
                subtitle = if (state.speedDialSlots.isNotEmpty()) {
                    "${state.speedDialSlots.size} speed dial"
                } else null,
                onMenuClick = onMenuClick,
                trailingAction = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.environmentStatus?.isWifiConnected == true) {
                            WifiCallBadge(modifier = Modifier.padding(end = 4.dp))
                        }
                        IconButton(
                            onClick = onOpenSpeedDial,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("keypad_speed_dial_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = "Configure speed dial",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )

            state.environmentStatus?.let { env ->
                if (env.isAirplaneModeOn && !env.isWifiConnected) {
                    ErrorBanner(message = "Airplane Mode is active — connect Wi-Fi or turn off to call.")
                } else if (!env.hasTelephonyHardware) {
                    ErrorBanner(message = "Telephony hardware unavailable on this device.")
                }
            }

            // Live contact matches while typing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                if (state.matchedContacts.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.matchedContacts, key = { it.id }) { contact ->
                            val primary = contact.primaryNumber.orEmpty()
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (primary.isNotBlank()) {
                                            viewModel.setInitialNumber(primary)
                                        }
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ContactAvatar(
                                        name = contact.displayName,
                                        photoUri = contact.photoUri,
                                        size = 40.dp,
                                        isFavorite = contact.starred
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = contact.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = primary,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = MonoFontFamily
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (primary.isNotBlank()) {
                                                viewModel.setInitialNumber(primary)
                                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                                    viewModel.placeCall()
                                                } else {
                                                    callPermLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.CALL_PHONE,
                                                            Manifest.permission.READ_PHONE_STATE
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Call,
                                            contentDescription = "Call ${contact.displayName}",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (state.rawDigits.isNotBlank()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        TextButton(
                            onClick = { onAddContactWithNumber(state.rawDigits) },
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create new contact")
                        }
                    }
                }
            }

            // Number display + Paste + Backspace
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val clipText = clipboard.getText()?.text.orEmpty()
                            viewModel.pasteNumber(clipText)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("keypad_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = "Paste phone number",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = state.formattedDigits.ifEmpty { "Enter number" },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = if (state.formattedDigits.isEmpty()) DisplayFontFamily else MonoFontFamily,
                            fontSize = if (state.formattedDigits.length > 14) 22.sp else 28.sp
                        ),
                        color = if (state.formattedDigits.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("keypad_number_display")
                    )

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                enabled = state.rawDigits.isNotEmpty(),
                                onClick = {
                                    if (state.preferences.dialpadHapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    viewModel.deleteLastDigit()
                                },
                                onLongClick = {
                                    if (state.preferences.dialpadHapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    viewModel.clearAllDigits()
                                }
                            )
                            .semantics { contentDescription = "Delete digit, long press to clear" }
                            .testTag("keypad_delete_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = "Delete",
                            tint = if (state.rawDigits.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Dial pad grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DIAL_ROWS.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                    ) {
                        row.forEach { key ->
                            val digitInt = key.digit.digitToIntOrNull()
                            val speedDialSlot = if (digitInt != null && digitInt in 2..9) {
                                state.speedDialSlots[digitInt]
                            } else null

                            val longClickAction: (() -> Unit)? = when {
                                key.longPressDigit != null -> {
                                    {
                                        if (state.preferences.dialpadHapticsEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        viewModel.appendDigit(key.longPressDigit)
                                    }
                                }
                                digitInt == 1 -> {
                                    {
                                        if (state.preferences.dialpadHapticsEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                            viewModel.callVoicemail()
                                        } else {
                                            callPermLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.CALL_PHONE,
                                                    Manifest.permission.READ_PHONE_STATE
                                                )
                                            )
                                        }
                                    }
                                }
                                digitInt != null && digitInt in 2..9 -> {
                                    {
                                        if (state.preferences.dialpadHapticsEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                            viewModel.triggerSpeedDial(digitInt)
                                        } else {
                                            callPermLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.CALL_PHONE,
                                                    Manifest.permission.READ_PHONE_STATE
                                                )
                                            )
                                        }
                                    }
                                }
                                else -> null
                            }

                            DialPadKeyButton(
                                spec = key,
                                speedDialName = speedDialSlot?.contactName,
                                onClick = {
                                    if (state.preferences.dialpadHapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    viewModel.appendDigit(key.digit)
                                },
                                onLongClick = longClickAction,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Call Button Row: direct SIM 1 & SIM 2 buttons on dual-SIM phones, single Call button otherwise
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (state.simAccounts.size >= 2) {
                    state.simAccounts.take(2).forEachIndexed { idx, sim ->
                        val simNumber = (sim.slotIndex + 1).coerceAtLeast(idx + 1)
                        val buttonColor = if (idx == 0) ElectricBlue else CallGreen
                        if (idx > 0) {
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Surface(
                            onClick = {
                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                    viewModel.selectSim(sim)
                                    viewModel.placeCall(explicitSim = sim)
                                } else {
                                    callPermLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.CALL_PHONE,
                                            Manifest.permission.READ_PHONE_STATE
                                        )
                                    )
                                }
                            },
                            shape = RoundedCornerShape(30.dp),
                            color = buttonColor,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(60.dp)
                                .weight(1f)
                                .semantics {
                                    contentDescription = "Call using SIM $simNumber (${sim.carrierName})"
                                }
                                .testTag("keypad_call_sim_$simNumber")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                SimNumberIcon(
                                    slotNumber = simNumber,
                                    iconTint = Color.White,
                                    numberColor = buttonColor,
                                    size = 26.dp
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = {
                            if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                viewModel.placeCall()
                            } else {
                                callPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CALL_PHONE,
                                        Manifest.permission.READ_PHONE_STATE
                                    )
                                )
                            }
                        },
                        shape = CircleShape,
                        color = CallGreen,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(68.dp)
                            .testTag("keypad_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = "Place call",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                if (state.rawDigits.isNotBlank()) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Surface(
                        onClick = {
                            if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                viewModel.placeCall(videoCall = true)
                            } else {
                                callPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CALL_PHONE,
                                        Manifest.permission.READ_PHONE_STATE
                                    )
                                )
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("keypad_video_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Videocam,
                                contentDescription = "Video call",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialPadKeyButton(
    spec: DialKeySpec,
    speedDialName: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("dial_key_${spec.digit}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!speedDialName.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = 9.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = spec.digit.toString(),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 24.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val subText = speedDialName?.take(8) ?: spec.letters
                if (subText.isNotEmpty()) {
                    Text(
                        text = subText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = if (speedDialName != null) 0.sp else 1.2.sp,
                            fontSize = 10.sp
                        ),
                        color = if (speedDialName != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
