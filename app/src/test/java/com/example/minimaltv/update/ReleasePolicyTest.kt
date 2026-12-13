package com.example.minimaltv.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleasePolicyTest {
    private val sha = "a".repeat(64)

    private fun payload(tag: String = "v1.0.10", tv: Boolean = false,
                        draft: Boolean = false, pre: Boolean = false, size: Long = 100,
                        url: String? = null, hash: String = "sha256:$sha", duplicates: Boolean = false): String {
        val name = "MinimalTV-${tag.removePrefix("v")}-${if (tv) "AndroidTV" else "Mobile"}.apk"
        val asset = JSONObject().put("name", name).put("state", "uploaded")
            .put("browser_download_url", url ?: "$RELEASE_WEB/download/$tag/$name")
            .put("size", size).put("digest", hash)
        val list = JSONArray().put(asset)
        if (duplicates) list.put(asset)
        return JSONObject().put("tag_name", tag).put("draft", draft).put("prerelease", pre).put("assets", list).toString()
    }

    @Test fun mapsOfficialTargetsOnly() {
        assertEquals(UpdateTarget.MOBILE, UpdateTarget.fromPackageName("com.example.minimaltv.local"))
        assertEquals(UpdateTarget.TV, UpdateTarget.fromPackageName("com.example.minimaltv.tv"))
        assertNull(UpdateTarget.fromPackageName("com.example.minimaltv.tv.debug"))
    }

    @Test fun keepsOnlyNewerStableReleases() {
        val target = UpdateTarget.MOBILE
        assertEquals("1.0.10", parseRelease(payload(), "1.0.8", target)?.version)
        assertNull(parseRelease(payload(), "1.0.10", target))
        assertNull(parseRelease(payload("v1.0.7"), "1.0.8", target))
        assertNull(parseRelease(payload("v1.0.10-beta"), "1.0.8", target))
        assertNull(parseRelease(payload(draft = true), "1.0.8", target))
        assertNull(parseRelease(payload(pre = true), "1.0.8", target))
    }

    @Test fun usesOnlyMatchingAssetAndArchiveVersion() {
        val a = requireNotNull(parseRelease(payload(tv = true), "1.0.8-tv", UpdateTarget.TV))
        assertTrue(a.url.endsWith("AndroidTV.apk"))
        assertEquals(sha, a.sha256)
        assertTrue(archiveMatchesVersion("1.0.10-tv", a, UpdateTarget.TV))
        assertFalse(archiveMatchesVersion("1.0.10", a, UpdateTarget.TV))
        assertTrue(runCatching { parseRelease(payload(tv = true), "1.0.8", UpdateTarget.MOBILE) }.isFailure)
    }

    @Test fun rejectsIncorrectOriginDigestSizeAndAmbiguousAssets() {
        for (invalid in listOf(payload(url = "https://example.com/app.apk"),
            payload(hash = ""), payload(size = 0), payload(size = MAX_APK_SIZE + 1), payload(duplicates = true))) {
            assertTrue(runCatching { parseRelease(invalid, "1.0.8", UpdateTarget.MOBILE) }.isFailure)
        }
    }
}
