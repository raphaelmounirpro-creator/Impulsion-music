package be.raph.pulse.data.download

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebStorage
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume

/** One row read in the public Spotify player; [item] is null for a title Spotify shows as unavailable. */
internal data class SpotifyRow(val position: Int, val item: ImportItem?)

/** Parses one snapshot returned by spotify_playlist.js: total count and the rows currently rendered. */
internal fun parseSpotifySnapshot(json: String, album: String = ""): Pair<Int, List<SpotifyRow>>? {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val rows = root.optJSONArray("rows")?.objects().orEmpty().mapNotNull { row ->
        val position = row.optInt("position", -1).takeIf { it >= 1 } ?: return@mapNotNull null
        val id = row.optString("path").removePrefix("/track/").takeIf { Regex("[A-Za-z0-9]{22}").matches(it) }
        val title = row.optString("title").trim()
        val item = if (id == null || title.isBlank()) null else ImportItem(
            key = "spotify:track:$id",
            title = title,
            artist = row.optString("artists").replace(' ', ' ').trim(),
            album = album,
            durationMs = (row.optDouble("seconds", 0.0).takeUnless(Double::isNaN) ?: 0.0).times(1000).toLong(),
        )
        SpotifyRow(position, item)
    }
    return root.optInt("count", 0) to rows
}

/**
 * Reads a public Spotify playlist beyond the 100 titles of the embed page, as AudioForge does: the public web
 * player is opened in a hidden WebView, without account, and its list is scrolled and read row by row.
 * Navigation is limited to open.spotify.com. Returns null when the player does not show the list.
 */
class SpotifyWebReader(private val context: Context) {
    private val script by lazy { context.assets.open("spotify_playlist.js").bufferedReader().use { it.readText() }.trim() }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun read(playlistUrl: String, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<ImportItem>? = withContext(Dispatchers.Main) {
        val view = WebView(context)
        try {
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.userAgentString = DESKTOP_AGENT
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host != "open.spotify.com"
                // A crashed page renderer must not close the app: the reader then gives up and keeps 100 titles.
                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail) = true
            }
            // A desktop-sized layout so the player renders its track list.
            view.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1280, 1600)
            view.loadUrl(playlistUrl)
            withTimeoutOrNull(TOTAL_TIMEOUT_MS) { collect(view, onProgress) }
        } finally {
            view.stopLoading()
            // Cookies, page storage and cache left by the Spotify player are not kept (this is the app's only WebView).
            view.clearCache(true)
            view.destroy()
            CookieManager.getInstance().apply { removeAllCookies(null); flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }

    private suspend fun collect(view: WebView, onProgress: (Int, Int) -> Unit): List<ImportItem>? {
        val rows = sortedMapOf<Int, ImportItem?>()
        var count = 0
        var stalled = 0
        var waited = 0
        while (true) {
            delay(POLL_MS)
            val snapshot = evaluate(view, "($script)(null)")?.let { parseSpotifySnapshot(it) }
            if (snapshot == null) {
                if (++waited * POLL_MS > LOAD_TIMEOUT_MS) {
                    val page = evaluateText(view, "document.title + ' | ' + location.host + ' | ' + (document.body ? document.body.innerText.slice(0, 200) : '')")
                    if (be.raph.pulse.BuildConfig.DEBUG) android.util.Log.w("SpotifyWebReader", "Liste absente : ${page.orEmpty().take(300)}")
                    throw java.io.IOException("Liste Spotify absente de la page")
                }
                continue
            }
            count = snapshot.first.coerceAtMost(MAX_TRACKS)
            val before = rows.size
            snapshot.second.filter { it.position <= count }.forEach { rows[it.position] = it.item }
            onProgress(rows.size, count)
            if (count > 0 && rows.size >= count) break
            stalled = if (rows.size == before) stalled + 1 else 0
            if (stalled >= MAX_STALLED) break
        }
        return rows.values.filterNotNull().takeIf { it.isNotEmpty() }
    }

    private suspend fun evaluate(view: WebView, code: String): String? = suspendCancellableCoroutine { done ->
        view.evaluateJavascript(code) { result ->
            // The result is JSON-encoded: an object for a snapshot, "null" while the list is not there.
            done.resume(result?.takeIf { it.startsWith("{") })
        }
    }

    private suspend fun evaluateText(view: WebView, code: String): String? = suspendCancellableCoroutine { done ->
        view.evaluateJavascript(code) { result -> done.resume(result?.let { runCatching { org.json.JSONArray("[$it]").optString(0) }.getOrNull() }) }
    }

    private companion object {
        const val DESKTOP_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
        const val MAX_TRACKS = 5_000
        const val POLL_MS = 700L
        const val MAX_STALLED = 25
        const val LOAD_TIMEOUT_MS = 30_000L
        const val TOTAL_TIMEOUT_MS = 6 * 60_000L
    }
}
