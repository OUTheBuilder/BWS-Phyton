package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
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
import ph.barangaywatersystem.network.SupabaseDisconnectionApi
import ph.barangaywatersystem.network.SupabaseDisconnectionRequest
import ph.barangaywatersystem.network.ReviewSupabaseDisconnectionRequest
import ph.barangaywatersystem.network.ExecuteSupabaseDisconnectionRequest

@Composable
fun SupabaseDisconnectionPanel(associationId: String, accessToken: String) {
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseDisconnectionApi::class.java) }
    var requests by remember { mutableStateOf<List<SupabaseDisconnectionRequest>>(emptyList()) }
    var status by remember { mutableStateOf("Refresh to load disconnection requests.") }
    var busy by remember { mutableStateOf(false) }
    val anon=SupabaseConfiguration.anonKey
    val bearer="Bearer $accessToken"

    fun refresh() {
        scope.launch {
            busy=true
            try {
                requests=api.listQueue(anon,bearer,associationFilter="eq.$associationId")
                status="Loaded ${requests.size} disconnection requests."
            } catch (_:Exception) {
                status="Queue unavailable. Your account may not have disconnection permissions."
            } finally { busy=false }
        }
    }

    Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()) {
        Text("Disconnection approval and field execution",style=MaterialTheme.typography.titleLarge)
        Button(enabled=!busy,onClick={refresh()}) { Text(if(busy) "Loading…" else "Refresh disconnection queue") }
        Text(status,style=MaterialTheme.typography.bodySmall)
        LazyColumn(modifier=Modifier.height(320.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(requests,key={it.id}) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("${item.account_number} · ${item.consumer_name}",style=MaterialTheme.typography.titleSmall)
                        Text("Reason: ${item.reason}")
                        Text("Requested: ${item.requested_at} · Status: ${item.status}")
                        when(item.status) {
                            "pending" -> {
                                RowActions(
                                    enabled=!busy,
                                    primary="Approve",
                                    secondary="Reject",
                                    onPrimary={
                                        scope.launch {
                                            busy=true
                                            try { api.review(anon,bearer,ReviewSupabaseDisconnectionRequest(item.id,true,"Approved by authorized association staff"));status="Disconnection approved for field execution.";refresh() }
                                            catch(_:Exception){status="Approval failed. Requester cannot approve their own request."}
                                            finally{busy=false}
                                        }
                                    },
                                    onSecondary={
                                        scope.launch {
                                            busy=true
                                            try { api.review(anon,bearer,ReviewSupabaseDisconnectionRequest(item.id,false,"Rejected by authorized association staff"));status="Request rejected.";refresh() }
                                            catch(_:Exception){status="Rejection failed. Confirm disconnection.approve permission."}
                                            finally{busy=false}
                                        }
                                    }
                                )
                            }
                            "approved" -> {
                                Button(enabled=!busy,onClick={
                                    scope.launch {
                                        busy=true
                                        try { api.recordExecution(anon,bearer,ExecuteSupabaseDisconnectionRequest(item.id,"disconnected","Physical meter disconnection completed"));status="Physical disconnection recorded with your account and timestamp.";refresh() }
                                        catch(_:Exception){status="Could not record execution. Confirm disconnection.execute permission."}
                                        finally{busy=false}
                                    }
                                }) { Text("Record disconnected") }
                                OutlinedButton(enabled=!busy,onClick={
                                    scope.launch {
                                        busy=true
                                        try { api.recordExecution(anon,bearer,ExecuteSupabaseDisconnectionRequest(item.id,"unable_to_disconnect","Field execution attempted but not completed"));status="Unable-to-disconnect result recorded.";refresh() }
                                        catch(_:Exception){status="Could not record field result."}
                                        finally{busy=false}
                                    }
                                }) { Text("Unable to disconnect") }
                            }
                            else -> {
                                Text("Review: ${item.review_note.orEmpty()} · Execution: ${item.execution_result.orEmpty()} · ${item.executed_at.orEmpty()}",style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowActions(
    enabled:Boolean,primary:String,secondary:String,onPrimary:()->Unit,onSecondary:()->Unit
) {
    androidx.compose.foundation.layout.Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Button(enabled=enabled,onClick=onPrimary){Text(primary)}
        OutlinedButton(enabled=enabled,onClick=onSecondary){Text(secondary)}
    }
}
