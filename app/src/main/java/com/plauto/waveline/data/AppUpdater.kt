package com.plauto.waveline.data

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Metadata for a GitHub Release that includes a downloadable Android APK. */
data class AppRelease(
    val tagName: String,
    val version: String,
    val name: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val publishedAtMs: Long,
)

/**
 * Checks GitHub Releases for newer versions of Waveline and downloads release APKs
 * with streaming progress and redirect handling.
 */
object AppUpdater {
    const val REPO_OWNER = "pwrpl3"
    const val REPO_NAME = "waveline"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5

    /** Fetches the latest non-draft GitHub Release that has an `.apk` asset, or null if none. */
    fun fetchLatestRelease(userAgentVersion: String): AppRelease? {
        val conn = openConnection(LATEST_RELEASE_API, userAgentVersion, acceptJson = true)
        return try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) {
                throw IOException("GitHub returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseReleaseJson(body)
        } finally {
            conn.disconnect()
        }
    }

    /** Parses the JSON response of `/repos/{owner}/{repo}/releases/latest`. */
    internal fun parseReleaseJson(jsonText: String): AppRelease? {
        val root = JSONObject(jsonText)
        if (root.optBoolean("draft", false)) return null
        val tag = root.optString("tag_name", "").trim()
        if (tag.isEmpty()) return null

        val assets = root.optJSONArray("assets") ?: return null
        var apkName = ""
        var apkUrl = ""
        var apkSize = 0L
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            val url = asset.optString("browser_download_url", "").trim()
            if (name.lowercase(Locale.US).endsWith(".apk") && url.isNotEmpty()) {
                apkName = name
                apkUrl = url
                apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                break
            }
        }
        if (apkUrl.isEmpty()) return null

        val cleanVersion = stripVersionPrefix(tag)
        val releaseName = root.optString("name", "").trim().ifEmpty { "Waveline $cleanVersion" }
        val notes = root.optString("body", "").trim()
        val htmlUrl = root.optString("html_url", "").trim()
        val publishedAtMs = parseIsoTimestamp(root.optString("published_at", ""))

        return AppRelease(
            tagName = tag,
            version = cleanVersion,
            name = releaseName,
            notes = notes,
            apkName = apkName,
            apkUrl = apkUrl,
            apkSizeBytes = apkSize,
            htmlUrl = htmlUrl,
            publishedAtMs = publishedAtMs,
        )
    }

    /**
     * Returns true when [remote] is newer than [currentVersion].
     * - For semantic versions (e.g. `1.0.0`, `1.2.0-rc1`), uses proper semver comparison.
     * - For CI `dev-<sha>` builds, treats a release as newer only if it was published after [buildTimeMs].
     */
    fun isNewer(remote: AppRelease, currentVersion: String, buildTimeMs: Long = 0L): Boolean {
        val current = stripVersionPrefix(currentVersion)
        if (current.startsWith("dev-", ignoreCase = true)) {
            return buildTimeMs > 0L && remote.publishedAtMs > buildTimeMs
        }
        return compareVersions(remote.version, current) > 0
    }

    internal fun stripVersionPrefix(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    /**
     * Compares two semantic version strings (e.g. `1.2.0`, `1.2.0-rc1`, `2.0`).
     * Final releases rank higher than pre-releases of the same base version (`1.0.0` > `1.0.0-rc1`).
     */
    internal fun compareVersions(a: String, b: String): Int {
        val parsedA = parseSemver(a)
        val parsedB = parseSemver(b)
        if (parsedA == null || parsedB == null) {
            return stripVersionPrefix(a).compareTo(stripVersionPrefix(b))
        }
        val maxLen = maxOf(parsedA.numbers.size, parsedB.numbers.size)
        for (i in 0 until maxLen) {
            val na = parsedA.numbers.getOrElse(i) { 0 }
            val nb = parsedB.numbers.getOrElse(i) { 0 }
            if (na != nb) return na.compareTo(nb)
        }
        // Same numeric version: final release > prerelease.
        val preA = parsedA.preRelease
        val preB = parsedB.preRelease
        return when {
            preA == null && preB == null -> 0
            preA == null -> 1
            preB == null -> -1
            else -> comparePreRelease(preA, preB)
        }
    }

    private data class Semver(val numbers: List<Int>, val preRelease: String?)

    private fun parseSemver(raw: String): Semver? {
        val cleaned = stripVersionPrefix(raw)
        if (cleaned.isEmpty()) return null
        val dashIdx = cleaned.indexOf('-')
        val mainPart = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val prePart = if (dashIdx >= 0) cleaned.substring(dashIdx + 1).ifBlank { null } else null
        val parts = mainPart.split('.')
        if (parts.isEmpty()) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return Semver(nums, prePart)
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val partsA = a.split('.', '-')
        val partsB = b.split('.', '-')
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val pa = partsA.getOrNull(i) ?: return -1
            val pb = partsB.getOrNull(i) ?: return 1
            val na = pa.toIntOrNull()
            val nb = pb.toIntOrNull()
            val cmp = when {
                na != null && nb != null -> na.compareTo(nb)
                else -> pa.compareTo(pb, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    internal fun parseIsoTimestamp(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(trimmed)?.time ?: 0L
        }.getOrDefault(0L)
    }

    /**
     * Downloads [release]'s APK into [updatesDir], cleaning older APKs first.
     * Calls [onProgress] with `(downloadedBytes, totalBytes)` and checks [isCancelled] periodically.
     */
    fun downloadApk(
        release: AppRelease,
        updatesDir: File,
        userAgentVersion: String,
        isCancelled: () -> Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        updatesDir.mkdirs()
        val safeName = release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank {
            "Waveline-${release.version}.apk"
        }
        val destFile = File(updatesDir, safeName)
        val partFile = File(updatesDir, "$safeName.part")

        // Remove stale APKs from previous update attempts to keep cache small.
        updatesDir.listFiles()?.forEach { existing ->
            if (existing != destFile && existing != partFile) {
                existing.delete()
            }
        }
        if (destFile.isFile && release.apkSizeBytes > 0L && destFile.length() == release.apkSizeBytes) {
            onProgress(release.apkSizeBytes, release.apkSizeBytes)
            return destFile
        }
        partFile.delete()

        val conn = openConnection(release.apkUrl, userAgentVersion, acceptJson = false)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("Download failed (HTTP $code)")
            }
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastEmitMs = 0L
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                partFile.outputStream().use { output ->
                    while (true) {
                        if (isCancelled()) {
                            partFile.delete()
                            throw InterruptedException("Download cancelled")
                        }
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 100L) {
                            lastEmitMs = now
                            onProgress(downloaded, contentLength)
                        }
                    }
                    output.flush()
                }
            }
            if (downloaded <= 0L) {
                partFile.delete()
                throw IOException("Downloaded APK file is empty")
            }
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            onProgress(downloaded, if (contentLength > 0L) contentLength else downloaded)
            return destFile
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(urlString: String, userAgentVersion: String, acceptJson: Boolean): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Waveline/$userAgentVersion")
                if (acceptJson) {
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects")
    }
}
