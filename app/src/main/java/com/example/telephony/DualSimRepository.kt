package com.example.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

data class SimAccountInfo(
    val accountId: String,
    val phoneAccountHandle: PhoneAccountHandle,
    val label: String,
    val carrierName: String,
    val slotIndex: Int,
    val phoneNumber: String? = null
)

data class TelephonyEnvironmentStatus(
    val hasTelephonyHardware: Boolean,
    val isAirplaneModeOn: Boolean,
    val isWifiConnected: Boolean = false,
    val hasActiveSim: Boolean,
    val simAccounts: List<SimAccountInfo>
)

class DualSimRepository(private val context: Context) {

    @Volatile
    private var cachedAccounts: List<SimAccountInfo>? = null
    @Volatile
    private var cachedAtMillis: Long = 0L

    fun getEnvironmentStatus(): TelephonyEnvironmentStatus {
        val hasTelephony = runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        }.getOrDefault(false)
        val airplaneMode = runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) == 1
        }.getOrDefault(false)
        val wifiConnected = RoleAndPermissionHelper.isWifiConnected(context)

        val accounts = getActiveSimAccounts()
        val tm = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()
        val simReady = if (hasTelephony && tm != null) {
            runCatching {
                tm.simState == TelephonyManager.SIM_STATE_READY || accounts.isNotEmpty()
            }.getOrDefault(accounts.isNotEmpty())
        } else {
            false
        }

        return TelephonyEnvironmentStatus(
            hasTelephonyHardware = hasTelephony,
            isAirplaneModeOn = airplaneMode,
            isWifiConnected = wifiConnected,
            hasActiveSim = simReady,
            simAccounts = accounts
        )
    }

    @SuppressLint("MissingPermission")
    fun getActiveSimAccounts(forceRefresh: Boolean = false): List<SimAccountInfo> {
        val hasPhoneState = runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!hasPhoneState) return emptyList()

        val now = System.currentTimeMillis()
        val cached = cachedAccounts
        if (!forceRefresh && cached != null && (now - cachedAtMillis) < 15_000L) {
            return cached
        }

        val telecomManager = runCatching {
            context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        }.getOrNull() ?: return emptyList()
        val subscriptionManager = runCatching {
            context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        }.getOrNull()

        val handles = runCatching { telecomManager.callCapablePhoneAccounts }.getOrDefault(emptyList())
        val subInfos = runCatching { subscriptionManager?.activeSubscriptionInfoList }.getOrNull().orEmpty()

        val result = handles.mapIndexedNotNull { index, handle ->
            runCatching {
                val phoneAccount = runCatching { telecomManager.getPhoneAccount(handle) }.getOrNull()
                val matchingSub = subInfos.firstOrNull { sub ->
                    handle.id.contains(sub.subscriptionId.toString()) ||
                        handle.id.equals(sub.iccId, ignoreCase = true)
                } ?: subInfos.getOrNull(index)

                val slotIndex = matchingSub?.simSlotIndex ?: index
                val carrier = matchingSub?.carrierName?.toString()?.takeIf { it.isNotBlank() }
                    ?: phoneAccount?.label?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${slotIndex + 1}"
                val label = phoneAccount?.label?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${slotIndex + 1} · $carrier"

                SimAccountInfo(
                    accountId = handle.id,
                    phoneAccountHandle = handle,
                    label = label,
                    carrierName = carrier,
                    slotIndex = slotIndex
                )
            }.getOrNull()
        }.sortedBy { it.slotIndex }
        cachedAccounts = result
        cachedAtMillis = now
        return result
    }

    /**
     * Builds a single O(1) lookup map so Recents never performs per-row Telecom Binder IPC calls.
     */
    fun buildAccountLabelMap(accounts: List<SimAccountInfo> = getActiveSimAccounts()): Map<String, String> {
        if (accounts.isEmpty()) return emptyMap()
        return accounts.associate { it.accountId to "SIM ${it.slotIndex + 1}" }
    }

    fun resolveLabelForAccountId(accountId: String?): String? {
        if (accountId.isNullOrBlank()) return null
        return getActiveSimAccounts().firstOrNull { it.accountId == accountId }?.let {
            "SIM ${it.slotIndex + 1}"
        }
    }
}
