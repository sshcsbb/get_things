package io.github.sshcsbb.clipcrate

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException

/** Publishes finished files to the shared Music and Movies folders. Needs no storage permission. */
object MediaSaver {
    private const val FOLDER = "ClipCrate"

    fun mimeOf(file: File): String {
        val ext = file.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            else -> "video/mp4"
        }
    }

    fun save(context: Context, file: File, title: String): Uri {
        val mime = mimeOf(file)
        val audio = mime.startsWith("audio/")
        val collection =
            if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val parent = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val resolver = context.contentResolver

        val values = ContentValues()
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
        values.put(MediaStore.MediaColumns.TITLE, title)
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "$parent/$FOLDER")
        values.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = resolver.insert(collection, values) ?: throw IOException("Could not create the output file")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Could not open the output file")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            val done = ContentValues()
            done.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
