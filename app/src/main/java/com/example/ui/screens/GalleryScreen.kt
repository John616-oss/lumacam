package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RawOn
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.CapturedMediaEntity
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonRec
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SapphireAi
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.LumaCamViewModel

private enum class GalleryFilter(val label: String) {
    ALL("All"),
    NIGHT("Night Sight"),
    RAW("RAW DNG"),
    AI("AI Enhanced"),
    VIDEO("Videos")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    viewModel: LumaCamViewModel,
    onOpenInStudio: () -> Unit
) {
    val context = LocalContext.current
    val allMedia by viewModel.localMedia.collectAsStateWithLifecycle()

    var selectedFilter by remember { mutableStateOf(GalleryFilter.ALL) }
    var inspectingItem by remember { mutableStateOf<CapturedMediaEntity?>(null) }

    // Zero-permission Android Photo Picker per Google Play policy
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.openPickedUriInStudio(uri)
            onOpenInStudio()
        }
    }

    val filtered = remember(allMedia, selectedFilter) {
        when (selectedFilter) {
            GalleryFilter.ALL -> allMedia
            GalleryFilter.NIGHT -> allMedia.filter { it.captureMode == "NIGHT_SIGHT" }
            GalleryFilter.RAW -> allMedia.filter { !it.dngUri.isNullOrBlank() || it.captureMode == "RAW_PRO" }
            GalleryFilter.AI -> allMedia.filter { it.aiEnhanced }
            GalleryFilter.VIDEO -> allMedia.filter { it.mediaType == "VIDEO" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Local Darkroom",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${allMedia.size} captures saved in DCIM/LumaCam",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Surface(
                color = SapphireAi.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .border(1.dp, SapphireAi.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    .testTag("pick_photo_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Import photo",
                        tint = SapphireAi,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Import",
                        style = MaterialTheme.typography.labelLarge,
                        color = SapphireAi
                    )
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            items(GalleryFilter.entries) { filter ->
                val selected = selectedFilter == filter
                Surface(
                    color = if (selected) AmberGold else GunmetalSurface,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .border(1.dp, if (selected) AmberGold else SlateBorder, RoundedCornerShape(999.dp))
                        .clickable { selectedFilter = filter }
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) ObsidianBg else TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "No captures in this view yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Snap a photo, shoot Night Sight, record 4K video, or import an image from your device to enhance with Gemini AI.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { item ->
                    GalleryGridTile(
                        item = item,
                        onClick = { inspectingItem = item }
                    )
                }
            }
        }
    }

    inspectingItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { inspectingItem = null },
            containerColor = GunmetalSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.resolutionLabel} • ${item.filterName} • ${formatSize(item.fileSizeBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = if (item.mediaType == "VIDEO") "video/mp4" else "image/*"
                                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.enhancedUri ?: item.localUri))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Capture"))
                        }
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share media", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            viewModel.deleteLocalMedia(item)
                            inspectingItem = null
                        }
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from index", tint = CrimsonRec)
                    }
                }

                AsyncImage(
                    model = item.enhancedUri ?: item.localUri,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SlateSurfaceVariant)
                )

                Text(
                    text = item.cameraTelemetry,
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberGold
                )

                if (!item.dngUri.isNullOrBlank()) {
                    Surface(
                        color = AmberGold.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "RAW DNG Companion Saved: ${item.dngUri}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!item.aiSummary.isNullOrBlank()) {
                    Surface(
                        color = SapphireAi.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "AI Studio: ${item.aiSummary}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SapphireAi,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (item.mediaType != "VIDEO") {
                        Button(
                            onClick = {
                                viewModel.openMediaInStudio(item)
                                inspectingItem = null
                                onOpenInStudio()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SapphireAi,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("AI Enhance")
                        }
                    }

                    if (viewModel.isSignedIn) {
                        OutlinedButton(
                            onClick = {
                                viewModel.syncMediaToCloud(item)
                                inspectingItem = null
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(
                                imageVector = if (item.cloudSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                tint = if (item.cloudSynced) EmeraldSync else AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (item.cloudSynced) "Synced" else "Backup Now",
                                color = if (item.cloudSynced) EmeraldSync else AmberGold
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = if (item.mediaType == "VIDEO") "video/mp4" else "image/*"
                                    putExtra(Intent.EXTRA_STREAM, Uri.parse(item.enhancedUri ?: item.localUri))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Capture"))
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = "Share File", color = AmberGold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryGridTile(
    item: CapturedMediaEntity,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(SlateSurfaceVariant)
            .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = item.enhancedUri ?: item.localUri,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Top badges (RAW / Night / Video / AI)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (item.mediaType == "VIDEO") {
                BadgeDot(icon = Icons.Rounded.Videocam, tint = CrimsonRec)
            }
            if (item.captureMode == "NIGHT_SIGHT") {
                BadgeDot(icon = Icons.Rounded.NightsStay, tint = AmberGold)
            }
            if (!item.dngUri.isNullOrBlank()) {
                BadgeDot(icon = Icons.Rounded.RawOn, tint = AmberGold)
            }
            if (item.aiEnhanced) {
                BadgeDot(icon = Icons.Rounded.AutoAwesome, tint = SapphireAi)
            }
        }

        // Cloud Sync Indicator
        if (item.cloudSynced) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(ObsidianBg.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = "Cloud synced",
                    tint = EmeraldSync,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun BadgeDot(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(ObsidianBg.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.1f MB".format(mb) else "${bytes / 1024L} KB"
}
