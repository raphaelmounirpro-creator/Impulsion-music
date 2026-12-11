package be.raph.pulse.data.source

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.File
import java.security.MessageDigest

/**
 * Covers resolved by Impulsion Music (embedded, folder, online or chosen by the user), stored as small JPEG files in
 * the app's private storage so they survive restarts and work offline. The total size is bounded: the oldest
 * files are removed first. Audio files are never modified.
 */
class ArtworkStore(private val directory: File, private val maxBytes: Long = 150L * 1024 * 1024) {
    /** Decodes, downsizes and stores [data]. Returns the stored file path, or null when [data] is not an image. */
    fun save(key: String, data: ByteArray): String? {
        if (data.isEmpty() || data.size > MAX_INPUT) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SIDE && bounds.outHeight / (sample * 2) >= SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) decoded.scale((decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1)) else decoded
        directory.mkdirs()
        val target = File(directory, "${hash(key)}.jpg")
        val temporary = File(directory, "${target.name}.tmp")
        temporary.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (bitmap !== decoded) bitmap.recycle()
        decoded.recycle()
        if (!temporary.renameTo(target)) { target.delete(); temporary.renameTo(target) }
        trim()
        return target.absolutePath.takeIf { target.exists() }
    }

    fun contains(path: String?) = path != null && File(path).let { it.parentFile == directory && it.exists() }

    fun sizeBytes(): Long = directory.listFiles()?.sumOf { it.length() } ?: 0L

    fun clear() { directory.listFiles()?.forEach { it.delete() } }

    /** Removes the oldest covers beyond the size limit. */
    fun trim() {
        val files = directory.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { file -> total += file.length(); if (total > maxBytes) file.delete() }
    }

    private fun hash(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    companion object {
        const val SIDE = 600
        const val MAX_INPUT = 16 * 1024 * 1024

        /** Image files placed next to the music, by order of preference. */
        val FOLDER_COVER_NAMES = listOf("cover", "folder", "front", "album", "albumart").flatMap { name -> listOf("jpg", "jpeg", "png").map { "$name.$it" } }

        /** The folder image next to [audioPath], matched without regard to case ("Cover.JPG"). */
        fun folderCover(audioPath: String): File? {
            val folder = File(audioPath).parentFile ?: return null
            val names = try { folder.list() } catch (_: SecurityException) { null } ?: return null
            val byLower = names.associateBy { it.lowercase() }
            return FOLDER_COVER_NAMES.firstNotNullOfOrNull { byLower[it] }?.let { File(folder, it) }?.takeIf { it.canRead() }
        }
    }
}
