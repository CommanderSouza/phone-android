// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.provider.MediaStore.Audio
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * The recordings' files, and what the app knows about the call in each. The files go to [DEFAULT_FOLDER], where Android
 * lets an app keep its own without any permission, or to a folder the user picked. Not for the main thread.
 */
class RecordingStore(private val context: Context) {
    private val resolver = context.contentResolver
    private val index = File(context.filesDir, "recordings.json")

    /** Creates an empty file. */
    fun create(name: String, extension: String): Uri {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.removePrefix(".")) ?: "audio/*"
        val folder = RecorderSettings(context).folder
        val uri = if (folder == null) {
            resolver.insert(collection, ContentValues().apply {
                put(Audio.Media.DISPLAY_NAME, name + extension)
                put(Audio.Media.MIME_TYPE, mime)
                put(Audio.Media.RELATIVE_PATH, DEFAULT_FOLDER)
            })
        } else {
            DocumentsContract.createDocument(resolver, documentOf(folder), mime, name + extension)
        }
        return uri ?: throw IOException("The folder took no new file")
    }

    /**
     * Opens a new file for the recorder. A file of the media store is opened by its path: that goes through the storage
     * that all apps see, which another process may write to, while the media store may hand out the file system below it.
     */
    fun open(uri: Uri): ParcelFileDescriptor {
        val file = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("The new file does not open")
        val path = path(uri) ?: return file
        return try {
            ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_WRITE).also { file.close() }
        } catch (e: IOException) {
            RecorderLog.w("No way by the path, taking the media store's", e)
            file
        }
    }

    /** Lets the media store see what was written. */
    fun finished(uri: Uri) {
        path(uri)?.let { MediaScannerConnection.scanFile(context, arrayOf(it), null, null) }
    }

    /** In milliseconds, 0 when it cannot be played. */
    fun length(uri: Uri): Long = try {
        MediaMetadataRetriever().use {
            it.setDataSource(context, uri)
            it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0
        }
    } catch (e: Exception) { // It throws many kinds, all for a file it cannot read.
        RecorderLog.w("Not playable", e)
        0
    }

    fun delete(uri: Uri): Boolean = try {
        if (isDocument(uri)) DocumentsContract.deleteDocument(resolver, uri) else resolver.delete(uri, null, null) > 0
    } catch (e: Exception) { // SecurityException, or whatever a folder's app sends over.
        RecorderLog.w("Not deleted", e)
        false
    }.also { if (it || !exists(uri)) edit { all -> all.filter { entry -> entry.uri != uri.toString() } } }

    fun note(recording: Recording) = edit { all -> all.filter { it.uri != recording.uri } + recording }

    /** All recordings, newest first. */
    fun list(): List<Recording> {
        val found = runCatching { files() }.onFailure { RecorderLog.w("The folder does not open", it) }.getOrDefault(emptyList())
        return mergeRecordings(read(), found) { exists(it.uri.toUri()) }
    }

    private fun files(): List<Recording> {
        val folder = RecorderSettings(context).folder
            ?: return rows(collection, Audio.Media._ID, Audio.Media.DISPLAY_NAME, Audio.Media.DATE_ADDED, Audio.Media.MIME_TYPE, "${Audio.Media.RELATIVE_PATH} = ?", DEFAULT_FOLDER) { id, name, time, _ ->
                foundRecording(ContentUris.withAppendedId(collection, id.toLong()).toString(), name, time * 1000)
            }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        return rows(children, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE) { id, name, time, mime ->
            if (!mime.startsWith("audio/") && mime != "application/ogg") return@rows null
            foundRecording(DocumentsContract.buildDocumentUriUsingTree(folder, id).toString(), name, time)
        }
    }

    private fun rows(
        uri: Uri, id: String, name: String, time: String, mime: String, where: String? = null, argument: String? = null,
        row: (String, String, Long, String) -> Recording?,
    ): List<Recording> = buildList {
        resolver.query(uri, arrayOf(id, name, time, mime), where, argument?.let { arrayOf(it) }, null)?.use {
            while (it.moveToNext()) row(it.getString(0), it.getString(1).orEmpty(), it.getLong(2), it.getString(3).orEmpty())?.let(::add)
        }
    }

    private fun exists(uri: Uri): Boolean = try {
        resolver.openFileDescriptor(uri, "r")?.close() != null
    } catch (_: Exception) { // It is gone, or the folder's permission was taken back.
        false
    }

    private fun path(uri: Uri): String? {
        if (isDocument(uri)) return null
        return resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    private fun isDocument(uri: Uri) = DocumentsContract.isDocumentUri(context, uri)

    private fun documentOf(folder: Uri) = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

    private fun read(): List<Recording> = synchronized(lock) {
        runCatching { Json.decodeFromString<List<Recording>>(index.readText()) }.getOrDefault(emptyList())
    }

    private fun edit(change: (List<Recording>) -> List<Recording>) = synchronized(lock) {
        val new = File(index.path + ".new")
        new.writeText(Json.encodeToString(change(read())))
        new.renameTo(index)
        Unit
    }

    companion object {
        val DEFAULT_FOLDER = "${Environment.DIRECTORY_RECORDINGS}/Calls/"
        private val collection = Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        private val lock = Any()
    }
}
