package com.example.ui.navigation

import android.app.Activity
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.WifiCalling3
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.RealCallerApp
import com.example.telephony.CallManager
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.screens.contacts.ContactDetailScreen
import com.example.ui.screens.contacts.ContactsScreen
import com.example.ui.screens.keypad.KeypadScreen
import com.example.ui.screens.recents.RecentsScreen
import com.example.ui.screens.settings.BlockedNumbersScreen
import com.example.ui.screens.settings.QuickRepliesScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.speeddial.SpeedDialScreen
import com.example.ui.theme.CallGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object DialerRoutes {
    const val RECENTS = "recents"
    const val CONTACTS = "contacts"
    const val KEYPAD = "keypad"
    const val SETTINGS = "settings"
    const val SPEED_DIAL = "speed_dial"
    const val BLOCKED_NUMBERS = "blocked_numbers"
    const val QUICK_REPLIES = "quick_replies"
    const val CONTACT_DETAIL = "contact_detail/{contactId}"

    fun contactDetail(contactId: Long) = "contact_detail/$contactId"
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_LEVEL_DESTINATIONS = listOf(
    TopLevelDestination(
        route = DialerRoutes.RECENTS,
        label = "Recents",
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_recents"
    ),
    TopLevelDestination(
        route = DialerRoutes.CONTACTS,
        label = "Contacts",
        selectedIcon = Icons.Filled.Contacts,
        unselectedIcon = Icons.Outlined.Contacts,
        testTag = "nav_contacts"
    ),
    TopLevelDestination(
        route = DialerRoutes.KEYPAD,
        label = "Keypad",
        selectedIcon = Icons.Filled.Dialpad,
        unselectedIcon = Icons.Outlined.Dialpad,
        testTag = "nav_keypad"
    )
)

@Composable
fun RealCallerNavHost(
    incomingDialNumber: String?,
    onClearIncomingDialNumber: () -> Unit,
    callManager: CallManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var keypadPrefill by remember { mutableStateOf<String?>(null) }
    var newContactPrefill by remember { mutableStateOf<String?>(null) }
    var isDefaultDialer by remember { mutableStateOf(false) }

    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = RoleAndPermissionHelper.isDefaultDialer(context)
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
            val uriString = pickedUri?.toString()
            scope.launch(Dispatchers.IO) {
                val app = context.applicationContext as? RealCallerApp ?: return@launch
                val title = RoleAndPermissionHelper.resolveRingtoneTitle(context, uriString)
                app.container.preferencesRepository.setRingtone(uriString, title)
                app.container.callNotificationManager.ensureChannelsCreated(uriString)
            }
        }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            isDefaultDialer = withContext(Dispatchers.IO) {
                RoleAndPermissionHelper.isDefaultDialer(context)
            }
        }
    }

    LaunchedEffect(incomingDialNumber) {
        if (!incomingDialNumber.isNullOrBlank()) {
            keypadPrefill = incomingDialNumber
            navController.navigate(DialerRoutes.KEYPAD) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onClearIncomingDialNumber()
        }
    }

    val isTopLevel = currentRoute in TOP_LEVEL_DESTINATIONS.map { it.route }

    val navigateTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openMenu: () -> Unit = {
        scope.launch { drawerState.open() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isTopLevel,
        modifier = modifier.fillMaxSize(),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .width(292.dp)
                    .testTag("left_navigation_drawer")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Real Caller",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDefaultDialer) {
                            CallGreen.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isDefaultDialer) CallGreen.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isDefaultDialer) Icons.Filled.CheckCircle else Icons.Filled.Phone,
                                    contentDescription = null,
                                    tint = if (isDefaultDialer) CallGreen else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isDefaultDialer) "Default phone app" else "Not default dialer",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (!isDefaultDialer) {
                                TextButton(
                                    onClick = {
                                        RoleAndPermissionHelper.createDefaultDialerIntent(context)?.let {
                                            runCatching { defaultDialerLauncher.launch(it) }
                                        }
                                    }
                                ) {
                                    Text("Set")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    TOP_LEVEL_DESTINATIONS.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationDrawerItem(
                            label = { Text(dest.label) },
                            selected = selected,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateTopLevel(dest.route)
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = null
                                )
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .testTag("drawer_${dest.route}")
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    Text(
                        text = "Tools & Calling",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )

                    DrawerActionItem(
                        label = "Speed dial (2–9)",
                        icon = Icons.Filled.Bolt,
                        testTag = "drawer_speed_dial",
                        onClick = {
                            scope.launch { drawerState.close() }
                            navController.navigate(DialerRoutes.SPEED_DIAL)
                        }
                    )
                    DrawerActionItem(
                        label = "Blocked numbers",
                        icon = Icons.Filled.Block,
                        testTag = "drawer_blocked_numbers",
                        onClick = {
                            scope.launch { drawerState.close() }
                            navController.navigate(DialerRoutes.BLOCKED_NUMBERS)
                        }
                    )
                    DrawerActionItem(
                        label = "Quick-reply SMS",
                        icon = Icons.AutoMirrored.Filled.Message,
                        testTag = "drawer_quick_replies",
                        onClick = {
                            scope.launch { drawerState.close() }
                            navController.navigate(DialerRoutes.QUICK_REPLIES)
                        }
                    )
                    DrawerActionItem(
                        label = "Ringtone & sounds",
                        icon = Icons.Filled.MusicNote,
                        testTag = "drawer_ringtone",
                        onClick = {
                            scope.launch { drawerState.close() }
                            val intent = RoleAndPermissionHelper.createRingtonePickerIntent(
                                currentUriString = null,
                                title = "Select ringtone"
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
                    DrawerActionItem(
                        label = "Wi-Fi Calling",
                        icon = Icons.Filled.WifiCalling3,
                        testTag = "drawer_wifi_calling",
                        onClick = {
                            scope.launch { drawerState.close() }
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createWifiCallingSettingsIntent(context)
                            )
                        }
                    )
                    DrawerActionItem(
                        label = "Mobile network & SIMs",
                        icon = Icons.Filled.SimCard,
                        testTag = "drawer_mobile_network",
                        onClick = {
                            scope.launch { drawerState.close() }
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createMobileNetworkSettingsIntent(context)
                            )
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    DrawerActionItem(
                        label = "Settings",
                        icon = Icons.Filled.Settings,
                        testTag = "drawer_settings",
                        onClick = {
                            scope.launch { drawerState.close() }
                            navController.navigate(DialerRoutes.SETTINGS)
                        }
                    )
                }
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (isTopLevel && !useNavRail) {
                        NavigationBar(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            TOP_LEVEL_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isTopLevel && useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            TOP_LEVEL_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = DialerRoutes.RECENTS,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(DialerRoutes.RECENTS) {
                            RecentsScreen(
                                onOpenKeypad = { navigateTopLevel(DialerRoutes.KEYPAD) },
                                onMenuClick = openMenu,
                                onOpenContactDetail = { contactId ->
                                    navController.navigate(DialerRoutes.contactDetail(contactId))
                                },
                                onAddContactWithNumber = { number ->
                                    newContactPrefill = number
                                    navigateTopLevel(DialerRoutes.CONTACTS)
                                }
                            )
                        }

                        composable(DialerRoutes.CONTACTS) {
                            ContactsScreen(
                                prefillNewContactNumber = newContactPrefill,
                                onClearPrefillNewContact = { newContactPrefill = null },
                                onOpenContactDetail = { contactId ->
                                    navController.navigate(DialerRoutes.contactDetail(contactId))
                                },
                                onMenuClick = openMenu
                            )
                        }

                        composable(DialerRoutes.KEYPAD) {
                            KeypadScreen(
                                initialNumber = keypadPrefill,
                                onConsumeInitialNumber = { keypadPrefill = null },
                                onMenuClick = openMenu,
                                onOpenSpeedDial = { navController.navigate(DialerRoutes.SPEED_DIAL) },
                                onAddContactWithNumber = { number ->
                                    keypadPrefill = null
                                    newContactPrefill = number
                                    navigateTopLevel(DialerRoutes.CONTACTS)
                                }
                            )
                        }

                        composable(
                            route = DialerRoutes.CONTACT_DETAIL,
                            arguments = listOf(navArgument("contactId") { type = NavType.LongType })
                        ) { backStackEntry ->
                            val contactId = backStackEntry.arguments?.getLong("contactId") ?: -1L
                            ContactDetailScreen(
                                contactId = contactId,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(DialerRoutes.SETTINGS) {
                            SettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenBlockedNumbers = { navController.navigate(DialerRoutes.BLOCKED_NUMBERS) },
                                onOpenQuickReplies = { navController.navigate(DialerRoutes.QUICK_REPLIES) },
                                onOpenSpeedDial = { navController.navigate(DialerRoutes.SPEED_DIAL) }
                            )
                        }

                        composable(DialerRoutes.SPEED_DIAL) {
                            SpeedDialScreen(onBack = { navController.popBackStack() })
                        }

                        composable(DialerRoutes.BLOCKED_NUMBERS) {
                            BlockedNumbersScreen(onBack = { navController.popBackStack() })
                        }

                        composable(DialerRoutes.QUICK_REPLIES) {
                            QuickRepliesScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerActionItem(
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = false,
        onClick = onClick,
        icon = { Icon(imageVector = icon, contentDescription = null) },
        colors = NavigationDrawerItemDefaults.colors(
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier
            .padding(vertical = 1.dp)
            .testTag(testTag)
    )
}
