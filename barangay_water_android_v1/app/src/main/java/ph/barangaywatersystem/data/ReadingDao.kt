package ph.barangaywatersystem.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(reading: ReadingEntity)

    @Query("SELECT * FROM reading_outbox ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ReadingEntity>>

    @Query("SELECT * FROM reading_outbox WHERE associationId = :associationId AND deviceId = :deviceId AND syncStatus IN ('PENDING_SYNC','RETRY','WAITING_DEVICE_APPROVAL') ORDER BY createdAt LIMIT 100")
    suspend fun pendingBatch(associationId: String, deviceId: String): List<ReadingEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM reading_outbox WHERE associationId = :associationId AND consumerId = :consumerId AND billingPeriodId = :periodId)")
    suspend fun hasReadingForPeriod(associationId: String, consumerId: String, periodId: String): Boolean

    @Query("UPDATE reading_outbox SET syncStatus=:status,serverReadingId=:serverId,lastError=:error WHERE clientSubmissionId=:id")
    suspend fun updateSync(id: String, status: String, serverId: String?, error: String?)

    @Query("UPDATE reading_outbox SET syncStatus=:status,lastError=:error WHERE clientSubmissionId=:id")
    suspend fun updateSyncStatus(id: String, status: String, error: String?)

    @Query("UPDATE reading_outbox SET currentReading=:currentReading,initialCurrentReading=:initialCurrentReading,localEditsJson=:localEditsJson WHERE clientSubmissionId=:id")
    suspend fun updateLocalCorrection(
        id: String,
        currentReading: String,
        initialCurrentReading: String,
        localEditsJson: String
    )
}
