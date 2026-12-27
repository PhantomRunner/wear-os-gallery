package com.pixelwatchgallery.shared

import com.pixelwatchgallery.shared.update.AppRelease
import com.pixelwatchgallery.shared.update.AppVersion
import com.pixelwatchgallery.shared.update.ReleaseCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleaseCatalogTest {
    private val repository = "owner/gallery"
    private val digest = "a".repeat(64)

    private fun asset(name: String, size: Long = 1000, url: String = "https://github.com/$repository/releases/download/x/$name",
        state: String = "uploaded", sha: String? = "sha256:$digest") = JSONObject().put("name", name).put("size", size)
        .put("browser_download_url", url).put("state", state).put("digest", sha ?: JSONObject.NULL)

    private fun release(tag: String, name: String = "", draft: Boolean = false, pre: Boolean = false, vararg assets: JSONObject) =
        JSONObject().put("tag_name", tag).put("name", name).put("draft", draft).put("prerelease", pre).put("assets", JSONArray(assets.toList()))

    private fun newest(vararg releases: JSONObject, asset: String = "mobile") =
        ReleaseCatalog.newest(JSONArray(releases.toList()).toString(), repository, asset)

    @Test fun versionsCompareByNumberNotText() {
        assertTrue(AppVersion.find("v0.10")!! > AppVersion.find("v0.9")!!)
        assertTrue(AppVersion.find("1.0.1")!! > AppVersion.find("1.0")!!)
        assertEquals(AppVersion.find("v1"), AppVersion.find("1.0.0"))
        assertEquals("0.6", AppVersion.find("v0.6 release").toString())
        assertNull(AppVersion.find("pre-release"))
        assertNull(AppVersion.find("build 2026"))
    }

    @Test fun existingPreReleaseIsReadFromItsTitleAndUnevenFileNames() {
        val published = release("pre-release", "v0.4 release", pre = true,
            assets = arrayOf(asset("mobile-optimized-v04.apk"), asset("wear-optimizedv04.apk")))
        assertEquals("0.4", newest(published)!!.version.toString())
        assertTrue(newest(published, asset = "wear")!!.url.endsWith("wear-optimizedv04.apk"))
    }

    @Test fun newestUsableReleaseWinsWhateverTheOrder() {
        val result = newest(release("v0.6", assets = arrayOf(asset("mobile.apk"))),
            release("v0.10", assets = arrayOf(asset("mobile.apk"))),
            release("v0.11", assets = arrayOf(asset("wear.apk"))),
            release("v0.12", draft = true, assets = arrayOf(asset("mobile.apk"))))
        assertEquals("0.10", result!!.version.toString())
    }

    @Test fun foreignOversizedAndUnfinishedFilesAreIgnored() {
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.apk", url = "https://example.com/mobile.apk")))))
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.apk", url = "https://github.com/other/gallery/releases/download/x/mobile.apk")))))
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.apk", size = ReleaseCatalog.MAX_APK_BYTES + 1)))))
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.apk", state = "starter")))))
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.txt")))))
        assertNull(newest())
    }

    @Test fun digestIsOptionalAndReleaseSurvivesStorage() {
        assertNull(newest(release("v1.0", assets = arrayOf(asset("mobile.apk", sha = null))))!!.sha256)
        val release = newest(release("v1.2.3", assets = arrayOf(asset("mobile.apk"))))!!
        assertEquals(digest, release.sha256)
        assertEquals(release, AppRelease.decode(release.encode()))
        assertNull(AppRelease.decode(null))
        assertNull(AppRelease.decode("damaged"))
    }
}
