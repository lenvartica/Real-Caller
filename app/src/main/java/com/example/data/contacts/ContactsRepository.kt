package com.example.data.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.telephony.PhoneNumberHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

class ContactsRepository(private val context: Context) {

    @Volatile
    private var cachedContacts: List<ContactSummary>? = null

    fun hasReadPermission(): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun hasWritePermission(): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun invalidateCache() {
        cachedContacts = null
    }

    fun observeContactsChanges(): Flow<Unit> = callbackFlow {
        trySend(Unit)
        if (!hasReadPermission()) {
            awaitClose { }
            return@callbackFlow
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                cachedContacts = null
                trySend(Unit)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)
        awaitClose {
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun getAllContacts(forceRefresh: Boolean = false): List<ContactSummary> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) {
            cachedContacts = null
            return@withContext emptyList()
        }
        val existing = cachedContacts
        if (!forceRefresh && existing != null) {
            return@withContext existing
        }

        val contactsMap = LinkedHashMap<Long, MutableContactBuilder>(256)
        val resolver = context.contentResolver

        // 1. Base contacts (id, lookupKey, displayName, photoUri, starred, customRingtone)
        runCatching {
            val contactProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI,
                ContactsContract.Contacts.STARRED,
                ContactsContract.Contacts.CUSTOM_RINGTONE
            )
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                contactProjection,
                null,
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_URI)
                val starredIdx = cursor.getColumnIndex(ContactsContract.Contacts.STARRED)
                val ringtoneIdx = cursor.getColumnIndex(ContactsContract.Contacts.CUSTOM_RINGTONE)

                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val id = cursor.getLong(idIdx)
                    val lookup = if (lookupIdx >= 0) cursor.getString(lookupIdx) ?: id.toString() else id.toString()
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null
                    val starred = starredIdx >= 0 && cursor.getInt(starredIdx) == 1
                    val ringtone = if (ringtoneIdx >= 0) cursor.getString(ringtoneIdx) else null
                    contactsMap[id] = MutableContactBuilder(
                        id = id,
                        lookupKey = lookup,
                        displayName = displayName,
                        photoUri = photoUri,
                        starred = starred,
                        customRingtoneUri = ringtone
                    )
                }
            }
        }

        if (contactsMap.isEmpty()) {
            cachedContacts = emptyList()
            return@withContext emptyList()
        }

        // 2. Structured names (first & last)
        runCatching {
            val nameProjection = arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
                ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME
            )
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                nameProjection,
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE),
                null
            )?.use { cursor ->
                val cidIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val givenIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME)
                val familyIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME)
                if (cidIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val cid = cursor.getLong(cidIdx)
                        val builder = contactsMap[cid] ?: continue
                        if (givenIdx >= 0) builder.firstName = cursor.getString(givenIdx).orEmpty()
                        if (familyIdx >= 0) builder.lastName = cursor.getString(familyIdx).orEmpty()
                    }
                }
            }
        }

        // 3. Phone numbers (fast deduplication using fastMatchKey instead of O(N*M) native compares)
        runCatching {
            val phoneProjection = arrayOf(
                ContactsContract.CommonDataKinds.Phone._ID,
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            )
            val labelCache = HashMap<Int, String>(8)
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                phoneProjection,
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone._ID)
                val cidIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

                if (cidIdx >= 0 && numIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val cid = cursor.getLong(cidIdx)
                        val builder = contactsMap[cid] ?: continue
                        val number = cursor.getString(numIdx)?.trim().orEmpty()
                        if (number.isBlank()) continue
                        if (builder.seenNumbers.add(number)) {
                            val rawNorm = if (normIdx >= 0) cursor.getString(normIdx) else null
                            val normalized = rawNorm?.takeIf { it.isNotBlank() }
                                ?: PhoneNumberHelper.fastMatchKey(number)
                            val type = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                            val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                            val typeLabel = if (!customLabel.isNullOrBlank()) {
                                customLabel
                            } else {
                                labelCache.getOrPut(type) {
                                    ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                                        context.resources,
                                        type,
                                        null
                                    ).toString()
                                }
                            }
                            builder.phones.add(
                                ContactPhone(
                                    id = if (idIdx >= 0) cursor.getLong(idIdx) else builder.phones.size.toLong(),
                                    number = number,
                                    normalizedNumber = normalized,
                                    type = type,
                                    label = typeLabel
                                )
                            )
                        }
                    }
                }
            }
        }

        // 4. Primary email
        runCatching {
            val emailProjection = arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS
            )
            resolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                emailProjection,
                null,
                null,
                null
            )?.use { cursor ->
                val cidIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                val addrIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                if (cidIdx >= 0 && addrIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val cid = cursor.getLong(cidIdx)
                        val builder = contactsMap[cid] ?: continue
                        if (builder.email == null) {
                            builder.email = cursor.getString(addrIdx)?.takeIf { it.isNotBlank() }
                        }
                    }
                }
            }
        }

        val built = contactsMap.values.map { it.build() }
        cachedContacts = built
        built
    }

    suspend fun getContactById(contactId: Long): ContactSummary? = withContext(Dispatchers.IO) {
        getAllContacts().firstOrNull { it.id == contactId }
    }

    suspend fun lookupCallerByNumber(rawNumber: String): CallerLookupResult? = withContext(Dispatchers.IO) {
        if (!hasReadPermission() || rawNumber.isBlank()) return@withContext null
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(rawNumber)
        )
        val projection = arrayOf(
            ContactsContract.PhoneLookup.CONTACT_ID,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_URI,
            ContactsContract.PhoneLookup.TYPE,
            ContactsContract.PhoneLookup.LABEL
        )
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val contactIdIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.CONTACT_ID)
                    val lookupIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val photoIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_URI)
                    val typeIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.TYPE)
                    val labelIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.LABEL)

                    val type = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val label = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val typeLabel = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        type,
                        label
                    ).toString()
                    CallerLookupResult(
                        contactId = if (contactIdIdx >= 0) cursor.getLong(contactIdIdx) else null,
                        lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx) else null,
                        displayName = if (nameIdx >= 0) cursor.getString(nameIdx) else null,
                        photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null,
                        numberTypeLabel = typeLabel
                    )
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    suspend fun setStarred(contactId: Long, starred: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        val ok = runCatching {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
        if (ok) cachedContacts = null
        ok
    }

    suspend fun setCustomRingtone(contactId: Long, ringtoneUri: String?): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        val ok = runCatching {
            val values = ContentValues().apply {
                if (ringtoneUri.isNullOrBlank()) {
                    putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
                } else {
                    put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
                }
            }
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
        if (ok) cachedContacts = null
        ok
    }

    suspend fun saveContact(draft: ContactDraft): Result<Long> = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) {
            return@withContext Result.failure(SecurityException("Missing WRITE_CONTACTS permission"))
        }
        val result = runCatching {
            val resolver = context.contentResolver
            if (draft.contactId == null) {
                val ops = ArrayList<ContentProviderOperation>()
                val rawContactInsertIndex = 0
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null as String?)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null as String?)
                        .build()
                )
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, draft.firstName.trim())
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, draft.lastName.trim())
                        .build()
                )
                if (draft.phoneNumber.isNotBlank()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, draft.phoneNumber.trim())
                            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, draft.phoneType)
                            .build()
                    )
                }
                if (draft.email.isNotBlank()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, draft.email.trim())
                            .withValue(
                                ContactsContract.CommonDataKinds.Email.TYPE,
                                ContactsContract.CommonDataKinds.Email.TYPE_MOBILE
                            )
                            .build()
                    )
                }
                val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                val rawUri = results.firstOrNull()?.uri
                val rawId = rawUri?.let { ContentUris.parseId(it) } ?: -1L
                val contactId = findContactIdForRawContact(rawId) ?: rawId
                if (draft.starred && contactId > 0) {
                    setStarred(contactId, true)
                }
                contactId
            } else {
                val contactId = draft.contactId
                val rawContactId = findRawContactId(contactId)
                    ?: throw IllegalStateException("Editable raw contact not found")

                val ops = ArrayList<ContentProviderOperation>()
                val hasNameRow = hasDataRow(
                    rawContactId,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                if (hasNameRow) {
                    ops.add(
                        ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                            .withSelection(
                                "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                                arrayOf(
                                    rawContactId.toString(),
                                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                                )
                            )
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, draft.firstName.trim())
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, draft.lastName.trim())
                            .build()
                    )
                } else {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, draft.firstName.trim())
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, draft.lastName.trim())
                            .build()
                    )
                }

                val hasPhoneRow = hasDataRow(
                    rawContactId,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                if (draft.phoneNumber.isNotBlank()) {
                    if (hasPhoneRow) {
                        ops.add(
                            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                                .withSelection(
                                    "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                                    arrayOf(
                                        rawContactId.toString(),
                                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                                    )
                                )
                                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, draft.phoneNumber.trim())
                                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, draft.phoneType)
                                .build()
                        )
                    } else {
                        ops.add(
                            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                                .withValue(
                                    ContactsContract.Data.MIMETYPE,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                                )
                                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, draft.phoneNumber.trim())
                                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, draft.phoneType)
                                .build()
                        )
                    }
                }

                val hasEmailRow = hasDataRow(
                    rawContactId,
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                )
                if (draft.email.isNotBlank()) {
                    if (hasEmailRow) {
                        ops.add(
                            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                                .withSelection(
                                    "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                                    arrayOf(
                                        rawContactId.toString(),
                                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                                    )
                                )
                                .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, draft.email.trim())
                                .build()
                        )
                    } else {
                        ops.add(
                            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                                .withValue(
                                    ContactsContract.Data.MIMETYPE,
                                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                                )
                                .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, draft.email.trim())
                                .withValue(
                                    ContactsContract.CommonDataKinds.Email.TYPE,
                                    ContactsContract.CommonDataKinds.Email.TYPE_MOBILE
                                )
                                .build()
                        )
                    }
                }

                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                setStarred(contactId, draft.starred)
                contactId
            }
        }
        if (result.isSuccess) cachedContacts = null
        result
    }

    suspend fun deleteContact(contactId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        val ok = runCatching {
            val lookupUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.delete(lookupUri, null, null) > 0
        }.getOrDefault(false)
        if (ok) cachedContacts = null
        ok
    }

    private fun findContactIdForRawContact(rawContactId: Long): Long? {
        if (rawContactId <= 0) return null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.CONTACT_ID),
                "${ContactsContract.RawContacts._ID} = ?",
                arrayOf(rawContactId.toString()),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
    }

    private fun findRawContactId(contactId: Long): Long? {
        return runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
    }

    private fun hasDataRow(rawContactId: Long, mimeType: String): Boolean {
        return runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID),
                "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(rawContactId.toString(), mimeType),
                null
            )?.use { c ->
                c.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }

    private class MutableContactBuilder(
        val id: Long,
        val lookupKey: String,
        val displayName: String,
        val photoUri: String?,
        val starred: Boolean,
        val customRingtoneUri: String? = null,
        var firstName: String = "",
        var lastName: String = "",
        var email: String? = null,
        val phones: MutableList<ContactPhone> = mutableListOf(),
        val seenNumbers: HashSet<String> = HashSet(2)
    ) {
        fun build(): ContactSummary {
            val resolvedFirst = firstName.ifBlank {
                displayName.substringBefore(" ", displayName)
            }
            val resolvedLast = lastName.ifBlank {
                if (displayName.contains(" ")) displayName.substringAfter(" ") else ""
            }
            return ContactSummary(
                id = id,
                lookupKey = lookupKey,
                firstName = resolvedFirst,
                lastName = resolvedLast,
                displayName = displayName.ifBlank {
                    listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
                },
                photoUri = photoUri,
                starred = starred,
                phones = phones.toList(),
                email = email,
                customRingtoneUri = customRingtoneUri
            )
        }
    }
}
