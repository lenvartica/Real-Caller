package com.example.ui.screens.contacts

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.calllog.CallLogEntry
import com.example.data.contacts.ContactDraft
import com.example.data.local.ContactNameFormat
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SimPickerDialog
import com.example.ui.screens.recents.formatCallDuration
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.example.ui.components.WifiCallBadge
import com.example.ui.theme.CallAmber
import com.example.ui.theme.CallGreen
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailScreen(
    contactId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ContactsViewModel = viewModel(factory = ContactsViewModel.Factory(LocalContext.current))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val contact = remember(state.allContacts, contactId) {
        state.allContacts.firstOrNull { it.id == contactId }
    }

    var contactHistory by remember { mutableStateOf<List<CallLogEntry>>(emptyList()) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refresh(forceReload = true)
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val c = contact ?: return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.WRITE_CONTACTS)) {
                viewModel.setContactRingtone(c.id, pickedUri?.toString())
            } else {
                permLauncher.launch(
                    arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                )
            }
        }
    }

    LaunchedEffect(contact) {
        if (contact != null) {
            contactHistory = viewModel.loadCallsForContact(contact)
        }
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

    if (showEditDialog && contact != null) {
        ContactEditDialog(
            initialDraft = ContactDraft(
                contactId = contact.id,
                firstName = contact.firstName,
                lastName = contact.lastName,
                phoneNumber = contact.primaryNumber.orEmpty(),
                phoneType = contact.phones.firstOrNull()?.type
                    ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                email = contact.email.orEmpty(),
                starred = contact.starred
            ),
            onSave = { draft ->
                showEditDialog = false
                viewModel.saveContact(draft)
            },
            onDismiss = { showEditDialog = false }
        )
    }

    if (showDeleteDialog && contact != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete contact?") },
            text = { Text("Remove ${contact.displayName} from your device contacts?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteContact(contact.id) { onBack() }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Contact details") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("contact_detail_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (contact != null) {
                        IconButton(
                            onClick = { viewModel.toggleFavorite(contact) },
                            modifier = Modifier.testTag("contact_favorite_toggle")
                        ) {
                            Icon(
                                imageVector = if (contact.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = if (contact.starred) "Remove from favorites" else "Add to favorites",
                                tint = if (contact.starred) CallAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier.testTag("contact_edit_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit contact")
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("contact_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete contact")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (contact == null) {
            EmptyStateView(
                title = "Contact not found",
                subtitle = "This contact may have been removed or permissions are missing.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            val formattedName = contact.formattedName(
                state.preferences.contactNameFormat == ContactNameFormat.LAST_FIRST
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ContactAvatar(
                            name = contact.displayName,
                            photoUri = contact.photoUri,
                            size = 88.dp,
                            isFavorite = contact.starred
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = formattedName,
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        // Quick Actions: Call · Video · Message · Favorite · Share
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ContactActionChip(
                                icon = Icons.Filled.Call,
                                label = "Call",
                                accentColor = MaterialTheme.colorScheme.primary,
                                enabled = contact.primaryNumber != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    contact.primaryNumber?.let { num ->
                                        if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                            viewModel.placeCall(num)
                                        } else {
                                            permLauncher.launch(
                                                arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
                                            )
                                        }
                                    }
                                }
                            )
                            ContactActionChip(
                                icon = Icons.Filled.Videocam,
                                label = "Video",
                                accentColor = MaterialTheme.colorScheme.primary,
                                enabled = contact.primaryNumber != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    contact.primaryNumber?.let { num ->
                                        if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                            viewModel.placeCall(num, videoCall = true)
                                        } else {
                                            permLauncher.launch(
                                                arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
                                            )
                                        }
                                    }
                                }
                            )
                            ContactActionChip(
                                icon = Icons.AutoMirrored.Filled.Message,
                                label = "Message",
                                accentColor = CallGreen,
                                enabled = contact.primaryNumber != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    contact.primaryNumber?.let { num ->
                                        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(num)}"))
                                        RoleAndPermissionHelper.safeStartActivity(context, smsIntent)
                                    }
                                }
                            )
                            ContactActionChip(
                                icon = if (contact.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                label = if (contact.starred) "Starred" else "Star",
                                accentColor = CallAmber,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.toggleFavorite(contact) }
                            )
                            ContactActionChip(
                                icon = Icons.Filled.Share,
                                label = "Share",
                                accentColor = androidx.compose.ui.graphics.Color(0xFF8B5CF6),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val shareBody = buildString {
                                        append(formattedName)
                                        contact.primaryNumber?.let { append("\n$it") }
                                        contact.email?.takeIf { it.isNotBlank() }?.let { append("\n$it") }
                                    }
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareBody)
                                    }
                                    RoleAndPermissionHelper.safeStartActivity(
                                        context,
                                        Intent.createChooser(shareIntent, "Share contact")
                                    )
                                }
                            )
                        }
                    }
                }

                item {
                    Text(
                        text = "Phone numbers",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                items(contact.phones, key = { "${it.id}_${it.number}" }) { phone ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                    viewModel.placeCall(phone.number)
                                } else {
                                    permLauncher.launch(
                                        arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
                                    )
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = phone.number,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily
                                    )
                                )
                                Text(
                                    text = phone.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(phone.number))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Copied ${phone.number}")
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy ${phone.number}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { viewModel.blockNumber(phone.number, contact.displayName) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Block,
                                    contentDescription = "Block ${phone.number}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (!contact.email.isNullOrBlank()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Email,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text(text = contact.email, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = "Email",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    val ringtoneTitle = remember(contact.customRingtoneUri) {
                        RoleAndPermissionHelper.resolveRingtoneTitle(context, contact.customRingtoneUri)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                val intent = RoleAndPermissionHelper.createRingtonePickerIntent(
                                    currentUriString = contact.customRingtoneUri,
                                    title = "Ringtone for ${contact.displayName}"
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
                            .testTag("contact_ringtone_row"),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ringtone",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = ringtoneTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (contactHistory.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent history (${contactHistory.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(contactHistory.take(20), key = { "ch_${it.id}" }) { call ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = call.direction.name.lowercase()
                                                .replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (call.isWifiCall) {
                                            WifiCallBadge()
                                        }
                                        if (call.isHdAudio) {
                                            Text(
                                                text = "HD",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    val timeStr = DateUtils.getRelativeTimeSpanString(
                                        call.timestampMillis,
                                        System.currentTimeMillis(),
                                        DateUtils.MINUTE_IN_MILLIS
                                    )
                                    Text(
                                        text = if (call.durationSeconds > 0) {
                                            "$timeStr · ${formatCallDuration(call.durationSeconds)}"
                                        } else {
                                            timeStr.toString()
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactActionChip(
    icon: ImageVector,
    label: String,
    accentColor: androidx.compose.ui.graphics.Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) accentColor.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
