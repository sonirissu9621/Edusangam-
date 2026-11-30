package com.example.update

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.File
import java.net.URI
import java.util.Locale

object AppUpdateConfig {
    const val GITHUB_OWNER = "sonirissu9621"
    const val GITHUB_REPO = "Edusangam-"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    val ALLOWED_APK_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com",
        "api.github.com"
    )
}

data class AppUpdateRelease(
    val versionCode: Long,
    val versionName: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String? = null,
    val hasExplicitVersionCode: Boolean = true,
    val htmlUrl: String = AppUpdateConfig.RELEASES_PAGE_URL,
    val isMandatory: Boolean = true
)

data class UpdateMetadataManifest(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String? = null,
    val releaseNotes: String? = null,
    val sha256: String? = null,
    val mandatory: Boolean = true
)

sealed interface AppUpdateUiState {
    data object Hidden : AppUpdateUiState

    data object CheckingManual : AppUpdateUiState

    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Long
    ) : AppUpdateUiState

    data class UpdateAvailable(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease
    ) : AppUpdateUiState

    data class Downloading(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateUiState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else null

        val percent: Int?
            get() = progressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
    }

    data class Verifying(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease
    ) : AppUpdateUiState

    data class InstallPermissionRequired(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease,
        val verifiedApkFile: File
    ) : AppUpdateUiState

    data class ReadyToInstall(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease,
        val verifiedApkFile: File,
        val launchNonce: Long = System.currentTimeMillis()
    ) : AppUpdateUiState

    data class InstallCancelled(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val release: AppUpdateRelease,
        val verifiedApkFile: File
    ) : AppUpdateUiState

    data class Error(
        val currentVersionName: String,
        val currentVersionCode: Long,
        val message: String,
        val release: AppUpdateRelease? = null
    ) : AppUpdateUiState

    /**
     * True whenever a newer app update has been detected and must be installed before using the app.
     */
    val isBlockingAppAccess: Boolean
        get() = when (this) {
            is UpdateAvailable,
            is Downloading,
            is Verifying,
            is InstallPermissionRequired,
            is ReadyToInstall,
            is InstallCancelled -> true
            is Error -> release != null
            is Hidden,
            is CheckingManual,
            is UpToDate -> false
        }
}

/**
 * Pure Kotlin parser & version comparator for GitHub Releases + optional update.json metadata.
 * Uses Moshi so JSON parsing is 100% pure JVM-testable and identical on Android devices.
 */
object UpdateVersionParser {

