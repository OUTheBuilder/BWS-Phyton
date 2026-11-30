package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.SupabaseConfiguration
import ph.barangaywatersystem.network.SupabaseReadingCorrectionApi
import ph.barangaywatersystem.network.SupabasePendingReadingCorrection
import ph.barangaywatersystem.network.ReviewSupabaseReadingCorrectionRequest

@Composable
fun SupabaseReadingCorrectionPanel(associationId:String,accessToken:String) {
    val scope=rememberCoroutineScope()
    val api=remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseReadingCorrectionApi::class.java) }
    var corrections by remember { mutableStateOf<List<SupabasePendingReadingCorrection>>(emptyList()) }
    var status by remember { mutableStateOf("Refresh to load pending reading corrections.") }
    var busy by remember { mutableStateOf(false) }
    val anon=SupabaseConfiguration.anonKey
    val bearer="Bearer $accessToken"

    fun refresh() {
        scope.launch {
            busy=true
            try {
                corrections=api.pendingCorrections(anon,bearer,associationFilter="eq.$associationId")
                status="Loaded ${corrections.size} pending correction requests."
            } catch (_:Exception) { status="Correction queue unavailable. Requires meter.reading.correct.approve permission." }
            finally { busy=false }
        }
    }

    Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()) {
        Text("Meter-reading correction approvals",style=MaterialTheme.typography.titleLarge)
        Button(enabled=!busy,onClick={refresh()}) { Text(if(busy) "Loading…" else "Refresh correction queue") }
        Text(status,style=MaterialTheme.typography.bodySmall)
        LazyColumn(modifier=Modifier.height(300.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(corrections,key={it.correction_id}) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("${item.account_number} · ${item.consumer_name}",style=MaterialTheme.typography.titleSmall)
                        Text("Period: ${item.period_code} · Reader: ${item.requested_by_name}")
                        Text("Old reading: ${item.old_value} · Proposed: ${item.new_value}")
                        Text("Edit number: ${item.edit_number} · Requested: ${item.requested_at}")
                        Text("Reason: ${item.reason}")
                        Button(enabled=!busy,onClick={
                            scope.launch {
                                busy=true
                                try {
                                    api.review(anon,bearer,ReviewSupabaseReadingCorrectionRequest(item.correction_id,true,"Approved by authorized association staff"))
                                    status="Correction approved and applied."
                                    refresh()
                                } catch (_:Exception) { status="Approval failed. The original reader cannot approve their own correction; the reading may also have changed." }
                                finally { busy=false }
                            }
                        }) { Text("Approve correction") }
                        OutlinedButton(enabled=!busy,onClick={
                            scope.launch {
                                busy=true
                                try {
                                    api.review(anon,bearer,ReviewSupabaseReadingCorrectionRequest(item.correction_id,false,"Rejected by authorized association staff"))
                                    status="Correction rejected."
                                    refresh()
                                } catch (_:Exception) { status="Rejection failed. Confirm meter.reading.correct.approve permission." }
                                finally { busy=false }
                            }
                        }) { Text("Reject correction") }
                    }
                }
            }
        }
    }
}
