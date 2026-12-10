package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RawOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.firebase.onGoogleSignInClicked
import com.example.firebase.signOutFromLumaCam
import com.example.model.CloudBackupItem
import com.example.model.ExportFormat
import com.example.model.HardwareCapabilitiesInfo
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonRec
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SapphireAi
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.CloudUiState
import com.example.viewmodel.LumaCamViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlin.math.roundToInt

@Composable
fun CloudVaultScreen(
    viewModel: LumaCamViewModel,
    hardwareInfo: HardwareCapabilitiesInfo,
    onAuthStateChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val backupsState by viewModel.cloudBackups.collectAsStateWithLifecycle()
    val localMedia by viewModel.localMedia.collectAsStateWithLifecycle()
    val firebaseAvailable = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    val user = if (firebaseAvailable) Firebase.auth.currentUser else null

    var isConnectingGoogle by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Settings & Cloud Vault",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = user?.email ?: "Local Device Mode • ${localMedia.size} captures saved",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (user != null) {
                TextButton(
                    onClick = {
                        signOutFromLumaCam(credentialManager, scope, onAuthStateChanged)
                    },
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = "Disconnect account",
                        tint = CrimsonRec,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Disconnect", color = CrimsonRec)
                }
            }
        }

        // LMC Pro & Camera Settings Card (Immediate access without sign-in)
        Surface(
            color = GunmetalSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "LMC Optics & Camera Settings",
                    style = MaterialTheme.typography.titleMedium
                )

                SettingToggleRow(
                    title = "Rule-of-Thirds Grid",
                    subtitle = "Composition guide lines in viewfinder",
                    checked = settings.gridLinesEnabled,
                    onCheckedChange = viewModel::setGridEnabled
                )
                SettingToggleRow(
                    title = "Horizon Spirit Leveler",
                    subtitle = "Live accelerometer horizon balance bar",
                    checked = settings.levelerEnabled,
                    onCheckedChange = viewModel::setLevelerEnabled
                )
                SettingToggleRow(
                    title = "Live Luminance Histogram",
                    subtitle = "Real-time highlight clipping & low-light meter",
                    checked = settings.histogramEnabled,
                    onCheckedChange = viewModel::setHistogramEnabled
                )
                SettingToggleRow(
                    title = "LMC Optical EXIF Frame",
                    subtitle = "Embed camera & filter footer on capture",
                    checked = settings.watermarkEnabled,
                    onCheckedChange = viewModel::setWatermarkEnabled
                )
                SettingToggleRow(
                    title = "Video Stabilization (EIS / OIS)",
                    subtitle = "Stabilize live preview and MP4 video recording by default",
                    checked = settings.videoStabilizationEnabled,
                    onCheckedChange = viewModel::setVideoStabilizationEnabled
                )
                SettingToggleRow(
                    title = "True HDR+ Multi-Frame",
                    subtitle = "3-frame exposure fusion for natural highlights and shadows",
                    checked = settings.hdrPlusEnabled,
                    onCheckedChange = viewModel::setHdrPlusEnabled
                )
                SettingToggleRow(
                    title = "Balanced Clarity & Denoise",
                    subtitle = "Edge-preserving noise reduction and crisp detail engine",
                    checked = settings.clarityEnhanceEnabled,
                    onCheckedChange = viewModel::setClarityEnhanceEnabled
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Night Sight Burst Frames", style = MaterialTheme.typography.titleMedium)
                        Text("${settings.nightBurstFrames} frames", style = MaterialTheme.typography.labelMedium, color = AmberGold)
                    }
                    Slider(
                        value = settings.nightBurstFrames.toFloat(),
                        onValueChange = { viewModel.setNightBurstFrames(it.roundToInt()) },
                        valueRange = 3f..8f,
                        steps = 4,
                        colors = SliderDefaults.colors(thumbColor = AmberGold, activeTrackColor = AmberGold)
                    )
                }

                Text("Default Photo Export Format", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ExportFormat.JPEG, ExportFormat.PNG).forEach { fmt ->
                        val selected = settings.defaultExportFormat == fmt
                        Surface(
                            color = if (selected) AmberGold else SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { viewModel.setDefaultExportFormat(fmt) }
                        ) {
                            Text(
                                text = fmt.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBg else Color.White,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Optional Cloud Backup Vault Card
        Surface(
            color = GunmetalSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (user != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                        contentDescription = null,
                        tint = if (user != null) EmeraldSync else SapphireAi
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                when (val state = backupsState) {
                    is CloudUiState.SignedOut -> {
                        Text(
                            text = if (firebaseAvailable) {
                                "All photos, RAW DNGs, and videos are saved locally on your phone (DCIM/LumaCam & Movies/LumaCam). Connect Google only if you want optional online backup sync."
                            } else {
                                "All photos, RAW DNGs, and videos are saved locally on your phone (DCIM/LumaCam & Movies/LumaCam). Firebase google-services.json was not bundled in this GitHub build, so optional Cloud Sync is disabled."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        authError?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonRec
                            )
                        }
                        if (firebaseAvailable) {
                            Button(
                                onClick = {
                                    isConnectingGoogle = true
                                    authError = null
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isConnectingGoogle = false
                                            onAuthStateChanged()
                                        },
                                        onAuthError = { msg ->
                                            isConnectingGoogle = false
                                            authError = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = {
                                            isConnectingGoogle = false
                                        }
                                    )
                                },
                                enabled = !isConnectingGoogle,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SlateSurfaceVariant,
                                    contentColor = SapphireAi
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("optional_google_connect_button")
                            ) {
                                if (isConnectingGoogle) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = SapphireAi,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Connecting...")
                                } else {
                                    Text("Connect Google for Cloud Sync (Optional)")
                                }
                            }
                        }
                    }
                    is CloudUiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AmberGold, strokeWidth = 2.dp)
                            Text("Syncing Cloud Vault...", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    is CloudUiState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonRec
                        )
                    }
                    is CloudUiState.Success -> {
                        SettingToggleRow(
                            title = "Auto Cloud Backup",
                            subtitle = "Automatically sync new captures to Firestore Vault",
                            checked = settings.autoCloudBackup,
                            onCheckedChange = viewModel::setAutoCloudBackup
                        )
                        if (state.data.isEmpty()) {
                            Text(
                                text = "Connected! New captures will sync automatically or you can tap 'Backup Now' in the Gallery.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                state.data.forEach { backup ->
                                    CloudBackupRow(
                                        backup = backup,
                                        onRestore = { viewModel.restoreBackupToPhone(backup) },
                                        onDelete = { viewModel.deleteCloudBackup(backup.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hardware Optics & APK Testing Info Card
        Surface(
            color = GunmetalSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = AmberGold)
                    Text("Camera Hardware & APK Testing", style = MaterialTheme.typography.titleMedium)
                }
                DiagnosticRow("Optics", hardwareInfo.sensorSummary)
                DiagnosticRow("RAW_SENSOR (DNG)", if (hardwareInfo.hasRawSensor) "Supported (16-bit DNG)" else "Software Lossless PNG Fallback")
                DiagnosticRow("Night Extension", if (hardwareInfo.hasHardwareNightExtension) "Hardware + LMC Multi-Frame" else "LMC Multi-Frame Computational")
                DiagnosticRow(
                    label = "Video Recording",
                    value = when {
                        !hardwareInfo.supportsVideoRecording -> "No EncoderProfiles (Phone required)"
                        hardwareInfo.supports4kVideo -> "4K UHD / 1080p FHD"
                        else -> "1080p FHD / 720p HD"
                    }
                )
                DiagnosticRow(
                    label = "Video Stabilization",
                    value = if (hardwareInfo.supportsVideoStabilization) "Supported (EIS / OIS)" else "Unavailable on Sensor"
                )
                DiagnosticRow(
                    label = "Zoom Optics",
                    value = "${if (hardwareInfo.hasUltraWideLens) "0.5x Ultra-Wide + " else ""}${"%.1f".format(hardwareInfo.hardwareMinZoom)}x–${"%.1f".format(hardwareInfo.hardwareMaxZoom)}x HW • 20x Hybrid"
                )
                DiagnosticRow(
                    label = "Pro Manual Sensor",
                    value = if (hardwareInfo.supportsManualSensor) "${hardwareInfo.isoRangeLabel} + Shutter" else "Auto Exposure Only"
                )
                DiagnosticRow(
                    label = "Manual Focus",
                    value = if (hardwareInfo.supportsManualFocus && hardwareInfo.minFocusDistance > 0.05f) {
                        "Supported (Macro ${"%.1f".format(1f / hardwareInfo.minFocusDistance)}m–∞)"
                    } else {
                        "Fixed Focus"
                    }
                )
                DiagnosticRow("App ID (APK)", BuildConfig.APPLICATION_ID)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = SapphireAi, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Use AI Studio's menu (Generate APK / Export) to download and install this APK on your phone for real sensor testing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SapphireAi
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun CloudBackupRow(
    backup: CloudBackupItem,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbBitmap = remember(backup.previewBase64) {
        val b64 = backup.previewBase64 ?: return@remember null
        try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    Surface(
        color = SlateSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(GunmetalSurface),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap.asImageBitmap(),
                        contentDescription = backup.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = EmeraldSync)
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = backup.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${backup.captureMode} • ${backup.filterName} • ${backup.resolutionLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (backup.hasRawDng) {
                        Icon(Icons.Rounded.RawOn, contentDescription = "RAW DNG", tint = AmberGold, modifier = Modifier.size(16.dp))
                    }
                    if (backup.aiEnhanced) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Enhanced", tint = SapphireAi, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (thumbBitmap != null) {
                IconButton(onClick = onRestore) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = "Restore to phone gallery",
                        tint = EmeraldSync
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete cloud backup",
                    tint = CrimsonRec
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
