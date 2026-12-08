package io.github.andreygladkov.inkphone.contacts

import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.provider.ContactsContract
import android.provider.ContactsContract.RawContacts
import androidx.core.content.edit
import io.github.andreygladkov.ink.inkPrefs
import io.github.andreygladkov.inkphone.R
import io.github.andreygladkov.inkphone.canReadContacts

data class ContactLabel(
    val id: String,
    val name: String,
    val accounts: Set<AccountRef> = emptySet(),
)

object ContactLabelsCodec {
    fun encode(labels: List<ContactLabel>): String = labels.joinToString("\n") { label ->
        buildList {
            add(escape(label.id))
            add(escape(label.name))
            label.accounts.forEach { account ->
                add("${escape(account.type.orEmpty())},${escape(account.name.orEmpty())}")
            }
        }.joinToString("|")
    }

    fun decode(raw: String): List<ContactLabel> {
        if (raw.isEmpty()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            if (line.isEmpty()) return@mapNotNull null
            val parts = splitEscaped(line, '|')
            if (parts.size < 2) return@mapNotNull null
            val id = unescape(parts[0])
            val name = unescape(parts[1])
            if (id.isEmpty()) return@mapNotNull null
            val accounts = parts.drop(2).mapNotNull { encodedAccount ->
                val pair = splitEscaped(encodedAccount, ',')
                if (pair.size < 2) return@mapNotNull null
                val type = unescape(pair[0]).ifEmpty { null }
                val accountName = unescape(pair[1]).ifEmpty { null }
                AccountRef(type, accountName)
            }.toSet()
            ContactLabel(id, name, accounts)
        }
    }

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '|' -> append("\\p")
                ',' -> append("\\c")
                else -> append(ch)
            }
        }
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    'p' -> append('|')
                    'c' -> append(',')
                    else -> append(value[i + 1])
                }
                i += 2
            } else {
                append(ch)
                i++
            }
        }
    }

    private fun splitEscaped(input: String, delimiter: Char): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var escaped = false
        for (ch in input) {
            if (escaped) {
                current.append('\\').append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == delimiter) {
                result += current.toString()
                current.setLength(0)
            } else {
                current.append(ch)
            }
        }
        if (escaped) current.append('\\')
        result += current.toString()
        return result
    }
}

object ContactLabelStore {
    const val PREF_LABELS = "contacts_labels"
    const val PREF_SELECTED_LABEL = "contacts_selected_label"
    const val PREF_CALL_LABEL_SCALE = "call_label_scale"
    const val ID_PERSONAL = "personal"
    const val ID_WORK = "work"

    val CALL_LABEL_SCALES = listOf(1.2f, 1.6f, 2.0f, 2.6f)
    const val DEFAULT_CALL_LABEL_SCALE = 1.6f

    fun defaultLabels(personalName: String, workName: String): List<ContactLabel> = listOf(
        ContactLabel(ID_PERSONAL, personalName),
        ContactLabel(ID_WORK, workName),
    )

    fun load(prefs: SharedPreferences, personalName: String, workName: String): List<ContactLabel> {
        if (!prefs.contains(PREF_LABELS)) return defaultLabels(personalName, workName)
        return ContactLabelsCodec.decode(prefs.getString(PREF_LABELS, "").orEmpty())
    }

    fun load(context: Context): List<ContactLabel> =
        load(context.inkPrefs(), context.getString(R.string.label_personal), context.getString(R.string.label_work))

    fun save(prefs: SharedPreferences, labels: List<ContactLabel>) {
        prefs.edit { putString(PREF_LABELS, ContactLabelsCodec.encode(labels)) }
    }

    fun add(context: Context, rawName: String): ContactLabel? {
        val name = rawName.trim()
        if (name.isEmpty()) return null
        val prefs = context.inkPrefs()
        val existing = load(context)
        val created = ContactLabel(uniqueId(existing), name)
        save(prefs, existing + created)
        return created
    }

