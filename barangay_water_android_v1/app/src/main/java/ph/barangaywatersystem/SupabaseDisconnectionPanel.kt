package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    var pendingExecution by remember { mutableStateOf<SupabaseDisconnectionRequest?>(null) }
    var pendingResult by remember { mutableStateOf<String?>(null) }
    val anon=SupabaseConfiguration.anonKey
    val bearer="Bearer $accessToken"

    suspend fun reloadQueue() {
        try {
            requests=api.listQueue(anon,bearer,associationFilter="eq.$associationId")
            status="Loaded ${requests.size} disconnection requests."
        } catch (_:Exception) {
            status="Queue unavailable. Your account may not have disconnection permissions."
        }
    }

    fun refresh() {
        scope.launch {
            busy=true
            try { reloadQueue() } finally { busy=false }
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
                                            try { api.review(anon,bearer,ReviewSupabaseDisconnectionRequest(item.id,true,"Approved by authorized association staff"));status="Disconnection approved for field execution.";reloadQueue() }
                                            catch(_:Exception){status="Approval failed. Requester cannot approve their own request."}
                                            finally{busy=false}
                                        }
                                    },
                                    onSecondary={
                                        scope.launch {
                                            busy=true
                                            try { api.review(anon,bearer,ReviewSupabaseDisconnectionRequest(item.id,false,"Rejected by authorized association staff"));status="Request rejected.";reloadQueue() }
                                            catch(_:Exception){status="Rejection failed. Confirm disconnection.approve permission."}
                                            finally{busy=false}
                                        }
                                    }
                                )
                            }
                            "approved" -> {
                                Button(enabled=!busy,onClick={
                                    pendingExecution=item
                                    pendingResult="disconnected"
                                }) { Text("Record disconnected") }
                                OutlinedButton(enabled=!busy,onClick={
                                    pendingExecution=item
                                    pendingResult="unable_to_disconnect"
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

    val selectedRequest=pendingExecution
    val selectedResult=pendingResult
    if(selectedRequest!=null && selectedResult!=null) {
        val isDisconnect=selectedResult=="disconnected"
        AlertDialog(
            onDismissRequest={ if(!busy){pendingExecution=null;pendingResult=null} },
            title={Text(if(isDisconnect) "Confirm physical disconnection" else "Confirm unsuccessful attempt")},
            text={Text(if(isDisconnect)
                "Confirm that the meter was physically disconnected for ${selectedRequest.consumer_name} (${selectedRequest.account_number}). This will create an auditable field-execution record."
            else
                "Confirm that the field attempt for ${selectedRequest.consumer_name} (${selectedRequest.account_number}) did not result in a disconnection.")},
            confirmButton={
                TextButton(enabled=!busy,onClick={
                    scope.launch {
                        busy=true
                        try {
                            val note=if(isDisconnect) "Physical meter disconnection completed" else "Field execution attempted but not completed"
                            api.recordExecution(anon,bearer,ExecuteSupabaseDisconnectionRequest(selectedRequest.id,selectedResult,note))
                            status=if(isDisconnect) "Physical disconnection recorded with your account and timestamp." else "Unable-to-disconnect result recorded."
                            pendingExecution=null
                            pendingResult=null
                            reloadQueue()
                        } catch(_:Exception) {
                            status="Could not record field result. Confirm disconnection.execute permission and refresh the queue."
                        } finally { busy=false }
                    }
                }) { Text(if(isDisconnect) "Confirm disconnection" else "Confirm attempt") }
            },
            dismissButton={
                TextButton(enabled=!busy,onClick={pendingExecution=null;pendingResult=null}) { Text("Cancel") }
            }
        )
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
