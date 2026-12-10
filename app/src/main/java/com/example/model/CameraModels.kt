package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CameraMode(val label: String, val badge: String) {
    PHOTO("Photo", "HDR+"),
    NIGHT_SIGHT("Night Sight", "LMC NIGHT"),
    RAW_PRO("RAW Pro", "DNG 12-BIT"),
    VIDEO("Video", "4K CINE")
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("High-Res JPEG (100%)", "jpg", "image/jpeg"),
    PNG("Lossless PNG", "png", "image/png"),
    RAW_DNG("RAW DNG (Camera2)", "dng", "image/x-adobe-dng")
}

enum class ExportResolution(val label: String, val maxDimension: Int) {
    ORIGINAL("Original Sensor", 0),
    UHD_4K("4K UHD (3840px)", 3840),
    QHD_2K("2K QHD (2560px)", 2560)
}

enum class VideoQualityOption(val label: String) {
    UHD_4K("4K UHD"),
    FHD_1080("1080p FHD"),
    HD_720("720p HD")
}

enum class LmcFilter(
    val id: String,
    val displayName: String,
    val shortTag: String,
    val colorMatrix: FloatArray,
    val vignetteStrength: Float
) {
    NATURAL(
        id = "natural",
        displayName = "Natural",
        shortTag = "NAT",
        colorMatrix = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0f
    ),
    LEICA_CHROME(
        id = "leica_chrome",
        displayName = "Leica Chrome",
        shortTag = "L-CHR",
        colorMatrix = floatArrayOf(
            1.22f, -0.04f, -0.04f, 0f, -12f,
            -0.03f, 1.15f, -0.02f, 0f, -10f,
            -0.02f, 0.02f, 1.18f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.38f
    ),
    LEICA_NATURAL(
        id = "leica_natural",
        displayName = "Leica Natural",
        shortTag = "L-NAT",
        colorMatrix = floatArrayOf(
            1.10f, 0.03f, -0.02f, 0f, -4f,
            0.01f, 1.07f, 0.0f, 0f, -2f,
            -0.02f, 0.01f, 1.04f, 0f, 2f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.24f
    ),
    CINE_TEAL(
        id = "cine_teal",
        displayName = "Cine Teal",
        shortTag = "TEAL",
        colorMatrix = floatArrayOf(
            1.12f, 0.08f, -0.10f, 0f, 4f,
            -0.04f, 1.05f, 0.06f, 0f, -4f,
            -0.08f, 0.12f, 1.14f, 0f, 6f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.34f
    ),
    PORTRA_WARM(
        id = "portra_warm",
        displayName = "Portra Warm",
        shortTag = "PORT",
        colorMatrix = floatArrayOf(
            1.12f, 0.06f, -0.02f, 0f, 10f,
            0.03f, 1.05f, 0.01f, 0f, 6f,
            -0.03f, 0.02f, 0.94f, 0f, 4f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.18f
    ),
    VELVIA_VIVID(
        id = "velvia_vivid",
        displayName = "Velvia Vivid",
        shortTag = "VIVID",
        colorMatrix = floatArrayOf(
            1.28f, -0.10f, -0.08f, 0f, -6f,
            -0.08f, 1.24f, -0.08f, 0f, -6f,
            -0.06f, -0.08f, 1.26f, 0f, -4f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.22f
    ),
    NIGHT_ASTRO(
        id = "night_astro",
        displayName = "Astro Clarity",
        shortTag = "ASTRO",
        colorMatrix = floatArrayOf(
            1.08f, 0.02f, 0.02f, 0f, 10f,
            0.0f, 1.10f, 0.04f, 0f, 12f,
            0.02f, 0.04f, 1.18f, 0f, 16f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.16f
    ),
    MONOCHROME_NOIR(
        id = "mono_noir",
        displayName = "Mono Noir",
        shortTag = "B&W",
        colorMatrix = floatArrayOf(
            0.38f, 0.72f, 0.12f, 0f, -18f,
            0.38f, 0.72f, 0.12f, 0f, -18f,
            0.38f, 0.72f, 0.12f, 0f, -18f,
            0f, 0f, 0f, 1f, 0f
        ),
        vignetteStrength = 0.42f
    );

    companion object {
        fun fromId(id: String?): LmcFilter =
            entries.firstOrNull { it.id == id } ?: NATURAL
    }
}

data class ToneAdjustments(
    val exposure: Float = 0f,     // -1f..1f
    val contrast: Float = 0f,     // -1f..1f
    val saturation: Float = 0f,   // -1f..1f
    val warmth: Float = 0f,       // -1f..1f
    val shadows: Float = 0f,      // -1f..1f
    val highlights: Float = 0f,   // -1f..1f
    val sharpness: Float = 0f     // 0f..1f
) {
    val isIdentity: Boolean
        get() = exposure == 0f && contrast == 0f && saturation == 0f &&
            warmth == 0f && shadows == 0f && highlights == 0f && sharpness == 0f
}

data class AiEnhancementPlan(
    val sceneType: String,
    val lightingCritique: String,
    val enhancementSummary: String,
    val recommendedFilterId: String,
    val adjustments: ToneAdjustments
)

enum class ProControlParam(val shortLabel: String) {
    ISO("ISO"),
    SHUTTER("S"),
    FOCUS("MF")
}

data class ProManualState(
    val isEnabled: Boolean = false,
    val iso: Int? = null,
    val exposureTimeNs: Long? = null,
    val focusDistanceDiopters: Float? = null,
    val activeParam: ProControlParam = ProControlParam.ISO
) {
    val hasActiveOverride: Boolean
        get() = isEnabled && (iso != null || exposureTimeNs != null || focusDistanceDiopters != null)
}

data class HardwareCapabilitiesInfo(
    val hasRawSensor: Boolean = false,
    val hasHardwareNightExtension: Boolean = false,
    val supportsVideoRecording: Boolean = true,
    val supports4kVideo: Boolean = true,
    val supportsVideoStabilization: Boolean = false,
    val hasUltraWideLens: Boolean = false,
    val hardwareMinZoom: Float = 1.0f,
    val hardwareMaxZoom: Float = 5.0f,
    val supportsManualSensor: Boolean = false,
    val supportsManualFocus: Boolean = false,
    val isoMin: Int = 100,
    val isoMax: Int = 3200,
    val exposureMinNs: Long = 125_000L,
    val exposureMaxNs: Long = 500_000_000L,
    val minFocusDistance: Float = 0f,
    val apertureLabel: String = "f/1.8",
    val isoRangeLabel: String = "ISO 50-3200",
    val sensorSummary: String = "Inspecting optical hardware..."
)

@Keep
@IgnoreExtraProperties
data class UserCameraProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val autoBackupEnabled: Boolean = true,
    val preferredExportFormat: String = "JPEG",
    val preferredLmcProfile: String = "Leica Natural",
    val backupCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBackupItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mediaType: String = "PHOTO",
    val captureMode: String = "PHOTO",
    val filterName: String = "Natural",
    val resolutionLabel: String = "4000x3000",
    val fileSizeBytes: Long = 0L,
    val hasRawDng: Boolean = false,
    val aiEnhanced: Boolean = false,
    val aiSummary: String? = null,
    val cameraTelemetry: String? = null,
    val previewBase64: String? = null,
    val localUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
