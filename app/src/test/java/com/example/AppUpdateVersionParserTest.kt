package com.example

import com.example.update.UpdateVersionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionParserTest {

    @Test
    fun parseGitHubRelease_withExplicitVersionCodeInBody_detectsNewerVersion() {
        val releaseJson = """
            {
              "tag_name": "v2.1.0",
              "name": "EduSangam v2.1.0",
              "draft": false,
              "body": "versionCode: 5\n- Full-screen landscape PDF reader\n- Live chat keyboard fix",
              "html_url": "https://github.com/sonirissu9621/Edusangam-/releases/tag/v2.1.0",
              "assets": [
                {
                  "name": "edusangam-v2.1.0-release.apk",
                  "size": 15728640,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.1.0/edusangam-v2.1.0-release.apk"
                }
              ]
            }
        """.trimIndent()

        val release = UpdateVersionParser.parseGitHubReleaseJson(releaseJson)
        assertNotNull(release)
        assertEquals(5L, release!!.versionCode)
        assertEquals("2.1.0", release.versionName)
        assertTrue(release.hasExplicitVersionCode)
        assertFalse(release.releaseNotes.contains("versionCode:"))
        assertTrue(release.releaseNotes.contains("Full-screen landscape PDF reader"))

        assertTrue(UpdateVersionParser.isUpdateAvailable(installedVersionCode = 4L, installedVersionName = "2.0", release = release))
        assertFalse(UpdateVersionParser.isUpdateAvailable(installedVersionCode = 5L, installedVersionName = "2.1.0", release = release))
        assertFalse(UpdateVersionParser.isUpdateAvailable(installedVersionCode = 6L, installedVersionName = "2.2.0", release = release))
    }

    @Test
    fun parseGitHubRelease_withUpdateJsonManifestOverride_mergesAuthoritativeMetadata() {
        val releaseJson = """
            {
              "tag_name": "v2.2.0",
              "name": "Release 2.2",
              "draft": false,
              "body": "General improvements",
              "assets": [
                {
                  "name": "update.json",
                  "size": 256,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.2.0/update.json"
                },
                {
                  "name": "app-release.apk",
                  "size": 18874368,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.2.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()

        val manifestJson = """
            {
              "versionCode": 6,
              "versionName": "2.2.0",
              "releaseNotes": "Faster PDF rendering and bug fixes.",
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
            }
        """.trimIndent()

        val metadataUrl = UpdateVersionParser.findMetadataAssetUrl(releaseJson)
        assertEquals(
            "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.2.0/update.json",
            metadataUrl
        )

        val manifest = UpdateVersionParser.parseUpdateJsonManifest(manifestJson)
        assertNotNull(manifest)
        val release = UpdateVersionParser.parseGitHubReleaseJson(releaseJson, manifest)
        assertNotNull(release)
        assertEquals(6L, release!!.versionCode)
        assertEquals("2.2.0", release.versionName)
        assertEquals("Faster PDF rendering and bug fixes.", release.releaseNotes)
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            release.expectedSha256
        )
        assertTrue(UpdateVersionParser.isUpdateAvailable(4L, "2.0", release))
    }

    @Test
    fun semanticVersionFallback_neverFalselyPromptsOlderTagLikeV100OnInstalledV20() {
        val olderReleaseJson = """
            {
              "tag_name": "v1.0.0",
              "name": "v1.0.0",
              "draft": false,
              "body": "Initial release",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "size": 12000000,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v1.0.0/app-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val release = UpdateVersionParser.parseGitHubReleaseJson(olderReleaseJson)
        assertNotNull(release)
        assertFalse(release!!.hasExplicitVersionCode)
        assertFalse(UpdateVersionParser.isUpdateAvailable(4L, "2.0", release))
        assertTrue(UpdateVersionParser.isUpdateAvailable(1L, "0.9.0", release))
    }

    @Test
    fun trustedUrlValidation_allowsGitHubHttpsAndBlocksHttpOrUntrustedDomains() {
        assertTrue(
            UpdateVersionParser.isTrustedHttpsUpdateUrl(
                "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.1/app-release.apk"
            )
        )
        assertTrue(
            UpdateVersionParser.isTrustedHttpsUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/app.apk"
            )
        )
        assertFalse(
            UpdateVersionParser.isTrustedHttpsUpdateUrl(
                "http://github.com/sonirissu9621/Edusangam-/releases/download/v2.1/app-release.apk"
            )
        )
        assertFalse(
            UpdateVersionParser.isTrustedHttpsUpdateUrl(
                "https://evil-attacker.example.com/fake.apk"
            )
        )
    }

    @Test
    fun draftReleaseOrMissingApkAsset_returnsNullSafely() {
        val draftJson = """
            {
              "tag_name": "v9.0.0",
              "draft": true,
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v9.0.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()
        assertNull(UpdateVersionParser.parseGitHubReleaseJson(draftJson))

        val noApkJson = """
            {
              "tag_name": "v2.5.0",
              "draft": false,
              "assets": []
            }
        """.trimIndent()
        assertNull(UpdateVersionParser.parseGitHubReleaseJson(noApkJson))
    }

    @Test
    fun formatBytes_rendersReadableSizes() {
        assertEquals("512 KB", UpdateVersionParser.formatBytes(512 * 1024L))
        assertEquals("15.0 MB", UpdateVersionParser.formatBytes(15 * 1024 * 1024L))
    }

    @Test
    fun mandatoryFlag_defaultsToTrueAndRespectsExplicitOptionalOverride() {
        val defaultReleaseJson = """
            {
              "tag_name": "v2.3.0",
              "name": "EduSangam v2.3.0",
              "draft": false,
              "body": "versionCode: 7\n- Mandatory update by default",
              "assets": [
                {
                  "name": "app-release.apk",
                  "size": 14000000,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.3.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()
        val defaultRelease = UpdateVersionParser.parseGitHubReleaseJson(defaultReleaseJson)
        assertNotNull(defaultRelease)
        assertTrue(defaultRelease!!.isMandatory)

        val optionalBodyReleaseJson = """
            {
              "tag_name": "v2.3.1",
              "name": "EduSangam v2.3.1",
              "draft": false,
              "body": "versionCode: 8\nmandatory: false\n- Optional UI tweak",
              "assets": [
                {
                  "name": "app-release.apk",
                  "size": 14000000,
                  "browser_download_url": "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.3.1/app-release.apk"
                }
              ]
            }
        """.trimIndent()
        val optionalRelease = UpdateVersionParser.parseGitHubReleaseJson(optionalBodyReleaseJson)
        assertNotNull(optionalRelease)
        assertFalse(optionalRelease!!.isMandatory)
        assertFalse(optionalRelease.releaseNotes.contains("mandatory:"))
    }

    @Test
    fun updateUiState_blocksAppAccessWheneverNewUpdateIsActive() {
        val sampleRelease = com.example.update.AppUpdateRelease(
            versionCode = 7L,
            versionName = "2.3",
            tagName = "v2.3",
            releaseTitle = "EduSangam v2.3",
            releaseNotes = "Important update",
            apkDownloadUrl = "https://github.com/sonirissu9621/Edusangam-/releases/download/v2.3/app-debug.apk",
            apkFileName = "app-debug.apk",
            apkSizeBytes = 10_000_000L
        )
        val dummyFile = java.io.File("update.apk")

        assertFalse(com.example.update.AppUpdateUiState.Hidden.isBlockingAppAccess)
        assertFalse(com.example.update.AppUpdateUiState.CheckingManual.isBlockingAppAccess)
        assertFalse(com.example.update.AppUpdateUiState.UpToDate("2.2", 6L).isBlockingAppAccess)
        assertFalse(com.example.update.AppUpdateUiState.Error("2.2", 6L, "Offline", release = null).isBlockingAppAccess)

        assertTrue(com.example.update.AppUpdateUiState.UpdateAvailable("2.2", 6L, sampleRelease).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.Downloading("2.2", 6L, sampleRelease, 100L, 1000L).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.Verifying("2.2", 6L, sampleRelease).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.InstallPermissionRequired("2.2", 6L, sampleRelease, dummyFile).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.ReadyToInstall("2.2", 6L, sampleRelease, dummyFile).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.InstallCancelled("2.2", 6L, sampleRelease, dummyFile).isBlockingAppAccess)
        assertTrue(com.example.update.AppUpdateUiState.Error("2.2", 6L, "Download failed", release = sampleRelease).isBlockingAppAccess)
    }
}
