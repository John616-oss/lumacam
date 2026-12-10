package com.example.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.model.CameraMode
import com.example.model.ExportFormat
import com.example.model.LmcFilter
import com.example.model.ProManualState
import com.example.model.VideoQualityOption
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "CameraEngineController"

data class CameraBindResult(
    val hasNightExtension: Boolean,
    val supportsVideoRecording: Boolean,
    val supports4kVideo: Boolean,
    val supportsVideoStabilization: Boolean,
    val hasUltraWideLens: Boolean,
    val hardwareMinZoom: Float,
    val hardwareMaxZoom: Float
)

private data class VideoEncoderProbe(
    val supportedQualities: List<Quality>,
    val supports4k: Boolean
) {
    val hasAnyProfile: Boolean get() = supportedQualities.isNotEmpty()
}

private data class StabilizationProbe(
    val supportsVideoEis: Boolean,
    val supportsPreviewEis: Boolean,
    val supportsOis: Boolean
) {
    val supportsAny: Boolean get() = supportsVideoEis || supportsPreviewEis || supportsOis
}

data class PhotoCaptureResult(
    val uri: Uri,
    val dngUri: Uri? = null,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val telemetry: String
)

class CameraEngineController(private val context: Context) {

    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var previewView: PreviewView? = null

    private var currentLensFacing = CameraSelector.LENS_FACING_BACK
    private var currentMode = CameraMode.PHOTO
    private var currentVideoQuality = VideoQualityOption.FHD_1080
    private var currentVideoStabilizationEnabled = true
    private var currentPreferDedicatedUltraWide = false
    private var hardwareMinZoom = 1.0f
    private var hardwareMaxZoom = 5.0f
    private var lastFrameAnalysisTime = 0L

