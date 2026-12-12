package be.raph.pulse.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/** Shared folder Music/Impulsion, where downloads and conversions are published for the library scanner. */
object MusicFolder {
    const val NAME = "Impulsion"

    /** Copies [file] into Music/Impulsion without replacing an existing file; returns its visible path. */
    fun publish(context: Context, file: File, keep: () -> Boolean = { true }): String {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "audio/*"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$NAME")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri: Uri = resolver.insert(collection, values) ?: throw EngineException("Android a refusé l’enregistrement du fichier.")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: throw EngineException("Écriture impossible dans Musique.")
                check(keep()) { "Publication interrompue" }
                check(resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null) == 1)
            } catch (failure: Exception) {
                resolver.delete(uri, null, null)
                throw failure
            }
            // Android renames the file ("Titre (1).mp3") when the name is taken: report the name it kept.
            val stored = runCatching { resolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } }.getOrNull() ?: file.name
            return "${Environment.DIRECTORY_MUSIC}/$NAME/$stored"
        }
        @Suppress("DEPRECATION")
        val target = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), NAME).apply { mkdirs() }
        var destination = File(target, file.name)
        var n = 1
        while (destination.exists()) destination = File(target, "${file.nameWithoutExtension} ($n).${file.extension}").also { n++ }
        if (!destination.createNewFile()) throw EngineException("Nom de fichier déjà utilisé.")
        try {
            destination.outputStream().use { out -> file.inputStream().use { it.copyTo(out) } }
            check(keep()) { "Publication interrompue" }
        } catch (failure: Exception) {
            destination.delete()
            throw failure
        }
        MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath), arrayOf(mime), null)
        return destination.absolutePath
    }
}
