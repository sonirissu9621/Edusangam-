package com.example.ui.components

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.update.AppUpdateRelease
import com.example.update.AppUpdateUiState
import com.example.update.UpdateVersionParser
import com.example.viewmodel.AppUpdateViewModel

@Composable
fun AppUpdateDialogHost(
    updateViewModel: AppUpdateViewModel
) {
    val uiState by updateViewModel.uiState.collectAsStateWithLifecycle()

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        updateViewModel.onReturnedFromInstallPermissionSettings()
    }

    val packageInstallerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        updateViewModel.onInstallerReturned()
    }

    // Automatically launch official Android Package Installer once APK is verified and permission granted
    LaunchedEffect(uiState) {
        val ready = uiState as? AppUpdateUiState.ReadyToInstall ?: return@LaunchedEffect
        try {
            val installIntent = updateViewModel.buildPackageInstallerIntent(ready.verifiedApkFile)
            packageInstallerLauncher.launch(installIntent)
        } catch (e: ActivityNotFoundException) {
            updateViewModel.onInstallerLaunchFailed(
                "Android package installer could not be opened on this device."
            )
        } catch (e: Exception) {
            updateViewModel.onInstallerLaunchFailed(
                e.localizedMessage ?: "Failed to launch Android package installer."
            )
        }
    }

    when (val state = uiState) {
        is AppUpdateUiState.Hidden -> Unit

        is AppUpdateUiState.CheckingManual -> {
            AlertDialog(
                onDismissRequest = { updateViewModel.closeDialog() },
                title = { Text("Checking for Updates") },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = RoyalBluePrimary,
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            "Contacting official EduSangam GitHub Releases…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { updateViewModel.closeDialog() }) {
                        Text("Close")
                    }
                }
            )
        }

        is AppUpdateUiState.UpToDate -> {
            AlertDialog(
                onDismissRequest = { updateViewModel.closeDialog() },
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = { Text("You're Up to Date") },
                text = {
                    Text(
                        text = "EduSangam v${state.currentVersionName} (Build ${state.currentVersionCode}) is already the latest published version.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { updateViewModel.closeDialog() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoyalBluePrimary,
                            contentColor = PureWhite
                        )
                    ) {
                        Text("Great")
                    }
                }
            )
        }

        is AppUpdateUiState.UpdateAvailable -> {
            val isMandatory = state.release.isMandatory
            BrandedUpdateDialogFrame(
                dismissible = !isMandatory,
                onDismiss = { if (!isMandatory) updateViewModel.dismissForLater() },
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = if (isMandatory) "Mandatory Update Required" else "New Update Available",
                headerSubtitle = if (isMandatory) {
                    "Please update EduSangam to the latest version to continue"
                } else {
                    "Get the latest features, improvements & security updates"
                }
            ) {
                if (isMandatory) {
                    Surface(
                        color = GoldContainerLight,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = GoldDark,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "This update is required to continue using EduSangam smoothly and securely.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyDeep,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                ReleaseNotesBox(state.release)

                if (state.release.apkSizeBytes > 0L) {
                    Text(
                        text = "Download size: ${UpdateVersionParser.formatBytes(state.release.apkSizeBytes)} • Verified official APK",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateTextSecondary
                    )
                }

                Button(
                    onClick = { updateViewModel.startUpdateDownload(state.release) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("update_now_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoyalBluePrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Update Now", fontWeight = FontWeight.Bold)
                }

                if (!isMandatory) {
                    TextButton(
                        onClick = { updateViewModel.dismissForLater() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_later_button")
                    ) {
                        Text("Later", color = SlateTextSecondary, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        is AppUpdateUiState.Downloading -> {
            BrandedUpdateDialogFrame(
                dismissible = false,
                onDismiss = {},
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = "Downloading Update",
                headerSubtitle = "Please keep EduSangam open while downloading…"
            ) {
                val fraction = state.progressFraction
                val percentText = state.percent?.let { "$it%" } ?: "Downloading…"
                val bytesLabel = if (state.totalBytes > 0L) {
                    "${UpdateVersionParser.formatBytes(state.downloadedBytes)} / ${UpdateVersionParser.formatBytes(state.totalBytes)}"
                } else {
                    UpdateVersionParser.formatBytes(state.downloadedBytes)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bytesLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = NavyDeep,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = percentText,
                        style = MaterialTheme.typography.titleSmall,
                        color = RoyalBluePrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .testTag("update_download_progress"),
                        color = RoyalBluePrimary,
                        trackColor = SkyBlueLight
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        color = RoyalBluePrimary,
                        trackColor = SkyBlueLight
                    )
                }

                OutlinedButton(
                    onClick = { updateViewModel.cancelDownload() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("update_cancel_download_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel Download")
                }
            }
        }

        is AppUpdateUiState.Verifying -> {
            BrandedUpdateDialogFrame(
                dismissible = false,
                onDismiss = {},
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = "Verifying APK Integrity",
                headerSubtitle = "Checking package compatibility & security signature…"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = RoyalBluePrimary,
                        strokeWidth = 3.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Verifying downloaded update package…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NavyDeep
                    )
                }
            }
        }

        is AppUpdateUiState.InstallPermissionRequired -> {
            val isMandatory = state.release.isMandatory
            BrandedUpdateDialogFrame(
                dismissible = !isMandatory,
                onDismiss = { if (!isMandatory) updateViewModel.dismissForLater() },
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = "Allow App Installation",
                headerSubtitle = "One-time Android security permission required"
            ) {
                Surface(
                    color = GoldContainerLight,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = GoldDark
                        )
                        Text(
                            text = "The EduSangam update APK has been downloaded and verified. Enable \"Allow from this source\" in Android Settings to open the official installer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                    }
                }

                Button(
                    onClick = {
                        try {
                            unknownSourcesLauncher.launch(updateViewModel.buildUnknownSourcesSettingsIntent())
                        } catch (e: Exception) {
                            updateViewModel.onInstallerLaunchFailed(
                                "Could not open Install Unknown Apps settings on this device."
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("update_grant_install_permission_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoyalBluePrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Icon(Icons.Default.InstallMobile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Permission Settings", fontWeight = FontWeight.Bold)
                }

                if (!isMandatory) {
                    TextButton(
                        onClick = { updateViewModel.dismissForLater() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Later", color = SlateTextSecondary)
                    }
                }
            }
        }

        is AppUpdateUiState.ReadyToInstall -> {
            val isMandatory = state.release.isMandatory
            BrandedUpdateDialogFrame(
                dismissible = !isMandatory,
                onDismiss = { if (!isMandatory) updateViewModel.onInstallerReturned() },
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = "Opening Android Installer",
                headerSubtitle = "Tap Install on the system confirmation screen"
            ) {
                Surface(
                    color = SuccessContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = SuccessGreen)
                        Text(
                            text = "APK verified successfully. Launching the official Android Package Installer…",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                    }
                }
            }
        }

        is AppUpdateUiState.InstallCancelled -> {
            val isMandatory = state.release.isMandatory
            BrandedUpdateDialogFrame(
                dismissible = !isMandatory,
                onDismiss = { if (!isMandatory) updateViewModel.dismissForLater() },
                currentVersionName = state.currentVersionName,
                currentVersionCode = state.currentVersionCode,
                release = state.release,
                headerTitle = if (isMandatory) "Update Installation Required" else "Installation Not Completed",
                headerSubtitle = if (isMandatory) {
                    "Install the downloaded update to continue using EduSangam"
                } else {
                    "Your verified update is ready whenever you want to install"
                }
            ) {
                Text(
                    text = if (isMandatory) {
                        "The Android package installer was closed before completing the update. Tap Install Now below to finish updating without re-downloading."
                    } else {
                        "You cancelled the Android package installer. No changes were made. Tap Install Now to continue without re-downloading, or choose Later."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateTextSecondary
                )

                Button(
                    onClick = { updateViewModel.retryInstallFromCachedApk() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("update_retry_install_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoyalBluePrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Icon(Icons.Default.InstallMobile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Install Now", fontWeight = FontWeight.Bold)
                }

                if (!isMandatory) {
                    TextButton(
                        onClick = { updateViewModel.dismissForLater() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Later", color = SlateTextSecondary)
                    }
                }
            }
        }

        is AppUpdateUiState.Error -> {
            val isMandatory = state.release?.isMandatory == true
            AlertDialog(
                onDismissRequest = { if (!isMandatory) updateViewModel.closeDialog() },
                properties = DialogProperties(
                    dismissOnBackPress = !isMandatory,
                    dismissOnClickOutside = !isMandatory
                ),
                icon = {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = ErrorCrimson,
                        modifier = Modifier.size(34.dp)
                    )
                },
                title = { Text(if (isMandatory) "Required Update Interrupted" else "Update Could Not Complete") },
                text = {
                    Surface(
                        color = ErrorContainerLight,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { updateViewModel.retryAfterError() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoyalBluePrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("update_retry_button")
                    ) {
                        Text("Retry")
                    }
                },
                dismissButton = if (!isMandatory) {
                    {
                        TextButton(onClick = { updateViewModel.dismissForLater() }) {
                            Text("Later")
                        }
                    }
                } else {
                    null
                }
            )
        }
    }
}

@Composable
private fun BrandedUpdateDialogFrame(
    dismissible: Boolean,
    onDismiss: () -> Unit,
    currentVersionName: String,
    currentVersionCode: Long,
    release: AppUpdateRelease,
    headerTitle: String,
    headerSubtitle: String,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = PureWhite,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, BlueBorderSoft),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Branded Royal Blue & Gold Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(GoldPrimary.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = "App Update",
                                tint = GoldLight,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = headerSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = PureWhite.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Current vs Latest Version Comparison Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VersionChipCard(
                            label = "CURRENT",
                            versionText = "v$currentVersionName",
                            codeText = "Code $currentVersionCode",
                            containerColor = IceBlueMist,
                            accentColor = RoyalBlueDeep,
                            modifier = Modifier.weight(1f)
                        )
                        VersionChipCard(
                            label = "LATEST",
                            versionText = "v${release.versionName}",
                            codeText = if (release.hasExplicitVersionCode && release.versionCode > 0L) {
                                "Code ${release.versionCode}"
                            } else {
                                release.tagName.ifBlank { "New" }
                            },
                            containerColor = GoldContainerLight,
                            accentColor = GoldDark,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    content()
                }
            }
        }
    }
}

@Composable
private fun VersionChipCard(
    label: String,
    versionText: String,
    codeText: String,
    containerColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = versionText,
                style = MaterialTheme.typography.titleMedium,
                color = NavyDeep,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = codeText,
                style = MaterialTheme.typography.labelSmall,
                color = SlateTextSecondary
            )
        }
    }
}

@Composable
private fun ReleaseNotesBox(release: AppUpdateRelease) {
    Surface(
        color = IceBlueMist.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BlueBorderSoft),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 150.dp)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "What's New in ${release.releaseTitle}",
                style = MaterialTheme.typography.labelLarge,
                color = NavyDeep,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = SlateTextSecondary
            )
        }
    }
}
