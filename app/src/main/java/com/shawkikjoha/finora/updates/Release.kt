package com.shawkikjoha.finora.updates

import org.json.JSONArray
import java.io.IOException
import java.net.URI
import java.time.Instant

internal const val REPO = "Shawkik-Islam-Joha/Finora"
internal const val HISTORY = "https://github.com/$REPO/releases"
internal const val FEED = "https://api.github.com/repos/$REPO/releases?per_page=100"
internal const val CERT = "0d9515f6e72789dca8028763edf5577e80a806a0cb1fc4ee84efdd75d4a16c6f"

internal class UpdateError(val detail: String) : IOException(detail)

internal data class Version private constructor(val name: String) : Comparable<Version> {
    private val base = name.substringBefore('+').substringBefore('-').split('.')
    private val parts = name.substringBefore('+').substringAfter('-', "").split('.')
    val preview = parts.first().isNotEmpty()

    private fun comparePart(a: String, b: String): Int {
        val x = a.all(Char::isDigit)
        val y = b.all(Char::isDigit)
        if (x != y) return if (x) -1 else 1
        if (x && a.length != b.length) return a.length.compareTo(b.length)
        return a.compareTo(b)
    }

    override fun compareTo(other: Version): Int {
        base.indices.forEach { comparePart(base[it], other.base[it]).let { c -> if (c != 0) return c } }
        if (preview != other.preview) return if (preview) -1 else 1
        for (i in 0 until minOf(parts.size, other.parts.size)) {
            val c = comparePart(parts[i], other.parts[i])
            if (c != 0) return c
        }
        return parts.size.compareTo(other.parts.size)
    }

    companion object {
        private val syntax = Regex("""(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*)?(\+[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*)?""")
        fun parse(name: String): Version? {
            if (name.length > 100 || !syntax.matches(name)) return null
            return Version(name).takeUnless { v ->
                v.parts.any { it.length > 1 && it.startsWith('0') && it.all(Char::isDigit) }
            }
        }
    }
}

internal data class Asset(val url: String, val bytes: Long, val sha256: String)
internal data class Release(val version: Version, val date: String, val notes: String,
    val preview: Boolean, val asset: Asset?)

internal fun latest(json: String, installed: String, previews: Boolean): Release? {
    val current = Version.parse(installed) ?: throw UpdateError("Unknown installed version.")
    val list = JSONArray(json)
    var best: Release? = null
    for (i in 0 until list.length()) {
        val item = list.getJSONObject(i)
        if (item.optBoolean("draft", true)) continue
        val tag = item.getString("tag_name")
        val version = Version.parse(tag.removePrefix("v")) ?: continue
        val preview = version.preview || item.getBoolean("prerelease")
        if ((preview && !previews) || version <= (best?.version ?: current)) continue
        val date = Instant.parse(item.getString("published_at")).toString().take(10)
        val files = item.optJSONArray("assets") ?: JSONArray()
        val name = "Finora-${version.name}.apk"
        val url = "$HISTORY/download/$tag/$name"
        val asset = (0 until files.length()).map { files.getJSONObject(it) }
            .singleOrNull { it.optString("name") == name && it.optString("state") == "uploaded" }
            ?.let {
                val size = it.optLong("size")
                val digest = it.optString("digest")
                if (size !in 1L..134217728L || !digest.matches(Regex("sha256:[a-f0-9]{64}")) ||
                    it.optString("browser_download_url") != url) null
                else Asset(url, size, digest.removePrefix("sha256:"))
            }
        best = Release(version, date, item.optString("body", "").take(12000), preview, asset)
    }
    return best
}

internal fun allowedRedirect(uri: URI): Boolean =
    uri.scheme == "https" && uri.rawAuthority == "release-assets.githubusercontent.com" &&
        uri.rawPath.startsWith("/github-production-release-asset/") && uri.fragment == null

internal fun verifyIdentity(actualPackage: String, name: String?, code: Long, installedCode: Long,
    version: Version, signer: String?, installedSigner: String?) {
    if (actualPackage != "com.shawkikjoha.finora" || name != version.name || code <= installedCode ||
        signer != CERT || installedSigner != CERT) {
        throw UpdateError("Package, version or signing identity mismatch. Installation blocked.")
    }
}
