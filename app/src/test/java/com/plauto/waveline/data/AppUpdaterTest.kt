package com.plauto.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test fun comparesSemanticVersionsProperly() {
        assertTrue(AppUpdater.compareVersions("1.0.1", "1.0.0") > 0)
        assertTrue(AppUpdater.compareVersions("1.2.0", "1.1.9") > 0)
        assertTrue(AppUpdater.compareVersions("2.0.0", "1.9.9") > 0)
        assertTrue(AppUpdater.compareVersions("v1.1.0", "1.0.0") > 0)
        assertEquals(0, AppUpdater.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(AppUpdater.compareVersions("1.0.0", "1.0.1") < 0)
        // Final release beats pre-release of the same version
        assertTrue(AppUpdater.compareVersions("1.0.0", "1.0.0-rc1") > 0)
        assertTrue(AppUpdater.compareVersions("1.0.0-rc2", "1.0.0-rc1") > 0)
    }

    @Test fun parsesLatestReleaseJsonAndPicksApkAsset() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "name": "Waveline 1.2.0",
              "body": "Bug fixes and improvements",
              "draft": false,
              "html_url": "https://github.com/pwrpl3/waveline/releases/tag/v1.2.0",
              "published_at": "2026-12-31T10:00:00Z",
              "assets": [
                {
                  "name": "Waveline-1.2.0.apk.sha256",
                  "size": 90,
                  "browser_download_url": "https://github.com/pwrpl3/waveline/releases/download/v1.2.0/Waveline-1.2.0.apk.sha256"
                },
                {
                  "name": "Waveline-1.2.0.apk",
                  "size": 31457280,
                  "browser_download_url": "https://github.com/pwrpl3/waveline/releases/download/v1.2.0/Waveline-1.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdater.parseReleaseJson(json)
        assertNotNull(release)
        release!!
        assertEquals("v1.2.0", release.tagName)
        assertEquals("1.2.0", release.version)
        assertEquals("Waveline-1.2.0.apk", release.apkName)
        assertEquals(31457280L, release.apkSizeBytes)
        assertTrue(AppUpdater.isNewer(release, "1.0.0"))
        assertFalse(AppUpdater.isNewer(release, "1.2.0"))
        assertFalse(AppUpdater.isNewer(release, "1.3.0"))

        // Dev build uses publish time vs build time
        assertTrue(AppUpdater.isNewer(release, "dev-66a58a0", buildTimeMs = release.publishedAtMs - 60_000L))
        assertFalse(AppUpdater.isNewer(release, "dev-66a58a0", buildTimeMs = release.publishedAtMs + 60_000L))
    }

    @Test fun ignoresDraftReleasesOrReleasesWithoutApk() {
        val draftJson = """{"tag_name":"v2.0.0","draft":true,"assets":[{"name":"a.apk","browser_download_url":"https://x/a.apk"}]}"""
        assertNull(AppUpdater.parseReleaseJson(draftJson))

        val noApkJson = """{"tag_name":"v2.0.0","draft":false,"assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt"}]}"""
        assertNull(AppUpdater.parseReleaseJson(noApkJson))
    }
}
