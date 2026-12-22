package local.phone.android

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import local.escale.integration.EscaleProvider
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.hasPermission
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.PERMISSION_READ_CALL_LOG
import org.fossify.commons.helpers.PERMISSION_READ_CONTACTS
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.extensions.config
import org.fossify.phone.helpers.Converters
import org.fossify.phone.helpers.RecentsHelper
import org.fossify.phone.models.RecentCall
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * What Escale's widget of calls can ask here: `recent`, with a `limit`, gives the newest calls, those in a row with the
 * same number as one, and the favorite contacts, in the order they have in this app.
 *
 * Escale calls through Android, with its own permission: nothing here places a call.
 */
class ShareWithEscale : EscaleProvider() {
    override fun answer(context: Context, method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "recent") return null
        val ready = context.hasPermission(PERMISSION_READ_CALL_LOG) && context.hasPermission(PERMISSION_READ_CONTACTS)
        val answer = Bundle().apply { putBoolean("ready", ready) }
        if (ready) {
            answer.calls(context, calls(context, extras?.getInt("limit", 5) ?: 5))
            answer.favorites(favorites(context))
        }
        return answer
    }

    private fun Bundle.calls(context: Context, calls: List<RecentCall>) {
        // Without a number there is nobody to call back, but the call is still worth knowing of
        putStringArray("numbers", calls.map { if (it.isUnknownNumber) "" else it.phoneNumber }.toTypedArray())
        putStringArray("names", calls.map { context.name(it) }.toTypedArray())
        putLongArray("times", calls.map { it.startTS }.toLongArray())
        putIntArray("types", calls.map { it.type }.toIntArray())
        putIntArray("counts", calls.map { it.groupedCalls?.size ?: 1 }.toIntArray())
    }

    private fun Bundle.favorites(contacts: List<Contact>) {
        putStringArray("favoriteNames", contacts.map { it.getNameToDisplay() }.toTypedArray())
        putStringArray("favoriteNumbers", contacts.map { c -> (c.phoneNumbers.firstOrNull { it.isPrimary } ?: c.phoneNumbers.first()).value }.toTypedArray())
        // Escale can open Android's pictures by itself; those of private contacts stay here
        putStringArray("favoritePhotos", contacts.map { c -> c.thumbnailUri.takeIf { it.startsWith(ContactsContract.AUTHORITY_URI.toString()) }.orEmpty() }.toTypedArray())
    }

    private fun calls(context: Context, limit: Int): List<RecentCall> {
        val calls = CompletableFuture<List<RecentCall>>()
        // More than asked, as those in a row become one
        RecentsHelper(context).getGroupedRecentCalls(queryLimit = limit * CALLS_IN_A_ROW, callback = calls::complete)
        return calls.get(TIMEOUT, TimeUnit.SECONDS).take(limit)
    }

    private fun favorites(context: Context): List<Contact> {
        val found = CompletableFuture<List<Contact>>()
        ContactsHelper(context).getContacts(showOnlyContactsWithNumbers = true) { contacts -> found.complete(contacts.filter { it.starred == 1 }) }
        val private = MyContactsContentProvider.getContacts(context, context.getMyContactsCursor(favoritesOnly = true, withPhoneNumbersOnly = true))
        val favorites = (found.get(TIMEOUT, TimeUnit.SECONDS) + private).filter { it.phoneNumbers.isNotEmpty() }
        val order = context.config.favoritesContactsOrder
        if (!context.config.isCustomOrderSelected || order.isEmpty()) return favorites.take(FAVORITES)
        val places = Converters().jsonToStringList(order).withIndex().associate { it.value to it.index }
        return favorites.sortedBy { places[it.contactId.toString()] ?: Int.MAX_VALUE }.take(FAVORITES)
    }

    companion object {
        private const val TIMEOUT = 4L
        private const val FAVORITES = 10
        private const val CALLS_IN_A_ROW = 4

        /** Has Escale ask again when the calls or the contacts change; each call wakes this app, so none is missed. */
        fun follow(context: Context) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = changed(context)
            }
            for ((uri, permission) in mapOf(CallLog.Calls.CONTENT_URI to PERMISSION_READ_CALL_LOG, ContactsContract.Contacts.CONTENT_URI to PERMISSION_READ_CONTACTS)) {
                if (context.hasPermission(permission)) context.contentResolver.registerContentObserver(uri, true, observer)
            }
        }
    }
}
