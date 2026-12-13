package com.example.minimaltv.update

import org.json.JSONObject
import java.util.Locale

internal const val RELEASE_OWNER = "Michael09011"
internal const val RELEASE_REPO = "MinimalTV-Mobile"
internal const val RELEASE_API = "https://api.github.com/repos/$RELEASE_OWNER/$RELEASE_REPO/releases/latest"
internal const val RELEASE_WEB = "https://github.com/$RELEASE_OWNER/$RELEASE_REPO/releases"
internal const val MAX_APK_SIZE = 300L * 1024 * 1024

internal enum class UpdateTarget(val fileSuffix: String) {
    MOBILE("Mobile"), TV("AndroidTV");

    companion object {
        fun fromPackageName(name: String): UpdateTarget? = when (name) {
            "com.example.minimaltv.local" -> MOBILE
            "com.example.minimaltv.tv" -> TV
            else -> null
        }
    }
}

internal data class ReleaseAsset(val version: String, val url: String, val size: Long, val sha256: String)

private val releaseTag = Regex("v(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})")
private val digest = Regex("sha256:([a-fA-F0-9]{64})")

private fun versionNumber(tag: String): Long? = releaseTag.matchEntire(tag)?.destructured?.let { (a, b, c) ->
    (a.toLong() * 100_000 + b.toLong()) * 100_000 + c.toLong()
}

internal fun archiveMatchesVersion(versionName: String?, release: ReleaseAsset, target: UpdateTarget): Boolean =
    versionName == release.version + (if (target == UpdateTarget.TV) "-tv" else "")

internal fun parseRelease(payload: String, installed: String, target: UpdateTarget): ReleaseAsset? {
    val json = JSONObject(payload)
    if (json.getBoolean("draft") || json.getBoolean("prerelease")) return null
    val tag = json.getString("tag_name")
    val incoming = versionNumber(tag) ?: return null
    val current = versionNumber("v" + installed.removeSuffix("-tv")) ?: return null
    if (incoming <= current) return null
    val version = tag.removePrefix("v")
    val filename = "MinimalTV-$version-${target.fileSuffix}.apk"
    val expect = "$RELEASE_WEB/download/$tag/$filename"
    val assets = json.getJSONArray("assets")
    val matches = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
        .filter { it.optString("name") == filename }
    val asset = matches.singleOrNull() ?: error("Missing or ambiguous asset")
    check(asset.optString("state") == "uploaded" && asset.optString("browser_download_url") == expect)
    val hash = digest.matchEntire(asset.optString("digest"))?.groupValues?.get(1)?.lowercase(Locale.ROOT)
        ?: error("Missing release digest")
    val bytes = asset.optLong("size")
    check(bytes in 1..MAX_APK_SIZE)
    return ReleaseAsset(version, expect, bytes, hash)
}
