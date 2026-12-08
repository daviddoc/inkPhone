package io.github.andreygladkov.inkphone.contacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContactLabelsTest {
    private val gmail = AccountRef("com.google", "ana@gmail.com")
    private val outlook = AccountRef("com.microsoft.office.outlook.USER_ACCOUNT", "ana@empresa.com")
    private val local = AccountRef(null, null)

    @Test
    fun codecRoundTripsLabelsAndSpecialCharacters() {
        val original = listOf(
            ContactLabel("personal", "Personal", setOf(gmail, local)),
            ContactLabel("work", "Trabajo | VIP, \\ 1", setOf(outlook)),
            ContactLabel("empty", "Familia", emptySet()),
        )
        val encoded = ContactLabelsCodec.encode(original)
        val decoded = ContactLabelsCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun labelTextMatchesSingleAndMultipleLabels() {
        val labels = listOf(
            ContactLabel("personal", "Personal", setOf(gmail, local)),
            ContactLabel("work", "Trabajo", setOf(outlook)),
            ContactLabel("vip", "Clientes", setOf(outlook)),
        )
        assertEquals("Personal", ContactLabelStore.labelText(labels, setOf(gmail)))
        assertEquals("Trabajo · Clientes", ContactLabelStore.labelText(labels, setOf(outlook)))
        assertNull(ContactLabelStore.labelText(labels, setOf(AccountRef("other", "x@y.com"))))
        assertNull(ContactLabelStore.labelText(labels, emptySet()))
    }

    @Test
    fun contactListFiltersAutomaticallyByAssignedAccount() {
        val contacts = listOf(
            ContactSummary(1, "k1", "Carlos", "Carlos", false, true, listOf("+34600111111"), setOf(gmail)),
            ContactSummary(2, "k2", "Lucía", "Lucía", false, true, listOf("+34600222222"), setOf(outlook)),
            ContactSummary(3, "k3", "Nuevo Outlook", "Nuevo Outlook", false, true, listOf("+34600333333"), setOf(outlook)),
            ContactSummary(4, "k4", "Local", "Local", false, true, listOf("+34600444444"), setOf(local)),
        )

        val workContacts = ContactList.build(contacts, ContactListOptions(requiredAccounts = setOf(outlook)))
        assertEquals(listOf("Lucía", "Nuevo Outlook"), workContacts.map { it.displayName })

        val personalContacts = ContactList.build(contacts, ContactListOptions(requiredAccounts = setOf(gmail, local)))
        assertEquals(listOf("Carlos", "Local"), personalContacts.map { it.displayName })

        val unassignedLabelContacts = ContactList.build(contacts, ContactListOptions(requiredAccounts = emptySet()))
        assertEquals(emptyList(), unassignedLabelContacts)

        val allContacts = ContactList.build(contacts, ContactListOptions(requiredAccounts = null))
        assertEquals(4, allContacts.size)
    }
}
