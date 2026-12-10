package com.example.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.CameraSelector
import com.example.model.HardwareCapabilitiesInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "RawDngCaptureManager"

data class RawDngCaptureResult(
    val dngUri: Uri,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val telemetry: String
)

object RawDngCaptureManager {

    fun inspectHardwareCapabilities(
        context: Context,
        lensFacing: Int,
        hasNightExtension: Boolean,
        supportsVideoRecording: Boolean,
        supports4kVideo: Boolean,
        supportsVideoStabilization: Boolean,
        hasUltraWideLens: Boolean,
        hardwareMinZoom: Float,
        hardwareMaxZoom: Float
    ): HardwareCapabilitiesInfo {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val targetFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraCharacteristics.LENS_FACING_FRONT
            } else {
                CameraCharacteristics.LENS_FACING_BACK
            }
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: manager.cameraIdList.firstOrNull()

            if (cameraId == null) {
                return HardwareCapabilitiesInfo(
                    hasRawSensor = false,
                    hasHardwareNightExtension = hasNightExtension,
                    supportsVideoRecording = supportsVideoRecording,
                    supports4kVideo = supports4kVideo,
                    supportsVideoStabilization = supportsVideoStabilization,
                    hasUltraWideLens = hasUltraWideLens,
                    hardwareMinZoom = hardwareMinZoom,
                    hardwareMaxZoom = hardwareMaxZoom,
                    sensorSummary = "No camera sensor reported"
                )
            }

            val chars = manager.getCameraCharacteristics(cameraId)
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val hasRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            val hasManualCap = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val apertureLabel = apertures?.firstOrNull()?.let { "f/%.1f".format(it) } ?: "f/1.8"
            val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val isoMin = isoRange?.lower ?: 100
            val isoMax = isoRange?.upper ?: 3200
            val expMin = expRange?.lower ?: 125_000L
            val expMax = (expRange?.upper ?: 1_000_000_000L).coerceAtMost(4_000_000_000L)
            val supportsManualSensor = hasManualCap || (isoRange != null && expRange != null)
            val supportsManualFocus = minFocusDist > 0.05f
            val isoLabel = if (isoRange != null) "ISO ${isoRange.lower}-${isoRange.upper}" else "ISO 100-3200"
            val pixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val mpLabel = if (pixelArray != null) {
                val mp = (pixelArray.width * pixelArray.height) / 1_000_000f
                "%.1fMP".format(mp)
            } else {
                "Sensor"
            }

            HardwareCapabilitiesInfo(
                hasRawSensor = hasRaw,
                hasHardwareNightExtension = hasNightExtension,
                supportsVideoRecording = supportsVideoRecording,
                supports4kVideo = supports4kVideo,
                supportsVideoStabilization = supportsVideoStabilization,
                hasUltraWideLens = hasUltraWideLens,
                hardwareMinZoom = hardwareMinZoom,
                hardwareMaxZoom = hardwareMaxZoom,
                supportsManualSensor = supportsManualSensor,
                supportsManualFocus = supportsManualFocus,
                isoMin = isoMin,
                isoMax = isoMax.coerceAtLeast(isoMin + 100),
                exposureMinNs = expMin.coerceAtLeast(10_000L),
                exposureMaxNs = expMax.coerceAtLeast(expMin + 1_000_000L),
                minFocusDistance = minFocusDist.coerceAtLeast(0f),
                apertureLabel = apertureLabel,
                isoRangeLabel = isoLabel,
                sensorSummary = "$mpLabel • $apertureLabel • ${if (hasRaw) "RAW16 DNG Ready" else "YUV/JPEG Sensor"}"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Hardware inspection failed", e)
            HardwareCapabilitiesInfo(
                hasRawSensor = false,
                hasHardwareNightExtension = hasNightExtension,
                supportsVideoRecording = supportsVideoRecording,
                supports4kVideo = supports4kVideo,
                supportsVideoStabilization = supportsVideoStabilization,
                hasUltraWideLens = hasUltraWideLens,
                hardwareMinZoom = hardwareMinZoom,
                hardwareMaxZoom = hardwareMaxZoom,
                sensorSummary = "Standard CameraX Optics"
            )
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun captureRawDng(
        context: Context,
        lensFacing: Int,
        fileNamePrefix: String = "LUMACAM_RAW"
    ): Result<RawDngCaptureResult> = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val targetFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val c = manager.getCameraCharacteristics(id)
            val facingMatch = c.get(CameraCharacteristics.LENS_FACING) == targetFacing
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            facingMatch && caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        } ?: return@withContext Result.failure(
            IllegalStateException("This device camera sensor does not support RAW_SENSOR (DNG) capture.")
        )

