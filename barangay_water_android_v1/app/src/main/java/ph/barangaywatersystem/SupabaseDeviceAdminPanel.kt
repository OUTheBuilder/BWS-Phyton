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
import ph.barangaywatersystem.network.SupabaseDeviceEnrollmentApi
import ph.barangaywatersystem.network.ReviewReadingDeviceRequest
import ph.barangaywatersystem.network.SupabaseReaderDevice

@Composable
fun SupabaseDeviceAdminPanel(associationId: String, accessToken: String) {
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseDeviceEnrollmentApi::class.java) }
    var devices by remember { mutableStateOf<List<SupabaseReaderDevice>>(emptyList()) }
    var status by remember { mutableStateOf("Refresh to view reader device approval requests.") }
    var busy by remember { mutableStateOf(false) }
    val anon = SupabaseConfiguration.anonKey
    val bearer = "Bearer $accessToken"

    fun refresh() {
        scope.launch {
            busy = true
            try {
                devices = api.listDevices(anon,bearer,associationFilter="eq.$associationId")
                status = "Loaded ${devices.size} devices. Approve only devices belonging to verified meter readers."
            } catch (_: Exception) {
                status = "Device queue unavailable. This screen requires reading.device.approve permission."
            } finally { busy = false }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Meter-reader device approvals", style = MaterialTheme.typography.titleLarge)
        Button(enabled = !busy, onClick = { refresh() }) { Text(if (busy) "Loading…" else "Refresh device queue") }
        Text(status, style = MaterialTheme.typography.bodySmall)
        LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(devices,key={it.id}) { device ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(device.device_name,style=MaterialTheme.typography.titleSmall)
                        Text("Reader: ${device.reader_name ?: device.user_id}")
                        Text("Status: ${device.status} · Registered: ${device.created_at}")
                        if (device.status=="pending") {
                            Button(enabled=!busy,onClick={
                                scope.launch {
                                    busy=true
                                    try {
                                        api.reviewDevice(anon,bearer,ReviewReadingDeviceRequest(device.id,true,"Approved by association administrator"))
                                        status="Device approved."
                                        refresh()
                                    } catch (_:Exception) { status="Approval failed. Confirm you are not the device owner and have permission." }
                                    finally { busy=false }
                                }
                            }) { Text("Approve device") }
                        } else if (device.status=="authorized") {
                            OutlinedButton(enabled=!busy,onClick={
                                scope.launch {
                                    busy=true
                                    try {
                                        api.reviewDevice(anon,bearer,ReviewReadingDeviceRequest(device.id,false,"Revoked by association administrator"))
                                        status="Device access revoked."
                                        refresh()
                                    } catch (_:Exception) { status="Could not revoke this device." }
                                    finally { busy=false }
                                }
                            }) { Text("Revoke device") }
                        }
                    }
                }
            }
        }
    }
}
