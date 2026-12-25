package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "real_caller_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ContactSortOrder { FIRST_NAME, LAST_NAME }
enum class ContactNameFormat { FIRST_LAST, LAST_FIRST }

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val oledDarkMode: Boolean = false,
    val accentColorArgb: Long = 0xFF2563EBL,
    val dialpadTonesEnabled: Boolean = true,
    val dialpadHapticsEnabled: Boolean = true,
    val preferredSimAccountId: String? = null,
    val askSimEveryCall: Boolean = false,
    val contactSortOrder: ContactSortOrder = ContactSortOrder.FIRST_NAME,
    val contactNameFormat: ContactNameFormat = ContactNameFormat.FIRST_LAST,
    val groupCallsByContact: Boolean = false,
    val showCallDurationInHistory: Boolean = true,
    val incomingCallVibrate: Boolean = true,
    val missedCallNotifications: Boolean = true,
    val ringtoneUri: String? = null,
    val ringtoneTitle: String? = null
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OLED_DARK_MODE = booleanPreferencesKey("oled_dark_mode")
        val ACCENT_COLOR_ARGB = longPreferencesKey("accent_color_argb")
        val DIALPAD_TONES = booleanPreferencesKey("dialpad_tones")
        val DIALPAD_HAPTICS = booleanPreferencesKey("dialpad_haptics")
        val PREFERRED_SIM_ID = stringPreferencesKey("preferred_sim_id")
        val ASK_SIM_EVERY_CALL = booleanPreferencesKey("ask_sim_every_call")
        val CONTACT_SORT_ORDER = stringPreferencesKey("contact_sort_order")
        val CONTACT_NAME_FORMAT = stringPreferencesKey("contact_name_format")
        val GROUP_CALLS = booleanPreferencesKey("group_calls_by_contact")
        val SHOW_DURATION = booleanPreferencesKey("show_call_duration")
        val INCOMING_VIBRATE = booleanPreferencesKey("incoming_vibrate")
        val MISSED_NOTIFICATIONS = booleanPreferencesKey("missed_call_notifications")
        val RINGTONE_URI = stringPreferencesKey("ringtone_uri")
        val RINGTONE_TITLE = stringPreferencesKey("ringtone_title")
        val DEFAULTS_SEEDED = intPreferencesKey("defaults_seeded_v1")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.SYSTEM,
                oledDarkMode = prefs[Keys.OLED_DARK_MODE] ?: false,
                accentColorArgb = prefs[Keys.ACCENT_COLOR_ARGB] ?: 0xFF2563EBL,
                dialpadTonesEnabled = prefs[Keys.DIALPAD_TONES] ?: true,
                dialpadHapticsEnabled = prefs[Keys.DIALPAD_HAPTICS] ?: true,
                preferredSimAccountId = prefs[Keys.PREFERRED_SIM_ID],
                askSimEveryCall = prefs[Keys.ASK_SIM_EVERY_CALL] ?: false,
                contactSortOrder = prefs[Keys.CONTACT_SORT_ORDER]?.let {
                    runCatching { ContactSortOrder.valueOf(it) }.getOrNull()
                } ?: ContactSortOrder.FIRST_NAME,
                contactNameFormat = prefs[Keys.CONTACT_NAME_FORMAT]?.let {
                    runCatching { ContactNameFormat.valueOf(it) }.getOrNull()
                } ?: ContactNameFormat.FIRST_LAST,
                groupCallsByContact = prefs[Keys.GROUP_CALLS] ?: false,
                showCallDurationInHistory = prefs[Keys.SHOW_DURATION] ?: true,
                incomingCallVibrate = prefs[Keys.INCOMING_VIBRATE] ?: true,
                missedCallNotifications = prefs[Keys.MISSED_NOTIFICATIONS] ?: true,
                ringtoneUri = prefs[Keys.RINGTONE_URI],
                ringtoneTitle = prefs[Keys.RINGTONE_TITLE]
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        runCatching { context.dataStore.edit { it[Keys.THEME_MODE] = mode.name } }
    }

    suspend fun setOledDarkMode(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.OLED_DARK_MODE] = enabled } }
    }

    suspend fun setAccentColorArgb(argb: Long) {
        runCatching { context.dataStore.edit { it[Keys.ACCENT_COLOR_ARGB] = argb } }
    }

    suspend fun setDialpadTones(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.DIALPAD_TONES] = enabled } }
    }

    suspend fun setDialpadHaptics(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.DIALPAD_HAPTICS] = enabled } }
    }

    suspend fun setPreferredSimAccountId(accountId: String?) {
        runCatching {
            context.dataStore.edit { prefs ->
                if (accountId == null) prefs.remove(Keys.PREFERRED_SIM_ID)
                else prefs[Keys.PREFERRED_SIM_ID] = accountId
            }
        }
    }

    suspend fun setAskSimEveryCall(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.ASK_SIM_EVERY_CALL] = enabled } }
    }

    suspend fun setContactSortOrder(order: ContactSortOrder) {
        runCatching { context.dataStore.edit { it[Keys.CONTACT_SORT_ORDER] = order.name } }
    }

    suspend fun setContactNameFormat(format: ContactNameFormat) {
        runCatching { context.dataStore.edit { it[Keys.CONTACT_NAME_FORMAT] = format.name } }
    }

    suspend fun setGroupCallsByContact(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.GROUP_CALLS] = enabled } }
    }

    suspend fun setShowCallDurationInHistory(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.SHOW_DURATION] = enabled } }
    }

    suspend fun setIncomingCallVibrate(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.INCOMING_VIBRATE] = enabled } }
    }

    suspend fun setMissedCallNotifications(enabled: Boolean) {
        runCatching { context.dataStore.edit { it[Keys.MISSED_NOTIFICATIONS] = enabled } }
    }

    suspend fun setRingtone(uriString: String?, title: String?) {
        runCatching {
            context.dataStore.edit { prefs ->
                if (uriString.isNullOrBlank()) prefs.remove(Keys.RINGTONE_URI)
                else prefs[Keys.RINGTONE_URI] = uriString
                if (title.isNullOrBlank()) prefs.remove(Keys.RINGTONE_TITLE)
                else prefs[Keys.RINGTONE_TITLE] = title
            }
        }
    }
}
