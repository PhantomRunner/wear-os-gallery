package com.pixelwatchgallery.shared.update

import org.json.JSONArray
import org.json.JSONObject

/** Dotted release number. Missing trailing parts count as zero, so 1.2 equals 1.2.0. */
class AppVersion private constructor(private val parts: List<Int>, private val text: String) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        for (index in 0 until maxOf(parts.size, other.parts.size)) {
            val difference = (parts.getOrNull(index) ?: 0).compareTo(other.parts.getOrNull(index) ?: 0)
            if (difference != 0) return difference
        }
        return 0
    }

    override fun equals(other: Any?) = other is AppVersion && compareTo(other) == 0
    override fun hashCode() = parts.dropLastWhile { it == 0 }.hashCode()
    override fun toString() = text

    companion object {
        private val pattern = Regex("""(?<![\w.])(?:v(\d{1,6}(?:\.\d{1,6}){0,3})|(\d{1,6}(?:\.\d{1,6}){1,3}))(?![\w.]*\d)""", RegexOption.IGNORE_CASE)

        fun find(text: String): AppVersion? = pattern.find(text)?.let { match ->
            val value = match.groupValues[1].ifEmpty { match.groupValues[2] }
            AppVersion(value.split('.').map(String::toInt), value)
        }
    }
}

data class AppRelease(val version: AppVersion, val url: String, val sizeBytes: Long, val sha256: String?) {
    fun encode(): String = JSONObject().put("version", version.toString()).put("url", url)
        .put("size", sizeBytes).put("sha256", sha256 ?: JSONObject.NULL).toString()

    companion object {
        fun decode(value: String?): AppRelease? = runCatching {
            val json = JSONObject(value ?: return null)
            AppRelease(AppVersion.find("v" + json.getString("version"))!!, json.getString("url"), json.getLong("size"),
                if (json.isNull("sha256")) null else json.getString("sha256"))
        }.getOrNull()
    }
}

object ReleaseCatalog {
    const val MAX_APK_BYTES = 100L * 1024 * 1024
    private val sha256 = Regex("[0-9a-f]{64}")

    /**
     * Newest published release that carries an APK for this device. The project ships GitHub
     * pre-releases, so they count; drafts never do. The version comes from the tag, or from the
     * title when the tag has no number (the existing "pre-release" tag is titled "v0.4 release").
     */
    fun newest(json: String, repository: String, asset: String): AppRelease? {
        val releases = JSONArray(json)
        return (0 until releases.length()).mapNotNull { index ->
            val release = releases.getJSONObject(index)
            if (release.optBoolean("draft")) return@mapNotNull null
            val version = AppVersion.find(release.optString("tag_name")) ?: AppVersion.find(release.optString("name"))
                ?: return@mapNotNull null
            val assets = release.optJSONArray("assets") ?: return@mapNotNull null
            (0 until assets.length()).map(assets::getJSONObject).firstNotNullOfOrNull { apk(it, version, repository, asset) }
        }.maxByOrNull { it.version }
    }

    private fun apk(json: JSONObject, version: AppVersion, repository: String, asset: String): AppRelease? {
        val name = json.optString("name").lowercase()
        val url = json.optString("browser_download_url")
        val size = json.optLong("size")
        if (!name.startsWith(asset) || !name.endsWith(".apk")) return null
        if (json.optString("state", "uploaded") != "uploaded" || size !in 1..MAX_APK_BYTES) return null
        if (!url.startsWith("https://github.com/$repository/releases/download/", ignoreCase = true)) return null
        val digest = json.optString("digest").removePrefix("sha256:").lowercase().takeIf(sha256::matches)
        return AppRelease(version, url, size, digest)
    }
}