        val characteristics = manager.getCameraCharacteristics(cameraId)
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
            ?: return@withContext Result.failure(
                IllegalStateException("No RAW_SENSOR output size available.")
            )

        val handlerThread = HandlerThread("LumaRawDngThread").apply { start() }
        val handler = Handler(handlerThread.looper)

        var cameraDevice: CameraDevice? = null
        var captureSession: CameraCaptureSession? = null
        var imageReader: ImageReader? = null
        var rawImage: Image? = null

        try {
            val deviceDeferred = CompletableDeferred<CameraDevice>()
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    deviceDeferred.complete(camera)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (!deviceDeferred.isCompleted) {
                        deviceDeferred.completeExceptionally(IllegalStateException("Camera disconnected"))
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (!deviceDeferred.isCompleted) {
                        deviceDeferred.completeExceptionally(IllegalStateException("Camera2 error $error"))
                    }
                }
            }, handler)

            cameraDevice = withTimeout(8_000L) { deviceDeferred.await() }

            val imageDeferred = CompletableDeferred<Image>()
            val resultDeferred = CompletableDeferred<TotalCaptureResult>()

            imageReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val img = reader.acquireNextImage()
                    if (img != null && !imageDeferred.isCompleted) {
                        imageDeferred.complete(img)
                    } else {
                        img?.close()
                    }
                }, handler)
            }

            val sessionDeferred = CompletableDeferred<CameraCaptureSession>()
            @Suppress("DEPRECATION")
            cameraDevice.createCaptureSession(
                listOf(imageReader.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        sessionDeferred.complete(session)
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        sessionDeferred.completeExceptionally(IllegalStateException("RAW session configure failed"))
                    }
                },
                handler
            )
            captureSession = withTimeout(8_000L) { sessionDeferred.await() }

            val captureRequest = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(imageReader.surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE_ON)
            }.build()

            captureSession.capture(
                captureRequest,
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        if (!resultDeferred.isCompleted) {
                            resultDeferred.complete(result)
                        }
                    }
                },
                handler
            )

            rawImage = withTimeout(10_000L) { imageDeferred.await() }
            val captureResult = withTimeout(10_000L) { resultDeferred.await() }

            val displayName = "${fileNamePrefix}_${System.currentTimeMillis()}.dng"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LumaCam/RAW")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val dngUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext Result.failure(IllegalStateException("Failed to create MediaStore entry for DNG."))

            DngCreator(characteristics, captureResult).use { dngCreator ->
                resolver.openOutputStream(dngUri)?.use { out ->
                    dngCreator.writeImage(out, rawImage)
                    out.flush()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(dngUri, values, null, null)
            }

            val fileSize = resolver.openAssetFileDescriptor(dngUri, "r")?.use { it.length } ?: 0L
            val iso = captureResult.get(TotalCaptureResult.SENSOR_SENSITIVITY) ?: 100
            val expNs = captureResult.get(TotalCaptureResult.SENSOR_EXPOSURE_TIME) ?: 16_000_000L
            val shutterDenominator = (1_000_000_000L / expNs.coerceAtLeast(1L)).coerceAtLeast(1L)

            Result.success(
                RawDngCaptureResult(
                    dngUri = dngUri,
                    fileSizeBytes = fileSize,
                    width = rawSize.width,
                    height = rawSize.height,
                    telemetry = "RAW16 DNG • ISO $iso • 1/${shutterDenominator}s"
                )
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "RAW DNG capture failed", e)
            Result.failure(e)
        } finally {
            try { rawImage?.close() } catch (_: Exception) {}
            try { captureSession?.close() } catch (_: Exception) {}
            try { imageReader?.close() } catch (_: Exception) {}
            try { cameraDevice?.close() } catch (_: Exception) {}
            handlerThread.quitSafely()
        }
    }
}
