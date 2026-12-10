package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.AiPhotoEnhancerRepository
import com.example.camera.ImageProcessingEngine
import com.example.data.cloud.CloudBackupRepository
import com.example.data.local.CapturedMediaDao
import com.example.data.local.CapturedMediaEntity
import com.example.data.local.LumaCamDatabase
import com.example.data.prefs.CameraPreferencesRepository
import com.example.data.prefs.CameraSettings
import com.example.model.AiEnhancementPlan
import com.example.model.CameraMode
import com.example.model.CloudBackupItem
import com.example.model.ExportFormat
import com.example.model.ExportResolution
import com.example.model.LmcFilter
import com.example.model.ToneAdjustments
import com.example.model.UserCameraProfile
import com.example.model.VideoQualityOption
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "LumaCamViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface CloudUiState<out T> {
    data object SignedOut : CloudUiState<Nothing>
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class StudioUiState(
    val sourceMediaId: Long? = null,
    val sourceUri: Uri? = null,
    val sourceBitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val activeFilter: LmcFilter = LmcFilter.NATURAL,
    val adjustments: ToneAdjustments = ToneAdjustments(),
    val isAnalyzingAi: Boolean = false,
    val isRemasteringAi: Boolean = false,
    val isExporting: Boolean = false,
    val aiPlan: AiEnhancementPlan? = null,
    val aiErrorMessage: String? = null,
    val statusMessage: String? = null
)

