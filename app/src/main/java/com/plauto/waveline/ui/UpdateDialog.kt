package com.plauto.waveline.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.plauto.waveline.BuildConfig
import com.plauto.waveline.R
import java.io.File
import java.util.Locale

private enum class PendingUpdateAction {
    NONE,
    DOWNLOAD,
    INSTALL,
}

/**
 * Startup & manual GitHub Release update prompt.
 * Requests Android's "Install unknown apps" permission when needed, streams the APK with live
 * progress, and launches the system package installer via [FileProvider].
 */
@Composable
fun AppUpdateDialog(
    update: AppUpdateUi,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onConsumeInstallRequest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val release = update.release ?: return
    if (!update.visible) return

    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf(PendingUpdateAction.NONE) }
    var permissionHint by remember { mutableStateOf(false) }

    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val granted = canInstallPackages(context)
        val action = pendingAction
        pendingAction = PendingUpdateAction.NONE
        if (granted) {
            permissionHint = false
            when (action) {
                PendingUpdateAction.DOWNLOAD -> onDownload()
                PendingUpdateAction.INSTALL -> update.apkPath?.let { launchApkInstaller(context, it) }
                PendingUpdateAction.NONE -> Unit
            }
        } else {
            permissionHint = true
        }
    }

    fun requestInstallPermissionThen(action: PendingUpdateAction) {
        if (canInstallPackages(context)) {
            permissionHint = false
            when (action) {
                PendingUpdateAction.DOWNLOAD -> onDownload()
                PendingUpdateAction.INSTALL -> update.apkPath?.let { launchApkInstaller(context, it) }
                PendingUpdateAction.NONE -> Unit
            }
            return
        }
        pendingAction = action
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
            val launched = runCatching { installPermissionLauncher.launch(intent) }.isSuccess
            if (!launched) {
                pendingAction = PendingUpdateAction.NONE
                permissionHint = true
            }
        }
    }

    LaunchedEffect(update.installRequested, update.apkPath) {
        if (update.installRequested && update.apkPath != null) {
            onConsumeInstallRequest()
            requestInstallPermissionThen(PendingUpdateAction.INSTALL)
        }
    }

    val sizeLabel = if (release.apkSizeBytes > 0L) " \u00B7 ${formatMb(release.apkSizeBytes)}" else ""
    val readyToInstall = !update.downloading && !update.apkPath.isNullOrBlank()

    AlertDialog(
        onDismissRequest = { if (!update.downloading) onDismiss() },
        containerColor = WaveColors.Surface,
        title = {
            Text(
                str(R.string.update_available_title),
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "${BuildConfig.VERSION_NAME} \u2192 ${release.version}$sizeLabel",
                    color = WaveColors.Accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                if (release.notes.isNotBlank() && !update.downloading) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            release.notes,
                            color = WaveColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }

                if (update.downloading) {
                    Spacer(Modifier.height(4.dp))
                    val total = update.totalBytes
                    if (total > 0L) {
                        val fraction = (update.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = WaveColors.Accent,
                            trackColor = WaveColors.SurfaceHigh,
                        )
                        Text(
                            str(
                                R.string.update_downloading_progress,
                                formatMb(update.downloadedBytes),
                                formatMb(total),
                            ),
                            color = WaveColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = WaveColors.Accent,
                            trackColor = WaveColors.SurfaceHigh,
                        )
                        Text(
                            str(R.string.update_downloading),
                            color = WaveColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                } else if (readyToInstall) {
                    Text(
                        str(R.string.update_ready_to_install),
                        color = Color.White,
                        fontSize = 13.sp,
                    )
                }

                if (permissionHint) {
                    Text(
                        str(R.string.update_permission_hint),
                        color = WaveColors.Accent,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }

                update.error?.let { err ->
                    Text(
                        err,
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            when {
                update.downloading -> Unit
                readyToInstall -> TextButton(
                    onClick = { requestInstallPermissionThen(PendingUpdateAction.INSTALL) },
                ) {
                    Text(str(R.string.update_install), color = WaveColors.Accent, fontWeight = FontWeight.SemiBold)
                }
                else -> TextButton(
                    onClick = { requestInstallPermissionThen(PendingUpdateAction.DOWNLOAD) },
                ) {
                    Text(
                        if (permissionHint) str(R.string.update_allow_and_download) else str(R.string.update_download),
                        color = WaveColors.Accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        dismissButton = {
            if (update.downloading) {
                TextButton(onClick = onCancelDownload) {
                    Text(str(R.string.cancel), color = WaveColors.TextSecondary)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(str(R.string.update_later), color = WaveColors.TextSecondary)
                }
            }
        },
    )
}

private fun canInstallPackages(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

private fun launchApkInstaller(context: Context, apkPath: String): Boolean {
    val file = File(apkPath)
    if (!file.isFile) return false
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
