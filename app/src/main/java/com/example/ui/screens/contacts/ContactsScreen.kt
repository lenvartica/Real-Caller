package com.example.ui.screens.contacts

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.contacts.ContactDraft
import com.example.data.contacts.ContactSummary
import com.example.data.local.ContactNameFormat
import com.example.data.local.ContactSortOrder
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LoadingStateView
import com.example.ui.components.PermissionRequiredState
import com.example.ui.components.RealCallerHeaderBar
import com.example.ui.components.SimPickerDialog
import com.example.ui.theme.CallAmber
import kotlinx.coroutines.launch

@Composable
fun ContactsScreen(
    prefillNewContactNumber: String?,
    onClearPrefillNewContact: () -> Unit,
    onOpenContactDetail: (Long) -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ContactsViewModel = viewModel(factory = ContactsViewModel.Factory(LocalContext.current))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var hasAskedPermissionOnce by rememberSaveable { mutableStateOf(false) }
    var editingDraft by remember { mutableStateOf<ContactDraft?>(null) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAskedPermissionOnce = true
        viewModel.refresh()
    }

    LaunchedEffect(prefillNewContactNumber) {
        if (!prefillNewContactNumber.isNullOrBlank()) {
            editingDraft = ContactDraft(phoneNumber = prefillNewContactNumber)
            onClearPrefillNewContact()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh(forceReload = false)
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

    if (editingDraft != null) {
        ContactEditDialog(
            initialDraft = editingDraft!!,
            onSave = { draft ->
                if (!RoleAndPermissionHelper.hasPermission(context, Manifest.permission.WRITE_CONTACTS)) {
                    permissionsLauncher.launch(
                        arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                    )
                } else {
                    editingDraft = null
                    viewModel.saveContact(draft)
                }
            },
            onDismiss = { editingDraft = null }
        )
    }

    if (state.pendingSimPromptNumber != null && state.simAccounts.size > 1) {
        SimPickerDialog(
            simAccounts = state.simAccounts,
            targetNumber = state.pendingSimPromptNumber!!,
            onSelectSim = { viewModel.confirmSimForPendingCall(it) },
            onDismiss = { viewModel.dismissSimPrompt() }
        )
    }

    // Map each section letter to its LazyColumn item index
    val sectionIndexMap = remember(state.sections, state.favorites) {
        val map = LinkedHashMap<Char, Int>()
        var idx = 0
        if (state.favorites.isNotEmpty()) {
            idx += 1 + state.favorites.size
        }
        state.sections.forEach { section ->
            map[section.letter] = idx
            idx += 1 + section.contacts.size
        }
        map
    }

    val lastFirst = state.preferences.contactNameFormat == ContactNameFormat.LAST_FIRST
    val sortByLast = state.preferences.contactSortOrder == ContactSortOrder.LAST_NAME

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.hasReadPermission) {
                FloatingActionButton(
                    onClick = {
                        if (!RoleAndPermissionHelper.hasPermission(context, Manifest.permission.WRITE_CONTACTS)) {
                            permissionsLauncher.launch(
                                arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                            )
                        } else {
                            editingDraft = ContactDraft()
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_contact_fab")
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = "Add contact")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            RealCallerHeaderBar(
                title = "Contacts",
                subtitle = if (state.hasReadPermission) "${state.allContacts.size} contacts" else null,
                onMenuClick = onMenuClick
            )

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchQueryChanged,
                placeholder = {
                    Text(
                        "Search contacts",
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
                    .testTag("contacts_search_input")
            )

            when {
                state.isLoading -> LoadingStateView("Loading contacts...")
                !state.hasReadPermission -> {
                    val permanentlyDenied = hasAskedPermissionOnce && activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.READ_CONTACTS
                        )
                    PermissionRequiredState(
                        title = "Contacts access needed",
                        explanation = "Real Caller reads and edits contacts stored directly in Android's system address book without uploading them anywhere.",
                        isPermanentlyDenied = permanentlyDenied,
                        icon = Icons.Filled.Contacts,
                        onRequestPermission = {
                            permissionsLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.WRITE_CONTACTS,
                                    Manifest.permission.CALL_PHONE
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
                state.sections.isEmpty() -> {
                    EmptyStateView(
                        title = if (state.searchQuery.isNotBlank()) "No matching contacts" else "Your contacts list is empty",
                        subtitle = if (state.searchQuery.isNotBlank()) {
                            "Check spelling or search by phone number."
                        } else {
                            "Tap the button below to add your first contact."
                        },
                        icon = Icons.Filled.Contacts,
                        actionLabel = if (state.searchQuery.isBlank()) "Add contact" else null,
                        onAction = if (state.searchQuery.isBlank()) {
                            { editingDraft = ContactDraft() }
                        } else null
                    )
                }
                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 22.dp),
                            contentPadding = PaddingValues(bottom = 96.dp)
                        ) {
                            if (state.favorites.isNotEmpty()) {
                                item(key = "favorites_header") {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            tint = CallAmber,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Favorites",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                items(state.favorites, key = { "fav_${it.id}" }) { contact ->
                                    ContactRowCard(
                                        contact = contact,
                                        displayName = contact.formattedName(lastFirst),
                                        onOpen = { onOpenContactDetail(contact.id) },
                                        onCall = {
                                            contact.primaryNumber?.let { num ->
                                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                                    viewModel.placeCall(num)
                                                } else {
                                                    permissionsLauncher.launch(
                                                        arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            state.sections.forEach { section ->
                                item(key = "sec_${section.letter}") {
                                    Text(
                                        text = section.letter.toString(),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                                    )
                                }
                                items(
                                    items = section.contacts,
                                    key = { "c_${section.letter}_${it.id}" }
                                ) { contact ->
                                    ContactRowCard(
                                        contact = contact,
                                        displayName = contact.formattedName(lastFirst),
                                        onOpen = { onOpenContactDetail(contact.id) },
                                        onCall = {
                                            contact.primaryNumber?.let { num ->
                                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.CALL_PHONE)) {
                                                    viewModel.placeCall(num)
                                                } else {
                                                    permissionsLauncher.launch(
                                                        arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (sectionIndexMap.isNotEmpty()) {
                            AlphabetFastScroller(
                                letters = sectionIndexMap.keys.toList(),
                                onSelectLetter = { letter ->
                                    val targetIdx = sectionIndexMap[letter] ?: return@AlphabetFastScroller
                                    scope.launch {
                                        listState.scrollToItem(targetIdx)
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 4.dp, top = 12.dp, bottom = 72.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactRowCard(
    contact: ContactSummary,
    displayName: String,
    onOpen: () -> Unit,
    onCall: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 42.dp,
                isFavorite = contact.starred
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                contact.primaryNumber?.let { number ->
                    Text(
                        text = number,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                        contentDescription = "Call $displayName",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun AlphabetFastScroller(
    letters: List<Char>,
    onSelectLetter: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableStateOf(1) }

    Column(
        modifier = modifier
            .width(24.dp)
            .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectTapGestures { offset ->
                    val index = ((offset.y / heightPx) * letters.size)
                        .toInt()
                        .coerceIn(0, letters.lastIndex)
                    onSelectLetter(letters[index])
                }
            }
            .pointerInput(letters) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val index = ((change.position.y / heightPx) * letters.size)
                        .toInt()
                        .coerceIn(0, letters.lastIndex)
                    onSelectLetter(letters[index])
                }
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        letters.forEach { letter ->
            Text(
                text = letter.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
