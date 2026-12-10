package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AiEnhancementPlan
import com.example.model.LmcFilter
import com.example.model.ToneAdjustments
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "AiPhotoEnhancerRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AiPhotoEnhancerRepository {

    private val enhancementSchema = Schema.obj(
        properties = mapOf(
            "sceneType" to Schema.string(description = "Detected scene category, e.g. Low-Light Street, Portrait, Landscape"),
            "lightingCritique" to Schema.string(description = "Brief 1-sentence technical critique of dynamic range, exposure, and color balance"),
            "enhancementSummary" to Schema.string(description = "Concise summary of the AI tone enhancement recipe applied"),
            "recommendedFilterId" to Schema.enumeration(
                values = LmcFilter.entries.map { it.id },
                description = "Best matching LMC optical color profile ID"
            ),
            "exposure" to Schema.double(description = "Exposure offset between -0.6 and 0.6"),
            "contrast" to Schema.double(description = "Contrast adjustment between -0.4 and 0.6"),
            "saturation" to Schema.double(description = "Saturation adjustment between -0.4 and 0.6"),
            "warmth" to Schema.double(description = "Color temperature warmth between -0.5 and 0.5"),
            "shadows" to Schema.double(description = "Shadow lift between -0.3 and 0.7"),
            "highlights" to Schema.double(description = "Highlight recovery between -0.5 and 0.6"),
            "sharpness" to Schema.double(description = "Micro-contrast sharpening between 0.0 and 0.8")
        )
    )

    private fun buildAnalysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = enhancementSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildAnalysisConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildAnalysisConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val imageRemasterModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryAnalysisModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackAnalysisModel) }
    }

    suspend fun analyzeAndRecommendEnhancement(
        sourceBitmap: Bitmap,
        captureMode: String
    ): Result<AiEnhancementPlan> {
        val scaledForVision = scaleForPayload(sourceBitmap, 1024)
        return try {
            val prompt = content {
                image(scaledForVision)
                text(
                    "You are a Leica / Google Camera computational photography colorist. " +
                        "Inspect this captured photo (captureMode=$captureMode). " +
                        "Recommend precise non-destructive tone adjustments (exposure, contrast, saturation, " +
                        "warmth, shadows, highlights, sharpness) and the ideal LMC optical filter profile " +
                        "to elevate dynamic range, skin/scene fidelity, and crispness."
                )
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty analysis response."))
            }

            val json = JSONObject(jsonString)
            val plan = AiEnhancementPlan(
                sceneType = json.optString("sceneType", "Balanced Scene"),
                lightingCritique = json.optString("lightingCritique", "Analyzed dynamic range and color balance."),
                enhancementSummary = json.optString("enhancementSummary", "Applied AI dynamic tone curve & micro-contrast."),
                recommendedFilterId = json.optString("recommendedFilterId", LmcFilter.LEICA_NATURAL.id),
                adjustments = ToneAdjustments(
                    exposure = json.optDouble("exposure", 0.08).toFloat().coerceIn(-0.6f, 0.6f),
                    contrast = json.optDouble("contrast", 0.14).toFloat().coerceIn(-0.4f, 0.6f),
                    saturation = json.optDouble("saturation", 0.10).toFloat().coerceIn(-0.4f, 0.6f),
                    warmth = json.optDouble("warmth", 0.05).toFloat().coerceIn(-0.5f, 0.5f),
                    shadows = json.optDouble("shadows", 0.20).toFloat().coerceIn(-0.3f, 0.7f),
                    highlights = json.optDouble("highlights", 0.15).toFloat().coerceIn(-0.5f, 0.6f),
                    sharpness = json.optDouble("sharpness", 0.35).toFloat().coerceIn(0f, 0.8f)
                )
            )
            Result.success(plan)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI analysis timed out", e)
            Result.failure(IllegalStateException("AI analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI enhancement analysis failed", e)
            Result.failure(e)
        } finally {
            if (scaledForVision !== sourceBitmap) {
                scaledForVision.recycle()
            }
        }
    }

    suspend fun remasterImageWithNanoBanana(
        sourceBitmap: Bitmap,
        instruction: String
    ): Result<Bitmap> {
        val scaledInput = scaleForPayload(sourceBitmap, 1280)
        return try {
            val bitmap = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                val response = imageRemasterModel.generateContent(
                    content {
                        image(scaledInput)
                        text(
                            "Enhance and remaster this photograph while faithfully preserving the exact subjects, " +
                                "composition, and identity. Instruction: $instruction"
                        )
                    }
                )
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()
                    ?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No remastered image was returned by Gemini."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image remaster timed out after 60s", e)
            Result.failure(IllegalStateException("Generative remaster timed out after 60 seconds."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image remaster quota exceeded", e)
            Result.failure(IllegalStateException("AI image generation quota exceeded or Blaze billing plan required."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Nano Banana remaster failed", e)
            Result.failure(e)
        } finally {
            if (scaledInput !== sourceBitmap) {
                scaledInput.recycle()
            }
        }
    }

    private fun scaleForPayload(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    }
}
