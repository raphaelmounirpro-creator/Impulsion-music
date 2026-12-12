package be.raph.pulse.data.metadata

import org.junit.Assert.*
import org.junit.Test
import java.net.HttpURLConnection
import kotlinx.coroutines.runBlocking

class MetadataNetworkTest {
    @Test fun coverRedirectChecksNetworkAgainAndStopsBeforeMobileRequest() = runBlocking {
        var checks = 0
        var requests = 0
        val client = MusicBrainzClient("Test") { url ->
            checks++
            if (checks > 1) throw MetadataNetworkUnavailable()
            object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy() = false
                override fun getResponseCode(): Int { requests++; return 302 }
                override fun getHeaderField(name: String?) = "https://example.invalid/cover"
            }
        }
        val failure = runCatching { client.frontCover("test", null) }.exceptionOrNull()
        assertTrue(failure is MetadataNetworkUnavailable)
        assertEquals(2, checks)
        assertEquals(1, requests)
    }

    @Test fun allManualLookupsAreBlockedWithoutAnAllowedNetwork() = runBlocking {
        var checks = 0
        val client = MusicBrainzClient("Test") { checks++; throw MetadataNetworkUnavailable() }
        assertTrue(runCatching { client.searchRecordings("song") }.exceptionOrNull() is MetadataNetworkUnavailable)
        assertTrue(runCatching { client.searchReleases("album", null) }.exceptionOrNull() is MetadataNetworkUnavailable)
        assertTrue(runCatching { client.frontCover(null, "group") }.exceptionOrNull() is MetadataNetworkUnavailable)
        assertEquals(3, checks)
    }

    @Test fun wifiOnlyChecksTransportIndependentlyOfBilling() {
        assertTrue(permittedTransport(true, wifi = true, cellular = false, internet = true))
        assertFalse(permittedTransport(true, false, true, true))
        assertFalse(permittedTransport(true, true, true, true))
        assertFalse(permittedTransport(true, false, false, true))
        assertFalse(permittedTransport(true, true, false, false))
        assertTrue(permittedTransport(false, false, true, true))
    }
}
