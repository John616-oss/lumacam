package com.example.data.cloud

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.camera.ImageProcessingEngine
import com.example.data.local.CapturedMediaEntity
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.CloudBackupItem
import com.example.model.UserCameraProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val TAG = "CloudBackupRepository"

class CloudBackupRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud backup.")
    }

    fun observeProfile(userId: String): Flow<UserCameraProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated UID mismatch." }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserCameraProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeBackups(userId: String): Flow<List<CloudBackupItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated UID mismatch." }
        val colPath = "users/$uid/backups"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("backups")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBackupItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colPath)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        email: String?
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val activeUid = requireUserId()
            val safeName = displayName.trim().ifEmpty { "LumaCam Photographer" }.take(80)
            val safeEmail = email?.trim()?.take(160)
            val docRef = db.collection("users").document(activeUid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to activeUid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "autoBackupEnabled" to true,
                    "preferredExportFormat" to "JPEG",
                    "preferredLmcProfile" to "Leica Natural",
                    "backupCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        autoBackupEnabled: Boolean,
        preferredExportFormat: String,
        preferredLmcProfile: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val activeUid = requireUserId()
            val safeFormat = if (preferredExportFormat in setOf("JPEG", "PNG", "RAW_DNG")) {
                preferredExportFormat
            } else {
                "JPEG"
            }
            val safeProfile = preferredLmcProfile.trim().ifEmpty { "Leica Natural" }.take(40)
            db.collection("users").document(activeUid).update(
                mapOf(
                    "autoBackupEnabled" to autoBackupEnabled,
                    "preferredExportFormat" to safeFormat,
                    "preferredLmcProfile" to safeProfile,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun backupCapturedMedia(
        context: Context,
        media: CapturedMediaEntity
    ): Result<String> {
        val uid = auth.currentUser?.uid
        var docPath = "users/${uid ?: "unauthenticated"}/backups"
        return try {
            val activeUid = requireUserId()
            check(activeUid == media.ownerUserId) { "Cannot back up another user's media." }

            val previewUri = Uri.parse(media.enhancedUri ?: media.localUri)
            val previewB64 = if (media.mediaType != "VIDEO") {
                ImageProcessingEngine.createCompressedBase64Preview(context, previewUri)?.take(480_000)
            } else {
                null
            }

            val docRef = db.collection("users").document(activeUid).collection("backups").document()
            docPath = docRef.path

            val safeTitle = media.title.trim().ifEmpty { "LumaCam_Capture" }.take(120)
            val safeMediaType = if (media.mediaType in setOf("PHOTO", "VIDEO", "RAW_DNG")) media.mediaType else "PHOTO"
            val safeMode = if (media.captureMode in setOf("PHOTO", "NIGHT_SIGHT", "RAW_PRO", "VIDEO")) {
                media.captureMode
            } else {
                "PHOTO"
            }

            val payload = mapOf(
                "userId" to activeUid,
                "title" to safeTitle,
                "mediaType" to safeMediaType,
                "captureMode" to safeMode,
                "filterName" to media.filterName.trim().ifEmpty { "Natural" }.take(40),
                "resolutionLabel" to media.resolutionLabel.trim().ifEmpty { "HD" }.take(32),
                "fileSizeBytes" to media.fileSizeBytes.coerceIn(0L, 2_000_000_000L),
                "hasRawDng" to (!media.dngUri.isNullOrBlank()),
                "aiEnhanced" to media.aiEnhanced,
                "aiSummary" to media.aiSummary?.trim()?.take(600),
                "cameraTelemetry" to media.cameraTelemetry.trim().take(200),
                "previewBase64" to previewB64,
                "localUri" to media.localUri.take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            try {
                db.collection("users").document(activeUid).update(
                    mapOf(
                        "backupCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: Exception) {
                Log.w(TAG, "Backup saved, profile count increment skipped", e)
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBackupAiEnhancement(
        context: Context,
        backupId: String,
        enhancedUri: Uri,
        aiSummary: String,
        filterName: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        var docPath = "users/${uid ?: "unauthenticated"}/backups/$backupId"
        return try {
            val activeUid = requireUserId()
            require(backupId.isNotBlank()) { "Backup ID required" }
            val docRef = db.collection("users").document(activeUid).collection("backups").document(backupId)
            docPath = docRef.path
            val previewB64 = ImageProcessingEngine.createCompressedBase64Preview(context, enhancedUri)?.take(480_000)
            val payload = mapOf(
                "aiEnhanced" to true,
                "aiSummary" to aiSummary.trim().take(600),
                "filterName" to filterName.trim().ifEmpty { "Natural" }.take(40),
                "previewBase64" to previewB64,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBackup(backupId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        var docPath = "users/${uid ?: "unauthenticated"}/backups/$backupId"
        return try {
            val activeUid = requireUserId()
            require(backupId.isNotBlank()) { "Backup ID required" }
            val docRef = db.collection("users").document(activeUid).collection("backups").document(backupId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
