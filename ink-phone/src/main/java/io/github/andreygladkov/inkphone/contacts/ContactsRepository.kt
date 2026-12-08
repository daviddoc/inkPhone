package io.github.andreygladkov.inkphone.contacts

import android.content.ContentResolver
import android.database.Cursor
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.SipAddress
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import android.telephony.PhoneNumberUtils

class ContactsRepository(private val resolver: ContentResolver) {

    fun loadSummaries(): List<ContactSummary> {
        val numbers = HashMap<Long, MutableList<String>>()
        val searchFields = HashMap<Long, LinkedHashSet<String>>()
        val groupTitles = loadGroupTitles()
        val dataProjection = arrayOf(
            Data.CONTACT_ID,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
            Data.DATA4,
            Data.DATA5,
            Data.DATA6,
            Data.DATA7,
            Data.DATA8,
            Data.DATA9,
            Data.DATA10,
        )
        val selection = "${Data.MIMETYPE} IN (${SEARCHABLE_MIMETYPES.joinToString(",") { "?" }})"
        query(Data.CONTENT_URI, dataProjection, selection, SEARCHABLE_MIMETYPES) { cursor ->
            val contactId = cursor.getLong(0)
            val mimeType = cursor.getString(1) ?: return@query
            fun addField(columnIndex: Int) {
                val value = cursor.getString(columnIndex)?.trim()?.takeIf { it.isNotEmpty() } ?: return
                searchFields.getOrPut(contactId) { LinkedHashSet() }.add(value)
            }
            when (mimeType) {
                Phone.CONTENT_ITEM_TYPE -> {
                    cursor.getString(2)?.let { number ->
                        numbers.getOrPut(contactId) { ArrayList() }.add(number)
                    }
                    addField(4) // Phone.LABEL
                }
                Email.CONTENT_ITEM_TYPE -> {
                    addField(2) // Email.ADDRESS
                    addField(4) // Email.LABEL
                }
                Organization.CONTENT_ITEM_TYPE -> {
                    addField(2) // COMPANY
                    addField(4) // LABEL
                    addField(5) // TITLE
                    addField(6) // DEPARTMENT
                    addField(7) // JOB_DESCRIPTION
                    addField(8) // SYMBOL
                    addField(9) // PHONETIC_NAME
                    addField(10) // OFFICE_LOCATION
                }
                Note.CONTENT_ITEM_TYPE -> addField(2)
                StructuredPostal.CONTENT_ITEM_TYPE -> {
                    addField(2) // FORMATTED_ADDRESS
                    addField(4) // LABEL
                    addField(5) // STREET
                    addField(6) // POBOX
                    addField(7) // NEIGHBORHOOD
                    addField(8) // CITY
                    addField(9) // REGION
                    addField(10) // POSTCODE
                    addField(11) // COUNTRY
                }
                Nickname.CONTENT_ITEM_TYPE -> {
                    addField(2) // NAME
                    addField(4) // LABEL
                }
                StructuredName.CONTENT_ITEM_TYPE -> {
                    addField(2) // DISPLAY_NAME
                    addField(3) // GIVEN_NAME
                    addField(4) // FAMILY_NAME
                    addField(5) // PREFIX
                    addField(6) // MIDDLE_NAME
                    addField(7) // SUFFIX
                    addField(8) // PHONETIC_GIVEN_NAME
                    addField(9) // PHONETIC_MIDDLE_NAME
                    addField(10) // PHONETIC_FAMILY_NAME
                }
                Website.CONTENT_ITEM_TYPE,
                Relation.CONTENT_ITEM_TYPE,
                SipAddress.CONTENT_ITEM_TYPE,
                Event.CONTENT_ITEM_TYPE,
                -> {
                    addField(2)
                    addField(4)
                }
                Im.CONTENT_ITEM_TYPE -> {
                    addField(2) // DATA
                    addField(4) // LABEL
                    addField(7) // CUSTOM_PROTOCOL
                }
                GroupMembership.CONTENT_ITEM_TYPE -> {
                    val groupId = cursor.getString(2)?.toLongOrNull() ?: return@query
                    val title = groupTitles[groupId]?.takeIf { it.isNotBlank() } ?: return@query
                    searchFields.getOrPut(contactId) { LinkedHashSet() }.add(title)
                }
            }
        }
        val accounts = loadAccounts(null)
        val contacts = ArrayList<ContactSummary>()
        val projection = arrayOf(
            Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY,
            Contacts.DISPLAY_NAME_ALTERNATIVE, Contacts.STARRED, Contacts.HAS_PHONE_NUMBER,
        )
        query(Contacts.CONTENT_URI, projection) { cursor ->
            val id = cursor.getLong(0)
            val name = cursor.getString(2).orEmpty()
            contacts += ContactSummary(
                id = id,
                lookupKey = cursor.getString(1).orEmpty(),
                name = name,
                nameAlternative = cursor.getString(3) ?: name,
                starred = cursor.getInt(4) != 0,
                hasPhone = cursor.getInt(5) != 0,
                numbers = numbers[id].orEmpty(),
                accounts = accounts[id].orEmpty().toSet(),
                searchFields = searchFields[id]?.toList().orEmpty(),
            )
        }
        return contacts
    }

