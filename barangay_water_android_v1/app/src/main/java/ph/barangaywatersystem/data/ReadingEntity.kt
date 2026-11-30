package ph.barangaywatersystem.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reading_outbox")
data class ReadingEntity(
    @PrimaryKey val clientSubmissionId: String,
    val consumerId: String,
    val accountNumber: String,
    val consumerName: String,
    val billingPeriodId: String,
    val previousReading: String,
    val currentReading: String,
    val deviceCapturedAt: String,
    val deviceKey: String,
    val deviceName: String,
    val readerUsername: String = "",
    val associationId: String = "",
    val deviceId: String? = null,
    val initialCurrentReading: String? = null,
    val localEditsJson: String = "[]",
    val comment: String? = null,
    val meterPhotoBase64: String? = null,
    val meterPhotoContentType: String? = null,
    val syncStatus: String = "PENDING_SYNC",
    val serverReadingId: String? = null,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