    fun rename(context: Context, id: String, rawName: String) {
        val prefs = context.inkPrefs()
        val updated = load(context).map { label ->
            if (label.id == id) label.copy(name = rawName.trim()) else label
        }
        save(prefs, updated)
    }

    fun delete(context: Context, id: String) {
        val prefs = context.inkPrefs()
        val updated = load(context).filterNot { it.id == id }
        save(prefs, updated)
        if (selectedFilterId(prefs) == id) setSelectedFilterId(prefs, null)
    }

    fun toggleAccount(context: Context, labelId: String, account: AccountRef): Boolean {
        val prefs = context.inkPrefs()
        var assigned = false
        val updated = load(context).map { label ->
            if (label.id != labelId) label else {
                val next = label.accounts.toMutableSet()
                assigned = next.add(account)
                if (!assigned) next.remove(account)
                label.copy(accounts = next)
            }
        }
        save(prefs, updated)
        return assigned
    }

    fun selectedFilterId(prefs: SharedPreferences): String? =
        prefs.getString(PREF_SELECTED_LABEL, null)?.takeIf { it.isNotBlank() }

    fun setSelectedFilterId(prefs: SharedPreferences, id: String?) {
        prefs.edit {
            if (id.isNullOrBlank()) remove(PREF_SELECTED_LABEL) else putString(PREF_SELECTED_LABEL, id)
        }
    }

    fun matchingLabels(labels: List<ContactLabel>, accounts: Set<AccountRef>): List<ContactLabel> {
        if (accounts.isEmpty()) return emptyList()
        return labels.filter { label -> label.name.isNotBlank() && label.accounts.any { it in accounts } }
    }

    fun labelText(labels: List<ContactLabel>, accounts: Set<AccountRef>): String? =
        matchingLabels(labels, accounts)
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }

    fun labelTextFor(context: Context, accounts: Set<AccountRef>): String? =
        labelText(load(context), accounts)

    fun callLabelScale(prefs: SharedPreferences): Float =
        prefs.getFloat(PREF_CALL_LABEL_SCALE, DEFAULT_CALL_LABEL_SCALE)
            .takeIf { it in CALL_LABEL_SCALES } ?: DEFAULT_CALL_LABEL_SCALE

    fun saveCallLabelScale(prefs: SharedPreferences, scale: Float) {
        prefs.edit { putFloat(PREF_CALL_LABEL_SCALE, scale) }
    }

    fun availableAccounts(context: Context): List<AccountRef> {
        val accounts = LinkedHashSet<AccountRef>()
        if (context.canReadContacts()) {
            runCatching {
                context.contentResolver.query(
                    RawContacts.CONTENT_URI,
                    arrayOf(RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME),
                    "${RawContacts.DELETED}=0",
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        accounts += AccountRef(cursor.getString(0), cursor.getString(1))
                    }
                }
            }
        }
        val contactAccountTypes = runCatching {
            ContentResolver.getSyncAdapterTypes().orEmpty()
                .filter { it.authority == ContactsContract.AUTHORITY }
                .map { it.accountType }
                .toSet()
        }.getOrDefault(emptySet())
        runCatching {
            AccountManager.get(context).accounts
                .filter { it.type in contactAccountTypes }
                .forEach { accounts += AccountRef(it.type, it.name) }
        }
        accounts += ContactWriter.LOCAL
        val formatter = AccountLabels(context)
        return accounts.sortedWith(
            compareBy<AccountRef> { if (it.type == null) 1 else 0 }
                .thenBy { formatter.label(it).lowercase() },
        )
    }

    private fun uniqueId(existing: List<ContactLabel>): String {
        val used = existing.map { it.id }.toSet()
        var candidate = "label_${System.currentTimeMillis()}"
        var suffix = 1
        while (candidate in used) {
            candidate = "label_${System.currentTimeMillis()}_${suffix++}"
        }
        return candidate
    }
}