    fun loadDetails(contactId: Long): ContactDetails? {
        var name: String? = null
        var starred = false
        query(Contacts.CONTENT_URI, arrayOf(Contacts.DISPLAY_NAME_PRIMARY, Contacts.STARRED), "${Contacts._ID}=?", arrayOf(contactId.toString())) {
            name = it.getString(0).orEmpty()
            starred = it.getInt(1) != 0
        }
        val displayName = name ?: return null
        val phones = LinkedHashMap<String, PhoneEntry>()
        val emails = LinkedHashSet<String>()
        val projection = arrayOf(Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.IS_SUPER_PRIMARY, Data._ID)
        val selection = "${Data.CONTACT_ID}=? AND ${Data.MIMETYPE} IN (?,?)"
        val args = arrayOf(contactId.toString(), Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE)
        query(Data.CONTENT_URI, projection, selection, args) { cursor ->
            val value = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: return@query
            when (cursor.getString(0)) {
                Phone.CONTENT_ITEM_TYPE -> {
                    val key = PhoneNumberUtils.normalizeNumber(value).ifEmpty { value }
                    val entry = PhoneEntry(cursor.getLong(5), value, cursor.getInt(2), cursor.getString(3), cursor.getInt(4) != 0)
                    val existing = phones[key]
                    phones[key] = if (existing == null || entry.isDefault && !existing.isDefault) entry else existing
                }
                Email.CONTENT_ITEM_TYPE -> emails += value
            }
        }
        return ContactDetails(
            id = contactId,
            name = displayName,
            phones = phones.values.toList(),
            emails = emails.toList(),
            accounts = loadAccounts(contactId)[contactId].orEmpty().distinct(),
            starred = starred,
        )
    }

    private fun loadGroupTitles(): Map<Long, String> {
        val titles = HashMap<Long, String>()
        runCatching {
            query(
                Groups.CONTENT_URI,
                arrayOf(Groups._ID, Groups.TITLE),
                "${Groups.DELETED}=0",
            ) { cursor ->
                val title = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: return@query
                titles[cursor.getLong(0)] = title
            }
        }
        return titles
    }

    private fun loadAccounts(contactId: Long?): Map<Long, List<AccountRef>> {
        val accounts = HashMap<Long, MutableList<AccountRef>>()
        val selection = buildString {
            append("${RawContacts.DELETED}=0")
            if (contactId != null) append(" AND ${RawContacts.CONTACT_ID}=?")
        }
        val args = contactId?.let { arrayOf(it.toString()) }
        query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME), selection, args) { cursor ->
            accounts.getOrPut(cursor.getLong(0)) { ArrayList() }.add(AccountRef(cursor.getString(1), cursor.getString(2)))
        }
        return accounts
    }

    private fun query(
        uri: android.net.Uri,
        projection: Array<String>,
        selection: String? = null,
        args: Array<String>? = null,
        row: (Cursor) -> Unit,
    ) {
        resolver.query(uri, projection, selection, args, null)?.use { cursor ->
            while (cursor.moveToNext()) row(cursor)
        }
    }

    private companion object {
        val SEARCHABLE_MIMETYPES = arrayOf(
            Phone.CONTENT_ITEM_TYPE,
            Email.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Nickname.CONTENT_ITEM_TYPE,
            StructuredName.CONTENT_ITEM_TYPE,
            Website.CONTENT_ITEM_TYPE,
            Relation.CONTENT_ITEM_TYPE,
            Im.CONTENT_ITEM_TYPE,
            SipAddress.CONTENT_ITEM_TYPE,
            Event.CONTENT_ITEM_TYPE,
            GroupMembership.CONTENT_ITEM_TYPE,
        )
    }
}
