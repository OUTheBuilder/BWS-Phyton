package ph.barangaywatersystem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.SupabasePaymentOperationsApi
import ph.barangaywatersystem.network.SupabasePaymentSettingsApi
import ph.barangaywatersystem.network.RecordSupabaseCashPaymentRequest
import ph.barangaywatersystem.network.ReviewSupabaseElectronicPaymentRequest
import ph.barangaywatersystem.network.SaveSupabasePaymentSettingsRequest
import ph.barangaywatersystem.network.SupabaseConfiguration
import java.util.UUID

@Composable
fun SupabasePaymentStaffPanel(associationId: String, accessToken: String) {
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java) }
    val settingsApi = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentSettingsApi::class.java) }
    val anon = SupabaseConfiguration.anonKey
    val bearer = "Bearer $accessToken"
    var bills by remember { mutableStateOf(emptyList<ph.barangaywatersystem.network.SupabaseOutstandingBillRecord>()) }
    var pending by remember { mutableStateOf(emptyList<ph.barangaywatersystem.network.SupabasePendingPaymentRecord>()) }
    var gcash by remember { mutableStateOf("") }
    var maya by remember { mutableStateOf("") }
    var selectedBill by remember { mutableStateOf<ph.barangaywatersystem.network.SupabaseOutstandingBillRecord?>(null) }
    var cashAmount by remember { mutableStateOf("") }
    var cashNote by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Refresh to load payment records.") }
    var busy by remember { mutableStateOf(false) }
    var proofPreview by remember { mutableStateOf<Bitmap?>(null) }
    var proofStatus by remember { mutableStateOf("") }
    val storageApi = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(ph.barangaywatersystem.network.SupabaseStorageApi::class.java) }

    fun refresh() {
        scope.launch {
            busy = true
            try {
                bills = api.outstandingBills(anon,bearer,associationFilter="eq.$associationId")
                pending = api.pendingElectronicPayments(anon,bearer,associationFilter="eq.$associationId")
                val s = settingsApi.getSettings(anon,bearer,associationFilter="eq.$associationId").firstOrNull()
                gcash = s?.gcash_number.orEmpty(); maya = s?.maya_number.orEmpty()
                status = "Loaded ${bills.size} outstanding bills and ${pending.size} pending e-payments."
            } catch (_: Exception) { status = "Could not load payments. Check payment.read and association membership." }
            finally { busy = false }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Association payments", style = MaterialTheme.typography.titleLarge)
        Button(enabled=!busy,onClick={refresh()}) { Text(if(busy) "Loading…" else "Refresh payment records") }
        Text(status, style=MaterialTheme.typography.bodySmall)

        Text("GCash / Maya payment accounts", style=MaterialTheme.typography.titleMedium)
        OutlinedTextField(gcash,{gcash=it},label={Text("GCash number (optional)")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(maya,{maya=it},label={Text("Maya number (optional)")},modifier=Modifier.fillMaxWidth())
        OutlinedButton(enabled=!busy && (gcash.isNotBlank() || maya.isNotBlank()),onClick={
            scope.launch {
                busy=true
                try {
                    settingsApi.saveSettings(anon,bearer,SaveSupabasePaymentSettingsRequest(associationId,gcash.ifBlank{null},maya.ifBlank{null}))
                    status="Association payment account numbers saved."
                } catch (_:Exception) { status="Could not save. Confirm payment.settings.manage permission." }
                finally { busy=false }
            }
        }) { Text("Save payment account numbers") }

        Text("Record cash collected", style=MaterialTheme.typography.titleMedium)
        if (bills.isEmpty()) Text("No outstanding bills returned.")
        LazyColumn(modifier=Modifier.heightIn(max=220.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            items(bills,key={it.bill_id}) { bill ->
                OutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=!busy,onClick={selectedBill=bill}) {
                    Text((if(selectedBill?.bill_id==bill.bill_id) "✓ " else "")+"${bill.account_number} · ${bill.consumer_name} · balance ₱${bill.balance}")
                }
            }
        }
        selectedBill?.let { bill ->
            Text("Selected: ${bill.account_number} · ${bill.consumer_name}")
            OutlinedTextField(cashAmount,{cashAmount=it},label={Text("Cash received (PHP)")},modifier=Modifier.fillMaxWidth())
            OutlinedTextField(cashNote,{cashNote=it},label={Text("Note (optional)")},modifier=Modifier.fillMaxWidth())
            Button(enabled=!busy && (cashAmount.toBigDecimalOrNull()?.signum() ?: -1)>0,onClick={
                scope.launch {
                    busy=true
                    try {
                        api.recordCashPayment(anon,bearer,RecordSupabaseCashPaymentRequest(
                            associationId,bill.consumer_id,bill.bill_id,cashAmount,UUID.randomUUID().toString(),cashNote.ifBlank{null}))
                        status="Cash payment recorded under your staff account."
                        cashAmount="";cashNote="";selectedBill=null;refresh()
                    } catch (_:Exception) { status="Cash payment was not recorded. Confirm payment.cash.record permission and amount." }
                    finally { busy=false }
                }
            }) { Text("Record cash payment") }
        }

        Text("Pending GCash / Maya verification",style=MaterialTheme.typography.titleMedium)
        if(pending.isEmpty()) Text("No pending electronic payments.")
        pending.forEach { payment ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("${payment.account_number} · ${payment.consumer_name}",style=MaterialTheme.typography.titleSmall)
                    Text("₱${payment.amount} · ${payment.method} · Ref: ${payment.transaction_reference.orEmpty()}")
                    Text(if(payment.has_proof_image) "Private payment proof is available for authorized review." else "No proof image attached.",style=MaterialTheme.typography.bodySmall)
                    if (payment.has_proof_image && !payment.proof_reference.isNullOrBlank()) {
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                proofStatus = "Loading private proof…"
                                proofPreview = null
                                try {
                                    val path = payment.proof_reference.trim().removePrefix("/")
                                    require(path.startsWith(associationId + "/" + payment.consumer_id + "/")) {
                                        "Proof path does not match this association and consumer."
                                    }
                                    val bytes = storageApi.downloadPrivateObject(
                                        anon, bearer, "payment-proofs", path
                                    ).bytes()
                                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    require(decoded != null) { "The stored proof is not a supported image." }
                                    proofPreview = decoded
                                    proofStatus = "Private proof loaded for authorized review."
                                } catch (_: Exception) {
                                    proofStatus = "Unable to load proof. Confirm payment.read permission and that the private image exists."
                                } finally { busy = false }
                            }
                        }) { Text("View payment proof") }
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Button(enabled=!busy,onClick={
                            scope.launch {
                                busy=true
                                try {
                                    api.reviewElectronicPayment(anon,bearer,ReviewSupabaseElectronicPaymentRequest(payment.payment_id,true,"Verified by treasurer"))
                                    status="Payment verified."
                                    refresh()
                                } catch (_:Exception) { status="Could not verify payment. Confirm payment.verify permission and inspect bill allocation." }
                                finally { busy=false }
                            }
                        }) { Text("Verify") }
                        OutlinedButton(enabled=!busy,onClick={
                            scope.launch {
                                busy=true
                                try {
                                    api.reviewElectronicPayment(anon,bearer,ReviewSupabaseElectronicPaymentRequest(payment.payment_id,false,"Rejected after review"))
                                    status="Payment rejected."
                                    refresh()
                                } catch (_:Exception) { status="Could not reject payment. Confirm payment.verify permission." }
                                finally { busy=false }
                            }
                        }) { Text("Reject") }
                    }
                }
            }
        }
    }
    if (proofPreview != null) {
        AlertDialog(
            onDismissRequest = { proofPreview = null },
            title = { Text("Private payment proof") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(proofStatus, style = MaterialTheme.typography.bodySmall)
                    Image(
                        bitmap = proofPreview!!.asImageBitmap(),
                        contentDescription = "Consumer-submitted payment proof",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            },
            confirmButton = { TextButton(onClick = { proofPreview = null }) { Text("Close") } }
        )
    }
}
