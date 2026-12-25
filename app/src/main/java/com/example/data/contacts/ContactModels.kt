package com.example.data.contacts

data class ContactPhone(
    val id: Long = 0,
    val number: String,
    val normalizedNumber: String,
    val type: Int,
    val label: String
)

data class ContactSummary(
    val id: Long,
    val lookupKey: String,
    val firstName: String,
    val lastName: String,
    val displayName: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<ContactPhone>,
    val email: String? = null,
    val customRingtoneUri: String? = null
) {
    val primaryNumber: String?
        get() = phones.firstOrNull()?.number

    fun formattedName(lastFirst: Boolean): String {
        if (!lastFirst) return displayName.ifBlank { primaryNumber ?: "Unknown" }
        return when {
            lastName.isNotBlank() && firstName.isNotBlank() -> "$lastName, $firstName"
            displayName.isNotBlank() -> displayName
            else -> primaryNumber ?: "Unknown"
        }
    }

    fun sortKey(byLastName: Boolean): String {
        val raw = if (byLastName && lastName.isNotBlank()) {
            "$lastName $firstName"
        } else {
            displayName.ifBlank { primaryNumber ?: "" }
        }
        return raw.trim().lowercase()
    }

    fun sectionLetter(byLastName: Boolean): Char {
        val key = sortKey(byLastName)
        val first = key.firstOrNull()?.uppercaseChar() ?: '#'
        return if (first in 'A'..'Z') first else '#'
    }
}

data class ContactDraft(
    val contactId: Long? = null,
    val firstName: String = "",
    val lastName: String = "",
    val phoneNumber: String = "",
    val phoneType: Int = android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
    val email: String = "",
    val starred: Boolean = false
)

data class CallerLookupResult(
    val contactId: Long?,
    val lookupKey: String?,
    val displayName: String?,
    val photoUri: String?,
    val numberTypeLabel: String?
)
