// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** One recorded call. What the file itself cannot tell comes from the call; a file from elsewhere has only its name. */
@Serializable
data class Recording(
    val uri: String,
    val file: String,
    /** The caller, empty when nobody in the contacts, or the file's name when the call is not known. */
    val name: String,
    val number: String = "",
    val incoming: Boolean? = null,
    /** In milliseconds since 1970. */
    val startedAt: Long,
    /** In milliseconds, 0 when not known. */
    val length: Long = 0,
)

/** As ShizuCallRecorder names a file unless told otherwise: "20260102_030405.678-0300_in_+5535999990000.ogg". */
private val otherName = Regex("(\\d{8}_\\d{6}\\.\\d{3}[+-]\\d{4})_(in|out)_([+\\d*#]*)(?: \\(\\d+\\))?\\.\\w+")
private val otherDate = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss.SSSZ", Locale.ROOT)

/** A file that this app did not write down: one from ShizuCallRecorder tells its call by its name, any other is just a file. */
fun foundRecording(uri: String, file: String, modified: Long): Recording {
    val (date, direction, number) = otherName.matchEntire(file)?.destructured ?: return Recording(uri, file, file, startedAt = modified)
    val at = try {
        OffsetDateTime.parse(date, otherDate).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        return Recording(uri, file, file, startedAt = modified)
    }
    return Recording(uri, file, name = "", number, incoming = direction == "in", startedAt = at)
}

/**
 * The recordings to show, newest first.
 *
 * @param known What the app wrote down while recording.
 * @param found The files in the folder now.
 * @param exists Asked about a known recording that is not in the folder: it may be in one used before.
 */
fun mergeRecordings(known: List<Recording>, found: List<Recording>, exists: (Recording) -> Boolean): List<Recording> {
    val files = found.associateBy { it.uri }
    val kept = known.mapNotNull { entry ->
        val file = files[entry.uri]
        when {
            file != null -> entry.copy(file = file.file, length = if (entry.length > 0) entry.length else file.length)
            exists(entry) -> entry
            else -> null
        }
    }
    val uris = kept.mapTo(HashSet()) { it.uri }
    return (kept + found.filter { it.uri !in uris }).sortedByDescending { it.startedAt }
}
