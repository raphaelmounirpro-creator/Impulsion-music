package be.raph.pulse.data.metadata

import android.content.Context
import android.net.ConnectivityManager
import java.net.HttpURLConnection
import java.net.URL
import android.net.NetworkCapabilities
import be.raph.pulse.data.SettingsStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import java.io.IOException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Propagated through lookups, including their retries, redirects and cover requests. */
internal object AutomaticLookup : AbstractCoroutineContextElement(Key) {
    object Key : CoroutineContext.Key<AutomaticLookup>
}

internal class MetadataNetworkUnavailable : IOException("Connexion autorisée indisponible")

internal fun permittedTransport(wifiOnly: Boolean, wifi: Boolean, cellular: Boolean, internet: Boolean) =
    internet && (!wifiOnly || (wifi && !cellular))

internal class MetadataNetwork(context: Context, private val settings: SettingsStore) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    suspend fun connection(url: URL): HttpURLConnection {
        val coroutine = currentCoroutineContext()
        if (coroutine[AutomaticLookup.Key] != null && !settings.autoLookup.first()) {
            throw kotlinx.coroutines.CancellationException("Recherche automatique désactivée")
        }
        val wifiOnly = settings.wifiOnly.first()
        coroutine.ensureActive()
        val active = manager.activeNetwork ?: throw MetadataNetworkUnavailable()
        val caps = manager.getNetworkCapabilities(active) ?: throw MetadataNetworkUnavailable()
        if (!permittedTransport(wifiOnly, caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR), caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))) {
            throw MetadataNetworkUnavailable()
        }
        // Bind to this specific network. A lost Wi-Fi connection must never silently use mobile data.
        return active.openConnection(url) as HttpURLConnection
    }
}