    private val moshi: Moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val explicitVersionCodeRegex = Regex(
        pattern = """(?:version[\s_-]*code|versionCode)\s*[:=]\s*(\d+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val sha256LineRegex = Regex(
        pattern = """(?:sha[\s_-]*256)\s*[:=]\s*([a-fA-F0-9]{64})""",
        option = RegexOption.IGNORE_CASE
    )

    private val mandatoryLineRegex = Regex(
        pattern = """(?:mandatory|force[\s_-]*update)\s*[:=]\s*(true|false)""",
        option = RegexOption.IGNORE_CASE
    )

    private fun Map<String, Any?>.str(key: String): String {
        return (this[key] as? String)?.trim().orEmpty()
    }

    private fun Map<String, Any?>.longVal(key: String, defaultValue: Long = 0L): Long {
        val raw = this[key] ?: return defaultValue
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull() ?: defaultValue
            else -> defaultValue
        }
    }

    private fun Map<String, Any?>.boolVal(key: String, defaultValue: Boolean = false): Boolean {
        return (this[key] as? Boolean) ?: defaultValue
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.objectList(key: String): List<Map<String, Any?>> {
        val raw = this[key] as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? Map<String, Any?> }
    }

    fun isTrustedHttpsUpdateUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { URI(trimmed).host?.lowercase(Locale.US) }.getOrNull() ?: return false
        return AppUpdateConfig.ALLOWED_APK_HOSTS.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
    }

    fun extractExplicitVersionCode(releaseBody: String?): Long? {
        if (releaseBody.isNullOrBlank()) return null
        val match = explicitVersionCodeRegex.find(releaseBody) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    fun extractSha256FromBody(releaseBody: String?): String? {
        if (releaseBody.isNullOrBlank()) return null
        val match = sha256LineRegex.find(releaseBody) ?: return null
        return match.groupValues.getOrNull(1)?.lowercase(Locale.US)
    }

    fun extractMandatoryFromBody(releaseBody: String?): Boolean? {
        if (releaseBody.isNullOrBlank()) return null
        val match = mandatoryLineRegex.find(releaseBody) ?: return null
        return match.groupValues.getOrNull(1)?.equals("true", ignoreCase = true)
    }

    fun parseUpdateJsonManifest(rawJson: String): UpdateMetadataManifest? {
        return runCatching {
            val obj = mapAdapter.fromJson(rawJson) ?: return null
            val code = obj.longVal("versionCode", -1L)
            if (code <= 0L) return null
            val name = obj.str("versionName").ifBlank { obj.str("version") }
            val apkUrl = obj.str("apkUrl").ifBlank { obj.str("downloadUrl") }
                .takeIf { it.isNotBlank() }
            val notes = obj.str("releaseNotes").ifBlank { obj.str("changelog") }
                .takeIf { it.isNotBlank() }
            val sha256 = obj.str("sha256")
                .lowercase(Locale.US)
                .takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }
            val mandatoryFlag = when {
                obj.containsKey("mandatory") -> obj.boolVal("mandatory", true)
                obj.containsKey("forceUpdate") -> obj.boolVal("forceUpdate", true)
                else -> true
            }
            UpdateMetadataManifest(
                versionCode = code,
                versionName = name,
                apkUrl = apkUrl,
                releaseNotes = notes,
                sha256 = sha256,
                mandatory = mandatoryFlag
            )
        }.getOrNull()
    }

    /**
     * Parses a GitHub `/releases/latest` JSON payload and optionally merges an `update.json` manifest.
     */
    fun parseGitHubReleaseJson(
        rawJson: String,
        manifestOverride: UpdateMetadataManifest? = null
    ): AppUpdateRelease? {
        return runCatching {
            val root = mapAdapter.fromJson(rawJson) ?: return null
            if (root.boolVal("draft", false)) return null

            val tagName = root.str("tag_name")
            val releaseTitle = root.str("name").ifBlank { tagName.ifBlank { "EduSangam Update" } }
            val releaseBody = root.str("body")
            val htmlUrl = root.str("html_url").ifBlank { AppUpdateConfig.RELEASES_PAGE_URL }

            val assets = root.objectList("assets")
            var chosenApkUrl = ""
            var chosenApkName = ""
            var chosenApkSize = 0L

            if (assets.isNotEmpty()) {
                val apkAssets = mutableListOf<Triple<String, String, Long>>()
                for (asset in assets) {
                    val name = asset.str("name")
                    val downloadUrl = asset.str("browser_download_url")
                    val size = asset.longVal("size", 0L)
                    if (name.endsWith(".apk", ignoreCase = true) && isTrustedHttpsUpdateUrl(downloadUrl)) {
                        apkAssets.add(Triple(name, downloadUrl, size))
                    }
                }
                // Prefer release-signed APK if multiple APKs exist, otherwise pick first available APK
                val preferred = apkAssets.firstOrNull { (name, _, _) ->
                    name.contains("release", ignoreCase = true) && !name.contains("unsigned", ignoreCase = true)
                } ?: apkAssets.firstOrNull { (name, _, _) ->
                    !name.contains("unsigned", ignoreCase = true)
                } ?: apkAssets.firstOrNull()

                if (preferred != null) {
                    chosenApkName = preferred.first
                    chosenApkUrl = preferred.second
                    chosenApkSize = preferred.third
                }
            }

            // Allow update.json manifest to override APK URL only if trusted HTTPS GitHub URL
            val manifestApkUrl = manifestOverride?.apkUrl?.takeIf { isTrustedHttpsUpdateUrl(it) }
            val finalApkUrl = manifestApkUrl ?: chosenApkUrl
            if (!isTrustedHttpsUpdateUrl(finalApkUrl)) return null

            val explicitCode = manifestOverride?.versionCode
                ?: extractExplicitVersionCode(releaseBody)

            val cleanedVersionName = manifestOverride?.versionName?.ifBlank { null }
                ?: normalizeVersionName(tagName).ifBlank { normalizeVersionName(releaseTitle) }
                .ifBlank { "New Version" }

            val cleanedNotes = manifestOverride?.releaseNotes?.ifBlank { null }
                ?: sanitizeReleaseNotes(releaseBody)

            val sha256 = manifestOverride?.sha256 ?: extractSha256FromBody(releaseBody)
            val isMandatory = manifestOverride?.mandatory
                ?: extractMandatoryFromBody(releaseBody)
                ?: true

            AppUpdateRelease(
                versionCode = explicitCode ?: 0L,
                versionName = cleanedVersionName,
                tagName = tagName,
                releaseTitle = releaseTitle,
                releaseNotes = cleanedNotes,
                apkDownloadUrl = finalApkUrl,
                apkFileName = chosenApkName.ifBlank { "edusangam-update.apk" },
                apkSizeBytes = chosenApkSize,
                expectedSha256 = sha256,
                hasExplicitVersionCode = explicitCode != null,
                htmlUrl = htmlUrl,
                isMandatory = isMandatory
            )
        }.getOrNull()
    }

    /**
     * Finds the download URL for an optional `update.json` or `version.json` asset inside a GitHub release.
     */
    fun findMetadataAssetUrl(rawReleaseJson: String): String? {
        return runCatching {
            val root = mapAdapter.fromJson(rawReleaseJson) ?: return null
            val assets = root.objectList("assets")
            for (asset in assets) {
                val name = asset.str("name").lowercase(Locale.US)
                val url = asset.str("browser_download_url")
                if ((name == "update.json" || name == "version.json") && isTrustedHttpsUpdateUrl(url)) {
                    return url
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Authoritative update comparison:
     * - When explicit `versionCode` is available (via `update.json` or `versionCode: N` in release body),
     *   strictly compare `release.versionCode > installedVersionCode`.
     * - Otherwise fall back to semantic version comparison (`tag_name` vs `installedVersionName`) so
     *   older releases like `v1.0.0` never falsely trigger on installed `2.0`.
     */
    fun isUpdateAvailable(
        installedVersionCode: Long,
        installedVersionName: String,
        release: AppUpdateRelease
    ): Boolean {
        if (release.hasExplicitVersionCode && release.versionCode > 0L) {
            return release.versionCode > installedVersionCode
        }
        return compareSemanticVersions(release.versionName, installedVersionName) > 0
    }

    fun normalizeVersionName(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * Compares dot-separated numeric version strings (e.g., "2.1.0" vs "2.0" -> > 0).
     */
    fun compareSemanticVersions(remote: String, installed: String): Int {
        val remoteParts = extractNumericVersionParts(remote)
        val installedParts = extractNumericVersionParts(installed)
        if (remoteParts.isEmpty() || installedParts.isEmpty()) return 0
        val maxLen = maxOf(remoteParts.size, installedParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = installedParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }

    private fun extractNumericVersionParts(version: String): List<Int> {
        val cleaned = normalizeVersionName(version)
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isBlank()) return emptyList()
        return cleaned.split('.').mapNotNull { part ->
            part.trim().takeWhile { it.isDigit() }.toIntOrNull()
        }
    }

    private fun sanitizeReleaseNotes(body: String): String {
        if (body.isBlank()) {
            return "Includes stability improvements, bug fixes, and the latest EduSangam enhancements."
        }
        val filteredLines = body.lines()
            .filterNot { line ->
                val t = line.trim()
                t.startsWith("<!--") ||
                    explicitVersionCodeRegex.matches(t) ||
                    sha256LineRegex.matches(t) ||
                    mandatoryLineRegex.matches(t)
            }
            .joinToString("\n")
            .trim()
        return filteredLines.ifBlank {
            "Includes stability improvements, bug fixes, and the latest EduSangam enhancements."
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}
