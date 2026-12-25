package com.velvetaudio.player.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velvetaudio.player.BuildConfig
import com.velvetaudio.player.data.remote.update.GitHubReleaseInfo
import com.velvetaudio.player.data.remote.update.UpdateDownloadState
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import java.util.Locale

@Composable
fun AppUpdateDialog(
    release: GitHubReleaseInfo,
    downloadState: UpdateDownloadState,
    onDownloadAndInstall: () -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalArtworkPalette.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 460.dp)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF10121A).copy(alpha = 0.96f)
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.primaryAccent.copy(alpha = 0.16f),
                                Color(0xFF0E1018)
                            )
                        )
                    )
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = palette.primaryAccent.copy(alpha = 0.22f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = palette.primaryAccent,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Update Available",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "GitHub Release · ${release.tagName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.primaryAccent
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}  ->  ${release.tagName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    release.apkSizeBytes?.takeIf { it > 0L }?.let { bytes ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = formatSizeMb(bytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.80f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = release.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                release.publishedAt?.take(10)?.let { date ->
                    Text(
                        text = "Published $date",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.54f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 190.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = release.changelog.ifBlank {
                            "A newer VelvetAudio release is ready on GitHub with fixes and improvements."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }

                when (downloadState) {
                    is UpdateDownloadState.Downloading -> {
                        Spacer(modifier = Modifier.height(14.dp))
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = palette.primaryAccent,
                            trackColor = Color.White.copy(alpha = 0.14f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val totalText = if (downloadState.totalBytes > 0L) {
                            " / ${formatSizeMb(downloadState.totalBytes)}"
                        } else {
                            ""
                        }
                        Text(
                            text = "Downloading ${release.apkName ?: "APK"} (${(downloadState.progress * 100).toInt()}% · ${formatSizeMb(downloadState.downloadedBytes)}$totalText)",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primaryAccent
                        )
                    }
                    is UpdateDownloadState.ReadyToInstall -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "APK downloaded. Tap Install APK if the system installer didn't open.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF4ADE80)
                        )
                    }
                    is UpdateDownloadState.NeedsInstallPermission -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Enable 'Install unknown apps' for VelvetAudio in Android Settings, then tap Install APK.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFACC15)
                        )
                    }
                    is UpdateDownloadState.Error -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF87171)
                        )
                    }
                    UpdateDownloadState.Idle -> Unit
                }

                Spacer(modifier = Modifier.height(18.dp))

                val hasApk = !release.apkDownloadUrl.isNullOrBlank()
                val isDownloading = downloadState is UpdateDownloadState.Downloading
                val primaryLabel = when {
                    !hasApk -> "View on GitHub"
                    isDownloading -> "Downloading..."
                    downloadState is UpdateDownloadState.ReadyToInstall ||
                        downloadState is UpdateDownloadState.NeedsInstallPermission -> "Install APK"
                    downloadState is UpdateDownloadState.Error -> "Retry Download"
                    else -> "Download & Install"
                }

                Button(
                    onClick = {
                        if (hasApk) {
                            onDownloadAndInstall()
                        } else {
                            openExternalUrl(context, release.htmlUrl)
                        }
                    },
                    enabled = !isDownloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAccent,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (hasApk) Icons.Rounded.Download else Icons.Rounded.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(primaryLabel, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openExternalUrl(context, release.htmlUrl) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("GitHub", color = Color.White)
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Later", color = Color.White)
                    }
                }

                TextButton(
                    onClick = onSkipVersion,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "Skip ${release.tagName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.56f)
                    )
                }
            }
        }
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

private fun formatSizeMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
