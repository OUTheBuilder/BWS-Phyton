package ph.barangaywatersystem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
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
    var receiptText by remember { mutableStateOf("") }
    var pairedPrinters by remember { mutableStateOf(emptyList<PairedReceiptPrinter>()) }
    var selectedPrinter by remember { mutableStateOf<String?>(null) }
    var printingReceipt by remember { mutableStateOf(false) }
    var receiptStatus by remember { mutableStateOf("") }
    val context = LocalContext.current
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pairedPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
            receiptStatus = if (pairedPrinters.isEmpty()) "No paired Bluetooth printer found. Pair one in Android Bluetooth settings." else "Choose a paired printer to print this receipt."
        } else receiptStatus = "Bluetooth permission denied. The digital receipt remains available."
    }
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
                    var paymentRecorded = false
                    try {
                        val result = api.recordCashPayment(anon,bearer,RecordSupabaseCashPaymentRequest(
                            associationId,bill.consumer_id,bill.bill_id,cashAmount,UUID.randomUUID().toString(),cashNote.ifBlank{null}))
                        paymentRecorded = true
                        val paymentId = result["payment_id"]?.toString()
                            ?: error("Cash payment was accepted, but the server did not return its payment ID. Check the payment list before retrying.")
                        val officialReceipt = try {
                            api.getOfficialReceipt(anon,bearer,paymentFilter="eq.$paymentId").firstOrNull()
                        } catch (_: Exception) { null }
                        receiptText = buildString {
                            appendLine("BARANGAY WATER SYSTEM")
                            appendLine("OFFICIAL CASH PAYMENT RECEIPT")
                            appendLine("Receipt No.: ${officialReceipt?.receipt_number ?: "Pending retrieval"}")
                            appendLine("Consumer: ${bill.consumer_name}")
                            appendLine("Account: ${bill.account_number}")
                            appendLine("Amount: PHP $cashAmount")
                            appendLine("Payment ID: $paymentId")
                            if (officialReceipt != null) {
                                appendLine("Issued by staff user ID: ${officialReceipt.issued_by_user_id}")
                                appendLine("Issued: ${officialReceipt.issued_at}")
                            } else {
                                appendLine("Official receipt details could not be retrieved now.")
                                appendLine("Keep the payment ID for reference; do not record this payment again.")
                            }
                        }
                        status = if (officialReceipt != null) "Cash payment recorded and official receipt generated."
                            else "Cash payment recorded. Receipt lookup failed; the payment ID is shown below. Do not record it again."
                        cashAmount="";cashNote="";selectedBill=null;refresh()
                    } catch (_:Exception) {
                        status = if (paymentRecorded) "Cash payment was accepted. Check the payment list and payment ID before retrying."
                            else "Cash payment was not confirmed. Check payment.cash.record permission, amount, and connection before retrying."
                    } finally { busy=false }
                }
            }) { Text("Record cash payment") }
        }

        if (receiptText.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Official digital receipt", style = MaterialTheme.typography.titleMedium)
                    Text(receiptText, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !busy && !printingReceipt, onClick = {
                        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                            pairedPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
                            receiptStatus = if (pairedPrinters.isEmpty()) "No paired Bluetooth printer found. Digital receipt is still saved." else "Select a paired printer below."
                        }
                    }) { Text("Find Bluetooth receipt printer") }
                    pairedPrinters.forEach { printer ->
                        OutlinedButton(onClick = { selectedPrinter = printer.address }) { Text(if (selectedPrinter == printer.address) "✓ ${printer.name}" else printer.name) }
                    }
                    if (selectedPrinter != null) Button(enabled = !printingReceipt, onClick = {
                        printingReceipt = true
                        scope.launch {
                            try {
                                BluetoothReceiptPrinter.printReceipt(context, selectedPrinter!!, receiptText)
                                receiptStatus = "Receipt sent to the selected Bluetooth printer."
                            } catch (e: Exception) { receiptStatus = e.message ?: "Could not print receipt. Check pairing, printer power, and paper." }
                            finally { printingReceipt = false }
                        }
                    }) { Text(if (printingReceipt) "Printing…" else "Print official receipt") }
                    if (receiptStatus.isNotBlank()) Text(receiptStatus, style = MaterialTheme.typography.bodySmall)
                }
            }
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
                                    val officialReceipt = try {
                                        api.getOfficialReceipt(anon,bearer,paymentFilter="eq.${payment.payment_id}").firstOrNull()
                                    } catch (_: Exception) { null }
                                    receiptText = buildString {
                                        appendLine("BARANGAY WATER SYSTEM")
                                        appendLine("OFFICIAL ELECTRONIC PAYMENT RECEIPT")
                                        appendLine("Receipt No.: ${officialReceipt?.receipt_number ?: "Pending retrieval"}")
                                        appendLine("Consumer: ${payment.consumer_name}")
                                        appendLine("Account: ${payment.account_number}")
                                        appendLine("Amount: PHP ${payment.amount}")
                                        appendLine("Payment ID: ${payment.payment_id}")
                                        if (officialReceipt != null) {
                                            appendLine("Issued by staff user ID: ${officialReceipt.issued_by_user_id}")
                                            appendLine("Issued: ${officialReceipt.issued_at}")
                                        } else {
                                            appendLine("Official receipt details could not be retrieved now.")
                                            appendLine("Keep the payment ID for reference; do not verify or record this payment again.")
                                        }
                                    }
                                    status = if (officialReceipt != null) "Electronic payment verified and official receipt retrieved."
                                        else "Electronic payment verified. Receipt lookup failed; the payment ID is shown below. Do not verify it again."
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
