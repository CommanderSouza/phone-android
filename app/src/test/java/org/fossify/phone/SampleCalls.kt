// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.phone

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog.Calls
import org.robolectric.Robolectric

/** Made-up calls, in the place of Android's call history. */
class SampleCalls : ContentProvider() {
    private class Call(val name: String?, val number: String, val minutesAgo: Long, val type: Int, val seconds: Int)

    private val calls = listOf(
        Call("Ana Lima", "+5535991230001", 14, Calls.INCOMING_TYPE, 252), Call("Bruno Costa", "+5535991230002", 95, Calls.MISSED_TYPE, 0),
        Call("Bruno Costa", "+5535991230002", 101, Calls.MISSED_TYPE, 0), Call("Bruno Costa", "+5535991230002", 130, Calls.OUTGOING_TYPE, 75),
        Call(null, "+5535991234567", 170, Calls.REJECTED_TYPE, 0), Call("Carla Souza", "+5535991230003", 1500, Calls.OUTGOING_TYPE, 61),
        Call("Ana Lima", "+5535991230001", 1620, Calls.OUTGOING_TYPE, 1210), Call("Daniel Rocha", "+5535991230005", 3000, Calls.INCOMING_TYPE, 33),
        Call("Maria Aparecida Fernanda Cavalcanti", "+5535991230012", 3100, Calls.MISSED_TYPE, 0), Call(null, "+5535991234567", 4500, Calls.OUTGOING_TYPE, 4021),
    )

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        val now = System.currentTimeMillis()
        val rows = if (selection != null) emptyList() else calls.mapIndexed { i, c ->
            mapOf(
                Calls._ID to i + 1, Calls.NUMBER to c.number, Calls.CACHED_NAME to c.name, Calls.DATE to now - c.minutesAgo * 60_000,
                Calls.DURATION to c.seconds, Calls.TYPE to c.type, Calls.PHONE_ACCOUNT_ID to if (i % 2 == 0) "sim1" else "sim2", Calls.NUMBER_PRESENTATION to Calls.PRESENTATION_ALLOWED,
                Calls.CACHED_PHOTO_URI to "",
            )
        }
        val columns = projection ?: arrayOf(Calls._ID)
        return MatrixCursor(columns).apply { rows.forEach { r -> addRow(columns.map { r[it] }) } }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun use() {
            Robolectric.buildContentProvider(SampleCalls::class.java).create(ProviderInfo().apply { authority = "call_log"; name = "Calls"; exported = true })
        }
    }
}
