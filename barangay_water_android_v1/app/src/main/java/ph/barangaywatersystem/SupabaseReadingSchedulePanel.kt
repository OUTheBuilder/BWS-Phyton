package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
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
import ph.barangaywatersystem.network.SaveReadingScheduleRequest
import ph.barangaywatersystem.network.SupabaseReadingSchedule

@Composable
fun SupabaseReadingSchedulePanel(associationId:String,accessToken:String) {
    val scope=rememberCoroutineScope()
    val api=remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseReadingManagementApi::class.java) }
    var schedules by remember { mutableStateOf<List<SupabaseReadingSchedule>>(emptyList()) }
    var name by remember { mutableStateOf("Monthly meter reading") }
    var startsOn by remember { mutableStateOf("") }
    var day by remember { mutableStateOf("1") }
    var interval by remember { mutableStateOf("30") }
    var mode by remember { mutableStateOf("monthly") }
    var status by remember { mutableStateOf("Configure the association's meter-reading schedule.") }
    var busy by remember { mutableStateOf(false) }
    val anon=SupabaseConfiguration.anonKey
    val bearer="Bearer $accessToken"

    fun refresh() {
        scope.launch {
            busy=true
            try {
                schedules=api.listSchedules(anon,bearer,associationFilter="eq.$associationId")
                status="Loaded ${schedules.size} schedule records."
            } catch(_:Exception) { status="Could not load schedules. Requires association membership." }
            finally { busy=false }
        }
    }

    Column(verticalArrangement=Arrangement.spacedBy(7.dp),modifier=Modifier.fillMaxWidth()) {
        Text("Meter-reading schedule",style=MaterialTheme.typography.titleLarge)
        OutlinedTextField(name,{name=it},label={Text("Schedule name")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(startsOn,{startsOn=it},label={Text("Start date (YYYY-MM-DD)")},modifier=Modifier.fillMaxWidth())
        androidx.compose.foundation.layout.Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={mode="monthly"}) { Text(if(mode=="monthly") "✓ Monthly" else "Monthly") }
            OutlinedButton(onClick={mode="interval"}) { Text(if(mode=="interval") "✓ Every N days" else "Every N days") }
        }
        if(mode=="monthly") OutlinedTextField(day,{day=it},label={Text("Day of month (1–31)")},modifier=Modifier.fillMaxWidth())
        else OutlinedTextField(interval,{interval=it},label={Text("Interval days (1–366)")},modifier=Modifier.fillMaxWidth())
        Button(enabled=!busy && name.isNotBlank() && startsOn.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
            (if(mode=="monthly") day.toIntOrNull()?.let { it in 1..31 } == true else interval.toIntOrNull()?.let { it in 1..366 } == true),
            onClick={
                scope.launch {
                    busy=true
                    try {
                        api.saveSchedule(anon,bearer,SaveReadingScheduleRequest(
                            associationId,name.trim(),if(mode=="monthly") day.toInt() else null,
                            if(mode=="interval") interval.toInt() else null,startsOn))
                        status="New reading schedule saved. The previous active schedule is replaced."
                        refresh()
                    } catch(_:Exception) { status="Could not save schedule. Confirm reading.schedule.manage permission and valid date." }
                    finally { busy=false }
                }
            }) { Text("Save association schedule") }
        OutlinedButton(enabled=!busy,onClick={refresh()}) { Text("Refresh schedules") }
        Text(status,style=MaterialTheme.typography.bodySmall)
        schedules.forEach { item ->
            Text("${item.schedule_name} · ${if(item.day_of_month!=null) "Day ${item.day_of_month} monthly" else "Every ${item.interval_days} days"} · Starts ${item.starts_on}" +
                if(item.is_active) " · ACTIVE" else "",style=MaterialTheme.typography.bodySmall)
        }
    }
}
