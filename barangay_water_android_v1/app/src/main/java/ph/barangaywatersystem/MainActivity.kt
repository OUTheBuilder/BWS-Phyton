package ph.barangaywatersystem

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.data.AppDatabase
import ph.barangaywatersystem.data.ReadingDao
import ph.barangaywatersystem.data.ReadingEntity
import ph.barangaywatersystem.sync.SyncWorker
import java.time.OffsetDateTime
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).readingDao()
        setContent { MaterialTheme { MeterReaderLocalScreen(dao, onQueueSync = { SyncWorker.enqueue(this) }) } }
    }
}

@Composable
private fun MeterReaderLocalScreen(dao: ReadingDao, onQueueSync: () -> Unit) {
    var account by remember { mutableStateOf("") }
    var consumerId by remember { mutableStateOf("") }
    var periodId by remember { mutableStateOf("") }
    var previous by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Local-only test mode. Use test records only; sync and login are not connected.") }
    val scope = rememberCoroutineScope()
    val readings by dao.observeAll().collectAsState(initial = emptyList())

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Barangay Water System", style = MaterialTheme.typography.headlineSmall)
        Text("Meter Reader · Local test", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(account, { account = it }, label = { Text("Test account number") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(consumerId, { consumerId = it }, label = { Text("Consumer ID") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(periodId, { periodId = it }, label = { Text("Billing period ID") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(previous, { previous = it }, label = { Text("Previous reading") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(current, { current = it }, label = { Text("Present reading") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val prev = previous.toBigDecimalOrNull()
                val curr = current.toBigDecimalOrNull()
                if (account.isBlank() || consumerId.isBlank() || periodId.isBlank() || prev == null || curr == null || prev < java.math.BigDecimal.ZERO || curr < prev) {
                    message = "Enter all IDs and valid non-negative readings. Present reading must not be less than previous reading."
                } else {
                    val row = ReadingEntity(
                        clientSubmissionId = UUID.randomUUID().toString(),
                        consumerId = consumerId.trim(), accountNumber = account.trim(), consumerName = "",
                        billingPeriodId = periodId.trim(), previousReading = prev.toPlainString(), currentReading = curr.toPlainString(),
                        deviceCapturedAt = OffsetDateTime.now().toString(), deviceKey = "not-enrolled",
                        deviceName = "Android test device"
                    )
                    scope.launch {
                        try {
                            if (dao.hasReadingForPeriod(row.consumerId, row.billingPeriodId)) {
                                message = "A local reading already exists for this consumer and billing period. Review the saved record instead of creating a duplicate."
                            } else {
                                dao.insert(row)
                                message = "Saved on this phone. This test record has not been sent to the server."
                                account = ""; consumerId = ""; periodId = ""; previous = ""; current = ""
                            }
                        } catch (e: Exception) {
                            message = "Could not save locally: ${e.message ?: "database error"}"
                        }
                    }
                }
            }) { Text("Save locally") }
            OutlinedButton(onClick = {
                onQueueSync()
                message = "Sync is not configured yet. Your local test readings remain saved on this phone and have not been uploaded."
            }) { Text("Queue sync") }
        }
        Text(message, style = MaterialTheme.typography.bodySmall)
        Text("Saved local test readings (${readings.size})", style = MaterialTheme.typography.titleMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(readings) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${item.accountNumber} · ${item.previousReading} → ${item.currentReading}")
                        Text("Period: ${item.billingPeriodId} · ${item.syncStatus}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
