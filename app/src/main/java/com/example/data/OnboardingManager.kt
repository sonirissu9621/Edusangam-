package com.example.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties
import java.util.UUID

/**
 * Central configuration for the EduSangam full-screen onboarding flow.
 *
 * Bump [CURRENT_ONBOARDING_VERSION] in any future APK release when the onboarding
 * experience changes so existing students see the updated slides once without losing
 * their account, login session, purchases, or payment history.
 */
object OnboardingConfig {
    const val CURRENT_ONBOARDING_VERSION: Int = 1
    const val ONBOARDING_SLIDE_COUNT: Int = 4
    const val STORY_SLIDE_DURATION_MS: Long = 6500L
}

data class OnboardingStateRecord(
    val installId: String,
    val completedOnboardingVersion: Int,
    val completedAppVersionCode: Int,
    val completedAtEpochMs: Long
)

/**
 * Pure, unit-testable policy determining whether onboarding must be displayed.
 *
 * Relies on an installation-scoped marker stored in [Context.getNoBackupFilesDir]
 * (which is wiped on uninstall and excluded from Android Auto Backup) cross-checked
 * against [SharedPreferences] so:
 *  - New installs show onboarding before login.
 *  - Uninstall + reinstall shows onboarding again even if prefs were restored.
 *  - Future APK updates that bump [OnboardingConfig.CURRENT_ONBOARDING_VERSION]
 *    show onboarding once again without signing users out.
 *  - Subsequent normal app launches skip onboarding immediately.
 */
object OnboardingDecisionPolicy {

    fun shouldShowOnboarding(
        markerRecord: OnboardingStateRecord?,
        prefsInstallId: String?,
        prefsCompletedVersion: Int?,
        currentOnboardingVersion: Int = OnboardingConfig.CURRENT_ONBOARDING_VERSION
    ): Boolean {
        if (markerRecord == null) return true
        if (markerRecord.installId.isBlank()) return true
        if (markerRecord.completedOnboardingVersion < currentOnboardingVersion) return true
        if (!prefsInstallId.isNullOrBlank() && prefsInstallId != markerRecord.installId) return true
        if (prefsCompletedVersion != null && prefsCompletedVersion < currentOnboardingVersion) return true
        return false
    }
}

/**
 * File-backed installation marker stored in [Context.getNoBackupFilesDir].
 * Separated from Android [Context] so pure-JVM unit tests can verify persistence,
 * reinstall wipe behavior, and version upgrades directly.
 */
class OnboardingFileStore(private val markerDirectory: File) {

    private val markerFile: File
        get() = File(markerDirectory, MARKER_FILE_NAME)

    fun readRecord(): OnboardingStateRecord? {
        val file = markerFile
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val props = Properties()
            FileInputStream(file).use { props.load(it) }
            val installId = props.getProperty(KEY_INSTALL_ID).orEmpty().trim()
            val onboardingVer = props.getProperty(KEY_ONBOARDING_VERSION)?.toIntOrNull() ?: return@runCatching null
            val appVersionCode = props.getProperty(KEY_APP_VERSION_CODE)?.toIntOrNull() ?: 0
            val completedAt = props.getProperty(KEY_COMPLETED_AT)?.toLongOrNull() ?: 0L
            if (installId.isBlank()) return@runCatching null
            OnboardingStateRecord(
                installId = installId,
                completedOnboardingVersion = onboardingVer,
                completedAppVersionCode = appVersionCode,
                completedAtEpochMs = completedAt
            )
        }.getOrNull()
    }

    fun writeRecord(record: OnboardingStateRecord) {
        runCatching {
            if (!markerDirectory.exists()) {
                markerDirectory.mkdirs()
            }
            val props = Properties().apply {
                setProperty(KEY_INSTALL_ID, record.installId)
                setProperty(KEY_ONBOARDING_VERSION, record.completedOnboardingVersion.toString())
                setProperty(KEY_APP_VERSION_CODE, record.completedAppVersionCode.toString())
                setProperty(KEY_COMPLETED_AT, record.completedAtEpochMs.toString())
            }
            val tempFile = File(markerDirectory, "$MARKER_FILE_NAME.tmp")
            FileOutputStream(tempFile).use { out ->
                props.store(out, "EduSangam installation-scoped onboarding state")
            }
            if (!tempFile.renameTo(markerFile)) {
                tempFile.copyTo(markerFile, overwrite = true)
                tempFile.delete()
            }
        }
    }

    companion object {
        private const val MARKER_FILE_NAME = "edusangam_onboarding_state.properties"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_ONBOARDING_VERSION = "completed_onboarding_version"
        private const val KEY_APP_VERSION_CODE = "completed_app_version_code"
        private const val KEY_COMPLETED_AT = "completed_at_epoch_ms"
    }
}

/**
 * Android persistence store combining [Context.getNoBackupFilesDir] (reinstall-safe
 * installation marker) and [SharedPreferences] metadata.
 *
 * Opening the App Guide from Home never resets this store and never affects user login.
 */
class OnboardingStateStore(context: Context) {

    private val appContext = context.applicationContext
    private val fileStore = OnboardingFileStore(appContext.noBackupFilesDir)
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun shouldShowOnboarding(
        currentOnboardingVersion: Int = OnboardingConfig.CURRENT_ONBOARDING_VERSION
    ): Boolean {
        val marker = fileStore.readRecord()
        val prefsInstallId = prefs.getString(PREF_INSTALL_ID, null)
        val prefsVersion = if (prefs.contains(PREF_ONBOARDING_VERSION)) {
            prefs.getInt(PREF_ONBOARDING_VERSION, 0)
        } else {
            null
        }
        return OnboardingDecisionPolicy.shouldShowOnboarding(
            markerRecord = marker,
            prefsInstallId = prefsInstallId,
            prefsCompletedVersion = prefsVersion,
            currentOnboardingVersion = currentOnboardingVersion
        )
    }

    fun markOnboardingCompleted(
        appVersionCode: Int,
        onboardingVersion: Int = OnboardingConfig.CURRENT_ONBOARDING_VERSION
    ) {
        val existingInstallId = fileStore.readRecord()?.installId?.takeIf { it.isNotBlank() }
        val installId = existingInstallId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val record = OnboardingStateRecord(
            installId = installId,
            completedOnboardingVersion = onboardingVersion,
            completedAppVersionCode = appVersionCode,
            completedAtEpochMs = now
        )
        fileStore.writeRecord(record)
        prefs.edit()
            .putString(PREF_INSTALL_ID, installId)
            .putInt(PREF_ONBOARDING_VERSION, onboardingVersion)
            .putInt(PREF_APP_VERSION_CODE, appVersionCode)
            .putLong(PREF_COMPLETED_AT, now)
            .apply()
    }

    fun getCompletedOnboardingVersion(): Int? = fileStore.readRecord()?.completedOnboardingVersion

    companion object {
        private const val PREFS_NAME = "edusangam_onboarding_prefs"
        private const val PREF_INSTALL_ID = "install_id"
        private const val PREF_ONBOARDING_VERSION = "completed_onboarding_version"
        private const val PREF_APP_VERSION_CODE = "completed_app_version_code"
        private const val PREF_COMPLETED_AT = "completed_at_epoch_ms"
    }
}
