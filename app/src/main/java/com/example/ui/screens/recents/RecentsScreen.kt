package com.example.ui.screens.recents

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.calllog.CallDirection
import com.example.data.calllog.CallHistoryFilter
import com.example.data.calllog.CallLogEntry
import com.example.data.contacts.ContactSummary
import com.example.data.local.ContactNameFormat
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.DefaultDialerPromptBanner
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LoadingStateView
import com.example.ui.components.PermissionRequiredState
import com.example.ui.components.RealCallerHeaderBar
import com.example.ui.components.SimBadge
import com.example.ui.components.SimPickerDialog
import com.example.ui.components.WifiCallBadge
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRed
import kotlinx.coroutines.launch

@Composable
fun RecentsScreen(
    onOpenKeypad: () -> Unit,
    onMenuClick: () -> Unit,
    onOpenContactDetail: (Long) -> Unit,
    onAddContactWithNumber: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecentsViewModel = viewModel(factory = RecentsViewModel.Factory(LocalContext.current))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var hasAskedPermissionOnce by rememberSaveable { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAskedPermissionOnce = true
        viewModel.refresh(forceReloadData = true)
    }

    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refresh(forceReloadData = false)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh(forceReloadData = false)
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

    if (state.pendingSimPromptNumber != null && state.simAccounts.size > 1) {
        SimPickerDialog(
            simAccounts = state.simAccounts,
            targetNumber = state.pendingSimPromptNumber!!,
            onSelectSim = { viewModel.confirmSimForPendingCall(it) },
            onDismiss = { viewModel.dismissSimPrompt() }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear call history?") },
            text = { Text("All call log entries on this device will be permanently deleted.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        viewModel.clearAllHistory()
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenKeypad,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("recents_keypad_fab")
            ) {
                Icon(
                    imageVector = Icons.Filled.Dialpad,
                    contentDescription = "Open keypad"
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            RealCallerHeaderBar(
                title = "Recents",
                subtitle = if (state.totalCount > 0) "${state.totalCount} calls" else null,
                onMenuClick = onMenuClick,
                trailingAction = {
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("recents_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Clear call history") },
                                leadingIcon = {
                                    Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                                },
                                enabled = state.hasCallLogPermission && state.totalCount > 0,
                                onClick = {
                                    showOverflowMenu = false
                                    showClearHistoryDialog = true
                                }
                            )
                        }
                    }
                }
            )

            if (!state.isDefaultDialer) {
                DefaultDialerPromptBanner(
                    onMakeDefault = {
                        RoleAndPermissionHelper.createDefaultDialerIntent(context)?.let { intent ->
                            runCatching { defaultDialerLauncher.launch(intent) }
                        }
                    }
                )
            }

            state.environmentStatus?.let { env ->
                when {
                    !env.hasTelephonyHardware -> ErrorBanner(
                        message = "Cellular telephony hardware unavailable on this device."
                    )
                    env.isAirplaneModeOn && !env.isWifiConnected -> ErrorBanner(
                        message = "Airplane Mode is on. Connect to Wi-Fi for Wi-Fi Calling or turn it off."
                    )
                    !env.hasActiveSim && !env.isWifiConnected -> ErrorBanner(
                        message = "No active SIM card detected. Emergency calls only."
                    )
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchQueryChanged,
                placeholder = {
                    Text(
                        "Search contacts & numbers",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("recents_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CallHistoryFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        CallHistoryFilter.ALL -> state.totalCount
                        CallHistoryFilter.INCOMING -> state.incomingCount
                        CallHistoryFilter.OUTGOING -> state.outgoingCount
                        CallHistoryFilter.MISSED -> state.missedCount
                    }
                    val label = if (count > 0) "${filter.label} ($count)" else filter.label
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { viewModel.onFilterSelected(filter) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                    )
                }
            }

            when {
                state.isLoading -> {
                    LoadingStateView("Loading recent calls...")
                }
                !state.hasCallLogPermission -> {
                    val permanentlyDenied = hasAskedPermissionOnce && activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.READ_CALL_LOG
                        )
                    PermissionRequiredState(
                        title = "Call log access needed",
                        explanation = "Real Caller reads your device call log locally to show recent, missed, and outgoing calls. Your call history never leaves this phone.",
                        isPermanentlyDenied = permanentlyDenied,
                        icon = Icons.Filled.History,
                        onRequestPermission = {
                            permissionsLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALL_LOG,
                                    Manifest.permission.WRITE_CALL_LOG,
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.CALL_PHONE,
                                    Manifest.permission.READ_PHONE_STATE
                                )
                            )
                        },
                        onOpenSettings = {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createAppDetailsSettingsIntent(context)
                            )
                        }
                    )
                }
                state.entries.isEmpty() && state.matchingContacts.isEmpty() -> {
                    EmptyStateView(
                        title = if (state.searchQuery.isNotBlank()) "No matching calls" else "No recent calls yet",
                        subtitle = if (state.searchQuery.isNotBlank()) {
                            "Try another name or phone number."
                        } else {
                            "Calls you place or receive will appear here."
                        },
                        useCallArtwork = state.searchQuery.isBlank(),
                        actionLabel = if (state.searchQuery.isBlank()) "Open keypad" else null,
                        onAction = if (state.searchQuery.isBlank()) onOpenKeypad else null
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        if (state.favorites.isNotEmpty() && state.searchQuery.isBlank()) {
                            item(key = "favorites_strip") {
                                FavoritesStrip(
                                    favorites = state.favorites,
                                    lastFirst = state.preferences.contactNameFormat == ContactNameFormat.LAST_FIRST,
                                    onCallFavorite = { contact ->
                                        contact.primaryNumber?.let { num ->
                                            requestCallWithPermissionCheck(
                                                context = context,
                                                onCall = { viewModel.requestCall(num) },
                                                onRequestPerms = {
                                                    permissionsLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.CALL_PHONE,
                                                            Manifest.permission.READ_PHONE_STATE
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    },
                                    onOpenContact = { onOpenContactDetail(it.id) }
                                )
                            }
                        }

                        if (state.matchingContacts.isNotEmpty()) {
                            item(key = "matching_contacts_header") {
                                Text(
                                    text = "Contacts",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(
                                items = state.matchingContacts,
                                key = { "match_${it.id}" }
                            ) { contact ->
                                QuickContactMatchRow(
                                    contact = contact,
                                    onCall = {
                                        contact.primaryNumber?.let { num ->
                                            requestCallWithPermissionCheck(
                                                context = context,
                                                onCall = { viewModel.requestCall(num) },
                                                onRequestPerms = {
                                                    permissionsLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.CALL_PHONE,
                                                            Manifest.permission.READ_PHONE_STATE
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    },
                                    onOpenContact = { onOpenContactDetail(contact.id) }
                                )
                            }
                        }

                        if (state.entries.isNotEmpty()) {
                            item(key = "recents_section_header") {
                                Text(
                                    text = if (state.selectedFilter == CallHistoryFilter.ALL) "Recent calls"
                                    else "${state.selectedFilter.label} calls",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(
                                items = state.entries,
                                key = { it.id }
                            ) { entry ->
                                CallLogEntryCard(
                                    entry = entry,
                                    showDuration = state.preferences.showCallDurationInHistory,
                                    onCallBack = {
                                        if (entry.number.isNotBlank()) {
                                            requestCallWithPermissionCheck(
                                                context = context,
                                                onCall = { viewModel.requestCall(entry.number) },
                                                onRequestPerms = {
                                                    permissionsLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.CALL_PHONE,
                                                            Manifest.permission.READ_PHONE_STATE
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    },
                                    onVideoCall = {
                                        if (entry.number.isNotBlank()) {
                                            requestCallWithPermissionCheck(
                                                context = context,
                                                onCall = { viewModel.requestCall(entry.number, videoCall = true) },
                                                onRequestPerms = {
                                                    permissionsLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.CALL_PHONE,
                                                            Manifest.permission.READ_PHONE_STATE
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    },
                                    onSendSms = {
                                        if (entry.number.isNotBlank()) {
                                            RoleAndPermissionHelper.safeStartActivity(
                                                context,
                                                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(entry.number)}"))
                                            )
                                        }
                                    },
                                    onCopyNumber = {
                                        if (entry.number.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(entry.number))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Copied ${entry.number}")
                                            }
                                        }
                                    },
                                    onViewContact = {
                                        if (entry.contactId != null) {
                                            onOpenContactDetail(entry.contactId)
                                        } else if (entry.number.isNotBlank()) {
                                            onAddContactWithNumber(entry.number)
                                        }
                                    },
                                    onDelete = { viewModel.deleteEntry(entry.id) },
                                    onBlock = {
                                        if (entry.number.isNotBlank()) {
                                            viewModel.blockNumber(entry.number, entry.cachedName)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private inline fun requestCallWithPermissionCheck(
    context: android.content.Context,
    onCall: () -> Unit,
    onRequestPerms: () -> Unit
) {
    if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
        onCall()
    } else {
        onRequestPerms()
    }
}

@Composable
private fun FavoritesStrip(
    favorites: List<ContactSummary>,
    lastFirst: Boolean,
    onCallFavorite: (ContactSummary) -> Unit,
    onOpenContact: (ContactSummary) -> Unit
) {
    Column(modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
        Text(
            text = "Favorites",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(favorites, key = { "fav_${it.id}" }) { contact ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onCallFavorite(contact) }
                        .padding(vertical = 4.dp)
                ) {
                    ContactAvatar(
                        name = contact.displayName,
                        photoUri = contact.photoUri,
                        size = 48.dp,
                        isFavorite = true
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = contact.formattedName(lastFirst),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { onOpenContact(contact) }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickContactMatchRow(
    contact: ContactSummary,
    onCall: () -> Unit,
    onOpenContact: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenContact),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                contact.primaryNumber?.let { num ->
                    Text(
                        text = num,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (contact.primaryNumber != null) {
                IconButton(
                    onClick = onCall,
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

@Composable
private fun CallLogEntryCard(
    entry: CallLogEntry,
    showDuration: Boolean,
    onCallBack: () -> Unit,
    onVideoCall: () -> Unit,
    onSendSms: () -> Unit,
    onCopyNumber: () -> Unit,
    onViewContact: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isMissed = entry.direction == CallDirection.MISSED || entry.direction == CallDirection.REJECTED

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onViewContact() },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactAvatar(
                name = entry.displayTitle,
                photoUri = entry.photoUri,
                size = 42.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (entry.groupedCount > 1) {
                            "${entry.displayTitle} (${entry.groupedCount})"
                        } else {
                            entry.displayTitle
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isMissed) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = if (isMissed) CallRed else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!entry.simLabel.isNullOrBlank()) {
                        val slotNum = entry.simLabel.filter { it.isDigit() }.toIntOrNull() ?: 1
                        SimBadge(slotNumber = slotNum)
                    }
                    if (entry.isWifiCall) {
                        WifiCallBadge()
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val dirIcon = when (entry.direction) {
                        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
                        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
                        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
                        CallDirection.REJECTED, CallDirection.BLOCKED -> Icons.Filled.Block
                        else -> Icons.Filled.Call
                    }
                    val dirTint = when (entry.direction) {
                        CallDirection.INCOMING -> CallGreen
                        CallDirection.OUTGOING -> MaterialTheme.colorScheme.primary
                        CallDirection.MISSED, CallDirection.REJECTED, CallDirection.BLOCKED -> CallRed
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Icon(
                        imageVector = dirIcon,
                        contentDescription = entry.direction.name,
                        tint = dirTint,
                        modifier = Modifier.size(14.dp)
                    )
                    if (entry.isVideoCall) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = "Video call",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    val timeText = remember(entry.timestampMillis) {
                        DateUtils.getRelativeTimeSpanString(
                            entry.timestampMillis,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS
                        ).toString()
                    }
                    val durationPart = if (showDuration && entry.durationSeconds > 0) {
                        " · ${formatCallDuration(entry.durationSeconds)}"
                    } else ""
                    val hdPart = if (entry.isHdAudio) " · HD" else ""
                    Text(
                        text = "$timeText$durationPart$hdPart",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!entry.cachedName.isNullOrBlank() && entry.formattedNumber.isNotBlank()) {
                    Text(
                        text = entry.formattedNumber,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onCallBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = "Call back ${entry.displayTitle}",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Call entry options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (entry.number.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Video call") },
                            leadingIcon = { Icon(Icons.Filled.Videocam, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onVideoCall()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Send SMS") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onSendSms()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy number") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onCopyNumber()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(if (entry.contactId != null) "View contact" else "Add to contacts")
                        },
                        leadingIcon = {
                            Icon(
                                if (entry.contactId != null) Icons.Filled.Person else Icons.Filled.PersonAdd,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onViewContact()
                        }
                    )
                    if (entry.number.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Block number") },
                            leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onBlock()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Delete entry") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

fun formatCallDuration(seconds: Long): String {
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return when {
        hrs > 0 -> "${hrs}h ${mins}m"
        mins > 0 -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}
