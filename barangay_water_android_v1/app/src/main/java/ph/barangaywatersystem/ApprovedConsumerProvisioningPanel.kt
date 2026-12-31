package ph.barangaywatersystem

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ProvisionApprovedConsumerRequest
import ph.barangaywatersystem.network.ProvisionApprovedConsumerResponse
import ph.barangaywatersystem.network.SupabaseApprovedConsumerProvisioningApi
import ph.barangaywatersystem.network.SupabaseConfiguration

/**
 * Provisions credentials for an already-approved application.
 * Credentials remain transient and are cleared when the operator dismisses this panel.
 */
@Composable
fun ApprovedConsumerProvisioningPanel(
    associationId: String,
    applicationId: String,
    accessToken: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(applicationId) { mutableStateOf(false) }
    var message by remember(applicationId) { mutableStateOf("Application approved. Create the consumer login when ready.") }
    var credentials by remember(applicationId) { mutableStateOf<ProvisionApprovedConsumerResponse?>(null) }
    var printers by remember(applicationId) { mutableStateOf(emptyList<PairedReceiptPrinter>()) }
    var selectedPrinter by remember(applicationId) { mutableStateOf<PairedReceiptPrinter?>(null) }
    var printerMenu by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                printers = BluetoothReceiptPrinter.pairedPrinters(context)
                message = if (printers.isEmpty()) "No paired Bluetooth printers found." else "Select a paired printer to print the account slip."
            } catch (_: SecurityException) {
                message = "Nearby devices permission is required to access paired printers."
            }
        } else {
            message = "Nearby devices permission was not granted. Credentials remain available for secure manual delivery."
        }
    }

    fun loadPrinters() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        try {
            printers = BluetoothReceiptPrinter.pairedPrinters(context)
            message = if (printers.isEmpty()) "No paired Bluetooth printers found. Pair a printer in Android settings first." else "Select a paired printer to print the account slip."
        } catch (_: SecurityException) {
            message = "Nearby devices permission is required to access paired printers."
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Provision approved consumer login", style = MaterialTheme.typography.titleMedium)
            Text(
                "The server rechecks your association permission and the approved application before creating credentials.",
                style = MaterialTheme.typography.bodySmall
            )
            if (credentials == null) {
                Button(
                    enabled = !busy && associationId.isNotBlank() && applicationId.isNotBlank() && accessToken.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        message = "Provisioning login…"
                        scope.launch {
                            try {
                                val api = ApiClient.create(SupabaseConfiguration.projectUrl)
                                    .create(SupabaseApprovedConsumerProvisioningApi::class.java)
                                credentials = api.provisionApprovedConsumer(
                                    SupabaseConfiguration.anonKey,
                                    "Bearer $accessToken",
                                    ProvisionApprovedConsumerRequest(associationId, applicationId)
                                )
                                message = "Login created. Print the account slip or deliver credentials directly through an approved secure process."
                            } catch (_: Exception) {
                                message = "Login provisioning failed or the response was interrupted. Check the consumer account before retrying; the server prevents duplicate provisioning."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(if (busy) "Provisioning…" else "Create consumer login") }
            } else {
                val account = credentials
                Text("Account number: ${account?.account_number.orEmpty()}")
                Text("Login: ${account?.login_email.orEmpty()}")
                Text("Temporary password: ${account?.temporary_password.orEmpty()}")
                Text(
                    if (account?.must_change_password == true)
                        "The consumer must change this password at first login."
                    else "Ask the consumer to secure the initial password immediately.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "The password is shown once in this temporary panel. Do not screenshot it or send it through an unsecured channel.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { loadPrinters() }) {
                    Text("Find paired Bluetooth printer")
                }
                if (printers.isNotEmpty()) {
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { printerMenu = true }) {
                        Text(selectedPrinter?.name ?: "Choose paired printer")
                    }
                    DropdownMenu(expanded = printerMenu, onDismissRequest = { printerMenu = false }) {
                        printers.forEach { printer ->
                            DropdownMenuItem(
                                text = { Text(printer.name) },
                                onClick = { selectedPrinter = printer; printerMenu = false }
                            )
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = selectedPrinter != null && !busy,
                        onClick = {
                            val printer = selectedPrinter ?: return@Button
                            busy = true
                            message = "Printing account slip…"
                            val slip = buildString {
                                appendLine("BARANGAY WATER SYSTEM")
                                appendLine("CONSUMER ACCOUNT SLIP")
                                appendLine("------------------------------")
                                appendLine("Account: ${account?.account_number.orEmpty()}")
                                appendLine("Login: ${account?.login_email.orEmpty()}")
                                appendLine("Temporary password:")
                                appendLine(account?.temporary_password.orEmpty())
                                appendLine("------------------------------")
                                appendLine("Change your password at first login.")
                                appendLine("Keep this slip private.")
                            }
                            scope.launch {
                                try {
                                    BluetoothReceiptPrinter.printReceipt(context, printer.address, slip)
                                    message = "Account slip sent to ${printer.name}. Confirm the paper output before handing it to the consumer."
                                } catch (e: Exception) {
                                    message = e.message?.take(180) ?: "Printing failed. Credentials remain visible until this panel is cleared."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text(if (busy) "Printing…" else "Print consumer account slip") }
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss
                ) { Text("Clear credentials and close") }
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}
