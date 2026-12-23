// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.serialization.json.Json
import local.phone.recording.plan.RecordingCodec
import local.phone.recording.plan.RecordingSource

/** The recorder's own settings, beside Phone's. */
class RecorderSettings(context: Context) {
    private val prefs = context.getSharedPreferences("call_recording", Context.MODE_PRIVATE)

    fun rules() = AutoRules(direction(INCOMING), direction(OUTGOING), ignoreHidden)

    fun direction(name: String) = DirectionRules(
        on = prefs.getBoolean("$name.on", false),
        who = Who.entries.find { it.name == prefs.getString("$name.who", null) } ?: Who.Everyone,
        chosen = runCatching { Json.decodeFromString<List<ChosenContact>>(prefs.getString("$name.chosen", null).orEmpty()) }.getOrDefault(emptyList()),
    )

    fun setDirection(name: String, rules: DirectionRules) = prefs.edit {
        putBoolean("$name.on", rules.on)
        putString("$name.who", rules.who.name)
        putString("$name.chosen", Json.encodeToString(rules.chosen))
    }

    var ignoreHidden: Boolean
        get() = prefs.getBoolean("ignore_hidden", true)
        set(value) = prefs.edit { putBoolean("ignore_hidden", value) }

    /** A folder picked by the user, or null for [RecordingStore.DEFAULT_FOLDER]. */
    var folder: Uri?
        get() = prefs.getString("folder", null)?.toUri()
        set(value) = prefs.edit { putString("folder", value?.toString()) }

    var codec: RecordingCodec
        get() = RecordingCodec.fromKey(prefs.getString("codec", null))
        set(value) = prefs.edit { putString("codec", value.key) }

    /** Which of [RecordingCodec.bitRates]. */
    var quality: Int
        get() = prefs.getInt("quality", 1).coerceIn(codec.bitRates.indices)
        set(value) = prefs.edit { putInt("quality", value) }

    var source: RecordingSource
        get() = RecordingSource.fromKey(prefs.getString("source", null))
        set(value) = prefs.edit { putString("source", value.key) }

    var split: Boolean
        get() = prefs.getBoolean("split", false)
        set(value) = prefs.edit { putBoolean("split", value) }

    var fileName: String
        get() = prefs.getString("file_name", null) ?: FileNames.DEFAULT
        set(value) = prefs.edit { putString("file_name", value) }

    companion object {
        const val INCOMING = "incoming"
        const val OUTGOING = "outgoing"
    }
}
