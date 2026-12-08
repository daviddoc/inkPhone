package io.github.andreygladkov.inkphone.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.PhoneLookup
import android.provider.ContactsContract.RawContacts
import io.github.andreygladkov.inkphone.contacts.AccountRef

object ContactLookup {
    data class Match(
        val contactId: Long,
        val name: String,
        val accounts: Set<AccountRef> = emptySet(),
    )

    fun find(context: Context, number: String): Match? {
        if (number.isBlank() || context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        var firstId = -1L
        var firstName = ""
        val contactIds = LinkedHashSet<Long>()
        context.contentResolver.query(uri, arrayOf(PhoneLookup._ID, PhoneLookup.DISPLAY_NAME), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                if (firstId < 0) {
                    firstId = id
                    firstName = cursor.getString(1).orEmpty()
                }
                contactIds += id
            }
        }
        if (firstId < 0) return null
        val accounts = accountsFor(context, contactIds)
        return Match(firstId, firstName, accounts)
    }

    private fun accountsFor(context: Context, contactIds: Set<Long>): Set<AccountRef> {
        if (contactIds.isEmpty()) return emptySet()
        val accounts = LinkedHashSet<AccountRef>()
        val placeholders = contactIds.joinToString(",") { "?" }
        val args = contactIds.map { it.toString() }.toTypedArray()
        context.contentResolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME),
            "${RawContacts.CONTACT_ID} IN ($placeholders) AND ${RawContacts.DELETED}=0",
            args,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                accounts += AccountRef(cursor.getString(0), cursor.getString(1))
            }
        }
        return accounts
    }
}
