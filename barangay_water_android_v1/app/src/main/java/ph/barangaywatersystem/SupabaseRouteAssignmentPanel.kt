package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.SupabaseConfiguration
import ph.barangaywatersystem.network.SupabaseReadingManagementApi
import ph.barangaywatersystem.network.SupabaseRouteStaff
import ph.barangaywatersystem.network.SupabaseRouteConsumer
import ph.barangaywatersystem.network.AssignReaderRouteRequest

@Composable
fun SupabaseRouteAssignmentPanel(associationId:String,accessToken:String) {
    val scope=rememberCoroutineScope()
    val api=remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseReadingManagementApi::class.java) }
    var staff by remember { mutableStateOf<List<SupabaseRouteStaff>>(emptyList()) }
    var consumers by remember { mutableStateOf<List<SupabaseRouteConsumer>>(emptyList()) }
    var selectedReader by remember { mutableStateOf("") }
    var selectedConsumers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var search by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Load staff and consumers to assign an ordered route.") }
    var busy by remember { mutableStateOf(false) }
    val anon=SupabaseConfiguration.anonKey
    val bearer="Bearer $accessToken"

    fun load() {
        scope.launch {
            busy=true
            try {
                staff=api.listRouteStaff(anon,bearer,associationFilter="eq.$associationId")
                consumers=api.listRouteConsumers(anon,bearer,associationFilter="eq.$associationId")
                if(selectedReader.isBlank()) selectedReader=staff.firstOrNull()?.id.orEmpty()
                status="Loaded ${staff.size} staff and ${consumers.size} active consumers."
            } catch(_:Exception) { status="Could not load route data. Requires staff.account.create and association consumer-read access." }
            finally { busy=false }
        }
    }
    val filtered=consumers.filter { search.isBlank() || it.account_number.contains(search,true) ||
        it.first_name.contains(search,true) || it.last_name.contains(search,true) }

    Column(verticalArrangement=Arrangement.spacedBy(7.dp),modifier=Modifier.fillMaxWidth()) {
        Text("Meter-reader route assignments",style=MaterialTheme.typography.titleLarge)
        OutlinedButton(enabled=!busy,onClick={load()}) { Text(if(busy) "Loading…" else "Load readers and consumers") }
        Text(status,style=MaterialTheme.typography.bodySmall)
        Text("Select meter reader",style=MaterialTheme.typography.titleMedium)
        staff.forEach { reader ->
            OutlinedButton(enabled=!busy,onClick={selectedReader=reader.id}) {
                Text((if(selectedReader==reader.id) "✓ " else "")+"${reader.first_name} ${reader.last_name} · ${reader.role.orEmpty()}")
            }
        }
        OutlinedTextField(search,{search=it},label={Text("Search consumers by account or name")},modifier=Modifier.fillMaxWidth())
        Text("${selectedConsumers.size} consumers selected. Selection order is account-number order.",style=MaterialTheme.typography.bodySmall)
        LazyColumn(modifier=Modifier.height(300.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            items(filtered,key={it.id}) { consumer ->
                Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Checkbox(checked=consumer.id in selectedConsumers,onCheckedChange={checked->
                        selectedConsumers=if(checked) selectedConsumers+consumer.id else selectedConsumers-consumer.id
                    })
                    Column(Modifier.padding(top=10.dp)) {
                        Text("${consumer.account_number} · ${consumer.first_name} ${consumer.last_name}")
                    }
                }
            }
        }
        Button(enabled=!busy && selectedReader.isNotBlank() && selectedConsumers.isNotEmpty(),onClick={
            scope.launch {
                busy=true
                try {
                    val ordered=consumers.filter { it.id in selectedConsumers }.sortedBy { it.account_number }.map { it.id }
                    val count=api.assignRoute(anon,bearer,AssignReaderRouteRequest(associationId,selectedReader,ordered))
                    status="Assigned ${count} consumers to the selected reader. Their outstanding list will follow this route order."
                } catch(_:Exception) { status="Route assignment failed. Confirm reading.assignment.manage permission and selected reader membership." }
                finally { busy=false }
            }
        }) { Text("Save reader route") }
    }
}
