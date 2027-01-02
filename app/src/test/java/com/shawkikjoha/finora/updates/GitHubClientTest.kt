package com.shawkikjoha.finora.updates

import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.*
import org.junit.Test

class GitHubClientTest {
    private class Response(url: URL, val status: Int, val redirect: String? = null) : HttpsURLConnection(url) {
        var closed = false
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = if (name == "Location") redirect else null
        override fun getInputStream() = "abc".byteInputStream()
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = ""
        override fun getServerCertificates() = emptyArray<Certificate>()
        override fun getLocalCertificates() = emptyArray<Certificate>()
    }

    private val apk = Asset("$HISTORY/download/v1.1.0/Finora-1.1.0.apk", 3, "")

    @Test fun onlyPublicPathsAndFixedHeadersLeaveTheClient() {
        val requests = mutableListOf<Response>()
        val signed = "https://release-assets.githubusercontent.com/github-production-release-asset/1/2?sig=server"
        val client = GitHubClient { url ->
            val response = if (url.toString() == apk.url) Response(url, 302, signed) else Response(url, 200)
            requests.add(response)
            response
        }
        client.releases { it.readBytes() }
        client.download(apk) { it.readBytes() }
        assertEquals(listOf(FEED, apk.url, signed), requests.map { it.url.toString() })
        for ((i, request) in requests.withIndex()) {
            assertEquals("GET", request.requestMethod)
            assertFalse(request.doOutput)
            assertFalse(request.instanceFollowRedirects)
            assertEquals(setOf("User-Agent", "Accept"), request.requestProperties.keys)
            assertEquals("Finora-Updater", request.getRequestProperty("User-Agent"))
            assertEquals(if (i == 0) "application/vnd.github+json" else "application/octet-stream",
                request.getRequestProperty("Accept"))
            assertTrue(request.closed)
        }
    }

    @Test fun refusesForeignHostsRateLimitsAndFeedRedirects() {
        var count = 0
        val client = GitHubClient { url -> count++; Response(url, 302, "https://example.org/private") }
        assertThrows(UpdateError::class.java) { client.download(apk.copy(url = "https://example.org")) {} }
        assertEquals(0, count)
        assertThrows(UpdateError::class.java) { client.releases {} }
        assertThrows(UpdateError::class.java) { client.download(apk) {} }
        assertEquals(2, count)
        assertThrows(UpdateError::class.java) { GitHubClient { Response(it, 429) }.releases {} }
    }
}