    var onTelemetryFrame: ((histogram: FloatArray, avgLuma: Float, previewFrame: Bitmap?) -> Unit)? = null
    var onZoomRangeKnown: ((minZoom: Float, maxZoom: Float) -> Unit)? = null
    var onExposureRangeKnown: ((minEv: Int, maxEv: Int, step: Float) -> Unit)? = null

    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        mode: CameraMode,
        videoQuality: VideoQualityOption,
        videoStabilizationEnabled: Boolean,
        preferDedicatedUltraWide: Boolean = false,
        flashMode: Int,
        activeFilter: LmcFilter,
        onError: (String) -> Unit
    ): CameraBindResult {
        this.previewView = previewView
        this.currentLensFacing = lensFacing
        this.currentMode = mode
        this.currentVideoQuality = videoQuality
        this.currentVideoStabilizationEnabled = videoStabilizationEnabled
        this.currentPreferDedicatedUltraWide = preferDedicatedUltraWide

        return try {
            val provider = cameraProvider ?: ProcessCameraProvider.getInstance(context).awaitFuture().also {
                cameraProvider = it
            }
            val extMgr = extensionsManager ?: try {
                ExtensionsManager.getInstanceAsync(context, provider).awaitFuture().also {
                    extensionsManager = it
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "ExtensionsManager unavailable", e)
                null
            }

            val dedicatedUltraWideId = if (mode != CameraMode.NIGHT_SIGHT) {
                findDedicatedUltraWideCameraId(lensFacing)
            } else {
                null
            }

            val baseSelector = if (preferDedicatedUltraWide && dedicatedUltraWideId != null) {
                CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .addCameraFilter(
                        CameraFilter { cameraInfos ->
                            val match = cameraInfos.filter { info ->
                                try {
                                    Camera2CameraInfo.from(info).cameraId == dedicatedUltraWideId
                                } catch (_: Exception) {
                                    false
                                }
                            }
                            match.ifEmpty { cameraInfos }
                        }
                    )
                    .build()
            } else {
                CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
            }

            val nightExtAvailable = extMgr?.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT) == true

            val resolvedSelector = if (mode == CameraMode.NIGHT_SIGHT && nightExtAvailable && extMgr != null) {
                extMgr.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.NIGHT)
            } else {
                baseSelector
            }

            val stabProbe = probeStabilizationCapabilities(lensFacing)
            val applyStabilization = (mode == CameraMode.VIDEO) && videoStabilizationEnabled && stabProbe.supportsAny

            val previewBuilder = Preview.Builder()
            if (applyStabilization && stabProbe.supportsPreviewEis) {
                previewBuilder.setPreviewStabilizationEnabled(true)
            }
            if (applyStabilization && stabProbe.supportsOis) {
                Camera2Interop.Extender(previewBuilder).setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
            }
            val previewUseCase = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            this.preview = previewUseCase

            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
            this.imageCapture = captureBuilder.build()

            val analysisUseCase = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        processAnalysisFrame(imageProxy)
                    }
                }
            this.imageAnalysis = analysisUseCase

            // Probe Camera2 MediaRecorder output sizes + MediaCodec AVC encoder capabilities
            // without calling CamcorderProfile (avoids E/MediaProfiles) or Recorder.getVideoCapabilities
            // in non-video modes (avoids E/CapabilitiesByQuality).
            val encoderProbe = probeVideoCapabilities(lensFacing)

            val videoUseCase = if (mode == CameraMode.VIDEO && encoderProbe.hasAnyProfile) {
                val targetQuality = when (videoQuality) {
                    VideoQualityOption.UHD_4K -> Quality.UHD
                    VideoQualityOption.FHD_1080 -> Quality.FHD
                    VideoQualityOption.HD_720 -> Quality.HD
                }
                val orderedQualities = buildList {
                    if (targetQuality in encoderProbe.supportedQualities) add(targetQuality)
                    encoderProbe.supportedQualities.forEach { if (it !in this) add(it) }
                }
                val recorder = Recorder.Builder()
                    .setVideoCapabilitiesSource(Recorder.VIDEO_CAPABILITIES_SOURCE_CODEC_CAPABILITIES)
                    .setQualitySelector(
                        QualitySelector.fromOrderedList(
                            orderedQualities,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                        )
                    )
                    .build()
                val videoBuilder = VideoCapture.Builder(recorder)
                if (applyStabilization && (stabProbe.supportsVideoEis || stabProbe.supportsPreviewEis)) {
                    videoBuilder.setVideoStabilizationEnabled(true)
                }
                if (applyStabilization && stabProbe.supportsOis) {
                    Camera2Interop.Extender(videoBuilder).setCaptureRequestOption(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    )
                }
                videoBuilder.build()
            } else {
                null
            }
            this.videoCapture = videoUseCase

            provider.unbindAll()

            val boundCamera = when {
                mode == CameraMode.VIDEO && videoUseCase != null -> {
                    val group = UseCaseGroup.Builder()
                        .addUseCase(previewUseCase)
                        .addUseCase(videoUseCase)
                        .addUseCase(analysisUseCase)
                        .build()
                    provider.bindToLifecycle(lifecycleOwner, baseSelector, group)
                }
                mode == CameraMode.VIDEO -> {
                    val group = UseCaseGroup.Builder()
                        .addUseCase(previewUseCase)
                        .addUseCase(analysisUseCase)
                        .build()
                    provider.bindToLifecycle(lifecycleOwner, baseSelector, group)
                }
                mode == CameraMode.NIGHT_SIGHT && nightExtAvailable -> {
                    // Extensions session does not support ImageAnalysis alongside Night extension
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, previewUseCase, imageCapture)
                }
                else -> {
                    val group = UseCaseGroup.Builder()
                        .addUseCase(previewUseCase)
                        .addUseCase(imageCapture!!)
                        .addUseCase(analysisUseCase)
                        .build()
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, group)
                }
            }

            this.camera = boundCamera
            val zoomState = boundCamera.cameraInfo.zoomState.value
            if (zoomState != null) {
                hardwareMinZoom = zoomState.minZoomRatio
                hardwareMaxZoom = zoomState.maxZoomRatio
                onZoomRangeKnown?.invoke(zoomState.minZoomRatio, zoomState.maxZoomRatio)
            }
            val expState = boundCamera.cameraInfo.exposureState
            if (expState.isExposureCompensationSupported) {
                onExposureRangeKnown?.invoke(
                    expState.exposureCompensationRange.lower,
                    expState.exposureCompensationRange.upper,
                    expState.exposureCompensationStep.toFloat()
                )
            }

            applyLiveFilterEffect(previewView, activeFilter)

            val supports4k = if (mode == CameraMode.VIDEO && encoderProbe.hasAnyProfile) {
                try {
                    val cap = Recorder.getVideoCapabilities(
                        boundCamera.cameraInfo,
                        Recorder.VIDEO_CAPABILITIES_SOURCE_CODEC_CAPABILITIES
                    )
                    cap.isQualitySupported(Quality.UHD, DynamicRange.SDR)
                } catch (_: Exception) {
                    encoderProbe.supports4k
                }
            } else {
                encoderProbe.supports4k
            }
            val hasUltraWide = hardwareMinZoom <= 0.75f || dedicatedUltraWideId != null
            CameraBindResult(
                hasNightExtension = nightExtAvailable,
                supportsVideoRecording = encoderProbe.hasAnyProfile,
                supports4kVideo = supports4k,
                supportsVideoStabilization = stabProbe.supportsAny,
                hasUltraWideLens = hasUltraWide,
                hardwareMinZoom = hardwareMinZoom,
                hardwareMaxZoom = hardwareMaxZoom
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Camera bind failed", e)
            onError(e.localizedMessage ?: "Failed to initialize camera.")
            CameraBindResult(
                hasNightExtension = false,
                supportsVideoRecording = false,
                supports4kVideo = false,
                supportsVideoStabilization = false,
                hasUltraWideLens = false,
                hardwareMinZoom = 1.0f,
                hardwareMaxZoom = 1.0f
            )
        }
    }

    private fun probeStabilizationCapabilities(lensFacing: Int): StabilizationProbe {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return StabilizationProbe(false, false, false)
            val targetFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraCharacteristics.LENS_FACING_FRONT
            } else {
                CameraCharacteristics.LENS_FACING_BACK
            }
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: return StabilizationProbe(false, false, false)

            val chars = manager.getCameraCharacteristics(cameraId)
            val videoStabModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?: IntArray(0)
            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?: IntArray(0)
            StabilizationProbe(
                supportsVideoEis = videoStabModes.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON),
                supportsPreviewEis = videoStabModes.contains(2), // CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Stabilization probe skipped", e)
            StabilizationProbe(false, false, false)
        }
    }

    private fun findDedicatedUltraWideCameraId(lensFacing: Int): String? {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
            val targetFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraCharacteristics.LENS_FACING_FRONT
            } else {
                CameraCharacteristics.LENS_FACING_BACK
            }
            val matching = manager.cameraIdList.mapNotNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) != targetFacing) return@mapNotNull null
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull()
                    ?: return@mapNotNull null
                id to focal
            }
            if (matching.size < 2) return null
            val primaryFocal = matching.first().second
            val widest = matching.minByOrNull { it.second } ?: return null
            if (widest.second < primaryFocal * 0.72f) widest.first else null
        } catch (_: Exception) {
            null
        }
    }

    private fun probeVideoCapabilities(lensFacing: Int): VideoEncoderProbe {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return VideoEncoderProbe(emptyList(), false)
            val targetFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraCharacteristics.LENS_FACING_FRONT
            } else {
                CameraCharacteristics.LENS_FACING_BACK
            }
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: return VideoEncoderProbe(emptyList(), false)

            val chars = manager.getCameraCharacteristics(cameraId)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val videoSizes = map?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
            if (videoSizes.isEmpty()) {
                return VideoEncoderProbe(emptyList(), false)
            }

            val avcCaps = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                .codecInfos
                .filter { info ->
                    info.isEncoder && info.supportedTypes.any {
                        it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
                    }
                }
                .mapNotNull { info ->
                    try {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
                    } catch (_: Exception) {
                        null
                    }
                }

            if (avcCaps.isEmpty()) {
                return VideoEncoderProbe(emptyList(), false)
            }

            fun supportsResolution(width: Int, height: Int): Boolean {
                val cameraSupports = videoSizes.any {
                    (it.width >= width && it.height >= height) ||
                        (it.width == height && it.height == width)
                }
                val codecSupports = avcCaps.any { it.isSizeSupported(width, height) }
                return cameraSupports && codecSupports
            }

            val supported = buildList {
                if (supportsResolution(3840, 2160)) add(Quality.UHD)
                if (supportsResolution(1920, 1080)) add(Quality.FHD)
                if (supportsResolution(1280, 720)) add(Quality.HD)
                if (supportsResolution(720, 480) || supportsResolution(640, 480)) add(Quality.SD)
            }

            VideoEncoderProbe(
                supportedQualities = supported,
                supports4k = Quality.UHD in supported
            )
        } catch (e: Exception) {
            Log.w(TAG, "Video capability probe skipped", e)
            VideoEncoderProbe(emptyList(), false)
        }
    }

    fun applyLiveFilterEffect(previewView: PreviewView?, filter: LmcFilter) {
        if (previewView == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val textureView = findTextureView(previewView)
            if (textureView != null) {
                val effect = if (filter == LmcFilter.NATURAL) {
                    null
                } else {
                    RenderEffect.createColorFilterEffect(
                        ColorMatrixColorFilter(AndroidColorMatrix(filter.colorMatrix))
                    )
                }
                textureView.setRenderEffect(effect)
            }
        }
    }

    private fun findTextureView(view: ViewGroup): TextureView? {
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (child is TextureView) return child
            if (child is ViewGroup) {
                val nested = findTextureView(child)
                if (nested != null) return nested
            }
        }
        return null
    }

    private fun processAnalysisFrame(imageProxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastFrameAnalysisTime < 140L) {
                return
            }
            lastFrameAnalysisTime = now
            val plane = imageProxy.planes.firstOrNull() ?: return
            val width = imageProxy.width
            val height = imageProxy.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val rowPadding = rowStride - pixelStride * width

            val bitmap = Bitmap.createBitmap(
                width + rowPadding / pixelStride,
                height,
                Bitmap.Config.ARGB_8888
            )
            val buffer: ByteBuffer = plane.buffer
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)

            val cropped = if (rowPadding > 0) {
                Bitmap.createBitmap(bitmap, 0, 0, width, height).also { bitmap.recycle() }
            } else {
                bitmap
            }
            val (histogram, avgLuma) = ImageProcessingEngine.computeHistogramAndLuma(cropped)
            val previewCopy = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                val rot = imageProxy.imageInfo.rotationDegrees
                if (rot != 0) {
                    val m = Matrix().apply { postRotate(rot.toFloat()) }
                    Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, m, false).also {
                        cropped.recycle()
                    }
                } else {
                    cropped
                }
            } else {
                cropped.recycle()
                null
            }
            onTelemetryFrame?.invoke(histogram, avgLuma, previewCopy)
        } catch (e: Exception) {
            Log.w(TAG, "Frame analysis skipped", e)
        } finally {
            imageProxy.close()
        }
    }

    fun setZoomRatio(effectiveRatio: Float) {
        val hwZoom = effectiveRatio.coerceIn(hardwareMinZoom, hardwareMaxZoom.coerceAtLeast(hardwareMinZoom))
        camera?.cameraControl?.setZoomRatio(hwZoom)
    }

    fun setExposureIndex(index: Int) {
        camera?.cameraControl?.setExposureCompensationIndex(index)
    }

    fun setTorch(enabled: Boolean) {
        camera?.cameraControl?.enableTorch(enabled)
    }

    fun setFlashMode(flashMode: Int) {
        imageCapture?.flashMode = flashMode
    }

    fun focusAtPoint(previewView: PreviewView, x: Float, y: Float) {
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
    }

    fun lockAeAfAtPoint(previewView: PreviewView, x: Float, y: Float) {
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .disableAutoCancel()
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
    }

    fun unlockAeAf() {
        camera?.cameraControl?.cancelFocusAndMetering()
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProManualControls(state: ProManualState) {
        val bound = camera ?: return
        try {
            val c2Control = Camera2CameraControl.from(bound.cameraControl)
            if (!state.hasActiveOverride) {
                c2Control.clearCaptureRequestOptions()
                return
            }
            val optionsBuilder = CaptureRequestOptions.Builder()
            if (state.iso != null || state.exposureTimeNs != null) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_OFF
                )
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY,
                    state.iso ?: 200
                )
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME,
                    state.exposureTimeNs ?: 16_666_666L
                )
            } else {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON
                )
            }
            if (state.focusDistanceDiopters != null) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_OFF
                )
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    state.focusDistanceDiopters
                )
            } else {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }
            c2Control.setCaptureRequestOptions(optionsBuilder.build())
        } catch (e: Exception) {
            Log.w(TAG, "Pro manual control apply skipped", e)
        }
    }

    suspend fun captureStandardOrFilteredPhoto(
        filter: LmcFilter,
        exportFormat: ExportFormat,
        applyWatermark: Boolean,
        clarityEnabled: Boolean = true,
        digitalZoomFactor: Float = 1.0f,
        telemetry: String
    ): Result<PhotoCaptureResult> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera not ready for photo capture."))
        return try {
            val rawBitmap = takeInMemoryBitmap(capture)
            val zoomedBitmap = withContext(Dispatchers.Default) {
                ImageProcessingEngine.applyDigitalZoomCrop(rawBitmap, digitalZoomFactor)
            }.also { cropped ->
                if (cropped !== rawBitmap) rawBitmap.recycle()
            }
            val bitmap = if (clarityEnabled) {
                ImageProcessingEngine.applyBalancedClarityAndDenoise(zoomedBitmap, strength = 0.9f).also {
                    if (it !== zoomedBitmap) zoomedBitmap.recycle()
                }
            } else {
                zoomedBitmap
            }
            val processed = if (filter != LmcFilter.NATURAL || applyWatermark) {
                val filtered = ImageProcessingEngine.applyFilterAndTone(
                    source = bitmap,
                    filter = filter,
                    applyVignette = true
                )
                bitmap.recycle()
                if (applyWatermark) {
                    ImageProcessingEngine.applyLmcWatermark(filtered, telemetry, filter.displayName).also {
                        filtered.recycle()
                    }
                } else {
                    filtered
                }
            } else {
                bitmap
            }

            val saved = ImageProcessingEngine.saveBitmapToMediaStore(
                context = context,
                bitmap = processed,
                format = exportFormat,
                fileNamePrefix = "LUMACAM_${filter.shortTag}"
            )
            val w = processed.width
            val h = processed.height
            processed.recycle()

            if (saved == null) {
                Result.failure(IllegalStateException("Failed to save photo to MediaStore."))
            } else {
                val clarityTag = if (clarityEnabled) " • CRISP" else ""
                Result.success(
                    PhotoCaptureResult(
                        uri = saved.first,
                        fileSizeBytes = saved.second,
                        width = w,
                        height = h,
                        telemetry = "$telemetry$clarityTag • ${filter.displayName}"
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Photo capture failed", e)
            Result.failure(e)
        }
    }

    suspend fun captureHdrPlusPhoto(
        filter: LmcFilter,
        exportFormat: ExportFormat,
        applyWatermark: Boolean,
        clarityEnabled: Boolean,
        digitalZoomFactor: Float = 1.0f,
        baseEvIndex: Int,
        isManualAeActive: Boolean,
        telemetry: String,
        onFrameProgress: (current: Int, total: Int) -> Unit
    ): Result<PhotoCaptureResult> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera not ready for HDR+ capture."))
        val expState = camera?.cameraInfo?.exposureState
        val canBracketEv = !isManualAeActive &&
            expState != null &&
            expState.isExposureCompensationSupported &&
            (expState.exposureCompensationRange.upper - expState.exposureCompensationRange.lower) >= 2

        val capturedFrames = mutableListOf<Bitmap>()
        return try {
            val evTargets = if (canBracketEv && expState != null) {
                val range = expState.exposureCompensationRange
                val step = maxOf(1, (range.upper - range.lower) / 4).coerceAtMost(4)
                listOf(
                    (baseEvIndex - step).coerceIn(range.lower, range.upper),
                    baseEvIndex.coerceIn(range.lower, range.upper),
                    (baseEvIndex + step).coerceIn(range.lower, range.upper)
                )
            } else {
                listOf(baseEvIndex, baseEvIndex, baseEvIndex)
            }

            evTargets.forEachIndexed { idx, ev ->
                onFrameProgress(idx + 1, evTargets.size)
                if (canBracketEv) {
                    camera?.cameraControl?.setExposureCompensationIndex(ev)
                    delay(105L)
                }
                capturedFrames.add(takeInMemoryBitmap(capture))
            }

            if (canBracketEv) {
                camera?.cameraControl?.setExposureCompensationIndex(baseEvIndex)
            }

            val merged = ImageProcessingEngine.mergeHdrPlusFrames(
                frames = capturedFrames,
                filter = filter,
                clarityEnabled = clarityEnabled
            )
            capturedFrames.forEach { it.recycle() }
            capturedFrames.clear()

            if (merged == null) {
                return Result.failure(IllegalStateException("HDR+ fusion returned empty image."))
            }

            val zoomed = withContext(Dispatchers.Default) {
                ImageProcessingEngine.applyDigitalZoomCrop(merged, digitalZoomFactor)
            }.also { cropped ->
                if (cropped !== merged) merged.recycle()
            }

            val finalBmp = if (applyWatermark) {
                ImageProcessingEngine.applyLmcWatermark(zoomed, "$telemetry • HDR+", filter.displayName).also {
                    zoomed.recycle()
                }
            } else {
                zoomed
            }

            val saved = ImageProcessingEngine.saveBitmapToMediaStore(
                context = context,
                bitmap = finalBmp,
                format = exportFormat,
                fileNamePrefix = "LUMACAM_HDR"
            )
            val w = finalBmp.width
            val h = finalBmp.height
            finalBmp.recycle()

            if (saved == null) {
                Result.failure(IllegalStateException("Failed to save HDR+ photo."))
            } else {
                val bracketTag = if (canBracketEv) "HDR+ 3EV" else "HDR+ 3F"
                Result.success(
                    PhotoCaptureResult(
                        uri = saved.first,
                        fileSizeBytes = saved.second,
                        width = w,
                        height = h,
                        telemetry = "$telemetry • $bracketTag • ${filter.displayName}"
                    )
                )
            }
        } catch (e: Exception) {
            capturedFrames.forEach { it.recycle() }
            if (canBracketEv) {
                camera?.cameraControl?.setExposureCompensationIndex(baseEvIndex)
            }
            if (e is CancellationException) throw e
            Log.e(TAG, "HDR+ capture failed", e)
            Result.failure(e)
        }
    }

    suspend fun captureNightSightPhoto(
        filter: LmcFilter,
        frameCount: Int,
        hasHardwareNightExt: Boolean,
        applyWatermark: Boolean,
        digitalZoomFactor: Float = 1.0f,
        telemetry: String,
        onFrameProgress: (current: Int, total: Int) -> Unit
    ): Result<PhotoCaptureResult> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera not ready for Night Sight."))
        return try {
            val effectiveFrames = if (hasHardwareNightExt) 2 else frameCount.coerceIn(3, 8)
            val capturedFrames = mutableListOf<Bitmap>()
            for (i in 1..effectiveFrames) {
                onFrameProgress(i, effectiveFrames)
                val frame = takeInMemoryBitmap(capture)
                capturedFrames.add(frame)
            }

            val merged = if (capturedFrames.size == 1) {
                ImageProcessingEngine.applyFilterAndTone(capturedFrames.first(), filter)
            } else {
                ImageProcessingEngine.mergeNightSightFrames(capturedFrames, filter)
            }
            capturedFrames.forEach { it.recycle() }

            if (merged == null) {
                return Result.failure(IllegalStateException("Night Sight frame merge returned empty image."))
            }

            val zoomedMerged = withContext(Dispatchers.Default) {
                ImageProcessingEngine.applyDigitalZoomCrop(merged, digitalZoomFactor)
            }.also { cropped ->
                if (cropped !== merged) merged.recycle()
            }

            val finalBmp = if (applyWatermark) {
                ImageProcessingEngine.applyLmcWatermark(zoomedMerged, "$telemetry • NIGHT", filter.displayName).also {
                    zoomedMerged.recycle()
                }
            } else {
                zoomedMerged
            }

            val saved = ImageProcessingEngine.saveBitmapToMediaStore(
                context = context,
                bitmap = finalBmp,
                format = ExportFormat.JPEG,
                fileNamePrefix = "LUMACAM_NIGHT"
            )
            val w = finalBmp.width
            val h = finalBmp.height
            finalBmp.recycle()

            if (saved == null) {
                Result.failure(IllegalStateException("Failed to save Night Sight photo."))
            } else {
                Result.success(
                    PhotoCaptureResult(
                        uri = saved.first,
                        fileSizeBytes = saved.second,
                        width = w,
                        height = h,
                        telemetry = "$telemetry • LMC Night ${effectiveFrames}F"
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Night Sight capture failed", e)
            Result.failure(e)
        }
    }

    suspend fun captureRawPlusJpeg(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        filter: LmcFilter,
        applyWatermark: Boolean,
        clarityEnabled: Boolean = true,
        digitalZoomFactor: Float = 1.0f,
        telemetry: String,
        onRebindError: (String) -> Unit
    ): Result<PhotoCaptureResult> {
        // 1. Capture high-res PNG via CameraX first
        val jpegResult = captureStandardOrFilteredPhoto(
            filter = filter,
            exportFormat = ExportFormat.PNG,
            applyWatermark = applyWatermark,
            clarityEnabled = clarityEnabled,
            digitalZoomFactor = digitalZoomFactor,
            telemetry = telemetry
        )
        if (jpegResult.isFailure) {
            return jpegResult
        }
        val basePhoto = jpegResult.getOrThrow()

        // 2. Unbind CameraX briefly to run Camera2 RAW_SENSOR + DngCreator capture
        val provider = cameraProvider
        withContext(Dispatchers.Main) {
            provider?.unbindAll()
        }

        val rawResult = RawDngCaptureManager.captureRawDng(context, currentLensFacing)

        // 3. Rebind CameraX immediately
        withContext(Dispatchers.Main) {
            bindCamera(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                lensFacing = currentLensFacing,
                mode = currentMode,
                videoQuality = currentVideoQuality,
                videoStabilizationEnabled = currentVideoStabilizationEnabled,
                preferDedicatedUltraWide = currentPreferDedicatedUltraWide,
                flashMode = ImageCapture.FLASH_MODE_OFF,
                activeFilter = filter,
                onError = onRebindError
            )
        }

        return if (rawResult.isSuccess) {
            val raw = rawResult.getOrThrow()
            Result.success(
                basePhoto.copy(
                    dngUri = raw.dngUri,
                    telemetry = raw.telemetry
                )
            )
        } else {
            // Return the high-res lossless PNG capture along with a diagnostic note in telemetry
            Result.success(
                basePhoto.copy(
                    telemetry = "$telemetry • Lossless PNG (RAW unsupported)"
                )
            )
        }
    }

    private suspend fun takeInMemoryBitmap(capture: ImageCapture): Bitmap =
        suspendCancellableCoroutine { cont ->
            capture.takePicture(
                cameraExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        try {
                            val bmp = imageProxyToBitmap(image)
                            if (bmp != null) {
                                if (cont.isActive) cont.resume(bmp) else bmp.recycle()
                            } else {
                                if (cont.isActive) cont.resumeWithException(IllegalStateException("Unable to decode captured frame."))
                            }
                        } catch (e: Exception) {
                            if (cont.isActive) cont.resumeWithException(e)
                        } finally {
                            image.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resumeWithException(exception)
                    }
                }
            )
        }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees
        return if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        audioEnabled: Boolean,
        onStarted: () -> Unit,
        onStatus: (durationNanos: Long, audioAmplitude: Double) -> Unit,
        onFinalized: (Result<Pair<Uri, Long>>) -> Unit
    ) {
        val vc = videoCapture ?: run {
            onFinalized(Result.failure(IllegalStateException("Video recorder not initialized.")))
            return
        }

        val name = "LUMACAM_VID_${System.currentTimeMillis()}.mp4"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LumaCam")
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        var pending = vc.output.prepareRecording(context, outputOptions)
        if (audioEnabled) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Status -> {
                    onStatus(
                        event.recordingStats.recordedDurationNanos,
                        event.recordingStats.audioStats.audioAmplitude
                    )
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        onFinalized(Result.failure(IllegalStateException("Video recording error (${event.error})")))
                    } else {
                        val outUri = event.outputResults.outputUri
                        val size = try {
                            context.contentResolver.openAssetFileDescriptor(outUri, "r")?.use { it.length } ?: 0L
                        } catch (_: Exception) {
                            0L
                        }
                        onFinalized(Result.success(outUri to size))
                    }
                }
            }
        }
    }

    fun pauseOrResumeVideo(pause: Boolean) {
        if (pause) {
            activeRecording?.pause()
        } else {
            activeRecording?.resume()
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
    }

    fun release() {
        try {
            activeRecording?.stop()
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        } finally {
            cameraExecutor.shutdown()
            analysisExecutor.shutdown()
        }
    }

    private suspend fun <T> ListenableFuture<T>.awaitFuture(): T =
        suspendCancellableCoroutine { cont ->
            addListener({
                try {
                    if (cont.isActive) cont.resume(get())
                } catch (e: ExecutionException) {
                    if (cont.isActive) cont.resumeWithException(e.cause ?: e)
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
            cont.invokeOnCancellation { cancel(false) }
        }
}
