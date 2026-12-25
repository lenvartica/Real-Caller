package com.example.ui.screens.settings

import android.app.Activity
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsPhone
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiCalling3
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.ContactNameFormat
import com.example.data.local.ContactSortOrder
import com.example.data.local.ThemeMode
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.theme.ACCENT_COLOR_PRESETS
import com.example.ui.theme.CallAmber
import com.example.ui.theme.CallGreen
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onOpenQuickReplies: () -> Unit,
    onOpenSpeedDial: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(LocalContext.current))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showCustomColorDialog by remember { mutableStateOf(false) }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemStatus()
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            viewModel.setRingtone(pickedUri?.toString())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (showCustomColorDialog) {
        CustomAccentColorDialog(
            initialArgb = state.preferences.accentColorArgb,
            onDismiss = { showCustomColorDialog = false },
            onApply = { newArgb ->
                viewModel.setAccentColorArgb(newArgb)
                showCustomColorDialog = false
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Default Dialer Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = if (state.isDefaultDialer) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (state.isDefaultDialer) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (state.isDefaultDialer) Icons.Filled.CheckCircle else Icons.Filled.Phone,
                            contentDescription = null,
                            tint = if (state.isDefaultDialer) CallGreen else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isDefaultDialer) "Default phone app" else "Not the default dialer",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (state.isDefaultDialer) {
                                    "Real Caller handles incoming calls, active calls, and system call blocking."
                                } else {
                                    "Make Real Caller default to show full-screen incoming and in-call UI."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!state.isDefaultDialer) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    RoleAndPermissionHelper.createDefaultDialerIntent(context)?.let {
                                        roleLauncher.launch(it)
                                    }
                                },
                                modifier = Modifier.testTag("settings_make_default_button")
                            ) {
                                Text("Make default")
                            }
                        }
                    }
                }
            }

            // Android 14+ Full Screen Intent status
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !state.canUseFullScreenIntent) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, CallAmber.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = CallAmber
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Full-screen incoming calls disabled",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Allow full-screen intents so incoming calls appear over the lock screen.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            TextButton(
                                onClick = {
                                    RoleAndPermissionHelper.safeStartActivity(
                                        context,
                                        RoleAndPermissionHelper.createManageFullScreenIntentSettingsIntent(context)
                                    )
                                }
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }

            // Theme & Appearance
            item {
                val activeArgb = state.preferences.accentColorArgb
                val activePreset = ACCENT_COLOR_PRESETS.firstOrNull {
                    (it.argb and 0xFFFFFFL) == (activeArgb and 0xFFFFFFL)
                }
                val activeHex = formatHexRgb(activeArgb)

                SettingsSectionCard(title = "Appearance", icon = Icons.Filled.Palette) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = state.preferences.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                icon = {
                                    Icon(
                                        imageVector = when (mode) {
                                            ThemeMode.SYSTEM -> Icons.Filled.Contrast
                                            ThemeMode.LIGHT -> Icons.Filled.LightMode
                                            ThemeMode.DARK -> Icons.Filled.DarkMode
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ThemeMode.entries.size
                                ),
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    when (mode) {
                                        ThemeMode.SYSTEM -> "System"
                                        ThemeMode.LIGHT -> "Light"
                                        ThemeMode.DARK -> "Dark"
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = "Deeper OLED dark mode",
                        subtitle = if (state.preferences.themeMode == ThemeMode.LIGHT) {
                            "Use pure #000000 black surfaces (applies in Dark or System dark mode)"
                        } else {
                            "Use pure #000000 black surfaces to save battery on OLED displays"
                        },
                        checked = state.preferences.oledDarkMode,
                        onCheckedChange = viewModel::setOledDarkMode,
                        switchTestTag = "settings_oled_dark_switch"
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Accent color",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = activePreset?.name ?: "Custom accent",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = activeHex,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ACCENT_COLOR_PRESETS.forEach { preset ->
                            val isSelected = (preset.argb and 0xFFFFFFL) == (activeArgb and 0xFFFFFFL)
                            val swatchColor = Color(preset.argb.toInt())
                            val checkTint = if (swatchColor.luminance() > 0.52f) Color(0xFF0F172A) else Color.White

                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { viewModel.setAccentColorArgb(preset.argb) }
                                    .semantics { contentDescription = "Select ${preset.name} accent color" }
                                    .testTag("accent_swatch_${preset.name.lowercase().replace(' ', '_')}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    modifier = Modifier.size(if (isSelected) 40.dp else 36.dp),
                                    shape = CircleShape,
                                    color = swatchColor,
                                    border = if (isSelected) {
                                        BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface)
                                    } else {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    }
                                ) {
                                    if (isSelected) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selected",
                                                tint = checkTint,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Custom RGB / Hex Color Picker trigger
                        val isCustom = activePreset == null
                        val customColor = Color(activeArgb.toInt())
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { showCustomColorDialog = true }
                                .semantics { contentDescription = "Pick custom accent color" }
                                .testTag("accent_custom_picker_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                modifier = Modifier.size(if (isCustom) 40.dp else 36.dp),
                                shape = CircleShape,
                                color = if (isCustom) customColor else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    width = if (isCustom) 2.5.dp else 1.dp,
                                    color = if (isCustom) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Colorize,
                                        contentDescription = "Custom color",
                                        tint = if (isCustom) {
                                            if (customColor.luminance() > 0.52f) Color(0xFF0F172A) else Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Calling preferences
            item {
                SettingsSectionCard(title = "Calling & Keypad", icon = Icons.Filled.Phone) {
                    SettingsSwitchRow(
                        title = "Dialpad touch tones",
                        subtitle = "Play DTMF audio tones when tapping keys",
                        checked = state.preferences.dialpadTonesEnabled,
                        onCheckedChange = viewModel::setDialpadTones
                    )
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Subtle vibration on keypad taps",
                        checked = state.preferences.dialpadHapticsEnabled,
                        onCheckedChange = viewModel::setDialpadHaptics
                    )
                    SettingsNavRow(
                        title = "Speed dial (keys 2–9)",
                        subtitle = "${state.speedDialCount} of 8 keys assigned",
                        icon = Icons.Filled.Bolt,
                        onClick = onOpenSpeedDial,
                        testTag = "settings_speed_dial_row"
                    )
                    SettingsNavRow(
                        title = "Quick-reply SMS templates",
                        subtitle = "${state.quickReplies.size} templates",
                        icon = Icons.AutoMirrored.Filled.Message,
                        onClick = onOpenQuickReplies
                    )
                }
            }

            // Ringtone & Sounds
            item {
                SettingsSectionCard(title = "Ringtone & Sounds", icon = Icons.Filled.MusicNote) {
                    SettingsNavRow(
                        title = "Phone ringtone",
                        subtitle = state.preferences.ringtoneTitle ?: "System default",
                        icon = Icons.Filled.MusicNote,
                        testTag = "settings_ringtone_row",
                        onClick = {
                            val intent = RoleAndPermissionHelper.createRingtonePickerIntent(
                                currentUriString = state.preferences.ringtoneUri,
                                title = "Select phone ringtone"
                            )
                            val launched = runCatching {
                                ringtonePickerLauncher.launch(intent)
                                true
                            }.getOrDefault(false)
                            if (!launched) {
                                RoleAndPermissionHelper.safeStartActivity(
                                    context,
                                    RoleAndPermissionHelper.createSystemSoundSettingsIntent(context)
                                )
                            }
                        }
                    )
                    if (!state.preferences.ringtoneUri.isNullOrBlank()) {
                        TextButton(
                            onClick = { viewModel.setRingtone(null) },
                            modifier = Modifier.testTag("settings_ringtone_reset_button")
                        ) {
                            Text("Reset ringtone to system default")
                        }
                    }
                    SettingsNavRow(
                        title = "Sound & vibration settings",
                        subtitle = "Ring volume, Do Not Disturb, and alerts",
                        icon = Icons.Filled.VolumeUp,
                        onClick = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createSystemSoundSettingsIntent(context)
                            )
                        }
                    )
                }
            }

            // Wi-Fi Calling & Network
            item {
                SettingsSectionCard(title = "Wi-Fi Calling & Network", icon = Icons.Filled.WifiCalling3) {
                    SettingsNavRow(
                        title = "Wi-Fi Calling",
                        subtitle = if (state.isWifiConnected) {
                            "Wi-Fi connected · Tap to configure Wi-Fi calling"
                        } else {
                            "Not on Wi-Fi · Configure carrier Wi-Fi calling"
                        },
                        icon = Icons.Filled.WifiCalling3,
                        testTag = "settings_wifi_calling_row",
                        onClick = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createWifiCallingSettingsIntent(context)
                            )
                        }
                    )
                    SettingsNavRow(
                        title = "Mobile network & SIM settings",
                        subtitle = "Preferred network, VoLTE, and roaming",
                        icon = Icons.Filled.NetworkCell,
                        onClick = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createMobileNetworkSettingsIntent(context)
                            )
                        }
                    )
                    SettingsNavRow(
                        title = "Calling accounts & forwarding",
                        subtitle = "Manage call forwarding, call waiting & SIP",
                        icon = Icons.Filled.SettingsPhone,
                        onClick = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createCallingAccountsSettingsIntent(context)
                            )
                        }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Voicemail,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Voicemail (long-press 1)",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = state.voicemailNumber ?: "Managed by your carrier",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Dual-SIM Preferences
            item {
                SettingsSectionCard(title = "Dual-SIM", icon = Icons.Filled.SimCard) {
                    if (state.simAccounts.isEmpty()) {
                        Text(
                            text = "No active SIM accounts detected or Phone permission not yet granted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        SettingsSwitchRow(
                            title = "Ask SIM on every call",
                            subtitle = "Prompt to choose SIM 1 or SIM 2 when dialing",
                            checked = state.preferences.askSimEveryCall,
                            onCheckedChange = viewModel::setAskSimEveryCall
                        )
                        if (!state.preferences.askSimEveryCall && state.simAccounts.size > 1) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Preferred calling SIM",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.simAccounts.forEach { sim ->
                                    FilterChip(
                                        selected = state.preferences.preferredSimAccountId == sim.accountId,
                                        onClick = { viewModel.setPreferredSim(sim.accountId) },
                                        label = { Text("SIM ${sim.slotIndex + 1} · ${sim.carrierName}") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Contact display
            item {
                SettingsSectionCard(title = "Contacts & History", icon = Icons.Filled.SortByAlpha) {
                    Text(
                        text = "Sort contacts by",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.preferences.contactSortOrder == ContactSortOrder.FIRST_NAME,
                            onClick = { viewModel.setContactSortOrder(ContactSortOrder.FIRST_NAME) },
                            label = { Text("First name") }
                        )
                        FilterChip(
                            selected = state.preferences.contactSortOrder == ContactSortOrder.LAST_NAME,
                            onClick = { viewModel.setContactSortOrder(ContactSortOrder.LAST_NAME) },
                            label = { Text("Last name") }
                        )
                    }
                    Text(
                        text = "Name format",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.preferences.contactNameFormat == ContactNameFormat.FIRST_LAST,
                            onClick = { viewModel.setContactNameFormat(ContactNameFormat.FIRST_LAST) },
                            label = { Text("First Last") }
                        )
                        FilterChip(
                            selected = state.preferences.contactNameFormat == ContactNameFormat.LAST_FIRST,
                            onClick = { viewModel.setContactNameFormat(ContactNameFormat.LAST_FIRST) },
                            label = { Text("Last, First") }
                        )
                    }
                    SettingsSwitchRow(
                        title = "Show call duration",
                        subtitle = "Display call length in Recents",
                        checked = state.preferences.showCallDurationInHistory,
                        onCheckedChange = viewModel::setShowCallDuration
                    )
                    SettingsSwitchRow(
                        title = "Group consecutive calls",
                        subtitle = "Collapse repeated calls with the same contact",
                        checked = state.preferences.groupCallsByContact,
                        onCheckedChange = viewModel::setGroupCallsByContact
                    )
                }
            }

            // Blocked numbers & Call screening
            item {
                SettingsSectionCard(title = "Safety & Blocking", icon = Icons.Filled.Block) {
                    SettingsNavRow(
                        title = "Blocked numbers",
                        subtitle = "${state.blockedNumbers.size} blocked",
                        icon = Icons.Filled.Block,
                        onClick = onOpenBlockedNumbers,
                        testTag = "settings_blocked_numbers_row"
                    )
                }
            }

            // Notifications
            item {
                SettingsSectionCard(title = "Notifications", icon = Icons.Filled.Notifications) {
                    SettingsSwitchRow(
                        title = "Vibrate on incoming call",
                        subtitle = "Respect system ring & vibration channels",
                        checked = state.preferences.incomingCallVibrate,
                        onCheckedChange = viewModel::setIncomingVibrate
                    )
                    SettingsSwitchRow(
                        title = "Missed call alerts",
                        subtitle = "Post notification when a call goes unanswered",
                        checked = state.preferences.missedCallNotifications,
                        onCheckedChange = viewModel::setMissedCallNotifications
                    )
                    TextButton(
                        onClick = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createAppNotificationSettingsIntent(context)
                            )
                        }
                    ) {
                        Text("Open Android notification channels")
                    }
                }
            }

            // About & Privacy
            item {
                SettingsSectionCard(title = "About Real Caller", icon = Icons.Filled.VerifiedUser) {
                    Text(
                        text = "Version ${state.appVersionName}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your contacts, call history, and phone numbers stay strictly on this device. No call recording, no cloud uploads, and no call analytics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CustomAccentColorDialog(
    initialArgb: Long,
    onDismiss: () -> Unit,
    onApply: (Long) -> Unit
) {
    var red by remember { mutableIntStateOf(((initialArgb shr 16) and 0xFF).toInt()) }
    var green by remember { mutableIntStateOf(((initialArgb shr 8) and 0xFF).toInt()) }
    var blue by remember { mutableIntStateOf((initialArgb and 0xFF).toInt()) }
    var hexInput by remember { mutableStateOf(formatHexRgb(initialArgb).removePrefix("#")) }

    val currentArgb = 0xFF000000L or
        ((red.toLong() and 0xFFL) shl 16) or
        ((green.toLong() and 0xFFL) shl 8) or
        (blue.toLong() and 0xFFL)
    val previewColor = Color(currentArgb.toInt())
    val previewOnColor = if (previewColor.luminance() > 0.52f) Color(0xFF0F172A) else Color.White

    fun syncHexFromRgb(r: Int, g: Int, b: Int) {
        hexInput = String.format("%02X%02X%02X", r, g, b)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom accent color")
                IconButton(
                    onClick = {
                        red = 0x25
                        green = 0x63
                        blue = 0xEB
                        syncHexFromRgb(red, green, blue)
                    },
                    modifier = Modifier.testTag("custom_color_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Reset to Electric Blue"
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = previewColor
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Preview Accent",
                            style = MaterialTheme.typography.titleMedium,
                            color = previewOnColor
                        )
                        Text(
                            text = "#$hexInput",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                            color = previewOnColor
                        )
                    }
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase()
                            .filter { it in '0'..'9' || it in 'A'..'F' }
                            .take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            cleaned.toLongOrNull(16)?.let { rgb ->
                                red = ((rgb shr 16) and 0xFF).toInt()
                                green = ((rgb shr 8) and 0xFF).toInt()
                                blue = (rgb and 0xFF).toInt()
                            }
                        }
                    },
                    label = { Text("Hex color") },
                    prefix = { Text("#", fontFamily = MonoFontFamily) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_color_hex_input")
                )

                RgbChannelSlider(
                    label = "Red",
                    value = red,
                    activeColor = Color(0xFFEF4444),
                    onValueChange = {
                        red = it
                        syncHexFromRgb(red, green, blue)
                    }
                )
                RgbChannelSlider(
                    label = "Green",
                    value = green,
                    activeColor = Color(0xFF16A34A),
                    onValueChange = {
                        green = it
                        syncHexFromRgb(red, green, blue)
                    }
                )
                RgbChannelSlider(
                    label = "Blue",
                    value = blue,
                    activeColor = Color(0xFF2563EB),
                    onValueChange = {
                        blue = it
                        syncHexFromRgb(red, green, blue)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(currentArgb) },
                modifier = Modifier.testTag("custom_color_apply_button")
            ) {
                Text("Apply")
            }
        }
    )
}

@Composable
private fun RgbChannelSlider(
    label: String,
    value: Int,
    activeColor: Color,
    onValueChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor
            )
        )
    }
}

private fun formatHexRgb(argb: Long): String {
    val rgb = argb and 0xFFFFFFL
    return String.format("#%06X", rgb)
}
