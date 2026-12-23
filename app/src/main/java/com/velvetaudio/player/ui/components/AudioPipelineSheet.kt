package com.velvetaudio.player.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.velvetaudio.player.domain.model.AudioDeviceProfile
import com.velvetaudio.player.player.AudioPipelineSnapshot
import com.velvetaudio.player.player.AudioRouteCategory
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPipelineSheet(
    snapshot: AudioPipelineSnapshot,
    directSourceEnabled: Boolean,
    spatialEnabled: Boolean,
    autoDeviceProfilesEnabled: Boolean = true,
    savedDeviceProfiles: List<AudioDeviceProfile> = emptyList(),
    onToggleAutoDeviceProfiles: (Boolean) -> Unit = {},
    onSaveCurrentDeviceProfile: () -> Unit = {},
    onDeleteDeviceProfile: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onOpenEqualizer: () -> Unit
) {
    val palette = LocalArtworkPalette.current
    val routeIcon = when (snapshot.routeCategory) {
        AudioRouteCategory.USB_DAC -> Icons.Rounded.Usb
        AudioRouteCategory.BLUETOOTH -> Icons.Rounded.BluetoothAudio
        AudioRouteCategory.WIRED -> Icons.Rounded.Headphones
        AudioRouteCategory.HDMI -> Icons.Rounded.Speaker
        AudioRouteCategory.SPEAKER -> Icons.Rounded.Speaker
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("DAC & Signal Path", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = snapshot.transportMode,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.primaryAccent
                    )
                }
                Icon(
                    imageVector = routeIcon,
                    contentDescription = snapshot.deviceName,
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(30.dp)
                )
            }

            PipelineStageCard(
                icon = Icons.Rounded.GraphicEq,
                stageTitle = "1. Source Stream",
                primaryValue = "${snapshot.sourceFormatLabel} (${snapshot.sourceBitrateLabel})",
                detail = if (directSourceEnabled) "Direct Source Stream active · Max fidelity" else "Adaptive bandwidth tier",
                accent = palette.primaryAccent
            )

            val gainStr = snapshot.loudnessGainDb?.let {
                String.format(Locale.US, " · ReplayGain %.1f dB normalized", (-14.0 - it).coerceIn(-8.0, 0.0))
            }.orEmpty()
            PipelineStageCard(
                icon = Icons.Rounded.Memory,
                stageTitle = "2. VelvetAudio Float32 DSP Engine",
                primaryValue = "${snapshot.bitDepthLabel}$gainStr",
                detail = buildString {
                    append("32-bit IEEE Float internal pipeline")
                    if (spatialEnabled) append(" · Spatial Stage ON")
                },
                accent = palette.primaryAccent
            )

            PipelineStageCard(
                icon = routeIcon,
                stageTitle = "3. Hardware Output & DAC Route",
                primaryValue = snapshot.deviceName,
                detail = buildString {
                    append("Rates: ${snapshot.sampleRatesKhz.joinToString(", ")}")
                    if (snapshot.directPlaybackSupported) append(" · Direct HAL Ready")
                    if (snapshot.supportsPcm24) append(" · 24-bit PCM")
                },
                accent = palette.primaryAccent
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            // Per-Headphone / USB DAC Auto-Profile section
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White.copy(alpha = 0.06f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Per-Device Audio Profiles", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Auto-load saved EQ, Bass, Balance & Bit-Perfect mode per headset/DAC",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                        Switch(
                            checked = autoDeviceProfilesEnabled,
                            onCheckedChange = onToggleAutoDeviceProfiles,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = palette.primaryAccent
                            )
                        )
                    }

                    val activeSaved = savedDeviceProfiles.firstOrNull { it.deviceKey == snapshot.deviceKey }
                    OutlinedButton(
                        onClick = onSaveCurrentDeviceProfile,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (activeSaved != null) "Update Profile for ${snapshot.deviceName}" else "Save Profile for ${snapshot.deviceName}",
                            color = Color.White
                        )
                    }

                    if (savedDeviceProfiles.isNotEmpty()) {
                        savedDeviceProfiles.forEach { profile ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.deviceLabel + if (profile.deviceKey == snapshot.deviceKey) " (Active)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (profile.deviceKey == snapshot.deviceKey) palette.primaryAccent else Color.White
                                    )
                                    Text(
                                        text = "${profile.presetName} · Bass ${profile.bassBoostStrength / 10}% · ${profile.bitPerfectModeName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.56f)
                                    )
                                }
                                IconButton(onClick = { onDeleteDeviceProfile(profile.deviceKey) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete profile", tint = Color.White.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    onOpenEqualizer()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tune 10-Band EQ, Preamp & Spatial", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PipelineStageCard(
    icon: ImageVector,
    stageTitle: String,
    primaryValue: String,
    detail: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.06f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stageTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.62f)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = primaryValue,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )
            }
        }
    }
}