class LumaCamViewModel(
    private val appContext: Context,
    private val currentUserId: String?,
    private val mediaDao: CapturedMediaDao,
    private val prefsRepo: CameraPreferencesRepository,
    private val cloudRepo: CloudBackupRepository?,
    private val aiRepo: AiPhotoEnhancerRepository
) : ViewModel() {

    val isSignedIn: Boolean
        get() = !currentUserId.isNullOrBlank()

    val localMedia: StateFlow<List<CapturedMediaEntity>> = mediaDao
        .observeAllLocal()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val settings: StateFlow<CameraSettings> = prefsRepo.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CameraSettings()
        )

    val cloudProfile: StateFlow<CloudUiState<UserCameraProfile?>> =
        if (currentUserId.isNullOrBlank() || cloudRepo == null) {
            MutableStateFlow<CloudUiState<UserCameraProfile?>>(CloudUiState.SignedOut).asStateFlow()
        } else {
            cloudRepo
                .observeProfile(currentUserId)
                .map<UserCameraProfile?, CloudUiState<UserCameraProfile?>> { CloudUiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing cloud profile", rootError)
                    emit(CloudUiState.Error(rootError.localizedMessage ?: "Failed to load profile"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = CloudUiState.Loading
                )
        }

    val cloudBackups: StateFlow<CloudUiState<List<CloudBackupItem>>> =
        if (currentUserId.isNullOrBlank() || cloudRepo == null) {
            MutableStateFlow<CloudUiState<List<CloudBackupItem>>>(CloudUiState.SignedOut).asStateFlow()
        } else {
            cloudRepo
                .observeBackups(currentUserId)
                .map<List<CloudBackupItem>, CloudUiState<List<CloudBackupItem>>> { CloudUiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing cloud backups", rootError)
                    emit(CloudUiState.Error(rootError.localizedMessage ?: "Failed to observe cloud backups"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = CloudUiState.Loading
                )
        }

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _globalBanner = MutableStateFlow<String?>(null)
    val globalBanner: StateFlow<String?> = _globalBanner.asStateFlow()

    fun clearBanner() {
        _globalBanner.value = null
    }

    fun syncUserProfile(displayName: String, email: String?) {
        val repo = cloudRepo ?: return
        if (currentUserId.isNullOrBlank()) return
        viewModelScope.launch {
            repo.ensureUserProfile(displayName, email)
                .onFailure { Log.w(TAG, "Profile sync warning", it) }
        }
    }

    fun recordCapturedMedia(
        title: String,
        uri: Uri,
        dngUri: Uri?,
        mediaType: String,
        captureMode: CameraMode,
        filter: LmcFilter,
        resolutionLabel: String,
        fileSizeBytes: Long,
        telemetry: String
    ) {
        viewModelScope.launch {
            val ownerId = currentUserId ?: "local_device"
            val entity = CapturedMediaEntity(
                ownerUserId = ownerId,
                title = title,
                localUri = uri.toString(),
                dngUri = dngUri?.toString(),
                mediaType = mediaType,
                captureMode = captureMode.name,
                filterId = filter.id,
                filterName = filter.displayName,
                resolutionLabel = resolutionLabel,
                fileSizeBytes = fileSizeBytes,
                cameraTelemetry = telemetry
            )
            val insertedId = mediaDao.insert(entity)
            val savedEntity = entity.copy(id = insertedId)

            if (mediaType != "VIDEO") {
                loadUriIntoStudio(uri, insertedId, filter)
            }

            if (!currentUserId.isNullOrBlank() && settings.value.autoCloudBackup) {
                syncMediaToCloud(savedEntity, silent = true)
            }
        }
    }

    fun syncMediaToCloud(media: CapturedMediaEntity, silent: Boolean = false) {
        val repo = cloudRepo
        if (currentUserId.isNullOrBlank() || repo == null) {
            if (!silent) {
                _globalBanner.value = "Saved locally on device. Connect a Google account in Cloud & Settings if you want online sync."
            }
            return
        }
        viewModelScope.launch {
            val payloadEntity = if (media.ownerUserId != currentUserId) {
                media.copy(ownerUserId = currentUserId)
            } else {
                media
            }
            val result = repo.backupCapturedMedia(appContext, payloadEntity)
            result.onSuccess { backupId ->
                mediaDao.markCloudSynced(media.id, backupId)
                if (!silent) {
                    _globalBanner.value = "Backed up ${media.title} to Cloud Vault"
                }
            }.onFailure { err ->
                if (!silent) {
                    _globalBanner.value = err.localizedMessage ?: "Cloud backup failed"
                }
            }
        }
    }

    fun deleteLocalMedia(media: CapturedMediaEntity) {
        viewModelScope.launch {
            mediaDao.deleteById(media.id)
            if (_studioState.value.sourceMediaId == media.id) {
                _studioState.value = StudioUiState()
            }
        }
    }

    fun deleteCloudBackup(backupId: String) {
        val repo = cloudRepo ?: return
        if (currentUserId.isNullOrBlank()) return
        viewModelScope.launch {
            repo.deleteBackup(backupId).onSuccess {
                _globalBanner.value = "Removed backup from Cloud Vault"
            }.onFailure {
                _globalBanner.value = it.localizedMessage ?: "Failed to remove backup"
            }
        }
    }

    fun restoreBackupToPhone(backup: CloudBackupItem) {
        val b64 = backup.previewBase64
        if (b64.isNullOrBlank()) {
            _globalBanner.value = "No image snapshot stored on this backup entry."
            return
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@withContext null
                    val res = ImageProcessingEngine.saveBitmapToMediaStore(
                        context = appContext,
                        bitmap = bmp,
                        format = ExportFormat.JPEG,
                        fileNamePrefix = "RESTORED_${backup.title.substringBeforeLast('.')}",
                        subfolder = "LumaCam/Restored"
                    )
                    bmp.recycle()
                    res
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to restore backup image", e)
                    null
                }
            }
            if (saved != null) {
                _globalBanner.value = "Restored to DCIM/LumaCam/Restored"
            } else {
                _globalBanner.value = "Unable to restore image preview to device."
            }
        }
    }

    fun openMediaInStudio(media: CapturedMediaEntity) {
        val uri = Uri.parse(media.enhancedUri ?: media.localUri)
        loadUriIntoStudio(uri, media.id, LmcFilter.fromId(media.filterId))
    }

    fun openPickedUriInStudio(uri: Uri) {
        loadUriIntoStudio(uri, null, LmcFilter.NATURAL)
    }

    private fun loadUriIntoStudio(uri: Uri, mediaId: Long?, filter: LmcFilter) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageProcessingEngine.decodeUriToBitmap(appContext, uri, maxSide = 2048)
            }
            if (bmp == null) {
                _studioState.update { it.copy(aiErrorMessage = "Could not load selected photo.") }
                return@launch
            }
            val preview = ImageProcessingEngine.applyFilterAndTone(bmp, filter, ToneAdjustments())
            _studioState.value = StudioUiState(
                sourceMediaId = mediaId,
                sourceUri = uri,
                sourceBitmap = bmp,
                previewBitmap = preview,
                activeFilter = filter,
                adjustments = ToneAdjustments()
            )
        }
    }

    fun updateStudioFilterAndTone(filter: LmcFilter, adjustments: ToneAdjustments) {
        val src = _studioState.value.sourceBitmap ?: return
        _studioState.update { it.copy(activeFilter = filter, adjustments = adjustments, aiErrorMessage = null) }
        viewModelScope.launch {
            val rendered = ImageProcessingEngine.applyFilterAndTone(src, filter, adjustments)
            _studioState.update { it.copy(previewBitmap = rendered) }
        }
    }

    fun runAiVisionEnhance() {
        val src = _studioState.value.sourceBitmap ?: return
        viewModelScope.launch {
            _studioState.update { it.copy(isAnalyzingAi = true, aiErrorMessage = null, statusMessage = null) }
            val result = aiRepo.analyzeAndRecommendEnhancement(src, "PRO_PHOTO")
            result.onSuccess { plan ->
                val targetFilter = LmcFilter.fromId(plan.recommendedFilterId)
                val rendered = ImageProcessingEngine.applyFilterAndTone(
                    source = src,
                    filter = targetFilter,
                    adjustments = plan.adjustments
                )
                _studioState.update {
                    it.copy(
                        isAnalyzingAi = false,
                        activeFilter = targetFilter,
                        adjustments = plan.adjustments,
                        previewBitmap = rendered,
                        aiPlan = plan,
                        statusMessage = "AI Enhance applied: ${plan.sceneType}"
                    )
                }
            }.onFailure { err ->
                _studioState.update {
                    it.copy(
                        isAnalyzingAi = false,
                        aiErrorMessage = err.localizedMessage ?: "AI enhancement failed."
                    )
                }
            }
        }
    }

    fun runNanoBananaRemaster(instruction: String) {
        val current = _studioState.value.previewBitmap ?: _studioState.value.sourceBitmap ?: return
        viewModelScope.launch {
            _studioState.update { it.copy(isRemasteringAi = true, aiErrorMessage = null, statusMessage = null) }
            val result = aiRepo.remasterImageWithNanoBanana(current, instruction)
            result.onSuccess { remastered ->
                _studioState.update {
                    it.copy(
                        isRemasteringAi = false,
                        sourceBitmap = remastered,
                        previewBitmap = remastered,
                        activeFilter = LmcFilter.NATURAL,
                        adjustments = ToneAdjustments(),
                        statusMessage = "Generative AI Remaster complete"
                    )
                }
            }.onFailure { err ->
                _studioState.update {
                    it.copy(
                        isRemasteringAi = false,
                        aiErrorMessage = err.localizedMessage ?: "Generative AI remaster failed."
                    )
                }
            }
        }
    }

    fun exportStudioHighRes(
        format: ExportFormat,
        resolution: ExportResolution,
        includeWatermark: Boolean,
        onExported: (Uri) -> Unit = {}
    ) {
        val bmp = _studioState.value.previewBitmap ?: _studioState.value.sourceBitmap ?: return
        val filter = _studioState.value.activeFilter
        val aiSummary = _studioState.value.aiPlan?.enhancementSummary ?: "Enhanced with LumaCam AI Studio"
        val sourceId = _studioState.value.sourceMediaId

        viewModelScope.launch {
            _studioState.update { it.copy(isExporting = true, aiErrorMessage = null) }
            val finalBmp = if (includeWatermark) {
                ImageProcessingEngine.applyLmcWatermark(
                    source = bmp,
                    telemetry = "${bmp.width}x${bmp.height} • AI STUDIO",
                    filterName = filter.displayName
                )
            } else {
                bmp
            }

            val saved = ImageProcessingEngine.saveBitmapToMediaStore(
                context = appContext,
                bitmap = finalBmp,
                format = format,
                resolution = resolution,
                fileNamePrefix = "LUMACAM_EXPORT",
                subfolder = "LumaCam/Exports"
            )
            if (finalBmp !== bmp) finalBmp.recycle()

            if (saved != null) {
                val (exportedUri, byteSize) = saved
                if (sourceId != null) {
                    mediaDao.updateAiEnhanced(sourceId, exportedUri.toString(), aiSummary)
                    val existing = mediaDao.getById(sourceId)
                    if (!currentUserId.isNullOrBlank() && existing?.cloudBackupId != null && cloudRepo != null) {
                        cloudRepo.updateBackupAiEnhancement(
                            context = appContext,
                            backupId = existing.cloudBackupId,
                            enhancedUri = exportedUri,
                            aiSummary = aiSummary,
                            filterName = filter.displayName
                        )
                    }
                } else {
                    mediaDao.insert(
                        CapturedMediaEntity(
                            ownerUserId = currentUserId ?: "local_device",
                            title = "LUMACAM_EXPORT_${System.currentTimeMillis()}.${format.extension}",
                            localUri = exportedUri.toString(),
                            enhancedUri = exportedUri.toString(),
                            mediaType = "PHOTO",
                            captureMode = CameraMode.PHOTO.name,
                            filterId = filter.id,
                            filterName = filter.displayName,
                            resolutionLabel = "${bmp.width}x${bmp.height}",
                            fileSizeBytes = byteSize,
                            cameraTelemetry = "High-Res Export • ${resolution.label}",
                            aiEnhanced = true,
                            aiSummary = aiSummary
                        )
                    )
                }
                _studioState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "Exported high-res ${format.label} to DCIM/LumaCam/Exports"
                    )
                }
                onExported(exportedUri)
            } else {
                _studioState.update {
                    it.copy(isExporting = false, aiErrorMessage = "Failed to export high-res image.")
                }
            }
        }
    }

    // Settings updates
    fun setGridEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setGridEnabled(v) }
    fun setLevelerEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setLevelerEnabled(v) }
    fun setHistogramEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setHistogramEnabled(v) }
    fun setWatermarkEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setWatermarkEnabled(v) }
    fun setNightBurstFrames(v: Int) = viewModelScope.launch { prefsRepo.setNightBurstFrames(v) }
    fun setVideoQuality(v: VideoQualityOption) = viewModelScope.launch { prefsRepo.setVideoQuality(v) }
    fun setVideoStabilizationEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setVideoStabilizationEnabled(v) }
    fun setHdrPlusEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setHdrPlusEnabled(v) }
    fun setClarityEnhanceEnabled(v: Boolean) = viewModelScope.launch { prefsRepo.setClarityEnhanceEnabled(v) }
    fun setTimerSeconds(v: Int) = viewModelScope.launch { prefsRepo.setTimerSeconds(v) }

    fun setAutoCloudBackup(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoCloudBackup(enabled)
            if (!currentUserId.isNullOrBlank() && cloudRepo != null) {
                cloudRepo.updateProfilePreferences(
                    autoBackupEnabled = enabled,
                    preferredExportFormat = settings.value.defaultExportFormat.name,
                    preferredLmcProfile = settings.value.defaultFilter.displayName
                )
            }
        }
    }

    fun setDefaultExportFormat(format: ExportFormat) {
        viewModelScope.launch {
            prefsRepo.setExportFormat(format)
            if (!currentUserId.isNullOrBlank() && cloudRepo != null) {
                cloudRepo.updateProfilePreferences(
                    autoBackupEnabled = settings.value.autoCloudBackup,
                    preferredExportFormat = format.name,
                    preferredLmcProfile = settings.value.defaultFilter.displayName
                )
            }
        }
    }

    companion object {
        fun provideFactory(currentUserId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val cloudRepo = if (FirebaseApp.getApps(app).isNotEmpty()) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    CloudBackupRepository(FirebaseFirestore.getInstance(databaseId))
                } else {
                    null
                }
                val localDb = LumaCamDatabase.getInstance(app)
                LumaCamViewModel(
                    appContext = app.applicationContext,
                    currentUserId = currentUserId,
                    mediaDao = localDb.capturedMediaDao(),
                    prefsRepo = CameraPreferencesRepository(app),
                    cloudRepo = cloudRepo,
                    aiRepo = AiPhotoEnhancerRepository()
                )
            }
        }
    }
}
