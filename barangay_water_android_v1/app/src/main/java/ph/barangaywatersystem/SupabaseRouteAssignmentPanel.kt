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
    var selectedRoute by remember { mutableStateOf<List<String>>(emptyList()) }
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
        Text("${selectedRoute.size} consumers selected. Tap them in your preferred reading order; use arrows to adjust the order.",style=MaterialTheme.typography.bodySmall)
        selectedRoute.forEachIndexed { index, id ->
            val selected = consumers.firstOrNull { it.id == id }
            if (selected != null) {
                Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("${index+1}. ${selected.account_number} · ${selected.first_name} ${selected.last_name}",modifier=Modifier.weight(1f))
                    OutlinedButton(enabled=index>0,onClick={
                        val next=selectedRoute.toMutableList()
                        val swap=next[index-1];next[index-1]=next[index];next[index]=swap
                        selectedRoute=next
                    }) { Text("↑") }
                    OutlinedButton(enabled=index<selectedRoute.lastIndex,onClick={
                        val next=selectedRoute.toMutableList()
                        val swap=next[index+1];next[index+1]=next[index];next[index]=swap
                        selectedRoute=next
                    }) { Text("↓") }
                }
            }
        }
        LazyColumn(modifier=Modifier.height(300.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            items(filtered,key={it.id}) { consumer ->
                Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Checkbox(checked=consumer.id in selectedRoute,onCheckedChange={checked->
                        selectedRoute=if(checked) selectedRoute+consumer.id else selectedRoute-consumer.id
                    })
                    Column(Modifier.padding(top=10.dp)) {
                        Text("${consumer.account_number} · ${consumer.first_name} ${consumer.last_name}")
                    }
                }
            }
        }
        Button(enabled=!busy && selectedReader.isNotBlank() && selectedRoute.isNotEmpty(),onClick={
            scope.launch {
                busy=true
                try {
                    val count=api.assignRoute(anon,bearer,AssignReaderRouteRequest(associationId,selectedReader,selectedRoute))
                    status="Assigned ${count} consumers to the selected reader. Their outstanding list will follow this route order."
                } catch(_:Exception) { status="Route assignment failed. Confirm reading.assignment.manage permission and selected reader membership." }
                finally { busy=false }
            }
        }) { Text("Save reader route") }
    }
}
