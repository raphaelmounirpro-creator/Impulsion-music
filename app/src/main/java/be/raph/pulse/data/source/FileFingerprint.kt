package be.raph.pulse.data.source

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * Content fingerprints of audio files.
 *
 * The quick fingerprint hashes the size, the first and the last [EDGE] bytes: a new or modified file is no longer
 * read in full. The full SHA-256 is still the fingerprint of rows created before version 1.2 (kept in Track.sha256);
 * it is computed only to recognise such a row or to tell apart two files sharing a quick fingerprint.
 */
object FileFingerprint {
    private const val PREFIX = "q1:"
    const val EDGE = 1024 * 1024

    fun isQuick(fingerprint: String) = fingerprint.startsWith(PREFIX)

    /** A fingerprint written before quick fingerprints existed: it is the file's full SHA-256. */
    fun isLegacy(fingerprint: String) = fingerprint.isNotEmpty() && !isQuick(fingerprint)

    fun quick(file: File): String = file.inputStream().use { quick(it, file.length()) }

    /** Reads at most 2 × [EDGE] bytes of a stream of [size] bytes; files up to that size are hashed whole. */
    fun quick(input: InputStream, size: Long): String {
        if (size < 0) throw IOException("Taille du fichier inconnue")
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ByteArray(8) { (size ushr (56 - 8 * it)).toByte() })
        if (size <= 2L * EDGE) {
            digest.update(input.readExactly(size.toInt()))
        } else {
            digest.update(input.readExactly(EDGE))
            input.skipExactly(size - 2L * EDGE)
            digest.update(input.readExactly(EDGE))
        }
        return PREFIX + digest.digest().hex()
    }

    /** SHA-256 of the whole stream; [beforeBlock] runs before each block, to let a scan be cancelled. */
    fun full(input: InputStream, beforeBlock: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            beforeBlock()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return digest.digest().hex()
    }

    fun full(file: File): String = file.inputStream().use { full(it) }

    private fun InputStream.readExactly(count: Int): ByteArray {
        val bytes = ByteArray(count)
        var done = 0
        while (done < count) {
            val read = read(bytes, done, count - done)
            if (read < 0) throw IOException("Fichier plus court que prévu")
            done += read
        }
        return bytes
    }

    private fun InputStream.skipExactly(count: Long) {
        var left = count
        while (left > 0) {
            val skipped = skip(left)
            if (skipped > 0) left -= skipped
            else if (read() < 0) throw IOException("Fichier plus court que prévu") else left--
        }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
