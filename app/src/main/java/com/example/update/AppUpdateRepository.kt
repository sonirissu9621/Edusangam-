package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class ApkVerificationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val archiveVersionCode: Long = 0L,
    val archiveVersionName: String = ""
)

class AppUpdateRepository(
    private val context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val metadataHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getInstalledVersionCode(): Long {
        return runCatching {
            val pkgInfo = getInstalledPackageInfo(0)
            PackageInfoCompat.getLongVersionCode(pkgInfo)
        }.getOrDefault(com.example.BuildConfig.VERSION_CODE.toLong())
    }

    fun getInstalledVersionName(): String {
        return runCatching {
            getInstalledPackageInfo(0).versionName.orEmpty().ifBlank { com.example.BuildConfig.VERSION_NAME }
        }.getOrDefault(com.example.BuildConfig.VERSION_NAME)
    }

    fun getDismissedVersionKey(): String {
        return prefs.getString(KEY_DISMISSED_VERSION, "").orEmpty()
    }

    fun markReleaseDismissed(release: AppUpdateRelease) {
        prefs.edit().putString(KEY_DISMISSED_VERSION, releaseIdentityKey(release)).apply()
    }

    fun isReleaseDismissed(release: AppUpdateRelease): Boolean {
        return getDismissedVersionKey() == releaseIdentityKey(release)
    }

    private fun releaseIdentityKey(release: AppUpdateRelease): String {
        return if (release.hasExplicitVersionCode && release.versionCode > 0L) {
            "code_${release.versionCode}"
        } else {
            "tag_${release.tagName.ifBlank { release.versionName }}"
        }
    }

    /**
     * Fetches the latest published release from the official EduSangam GitHub Releases API.
     * If the release attaches an `update.json` or `version.json` asset, fetches and merges it
     * for exact `versionCode` and optional SHA-256 checksum verification.
     */
    suspend fun fetchLatestRelease(): Result<AppUpdateRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(AppUpdateConfig.LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EduSangam-Android/${getInstalledVersionName()}")
                .get()
                .build()

            val rawReleaseJson = metadataHttpClient.newCall(request).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext Result.success(null)
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Update server returned HTTP ${resp.code}. Please try again later.")
                    )
                }
                resp.body?.string().orEmpty()
            }

            if (rawReleaseJson.isBlank()) {
                return@withContext Result.success(null)
            }

            val manifestUrl = UpdateVersionParser.findMetadataAssetUrl(rawReleaseJson)
            val manifestOverride = if (!manifestUrl.isNullOrBlank()) {
                runCatching {
                    val mReq = Request.Builder()
                        .url(manifestUrl)
                        .header("Accept", "application/json")
                        .header("User-Agent", "EduSangam-Android/${getInstalledVersionName()}")
                        .get()
                        .build()
                    metadataHttpClient.newCall(mReq).execute().use { mResp ->
                        if (mResp.isSuccessful) {
                            UpdateVersionParser.parseUpdateJsonManifest(mResp.body?.string().orEmpty())
                        } else null
                    }
                }.getOrNull()
            } else null

            val parsed = UpdateVersionParser.parseGitHubReleaseJson(rawReleaseJson, manifestOverride)
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Unable to check for updates right now. Please check your internet connection.",
                    e
                )
            )
        }
    }

    /**
     * Downloads the release APK into app-private `cacheDir/updates/` with live byte progress.
     * Uses an atomic `.part` -> `.apk` rename so interrupted downloads never leave corrupt APKs.
     */
    suspend fun downloadApk(
        release: AppUpdateRelease,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!UpdateVersionParser.isTrustedHttpsUpdateUrl(release.apkDownloadUrl)) {
            return@withContext Result.failure(
                SecurityException("Blocked untrusted update download URL.")
            )
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVersionSuffix = if (release.versionCode > 0L) {
            "v${release.versionCode}"
        } else {
            release.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        }
        val targetFile = File(updatesDir, "edusangam-update-$safeVersionSuffix.apk")
        val tempFile = File(updatesDir, "edusangam-update-$safeVersionSuffix.apk.part")

        // Clean up older APKs before downloading
        updatesDir.listFiles()?.forEach { file ->
            if (file.name != targetFile.name && file.name != tempFile.name) {
                runCatching { file.delete() }
            }
        }
        if (tempFile.exists()) runCatching { tempFile.delete() }

        try {
            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "EduSangam-Android/${getInstalledVersionName()}")
                .get()
                .build()

            downloadHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("APK download failed (HTTP ${response.code}). Please retry.")
                    )
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK download response."))

                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastReportedMs = 0L

                onProgress(0L, totalBytes)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportedMs >= 100L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastReportedMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L || (totalBytes > 0L && downloaded != totalBytes)) {
                    runCatching { tempFile.delete() }
                    return@withContext Result.failure(
                        IllegalStateException("Incomplete APK download. Please check your connection and retry.")
                    )
                }
            }

            if (targetFile.exists()) runCatching { targetFile.delete() }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                runCatching { tempFile.delete() }
            }

            Result.success(targetFile)
        } catch (e: CancellationException) {
            runCatching { tempFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            Result.failure(
                IllegalStateException(
                    "Download interrupted. Please check your network and tap Retry.",
                    e
                )
            )
        }
    }

    /**
     * Verifies that the downloaded APK file is intact, targets this exact applicationId,
     * has a strictly newer versionCode, supports this device's Android API level, matches any
     * published SHA-256 digest, and has compatible signing certificates when readable.
     */
    suspend fun verifyDownloadedApk(
        apkFile: File,
        release: AppUpdateRelease
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return@withContext ApkVerificationResult(false, "Downloaded APK file is missing or empty.")
        }

        // Optional SHA-256 integrity verification if published in update.json / release notes
        val expectedSha = release.expectedSha256
        if (!expectedSha.isNullOrBlank()) {
            val actualSha = computeSha256(apkFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                runCatching { apkFile.delete() }
                return@withContext ApkVerificationResult(
                    false,
                    "APK security checksum verification failed. Please retry the download."
                )
            }
        }

        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: run {
                runCatching { apkFile.delete() }
                return@withContext ApkVerificationResult(
                    false,
                    "Downloaded file is not a valid Android APK package. Please retry."
                )
            }

        if (archiveInfo.packageName != context.packageName) {
            runCatching { apkFile.delete() }
            return@withContext ApkVerificationResult(
                false,
                "Update package mismatch (${archiveInfo.packageName}). Installation blocked for your safety."
            )
        }

        val installedVersionCode = getInstalledVersionCode()
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode <= installedVersionCode) {
            runCatching { apkFile.delete() }
            return@withContext ApkVerificationResult(
                false,
                "Downloaded APK (code $archiveVersionCode) is not newer than your installed version ($installedVersionCode)."
            )
        }

        val minSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 0
        if (minSdk > Build.VERSION.SDK_INT) {
            runCatching { apkFile.delete() }
            return@withContext ApkVerificationResult(
                false,
                "This update requires Android API $minSdk or higher and is not compatible with your device."
            )
        }

        // Check signing certificate compatibility when both installed and archive signatures are readable
        val archiveSigs = extractSignatureDigests(archiveInfo)
        val installedSigs = runCatching {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            extractSignatureDigests(getInstalledPackageInfo(flags))
        }.getOrDefault(emptySet())

        if (archiveSigs.isNotEmpty() && installedSigs.isNotEmpty() && archiveSigs.intersect(installedSigs).isEmpty()) {
            runCatching { apkFile.delete() }
            return@withContext ApkVerificationResult(
                false,
                "Update APK signature does not match the installed EduSangam app. Please download the officially signed APK."
            )
        }

        ApkVerificationResult(
            isValid = true,
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveInfo.versionName.orEmpty().ifBlank { release.versionName }
        )
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    /**
     * Builds an official Android Package Installer intent backed by scoped FileProvider content URI.
     * Never installs silently or bypasses Android security prompts.
     */
    fun buildPackageInstallerIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
    }

    fun purgeCachedUpdates() {
        val updatesDir = File(context.cacheDir, "updates")
        if (updatesDir.exists()) {
            updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private fun getInstalledPackageInfo(flags: Int): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, flags)
        }
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, apkPath: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                ?: pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, flags)
                ?: @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apkPath, 0)
        }
    }

    private fun extractSignatureDigests(pkgInfo: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        } ?: return emptySet()

        return signatures.mapNotNull { sig ->
            runCatching {
                val md = MessageDigest.getInstance("SHA-256")
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "edusangam_app_update_prefs"
        private const val KEY_DISMISSED_VERSION = "dismissed_version_key"
    }
}
