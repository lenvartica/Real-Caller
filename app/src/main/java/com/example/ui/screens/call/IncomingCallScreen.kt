package com.example.ui.screens.call

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.QuickReplyEntity
import com.example.telephony.ActiveCallInfo
import com.example.telephony.RoleAndPermissionHelper
import com.example.ui.components.ContactAvatar
import com.example.ui.components.WifiCallBadge
import com.example.ui.theme.CallAmber
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRed
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingCallScreen(
    call: ActiveCallInfo,
    quickReplies: List<QuickReplyEntity>,
    oledDarkMode: Boolean = false,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onDeclineWithSms: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showQuickReplies by remember { mutableStateOf(false) }
    var pendingSmsMessage by remember { mutableStateOf<String?>(null) }
    var showSmsRationale by remember { mutableStateOf(false) }
    var customMessage by remember { mutableStateOf("") }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val msg = pendingSmsMessage
        pendingSmsMessage = null
        if (granted && !msg.isNullOrBlank()) {
            showQuickReplies = false
            onDeclineWithSms(msg)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "incoming_pulse")
    val ringScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )

    val canFullScreen = remember { RoleAndPermissionHelper.canUseFullScreenIntent(context) }

    if (showSmsRationale) {
        AlertDialog(
            onDismissRequest = { showSmsRationale = false },
            title = { Text("Allow SMS for quick replies?") },
            text = {
                Text("Real Caller only uses SMS permission when you tap a quick-reply message to decline a call.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSmsRationale = false
                        smsPermLauncher.launch(Manifest.permission.SEND_SMS)
                    }
                ) {
                    Text("Allow SMS")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSmsRationale = false
                        pendingSmsMessage = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showQuickReplies) {
        ModalBottomSheet(
            onDismissRequest = { showQuickReplies = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Decline with quick reply",
                    style = MaterialTheme.typography.titleLarge
                )
                val allOptions = (call.cannedTextResponses + quickReplies.map { it.message }).distinct()
                allOptions.forEach { message ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.SEND_SMS)) {
                                    showQuickReplies = false
                                    onDeclineWithSms(message)
                                } else {
                                    pendingSmsMessage = message
                                    showSmsRationale = true
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customMessage,
                        onValueChange = { customMessage = it },
                        placeholder = { Text("Write custom reply...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val msg = customMessage.trim()
                            if (msg.isNotEmpty()) {
                                if (RoleAndPermissionHelper.hasPermission(context, Manifest.permission.SEND_SMS)) {
                                    showQuickReplies = false
                                    onDeclineWithSms(msg)
                                } else {
                                    pendingSmsMessage = msg
                                    showSmsRationale = true
                                }
                            }
                        },
                        enabled = customMessage.isNotBlank()
                    ) {
                        Text("Send")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val topStop = if (accent.luminance() > 0.45f) {
        lerp(accent, Color(0xFF0F172A), 0.35f)
    } else {
        accent
    }
    val midBase = if (oledDarkMode) Color.Black else Color(0xFF0F172A)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        topStop,
                        lerp(topStop, midBase, 0.35f),
                        lerp(topStop, midBase, 0.72f),
                        midBase
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !canFullScreen) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            RoleAndPermissionHelper.safeStartActivity(
                                context,
                                RoleAndPermissionHelper.createManageFullScreenIntentSettingsIntent(context)
                            )
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = CallAmber.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, CallAmber.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = CallAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tap to allow full-screen call alerts over lock screen",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Incoming Call...",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                    if (call.isWifiCall) {
                        Spacer(modifier = Modifier.width(8.dp))
                        WifiCallBadge()
                    }
                    if (!call.simLabel.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        val slotNum = call.simLabel.filter { it.isDigit() }.toIntOrNull() ?: 1
                        com.example.ui.components.SimBadge(slotNumber = slotNum)
                    }
                }
            }

            Spacer(modifier = Modifier.height(34.dp))

            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .scale(ringScale)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                )
                ContactAvatar(
                    name = call.displayName,
                    photoUri = call.photoUri,
                    size = 110.dp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = call.displayName,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            if (call.callerName != null && call.formattedNumber.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = call.formattedNumber,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                    color = Color.White.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (call.capabilities.canRespondViaSms) {
                FilledTonalButton(
                    onClick = { showQuickReplies = true },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("incoming_quick_reply_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Message,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Message")
                }
                Spacer(modifier = Modifier.height(28.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = onDecline,
                        shape = CircleShape,
                        color = CallRed,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(76.dp)
                            .testTag("incoming_decline_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CallEnd,
                                contentDescription = "Decline call",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Decline",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFE2E8F0)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = onAnswer,
                        shape = CircleShape,
                        color = CallGreen,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(76.dp)
                            .testTag("incoming_answer_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = "Answer call",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Answer",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }
    }
}
