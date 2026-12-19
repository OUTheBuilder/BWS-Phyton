package ph.barangaywatersystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.BillingPeriodRecord
import ph.barangaywatersystem.network.SupabaseBillingManagementApi
import ph.barangaywatersystem.network.SupabaseReadingQueryApi
import ph.barangaywatersystem.network.SaveRatePlanRequest
import ph.barangaywatersystem.network.SaveBillingSettingsRequest
import ph.barangaywatersystem.network.SaveBillDueDaysRequest
import ph.barangaywatersystem.network.GenerateBillsRequest
import ph.barangaywatersystem.network.SupabaseConfiguration

@Composable
fun SupabaseBillingAdminPanel(associationId: String, accessToken: String, associationName: String = "Water Association") {
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseBillingManagementApi::class.java) }
    val readingApi = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseReadingQueryApi::class.java) }
    val anon = SupabaseConfiguration.anonKey
    val bearer = "Bearer $accessToken"
    var periods by remember { mutableStateOf<List<BillingPeriodRecord>>(emptyList()) }
    var selectedPeriod by remember { mutableStateOf("") }
    var ratePlans by remember { mutableStateOf(emptyList<ph.barangaywatersystem.network.SupabaseRatePlan>()) }
    var overdue by remember { mutableStateOf(emptyList<ph.barangaywatersystem.network.SupabaseOverdueBill>()) }
    var rateName by remember { mutableStateOf("Standard water rate") }
    var ratePerCubic by remember { mutableStateOf("") }
    var minimumCharge by remember { mutableStateOf("0") }
    var maintenanceFee by remember { mutableStateOf("0") }
    var graceDays by remember { mutableStateOf("0") }
    var penaltyType by remember { mutableStateOf("flat") }
    var penaltyValue by remember { mutableStateOf("0") }
    var billDueDays by remember { mutableStateOf("14") }
    var dueAt by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Refresh to load association billing data.") }
    var busy by remember { mutableStateOf(false) }
    var statementBusy by remember { mutableStateOf(false) }
    var statementStatus by remember { mutableStateOf("") }
    var statementLayout by remember { mutableIntStateOf(9) }
    var pendingBulkPdf by remember { mutableStateOf<ByteArray?>(null) }
    val context = LocalContext.current
    val bulkStatementLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bytes = pendingBulkPdf
        if (uri == null) {
            statementStatus = "Statement printing cancelled."
        } else if (bytes == null) {
            statementStatus = "No statement PDF is ready."
        } else {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Unable to open the selected save location.")
                statementStatus = "Long-bond statement PDF saved. Open it and print on 8.5 × 13 inch paper at actual size."
            } catch (_: Exception) {
                statementStatus = "Could not save the statement PDF. Try another location."
            } finally {
                pendingBulkPdf = null
            }
        }
    }

    fun refresh() {
        scope.launch {
            busy = true
            try {
                periods = readingApi.listBillingPeriods(anon, bearer, associationFilter = "eq.$associationId")
                if (selectedPeriod.isBlank()) selectedPeriod = periods.firstOrNull()?.id.orEmpty()
                ratePlans = api.listRatePlans(anon, bearer, associationFilter = "eq.$associationId")
                val settings = api.getBillingSettings(anon, bearer, associationFilter = "eq.$associationId").firstOrNull()
                if (settings != null) {
                    graceDays = settings.grace_period_days.toString()
                    penaltyType = settings.penalty_type
                    penaltyValue = settings.penalty_value
                    billDueDays = settings.bill_due_days_after_issue.toString()
                }
                overdue = api.overdueBills(anon, bearer, associationFilter = "eq.$associationId")
                status = "Loaded ${periods.size} billing periods, ${ratePlans.size} rate plans, and ${overdue.size} overdue accounts."
            } catch (_: Exception) {
                status = "Some billing data could not be loaded. Check billing.read, billing.manage, and payment.read permissions."
            } finally { busy = false }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Association billing administration", style = MaterialTheme.typography.titleLarge)
        Button(enabled = !busy, onClick = { refresh() }) { Text(if (busy) "Loading…" else "Refresh billing data") }
        Text(status, style = MaterialTheme.typography.bodySmall)

        Text("Rate plans", style = MaterialTheme.typography.titleMedium)
        ratePlans.forEach { plan ->
            Text("${plan.name} · v${plan.version} · ₱${plan.rate_per_cubic_meter}/m³ · Minimum ₱${plan.minimum_charge} · Maintenance ₱${plan.maintenance_fee}" +
                if (plan.is_active) " · ACTIVE" else "", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(rateName, { rateName = it }, label = { Text("Rate plan name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(ratePerCubic, { ratePerCubic = it }, label = { Text("Rate per cubic meter (PHP)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(minimumCharge, { minimumCharge = it }, label = { Text("Minimum charge (PHP)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(maintenanceFee, { maintenanceFee = it }, label = { Text("Maintenance fee (PHP)") }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(enabled = !busy && rateName.isNotBlank() && ratePerCubic.toBigDecimalOrNull()!=null &&
            minimumCharge.toBigDecimalOrNull()!=null && maintenanceFee.toBigDecimalOrNull()!=null,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        api.saveRatePlan(anon,bearer,SaveRatePlanRequest(associationId,rateName.trim(),ratePerCubic,minimumCharge,maintenanceFee))
                        status = "New rate plan saved. Existing bills keep their original rate snapshot."
                        refresh()
                    } catch (_: Exception) { status = "Rate plan was not saved. Confirm billing.rate.manage permission and non-negative amounts." }
                    finally { busy = false }
                }
            }) { Text("Save new rate plan version") }

        Text("Overdue rules", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(graceDays, { graceDays = it }, label = { Text("Grace period (days)") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { penaltyType = "flat" }) { Text(if (penaltyType=="flat") "✓ Flat PHP" else "Flat PHP") }
            OutlinedButton(onClick = { penaltyType = "percentage" }) { Text(if (penaltyType=="percentage") "✓ Percentage" else "Percentage") }
        }
        OutlinedTextField(penaltyValue, { penaltyValue = it }, label = { Text(if (penaltyType=="flat") "Penalty amount (PHP)" else "Penalty rate (%)") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && graceDays.toIntOrNull()!=null && graceDays.toIntOrNull()!!>=0 && penaltyValue.toBigDecimalOrNull()!=null,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        api.saveBillingSettings(anon,bearer,SaveBillingSettingsRequest(associationId,graceDays.toInt(),penaltyType,penaltyValue))
                        status = "Grace period and overdue penalty settings saved."
                    } catch (_: Exception) { status = "Could not save overdue settings. Confirm billing.settings.manage permission." }
                    finally { busy = false }
                }
            }) { Text("Save overdue rules") }

        Text("Automatic bill due date", style = MaterialTheme.typography.titleMedium)
        Text("When the final valid meter reading is synced, the system issues bills automatically. Choose how many days consumers have to pay.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(billDueDays, { billDueDays = it.filter(Char::isDigit).take(2) },
            label = { Text("Days after bill issue (1–90)") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && billDueDays.toIntOrNull()?.let { it in 1..90 } == true,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        api.saveBillDueDays(anon,bearer,SaveBillDueDaysRequest(associationId,billDueDays.toInt()))
                        status = "Automatic bill due date saved: $billDueDays days after issuance."
                    } catch (_: Exception) {
                        status = "Could not save automatic bill due date. Confirm billing.settings.manage permission and a valid value from 1 to 90."
                    } finally { busy = false }
                }
            }) { Text("Save automatic bill due date") }

        Text("Generate bills", style = MaterialTheme.typography.titleMedium)
        periods.forEach { period ->
            OutlinedButton(enabled = !busy, onClick = { selectedPeriod = period.id }) {
                Text((if (selectedPeriod==period.id) "✓ " else "") + "${period.period_code} · ${period.status}")
            }
        }
        OutlinedTextField(dueAt, { dueAt = it }, label = { Text("Due date/time (ISO 8601, e.g. 2026-12-15T23:59:00+08:00)") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && selectedPeriod.isNotBlank() && dueAt.contains("T"),
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        val result = api.generateBills(anon,bearer,GenerateBillsRequest(associationId,selectedPeriod,dueAt.trim()))
                        status = "Bill generation complete: ${result["bills_created"] ?: "result returned"}. Review consumer balances before distribution."
                    } catch (_: Exception) { status = "Bills were not generated. Confirm every active consumer has a synced reading, no pending corrections, an active rate plan, and billing.manage permission." }
                    finally { busy = false }
                }
            }) { Text("Generate bills for selected period") }

        Text("Bulk consumer statements", style = MaterialTheme.typography.titleMedium)
        Text("Prepare the selected billing period for long-bond paper (8.5 × 13 inches). Each page contains 9 or 12 consumer statements.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !statementBusy, onClick = { statementLayout = 9 }) {
                Text(if (statementLayout == 9) "✓ 9 per sheet" else "9 per sheet")
            }
            OutlinedButton(enabled = !statementBusy, onClick = { statementLayout = 12 }) {
                Text(if (statementLayout == 12) "✓ 12 per sheet" else "12 per sheet")
            }
        }
        Button(
            enabled = !statementBusy && selectedPeriod.isNotBlank(),
            onClick = {
                scope.launch {
                    statementBusy = true
                    statementStatus = "Loading issued bills for the selected period…"
                    try {
                        val bills = api.listBulkStatementBills(
                            anon, bearer,
                            associationFilter = "eq.$associationId",
                            periodFilter = "eq.$selectedPeriod"
                        )
                        if (bills.isEmpty()) {
                            statementStatus = "No issued bills were found for this period."
                        } else {
                            pendingBulkPdf = BulkStatementPdf.render(
                                associationName, periods.firstOrNull { it.id == selectedPeriod }?.period_code.orEmpty(),
                                bills, statementLayout
                            )
                            val periodName = periods.firstOrNull { it.id == selectedPeriod }?.period_code ?: "period"
                            bulkStatementLauncher.launch("BWS-Bulk-Statements-$periodName-$statementLayout-up.pdf")
                            statementStatus = "Prepared ${bills.size} consumer statements."
                        }
                    } catch (_: Exception) {
                        statementStatus = "Could not prepare statements. Check billing.read, consumer.read, and payment.read permissions."
                    } finally {
                        statementBusy = false
                    }
                }
            }
        ) { Text(if (statementBusy) "Preparing…" else "Prepare bulk statement PDF") }
        if (statementStatus.isNotBlank()) Text(statementStatus, style = MaterialTheme.typography.bodySmall)

        Text("Overdue accounts", style = MaterialTheme.typography.titleMedium)
        if (overdue.isEmpty()) Text("No overdue accounts returned, or this account lacks payment.read/billing.manage.")
        overdue.forEach { bill ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${bill.account_number} · ${bill.consumer_name}", style = MaterialTheme.typography.titleSmall)
                    Text("Due ${bill.due_at} · ${bill.calendar_days_overdue} calendar days overdue")
                    Text("Bill ₱${bill.total_amount} · Existing penalty ₱${bill.penalty_total}")
                }
            }
        }
    }
}
