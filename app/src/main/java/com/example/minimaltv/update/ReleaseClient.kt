package com.example.minimaltv.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val MAX_METADATA_SIZE = 1024 * 1024
private val assetHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")

internal class ReleaseClient(private val context: Context) {
    val packageName: String get() = context.packageName
    val target: UpdateTarget? get() = UpdateTarget.fromPackageName(packageName)
    private val manager get() = context.packageManager
    val installedVersion: String get() = manager.getPackageInfo(packageName, 0).versionName.orEmpty()

    suspend fun latest(): ReleaseAsset? {
        val device = target ?: return null
        return request(RELEASE_API, setOf("api.github.com"), "application/vnd.github+json") { conn ->
            val active = currentCoroutineContext()
            val bytes = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    active.ensureActive()
                    val n = input.read(buffer)
                    if (n == -1) break
                    check(bytes.size() + n <= MAX_METADATA_SIZE)
                    bytes.write(buffer, 0, n)
                }
            }
            parseRelease(bytes.toString("UTF-8"), installedVersion, device)
        }
    }

    suspend fun download(asset: ReleaseAsset, progress: (Int) -> Unit): File {
        val device = checkNotNull(target)
        val dir = File(context.cacheDir, "release-update")
        check(dir.isDirectory || dir.mkdirs())
        val at = System.currentTimeMillis()
        // Delete only stale temporary files created by this updater.
        dir.listFiles()?.filter { it.name.startsWith("mtv-update-") && at - it.lastModified() > 86_400_000L }
            ?.forEach { it.delete() }
        val file = File.createTempFile("mtv-update-", ".apk", dir)
        try {
            check(dir.usableSpace > asset.size + 8 * 1024 * 1024L)
            val wanted = MessageDigest.getInstance("SHA-256")
            request(asset.url, assetHosts, "application/octet-stream") { conn ->
                val active = currentCoroutineContext()
                val length = conn.getHeaderField("Content-Length")?.toLongOrNull()
                if (length != null) check(length == asset.size)
                conn.inputStream.use { input ->
                    file.outputStream().buffered().use { out ->
                        val buffer = ByteArray(65_536)
                        var total = 0L
                        var lastPercent = -1
                        while (true) {
                            active.ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            total += n
                            check(total <= asset.size)
                            wanted.update(buffer, 0, n)
                            out.write(buffer, 0, n)
                            val percent = (total * 100 / asset.size).toInt()
                            if (percent != lastPercent) { progress(percent); lastPercent = percent }
                        }
                        check(total == asset.size)
                    }
                }
            }
            check(wanted.digest().joinToString("") { "%02x".format(it) } == asset.sha256)
            verifyPackage(file, asset, device)
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File, asset: ReleaseAsset, target: UpdateTarget) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val current = manager.getPackageInfo(packageName, flags)
        val incoming = checkNotNull(manager.getPackageArchiveInfo(file.absolutePath, flags))
        check(incoming.packageName == packageName)
        check(archiveMatchesVersion(incoming.versionName, asset, target))
        fun code(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        check(code(incoming) > code(current))
        fun signers(info: PackageInfo) = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
            ?.toSet().orEmpty()
        val known = signers(current)
        check(known.isNotEmpty() && known == signers(incoming))
    }

    private suspend fun <T> request(
        address: String, allowedHosts: Set<String>, accept: String, body: suspend (HttpURLConnection) -> T
    ): T {
        var url = URL(address)
        repeat(6) {
            currentCoroutineContext().ensureActive()
            check(url.protocol == "https" && url.host in allowedHosts && url.userInfo == null && url.port in listOf(-1, 443))
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 10_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("Accept", accept)
                conn.setRequestProperty("User-Agent", "MinimalTV-Android-Updater")
                conn.setRequestProperty("Accept-Encoding", "identity")
                val status = conn.responseCode
                if (status == 200) return body(conn)
                check(status in setOf(301, 302, 303, 307, 308))
                url = URL(url, checkNotNull(conn.getHeaderField("Location")))
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }
}
