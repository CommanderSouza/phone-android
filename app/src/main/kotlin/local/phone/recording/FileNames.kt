// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Names the files after a pattern. The tags are ShizuCallRecorder's, so a pattern made for it works here too. */
object FileNames {
    const val DEFAULT = "{date}_{caller_name}_{phone_number}_{direction}"

    /** What Android's file systems take, less room for the extension and for a number against doubles. */
    private const val MAX_BYTES = 200

    private val dates = mapOf(
        "{date}" to "yyyyMMdd_HHmmss",
        "{date:year}" to "yyyy",
        "{date:month}" to "MM",
        "{date:day}" to "dd",
        "{date:hours}" to "HH",
        "{date:minutes}" to "mm",
        "{date:seconds}" to "ss",
    )
    val tags = dates.keys + listOf("{caller_name}", "{phone_number}", "{direction}")

    /** The file's name without its extension. A name equal to the number is not written twice. */
    fun format(pattern: String, at: LocalDateTime, name: String, number: String, incoming: Boolean): String {
        val values = dates.mapValues { (_, format) -> at.format(DateTimeFormatter.ofPattern(format, Locale.ROOT)) } + mapOf(
            "{caller_name}" to if (name == number) "" else name,
            "{phone_number}" to number,
            "{direction}" to if (incoming) "in" else "out",
        )
        // One pass, so a tag in somebody's name stays text.
        val filled = Regex("\\{[a-z_:]+\\}").replace(pattern) { tag -> values[tag.value] ?: tag.value }
        return clean(filled).ifEmpty { values.getValue("{date}") }
    }

    private fun clean(name: String): String {
        val safe = name
            .replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("_{2,}"), "_")
            .trim(' ', '_', '.')
        var end = safe.length
        while (safe.substring(0, end).toByteArray().size > MAX_BYTES) end = safe.offsetByCodePoints(end, -1)
        return safe.substring(0, end)
    }
}
