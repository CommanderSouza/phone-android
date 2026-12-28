// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.phone

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import org.robolectric.Robolectric

/** Made-up people, in the place of Android's contacts, and made-up blocked numbers. */
class SamplePeople : ContentProvider() {
    /** One table with the columns the app asks of ContactsContract.Data, so that its own conditions work. */
    private val db = SQLiteDatabase.create(null).apply {
        execSQL("CREATE TABLE data (_id INTEGER PRIMARY KEY, contact_id INTEGER, raw_contact_id INTEGER, starred INTEGER, ${COLUMNS.joinToString()})")
    }

    private fun fill() = NAMES.forEachIndexed { i, name ->
        fun add(mimetype: String, vararg data: Pair<String, String>) = db.insertOrThrow("data", null, ContentValues().apply {
            put("raw_contact_id", i + 1); put("contact_id", i + 1); put("starred", if (i % 3 == 0) 1 else 0); put("mimetype", mimetype)
            put("account_name", "ana@example.com"); put("account_type", "com.example"); put("account_type_and_data_set", "com.example")
            data.forEach { (column, value) -> put(column, value) }
        })
        add(StructuredName.CONTENT_ITEM_TYPE, StructuredName.GIVEN_NAME to name.substringBefore(' '), StructuredName.FAMILY_NAME to name.substringAfter(' '))
        add(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to number(i), Phone.NORMALIZED_NUMBER to number(i), Phone.TYPE to "2")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        if (uri.authority == BLOCKED) {
            val columns = projection ?: arrayOf("_id", "original_number")
            return MatrixCursor(columns).apply {
                listOf("+5535991230077", "+5511988880000", "0800 123 4567").forEachIndexed { i, number -> addRow(columns.map { if (it == "_id") i + 1L else number }) }
            }
        }
        val kind = when (uri.path) {
            "/data", "/raw_contacts" -> null
            "/data/phones" -> Phone.CONTENT_ITEM_TYPE
            else -> return MatrixCursor(projection ?: arrayOf("_id"))
        }
        val where = listOfNotNull(selection?.let { "($it)" }, kind?.let { "mimetype = '$it'" }).joinToString(" AND ")
        return db.query("data", projection, where, args, null, null, order)
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        private const val BLOCKED = "com.android.blockednumber"
        private val COLUMNS = listOf(
            "mimetype", "account_name", "account_type", "account_type_and_data_set", "custom_ringtone",
            "photo_uri", "photo_thumb_uri", "is_primary", "lookup",
        ) + (1..15).map { "data$it" }

        val NAMES = listOf(
            "Ana Lima", "Bruno Costa", "Carla Souza", "Daniel Rocha", "Elisa Martins", "Felipe Alves", "Gabriela Dias", "Helena Prado", "Igor Nunes",
            "Julia Ramos", "Lucas Teixeira", "Maria Aparecida Fernanda Cavalcanti", "Nina Barros", "Otto Freitas", "Paula Reis", "Rafael Moura",
        )

        fun number(i: Int) = "+55359912300%02d".format(i + 1)

        fun use() = listOf("com.android.contacts", BLOCKED).forEach { name ->
            val info = ProviderInfo().apply { authority = name; this.name = name; exported = true }
            Robolectric.buildContentProvider(SamplePeople::class.java).create(info).get().fill()
        }
    }
}
