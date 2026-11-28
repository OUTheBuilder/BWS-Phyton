package ph.barangaywatersystem.sync
import android.content.Context
import androidx.work.*
import ph.barangaywatersystem.data.AppDatabase
import java.util.concurrent.TimeUnit
/** Retry scheduling scaffold. Authenticated API response handling is not wired yet. */
class SyncWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
 override suspend fun doWork():Result { val pending=AppDatabase.get(applicationContext).readingDao().pendingBatch(); return if(pending.isEmpty()) Result.success() else Result.retry() }
 companion object { fun enqueue(context:Context){ val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(); val request=OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build(); WorkManager.getInstance(context).enqueueUniqueWork("meter-reading-sync",ExistingWorkPolicy.KEEP,request) } }
}
