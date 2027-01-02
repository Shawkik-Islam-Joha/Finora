package com.shawkikjoha.finora.updates

import java.io.InputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class GitHubClient(private val connect: (URL) -> HttpsURLConnection) {
    fun <T> releases(read: (InputStream) -> T): T = fetch(FEED, false, read)

    fun <T> download(asset: Asset, read: (InputStream) -> T): T {
        val prefix = "$HISTORY/download/"
        val (tag, filename) = asset.url.removePrefix(prefix).split('/', limit = 2).let {
            if (it.size != 2) throw UpdateError("Unexpected release address.")
            it
        }
        val version = Version.parse(tag.removePrefix("v"))
        if (!asset.url.startsWith(prefix) || version == null || filename != "Finora-${version.name}.apk")
            throw UpdateError("Unexpected release address.")
        return fetch(asset.url, true, read)
    }

    private fun <T> fetch(address: String, asset: Boolean, read: (InputStream) -> T): T {
        var uri = URI(address)
        repeat(2) { hop ->
            val connection = connect(uri.toURL())
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12000
                connection.readTimeout = 15000
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "Finora-Updater")
                connection.setRequestProperty("Accept", if (asset) "application/octet-stream" else "application/vnd.github+json")
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location") ?: throw UpdateError("Missing download address.")
                        uri = URI(location)
                        if (!asset || hop != 0 || !allowedRedirect(uri)) throw UpdateError("Unexpected redirect blocked.")
                    }
                    403, 429 -> throw UpdateError("GitHub limited requests. Try again later.")
                    404 -> throw UpdateError("Release file unavailable. Check again later.")
                    else -> throw UpdateError("GitHub is unavailable. Try again later.")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw UpdateError("Too many redirects.")
    }
}
