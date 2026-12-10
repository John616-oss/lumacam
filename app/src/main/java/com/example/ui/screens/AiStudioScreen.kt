package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ExportFormat
import com.example.model.ExportResolution
import com.example.model.LmcFilter
import com.example.model.ToneAdjustments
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
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiStudioScreen(
    viewModel: LumaCamViewModel
) {
    val context = LocalContext.current
    val studio by viewModel.studioState.collectAsStateWithLifecycle()

    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var showSplitCompare by remember { mutableStateOf(true) }
    var showManualSliders by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var remasterPrompt by remember {
        mutableStateOf("Enhance dynamic range, natural golden-hour clarity, crisp micro-contrast, and clean shadow detail")
    }

    var exportFormat by remember { mutableStateOf(ExportFormat.JPEG) }
    var exportResolution by remember { mutableStateOf(ExportResolution.ORIGINAL) }
    var addWatermark by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.openPickedUriInStudio(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "AI Photo Studio",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Gemini Vision + Nano Banana Remaster + High-Res Export",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(GunmetalSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("studio_pick_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Choose photo",
                        tint = SapphireAi
                    )
                }
                if (studio.previewBitmap != null) {
                    IconButton(
                        onClick = { showSplitCompare = !showSplitCompare },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (showSplitCompare) AmberGold else GunmetalSurface)
                            .border(1.dp, SlateBorder, CircleShape)
                            .testTag("toggle_compare_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Compare,
                            contentDescription = "Toggle before after compare",
                            tint = if (showSplitCompare) ObsidianBg else Color.White
                        )
                    }
                }
            }
        }

        if (studio.sourceBitmap == null || studio.previewBitmap == null) {
            Surface(
                color = GunmetalSurface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(SapphireAi.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SapphireAi,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = "Load a Capture or Pick a Photo",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Capture any photo in the viewfinder or pick an image from your device to run Gemini AI Enhancement, LMC color grading, and full-resolution PNG/JPEG export.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SapphireAi,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("studio_empty_pick_button")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Photo to Enhance", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            return@Column
        }

        val originalBmp = studio.sourceBitmap!!
        val enhancedBmp = studio.previewBitmap!!

        // Before / After Interactive Split Canvas
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(GunmetalSurface)
                .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                .pointerInput(showSplitCompare) {
                    if (showSplitCompare) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            splitRatio = (change.position.x / size.width.toFloat()).coerceIn(0.08f, 0.92f)
                        }
                    }
                }
        ) {
            val totalWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
            Image(
                bitmap = enhancedBmp.asImageBitmap(),
                contentDescription = "Enhanced preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            if (showSplitCompare) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(maxWidth * splitRatio)
                        .clipToBounds()
                ) {
                    Image(
                        bitmap = originalBmp.asImageBitmap(),
                        contentDescription = "Original before",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(this@BoxWithConstraints.maxWidth)
                    )
                }

                // Divider line + handle
                val dividerX = (totalWidthPx * splitRatio).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(dividerX - 1, 0) }
                        .fillMaxHeight()
                        .width(2.dp)
                        .background(AmberGold)
                )
                Box(
                    modifier = Modifier
                        .offset { IntOffset(dividerX - 28, 130) }
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(AmberGold),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compare,
                        contentDescription = null,
                        tint = ObsidianBg,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Surface(
                    color = ObsidianBg.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "BEFORE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                color = ObsidianBg.copy(alpha = 0.72f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Text(
                    text = "AFTER • ${studio.activeFilter.shortTag}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberGold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Status or Error Banners
        studio.statusMessage?.let { msg ->
            Surface(
                color = EmeraldSync.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, EmeraldSync.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = EmeraldSync,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        studio.aiErrorMessage?.let { err ->
            Surface(
                color = CrimsonRec.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CrimsonRec.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CrimsonRec,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Primary AI Actions Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { viewModel.runAiVisionEnhance() },
                enabled = !studio.isAnalyzingAi && !studio.isRemasteringAi,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SapphireAi,
                    contentColor = ObsidianBg
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("ai_vision_enhance_button")
            ) {
                if (studio.isAnalyzingAi) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = ObsidianBg,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Analyzing...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AI Auto-Enhance")
                }
            }

            Button(
                onClick = { showExportSheet = true },
                enabled = !studio.isExporting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberGold,
                    contentColor = ObsidianBg
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("open_export_sheet_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("High-Res Export")
            }
        }

        // AI Critique Card
        studio.aiPlan?.let { plan ->
            Surface(
                color = GunmetalSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SapphireAi.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Gemini Optical Critique • ${plan.sceneType}",
                        style = MaterialTheme.typography.titleMedium,
                        color = SapphireAi
                    )
                    Text(
                        text = plan.lightingCritique,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = plan.enhancementSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberGold
                    )
                }
            }
        }

        // Real-Time LMC Color Profiles Strip
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LMC Optical Filters",
                    style = MaterialTheme.typography.titleMedium
                )
                Row {
                    IconButton(
                        onClick = {
                            viewModel.updateStudioFilterAndTone(LmcFilter.NATURAL, ToneAdjustments())
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset adjustments", tint = TextSecondary)
                    }
                    Surface(
                        color = SlateSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { showManualSliders = !showManualSliders }
                    ) {
                        Text(
                            text = if (showManualSliders) "Hide Sliders" else "Fine Tune",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(LmcFilter.entries) { filter ->
                    val selected = studio.activeFilter == filter
                    Surface(
                        color = if (selected) AmberGold else GunmetalSurface,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .border(1.dp, if (selected) AmberGold else SlateBorder, RoundedCornerShape(999.dp))
                            .clickable {
                                viewModel.updateStudioFilterAndTone(filter, studio.adjustments)
                            }
                    ) {
                        Text(
                            text = filter.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ObsidianBg else Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Expandable Manual Tone Sliders
        AnimatedVisibility(visible = showManualSliders) {
            Surface(
                color = GunmetalSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SlateBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToneSliderRow("Exposure", studio.adjustments.exposure, -0.8f..0.8f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(exposure = it))
                    }
                    ToneSliderRow("Contrast", studio.adjustments.contrast, -0.6f..0.8f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(contrast = it))
                    }
                    ToneSliderRow("Saturation", studio.adjustments.saturation, -0.8f..0.8f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(saturation = it))
                    }
                    ToneSliderRow("Warmth", studio.adjustments.warmth, -0.7f..0.7f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(warmth = it))
                    }
                    ToneSliderRow("Shadows", studio.adjustments.shadows, -0.5f..0.8f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(shadows = it))
                    }
                    ToneSliderRow("Sharpness", studio.adjustments.sharpness, 0f..0.9f) {
                        viewModel.updateStudioFilterAndTone(studio.activeFilter, studio.adjustments.copy(sharpness = it))
                    }
                }
            }
        }

        // Generative Gemini Nano Banana Remaster Card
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = AmberGold)
                    Text(
                        text = "Generative AI Remaster (Nano Banana 2.1)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(
                        "Night Noise Removal & Crisp Neon" to "Remove low-light sensor noise, keep night atmosphere crisp and natural",
                        "Golden Hour Clarity" to "Relight with subtle warm golden-hour clarity and natural skin tones",
                        "DSLR Bokeh & Studio Polish" to "Enhance optical depth, sharp subject focus, and rich Leica contrast"
                    )
                    items(presets) { (label, promptText) ->
                        Surface(
                            color = SlateSurfaceVariant,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable { remasterPrompt = promptText }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = remasterPrompt,
                    onValueChange = { remasterPrompt = it },
                    label = { Text("Enhancement Instruction") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { viewModel.runNanoBananaRemaster(remasterPrompt) },
                    enabled = !studio.isRemasteringAi && remasterPrompt.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SlateSurfaceVariant,
                        contentColor = AmberGold
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("nano_banana_remaster_button")
                ) {
                    if (studio.isRemasteringAi) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = AmberGold,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Remastering with Gemini (may take 30-60s)...")
                    } else {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run Generative AI Remaster")
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showExportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            containerColor = GunmetalSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "High-Resolution Export",
                    style = MaterialTheme.typography.titleLarge
                )

                Text("Format", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ExportFormat.JPEG, ExportFormat.PNG).forEach { fmt ->
                        val selected = exportFormat == fmt
                        Surface(
                            color = if (selected) AmberGold else SlateSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { exportFormat = fmt }
                        ) {
                            Text(
                                text = fmt.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBg else Color.White,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                Text("Resolution", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportResolution.entries.forEach { res ->
                        val selected = exportResolution == res
                        Surface(
                            color = if (selected) SapphireAi else SlateSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { exportResolution = res }
                        ) {
                            Text(
                                text = res.label.substringBefore(" ("),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBg else Color.White,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("LMC Optical EXIF Frame", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Adds Leica-inspired telemetry footer bar",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(checked = addWatermark, onCheckedChange = { addWatermark = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.exportStudioHighRes(exportFormat, exportResolution, addWatermark)
                            showExportSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberGold,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("confirm_high_res_export_button")
                    ) {
                        Text("Save High-Res")
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.exportStudioHighRes(exportFormat, exportResolution, addWatermark) { uri ->
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = exportFormat.mimeType
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Share High-Res Export"))
                            }
                            showExportSheet = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) {
                        Text("Save & Share", color = AmberGold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToneSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            modifier = Modifier.width(82.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AmberGold,
                activeTrackColor = AmberGold
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "%.2f".format(value),
            style = MaterialTheme.typography.labelSmall,
            color = AmberGold,
            modifier = Modifier.width(42.dp)
        )
    }
}
