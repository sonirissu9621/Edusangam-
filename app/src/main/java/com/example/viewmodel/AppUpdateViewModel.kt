package com.example.viewmodel

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.update.AppUpdateRelease
import com.example.update.AppUpdateRepository
import com.example.update.AppUpdateUiState
import com.example.update.UpdateVersionParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class AppUpdateViewModel(
    private val repository: AppUpdateRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Hidden)
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var hasRunStartupCheck = false
    private var activeDownloadJob: Job? = null
    private var lastFetchedRelease: AppUpdateRelease? = null
    private var lastVerifiedApkFile: File? = null

    val installedVersionName: String
        get() = repository.getInstalledVersionName()

    val installedVersionCode: Long
        get() = repository.getInstalledVersionCode()

    fun checkOnStartupOnce() {
        if (hasRunStartupCheck) return
        hasRunStartupCheck = true
        checkForUpdates(isManualCheck = false)
    }

    fun checkForUpdates(isManualCheck: Boolean) {
        val currentName = installedVersionName
        val currentCode = installedVersionCode

        if (isManualCheck) {
            _uiState.value = AppUpdateUiState.CheckingManual
        }

        viewModelScope.launch {
            repository.fetchLatestRelease()
                .onSuccess { release ->
                    if (release == null || !UpdateVersionParser.isUpdateAvailable(currentCode, currentName, release)) {
                        if (isManualCheck) {
                            _uiState.value = AppUpdateUiState.UpToDate(currentName, currentCode)
                        } else {
                            _uiState.value = AppUpdateUiState.Hidden
                        }
                        return@onSuccess
                    }

                    lastFetchedRelease = release
                    // Only optional updates respect a previous "Later" dismissal; mandatory updates always prompt
                    if (!isManualCheck && !release.isMandatory && repository.isReleaseDismissed(release)) {
                        _uiState.value = AppUpdateUiState.Hidden
                        return@onSuccess
                    }

                    _uiState.value = AppUpdateUiState.UpdateAvailable(
                        currentVersionName = currentName,
                        currentVersionCode = currentCode,
                        release = release
                    )
                }
                .onFailure { err ->
                    // On automatic startup check, stay completely silent so the app remains 100% usable offline
                    if (isManualCheck) {
                        _uiState.value = AppUpdateUiState.Error(
                            currentVersionName = currentName,
                            currentVersionCode = currentCode,
                            message = err.localizedMessage
                                ?: "Unable to reach the update server. Check your internet connection and retry.",
                            release = null
                        )
                    } else {
                        _uiState.value = AppUpdateUiState.Hidden
                    }
                }
        }
    }

    fun startUpdateDownload(release: AppUpdateRelease? = lastFetchedRelease) {
        val targetRelease = release ?: return
        lastFetchedRelease = targetRelease
        activeDownloadJob?.cancel()

        val currentName = installedVersionName
        val currentCode = installedVersionCode

        activeDownloadJob = viewModelScope.launch {
            _uiState.value = AppUpdateUiState.Downloading(
                currentVersionName = currentName,
                currentVersionCode = currentCode,
                release = targetRelease,
                downloadedBytes = 0L,
                totalBytes = targetRelease.apkSizeBytes
            )

            try {
                val downloadResult = repository.downloadApk(targetRelease) { downloaded, total ->
                    _uiState.value = AppUpdateUiState.Downloading(
                        currentVersionName = currentName,
                        currentVersionCode = currentCode,
                        release = targetRelease,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }

                downloadResult.onFailure { err ->
                    _uiState.value = AppUpdateUiState.Error(
                        currentVersionName = currentName,
                        currentVersionCode = currentCode,
                        message = err.localizedMessage ?: "Failed to download the update APK. Please retry.",
                        release = targetRelease
                    )
                    return@launch
                }

                val apkFile = downloadResult.getOrThrow()
                _uiState.value = AppUpdateUiState.Verifying(
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    release = targetRelease
                )

                val verification = repository.verifyDownloadedApk(apkFile, targetRelease)
                if (!verification.isValid) {
                    _uiState.value = AppUpdateUiState.Error(
                        currentVersionName = currentName,
                        currentVersionCode = currentCode,
                        message = verification.errorMessage ?: "Downloaded APK failed verification.",
                        release = targetRelease
                    )
                    return@launch
                }

                lastVerifiedApkFile = apkFile
                proceedToInstallWithPermissionCheck(targetRelease, apkFile)
            } catch (_: CancellationException) {
                // User cancelled download cleanly — revert to UpdateAvailable so they can retry or tap Later
                _uiState.value = AppUpdateUiState.UpdateAvailable(
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    release = targetRelease
                )
            }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
    }

    fun retryAfterError() {
        val current = _uiState.value
        val release = (current as? AppUpdateUiState.Error)?.release ?: lastFetchedRelease
        if (release != null) {
            startUpdateDownload(release)
        } else {
            checkForUpdates(isManualCheck = true)
        }
    }

    fun retryInstallFromCachedApk() {
        val release = lastFetchedRelease ?: return
        val apkFile = lastVerifiedApkFile
        if (apkFile != null && apkFile.exists() && apkFile.length() > 0L) {
            proceedToInstallWithPermissionCheck(release, apkFile)
        } else {
            startUpdateDownload(release)
        }
    }

    fun onReturnedFromInstallPermissionSettings() {
        val current = _uiState.value
        val release = when (current) {
            is AppUpdateUiState.InstallPermissionRequired -> current.release
            else -> lastFetchedRelease
        } ?: return
        val apkFile = when (current) {
            is AppUpdateUiState.InstallPermissionRequired -> current.verifiedApkFile
            else -> lastVerifiedApkFile
        } ?: return

        if (!apkFile.exists()) {
            startUpdateDownload(release)
            return
        }

        if (repository.canRequestPackageInstalls()) {
            _uiState.value = AppUpdateUiState.ReadyToInstall(
                currentVersionName = installedVersionName,
                currentVersionCode = installedVersionCode,
                release = release,
                verifiedApkFile = apkFile,
                launchNonce = System.currentTimeMillis()
            )
        } else {
            _uiState.value = AppUpdateUiState.InstallPermissionRequired(
                currentVersionName = installedVersionName,
                currentVersionCode = installedVersionCode,
                release = release,
                verifiedApkFile = apkFile
            )
        }
    }

    fun onInstallerReturned() {
        val current = _uiState.value
        if (current is AppUpdateUiState.ReadyToInstall) {
            // If installation completed, Android restarts/replaces the app process.
            // Reaching this callback means the user cancelled or deferred the system installer.
            _uiState.value = AppUpdateUiState.InstallCancelled(
                currentVersionName = current.currentVersionName,
                currentVersionCode = current.currentVersionCode,
                release = current.release,
                verifiedApkFile = current.verifiedApkFile
            )
        }
    }

    fun onInstallerLaunchFailed(errorMessage: String) {
        val release = lastFetchedRelease
        _uiState.value = AppUpdateUiState.Error(
            currentVersionName = installedVersionName,
            currentVersionCode = installedVersionCode,
            message = errorMessage,
            release = release
        )
    }

    fun dismissForLater() {
        val release = when (val state = _uiState.value) {
            is AppUpdateUiState.UpdateAvailable -> state.release
            is AppUpdateUiState.InstallPermissionRequired -> state.release
            is AppUpdateUiState.InstallCancelled -> state.release
            is AppUpdateUiState.Error -> state.release
            else -> null
        }
        // Mandatory updates cannot be dismissed or postponed
        if (release?.isMandatory == true) return

        activeDownloadJob?.cancel()
        activeDownloadJob = null
        if (release != null) {
            repository.markReleaseDismissed(release)
        }
        _uiState.value = AppUpdateUiState.Hidden
    }

    fun closeDialog() {
        val currentRelease = when (val state = _uiState.value) {
            is AppUpdateUiState.UpdateAvailable -> state.release
            is AppUpdateUiState.Downloading -> state.release
            is AppUpdateUiState.Verifying -> state.release
            is AppUpdateUiState.InstallPermissionRequired -> state.release
            is AppUpdateUiState.ReadyToInstall -> state.release
            is AppUpdateUiState.InstallCancelled -> state.release
            is AppUpdateUiState.Error -> state.release
            else -> null
        }
        if (currentRelease?.isMandatory == true) return

        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _uiState.value = AppUpdateUiState.Hidden
    }

    fun buildUnknownSourcesSettingsIntent(): Intent = repository.buildUnknownSourcesSettingsIntent()

    fun buildPackageInstallerIntent(apkFile: File): Intent = repository.buildPackageInstallerIntent(apkFile)

    private fun proceedToInstallWithPermissionCheck(release: AppUpdateRelease, apkFile: File) {
        val currentName = installedVersionName
        val currentCode = installedVersionCode
        if (repository.canRequestPackageInstalls()) {
            _uiState.value = AppUpdateUiState.ReadyToInstall(
                currentVersionName = currentName,
                currentVersionCode = currentCode,
                release = release,
                verifiedApkFile = apkFile,
                launchNonce = System.currentTimeMillis()
            )
        } else {
            _uiState.value = AppUpdateUiState.InstallPermissionRequired(
                currentVersionName = currentName,
                currentVersionCode = currentCode,
                release = release,
                verifiedApkFile = apkFile
            )
        }
    }
}
