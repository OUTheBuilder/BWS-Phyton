package ph.barangaywatersystem.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao interface ReadingDao {
 @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun insert(reading:ReadingEntity)
 @Query("SELECT * FROM reading_outbox ORDER BY createdAt DESC") fun observeAll():Flow<List<ReadingEntity>>
 @Query("SELECT * FROM reading_outbox WHERE syncStatus IN ('PENDING_SYNC','RETRY') ORDER BY createdAt LIMIT 100") suspend fun pendingBatch():List<ReadingEntity>
 @Query("UPDATE reading_outbox SET syncStatus=:status,serverReadingId=:serverId,lastError=:error WHERE clientSubmissionId=:id") suspend fun updateSync(id:String,status:String,serverId:String?,error:String?)
}
