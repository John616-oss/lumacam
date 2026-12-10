package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "captured_media")
data class CapturedMediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ownerUserId: String,
    val title: String,
    val localUri: String,
    val dngUri: String? = null,
    val enhancedUri: String? = null,
    val mediaType: String,       // PHOTO, VIDEO, RAW_DNG
    val captureMode: String,     // PHOTO, NIGHT_SIGHT, RAW_PRO, VIDEO
    val filterId: String,
    val filterName: String,
    val resolutionLabel: String,
    val fileSizeBytes: Long,
    val cameraTelemetry: String,
    val aiEnhanced: Boolean = false,
    val aiSummary: String? = null,
    val cloudBackupId: String? = null,
    val cloudSynced: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface CapturedMediaDao {
    @Query("SELECT * FROM captured_media ORDER BY createdAtMillis DESC")
    fun observeAllLocal(): Flow<List<CapturedMediaEntity>>

    @Query("SELECT * FROM captured_media WHERE ownerUserId = :userId ORDER BY createdAtMillis DESC")
    fun observeAllForUser(userId: String): Flow<List<CapturedMediaEntity>>

    @Query("SELECT * FROM captured_media WHERE id = :mediaId LIMIT 1")
    suspend fun getById(mediaId: Long): CapturedMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CapturedMediaEntity): Long

    @Query(
        "UPDATE captured_media SET enhancedUri = :enhancedUri, aiEnhanced = 1, aiSummary = :aiSummary WHERE id = :mediaId"
    )
    suspend fun updateAiEnhanced(mediaId: Long, enhancedUri: String, aiSummary: String)

    @Query(
        "UPDATE captured_media SET cloudBackupId = :backupId, cloudSynced = 1 WHERE id = :mediaId"
    )
    suspend fun markCloudSynced(mediaId: Long, backupId: String)

    @Query("DELETE FROM captured_media WHERE id = :mediaId")
    suspend fun deleteById(mediaId: Long)
}

@Database(entities = [CapturedMediaEntity::class], version = 1, exportSchema = false)
abstract class LumaCamDatabase : RoomDatabase() {
    abstract fun capturedMediaDao(): CapturedMediaDao

    companion object {
        @Volatile
        private var INSTANCE: LumaCamDatabase? = null

        fun getInstance(context: Context): LumaCamDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LumaCamDatabase::class.java,
                    "lumacam_local_index.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
