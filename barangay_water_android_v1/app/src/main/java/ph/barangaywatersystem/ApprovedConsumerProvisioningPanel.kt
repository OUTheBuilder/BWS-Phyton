package ph.barangaywatersystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ProvisionApprovedConsumerRequest
import ph.barangaywatersystem.network.ProvisionApprovedConsumerResponse
import ph.barangaywatersystem.network.SupabaseApprovedConsumerProvisioningApi
import ph.barangaywatersystem.network.SupabaseConfiguration

/**
 * Provisions credentials for an already-approved application.
 * The one-time password is held only in this composable's transient state,
 * is never logged, and is cleared when the operator dismisses this panel.
 */
@Composable
fun ApprovedConsumerProvisioningPanel(
    associationId: String,
    applicationId: String,
    accessToken: String,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember(applicationId) { mutableStateOf(false) }
    var message by remember(applicationId) { mutableStateOf("Application approved. Create the consumer login when ready.") }
    var credentials by remember(applicationId) { mutableStateOf<ProvisionApprovedConsumerResponse?>(null) }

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
                                message = "Login created. Give these credentials directly to the applicant using your approved account-slip process."
                            } catch (_: Exception) {
                                message = "Login provisioning failed or the response was interrupted. Check the consumer account before retrying; the server prevents duplicate provisioning."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(if (busy) "Provisioning…" else "Create consumer login") }
            } else {
                Text("Account number: ${credentials?.account_number.orEmpty()}")
                Text("Login: ${credentials?.login_email.orEmpty()}")
                Text("Temporary password: ${credentials?.temporary_password.orEmpty()}")
                Text(
                    if (credentials?.must_change_password == true)
                        "The consumer must change this password at first login."
                    else "Ask the consumer to secure the initial password immediately.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "This password is shown once in this temporary panel. Do not screenshot it or send it through an unsecured channel.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss
                ) { Text("Clear credentials and close") }
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}
