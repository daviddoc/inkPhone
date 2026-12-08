package io.github.andreygladkov.inkcalendar.events

import android.content.Context
import android.provider.CalendarContract
import io.github.andreygladkov.inkcalendar.R

data class CalendarInfo(
    val id: Long,
    val name: String,
    val account: String,
    val writable: Boolean,
    val accountType: String = "",
) {
    /** Identifies where this calendar syncs from so identically named calendars across accounts stay distinct. */
    fun syncLabel(context: Context): String {
        if (accountType == CalendarContract.ACCOUNT_TYPE_LOCAL) return context.getString(R.string.account_local)
        val provider = providerName(accountType)
        return when {
            account.isNotBlank() && provider != null -> "$account · $provider"
            account.isNotBlank() -> account
            provider != null -> provider
            else -> context.getString(R.string.account_local)
        }
    }

    private companion object {
        fun providerName(type: String): String? {
            if (type.isBlank()) return null
            val lower = type.lowercase()
            return when {
                lower == "com.google" -> "Google"
                "davdroid" in lower || "davx5" in lower || "caldav" in lower || "etesync" in lower -> "CalDAV"
                "exchange" in lower || "outlook" in lower || "microsoft" in lower || lower.endsWith(".eas") -> "Exchange"
                "nextcloud" in lower -> "Nextcloud"
                "samsung" in lower -> "Samsung"
                "yandex" in lower -> "Yandex"
                else -> null
            }
        }
    }
}
