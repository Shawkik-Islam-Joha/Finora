package com.shawkikjoha.finora.updates

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.*
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

private fun Context.network(wifi: Boolean): Network {
    val manager = requireNotNull(getSystemService(ConnectivityManager::class.java))
    val network = manager.activeNetwork ?: throw UpdateError("Offline. Connect to the internet and retry.")
    if (wifi && manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true)
        throw UpdateError("Connect to Wi-Fi or turn off Wi-Fi-only downloads.")
    return network
}

private fun <T> Network.fetch(address: String, asset: Boolean, read: (InputStream) -> T): T {
    var uri = URI(address)
    repeat(2) { hop ->
        val connection = openConnection(uri.toURL()) as HttpsURLConnection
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

internal suspend fun Context.fetchRelease(previews: Boolean): Release? = withContext(Dispatchers.IO) {
    val job = currentCoroutineContext()
    val data = network(false).fetch(FEED, false) { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            job.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > 4 * 1024 * 1024) throw UpdateError("Release list too large.")
            output.write(buffer, 0, count)
        }
        output.toString("UTF-8")
    }
    latest(data, com.shawkikjoha.finora.BuildConfig.VERSION_NAME, previews)
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

internal fun copyVerified(input: InputStream, output: OutputStream, asset: Asset, progress: (Int) -> Unit) {
    val hash = MessageDigest.getInstance("SHA-256")
    var total = 0L
    val buffer = ByteArray(65536)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        if (total > asset.bytes) throw UpdateError("Unexpected APK size.")
        hash.update(buffer, 0, n)
        output.write(buffer, 0, n)
        progress((total * 100 / asset.bytes).toInt())
    }
    if (total != asset.bytes || hash.digest().hex() != asset.sha256)
        throw UpdateError("Incomplete or altered APK. File discarded.")
}

@Suppress("DEPRECATION")
private fun PackageInfo.signer(): String? {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    val cert = signers?.singleOrNull() ?: return null
    return MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).hex()
}

@Suppress("DEPRECATION")
internal fun Context.verifyPackage(file: File, release: Release) {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val candidate = packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        ?: throw UpdateError("Android could not verify this APK.")
    val installed = packageManager.getPackageInfo(packageName, flags)
    verifyIdentity(candidate.packageName, candidate.versionName, PackageInfoCompat.getLongVersionCode(candidate),
        PackageInfoCompat.getLongVersionCode(installed), release.version, candidate.signer(), installed.signer())
}

internal val Context.updateDir get() = File(cacheDir, "app-updates")

internal suspend fun Context.download(release: Release, wifi: Boolean, file: File, progress: (Int) -> Unit) =
    withContext(Dispatchers.IO) {
        val asset = requireNotNull(release.asset)
        val job = currentCoroutineContext()
        if (cacheDir.usableSpace < asset.bytes * 3 + 8388608) throw UpdateError("Free storage space and retry.")
        updateDir.mkdirs()
        network(wifi).fetch(asset.url, true) { input ->
            file.outputStream().use { out ->
                copyVerified(input, out, asset) {
                    job.ensureActive()
                    progress(it)
                }
            }
        }
        job.ensureActive()
        verifyPackage(file, release)
    }
