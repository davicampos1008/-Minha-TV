package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.domain.AppUpdateManager
import java.io.File
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateManagerTest {

    @Test
    fun `normalizeRepoSlug validates owner and repo format and strips github urls`() {
        assertEquals("davicampos1008/-Minha-TV", AppUpdateManager.normalizeRepoSlug("davicampos1008/-Minha-TV"))
        assertEquals(
            "davicampos1008/-Minha-TV",
            AppUpdateManager.normalizeRepoSlug("https://github.com/davicampos1008/-Minha-TV.git"),
        )
        assertNull(AppUpdateManager.normalizeRepoSlug("../etc/passwd"))
        assertNull(AppUpdateManager.normalizeRepoSlug("invalid-no-slash"))
        assertNull(AppUpdateManager.normalizeRepoSlug("owner/repo?inject=1"))
    }

    @Test
    fun `isAllowedGitHubDownloadUrl only permits HTTPS GitHub hosts`() {
        assertTrue(
            AppUpdateManager.isAllowedGitHubDownloadUrl(
                "https://github.com/davicampos1008/-Minha-TV/releases/download/android-v1.0.9/MinhaTV-latest.apk"
            )
        )
        assertTrue(
            AppUpdateManager.isAllowedGitHubDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-123/test.apk"
            )
        )
        assertFalse(
            AppUpdateManager.isAllowedGitHubDownloadUrl(
                "http://github.com/davicampos1008/-Minha-TV/releases/download/v1/app.apk"
            )
        )
        assertFalse(
            AppUpdateManager.isAllowedGitHubDownloadUrl(
                "https://evil.example.com/MinhaTV-latest.apk"
            )
        )
    }

    @Test
    fun `parseLatestAndroidRelease skips windows-only releases and detects newer android apk with sha256`() {
        val sha = "a".repeat(64)
        val releasesJson =
            """
            [
              {
                "tag_name": "windows-v1.0.20",
                "name": "Minha TV Windows e Web v1.0.20",
                "draft": false,
                "prerelease": false,
                "body": "Somente Windows",
                "html_url": "https://github.com/davicampos1008/-Minha-TV/releases/tag/windows-v1.0.20",
                "assets": [
                  {
                    "name": "MinhaTV-Windows-Setup.exe",
                    "size": 75000000,
                    "browser_download_url": "https://github.com/davicampos1008/-Minha-TV/releases/download/windows-v1.0.20/MinhaTV-Windows-Setup.exe"
                  }
                ]
              },
              {
                "tag_name": "android-v1.0.12",
                "name": "Minha TV Android v1.0.12",
                "draft": false,
                "prerelease": false,
                "body": "Versão 1.0.12 (versionCode: 12)\nSHA-256 (MinhaTV-latest.apk): `$sha`",
                "published_at": "2026-12-26T10:00:00Z",
                "html_url": "https://github.com/davicampos1008/-Minha-TV/releases/tag/android-v1.0.12",
                "assets": [
                  {
                    "name": "MinhaTV-v1.0.12.apk",
                    "size": 9500000,
                    "browser_download_url": "https://github.com/davicampos1008/-Minha-TV/releases/download/android-v1.0.12/MinhaTV-v1.0.12.apk"
                  },
                  {
                    "name": "MinhaTV-latest.apk",
                    "size": 9500000,
                    "browser_download_url": "https://github.com/davicampos1008/-Minha-TV/releases/download/android-v1.0.12/MinhaTV-latest.apk"
                  }
                ]
              }
            ]
            """.trimIndent()

        val found =
            AppUpdateManager.parseLatestAndroidRelease(
                jsonText = releasesJson,
                currentVersionName = "1.0.2",
                currentVersionCode = 2,
            )
        assertNotNull(found)
        assertEquals("1.0.12", found!!.versionName)
        assertEquals(12, found.versionCode)
        assertEquals("MinhaTV-latest.apk", found.apkFileName)
        assertEquals(sha, found.expectedSha256)

        // When current build is already 1.0.12 (versionCode 12), no update should be returned
        val upToDate =
            AppUpdateManager.parseLatestAndroidRelease(
                jsonText = releasesJson,
                currentVersionName = "1.0.12",
                currentVersionCode = 12,
            )
        assertNull(upToDate)
    }

    @Test
    fun `compareSemver compares numeric segments properly`() {
        assertTrue(AppUpdateManager.compareSemver("1.0.12", "1.0.2") > 0)
        assertTrue(AppUpdateManager.compareSemver("1.1.0", "1.0.99") > 0)
        assertEquals(0, AppUpdateManager.compareSemver("1.0.5", "1.0.5"))
        assertTrue(AppUpdateManager.compareSemver("1.0.1", "1.0.2") < 0)
    }

    @Test
    fun `parseLatestAndroidRelease prioritizes Android TV projector APK when preferTvApk is enabled`() {
        val mobileSha = "1".repeat(64)
        val tvSha = "9".repeat(64)
        val releasesJson =
            """
            [
              {
                "tag_name": "android-tv-v2.0.5",
                "name": "Minha TV Android TV e Projetor v2.0.5",
                "draft": false,
                "prerelease": false,
                "body": "Versão 2.0.5 (versionCode: 25)\nSHA-256 (MinhaTV-latest.apk): `$mobileSha`\nSHA-256 (MinhaTV-AndroidTV-Projetor.apk): `$tvSha`",
                "published_at": "2026-12-26T15:00:00Z",
                "html_url": "https://github.com/davicampos1008/-Minha-TV/releases/tag/android-tv-v2.0.5",
                "assets": [
                  {
                    "name": "MinhaTV-latest.apk",
                    "size": 10000000,
                    "browser_download_url": "https://github.com/davicampos1008/-Minha-TV/releases/download/android-tv-v2.0.5/MinhaTV-latest.apk"
                  },
                  {
                    "name": "MinhaTV-AndroidTV-Projetor.apk",
                    "size": 10050000,
                    "browser_download_url": "https://github.com/davicampos1008/-Minha-TV/releases/download/android-tv-v2.0.5/MinhaTV-AndroidTV-Projetor.apk"
                  }
                ]
              }
            ]
            """.trimIndent()

        val tvUpdate =
            AppUpdateManager.parseLatestAndroidRelease(
                jsonText = releasesJson,
                currentVersionName = "1.0.0",
                currentVersionCode = 1,
                preferTvApk = true,
            )
        assertNotNull(tvUpdate)
        assertEquals("MinhaTV-AndroidTV-Projetor.apk", tvUpdate!!.apkFileName)
        assertEquals(tvSha, tvUpdate.expectedSha256)
        assertTrue(tvUpdate.apkDownloadUrl.endsWith("MinhaTV-AndroidTV-Projetor.apk"))

        val mobileUpdate =
            AppUpdateManager.parseLatestAndroidRelease(
                jsonText = releasesJson,
                currentVersionName = "1.0.0",
                currentVersionCode = 1,
                preferTvApk = false,
            )
        assertNotNull(mobileUpdate)
        assertEquals("MinhaTV-latest.apk", mobileUpdate!!.apkFileName)
        assertEquals(mobileSha, mobileUpdate.expectedSha256)
        assertTrue(mobileUpdate.apkDownloadUrl.endsWith("MinhaTV-latest.apk"))
    }

    @Test
    fun `createInstallApkIntent and fallback attach ClipData and read permission flags for filesDir APK`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = AppUpdateManager(context, OkHttpClient())
        val updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
        val apkFile = File(updatesDir, "MinhaTV-update.apk").apply { writeBytes(ByteArray(128)) }

        val primaryIntent = manager.createInstallApkIntent(apkFile)
        assertEquals(Intent.ACTION_VIEW, primaryIntent.action)
        assertEquals("application/vnd.android.package-archive", primaryIntent.type)
        assertNotNull(primaryIntent.data)
        assertNotNull(primaryIntent.clipData)
        assertEquals(primaryIntent.data, primaryIntent.clipData!!.getItemAt(0).uri)
        assertTrue((primaryIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((primaryIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val fallbackIntent = manager.createFallbackInstallApkIntent(apkFile)
        @Suppress("DEPRECATION")
        assertEquals(Intent.ACTION_INSTALL_PACKAGE, fallbackIntent.action)
        assertNotNull(fallbackIntent.data)
        assertNotNull(fallbackIntent.clipData)
        assertTrue((fallbackIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // Small / corrupt file must be rejected cleanly before launching system installer
        val validationError = manager.validateInstallableApk(apkFile)
        assertNotNull(validationError)
        apkFile.delete()
    }
}
