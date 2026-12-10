package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RawOn
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.CameraEngineController
import com.example.camera.RawDngCaptureManager
import com.example.model.CameraMode
import com.example.model.HardwareCapabilitiesInfo
import com.example.model.LmcFilter
import com.example.model.ProManualState
import com.example.model.VideoQualityOption
import com.example.ui.components.CompactZoomWheelDial
import com.example.ui.components.ProManualControlDrawer
import com.example.ui.components.TimerCountdownOverlay
import com.example.ui.components.ViewfinderQuickQualityBar
import com.example.ui.components.formatShutterSpeed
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
fun CameraViewfinderScreen(
    viewModel: LumaCamViewModel,
    onOpenGallery: () -> Unit,
    onOpenStudio: () -> Unit,
    onHardwareCapabilitiesUpdated: (HardwareCapabilitiesInfo) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val localMedia by viewModel.localMedia.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    if (!hasCameraPermission) {
        CameraPermissionPrompt(
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
        )
        return
    }

    var cameraMode by remember { mutableStateOf(CameraMode.PHOTO) }
    var activeFilter by remember(settings.defaultFilter) { mutableStateOf(settings.defaultFilter) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }

    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(5f) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var preferDedicatedUltraWide by remember { mutableStateOf(false) }

    var minEv by remember { mutableIntStateOf(-6) }
    var maxEv by remember { mutableIntStateOf(6) }
    var evIndex by remember { mutableIntStateOf(0) }
    var showEvPanel by remember { mutableStateOf(false) }

    var isCapturing by remember { mutableStateOf(false) }
    var nightProgressText by remember { mutableStateOf<String?>(null) }
    var isRecordingVideo by remember { mutableStateOf(false) }
    var isVideoPaused by remember { mutableStateOf(false) }
    var videoDurationNanos by remember { mutableLongStateOf(0L) }
    var audioAmplitude by remember { mutableFloatStateOf(0f) }

    var histogramBins by remember { mutableStateOf(FloatArray(24)) }
    var sceneLuma by remember { mutableFloatStateOf(0.5f) }
    var legacyFilteredBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var hasNightExtension by remember { mutableStateOf(false) }
    var hardwareInfo by remember { mutableStateOf(HardwareCapabilitiesInfo()) }
    var toastStatus by remember { mutableStateOf<String?>(null) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var isAeAfLocked by remember { mutableStateOf(false) }
    var proState by remember { mutableStateOf(ProManualState()) }
    var timerCountdownRemaining by remember { mutableIntStateOf(0) }
    var activeTimerJob by remember { mutableStateOf<Job?>(null) }
    var tiltDegrees by remember { mutableFloatStateOf(0f) }

    // Accelerometer spirit leveler
    DisposableEffect(settings.levelerEnabled) {
        if (!settings.levelerEnabled) {
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val deg = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                    tiltDegrees = tiltDegrees * 0.8f + deg * 0.2f
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            if (accel != null) {
                sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose {
                sensorManager.unregisterListener(listener)
            }
        }
    }

    val controller = remember { CameraEngineController(context) }
    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(controller) {
        controller.onZoomRangeKnown = { minZ, maxZ ->
            minZoom = minZ
            maxZoom = maxZ
            val floor = if (preferDedicatedUltraWide) 0.5f else minZ
            zoomRatio = zoomRatio.coerceIn(floor, 20.0f)
        }
        controller.onExposureRangeKnown = { minE, maxE, _ ->
            minEv = minE
            maxEv = maxE
            evIndex = evIndex.coerceIn(minE, maxE)
        }
        controller.onTelemetryFrame = { bins, luma, legacyFrame ->
            histogramBins = bins
            sceneLuma = luma
            if (legacyFrame != null) {
                legacyFilteredBitmap = legacyFrame
            }
        }
        onDispose {
            controller.release()
        }
    }

    fun applyZoom(targetZoom: Float, fromPreset: Boolean = false) {
        if (targetZoom < 0.78f) {
            if (minZoom <= 0.75f) {
                preferDedicatedUltraWide = false
                zoomRatio = targetZoom.coerceIn(minZoom, 20.0f)
                controller.setZoomRatio(zoomRatio)
            } else if (hardwareInfo.hasUltraWideLens) {
                preferDedicatedUltraWide = true
                zoomRatio = 0.5f
            } else {
                preferDedicatedUltraWide = false
                zoomRatio = minZoom
                controller.setZoomRatio(minZoom)
                if (fromPreset) {
                    toastStatus = "No ultra-wide lens on this camera — using widest ${"%.1f".format(minZoom)}x"
                }
            }
        } else {
            preferDedicatedUltraWide = false
            zoomRatio = targetZoom.coerceIn(minZoom, 20.0f)
            controller.setZoomRatio(zoomRatio)
        }
    }

    val digitalZoomFactor = if (preferDedicatedUltraWide && minZoom > 0.75f) {
        1.0f
    } else {
        (zoomRatio / maxZoom.coerceAtLeast(1f)).coerceIn(1.0f, 20.0f)
    }

    // Re-bind camera whenever mode, lens, video quality, stabilization, or ultra-wide lens changes
    LaunchedEffect(
        lensFacing,
        cameraMode,
        settings.videoQuality,
        settings.videoStabilizationEnabled,
        preferDedicatedUltraWide
    ) {
        try {
            if (cameraMode == CameraMode.VIDEO && !hasAudioPermission) {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            val bindResult = controller.bindCamera(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                lensFacing = lensFacing,
                mode = cameraMode,
                videoQuality = settings.videoQuality,
                videoStabilizationEnabled = settings.videoStabilizationEnabled,
                preferDedicatedUltraWide = preferDedicatedUltraWide,
                flashMode = flashMode,
                activeFilter = activeFilter,
                onError = { msg ->
                    if (!msg.contains("cancellation", ignoreCase = true) &&
                        !msg.contains("composition", ignoreCase = true) &&
                        !msg.contains("canceled", ignoreCase = true) &&
                        !msg.contains("cancelled", ignoreCase = true)
                    ) {
                        toastStatus = msg
                    }
                }
            )
            hasNightExtension = bindResult.hasNightExtension
            val info = RawDngCaptureManager.inspectHardwareCapabilities(
                context = context,
                lensFacing = lensFacing,
                hasNightExtension = bindResult.hasNightExtension,
                supportsVideoRecording = bindResult.supportsVideoRecording,
                supports4kVideo = bindResult.supports4kVideo,
                supportsVideoStabilization = bindResult.supportsVideoStabilization,
                hasUltraWideLens = bindResult.hasUltraWideLens,
                hardwareMinZoom = bindResult.hardwareMinZoom,
                hardwareMaxZoom = bindResult.hardwareMaxZoom
            )
            hardwareInfo = info
            onHardwareCapabilitiesUpdated(info)
            controller.setZoomRatio(zoomRatio)
            controller.applyProManualControls(proState)
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Clean coroutine cancellation when leaving composition or changing parameters
        }
    }

    LaunchedEffect(proState) {
        controller.applyProManualControls(proState)
    }

    LaunchedEffect(lensFacing) {
        isAeAfLocked = false
        proState = ProManualState()
    }

    LaunchedEffect(activeFilter) {
        controller.applyLiveFilterEffect(previewView, activeFilter)
    }

    LaunchedEffect(focusTapOffset, isAeAfLocked) {
        if (focusTapOffset != null && !isAeAfLocked) {
            delay(1400L)
            if (!isAeAfLocked) {
                focusTapOffset = null
            }
        }
    }

    LaunchedEffect(toastStatus) {
        if (toastStatus != null) {
            delay(3000L)
            toastStatus = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // 1. Live Hardware Viewfinder + Real-Time Filter + Digital Super-Zoom Viewport
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(previewView) {
                    detectTapGestures(
                        onTap = { offset ->
                            if (isAeAfLocked) {
                                isAeAfLocked = false
                            }
                            focusTapOffset = offset
                            controller.focusAtPoint(previewView, offset.x, offset.y)
                        },
                        onLongPress = { offset ->
                            isAeAfLocked = true
                            focusTapOffset = offset
                            controller.lockAeAfAtPoint(previewView, offset.x, offset.y)
                            toastStatus = "AE/AF Locked — tap viewfinder or AE/AF pill to unlock"
                        }
                    )
                }
                .pointerInput(previewView, minZoom, maxZoom, hardwareInfo.hasUltraWideLens) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                val zoomChange = event.calculateZoom()
                                if (zoomChange != 1f) {
                                    val minAllowed = if (hardwareInfo.hasUltraWideLens || minZoom < 0.75f) {
                                        minOf(0.5f, minZoom)
                                    } else {
                                        minZoom
                                    }
                                    applyZoom((zoomRatio * zoomChange).coerceIn(minAllowed, 20.0f))
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = digitalZoomFactor
                        scaleY = digitalZoomFactor
                    }
            )

            // Pre-API 31 fallback live color-filtered overlay when a non-Natural filter is active
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                activeFilter != LmcFilter.NATURAL &&
                legacyFilteredBitmap != null
            ) {
                Image(
                    bitmap = legacyFilteredBitmap!!.asImageBitmap(),
                    contentDescription = "Real-time filtered preview",
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(activeFilter.colorMatrix)),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = digitalZoomFactor
                            scaleY = digitalZoomFactor
                        }
                )
            }
        }

        // 2. Optical Rule-of-Thirds Grid & Spirit Leveler Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (settings.gridLinesEnabled) {
                val stroke = 1.dp.toPx()
                val lineColor = Color.White.copy(alpha = 0.22f)
                drawLine(lineColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), stroke)
                drawLine(lineColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), stroke)
                drawLine(lineColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), stroke)
                drawLine(lineColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), stroke)
            }

            if (settings.levelerEnabled) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val isLevel = kotlin.math.abs(tiltDegrees) < 1.6f
                val levelColor = if (isLevel) EmeraldSync else AmberGold.copy(alpha = 0.78f)
                val halfLen = 46.dp.toPx()
                val rad = Math.toRadians(tiltDegrees.toDouble())
                val dx = (kotlin.math.cos(rad) * halfLen).toFloat()
                val dy = (kotlin.math.sin(rad) * halfLen).toFloat()
                drawLine(
                    color = levelColor,
                    start = Offset(center.x - dx, center.y - dy),
                    end = Offset(center.x + dx, center.y + dy),
                    strokeWidth = if (isLevel) 2.5.dp.toPx() else 1.5.dp.toPx()
                )
                drawCircle(
                    color = levelColor.copy(alpha = 0.6f),
                    radius = 6.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        // Tap-to-focus / AE-AF Lock reticle
        focusTapOffset?.let { pos ->
            Box(
                modifier = Modifier
                    .offset { IntOffset((pos.x - 42).roundToInt(), (pos.y - 42).roundToInt()) }
                    .size(62.dp)
                    .border(
                        width = if (isAeAfLocked) 2.5.dp else 2.dp,
                        color = if (isAeAfLocked) EmeraldSync else AmberGold,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                if (isAeAfLocked) {
                    Surface(
                        color = EmeraldSync,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.offset(y = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "AE/AF Locked",
                            tint = ObsidianBg,
                            modifier = Modifier.padding(3.dp).size(11.dp)
                        )
                    }
                }
            }
        }

        // 3. Top Pro Telemetry HUD & Quick Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = ObsidianBg.copy(alpha = 0.68f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                            controller.setFlashMode(flashMode)
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("flash_toggle_button")
                    ) {
                        Icon(
                            imageVector = when (flashMode) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Rounded.FlashOn
                                ImageCapture.FLASH_MODE_AUTO -> Icons.Rounded.FlashAuto
                                else -> Icons.Rounded.FlashOff
                            },
                            contentDescription = "Flash mode",
                            tint = if (flashMode == ImageCapture.FLASH_MODE_OFF) Color.White else AmberGold
                        )
                    }

                    IconButton(
                        onClick = { viewModel.setGridEnabled(!settings.gridLinesEnabled) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("grid_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = "Toggle grid",
                            tint = if (settings.gridLinesEnabled) AmberGold else TextSecondary
                        )
                    }

                    // Active Optical Status Pill
                    Surface(
                        color = SlateSurfaceVariant.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = when (cameraMode) {
                                CameraMode.RAW_PRO -> if (hardwareInfo.hasRawSensor) "DNG 16-BIT" else "LOSSLESS PNG"
                                CameraMode.NIGHT_SIGHT -> if (hasNightExtension) "EXT NIGHT" else "LMC ${settings.nightBurstFrames}F"
                                CameraMode.VIDEO -> settings.videoQuality.label
                                CameraMode.PHOTO -> buildString {
                                    if (settings.hdrPlusEnabled) append("HDR+") else append(activeFilter.shortTag)
                                    if (settings.clarityEnhanceEnabled) append(" • CRISP")
                                    append(" • ${hardwareInfo.apertureLabel}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    IconButton(
                        onClick = { showEvPanel = !showEvPanel },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("ev_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Exposure,
                            contentDescription = "Exposure compensation",
                            tint = if (showEvPanel || evIndex != 0) AmberGold else Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("flip_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = "Switch camera",
                            tint = Color.White
                        )
                    }
                }
            }

            // Quick Top-Bar Image Clarity & Pro Controls
            if (!isRecordingVideo) {
                ViewfinderQuickQualityBar(
                    cameraMode = cameraMode,
                    hdrPlusEnabled = settings.hdrPlusEnabled,
                    clarityEnabled = settings.clarityEnhanceEnabled,
                    timerSeconds = settings.timerSeconds,
                    proState = proState,
                    isAeAfLocked = isAeAfLocked,
                    isBusy = isCapturing || timerCountdownRemaining > 0,
                    onToggleHdrPlus = { viewModel.setHdrPlusEnabled(!settings.hdrPlusEnabled) },
                    onToggleClarity = { viewModel.setClarityEnhanceEnabled(!settings.clarityEnhanceEnabled) },
                    onCycleTimer = {
                        val next = when (settings.timerSeconds) {
                            0 -> 3
                            3 -> 10
                            else -> 0
                        }
                        viewModel.setTimerSeconds(next)
                    },
                    onTogglePro = { proState = proState.copy(isEnabled = !proState.isEnabled) },
                    onUnlockAeAf = {
                        isAeAfLocked = false
                        focusTapOffset = null
                        controller.unlockAeAf()
                    }
                )
            }

            // Expandable Pro Manual Controls Drawer (ISO, Shutter Speed, Manual Focus)
            ProManualControlDrawer(
                visible = proState.isEnabled && cameraMode != CameraMode.VIDEO && !isRecordingVideo,
                proState = proState,
                hardwareInfo = hardwareInfo,
                onSelectParam = { param -> proState = proState.copy(activeParam = param) },
                onUpdateState = { updated -> proState = updated },
                onResetAuto = {
                    proState = ProManualState(isEnabled = true, activeParam = proState.activeParam)
                    controller.applyProManualControls(proState)
                }
            )

            // Live Luminance Histogram + Night Sight Smart Suggestion Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (settings.histogramEnabled) {
                    Surface(
                        color = ObsidianBg.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .width(116.dp)
                            .height(36.dp)
                            .border(1.dp, SlateBorder.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            val barW = size.width / histogramBins.size
                            histogramBins.forEachIndexed { idx, value ->
                                val barH = (value * size.height).coerceAtLeast(2f)
                                drawRect(
                                    color = if (idx > 20) AmberGold else Color.White.copy(alpha = 0.78f),
                                    topLeft = Offset(idx * barW, size.height - barH),
                                    size = androidx.compose.ui.geometry.Size(barW * 0.75f, barH)
                                )
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                // Suggest Night Sight automatically in low light
                if (sceneLuma < 0.24f && cameraMode == CameraMode.PHOTO) {
                    Surface(
                        color = AmberGold.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clickable { cameraMode = CameraMode.NIGHT_SIGHT }
                            .testTag("night_suggestion_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NightsStay,
                                contentDescription = null,
                                tint = ObsidianBg,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Low Light • Use Night Sight",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianBg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Video Resolution & Stabilization Controls when in Video Mode
                if (cameraMode == CameraMode.VIDEO && !isRecordingVideo) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val stabActive = settings.videoStabilizationEnabled && hardwareInfo.supportsVideoStabilization
                        Surface(
                            color = when {
                                !hardwareInfo.supportsVideoStabilization -> ObsidianBg.copy(alpha = 0.65f)
                                stabActive -> AmberGold
                                else -> ObsidianBg.copy(alpha = 0.72f)
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .border(
                                    width = 1.dp,
                                    color = if (stabActive) AmberGold else SlateBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    if (hardwareInfo.supportsVideoStabilization) {
                                        viewModel.setVideoStabilizationEnabled(!settings.videoStabilizationEnabled)
                                    } else {
                                        toastStatus = "Hardware EIS/OIS stabilization not reported on this virtual camera"
                                    }
                                }
                                .testTag("video_stabilization_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Vibration,
                                    contentDescription = "Toggle video stabilization",
                                    tint = if (stabActive) ObsidianBg else TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = when {
                                        !hardwareInfo.supportsVideoStabilization -> "STAB N/A"
                                        stabActive -> "STAB ON"
                                        else -> "STAB OFF"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (stabActive) ObsidianBg else Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (!hardwareInfo.supportsVideoRecording) {
                            Surface(
                                color = ObsidianBg.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.border(1.dp, AmberGold.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                            ) {
                                Text(
                                    text = "No EncoderProfiles",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberGold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            VideoQualityOption.entries.forEach { q ->
                                val selected = settings.videoQuality == q
                                Surface(
                                    color = if (selected) CrimsonRec else ObsidianBg.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.clickable { viewModel.setVideoQuality(q) }
                                ) {
                                    Text(
                                        text = q.label.substringBefore(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Expandable EV Slider
            AnimatedVisibility(visible = showEvPanel) {
                Surface(
                    color = ObsidianBg.copy(alpha = 0.76f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "EV ${if (evIndex >= 0) "+$evIndex" else "$evIndex"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberGold
                        )
                        Slider(
                            value = evIndex.toFloat(),
                            onValueChange = {
                                evIndex = it.roundToInt()
                                controller.setExposureIndex(evIndex)
                            },
                            valueRange = minEv.toFloat()..maxEv.toFloat().coerceAtLeast(minEv.toFloat() + 1f),
                            colors = SliderDefaults.colors(
                                thumbColor = AmberGold,
                                activeTrackColor = AmberGold
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Recording timer banner
            if (isRecordingVideo) {
                val secs = (videoDurationNanos / 1_000_000_000L).toInt()
                val mm = secs / 60
                val ss = secs % 60
                val stabActive = settings.videoStabilizationEnabled && hardwareInfo.supportsVideoStabilization
                Surface(
                    color = CrimsonRec.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Text(
                            text = "%02d:%02d %s%s".format(
                                mm,
                                ss,
                                if (isVideoPaused) "PAUSED" else "REC",
                                if (stabActive) " • STAB" else ""
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        if (hasAudioPermission) {
                            val ampBars = (audioAmplitude * 8).roundToInt().coerceIn(1, 5)
                            Text(
                                text = "|".repeat(ampBars),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        }

        // Centered Self-Timer Countdown Overlay
        TimerCountdownOverlay(
            secondsRemaining = timerCountdownRemaining,
            onCancel = {
                activeTimerJob?.cancel()
                activeTimerJob = null
                timerCountdownRemaining = 0
            },
            modifier = Modifier.align(Alignment.Center)
        )

        // Transient status / Night Sight / HDR+ progress pill
        AnimatedVisibility(
            visible = (nightProgressText != null || toastStatus != null) && timerCountdownRemaining == 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
        ) {
            Surface(
                color = ObsidianBg.copy(alpha = 0.88f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(1.dp, AmberGold.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (nightProgressText != null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = AmberGold,
                            strokeWidth = 2.dp
                        )
                    }
                    Text(
                        text = nightProgressText ?: toastStatus.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        // 4. Bottom Pro Control Deck (Zoom, Real-Time Filters, Modes, Shutter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.88f), ObsidianBg)
                    )
                )
                .padding(top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Zoom Wheel Dial with 0.5x–20x Presets
            CompactZoomWheelDial(
                currentZoom = zoomRatio,
                hardwareMinZoom = minZoom,
                hardwareMaxZoom = maxZoom,
                hasUltraWideLens = hardwareInfo.hasUltraWideLens,
                onSelectPreset = { stop -> applyZoom(stop, fromPreset = true) },
                onWheelZoomChanged = { nextZoom -> applyZoom(nextZoom, fromPreset = false) }
            )

            // Real-Time LMC Filters Strip (for Photo / Night / RAW modes)
            if (cameraMode != CameraMode.VIDEO) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("realtime_filter_strip")
                ) {
                    items(LmcFilter.entries) { filter ->
                        val selected = activeFilter == filter
                        Surface(
                            color = if (selected) AmberGold else GunmetalSurface.copy(alpha = 0.84f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .border(
                                    width = 1.dp,
                                    color = if (selected) AmberGold else SlateBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .clickable { activeFilter = filter }
                        ) {
                            Text(
                                text = filter.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianBg else Color.White,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            // Camera Mode Selector (Photo, Night Sight, RAW Pro, Video)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CameraMode.entries.forEach { mode ->
                    val selected = cameraMode == mode
                    Surface(
                        color = if (selected) SlateSurfaceVariant else Color.Transparent,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clickable(enabled = !isRecordingVideo && !isCapturing) {
                                cameraMode = mode
                            }
                            .testTag("mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) AmberGold else TextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Shutter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Last Capture Thumbnail -> Gallery
                val latest = localMedia.firstOrNull()
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(GunmetalSurface)
                        .border(1.5.dp, SlateBorder, CircleShape)
                        .clickable { onOpenGallery() }
                        .testTag("latest_capture_thumbnail"),
                    contentAlignment = Alignment.Center
                ) {
                    if (latest != null) {
                        AsyncImage(
                            model = latest.enhancedUri ?: latest.localUri,
                            contentDescription = "Open gallery",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Open gallery",
                            tint = TextSecondary
                        )
                    }
                }

                // Tactile Main Shutter / Record Button
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(
                            width = 3.dp,
                            color = if (cameraMode == CameraMode.VIDEO) CrimsonRec else AmberGold,
                            shape = CircleShape
                        )
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isRecordingVideo -> CrimsonRec
                                cameraMode == CameraMode.VIDEO -> CrimsonRec
                                cameraMode == CameraMode.NIGHT_SIGHT -> AmberGold
                                else -> Color.White
                            }
                        )
                        .clickable(enabled = !isCapturing) {
                            if (timerCountdownRemaining > 0) {
                                activeTimerJob?.cancel()
                                activeTimerJob = null
                                timerCountdownRemaining = 0
                                return@clickable
                            }

                            fun buildShotTelemetry(): String {
                                val parts = mutableListOf(hardwareInfo.apertureLabel, "${"%.1f".format(zoomRatio)}x")
                                proState.iso?.let { parts.add("ISO $it") }
                                proState.exposureTimeNs?.let { parts.add(formatShutterSpeed(it)) }
                                return parts.joinToString(" • ")
                            }

                            suspend fun executePhotoOrProCapture() {
                                val telemetry = buildShotTelemetry()
                                when (cameraMode) {
                                    CameraMode.NIGHT_SIGHT -> {
                                        isCapturing = true
                                        val res = controller.captureNightSightPhoto(
                                            filter = activeFilter,
                                            frameCount = settings.nightBurstFrames,
                                            hasHardwareNightExt = hasNightExtension,
                                            applyWatermark = settings.watermarkEnabled,
                                            digitalZoomFactor = digitalZoomFactor,
                                            telemetry = telemetry,
                                            onFrameProgress = { cur, tot ->
                                                nightProgressText = "Hold still • Night Sight $cur/$tot"
                                            }
                                        )
                                        nightProgressText = null
                                        isCapturing = false
                                        res.onSuccess { shot ->
                                            toastStatus = "Night Sight saved (${shot.width}x${shot.height})"
                                            viewModel.recordCapturedMedia(
                                                title = "NIGHT_${System.currentTimeMillis()}.jpg",
                                                uri = shot.uri,
                                                dngUri = null,
                                                mediaType = "PHOTO",
                                                captureMode = CameraMode.NIGHT_SIGHT,
                                                filter = activeFilter,
                                                resolutionLabel = "${shot.width}x${shot.height}",
                                                fileSizeBytes = shot.fileSizeBytes,
                                                telemetry = shot.telemetry
                                            )
                                        }.onFailure { err ->
                                            toastStatus = err.localizedMessage ?: "Night Sight capture failed"
                                        }
                                    }
                                    CameraMode.RAW_PRO -> {
                                        isCapturing = true
                                        nightProgressText = if (hardwareInfo.hasRawSensor) {
                                            "Capturing 16-bit RAW DNG + PNG..."
                                        } else {
                                            "Capturing Lossless High-Res..."
                                        }
                                        val res = controller.captureRawPlusJpeg(
                                            lifecycleOwner = lifecycleOwner,
                                            previewView = previewView,
                                            filter = activeFilter,
                                            applyWatermark = settings.watermarkEnabled,
                                            clarityEnabled = settings.clarityEnhanceEnabled,
                                            digitalZoomFactor = digitalZoomFactor,
                                            telemetry = telemetry,
                                            onRebindError = { toastStatus = it }
                                        )
                                        nightProgressText = null
                                        isCapturing = false
                                        res.onSuccess { shot ->
                                            toastStatus = if (shot.dngUri != null) {
                                                "RAW DNG + PNG saved to DCIM/LumaCam"
                                            } else {
                                                "Lossless PNG saved (${shot.width}x${shot.height})"
                                            }
                                            viewModel.recordCapturedMedia(
                                                title = "RAW_${System.currentTimeMillis()}.${if (shot.dngUri != null) "dng" else "png"}",
                                                uri = shot.uri,
                                                dngUri = shot.dngUri,
                                                mediaType = if (shot.dngUri != null) "RAW_DNG" else "PHOTO",
                                                captureMode = CameraMode.RAW_PRO,
                                                filter = activeFilter,
                                                resolutionLabel = "${shot.width}x${shot.height}",
                                                fileSizeBytes = shot.fileSizeBytes,
                                                telemetry = shot.telemetry
                                            )
                                        }.onFailure { err ->
                                            toastStatus = err.localizedMessage ?: "RAW capture failed"
                                        }
                                    }
                                    CameraMode.PHOTO -> {
                                        isCapturing = true
                                        val res = if (settings.hdrPlusEnabled) {
                                            controller.captureHdrPlusPhoto(
                                                filter = activeFilter,
                                                exportFormat = settings.defaultExportFormat,
                                                applyWatermark = settings.watermarkEnabled,
                                                clarityEnabled = settings.clarityEnhanceEnabled,
                                                digitalZoomFactor = digitalZoomFactor,
                                                baseEvIndex = evIndex,
                                                isManualAeActive = proState.iso != null || proState.exposureTimeNs != null,
                                                telemetry = telemetry,
                                                onFrameProgress = { cur, tot ->
                                                    nightProgressText = "HDR+ Merging $cur/$tot"
                                                }
                                            )
                                        } else {
                                            controller.captureStandardOrFilteredPhoto(
                                                filter = activeFilter,
                                                exportFormat = settings.defaultExportFormat,
                                                applyWatermark = settings.watermarkEnabled,
                                                clarityEnabled = settings.clarityEnhanceEnabled,
                                                digitalZoomFactor = digitalZoomFactor,
                                                telemetry = telemetry
                                            )
                                        }
                                        nightProgressText = null
                                        isCapturing = false
                                        res.onSuccess { shot ->
                                            val prefix = if (settings.hdrPlusEnabled) "HDR+ saved" else "Saved"
                                            toastStatus = "$prefix (${shot.width}x${shot.height})"
                                            viewModel.recordCapturedMedia(
                                                title = "IMG_${System.currentTimeMillis()}.${settings.defaultExportFormat.extension}",
                                                uri = shot.uri,
                                                dngUri = null,
                                                mediaType = "PHOTO",
                                                captureMode = CameraMode.PHOTO,
                                                filter = activeFilter,
                                                resolutionLabel = "${shot.width}x${shot.height}",
                                                fileSizeBytes = shot.fileSizeBytes,
                                                telemetry = shot.telemetry
                                            )
                                        }.onFailure { err ->
                                            toastStatus = err.localizedMessage ?: "Photo capture failed"
                                        }
                                    }
                                    CameraMode.VIDEO -> Unit
                                }
                            }

                            if (cameraMode == CameraMode.VIDEO) {
                                if (!hardwareInfo.supportsVideoRecording) {
                                    toastStatus = "Hardware video EncoderProfiles unavailable on this virtual camera. Test Video recording on your phone APK."
                                } else if (isRecordingVideo) {
                                    controller.stopVideoRecording()
                                } else {
                                    controller.startVideoRecording(
                                        audioEnabled = hasAudioPermission,
                                        onStarted = {
                                            isRecordingVideo = true
                                            isVideoPaused = false
                                            videoDurationNanos = 0L
                                        },
                                        onStatus = { dur, amp ->
                                            videoDurationNanos = dur
                                            audioAmplitude = amp.toFloat()
                                        },
                                        onFinalized = { res ->
                                            isRecordingVideo = false
                                            isVideoPaused = false
                                            res.onSuccess { (uri, bytes) ->
                                                toastStatus = "Video saved to Movies/LumaCam"
                                                val stabLabel = if (settings.videoStabilizationEnabled && hardwareInfo.supportsVideoStabilization) {
                                                    " • STAB"
                                                } else {
                                                    ""
                                                }
                                                viewModel.recordCapturedMedia(
                                                    title = "VID_${System.currentTimeMillis()}.mp4",
                                                    uri = uri,
                                                    dngUri = null,
                                                    mediaType = "VIDEO",
                                                    captureMode = CameraMode.VIDEO,
                                                    filter = LmcFilter.NATURAL,
                                                    resolutionLabel = settings.videoQuality.label,
                                                    fileSizeBytes = bytes,
                                                    telemetry = "${settings.videoQuality.label} • ${"%.1f".format(zoomRatio)}x$stabLabel • MP4"
                                                )
                                            }.onFailure { err ->
                                                toastStatus = err.localizedMessage ?: "Video recording failed"
                                            }
                                        }
                                    )
                                }
                            } else if (settings.timerSeconds > 0) {
                                activeTimerJob?.cancel()
                                activeTimerJob = scope.launch {
                                    for (sec in settings.timerSeconds downTo 1) {
                                        timerCountdownRemaining = sec
                                        delay(1000L)
                                    }
                                    timerCountdownRemaining = 0
                                    executePhotoOrProCapture()
                                }
                            } else {
                                scope.launch {
                                    executePhotoOrProCapture()
                                }
                            }
                        }
                        .testTag("shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = ObsidianBg,
                            strokeWidth = 3.dp
                        )
                    } else if (isRecordingVideo) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop recording",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    } else if (cameraMode == CameraMode.NIGHT_SIGHT) {
                        Icon(
                            imageVector = Icons.Rounded.NightsStay,
                            contentDescription = "Night Sight shutter",
                            tint = ObsidianBg,
                            modifier = Modifier.size(26.dp)
                        )
                    } else if (cameraMode == CameraMode.RAW_PRO) {
                        Icon(
                            imageVector = Icons.Rounded.RawOn,
                            contentDescription = "RAW Pro shutter",
                            tint = ObsidianBg,
                            modifier = Modifier.size(26.dp)
                        )
                    } else if (cameraMode == CameraMode.VIDEO) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Record video",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Right Action: Pause Video (while recording) OR Open AI Studio
                if (isRecordingVideo) {
                    IconButton(
                        onClick = {
                            val nextPaused = !isVideoPaused
                            isVideoPaused = nextPaused
                            controller.pauseOrResumeVideo(nextPaused)
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(GunmetalSurface)
                            .border(1.dp, SlateBorder, CircleShape)
                            .testTag("pause_resume_video_button")
                    ) {
                        Icon(
                            imageVector = if (isVideoPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (isVideoPaused) "Resume video" else "Pause video",
                            tint = Color.White
                        )
                    }
                } else {
                    IconButton(
                        onClick = onOpenStudio,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(SapphireAi.copy(alpha = 0.16f))
                            .border(1.dp, SapphireAi.copy(alpha = 0.55f), CircleShape)
                            .testTag("quick_ai_studio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Open AI Studio",
                            tint = SapphireAi
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(
    onRequestPermission: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = GunmetalSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(AmberGold.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.camera_permission_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.camera_permission_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("grant_camera_permission_button")
                ) {
                    Text(
                        text = stringResource(R.string.grant_permission),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
