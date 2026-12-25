package com.example.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

sealed interface PlaceCallResult {
    data object Success : PlaceCallResult
    data object MissingCallPermission : PlaceCallResult
    data object NoTelephonyHardware : PlaceCallResult
    data object AirplaneModeActive : PlaceCallResult
    data object InvalidNumber : PlaceCallResult
    data class Failure(val message: String) : PlaceCallResult
}

object RoleAndPermissionHelper {

    fun isDefaultDialer(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecomManager?.defaultDialerPackage == context.packageName
        }
    }.getOrDefault(false)

    fun createDefaultDialerIntent(context: Context): Intent? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
            if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else {
                null
            }
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
            }
        }
    }.getOrNull()

    fun isCallScreeningRoleHeld(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        } else {
            isDefaultDialer(context)
        }
    }.getOrDefault(false)

    fun createCallScreeningRoleIntent(context: Context): Intent? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
            if (roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
            } else {
                null
            }
        } else {
            null
        }
    }.getOrNull()

    fun canUseFullScreenIntent(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
    }.getOrDefault(true)

    fun createManageFullScreenIntentSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        } else {
            createAppNotificationSettingsIntent(context)
        }
    }

    fun createAppDetailsSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }

    fun createAppNotificationSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }

    fun createWifiCallingSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent("android.settings.WIFI_CALLING_SETTINGS"),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return candidates.firstOrNull { it.resolveActivity(pm) != null } ?: candidates.last()
    }

    fun createMobileNetworkSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return candidates.firstOrNull { it.resolveActivity(pm) != null } ?: candidates.last()
    }

    fun createCallingAccountsSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return candidates.firstOrNull { it.resolveActivity(pm) != null } ?: candidates.last()
    }

    fun createSystemSoundSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent(Settings.ACTION_SOUND_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return candidates.firstOrNull { it.resolveActivity(pm) != null } ?: candidates.last()
    }

    fun createRingtonePickerIntent(currentUriString: String?, title: String = "Select ringtone"): Intent {
        val existingUri = currentUriString?.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        } ?: runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()
        return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()
            )
            if (existingUri != null) {
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
            }
        }
    }

    fun resolveRingtoneTitle(context: Context, uriString: String?): String {
        if (uriString.isNullOrBlank()) return "System default"
        return runCatching {
            val uri = Uri.parse(uriString)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.getTitle(context)?.takeIf { it.isNotBlank() } ?: "Custom ringtone"
        }.getOrDefault("Custom ringtone")
    }

    fun isWifiConnected(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun getVoicemailNumber(context: Context): String? {
        if (!hasPermission(context, Manifest.permission.READ_PHONE_STATE)) return null
        return runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.voiceMailNumber?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun safeStartActivity(context: Context, intent: Intent): Boolean {
        return runCatching {
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun hasPermission(context: Context, permission: String): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }
    }

    fun hasPostNotificationsPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun placeRealCall(
        context: Context,
        rawNumber: String,
        phoneAccountHandle: PhoneAccountHandle? = null,
        videoCall: Boolean = false
    ): PlaceCallResult {
        val cleaned = rawNumber.trim()
        if (cleaned.isEmpty()) return PlaceCallResult.InvalidNumber

        if (!hasPermission(context, Manifest.permission.CALL_PHONE)) {
            return PlaceCallResult.MissingCallPermission
        }

        val hasTelephony = runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        }.getOrDefault(false)
        if (!hasTelephony) {
            return PlaceCallResult.NoTelephonyHardware
        }

        val isEmergency = runCatching { PhoneNumberUtils.isEmergencyNumber(cleaned) }.getOrDefault(false)
        val airplaneOn = runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) == 1
        }.getOrDefault(false)
        val wifiConnected = isWifiConnected(context)
        if (airplaneOn && !isEmergency && !wifiConnected) {
            return PlaceCallResult.AirplaneModeActive
        }

        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return PlaceCallResult.Failure("Telecom service is unavailable on this device")

        return runCatching {
            val uri = Uri.fromParts("tel", cleaned, null)
            val extras = Bundle().apply {
                if (phoneAccountHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
                }
                if (videoCall) {
                    putInt(
                        TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                        VideoProfile.STATE_BIDIRECTIONAL
                    )
                }
            }
            telecomManager.placeCall(uri, extras)
            PlaceCallResult.Success
        }.getOrElse { error ->
            PlaceCallResult.Failure(error.localizedMessage ?: "Unable to place call")
        }
    }
}
