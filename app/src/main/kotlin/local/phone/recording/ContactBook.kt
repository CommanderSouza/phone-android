// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.SMT_PRIVATE
import org.fossify.commons.models.contacts.Contact

/** Whom a number belongs to: Android's contacts and the private ones of the Contacts app. Not for the main thread. */
class ContactBook(private val context: Context) {
    /** @param ids Everybody with the number, as [idOf] names them. */
    class Match(val name: String, val ids: Set<String>)

    fun find(number: String): Match {
        if (number.isBlank()) return Match("", emptySet())
        val names = mutableListOf<String>()
        val ids = mutableSetOf<String>()
        query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)), PhoneLookup.CONTACT_ID, PhoneLookup.DISPLAY_NAME) { id, name ->
            ids += id
            names += name
        }
        runCatching { MyContactsContentProvider.getContacts(context, context.getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true)) }
            .getOrDefault(emptyList())
            .filter { it.doesHavePhoneNumber(number) }
            .forEach {
                ids += ChosenContact.PRIVATE + it.contactId
                names += it.getNameToDisplay()
            }
        return Match(names.firstOrNull().orEmpty(), ids)
    }

    /** A chosen contact as [find] names it, or null when it was deleted. Android finds a contact by its key even after it was renamed. */
    fun idOf(contact: ChosenContact): String? = when {
        contact.key.startsWith(ChosenContact.PRIVATE) -> contact.key
        else -> runCatching { Contacts.lookupContact(context.contentResolver, Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, contact.key)) }
            .getOrNull()?.lastPathSegment
    }

    fun choose(contact: Contact): ChosenContact? {
        val name = contact.getNameToDisplay()
        if (contact.source == SMT_PRIVATE) return ChosenContact(ChosenContact.PRIVATE + contact.contactId, name)
        var key: String? = null
        query(Uri.withAppendedPath(Contacts.CONTENT_URI, contact.contactId.toString()), Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME) { found, _ -> key = found }
        return key?.let { ChosenContact(it, name) }
    }

    private fun query(uri: Uri, first: String, second: String, onRow: (String, String) -> Unit) {
        runCatching {
            context.contentResolver.query(uri, arrayOf(first, second), null, null, null)?.use {
                while (it.moveToNext()) onRow(it.getString(0).orEmpty(), it.getString(1).orEmpty())
            }
        }.onFailure { RecorderLog.w("The contacts did not answer", it) }
    }
}
