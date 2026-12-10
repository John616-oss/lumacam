package com.example.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import com.example.model.ExportFormat
import com.example.model.ExportResolution
import com.example.model.LmcFilter
import com.example.model.ToneAdjustments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

private const val TAG = "ImageProcessingEngine"

object ImageProcessingEngine {

    fun decodeUriToBitmap(context: Context, uri: Uri, maxSide: Int = 2400): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sampleSize = 1
            if (maxSide > 0 && boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
                while (longest / sampleSize > maxSide * 2) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val rotation = readExifRotation(context, uri)
            val rotated = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }

            if (maxSide > 0 && max(rotated.width, rotated.height) > maxSide) {
                val scale = maxSide.toFloat() / max(rotated.width, rotated.height)
                val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rotated, targetW, targetH, true).also {
                    if (it !== rotated) rotated.recycle()
                }
            } else {
                rotated
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode bitmap from URI: $uri", e)
            null
        }
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    fun applyDigitalZoomCrop(
        source: Bitmap,
        digitalFactor: Float
    ): Bitmap {
        val factor = digitalFactor.coerceIn(1f, 20f)
        if (factor <= 1.03f) return source

        val cropW = (source.width / factor).roundToInt().coerceIn(24, source.width)
        val cropH = (source.height / factor).roundToInt().coerceIn(24, source.height)
        val left = ((source.width - cropW) / 2).coerceAtLeast(0)
        val top = ((source.height - cropH) / 2).coerceAtLeast(0)

        val cropped = Bitmap.createBitmap(source, left, top, cropW, cropH)
        val upscaled = if (cropped.width != source.width || cropped.height != source.height) {
            Bitmap.createScaledBitmap(cropped, source.width, source.height, true).also {
                if (it !== cropped) cropped.recycle()
            }
        } else {
            cropped
        }
        applyFastUnsharpMask(upscaled, 0.36f)
        return upscaled
    }

    suspend fun applyFilterAndTone(
        source: Bitmap,
        filter: LmcFilter,
        adjustments: ToneAdjustments = ToneAdjustments(),
        applyVignette: Boolean = true
    ): Bitmap = withContext(Dispatchers.Default) {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val combinedMatrix = ColorMatrix(filter.colorMatrix)

        if (adjustments.exposure != 0f) {
            val scale = 2f.pow(adjustments.exposure * 1.1f)
            val expMatrix = ColorMatrix().apply { setScale(scale, scale, scale, 1f) }
            combinedMatrix.postConcat(expMatrix)
        }
        if (adjustments.contrast != 0f) {
            val c = 1f + adjustments.contrast * 0.55f
            val t = (-0.5f * c + 0.5f) * 255f
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, t,
                    0f, c, 0f, 0f, t,
                    0f, 0f, c, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            combinedMatrix.postConcat(contrastMatrix)
        }
        if (adjustments.saturation != 0f) {
            val satMatrix = ColorMatrix().apply {
                setSaturation((1f + adjustments.saturation * 0.8f).coerceIn(0f, 2f))
            }
            combinedMatrix.postConcat(satMatrix)
        }
        if (adjustments.warmth != 0f) {
            val w = adjustments.warmth * 22f
            val warmMatrix = ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, w,
                    0f, 1f, 0f, 0f, w * 0.35f,
                    0f, 0f, 1f, 0f, -w,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            combinedMatrix.postConcat(warmMatrix)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combinedMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        // Apply shadow/highlight recovery + micro-sharpness in pixel buffer if requested
        if (adjustments.shadows != 0f || adjustments.highlights != 0f) {
            applyShadowsHighlightsPass(output, adjustments.shadows, adjustments.highlights)
        }
        if (adjustments.sharpness > 0.05f) {
            applyFastUnsharpMask(output, adjustments.sharpness * 0.65f)
        }

        if (applyVignette && filter.vignetteStrength > 0.01f) {
            val cx = output.width / 2f
            val cy = output.height / 2f
            val radius = max(output.width, output.height) * 0.72f
            val vignetteAlpha = (filter.vignetteStrength * 140).roundToInt().coerceIn(0, 150)
            val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    radius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(vignetteAlpha, 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, output.width.toFloat(), output.height.toFloat(), vignettePaint)
        }

        output
    }

    private fun applyShadowsHighlightsPass(bitmap: Bitmap, shadows: Float, highlights: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val lut = IntArray(256)
        for (i in 0 until 256) {
            val x = i / 255f
            val shadowBoost = shadows * 0.25f * (1f - x).pow(2f)
            val highlightPull = -highlights * 0.22f * x.pow(2f)
            val y = (x + shadowBoost + highlightPull).coerceIn(0f, 1f)
            lut[i] = (y * 255f).roundToInt().coerceIn(0, 255)
        }

        for (idx in pixels.indices) {
            val p = pixels[idx]
            val a = p ushr 24
            val r = lut[(p ushr 16) and 0xFF]
            val g = lut[(p ushr 8) and 0xFF]
            val b = lut[p and 0xFF]
            pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applyFastUnsharpMask(bitmap: Bitmap, amount: Float) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4) return
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        bitmap.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        for (y in 1 until h - 1) {
            val rowOffset = y * w
            for (x in 1 until w - 1) {
                val i = rowOffset + x
                val c = src[i]
                val up = src[i - w]
                val down = src[i + w]
                val left = src[i - 1]
                val right = src[i + 1]

                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF

                val avgR = (((up ushr 16) and 0xFF) + ((down ushr 16) and 0xFF) + ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) shr 2
                val avgG = (((up ushr 8) and 0xFF) + ((down ushr 8) and 0xFF) + ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) shr 2
                val avgB = ((up and 0xFF) + (down and 0xFF) + (left and 0xFF) + (right and 0xFF)) shr 2

                val outR = (cR + ((cR - avgR) * amount).roundToInt()).coerceIn(0, 255)
                val outG = (cG + ((cG - avgG) * amount).roundToInt()).coerceIn(0, 255)
                val outB = (cB + ((cB - avgB) * amount).roundToInt()).coerceIn(0, 255)
                dst[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        bitmap.setPixels(dst, 0, w, 0, 0, w, h)
    }

    /**
     * Multi-frame LMC Night Sight computational merge:
     * Averages aligned frames to suppress ISO sensor noise, then applies
     * non-linear shadow recovery & highlight protection + detail sharpening.
     */
    suspend fun mergeNightSightFrames(
        frames: List<Bitmap>,
        filter: LmcFilter
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        val base = frames.first()
        val w = base.width
        val h = base.height
        val count = frames.size

        val accumR = IntArray(w * h)
        val accumG = IntArray(w * h)
        val accumB = IntArray(w * h)
        val buf = IntArray(w * h)

        for (frame in frames) {
            val aligned = if (frame.width == w && frame.height == h) {
                frame
            } else {
                Bitmap.createScaledBitmap(frame, w, h, true)
            }
            aligned.getPixels(buf, 0, w, 0, 0, w, h)
            for (i in buf.indices) {
                val p = buf[i]
                accumR[i] += (p ushr 16) and 0xFF
                accumG[i] += (p ushr 8) and 0xFF
                accumB[i] += p and 0xFF
            }
            if (aligned !== frame) aligned.recycle()
        }

        // Build Night Sight HDR+ gamma lift LUT (lifts darks cleanly while rolling off highlights)
        val nightLut = IntArray(256)
        for (i in 0 until 256) {
            val x = i / 255f
            val lifted = (x.pow(0.68f) * 1.06f).coerceIn(0f, 1f)
            // Soft S-curve for black-level depth
            val sCurve = lifted * lifted * (3f - 2f * lifted)
            val blended = lifted * 0.72f + sCurve * 0.28f
            nightLut[i] = (blended * 255f).roundToInt().coerceIn(0, 255)
        }

        for (i in buf.indices) {
            val r = nightLut[(accumR[i] / count).coerceIn(0, 255)]
            val g = nightLut[(accumG[i] / count).coerceIn(0, 255)]
            val b = nightLut[(accumB[i] / count).coerceIn(0, 255)]
            buf[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val merged = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        merged.setPixels(buf, 0, w, 0, 0, w, h)

        val finalBitmap = applyFilterAndTone(
            source = merged,
            filter = filter,
            adjustments = ToneAdjustments(
                contrast = 0.14f,
                saturation = 0.12f,
                sharpness = 0.45f
            ),
            applyVignette = true
        )
        if (finalBitmap !== merged) merged.recycle()
        finalBitmap
    }

    /**
     * Edge-preserving luminance denoise + micro-contrast clarity + halo-free adaptive sharpening.
     * Smooths flat/shadow chroma & luma noise while keeping sharp object boundaries intact.
     */
    suspend fun applyBalancedClarityAndDenoise(
        source: Bitmap,
        strength: Float = 1.0f
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        if (w < 6 || h < 6) return@withContext source

        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        val lumaThreshold = 24
        val sharpAmount = (0.44f * strength).coerceIn(0.1f, 0.75f)

        // Contrast/clarity LUT: subtle midtone S-curve + clean shadow floor
        val clarityLut = IntArray(256)
        for (i in 0 until 256) {
            val x = i / 255f
            val sCurve = x * x * (3f - 2f * x)
            val y = (x * 0.88f + sCurve * 0.12f).coerceIn(0f, 1f)
            clarityLut[i] = (y * 255f).roundToInt().coerceIn(0, 255)
        }

        for (y in 1 until h - 1) {
            val rowOffset = y * w
            for (x in 1 until w - 1) {
                val i = rowOffset + x
                val c = src[i]
                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF
                val cLuma = (cR * 77 + cG * 150 + cB * 29) shr 8

                // 4-neighbor edge-preserving bilateral weights
                val n0 = src[i - w]
                val n1 = src[i + w]
                val n2 = src[i - 1]
                val n3 = src[i + 1]

                var sumR = cR * 4
                var sumG = cG * 4
                var sumB = cB * 4
                var sumW = 4

                fun accumulateNeighbor(p: Int) {
                    val pr = (p ushr 16) and 0xFF
                    val pg = (p ushr 8) and 0xFF
                    val pb = p and 0xFF
                    val pLuma = (pr * 77 + pg * 150 + pb * 29) shr 8
                    val diff = kotlin.math.abs(pLuma - cLuma)
                    if (diff < lumaThreshold) {
                        val wEdge = if (diff < 10) 3 else 1
                        sumR += pr * wEdge
                        sumG += pg * wEdge
                        sumB += pb * wEdge
                        sumW += wEdge
                    }
                }

                accumulateNeighbor(n0)
                accumulateNeighbor(n1)
                accumulateNeighbor(n2)
                accumulateNeighbor(n3)

                // Denoised base pixel
                val dR = sumR / sumW
                val dG = sumG / sumW
                val dB = sumB / sumW

                // Local average for halo-free unsharp clarity
                val avgR = (((n0 ushr 16) and 0xFF) + ((n1 ushr 16) and 0xFF) + ((n2 ushr 16) and 0xFF) + ((n3 ushr 16) and 0xFF)) shr 2
                val avgG = (((n0 ushr 8) and 0xFF) + ((n1 ushr 8) and 0xFF) + ((n2 ushr 8) and 0xFF) + ((n3 ushr 8) and 0xFF)) shr 2
                val avgB = ((n0 and 0xFF) + (n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF)) shr 2

                val detailR = (dR - avgR).coerceIn(-36, 36)
                val detailG = (dG - avgG).coerceIn(-36, 36)
                val detailB = (dB - avgB).coerceIn(-36, 36)

                val outR = clarityLut[(dR + (detailR * sharpAmount).roundToInt()).coerceIn(0, 255)]
                val outG = clarityLut[(dG + (detailG * sharpAmount).roundToInt()).coerceIn(0, 255)]
                val outB = clarityLut[(dB + (detailB * sharpAmount).roundToInt()).coerceIn(0, 255)]

                dst[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        out
    }

    /**
     * True Multi-Frame Balanced HDR+ Fusion:
     * Combines exposure-bracketed frames (-EV, 0EV, +EV) using Gaussian well-exposedness weights
     * so highlights keep sky/cloud texture while shadows lift cleanly without excessive grain.
     */
    suspend fun mergeHdrPlusFrames(
        frames: List<Bitmap>,
        filter: LmcFilter,
        clarityEnabled: Boolean = true
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        val base = frames.first()
        val w = base.width
        val h = base.height
        val size = w * h

        // Precompute well-exposedness weight (integer 1..1024) peaking around midtones (luma ~128)
        val weightLut = IntArray(256)
        for (i in 0 until 256) {
            val norm = i / 255f
            val delta = norm - 0.50f
            val gauss = kotlin.math.exp(-(delta * delta) / (2.0f * 0.25f * 0.25f))
            weightLut[i] = (gauss * 1020f).roundToInt().coerceIn(8, 1024)
        }

        val sumR = LongArray(size)
        val sumG = LongArray(size)
        val sumB = LongArray(size)
        val sumW = IntArray(size)
        val buf = IntArray(size)

        for (frame in frames) {
            val aligned = if (frame.width == w && frame.height == h) {
                frame
            } else {
                Bitmap.createScaledBitmap(frame, w, h, true)
            }
            aligned.getPixels(buf, 0, w, 0, 0, w, h)
            for (i in 0 until size) {
                val p = buf[i]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val luma = ((r * 77 + g * 150 + b * 29) shr 8).coerceIn(0, 255)
                val wt = weightLut[luma]
                sumR[i] += r.toLong() * wt
                sumG[i] += g.toLong() * wt
                sumB[i] += b.toLong() * wt
                sumW[i] += wt
            }
            if (aligned !== frame) aligned.recycle()
        }

        // Balanced HDR tone curve: gentle shadow recovery + smooth highlight rolloff
        val hdrLut = IntArray(256)
        for (i in 0 until 256) {
            val x = i / 255f
            val shadowLift = 0.085f * (1f - x).pow(2.2f)
            val highlightRoll = -0.055f * x.pow(2.4f)
            val y = (x + shadowLift + highlightRoll).coerceIn(0f, 1f)
            hdrLut[i] = (y * 255f).roundToInt().coerceIn(0, 255)
        }

        for (i in 0 until size) {
            val wt = sumW[i].coerceAtLeast(1)
            val r = hdrLut[(sumR[i] / wt).toInt().coerceIn(0, 255)]
            val g = hdrLut[(sumG[i] / wt).toInt().coerceIn(0, 255)]
            val b = hdrLut[(sumB[i] / wt).toInt().coerceIn(0, 255)]
            buf[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val fused = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        fused.setPixels(buf, 0, w, 0, 0, w, h)

        val clarified = if (clarityEnabled) {
            applyBalancedClarityAndDenoise(fused, strength = 0.95f).also {
                if (it !== fused) fused.recycle()
            }
        } else {
            fused
        }

        val finalBitmap = applyFilterAndTone(
            source = clarified,
            filter = filter,
            adjustments = ToneAdjustments(
                contrast = 0.06f,
                saturation = 0.06f,
                sharpness = 0f
            ),
            applyVignette = true
        )
        if (finalBitmap !== clarified) clarified.recycle()
        finalBitmap
    }

    fun applyLmcWatermark(
        source: Bitmap,
        telemetry: String,
        filterName: String
    ): Bitmap {
        val barHeight = max(84, (source.height * 0.065f).roundToInt())
        val out = Bitmap.createBitmap(source.width, source.height + barHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(12, 14, 18))
        canvas.drawBitmap(source, 0f, 0f, null)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = barHeight * 0.36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 190, 210)
            textSize = barHeight * 0.26f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 166, 35)
        }

        val padX = source.width * 0.035f
        val centerY = source.height + barHeight * 0.60f
        canvas.drawCircle(padX + barHeight * 0.12f, centerY - barHeight * 0.12f, barHeight * 0.10f, dotPaint)
        canvas.drawText("LUMACAM  •  $filterName", padX + barHeight * 0.35f, centerY, titlePaint)
        canvas.drawText(telemetry, source.width - padX, centerY, metaPaint)
        return out
    }

    suspend fun saveBitmapToMediaStore(
        context: Context,
        bitmap: Bitmap,
        format: ExportFormat,
        resolution: ExportResolution = ExportResolution.ORIGINAL,
        fileNamePrefix: String = "LUMACAM",
        subfolder: String = "LumaCam"
    ): Pair<Uri, Long>? = withContext(Dispatchers.IO) {
        val scaled = if (resolution.maxDimension > 0 && max(bitmap.width, bitmap.height) > resolution.maxDimension) {
            val ratio = resolution.maxDimension.toFloat() / max(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        val effectiveFormat = if (format == ExportFormat.RAW_DNG) ExportFormat.PNG else format
        val displayName = "${fileNamePrefix}_${System.currentTimeMillis()}.${effectiveFormat.extension}"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, effectiveFormat.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/$subfolder")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        var bytesWritten = 0L
        try {
            resolver.openOutputStream(uri)?.use { out ->
                val baos = ByteArrayOutputStream()
                val compressFormat = when (effectiveFormat) {
                    ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                    else -> Bitmap.CompressFormat.JPEG
                }
                val quality = if (effectiveFormat == ExportFormat.PNG) 100 else 98
                scaled.compress(compressFormat, quality, baos)
                val bytes = baos.toByteArray()
                bytesWritten = bytes.size.toLong()
                out.write(bytes)
                out.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri to bytesWritten
        } catch (e: Exception) {
            Log.e(TAG, "Failed writing image to MediaStore", e)
            resolver.delete(uri, null, null)
            null
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    suspend fun createCompressedBase64Preview(
        context: Context,
        uri: Uri,
        maxDimension: Int = 540
    ): String? = withContext(Dispatchers.IO) {
        val bmp = decodeUriToBitmap(context, uri, maxDimension) ?: return@withContext null
        try {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 76, baos)
            val bytes = baos.toByteArray()
            if (bytes.size > 340_000) {
                baos.reset()
                bmp.compress(Bitmap.CompressFormat.JPEG, 55, baos)
            }
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } finally {
            bmp.recycle()
        }
    }

    fun computeHistogramAndLuma(bitmap: Bitmap): Pair<FloatArray, Float> {
        val bins = FloatArray(24)
        val w = bitmap.width
        val h = bitmap.height
        val stepX = max(1, w / 48)
        val stepY = max(1, h / 48)
        var samples = 0
        var totalLuma = 0f

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val bin = min(23, (luma * 23f).roundToInt().coerceIn(0, 23))
                bins[bin] += 1f
                totalLuma += luma
                samples++
                x += stepX
            }
            y += stepY
        }

        val maxBin = bins.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (i in bins.indices) {
            bins[i] = bins[i] / maxBin
        }
        val avgLuma = if (samples > 0) totalLuma / samples else 0.5f
        return bins to avgLuma
    }
}
