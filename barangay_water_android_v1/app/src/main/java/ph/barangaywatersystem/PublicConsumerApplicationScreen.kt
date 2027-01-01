package ph.barangaywatersystem

import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import retrofit2.HttpException
import org.json.JSONObject
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.PublicAssociationChoice
import ph.barangaywatersystem.network.PublicConsumerApplicationApi
import ph.barangaywatersystem.network.SubmitConsumerApplicationRequest

private fun consumerApplicationError(error: Throwable): String {
    if (error is HttpException) {
        val code = error.code()
        val payload = runCatching { error.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
        val serverMessage = runCatching {
            val json = JSONObject(payload)
            json.optString("message").ifBlank { json.optString("error") }
                .ifBlank { json.optString("detail") }
        }.getOrDefault("")
        return when (code) {
            400, 422 -> serverMessage.ifBlank { "Some application details are invalid. Review the required fields and try again." }
            401, 403 -> "The application service could not authorize this request. Please try again later."
            404 -> "The application service is temporarily unavailable. Please try again later."
            413 -> "The selfie is too large. Choose an image no larger than 5 MB."
            429 -> "Too many applications have been submitted recently. Please wait before trying again."
            in 500..599 -> "The water association service is temporarily unavailable. Your application was not confirmed; please try again later."
            else -> serverMessage.ifBlank { "Application submission failed (HTTP $code). Please try again." }
        }
    }
    return when (error) {
        is java.io.IOException -> "Connection problem. Check your internet connection and try again."
        else -> "Application could not be submitted. Please try again later."
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublicConsumerApplicationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api by remember {
        mutableStateOf(
            if (ph.barangaywatersystem.network.SupabaseConfiguration.isConfigured())
                ApiClient.create(ph.barangaywatersystem.network.SupabaseConfiguration.projectUrl)
                    .create(PublicConsumerApplicationApi::class.java)
            else null
        )
    }
    var associations by remember { mutableStateOf<List<PublicAssociationChoice>>(emptyList()) }
    var selectedAssociation by remember { mutableStateOf<PublicAssociationChoice?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var firstName by remember { mutableStateOf("") }
    var middleName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var sitio by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var messenger by remember { mutableStateOf("") }
    var selfieBase64 by remember { mutableStateOf<String?>(null) }
    var selfieMime by remember { mutableStateOf<String?>(null) }
    var selfieLabel by remember { mutableStateOf("A clear selfie is required.") }
    var loadingDirectory by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }

    val selfieCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            runCatching {
                val output = ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) {
                    "The camera image could not be compressed."
                }
                val bytes = output.toByteArray()
                require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) {
                    "The camera selfie must be no larger than 5 MB."
                }
                selfieBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                selfieMime = "image/jpeg"
                selfieLabel = "Camera selfie captured · ${bytes.size / 1024} KB"
                status = ""
            }.onFailure {
                selfieBase64 = null
                selfieMime = null
                selfieLabel = it.message ?: "Could not capture selfie."
            }
        }
    }

    val selfiePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val mime = context.contentResolver.getType(uri)?.lowercase()
                ?: error("The selected image type could not be identified.")
            require(mime in setOf("image/jpeg", "image/png", "image/webp")) {
                "Choose a JPEG, PNG, or WebP image."
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("The selected image could not be read.")
            require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) {
                "The selfie must be no larger than 5 MB."
            }
            selfieBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            selfieMime = mime
            selfieLabel = "Selfie selected · ${bytes.size / 1024} KB"
            status = ""
        }.onFailure {
            selfieBase64 = null
            selfieMime = null
            selfieLabel = it.message ?: "Could not read selfie."
        }
    }

    LaunchedEffect(api) {
        val apiClient = api
        if (apiClient == null) {
            status = "Supabase is not configured in this build."
        } else {
            loadingDirectory = true
            runCatching { apiClient.associations(ph.barangaywatersystem.network.SupabaseConfiguration.anonKey).items }
                .onSuccess {
                    associations = it
                    if (it.isEmpty()) status = "No active water associations are accepting applications."
                }
                .onFailure { status = "Could not load the association list. Check your connection and try again." }
            loadingDirectory = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Consumer application", style = MaterialTheme.typography.headlineSmall)
        Text("Apply to your water association. An administrator must review your application before a consumer account or login is created.")
        if (loadingDirectory) CircularProgressIndicator()
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selectedAssociation?.displayName.orEmpty(),
                onValueChange = {},
                readOnly = true,
                label = { Text("Water association *") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                associations.forEach { association ->
                    DropdownMenuItem(
                        text = { Text(association.displayName) },
                        onClick = { selectedAssociation = association; expanded = false }
                    )
                }
            }
        }
        OutlinedTextField(firstName, { firstName = it }, label = { Text("First name *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(middleName, { middleName = it }, label = { Text("Middle name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(lastName, { lastName = it }, label = { Text("Last name *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(address, { address = it }, label = { Text("Complete address *") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        OutlinedTextField(sitio, { sitio = it }, label = { Text("Sitio / Purok") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(contact, { contact = it }, label = { Text("Contact number") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(messenger, { messenger = it }, label = { Text("Messenger account (optional)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { selfieCamera.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text("Take selfie with camera")
        }
        Button(onClick = { selfiePicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (selfieBase64 == null) "Choose selfie from gallery" else "Change selfie")
        }
        Text(selfieLabel, style = MaterialTheme.typography.bodySmall)
        Text("Your selfie is stored in private association storage and is visible only to authorized reviewers.")
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.error)
        if (submitted) {
            Text("Your application is pending administrator review. No login has been created yet.")
        } else {
            Button(
                enabled = !submitting && api != null && selectedAssociation != null &&
                    firstName.isNotBlank() && lastName.isNotBlank() && address.isNotBlank() &&
                    selfieBase64 != null && selfieMime != null,
                onClick = {
                    submitting = true
                    status = "Submitting your application securely…"
                    scope.launch {
                        try {
                            val result = requireNotNull(api).submit(
                                ph.barangaywatersystem.network.SupabaseConfiguration.anonKey,
                                SubmitConsumerApplicationRequest(
                                    association_id = requireNotNull(selectedAssociation).id,
                                    first_name = firstName.trim(),
                                    middle_name = middleName.trim().ifBlank { null },
                                    last_name = lastName.trim(),
                                    address = address.trim(),
                                    sitio_purok = sitio.trim().ifBlank { null },
                                    contact_number = contact.trim().ifBlank { null },
                                    messenger_account = messenger.trim().ifBlank { null },
                                    selfie_mime_type = requireNotNull(selfieMime),
                                    selfie_base64 = requireNotNull(selfieBase64)
                                )
                            )
                            submitted = result.status == "pending"
                            status = if (submitted) "Application reference: ${result.application_id}" else result.message
                        } catch (error: Exception) {
                            status = consumerApplicationError(error)
                        } finally {
                            submitting = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (submitting) "Submitting…" else "Submit application") }
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to sign in") }
    }
}
