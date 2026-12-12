package be.raph.pulse.data.download

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/** A successful HTTPS answer: the address after redirects and the body. */
internal class HttpsAnswer(val finalUrl: String, val body: ByteArray)

/**
 * GET over HTTPS only. Redirects are followed by Android only within HTTPS; a body larger than [maxBytes] is refused
 * instead of filling memory. Throws [IOException] for any other answer than 2xx.
 */
internal fun httpsGet(url: String, userAgent: String, maxBytes: Int, accept: String? = null): HttpsAnswer =
    httpsStream(url, userAgent, accept) { finalUrl, input -> HttpsAnswer(finalUrl, input.readBounded(maxBytes)) }

/** Opens [url] over HTTPS and hands the body to [read]; the connection is always closed. */
internal fun <T> httpsStream(url: String, userAgent: String, accept: String? = null, read: (String, InputStream) -> T): T {
    require(url.startsWith("https://")) { "Adresse non sécurisée refusée" }
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept-Language", "fr,en;q=0.8")
        accept?.let { connection.setRequestProperty("Accept", it) }
        val code = connection.responseCode
        if (code !in 200..299) throw IOException("Réponse $code de ${connection.url.host}")
        val finalUrl = connection.url.toString()
        if (!finalUrl.startsWith("https://")) throw IOException("Redirection non sécurisée refusée")
        return connection.inputStream.use { read(finalUrl, it) }
    } finally {
        connection.disconnect()
    }
}

/** Reads the whole stream, refusing more than [maxBytes]. */
internal fun InputStream.readBounded(maxBytes: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    copyBounded(output, maxBytes.toLong())
    return output.toByteArray()
}

/** Copies the stream into [output], refusing more than [maxBytes]; returns the number of bytes copied. */
internal fun InputStream.copyBounded(output: OutputStream, maxBytes: Long, onBlock: (ByteArray, Int) -> Unit = { _, _ -> }): Long {
    val buffer = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) return total
        total += read
        if (total > maxBytes) throw IOException("Réponse trop volumineuse")
        onBlock(buffer, read)
        output.write(buffer, 0, read)
    }
}
