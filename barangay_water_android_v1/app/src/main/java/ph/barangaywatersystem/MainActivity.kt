package ph.barangaywatersystem

import android.Manifest
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.net.Uri
import java.io.File
import androidx.core.content.FileProvider
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import ph.barangaywatersystem.data.AppDatabase
import ph.barangaywatersystem.data.ReadingDao
import ph.barangaywatersystem.data.ReadingEntity
import ph.barangaywatersystem.data.SessionStore
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.ApiConfiguration
import ph.barangaywatersystem.network.DeviceEnrollRequest
import ph.barangaywatersystem.network.PasswordChangeRequest
import ph.barangaywatersystem.network.AuthApi
import ph.barangaywatersystem.network.SupabaseEffectivePermissionsRequest
import ph.barangaywatersystem.network.ConsumerApi
import ph.barangaywatersystem.network.ConsumerRecord
import ph.barangaywatersystem.network.ConsumerCreateRequest
import ph.barangaywatersystem.network.ConsumerAccountCreateRequest
import ph.barangaywatersystem.network.ConsumerPortalApi
import ph.barangaywatersystem.network.ConsumerPortalProfile
import ph.barangaywatersystem.network.ConsumerBillRecord
import ph.barangaywatersystem.network.ConsumerReadingRecord
import ph.barangaywatersystem.network.ConsumerPaymentHistoryRecord
import ph.barangaywatersystem.network.ConsumerOnlinePaymentRequest
import ph.barangaywatersystem.network.BillingPeriodApi
import ph.barangaywatersystem.network.BillingPeriodRecord
import ph.barangaywatersystem.network.OutstandingReadingsApi
import ph.barangaywatersystem.network.OutstandingReadingConsumer
import ph.barangaywatersystem.network.StaffProfile
import ph.barangaywatersystem.network.StaffApi
import ph.barangaywatersystem.network.StaffCreateRequest
import ph.barangaywatersystem.network.AssociationRoleCreateRequest
import ph.barangaywatersystem.network.AssociationRoleRecord
import ph.barangaywatersystem.network.AssociationStaffRecord
import ph.barangaywatersystem.network.PermissionCatalogItem
import ph.barangaywatersystem.network.RolePermissionUpdateRequest
import ph.barangaywatersystem.network.PaymentSettingsApi
import ph.barangaywatersystem.network.PaymentAccountSettingsUpdate
import ph.barangaywatersystem.network.PaymentApi
import ph.barangaywatersystem.network.OutstandingBillRecord
import ph.barangaywatersystem.network.PendingOnlinePaymentRecord
import ph.barangaywatersystem.network.CashPaymentRequest
import ph.barangaywatersystem.network.OnlinePaymentEntryRequest
import ph.barangaywatersystem.network.PaymentVerificationRequest
import ph.barangaywatersystem.network.SupabaseConfiguration
import ph.barangaywatersystem.network.SupabaseSessionRepository
import ph.barangaywatersystem.network.SupabaseAssociationChoice
import ph.barangaywatersystem.network.SupabaseReadingQueryApi
import ph.barangaywatersystem.network.SupabasePaymentSettingsApi
import ph.barangaywatersystem.network.RecordSupabaseCashPaymentRequest
import ph.barangaywatersystem.network.ReviewSupabaseElectronicPaymentForBillRequest
import ph.barangaywatersystem.network.SubmitSupabaseElectronicPaymentRequest
import ph.barangaywatersystem.network.ReviewSupabaseElectronicPaymentRequest
import ph.barangaywatersystem.network.SaveSupabasePaymentSettingsRequest
import ph.barangaywatersystem.network.SupabasePaymentOperationsApi
import ph.barangaywatersystem.network.SupabaseConsumerPortalApi
import ph.barangaywatersystem.network.SupabaseConsumerProvisioningApi
import ph.barangaywatersystem.network.SupabaseConsumerManagementApi
import ph.barangaywatersystem.network.SupabaseConsumerApplicationsApi
import ph.barangaywatersystem.network.SupabaseConsumerApplication
import ph.barangaywatersystem.network.ReviewConsumerApplicationRequest
import ph.barangaywatersystem.network.SupabaseStaffManagementApi
import ph.barangaywatersystem.network.CreateSupabaseRoleRequest
import ph.barangaywatersystem.network.ReplaceSupabaseRolePermissionsRequest
import ph.barangaywatersystem.network.DeactivateSupabaseStaffRequest
import ph.barangaywatersystem.network.ProvisionSupabaseStaffRequest
import ph.barangaywatersystem.network.ProvisionSupabaseConsumerRequest
import ph.barangaywatersystem.network.SupabaseConsumerOnlinePaymentRequest
import ph.barangaywatersystem.network.SupabaseStorageApi
import ph.barangaywatersystem.sync.SyncWorker
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).readingDao()
        val sessions = SessionStore(this)
        setContent {
            BwsTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    MeterReaderLocalScreen(
                    dao = dao,
                    sessions = sessions,
                        onQueueSync = { SyncWorker.enqueue(this) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MeterReaderLocalScreen(
    dao: ReadingDao,
    sessions: SessionStore,
    onQueueSync: () -> Unit
) {
    var username by remember { mutableStateOf(sessions.username().orEmpty()) }
    var backendBaseUrl by remember { mutableStateOf(sessions.apiBaseUrl()) }
    var backendUrlMessage by remember { mutableStateOf("Backend not configured. Enter your hosted HTTPS API address when available.") }
    var password by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<StaffProfile?>(null) }
    var effectivePermissions by remember { mutableStateOf<Set<String>>(emptySet()) }
    var permissionsLoaded by remember { mutableStateOf(false) }
    var availableAssociations by remember { mutableStateOf<List<SupabaseAssociationChoice>>(emptyList()) }
    var selectedAssociationId by remember { mutableStateOf(sessions.associationId().orEmpty()) }
    var associationMenuExpanded by remember { mutableStateOf(false) }
    var loginMessage by remember { mutableStateOf("Staff login requires a configured HTTPS backend.") }
    var loggingIn by remember { mutableStateOf(false) }
    var showPublicConsumerApplication by remember { mutableStateOf(false) }
    var enrolling by remember { mutableStateOf(false) }
    var deviceStatus by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordStatus by remember { mutableStateOf("") }
    var changingPassword by remember { mutableStateOf(false) }
    var consumers by remember { mutableStateOf<List<ConsumerRecord>>(emptyList()) }
    var pendingConsumerApplications by remember { mutableStateOf<List<SupabaseConsumerApplication>>(emptyList()) }
    var pendingApplicationsStatus by remember { mutableStateOf("") }
    var loadingPendingApplications by remember { mutableStateOf(false) }
    var reviewingApplicationId by remember { mutableStateOf("") }
    var approvedApplicationForProvisioning by remember { mutableStateOf("") }
    var applicationSelfies by remember { mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    var consumerStatus by remember { mutableStateOf("") }
    var consumerSearch by remember { mutableStateOf("") }
    var sortConsumersByAccount by remember { mutableStateOf(false) }
    var loadingConsumers by remember { mutableStateOf(false) }
    var showConsumerRegistration by remember { mutableStateOf(false) }
    var newAccountNumber by remember { mutableStateOf("") }
    var newFirstName by remember { mutableStateOf("") }
    var newMiddleName by remember { mutableStateOf("") }
    var newLastName by remember { mutableStateOf("") }
    var newAddress by remember { mutableStateOf("") }
    var newSitioPurok by remember { mutableStateOf("") }
    var newContactNumber by remember { mutableStateOf("") }
    var newShowMeterPhoto by remember { mutableStateOf(false) }
    var meterPhotoCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var newSelfieBase64 by remember { mutableStateOf<String?>(null) }
    var newSelfieContentType by remember { mutableStateOf<String?>(null) }
    var newSelfieStatus by remember { mutableStateOf("A consumer selfie is required before issuing login credentials.") }
    var creatingConsumer by remember { mutableStateOf(false) }
    var createConsumerStatus by remember { mutableStateOf("") }
    var createdConsumerForLogin by remember { mutableStateOf<ConsumerRecord?>(null) }
    var consumerLoginUsername by remember { mutableStateOf("") }
    var consumerLoginStatus by remember { mutableStateOf("") }
    var creatingConsumerLogin by remember { mutableStateOf(false) }
    var consumerAccountSlip by remember { mutableStateOf("") }
    var printingConsumerSlip by remember { mutableStateOf(false) }
    var consumerPortalProfile by remember { mutableStateOf<ConsumerPortalProfile?>(null) }
    var consumerPortalBills by remember { mutableStateOf<List<ConsumerBillRecord>>(emptyList()) }
    var consumerPortalReadings by remember { mutableStateOf<List<ConsumerReadingRecord>>(emptyList()) }
    var consumerMeterPhotos by remember { mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    var loadingConsumerPhotoId by remember { mutableStateOf("") }
    var consumerPortalPayments by remember { mutableStateOf<List<ConsumerPaymentHistoryRecord>>(emptyList()) }
    var consumerPortalGcash by remember { mutableStateOf<String?>(null) }
    var consumerPortalMaya by remember { mutableStateOf<String?>(null) }
    var selectedConsumerBill by remember { mutableStateOf<ConsumerBillRecord?>(null) }
    var consumerPaymentAmount by remember { mutableStateOf("") }
    var consumerOnlineMethod by remember { mutableStateOf("gcash") }
    var consumerTransactionReference by remember { mutableStateOf("") }
    var consumerPaymentProofBase64 by remember { mutableStateOf<String?>(null) }
    var consumerPaymentProofContentType by remember { mutableStateOf<String?>(null) }
    var consumerPaymentProofStatus by remember { mutableStateOf("Payment screenshot is optional; transaction reference is required.") }
    var consumerPortalStatus by remember { mutableStateOf("") }
    var pendingStatementPdf by remember { mutableStateOf<ByteArray?>(null) }
    var statementPdfStatus by remember { mutableStateOf("") }
    var loadingConsumerPortal by remember { mutableStateOf(false) }
    var submittingConsumerOnlinePayment by remember { mutableStateOf(false) }
    var activeSection by remember { mutableStateOf("Home") }
    var showStaffManagement by remember { mutableStateOf(false) }
    var associationRoles by remember { mutableStateOf<List<AssociationRoleRecord>>(emptyList()) }
    var associationStaff by remember { mutableStateOf<List<AssociationStaffRecord>>(emptyList()) }
    var selectedStaffRoleId by remember { mutableStateOf("") }
    var newRoleName by remember { mutableStateOf("") }
    var creatingRole by remember { mutableStateOf(false) }
    var newStaffUsername by remember { mutableStateOf("") }
    var newStaffPassword by remember { mutableStateOf("") }
    var newStaffFirstName by remember { mutableStateOf("") }
    var newStaffMiddleName by remember { mutableStateOf("") }
    var newStaffLastName by remember { mutableStateOf("") }
    var staffStatus by remember { mutableStateOf("") }
    var loadingStaff by remember { mutableStateOf(false) }
    var creatingStaff by remember { mutableStateOf(false) }
    var staffSlip by remember { mutableStateOf("") }
    var permissionCatalog by remember { mutableStateOf<List<PermissionCatalogItem>>(emptyList()) }
    var selectedRolePermissions by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadingRolePermissions by remember { mutableStateOf(false) }
    var savingRolePermissions by remember { mutableStateOf(false) }
    var staffPendingDeactivation by remember { mutableStateOf<AssociationStaffRecord?>(null) }
    var deactivatingStaff by remember { mutableStateOf(false) }
    var penaltyGraceDays by remember { mutableStateOf("0") }
    var penaltyType by remember { mutableStateOf("flat") }
    var penaltyValue by remember { mutableStateOf("0.00") }
    var penaltySettingsStatus by remember { mutableStateOf("") }
    var savingPenaltySettings by remember { mutableStateOf(false) }
    var showPaymentSettings by remember { mutableStateOf(false) }
    var gcashAccountNumber by remember { mutableStateOf("") }
    var mayaAccountNumber by remember { mutableStateOf("") }
    var paymentSettingsStatus by remember { mutableStateOf("") }
    var loadingPaymentSettings by remember { mutableStateOf(false) }
    var savingPaymentSettings by remember { mutableStateOf(false) }
    var showPaymentOperations by remember { mutableStateOf(false) }
    var outstandingBills by remember { mutableStateOf<List<OutstandingBillRecord>>(emptyList()) }
    var pendingOnlinePayments by remember { mutableStateOf<List<PendingOnlinePaymentRecord>>(emptyList()) }
    var selectedPaymentBill by remember { mutableStateOf<OutstandingBillRecord?>(null) }
    var manualPenaltyAmount by remember { mutableStateOf("") }
    var manualPenaltyReason by remember { mutableStateOf("") }
    var manualPenaltyStatus by remember { mutableStateOf("") }
    var billPenaltyHistory by remember { mutableStateOf<List<ph.barangaywatersystem.network.BillPenaltyItem>>(emptyList()) }
    var billPenaltyHistoryStatus by remember { mutableStateOf("") }
    var loadingBillPenaltyHistory by remember { mutableStateOf(false) }
    var savingManualPenalty by remember { mutableStateOf(false) }
    var paymentAmount by remember { mutableStateOf("") }
    var onlinePaymentMethod by remember { mutableStateOf("gcash") }
    var onlineTransactionReference by remember { mutableStateOf("") }
    var paymentOperationsStatus by remember { mutableStateOf("") }
    var loadingPaymentOperations by remember { mutableStateOf(false) }
    var submittingPayment by remember { mutableStateOf(false) }
    var verifyingPaymentId by remember { mutableStateOf("") }
    var paymentProofImages by remember { mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    var loadingPaymentProofId by remember { mutableStateOf("") }
    var paymentReceiptText by remember { mutableStateOf("") }
    var pairedReceiptPrinters by remember { mutableStateOf<List<PairedReceiptPrinter>>(emptyList()) }
    var selectedReceiptPrinter by remember { mutableStateOf<String?>(null) }
    var bluetoothPrintStatus by remember { mutableStateOf("") }
    var printingReceipt by remember { mutableStateOf(false) }
    var billingPeriods by remember { mutableStateOf<List<BillingPeriodRecord>>(emptyList()) }
    var billingPeriodStatus by remember { mutableStateOf("") }
    var loadingPeriods by remember { mutableStateOf(false) }
    var outstandingConsumers by remember { mutableStateOf<List<OutstandingReadingConsumer>>(emptyList()) }
    var outstandingStatus by remember { mutableStateOf("") }
    var loadingOutstanding by remember { mutableStateOf(false) }

    var account by remember { mutableStateOf("") }
    var consumerId by remember { mutableStateOf("") }
    var selectedConsumerName by remember { mutableStateOf("") }
    var periodId by remember { mutableStateOf("") }
    var previous by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var meterPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var meterPhotoContentType by remember { mutableStateOf<String?>(null) }
    var meterPhotoStatus by remember { mutableStateOf("Meter photo is optional.") }
    var editingReadingId by remember { mutableStateOf<String?>(null) }
    var correctionValue by remember { mutableStateOf("") }
    var correctionReason by remember { mutableStateOf("") }
    var correctionMessage by remember { mutableStateOf("") }
    var showLocalSample by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Local-only test mode. Use test records only; readings are not uploaded.") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val consumerSelfiePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected photo.")
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                if (mime !in setOf("image/jpeg", "image/png", "image/webp")) {
                    newSelfieStatus = "Choose a JPEG, PNG, or WebP image."
                    newSelfieBase64 = null
                    newSelfieContentType = null
                } else if (bytes.size !in 100..(5 * 1024 * 1024)) {
                    newSelfieStatus = "Selfie image must be between 100 bytes and 5 MB."
                    newSelfieBase64 = null
                    newSelfieContentType = null
                } else {
                    newSelfieBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    newSelfieContentType = mime
                    newSelfieStatus = "Selfie selected (${bytes.size / 1024} KB). It will be stored privately for authorized association staff."
                }
            } catch (_: Exception) {
                newSelfieStatus = "Could not read the selected selfie photo."
                newSelfieBase64 = null
                newSelfieContentType = null
            }
        }
    }
    val consumerPaymentProofPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected proof image.")
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                if (mime !in setOf("image/jpeg", "image/png", "image/webp")) {
                    consumerPaymentProofBase64 = null
                    consumerPaymentProofContentType = null
                    consumerPaymentProofStatus = "Choose a JPEG, PNG, or WebP screenshot."
                } else if (bytes.size !in 100..(5 * 1024 * 1024)) {
                    consumerPaymentProofBase64 = null
                    consumerPaymentProofContentType = null
                    consumerPaymentProofStatus = "Screenshot must be between 100 bytes and 5 MB."
                } else {
                    consumerPaymentProofBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    consumerPaymentProofContentType = mime
                    consumerPaymentProofStatus = "Screenshot attached (${bytes.size / 1024} KB)."
                }
            } catch (_: Exception) {
                consumerPaymentProofBase64 = null
                consumerPaymentProofContentType = null
                consumerPaymentProofStatus = "Could not read the selected screenshot."
            }
        }
    }
    val statementPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bytes = pendingStatementPdf
        if (uri == null) {
            statementPdfStatus = "PDF save was cancelled."
        } else if (bytes == null) {
            statementPdfStatus = "No statement PDF is ready to save."
        } else {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Unable to open the selected save location.")
                statementPdfStatus = "PDF statement saved successfully."
            } catch (_: Exception) {
                statementPdfStatus = "Could not save the PDF statement. Try another location."
            } finally {
                pendingStatementPdf = null
            }
        }
    }
    val meterPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected photo.")
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                if (mime !in setOf("image/jpeg", "image/png", "image/webp")) {
                    meterPhotoBase64 = null
                    meterPhotoContentType = null
                    meterPhotoStatus = "Choose a JPEG, PNG, or WebP meter photo."
                } else if (bytes.size !in 100..(5 * 1024 * 1024)) {
                    meterPhotoBase64 = null
                    meterPhotoContentType = null
                    meterPhotoStatus = "Meter photo must be between 100 bytes and 5 MB."
                } else {
                    meterPhotoBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    meterPhotoContentType = mime
                    meterPhotoStatus = "Meter photo attached (${bytes.size / 1024} KB). It will sync with this reading."
                }
            } catch (_: Exception) {
                meterPhotoBase64 = null
                meterPhotoContentType = null
                meterPhotoStatus = "Could not read the selected meter photo."
            }
        }
    }
    val meterPhotoCamera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved ->
        val uri = meterPhotoCaptureUri
        if (saved && uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read captured photo.")
                if (bytes.size !in 100..(5 * 1024 * 1024)) {
                    meterPhotoBase64 = null
                    meterPhotoContentType = null
                    meterPhotoStatus = "Captured photo must be between 100 bytes and 5 MB. Choose a smaller image."
                } else {
                    meterPhotoBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    meterPhotoContentType = "image/jpeg"
                    meterPhotoStatus = "Full-resolution meter photo captured (${bytes.size / 1024} KB). It will sync with this reading."
                }
            } catch (_: Exception) {
                meterPhotoBase64 = null
                meterPhotoContentType = null
                meterPhotoStatus = "Could not process the captured meter photo."
            }
        } else {
            meterPhotoStatus = "Camera capture was cancelled."
        }
    }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pairedReceiptPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
            bluetoothPrintStatus = if (pairedReceiptPrinters.isEmpty()) {
                "No paired Bluetooth printer found. Pair your thermal printer in Android Bluetooth settings first."
            } else "Found ${pairedReceiptPrinters.size} paired Bluetooth device(s). Select your receipt printer."
        } else {
            bluetoothPrintStatus = "Bluetooth permission was not granted. Digital receipts remain available in the app."
        }
    }
    val canManagePaymentSettings = effectivePermissions.contains("payment.settings.manage")
    val canViewPaymentOperations = effectivePermissions.any { it in setOf(
        "payment.read", "payment.view", "payment.record", "payment.cash.record",
        "payment.verify", "payment.electronic.submit"
    ) }
    val canRecordCashPayment = effectivePermissions.any { it in setOf("payment.record", "payment.cash.record") }
    val canSubmitElectronicPayment = effectivePermissions.contains("payment.electronic.submit") ||
        (!SupabaseConfiguration.isConfigured() && effectivePermissions.contains("payment.verify"))
    val canVerifyElectronicPayment = effectivePermissions.contains("payment.verify")

    LaunchedEffect(profile?.id, selectedAssociationId, profile?.association_id) {
        effectivePermissions = emptySet()
        permissionsLoaded = false
        val signedIn = profile
        if (signedIn != null && signedIn.must_change_password == false) {
            try {
                val token = sessions.accessToken() ?: error("Session expired")
                if (SupabaseConfiguration.isConfigured()) {
                    val associationId = selectedAssociationId.ifBlank { signedIn.association_id.orEmpty() }
                    if (associationId.isNotBlank()) {
                        effectivePermissions = ApiClient.create(SupabaseConfiguration.projectUrl)
                            .create(ph.barangaywatersystem.network.SupabaseAuthApi::class.java)
                            .myEffectivePermissions(SupabaseConfiguration.anonKey, "Bearer $token",
                                SupabaseEffectivePermissionsRequest(associationId))
                            .map { it.permission_code }.toSet()
                    }
                } else {
                    effectivePermissions = ApiClient.create(backendBaseUrl)
                        .create(AuthApi::class.java).myPermissions("Bearer $token").permissions.toSet()
                }
            } catch (_: Exception) {
                effectivePermissions = emptySet()
            } finally {
                permissionsLoaded = true
            }
        } else {
            permissionsLoaded = true
        }
    }

    val readings by dao.observeAll().collectAsState(initial = emptyList())

    LaunchedEffect(sessions) {
        val savedToken = sessions.accessToken()
        if (savedToken != null && profile == null) {
            try {
                if (SupabaseConfiguration.isConfigured()) {
                    val repository = SupabaseSessionRepository(sessions)
                    profile = repository.restoreSession()
                    availableAssociations = repository.loadAssociationChoices()
                    selectedAssociationId = sessions.associationId().orEmpty()
                } else {
                    val api = ApiClient.create(backendBaseUrl).create(AuthApi::class.java)
                    profile = api.me("Bearer $savedToken")
                }
                loginMessage = if (profile == null) "Please sign in again." else "Restored protected session."
            } catch (_: Exception) {
                sessions.clear()
                loginMessage = "Saved session expired or could not be verified. Please sign in again."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.large
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.approved_app_icon),
                    contentDescription = "Barangay Water System logo",
                    modifier = Modifier.size(56.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Barangay Water System", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (profile?.account_type == "consumer") "Consumer Portal" else "Staff Workspace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (profile == null) {
            if (showPublicConsumerApplication) {
                PublicConsumerApplicationScreen(onBack = { showPublicConsumerApplication = false })
            } else {
            Button(onClick = { showPublicConsumerApplication = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Apply for a consumer account")
            }
            if (!SupabaseConfiguration.isConfigured()) {
            Text("Backend connection", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = backendBaseUrl,
                onValueChange = { backendBaseUrl = it },
                label = { Text("Backend HTTPS URL") },
                placeholder = { Text("https://your-server.example/") },
                supportingText = { Text(backendUrlMessage) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(
                enabled = backendBaseUrl.isBlank() || backendBaseUrl.trim().startsWith("https://", ignoreCase = true),
                onClick = {
                    val entered = backendBaseUrl.trim()
                    val normalized = if (entered.isBlank()) "" else if (entered.endsWith("/")) entered else "$entered/"
                    val parsed = Uri.parse(normalized)
                    if (normalized.isBlank() || (parsed.scheme == "https" && !parsed.host.isNullOrBlank())) {
                        sessions.saveApiBaseUrl(normalized)
                        sessions.clear()
                        profile = null
                        backendBaseUrl = normalized
                        backendUrlMessage = if (normalized.isBlank()) {
                            "Backend URL cleared. Local sample mode remains available."
                        } else {
                            "HTTPS backend URL saved on this device. Sign in when the server is deployed."
                        }
                    } else {
                        backendUrlMessage = "Enter a valid HTTPS URL. Plain HTTP is not accepted."
                    }
                }
            ) { Text("Save backend URL") }
            } else {
                Text("Secure connection: configured Supabase project", style = MaterialTheme.typography.bodySmall)
            }
            Text("Sign in", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = username, onValueChange = { username = it },
                label = { Text(if (SupabaseConfiguration.isConfigured()) "Supabase account email" else "Staff username") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("Password") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(
                enabled = !loggingIn && username.isNotBlank() && password.isNotEmpty() && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                onClick = {
                    loggingIn = true
                    loginMessage = "Signing in…"
                    scope.launch {
                        try {
                            val staff: StaffProfile = if (SupabaseConfiguration.isConfigured()) {
                                val repository = SupabaseSessionRepository(sessions)
                                val result = repository.signIn(username.trim(), password)
                                availableAssociations = result.associations
                                selectedAssociationId = sessions.associationId().orEmpty()
                                result.profile
                            } else {
                                val api = ApiClient.create(backendBaseUrl).create(AuthApi::class.java)
                                val token = api.login(username.trim(), password)
                                val bearer = "Bearer ${token.access_token}"
                                val legacyStaff = api.me(bearer)
                                sessions.save(token.access_token, legacyStaff.username)
                                legacyStaff
                            }
                            profile = staff
                            password = ""
                            loginMessage = if (staff.must_change_password) {
                                "Signed in. Change your temporary password before using the app."
                            } else {
                                "Signed in as ${staff.first_name} ${staff.last_name}."
                            }
                        } catch (e: Exception) {
                            loginMessage = "Sign-in failed. Check the HTTPS backend URL, network, and staff credentials."
                        } finally {
                            loggingIn = false
                        }
                    }
                }
            ) { Text(if (loggingIn) "Signing in…" else "Sign in") }
            Text(
                if (SupabaseConfiguration.isConfigured()) {
                    "Sign-in uses the configured Supabase project."
                } else if (backendBaseUrl.isBlank()) {
                    "Supabase is not configured in this build. Enter an HTTPS FastAPI URL or use local sample mode."
                } else loginMessage,
                style = MaterialTheme.typography.bodySmall
            )
            }
        } else {
            Text("Signed in: ${profile?.first_name} ${profile?.last_name} · ${profile?.account_type}")
            val activeAssociationId = sessions.associationId() ?: profile?.association_id.orEmpty()
            val activeAssociationName = availableAssociations.firstOrNull { it.id == activeAssociationId }?.name
            Text("Association: ${activeAssociationName ?: if (activeAssociationId.isBlank()) "Not assigned" else activeAssociationId}")
            if (profile?.account_type != "consumer") {
            Button(
                enabled = !enrolling && !profile!!.must_change_password && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                onClick = {
                    enrolling = true
                    deviceStatus = "Requesting device enrollment…"
                    scope.launch {
                        try {
                            if (SupabaseConfiguration.isConfigured()) {
                                val deviceId = SupabaseSessionRepository(sessions).requestDeviceEnrollment()
                                deviceStatus = "Device enrollment submitted. Device ID: $deviceId. An association administrator must approve it before synchronization."
                            } else {
                                val api = ApiClient.create(backendBaseUrl).create(AuthApi::class.java)
                                val token = sessions.accessToken() ?: error("Session expired")
                                val response = api.enrollDevice("Bearer $token", DeviceEnrollRequest(device_key = sessions.deviceKey(), device_name = "${Build.MANUFACTURER} ${Build.MODEL}".take(80)))
                                deviceStatus = "Device status: ${response.status}. ${response.message}"
                            }
                        } catch (e: Exception) {
                            deviceStatus = "Enrollment request failed. Check connection and sign-in; no enrollment was confirmed."
                        } finally {
                            enrolling = false
                        }
                    }
                }
            ) { Text(if (enrolling) "Requesting enrollment…" else "Request this phone as a reading device") }
            if (deviceStatus.isNotBlank()) Text(deviceStatus, style = MaterialTheme.typography.bodySmall)
            }
            if (profile?.must_change_password == true) {
                Text("Change temporary password", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(currentPassword, { currentPassword = it }, label = { Text("Current / temporary password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newPassword, { newPassword = it }, label = { Text("New password (at least 12 characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(confirmPassword, { confirmPassword = it }, label = { Text("Confirm new password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                val passwordReady = currentPassword.isNotEmpty() &&
                    newPassword.length >= 12 &&
                    newPassword == confirmPassword &&
                    newPassword != currentPassword &&
                    (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank())
                if (currentPassword.isEmpty()) Text("Enter your current temporary password.", style = MaterialTheme.typography.bodySmall)
                if (newPassword.isNotEmpty() && newPassword.length < 12) Text("Your new password needs at least 12 characters.", style = MaterialTheme.typography.bodySmall)
                if (confirmPassword.isNotEmpty() && newPassword != confirmPassword) Text("The new password and confirmation do not match.", style = MaterialTheme.typography.bodySmall)
                if (newPassword.isNotEmpty() && newPassword == currentPassword) Text("Choose a new password different from the temporary password.", style = MaterialTheme.typography.bodySmall)
                Button(enabled = !changingPassword, onClick = {
                    if (!passwordReady) {
                        passwordStatus = when {
                            currentPassword.isEmpty() -> "Enter your current temporary password first."
                            newPassword.length < 12 -> "Your new password must be at least 12 characters."
                            newPassword != confirmPassword -> "The new password and confirmation do not match."
                            newPassword == currentPassword -> "Choose a new password different from the temporary password."
                            else -> "The secure backend connection is not configured."
                        }
                    } else {
                        changingPassword = true
                        passwordStatus = "Updating password…"
                        scope.launch {
                            try {
                                if (SupabaseConfiguration.isConfigured()) {
                                    profile = SupabaseSessionRepository(sessions).changePassword(currentPassword, newPassword)
                                } else {
                                    val api = ApiClient.create(backendBaseUrl).create(AuthApi::class.java)
                                    val token = sessions.accessToken() ?: error("Session expired")
                                    api.changePassword("Bearer $token", PasswordChangeRequest(currentPassword, newPassword))
                                    profile = api.me("Bearer $token")
                                }
                                currentPassword = ""; newPassword = ""; confirmPassword = ""
                                passwordStatus = "Password changed. You can now use the app."
                            } catch (e: Exception) {
                                val detail = e.message?.takeIf { it.isNotBlank() } ?: "No error details were returned."
                                passwordStatus = "Password change failed: $detail"
                            } finally { changingPassword = false }
                        }
                    }
                }) { Text(if (changingPassword) "Updating…" else "Change password") }
                if (passwordStatus.isNotBlank()) Text(passwordStatus, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = {
                sessions.clear()
                profile = null
                password = ""
                loginMessage = "Signed out."
            }) { Text("Sign out") }
        }

        if (profile != null && SupabaseConfiguration.isConfigured() && availableAssociations.size > 1) {
            Text("Choose the association you are working with", style = MaterialTheme.typography.titleMedium)
            Box {
                OutlinedButton(onClick = { associationMenuExpanded = true }) {
                    val selectedName = availableAssociations.firstOrNull { it.id == selectedAssociationId }?.name
                    Text(selectedName ?: "Select an association")
                }
                DropdownMenu(expanded = associationMenuExpanded, onDismissRequest = { associationMenuExpanded = false }) {
                    availableAssociations.forEach { choice ->
                        DropdownMenuItem(text = { Text(choice.name) }, onClick = {
                            associationMenuExpanded = false
                            scope.launch {
                                try {
                                    SupabaseSessionRepository(sessions).selectAssociation(choice.id)
                                    selectedAssociationId = choice.id
                                    profile = profile?.copy(association_id = choice.id)
                                    loginMessage = "Working in ${choice.name}."
                                } catch (_: Exception) {
                                    loginMessage = "Could not select this association. Confirm your active membership."
                                }
                            }
                        })
                    }
                }
            }
            if (selectedAssociationId.isBlank()) {
                Text("Select an association before opening association records.", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (profile != null && profile!!.must_change_password == false) {
            val destinations = if (profile!!.account_type == "consumer") listOf("My Account") else listOf("Home", "Consumers", "Meter Readings", "Billing", "Staff & Roles", "Settings")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                destinations.forEach { destination ->
                    if (activeSection == destination) Button(onClick = { activeSection = destination }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text(destination) }
                    else OutlinedButton(onClick = { activeSection = destination }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text(destination) }
                }
            }
        }
        if (activeSection == "Home" && profile?.account_type == "platform_admin" && SupabaseConfiguration.isConfigured() && !profile!!.must_change_password) {
            PlatformAssociationProvisioningPanel(accessToken = sessions.accessToken().orEmpty())
        }

        if (activeSection == "Home" && profile != null && SupabaseConfiguration.isConfigured() && !sessions.associationId().isNullOrBlank() && !profile!!.must_change_password) {
            SupabaseCommunityPanel(
                associationId = sessions.associationId()!!,
                accessToken = sessions.accessToken().orEmpty(),
                accountType = profile!!.account_type
            )
            if (profile!!.account_type != "consumer") {
                SupabaseBillingAdminPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty(),
                    associationName = availableAssociations.firstOrNull { it.id == selectedAssociationId }?.name ?: "Water Association"
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabasePaymentStaffPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabaseDeviceAdminPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabaseDisconnectionPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabaseReadingCorrectionPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabaseReadingSchedulePanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
            if (profile!!.account_type != "consumer") {
                SupabaseRouteAssignmentPanel(
                    associationId = sessions.associationId()!!,
                    accessToken = sessions.accessToken().orEmpty()
                )
            }
        }

        if (activeSection == "My Account" && profile?.account_type == "consumer") {
            Text("My water account", style = MaterialTheme.typography.titleMedium)
            Button(
                enabled = !loadingConsumerPortal && !profile!!.must_change_password && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    loadingConsumerPortal = true
                    consumerPortalStatus = "Loading your account, bills, readings, and payment history…"
                    scope.launch {
                        try {
                            val token = sessions.accessToken() ?: error("Session expired")
                            if (SupabaseConfiguration.isConfigured()) {
                                val consumerId = profile?.consumer_id ?: error("No consumer record is linked to this login.")
                                val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseConsumerPortalApi::class.java)
                                consumerPortalProfile = api.getConsumerProfile(SupabaseConfiguration.anonKey,"Bearer $token",
                                    consumerFilter = "eq.$consumerId").singleOrNull() ?: error("Consumer profile was not found.")
                                consumerPortalBills = api.getBills(SupabaseConfiguration.anonKey,"Bearer $token")
                                consumerPortalReadings = api.getReadings(SupabaseConfiguration.anonKey,"Bearer $token")
                                val paymentAccounts = api.getPaymentAccounts(SupabaseConfiguration.anonKey,"Bearer $token").firstOrNull()
                                consumerPortalGcash = paymentAccounts?.gcash_number
                                consumerPortalMaya = paymentAccounts?.maya_number
                                consumerPortalPayments = api.getPaymentHistory(SupabaseConfiguration.anonKey,"Bearer $token")
                            } else {
                                val api = ApiClient.create(backendBaseUrl).create(ConsumerPortalApi::class.java)
                                consumerPortalProfile = api.profile("Bearer $token")
                                consumerPortalBills = api.bills("Bearer $token").items
                                consumerPortalReadings = api.readings("Bearer $token").items
                                val paymentAccounts = api.paymentAccounts("Bearer $token")
                                consumerPortalGcash = paymentAccounts.gcash_number
                                consumerPortalMaya = paymentAccounts.maya_number
                                consumerPortalPayments = api.paymentHistory("Bearer $token").items
                            }
                            consumerPortalStatus = "Account information refreshed."
                        } catch (_: Exception) {
                            consumerPortalStatus = "Could not load your account. Check your connection or ask your association administrator for assistance."
                        } finally { loadingConsumerPortal = false }
                    }
                }
            ) { Text(if (loadingConsumerPortal) "Refreshing…" else "Refresh my water account") }
            if (consumerPortalStatus.isNotBlank()) Text(consumerPortalStatus, style = MaterialTheme.typography.bodySmall)
            consumerPortalProfile?.let { consumer ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${consumer.first_name} ${consumer.last_name}", style = MaterialTheme.typography.titleMedium)
                        Text("Account number: ${consumer.account_number}")
                        Text("Address: ${consumer.address}")
                        Text("Sitio / Purok: ${consumer.sitio_purok.orEmpty()}")
                        Text("Contact: ${consumer.contact_number.orEmpty()}")
                        Text("Account status: ${consumer.status}")
                    }
                }
            }
            Text("My bills", style = MaterialTheme.typography.titleMedium)
            consumerPortalBills.forEach { bill ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Billing period: ${bill.period_code}", style = MaterialTheme.typography.titleSmall)
                        Text("Bill: PHP ${bill.base_amount} · Overdue penalty: PHP ${bill.penalty_amount}")
                        Text("Total: PHP ${bill.total_amount} · Paid: PHP ${bill.amount_paid}")
                        Text("Remaining balance: PHP ${bill.balance} · Status: ${bill.status}")
                        Text("Due: ${bill.due_at.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = {
                                val consumer = consumerPortalProfile
                                if (consumer == null) {
                                    statementPdfStatus = "Refresh your account details before downloading a statement."
                                } else {
                                    val reading = consumerPortalReadings.firstOrNull { it.period_code == bill.period_code }
                                    pendingStatementPdf = ConsumerStatementPdf.render(consumer, bill, reading)
                                    val safeAccount = consumer.account_number.replace(Regex("[^A-Za-z0-9_-]"), "_")
                                    val safePeriod = bill.period_code.replace(Regex("[^A-Za-z0-9_-]"), "_")
                                    statementPdfLauncher.launch("BWS-Statement-$safeAccount-$safePeriod.pdf")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Download PDF statement") }
                        if (statementPdfStatus.isNotBlank()) {
                            Text(statementPdfStatus, style = MaterialTheme.typography.bodySmall)
                        }
                        if ((bill.balance.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) > java.math.BigDecimal.ZERO) {
                            TextButton(onClick = {
                                selectedConsumerBill = bill
                                consumerPaymentAmount = bill.balance
                            }) { Text("Pay this bill online") }
                        }
                    }
                }
            }
            if (selectedConsumerBill != null) {
                val bill = selectedConsumerBill!!
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Submit online payment · ${bill.period_code}", style = MaterialTheme.typography.titleSmall)
                        Text("Pay directly to your association's registered account. Your payment remains pending until the Treasurer verifies it.", style = MaterialTheme.typography.bodySmall)
                        Text("GCash: ${consumerPortalGcash ?: "Not configured"}")
                        Text("Maya: ${consumerPortalMaya ?: "Not configured"}")
                        OutlinedTextField(
                            value = consumerPaymentAmount,
                            onValueChange = { consumerPaymentAmount = it },
                            label = { Text("Amount to pay (PHP)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = !consumerPortalGcash.isNullOrBlank(),
                                onClick = { consumerOnlineMethod = "gcash" }
                            ) { Text(if (consumerOnlineMethod == "gcash") "✓ GCash" else "GCash") }
                            OutlinedButton(
                                enabled = !consumerPortalMaya.isNullOrBlank(),
                                onClick = { consumerOnlineMethod = "maya" }
                            ) { Text(if (consumerOnlineMethod == "maya") "✓ Maya" else "Maya") }
                        }
                        OutlinedTextField(
                            value = consumerTransactionReference,
                            onValueChange = { consumerTransactionReference = it },
                            label = { Text("Transaction reference *") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedButton(
                            onClick = { consumerPaymentProofPicker.launch("image/*") },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (consumerPaymentProofBase64 == null) "Attach payment screenshot (optional)" else "Replace payment screenshot") }
                        Text(consumerPaymentProofStatus, style = MaterialTheme.typography.bodySmall)
                        Button(
                            enabled = !submittingConsumerOnlinePayment &&
                                (if (consumerOnlineMethod == "gcash") !consumerPortalGcash.isNullOrBlank() else !consumerPortalMaya.isNullOrBlank()) &&
                                consumerTransactionReference.trim().length >= 3 &&
                                consumerPaymentAmount.toBigDecimalOrNull()?.let {
                                    it > java.math.BigDecimal.ZERO &&
                                        it <= (bill.balance.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
                                } == true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                submittingConsumerOnlinePayment = true
                                scope.launch {
                                    try {
                                        val token = sessions.accessToken() ?: error("Session expired")
                                        if (SupabaseConfiguration.isConfigured()) {
                                            val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                            val consumerId = consumerPortalProfile?.consumer_id ?: profile?.consumer_id ?: error("Consumer profile missing.")
                                            val transactionId = UUID.randomUUID().toString()
                                            var proofPath: String? = null
                                            if (!consumerPaymentProofBase64.isNullOrBlank()) {
                                                val contentType = consumerPaymentProofContentType ?: "image/jpeg"
                                                require(contentType in setOf("image/jpeg","image/png","image/webp")) { "Unsupported payment screenshot type." }
                                                val bytes = Base64.decode(consumerPaymentProofBase64, Base64.DEFAULT)
                                                require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) { "Payment screenshot must be smaller than 8 MB." }
                                                val extension = when(contentType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
                                                proofPath = "$associationId/$consumerId/$transactionId.$extension"
                                                ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStorageApi::class.java)
                                                    .uploadPrivateObject(SupabaseConfiguration.anonKey,"Bearer $token",contentType,
                                                        "payment-proofs",proofPath!!,bytes.toRequestBody(contentType.toMediaType()))
                                            }
                                            val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseConsumerPortalApi::class.java)
                                            val result = api.submitElectronicPayment(SupabaseConfiguration.anonKey,"Bearer $token",
                                                SupabaseConsumerOnlinePaymentRequest(associationId,consumerId,bill.bill_id,consumerPaymentAmount,
                                                    consumerOnlineMethod,consumerTransactionReference.trim(),proofPath,transactionId))
                                            consumerPortalPayments = api.getPaymentHistory(SupabaseConfiguration.anonKey,"Bearer $token")
                                            consumerPortalStatus = "Payment submitted with status ${result["status"] ?: "pending"}. The treasurer must verify the transfer."
                                        } else {
                                            val api = ApiClient.create(backendBaseUrl).create(ConsumerPortalApi::class.java)
                                            val response = api.submitOnlinePayment("Bearer $token", ConsumerOnlinePaymentRequest(
                                                bill_id = bill.bill_id,
                                                amount = consumerPaymentAmount,
                                                method = consumerOnlineMethod,
                                                transaction_reference = consumerTransactionReference.trim(),
                                                proof_image_base64 = consumerPaymentProofBase64,
                                                proof_content_type = consumerPaymentProofContentType
                                            ))
                                            consumerPortalPayments = api.paymentHistory("Bearer $token").items
                                            consumerPortalStatus = response.message
                                        }
                                        consumerTransactionReference = ""
                                        consumerPaymentProofBase64 = null
                                        consumerPaymentProofContentType = null
                                        consumerPaymentProofStatus = "Payment screenshot is optional; transaction reference is required."
                                        selectedConsumerBill = null
                                    } catch (_: Exception) {
                                        consumerPortalStatus = "Payment submission failed. Check the amount, transaction reference, and connection."
                                    } finally { submittingConsumerOnlinePayment = false }
                                }
                            }
                        ) { Text(if (submittingConsumerOnlinePayment) "Submitting…" else "Submit payment for Treasurer verification") }
                    }
                }
            }
            Text("My meter readings", style = MaterialTheme.typography.titleMedium)
            consumerPortalReadings.forEach { reading ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(reading.period_code, style = MaterialTheme.typography.titleSmall)
                        Text("Previous: ${reading.previous_reading} · Current: ${reading.current_reading}")
                        Text("Consumption: ${reading.consumption} m³")
                        Text("Reading captured: ${reading.captured_at.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                        if (!reading.photo_reference.isNullOrBlank()) {
                            Text("Meter photo available for this reading.", style = MaterialTheme.typography.bodySmall)
                            Button(
                                enabled = loadingConsumerPhotoId.isBlank() && !consumerMeterPhotos.containsKey(reading.reading_id),
                                onClick = {
                                    loadingConsumerPhotoId = reading.reading_id
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            val bytes = if (SupabaseConfiguration.isConfigured()) {
                                                ApiClient.create(SupabaseConfiguration.projectUrl)
                                                    .create(SupabaseStorageApi::class.java)
                                                    .downloadPrivateObject(SupabaseConfiguration.anonKey,"Bearer $token",
                                                        "meter-reading-photos",reading.photo_reference!!).bytes()
                                            } else {
                                                ApiClient.create(backendBaseUrl)
                                                    .create(ConsumerPortalApi::class.java)
                                                    .meterPhoto("Bearer $token", reading.reading_id).bytes()
                                            }
                                            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                ?: error("The server returned an unreadable image.")
                                            consumerMeterPhotos = consumerMeterPhotos + (reading.reading_id to bitmap.asImageBitmap())
                                        } catch (_: Exception) {
                                            consumerPortalStatus = "Could not load meter photo. Check association photo visibility and connection."
                                        } finally { loadingConsumerPhotoId = "" }
                                    }
                                }
                            ) { Text(if (loadingConsumerPhotoId == reading.reading_id) "Loading photo…" else "View meter photo") }
                            consumerMeterPhotos[reading.reading_id]?.let { photo ->
                                Image(bitmap = photo, contentDescription = "Meter photo for ${reading.period_code}", modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                            }
                        }
                    }
                }
            }
            Text("My payment history", style = MaterialTheme.typography.titleMedium)
            consumerPortalPayments.forEach { payment ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text("PHP ${payment.amount} · ${payment.method.uppercase()}", style = MaterialTheme.typography.titleSmall)
                        Text("Status: ${payment.status.uppercase()} · Ref: ${payment.transaction_reference.orEmpty()}")
                        if (!payment.verification_note.isNullOrBlank()) Text(payment.verification_note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else {
        if (activeSection == "Consumers") {
        Divider()
        if (profile != null && effectivePermissions.contains("consumer.application.review")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Consumer self-applications", style = MaterialTheme.typography.titleMedium)
                    Text("Review applications submitted by residents of this association. Approval creates the consumer record; account login provisioning remains a separate authorized step.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        enabled = !loadingPendingApplications,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            loadingPendingApplications = true
                            pendingApplicationsStatus = "Loading pending applications…"
                            scope.launch {
                                try {
                                    val token = sessions.accessToken() ?: error("Session expired")
                                    val associationId = sessions.associationId() ?: error("No active association")
                                    pendingConsumerApplications = ApiClient.create(SupabaseConfiguration.projectUrl)
                                        .create(SupabaseConsumerApplicationsApi::class.java)
                                        .pendingApplications(SupabaseConfiguration.anonKey, "Bearer $token",
                                            associationFilter = "eq.$associationId")
                                    pendingApplicationsStatus = if (pendingConsumerApplications.isEmpty()) "There are no pending applications for this association." else "${pendingConsumerApplications.size} pending application(s)."
                                } catch (_: Exception) {
                                    pendingApplicationsStatus = "Could not load applications. Check your association review permission and connection."
                                } finally { loadingPendingApplications = false }
                            }
                        }
                    ) { Text(if (loadingPendingApplications) "Loading…" else "Refresh pending applications") }
                    if (pendingApplicationsStatus.isNotBlank()) Text(pendingApplicationsStatus, style = MaterialTheme.typography.bodySmall)
                    pendingConsumerApplications.forEach { application ->
                        var reviewAccountNumber by remember(application.id) { mutableStateOf("") }
                        var reviewNote by remember(application.id) { mutableStateOf("") }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("${application.first_name} ${application.middle_name.orEmpty()} ${application.last_name}".trim(), style = MaterialTheme.typography.titleSmall)
                                Text("Address: ${application.address}")
                                if (!application.sitio_purok.isNullOrBlank()) Text("Sitio / Purok: ${application.sitio_purok}")
                                if (!application.contact_number.isNullOrBlank()) Text("Contact: ${application.contact_number}")
                                if (!application.messenger_account.isNullOrBlank()) Text("Messenger: ${application.messenger_account}")
                                Text("Submitted: ${application.submitted_at}", style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(
                                    enabled = !applicationSelfies.containsKey(application.id),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        scope.launch {
                                            try {
                                                val token = sessions.accessToken() ?: error("Session expired")
                                                val bytes = ApiClient.create(SupabaseConfiguration.projectUrl)
                                                    .create(SupabaseStorageApi::class.java)
                                                    .downloadPrivateObject(SupabaseConfiguration.anonKey, "Bearer $token",
                                                        "consumer-selfies", application.selfie_storage_path).bytes()
                                                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                    ?: error("Unreadable selfie image")
                                                applicationSelfies = applicationSelfies + (application.id to bitmap.asImageBitmap())
                                            } catch (_: Exception) {
                                                pendingApplicationsStatus = "Could not open the private selfie. Confirm review permission and storage access."
                                            }
                                        }
                                    }
                                ) { Text(if (applicationSelfies.containsKey(application.id)) "Selfie loaded" else "View applicant selfie") }
                                applicationSelfies[application.id]?.let { photo ->
                                    Image(bitmap = photo, contentDescription = "Applicant selfie", modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                                }
                                OutlinedTextField(
                                    value = reviewAccountNumber,
                                    onValueChange = { reviewAccountNumber = it },
                                    label = { Text("New account number (required to approve)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = reviewNote,
                                    onValueChange = { reviewNote = it },
                                    label = { Text("Review note / rejection reason") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = reviewingApplicationId.isBlank() && reviewAccountNumber.isNotBlank(),
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            reviewingApplicationId = application.id
                                            scope.launch {
                                                try {
                                                    val token = sessions.accessToken() ?: error("Session expired")
                                                    val associationId = sessions.associationId() ?: error("No active association")
                                                    ApiClient.create(SupabaseConfiguration.projectUrl)
                                                        .create(SupabaseConsumerApplicationsApi::class.java)
                                                        .reviewApplication(SupabaseConfiguration.anonKey, "Bearer $token",
                                                            ReviewConsumerApplicationRequest(associationId, application.id, "approve",
                                                                reviewAccountNumber.trim(), reviewNote.trim().ifBlank { null }))
                                                    pendingConsumerApplications = pendingConsumerApplications.filterNot { it.id == application.id }
                                                    approvedApplicationForProvisioning = application.id
                                                    pendingApplicationsStatus = "Application approved. Provision its login below; credentials are returned only once."
                                                } catch (_: Exception) {
                                                    pendingApplicationsStatus = "Approval failed. Check account-number uniqueness, association permission, and connection."
                                                } finally { reviewingApplicationId = "" }
                                            }
                                        }
                                    ) { Text(if (reviewingApplicationId == application.id) "Working…" else "Approve") }
                                    OutlinedButton(
                                        enabled = reviewingApplicationId.isBlank() && reviewNote.trim().length >= 3,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            reviewingApplicationId = application.id
                                            scope.launch {
                                                try {
                                                    val token = sessions.accessToken() ?: error("Session expired")
                                                    val associationId = sessions.associationId() ?: error("No active association")
                                                    ApiClient.create(SupabaseConfiguration.projectUrl)
                                                        .create(SupabaseConsumerApplicationsApi::class.java)
                                                        .reviewApplication(SupabaseConfiguration.anonKey, "Bearer $token",
                                                            ReviewConsumerApplicationRequest(associationId, application.id, "reject",
                                                                p_review_note = reviewNote.trim()))
                                                    pendingConsumerApplications = pendingConsumerApplications.filterNot { it.id == application.id }
                                                    pendingApplicationsStatus = "Application rejected and review recorded in the audit history."
                                                } catch (_: Exception) {
                                                    pendingApplicationsStatus = "Rejection failed. Check your association review permission and connection."
                                                } finally { reviewingApplicationId = "" }
                                            }
                                        }
                                    ) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (approvedApplicationForProvisioning.isNotBlank() && profile != null) {
            ApprovedConsumerProvisioningPanel(
                associationId = sessions.associationId().orEmpty(),
                applicationId = approvedApplicationForProvisioning,
                accessToken = sessions.accessToken().orEmpty(),
                onDismiss = { approvedApplicationForProvisioning = "" }
            )
        }
        if (profile != null && profile?.must_change_password == false) {
            OutlinedButton(
                onClick = { showConsumerRegistration = !showConsumerRegistration },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (showConsumerRegistration) "Close consumer registration" else "Register a consumer account") }
            if (showConsumerRegistration) {
                Text("New consumer registration", style = MaterialTheme.typography.titleMedium)
                Text("Creates a record inside your signed-in association. The backend checks consumer.manage permission.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(newAccountNumber, { newAccountNumber = it }, label = { Text("Account number *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newFirstName, { newFirstName = it }, label = { Text("First name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newMiddleName, { newMiddleName = it }, label = { Text("Middle name (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newLastName, { newLastName = it }, label = { Text("Last name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newAddress, { newAddress = it }, label = { Text("Full address *") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(newSitioPurok, { newSitioPurok = it }, label = { Text("Sitio / Purok") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(newContactNumber, { newContactNumber = it }, label = { Text("Contact number") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedButton(
                    onClick = { consumerSelfiePicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (newSelfieBase64 == null) "Select required consumer selfie" else "Change selected selfie photo") }
                Text(newSelfieStatus, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = newShowMeterPhoto, onCheckedChange = { newShowMeterPhoto = it })
                    Text("Allow this consumer to view meter-reading photos", modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    enabled = !creatingConsumer && newAccountNumber.isNotBlank() &&
                        newFirstName.isNotBlank() && newLastName.isNotBlank() && newAddress.isNotBlank() &&
                        newSelfieBase64 != null && newSelfieContentType != null,
                    onClick = {
                        creatingConsumer = true
                        createConsumerStatus = "Creating consumer account…"
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                if (SupabaseConfiguration.isConfigured()) {
                                    val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                    val consumerId = UUID.randomUUID().toString()
                                    val selfieType = newSelfieContentType ?: "image/jpeg"
                                    val selfieBytes = Base64.decode(newSelfieBase64 ?: error("Consumer selfie is required."), Base64.DEFAULT)
                                    require(selfieBytes.isNotEmpty() && selfieBytes.size <= 5 * 1024 * 1024) { "Selfie must be smaller than 5 MB." }
                                    val selfieExtension = when(selfieType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
                                    val selfiePath = "$associationId/$consumerId/selfie.$selfieExtension"
                                    ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStorageApi::class.java)
                                        .uploadPrivateObject(SupabaseConfiguration.anonKey,"Bearer $token",selfieType,
                                            "consumer-selfies",selfiePath,selfieBytes.toRequestBody(selfieType.toMediaType()))
                                    val created = ApiClient.create(SupabaseConfiguration.projectUrl)
                                        .create(SupabaseConsumerProvisioningApi::class.java)
                                        .provisionConsumer(SupabaseConfiguration.anonKey,"Bearer $token",
                                            ProvisionSupabaseConsumerRequest(
                                                association_id=associationId,consumer_id=consumerId,
                                                account_number=newAccountNumber.trim(),first_name=newFirstName.trim(),
                                                middle_name=newMiddleName.trim().ifBlank { null },last_name=newLastName.trim(),
                                                address=newAddress.trim(),sitio_purok=newSitioPurok.trim().ifBlank { null },
                                                contact_number=newContactNumber.trim().ifBlank { null },
                                                show_meter_photo=newShowMeterPhoto,selfie_storage_path=selfiePath
                                            ))
                                    createdConsumerForLogin = null
                                    consumerLoginUsername = created.login_email
                                    consumerLoginStatus = "Consumer record and login created. Print the account slip now."
                                    consumers = ApiClient.create(SupabaseConfiguration.projectUrl)
                                        .create(SupabaseConsumerManagementApi::class.java)
                                        .listConsumers(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                        .map { it.toConsumerRecord() }
                                    consumerAccountSlip = "BARANGAY WATER SYSTEM\\nCONSUMER ACCOUNT SLIP\\nAssociation ID: $associationId\\nAccount number: ${created.account_number}\\nUsername / login email: ${created.login_email}\\nTemporary password: ${created.temporary_password}\\n\\nChange this password after your first login. Keep this slip private."
                                    createConsumerStatus = "Created consumer ${created.account_number} and generated an initial login."
                                } else {
                                    val api = ApiClient.create(backendBaseUrl).create(ConsumerApi::class.java)
                                    val created = api.createConsumer("Bearer $token", ConsumerCreateRequest(
                                        account_number = newAccountNumber.trim(), first_name = newFirstName.trim(),
                                        middle_name = newMiddleName.trim().ifBlank { null }, last_name = newLastName.trim(),
                                        address = newAddress.trim(), sitio_purok = newSitioPurok.trim().ifBlank { null },
                                        contact_number = newContactNumber.trim().ifBlank { null },
                                        show_meter_photo = newShowMeterPhoto, selfie_image_base64 = newSelfieBase64,
                                        selfie_content_type = newSelfieContentType
                                    ))
                                    consumers = api.listConsumers("Bearer $token", limit = 100).items
                                    createdConsumerForLogin = created
                                    consumerLoginUsername = created.account_number
                                    consumerLoginStatus = "Consumer record created. You can now issue an individual consumer login."
                                    consumerAccountSlip = ""
                                    createConsumerStatus = "Created ${created.account_number} successfully in this association."
                                }
                                newAccountNumber = ""; newFirstName = ""; newMiddleName = ""
                                newLastName = ""; newAddress = ""; newSitioPurok = ""; newContactNumber = ""
                                newShowMeterPhoto = false; newSelfieBase64 = null; newSelfieContentType = null
                                newSelfieStatus = "A consumer selfie is required before issuing login credentials."
                            } catch (e: Exception) {
                                createConsumerStatus = "Could not create account. Check required fields, duplicate account number, backend connection, and consumer.manage permission."
                            } finally { creatingConsumer = false }
                        }
                    }
                ) { Text(if (creatingConsumer) "Creating…" else "Create consumer account") }
                if (createConsumerStatus.isNotBlank()) Text(createConsumerStatus, style = MaterialTheme.typography.bodySmall)
                createdConsumerForLogin?.let { consumer ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Issue consumer login credentials", style = MaterialTheme.typography.titleSmall)
                            Text("Consumer account: ${consumer.account_number} · ${consumer.first_name} ${consumer.last_name}")
                            Text("The system generates a one-time temporary password. Give the printed slip privately to the consumer.", style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(
                                value = consumerLoginUsername,
                                onValueChange = { consumerLoginUsername = it },
                                label = { Text("Consumer login username") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                enabled = !creatingConsumerLogin && consumerLoginUsername.trim().length >= 4,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    creatingConsumerLogin = true
                                    consumerLoginStatus = "Creating consumer login…"
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            val api = ApiClient.create(backendBaseUrl).create(ConsumerApi::class.java)
                                            val createdLogin = api.createConsumerAccount(
                                                "Bearer $token", consumer.id,
                                                ConsumerAccountCreateRequest(consumerLoginUsername.trim())
                                            )
                                            consumerAccountSlip = "BARANGAY WATER SYSTEM\nCONSUMER ACCOUNT SLIP\nAccount number: ${createdLogin.account_number}\nUsername: ${createdLogin.username}\nTemporary password: ${createdLogin.temporary_password}\n\nChange this password after your first login. Keep this slip private."
                                            consumerLoginStatus = "Consumer login created. This temporary password is shown only now; print or copy the slip before closing this screen."
                                            createdConsumerForLogin = null
                                        } catch (_: Exception) {
                                            consumerLoginStatus = "Could not create login. Check username uniqueness, consumer.manage permission, and connection."
                                        } finally { creatingConsumerLogin = false }
                                    }
                                }
                            ) { Text(if (creatingConsumerLogin) "Creating login…" else "Create consumer login and account slip") }
                            if (consumerLoginStatus.isNotBlank()) Text(consumerLoginStatus, style = MaterialTheme.typography.bodySmall)
                            if (consumerAccountSlip.isNotBlank()) {
                                Text(consumerAccountSlip, style = MaterialTheme.typography.bodyMedium)
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= 31 &&
                                            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                        } else {
                                            pairedReceiptPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
                                            bluetoothPrintStatus = if (pairedReceiptPrinters.isEmpty()) "No paired Bluetooth printer found." else "Select a printer below to print the account slip."
                                        }
                                    }
                                ) { Text("Find Bluetooth printer for account slip") }
                                pairedReceiptPrinters.forEach { printer ->
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = { selectedReceiptPrinter = printer.address }
                                    ) { Text(if (selectedReceiptPrinter == printer.address) "✓ ${printer.name}" else printer.name) }
                                }
                                if (selectedReceiptPrinter != null) {
                                    Button(
                                        enabled = !printingConsumerSlip,
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            printingConsumerSlip = true
                                            scope.launch {
                                                try {
                                                    BluetoothReceiptPrinter.printReceipt(context, selectedReceiptPrinter!!, consumerAccountSlip)
                                                    consumerLoginStatus = "Consumer account slip sent to the Bluetooth printer."
                                                } catch (error: Exception) {
                                                    consumerLoginStatus = error.message ?: "Could not print the account slip."
                                                } finally { printingConsumerSlip = false }
                                            }
                                        }
                                    ) { Text(if (printingConsumerSlip) "Printing account slip…" else "Print consumer account slip") }
                                }
                                TextButton(onClick = { consumerAccountSlip = "" }) { Text("Hide account slip") }
                            }
                        }
                    }
                }
            }
        }
        if (createdConsumerForLogin == null && consumerAccountSlip.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Consumer account slip", style = MaterialTheme.typography.titleMedium)
                    Text(consumerAccountSlip)
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 31 &&
                            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                        ) bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        else {
                            pairedReceiptPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
                            bluetoothPrintStatus = if (pairedReceiptPrinters.isEmpty()) "No paired Bluetooth printer found." else "Select a printer below."
                        }
                    }) { Text("Find Bluetooth printer") }
                    pairedReceiptPrinters.forEach { printer ->
                        OutlinedButton(onClick = { selectedReceiptPrinter = printer.address }) {
                            Text(if (selectedReceiptPrinter == printer.address) "Selected: ${printer.name}" else printer.name)
                        }
                    }
                    if (selectedReceiptPrinter != null) {
                        Button(enabled = !printingConsumerSlip, onClick = {
                            printingConsumerSlip = true
                            scope.launch {
                                try {
                                    BluetoothReceiptPrinter.printReceipt(context, selectedReceiptPrinter!!, consumerAccountSlip)
                                    consumerLoginStatus = "Consumer account slip sent to the Bluetooth printer."
                                } catch (e: Exception) {
                                    consumerLoginStatus = e.message ?: "Could not print the account slip."
                                } finally { printingConsumerSlip = false }
                            }
                        }) { Text(if (printingConsumerSlip) "Printing…" else "Print consumer account slip") }
                    }
                    TextButton(onClick = { consumerAccountSlip = "" }) { Text("Hide account slip") }
                }
            }
        }
        Text("Association consumers", style = MaterialTheme.typography.titleMedium)
        Button(
            enabled = profile != null && profile?.must_change_password == false && !loadingConsumers && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
            onClick = {
                loadingConsumers = true
                consumerStatus = "Loading consumers…"
                scope.launch {
                    try {
                        val token = sessions.accessToken() ?: error("Session expired")
                        if (SupabaseConfiguration.isConfigured()) {
                            val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                            consumers = ApiClient.create(SupabaseConfiguration.projectUrl)
                                .create(SupabaseConsumerManagementApi::class.java)
                                .listConsumers(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                .map { it.toConsumerRecord() }
                        } else {
                            val result = ApiClient.create(backendBaseUrl).create(ConsumerApi::class.java)
                                .listConsumers("Bearer $token", limit = 100)
                            consumers = result.items
                        }
                        consumerStatus = "Loaded ${consumers.size} consumer records from your association."
                    } catch (_: Exception) {
                        consumerStatus = "Could not load consumer records. Confirm your account has consumer.view permission and the backend is reachable."
                    } finally { loadingConsumers = false }
                }
            }
        ) { Text(if (loadingConsumers) "Loading…" else "Load assigned association consumers") }
        if (consumerStatus.isNotBlank()) Text(consumerStatus, style = MaterialTheme.typography.bodySmall)
        if (consumers.isNotEmpty()) {
            OutlinedTextField(
                value = consumerSearch,
                onValueChange = { consumerSearch = it },
                label = { Text("Search by name or account number") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            val filteredConsumers = consumers.filter { consumer ->
                val query = consumerSearch.trim().lowercase()
                query.isEmpty() || consumer.account_number.lowercase().contains(query) ||
                    consumer.first_name.lowercase().contains(query) || consumer.last_name.lowercase().contains(query)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${filteredConsumers.size} of ${consumers.size} consumers", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { sortConsumersByAccount = !sortConsumersByAccount }) {
                    Text(if (sortConsumersByAccount) "Sort: account" else "Sort: name")
                }
            }
            val sortedConsumers = if (sortConsumersByAccount) {
                filteredConsumers.sortedBy { it.account_number.lowercase() }
            } else {
                filteredConsumers.sortedWith(compareBy<ConsumerRecord> { it.last_name.lowercase() }.thenBy { it.first_name.lowercase() })
            }
            LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sortedConsumers) { consumer ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${consumer.account_number} · ${consumer.first_name} ${consumer.last_name}")
                            Text(consumer.address, style = MaterialTheme.typography.bodySmall)
                            Text("ID: ${consumer.id} · ${consumer.status}", style = MaterialTheme.typography.bodySmall)
                            Text(if (consumer.has_selfie) "Selfie: on file" else "Selfie: missing", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = {
                                account = consumer.account_number
                                consumerId = consumer.id
                                selectedConsumerName = "${consumer.first_name} ${consumer.last_name}".trim()
                                consumerStatus = "Selected ${consumer.account_number}. Enter the active billing period ID and readings below."
                            }) { Text("Use for reading") }
                        }
                    }
                }
            }
        }
        }
        if (activeSection == "Staff & Roles" && (profile?.account_type == "association_admin" || profile?.account_type == "staff" || profile?.account_type == "platform_admin")) {
            Divider()
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    showStaffManagement = !showStaffManagement
                    if (showStaffManagement) {
                        loadingStaff = true
                        staffStatus = "Loading association roles and staff…"
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                val associationId = sessions.associationId() ?: profile?.association_id ?: error("No association assigned")
                                if (SupabaseConfiguration.isConfigured()) {
                                    val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                    associationRoles = api.listRoles(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                        .filter { it.name != "Association Admin" }.map { AssociationRoleRecord(it.id,it.name) }
                                    associationStaff = api.listStaff(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                        .map { it.toAssociationStaffRecord() }
                                } else {
                                    val api = ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                    associationRoles = api.listRoles("Bearer $token", associationId).filter { it.name != "Association Admin" }
                                    associationStaff = api.listStaff("Bearer $token")
                                }
                                if (selectedStaffRoleId.isBlank()) selectedStaffRoleId = associationRoles.firstOrNull()?.id.orEmpty()
                                staffStatus = "Loaded ${associationRoles.size} roles and ${associationStaff.size} staff accounts."
                            } catch (_: Exception) {
                                staffStatus = "Could not load staff management data. Confirm staff.create permission and backend connectivity."
                            } finally { loadingStaff = false }
                        }
                    }
                }
            ) { Text(if (showStaffManagement) "Close staff management" else "Manage association staff") }
            if (showStaffManagement) {
                Text("Association staff accounts", style = MaterialTheme.typography.titleMedium)
                Text("Create individual staff logins. Each new staff member must change the temporary password at first sign-in.", style = MaterialTheme.typography.bodySmall)
                if (loadingStaff) CircularProgressIndicator()
                OutlinedTextField(
                    value = newRoleName,
                    onValueChange = { newRoleName = it },
                    label = { Text("New staff role name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    enabled = !creatingRole && newRoleName.trim().length >= 2 && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        creatingRole = true
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                val associationId = profile?.association_id ?: error("No association assigned")
                                val requestedRoleName = newRoleName.trim()
                                if (SupabaseConfiguration.isConfigured()) {
                                    val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                    api.createRole(SupabaseConfiguration.anonKey,"Bearer $token",CreateSupabaseRoleRequest(associationId,requestedRoleName))
                                    associationRoles = api.listRoles(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                        .filter { it.name != "Association Admin" }.map { AssociationRoleRecord(it.id,it.name) }
                                    permissionCatalog = api.permissionCatalog(SupabaseConfiguration.anonKey,"Bearer $token")
                                        .map { PermissionCatalogItem(it.code,it.description) }
                                } else {
                                    val api = ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                    val createdRole = api.createRole("Bearer $token", associationId, AssociationRoleCreateRequest(requestedRoleName))
                                    associationRoles = api.listRoles("Bearer $token", associationId).filter { it.name != "Association Admin" }
                                    permissionCatalog = api.permissionCatalog("Bearer $token")
                                    selectedStaffRoleId = createdRole.id
                                }
                                selectedStaffRoleId = associationRoles.firstOrNull { it.name.equals(requestedRoleName,true) }?.id ?: selectedStaffRoleId
                                selectedRolePermissions = if (requestedRoleName.equals("Treasurer", ignoreCase = true)) {
                                    setOf("consumer.read", "billing.manage", "payment.read", "payment.cash.record",
                                        "payment.verify", "payment.settings.manage", "audit.read", "reading.request")
                                } else emptySet()
                                newRoleName = ""
                                staffStatus = if (requestedRoleName.equals("Treasurer", ignoreCase = true)) {
                                    "Created Treasurer role with recommended payment permissions preselected. Review and save the permissions below."
                                } else "Created role $requestedRoleName. Assign its permissions below before assigning staff."
                            } catch (_: Exception) {
                                staffStatus = "Could not create role. Check for duplicate role names and association admin access."
                            } finally { creatingRole = false }
                        }
                    }
                ) { Text(if (creatingRole) "Creating role…" else "Create staff role") }
                if (associationRoles.isEmpty()) {
                    Text("Create a staff role above before adding staff accounts.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Select staff role", style = MaterialTheme.typography.labelLarge)
                    associationRoles.forEach { role ->
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                selectedStaffRoleId = role.id
                                loadingRolePermissions = true
                                scope.launch {
                                    try {
                                        val token = sessions.accessToken() ?: error("Session expired")
                                        if (SupabaseConfiguration.isConfigured()) {
                                            val associationId = sessions.associationId() ?: error("No association assigned")
                                            val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                            permissionCatalog = api.permissionCatalog(SupabaseConfiguration.anonKey,"Bearer $token")
                                                .map { PermissionCatalogItem(it.code,it.description) }
                                            selectedRolePermissions = api.getRolePermissions(SupabaseConfiguration.anonKey,"Bearer $token",roleFilter="eq.${role.id}")
                                                .mapNotNull { it.permissions?.code }.toSet()
                                        } else {
                                            val api = ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                            permissionCatalog = api.permissionCatalog("Bearer $token")
                                            selectedRolePermissions = api.getRolePermissions("Bearer $token", role.id).permission_codes.toSet()
                                        }
                                    } catch (_: Exception) {
                                        staffStatus = "Could not load permissions for ${role.name}. Check the backend and association admin access."
                                    } finally { loadingRolePermissions = false }
                                }
                            }
                        ) {
                            Text(if (selectedStaffRoleId == role.id) "✓ ${role.name}" else role.name)
                        }
                    }
                    if (selectedStaffRoleId.isNotBlank()) {
                        Divider()
                        Text("Permissions for selected role", style = MaterialTheme.typography.titleSmall)
                        Text("These permissions apply to every staff account assigned this role. Changes are restricted to this association.", style = MaterialTheme.typography.bodySmall)
                        if (loadingRolePermissions) {
                            CircularProgressIndicator()
                        } else {
                            if (permissionCatalog.isEmpty()) {
                                Text("Select the role again to load its permission settings.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                permissionCatalog.forEach { permission ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = permission.code in selectedRolePermissions,
                                            onCheckedChange = { checked ->
                                                selectedRolePermissions = if (checked) selectedRolePermissions + permission.code
                                                else selectedRolePermissions - permission.code
                                            }
                                        )
                                        Column(Modifier.weight(1f).padding(top = 8.dp)) {
                                            Text(permission.description, style = MaterialTheme.typography.bodyMedium)
                                            Text(permission.code, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                Button(
                                    enabled = !savingRolePermissions && !loadingRolePermissions,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        savingRolePermissions = true
                                        scope.launch {
                                            try {
                                                val token = sessions.accessToken() ?: error("Session expired")
                                                if (SupabaseConfiguration.isConfigured()) {
                                                    val associationId = sessions.associationId() ?: error("No association assigned")
                                                    ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                                        .replaceRolePermissions(SupabaseConfiguration.anonKey,"Bearer $token",
                                                            ReplaceSupabaseRolePermissionsRequest(associationId,selectedStaffRoleId,selectedRolePermissions.toList().sorted()))
                                                } else {
                                                    ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                                        .replaceRolePermissions("Bearer $token",selectedStaffRoleId,
                                                            RolePermissionUpdateRequest(selectedRolePermissions.toList().sorted()))
                                                }
                                                staffStatus = "Role permissions saved. All staff assigned this role now follow the updated permissions."
                                            } catch (_: Exception) {
                                                staffStatus = "Could not save role permissions. The association admin account may lack permission or the connection failed."
                                            } finally { savingRolePermissions = false }
                                        }
                                    }
                                ) { Text(if (savingRolePermissions) "Saving permissions…" else "Save role permissions") }
                            }
                        }
                        Divider()
                    }
                    OutlinedTextField(newStaffUsername, { newStaffUsername = it }, label = { Text("Staff username *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    if (!SupabaseConfiguration.isConfigured()) {
                        OutlinedTextField(newStaffPassword, { newStaffPassword = it }, label = { Text("Temporary password (12+ characters) *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    } else {
                        Text("A strong temporary password will be generated automatically and shown once on the printed staff account slip.", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(newStaffFirstName, { newStaffFirstName = it }, label = { Text("First name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(newStaffMiddleName, { newStaffMiddleName = it }, label = { Text("Middle name (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(newStaffLastName, { newStaffLastName = it }, label = { Text("Last name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(
                        enabled = !creatingStaff && newStaffUsername.trim().length >= 4 &&
                            (SupabaseConfiguration.isConfigured() || newStaffPassword.length >= 12) &&
                            newStaffFirstName.isNotBlank() && newStaffLastName.isNotBlank() &&
                            selectedStaffRoleId.isNotBlank() &&
                            (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            creatingStaff = true
                            staffStatus = "Creating individual staff account…"
                            scope.launch {
                                try {
                                    val token = sessions.accessToken() ?: error("Session expired")
                                    if (SupabaseConfiguration.isConfigured()) {
                                        val associationId = sessions.associationId() ?: error("No association assigned")
                                        val temporaryPassword = UUID.randomUUID().toString().replace("-","") + "Aa1!"
                                        val loginEmail = "bws-staff-${UUID.randomUUID()}@example.com"
                                        val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                        val created = api.provisionStaff(SupabaseConfiguration.anonKey,"Bearer $token",
                                            ProvisionSupabaseStaffRequest(associationId,selectedStaffRoleId,loginEmail,temporaryPassword,
                                                newStaffFirstName.trim(),newStaffMiddleName.trim().ifBlank { null },
                                                newStaffLastName.trim(),newStaffUsername.trim()))
                                        val roleName = associationRoles.firstOrNull { it.id == selectedStaffRoleId }?.name.orEmpty()
                                        staffSlip = "BARANGAY WATER SYSTEM\\nSTAFF ACCOUNT SLIP\\nName: ${newStaffFirstName.trim()} ${newStaffLastName.trim()}\\nStaff username: ${newStaffUsername.trim()}\\nLogin email: ${created.email}\\nTemporary password: $temporaryPassword\\nRole: $roleName\\n\\nChange this password immediately after first sign-in. Keep this slip private."
                                        associationStaff = api.listStaff(SupabaseConfiguration.anonKey,"Bearer $token",associationFilter="eq.$associationId")
                                            .map { it.toAssociationStaffRecord() }
                                    } else {
                                        val api = ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                        val created = api.createStaff("Bearer $token", StaffCreateRequest(
                                            username = newStaffUsername.trim(), temporary_password = newStaffPassword,
                                            first_name = newStaffFirstName.trim(), middle_name = newStaffMiddleName.trim().ifBlank { null },
                                            last_name = newStaffLastName.trim(), role_id = selectedStaffRoleId
                                        ))
                                        staffSlip = "STAFF ACCOUNT SLIP\\nName: ${newStaffFirstName.trim()} ${newStaffLastName.trim()}\\nUsername: ${created.username}\\nTemporary password: ${newStaffPassword}\\nRole: ${created.role}\\n\\nChange this password immediately after first sign-in."
                                        associationStaff = api.listStaff("Bearer $token")
                                    }
                                    newStaffUsername = ""; newStaffPassword = ""; newStaffFirstName = ""
                                    newStaffMiddleName = ""; newStaffLastName = ""
                                    staffStatus = "Staff account created successfully. Give the account slip privately to the staff member."
                                } catch (_: Exception) {
                                    staffStatus = "Staff account creation failed. Check username uniqueness, role selection, required fields, staff.create permission, and connection."
                                } finally { creatingStaff = false }
                            }
                        }
                    ) { Text(if (creatingStaff) "Creating…" else "Create staff account") }
                }
                if (staffSlip.isNotBlank()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("New staff account slip", style = MaterialTheme.typography.titleSmall)
                            Text(staffSlip, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { staffSlip = "" }) { Text("Hide account slip") }
                        }
                    }
                }
                if (staffStatus.isNotBlank()) Text(staffStatus, style = MaterialTheme.typography.bodySmall)
                Text("Current staff (${associationStaff.size})", style = MaterialTheme.typography.titleSmall)
                associationStaff.forEach { member ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${member.first_name} ${member.last_name} · ${member.username}")
                            Text("Role: ${member.role} · ${if (member.is_active) "Active" else "Inactive"}", style = MaterialTheme.typography.bodySmall)
                            if (member.must_change_password) Text("Temporary password change required", style = MaterialTheme.typography.bodySmall)
                            if (member.is_active) {
                                TextButton(onClick = { staffPendingDeactivation = member }) {
                                    Text("Deactivate staff account", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (staffPendingDeactivation != null) {
            AlertDialog(
                onDismissRequest = { if (!deactivatingStaff) staffPendingDeactivation = null },
                title = { Text("Deactivate staff account?") },
                text = { Text("This will prevent ${staffPendingDeactivation?.username} from signing in. Existing readings and payment audit records will remain.") },
                confirmButton = {
                    TextButton(
                        enabled = !deactivatingStaff,
                        onClick = {
                            val target = staffPendingDeactivation ?: return@TextButton
                            deactivatingStaff = true
                            scope.launch {
                                try {
                                    val token = sessions.accessToken() ?: error("Session expired")
                                    if (SupabaseConfiguration.isConfigured()) {
                                        val associationId = sessions.associationId() ?: error("No association assigned")
                                        val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseStaffManagementApi::class.java)
                                        api.deactivateStaff(SupabaseConfiguration.anonKey,"Bearer $token",
                                            DeactivateSupabaseStaffRequest(associationId,target.id))
                                        associationStaff = api.listStaff(SupabaseConfiguration.anonKey,"Bearer $token",
                                            associationFilter="eq.$associationId").map { it.toAssociationStaffRecord() }
                                    } else {
                                        val api = ApiClient.create(backendBaseUrl).create(StaffApi::class.java)
                                        api.deactivateStaff("Bearer $token", target.id)
                                        associationStaff = api.listStaff("Bearer $token")
                                    }
                                    staffStatus = "Deactivated ${target.username}. Existing audit records were preserved."
                                    staffPendingDeactivation = null
                                } catch (_: Exception) {
                                    staffStatus = "Could not deactivate this staff account. Check staff.deactivate permission and backend connection."
                                } finally { deactivatingStaff = false }
                            }
                        }
                    ) { Text(if (deactivatingStaff) "Deactivating…" else "Deactivate") }
                },
                dismissButton = {
                    TextButton(
                        enabled = !deactivatingStaff,
                        onClick = { staffPendingDeactivation = null }
                    ) { Text("Cancel") }
                }
            )
        }
        if (activeSection == "Settings" && profile != null && profile?.association_id != null && profile?.must_change_password == false) {
            Divider()
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    showPaymentSettings = !showPaymentSettings
                    if (showPaymentSettings) {
                        loadingPaymentSettings = true
                        paymentSettingsStatus = "Loading association payment accounts…"
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                if (SupabaseConfiguration.isConfigured()) {
                                    val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                    val settings = ApiClient.create(SupabaseConfiguration.projectUrl)
                                        .create(SupabasePaymentSettingsApi::class.java)
                                        .getSettings(SupabaseConfiguration.anonKey, "Bearer $token", associationFilter = "eq.$associationId")
                                        .firstOrNull()
                                    gcashAccountNumber = settings?.gcash_number.orEmpty()
                                    mayaAccountNumber = settings?.maya_number.orEmpty()
                                    paymentSettingsStatus = "Association payment accounts loaded."
                                } else {
                                    val settings = ApiClient.create(backendBaseUrl)
                                        .create(PaymentSettingsApi::class.java)
                                        .getAccountSettings("Bearer $token")
                                    gcashAccountNumber = settings.gcash_number.orEmpty()
                                    mayaAccountNumber = settings.maya_number.orEmpty()
                                    paymentSettingsStatus = "Payment accounts loaded for ${settings.association_name}."
                                }
                            } catch (_: Exception) {
                                paymentSettingsStatus = "Access denied or unable to load settings. This account needs payment.settings.manage permission."
                            } finally { loadingPaymentSettings = false }
                        }
                    }
                }
            ) { Text(if (showPaymentSettings) "Close payment account settings" else "Treasurer · GCash and Maya settings") }
            if (showPaymentSettings) {
                Text("Association online payment accounts", style = MaterialTheme.typography.titleMedium)
                Text("Enter only the GCash and/or Maya number owned or officially designated by this association. Consumers will use these details to pay the association directly.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = gcashAccountNumber,
                    onValueChange = { gcashAccountNumber = it },
                    label = { Text("Association GCash number") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = mayaAccountNumber,
                    onValueChange = { mayaAccountNumber = it },
                    label = { Text("Association Maya number") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    enabled = !loadingPaymentSettings && !savingPaymentSettings && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        savingPaymentSettings = true
                        paymentSettingsStatus = "Saving payment account settings…"
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                if (SupabaseConfiguration.isConfigured()) {
                                    val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                    ApiClient.create(SupabaseConfiguration.projectUrl)
                                        .create(SupabasePaymentSettingsApi::class.java)
                                        .saveSettings(SupabaseConfiguration.anonKey, "Bearer $token",
                                            SaveSupabasePaymentSettingsRequest(
                                                p_association_id = associationId,
                                                p_gcash_number = gcashAccountNumber.trim().ifBlank { null },
                                                p_maya_number = mayaAccountNumber.trim().ifBlank { null }
                                            ))
                                } else {
                                    ApiClient.create(backendBaseUrl)
                                        .create(PaymentSettingsApi::class.java)
                                        .updateAccountSettings(
                                            "Bearer $token",
                                            PaymentAccountSettingsUpdate(
                                                gcash_number = gcashAccountNumber.trim().ifBlank { null },
                                                maya_number = mayaAccountNumber.trim().ifBlank { null }
                                            )
                                        )
                                }
                                paymentSettingsStatus = "GCash and Maya account settings saved for this association."
                            } catch (_: Exception) {
                                paymentSettingsStatus = "Could not save. Check number format and confirm payment.settings.manage permission."
                            } finally { savingPaymentSettings = false }
                        }
                    }
                ) { Text(if (savingPaymentSettings) "Saving…" else "Save association payment accounts") }
                if (loadingPaymentSettings) CircularProgressIndicator()
                if (paymentSettingsStatus.isNotBlank()) Text(paymentSettingsStatus, style = MaterialTheme.typography.bodySmall)
                Text("Online payments are limited to GCash and Maya. Meter readers must not collect or record electronic payments.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (activeSection == "Billing" && profile != null && profile?.association_id != null && profile?.must_change_password == false) {
            Divider()
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    showPaymentOperations = !showPaymentOperations
                    if (showPaymentOperations) {
                        loadingPaymentOperations = true
                        paymentOperationsStatus = "Loading outstanding bills and pending online payments…"
                        scope.launch {
                            try {
                                val token = sessions.accessToken() ?: error("Session expired")
                                if (SupabaseConfiguration.isConfigured()) {
                                    val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                    val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java)
                                    outstandingBills = api.outstandingBills(SupabaseConfiguration.anonKey, "Bearer $token",
                                        associationFilter = "eq.$associationId").map { b ->
                                        OutstandingBillRecord(b.bill_id,b.consumer_id,b.account_number,b.consumer_name,b.billing_period_id,
                                            b.total_amount,b.amount_paid,b.balance,b.due_at,b.status)
                                    }
                                    pendingOnlinePayments = api.pendingElectronicPayments(SupabaseConfiguration.anonKey, "Bearer $token",
                                        associationFilter = "eq.$associationId").map { p ->
                                        PendingOnlinePaymentRecord(p.payment_id,p.consumer_id,p.account_number,p.consumer_name,p.amount,
                                            p.method,p.transaction_reference,p.proof_reference,p.has_proof_image,p.received_at,p.recorded_by_user_id)
                                    }
                                } else {
                                    val api = ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                    outstandingBills = api.outstandingBills("Bearer $token").items
                                    try { pendingOnlinePayments = api.pendingOnlinePayments("Bearer $token") }
                                    catch (_: Exception) { pendingOnlinePayments = emptyList() }
                                }
                                paymentOperationsStatus = "Loaded ${outstandingBills.size} outstanding bills and ${pendingOnlinePayments.size} pending online payments. Available actions depend on your assigned permissions."
                            } catch (_: Exception) {
                                paymentOperationsStatus = "Could not load payment data. Check your payment access and backend connection."
                            } finally { loadingPaymentOperations = false }
                        }
                    }
                }
            ) { Text(if (showPaymentOperations) "Close payment collection" else "Treasurer · Payment collection and verification") }
            if (showPaymentOperations) {
                Text("Outstanding bills", style = MaterialTheme.typography.titleMedium)
                if (loadingPaymentOperations) CircularProgressIndicator()
                if (outstandingBills.isEmpty()) {
                    Text("No outstanding bills loaded.", style = MaterialTheme.typography.bodySmall)
                } else {
                    outstandingBills.forEach { bill ->
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                selectedPaymentBill = bill
                                billPenaltyHistory = emptyList()
                                billPenaltyHistoryStatus = ""
                                paymentAmount = bill.balance
                                paymentOperationsStatus = "Selected ${bill.account_number} · ${bill.billing_period_id.take(8)}. Remaining balance ₱${bill.balance}."
                            }
                        ) {
                            Text("${bill.account_number} · ${bill.consumer_name} · Balance ₱${bill.balance}")
                        }
                    }
                }
                selectedPaymentBill?.let { bill ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Selected bill: ${bill.account_number}", style = MaterialTheme.typography.titleSmall)
                            Text("Outstanding balance: ₱${bill.balance}")
                            Divider()
                            Text("Add manual penalty", style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                value = manualPenaltyAmount,
                                onValueChange = { manualPenaltyAmount = it },
                                label = { Text("Penalty amount (₱)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = manualPenaltyReason,
                                onValueChange = { manualPenaltyReason = it },
                                label = { Text("Reason (required)") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2
                            )
                            Button(
                                enabled = !savingManualPenalty &&
                                    manualPenaltyAmount.toBigDecimalOrNull()?.let { it > java.math.BigDecimal.ZERO } == true &&
                                    manualPenaltyReason.trim().length >= 3 && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    savingManualPenalty = true
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            if (SupabaseConfiguration.isConfigured()) {
                                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                val api = ApiClient.create(SupabaseConfiguration.projectUrl)
                                                    .create(ph.barangaywatersystem.network.SupabaseBillPenaltyApi::class.java)
                                                api.addManualPenalty(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    ph.barangaywatersystem.network.SupabaseManualBillPenaltyRequest(
                                                        p_bill_id = bill.bill_id,
                                                        p_amount = manualPenaltyAmount.toBigDecimal().toPlainString(),
                                                        p_description = manualPenaltyReason.trim()
                                                    ))
                                                val paymentApi = ApiClient.create(SupabaseConfiguration.projectUrl)
                                                    .create(SupabasePaymentOperationsApi::class.java)
                                                outstandingBills = paymentApi.outstandingBills(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    associationFilter = "eq.$associationId").map { x ->
                                                    OutstandingBillRecord(x.bill_id,x.consumer_id,x.account_number,x.consumer_name,x.billing_period_id,
                                                        x.total_amount,x.amount_paid,x.balance,x.due_at,x.status)
                                                }
                                            } else {
                                                ApiClient.create(backendBaseUrl)
                                                    .create(ph.barangaywatersystem.network.BillingApi::class.java)
                                                    .addManualPenalty("Bearer $token", ph.barangaywatersystem.network.ManualBillPenaltyRequest(
                                                        bill_id = bill.bill_id,
                                                        amount = manualPenaltyAmount.toBigDecimal().toPlainString(),
                                                        reason = manualPenaltyReason.trim()
                                                    ))
                                                outstandingBills = ApiClient.create(backendBaseUrl)
                                                    .create(PaymentApi::class.java).outstandingBills("Bearer $token").items
                                            }
                                            selectedPaymentBill = outstandingBills.firstOrNull { it.bill_id == bill.bill_id }
                                            manualPenaltyAmount = ""
                                            manualPenaltyReason = ""
                                            manualPenaltyStatus = "Manual penalty recorded; outstanding balance refreshed."
                                        } catch (_: Exception) {
                                            manualPenaltyStatus = "Could not add penalty. Check billing.configure permission, reason, bill status, and connection."
                                        } finally { savingManualPenalty = false }
                                    }
                                }
                            ) { Text(if (savingManualPenalty) "Adding…" else "Add penalty to this bill") }
                            if (manualPenaltyStatus.isNotBlank()) Text(manualPenaltyStatus, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                enabled = !loadingBillPenaltyHistory && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    loadingBillPenaltyHistory = true
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            if (SupabaseConfiguration.isConfigured()) {
                                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                val result = ApiClient.create(SupabaseConfiguration.projectUrl)
                                                    .create(ph.barangaywatersystem.network.SupabaseBillPenaltyApi::class.java)
                                                    .listBillPenalties(SupabaseConfiguration.anonKey, "Bearer $token",
                                                        associationFilter = "eq.$associationId", billFilter = "eq.${bill.bill_id}")
                                                billPenaltyHistory = result.map { p ->
                                                    ph.barangaywatersystem.network.BillPenaltyItem(p.id,p.amount,p.penalty_type,
                                                        p.description,p.days_overdue,p.created_by_user_id,p.created_at)
                                                }
                                                val penaltyTotal = result.sumOf { it.amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO }
                                                val balance = (bill.total_amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) +
                                                    penaltyTotal - (bill.amount_paid.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
                                                billPenaltyHistoryStatus = "Penalty history loaded · total ₱${penaltyTotal.setScale(2, java.math.RoundingMode.HALF_UP)} · balance ₱${balance.max(java.math.BigDecimal.ZERO).setScale(2, java.math.RoundingMode.HALF_UP)}."
                                            } else {
                                                val result = ApiClient.create(backendBaseUrl)
                                                    .create(ph.barangaywatersystem.network.BillingApi::class.java)
                                                    .listBillPenalties("Bearer $token", bill.bill_id)
                                                billPenaltyHistory = result.items
                                                billPenaltyHistoryStatus = "Penalty history loaded · total ₱${result.penalty_total} · balance ₱${result.balance}."
                                            }
                                        } catch (_: Exception) {
                                            billPenaltyHistoryStatus = "Could not load penalty history. Check billing.view permission and connection."
                                        } finally { loadingBillPenaltyHistory = false }
                                    }
                                }
                            ) { Text(if (loadingBillPenaltyHistory) "Loading penalty history…" else "View penalty history and balance") }
                            if (billPenaltyHistoryStatus.isNotBlank()) Text(billPenaltyHistoryStatus, style = MaterialTheme.typography.bodySmall)
                            billPenaltyHistory.forEach { penalty ->
                                Text("₱${penalty.amount} · ${penalty.penalty_type} · ${penalty.description ?: "No description"}", style = MaterialTheme.typography.bodySmall)
                            }

                            OutlinedTextField(
                                value = paymentAmount,
                                onValueChange = { paymentAmount = it },
                                label = { Text("Payment amount (₱)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                enabled = canRecordCashPayment && !submittingPayment && paymentAmount.toBigDecimalOrNull()?.let { it > java.math.BigDecimal.ZERO && it <= (bill.balance.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) } == true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    submittingPayment = true
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            if (SupabaseConfiguration.isConfigured()) {
                                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java)
                                                val recorded = api.recordCashPayment(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    RecordSupabaseCashPaymentRequest(associationId,bill.consumer_id,bill.bill_id,paymentAmount,
                                                        UUID.randomUUID().toString(),"Cash collected in the meter-reader/treasurer app"))
                                                val paymentId = recorded["payment_id"]?.toString() ?: error("Server did not return a payment ID.")
                                                val officialReceipt = api.getOfficialReceipt(SupabaseConfiguration.anonKey,"Bearer $token",
                                                    paymentFilter="eq.$paymentId").firstOrNull()?.receipt_number ?: "Not available"
                                                paymentReceiptText = buildString {
                                                    appendLine("BARANGAY WATER SYSTEM")
                                                    appendLine("Official Receipt No.: $officialReceipt")
                                                    appendLine("DIGITAL CASH PAYMENT RECEIPT")
                                                    appendLine("Payment ID: $paymentId")
                                                    appendLine("Consumer: ${bill.consumer_name}")
                                                    appendLine("Account: ${bill.account_number}")
                                                    appendLine("Amount: PHP $paymentAmount")
                                                    appendLine("Method: CASH")
                                                    appendLine("Status: VERIFIED")
                                                    appendLine("Recorded by: ${sessions.username().orEmpty()}")
                                                    appendLine("Bill ID: ${bill.bill_id}")
                                                }
                                                outstandingBills = api.outstandingBills(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    associationFilter = "eq.$associationId").map { x ->
                                                    OutstandingBillRecord(x.bill_id,x.consumer_id,x.account_number,x.consumer_name,x.billing_period_id,
                                                        x.total_amount,x.amount_paid,x.balance,x.due_at,x.status)
                                                }
                                            } else {
                                                val api = ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                                val recorded = api.recordCashPayment("Bearer $token", CashPaymentRequest(bill.consumer_id, bill.bill_id, paymentAmount))
                                                val receipt = api.getReceipt("Bearer $token", recorded.payment_id)
                                                paymentReceiptText = buildString {
                                                    appendLine(receipt.association_name)
                                                    appendLine("OFFICIAL PAYMENT RECEIPT")
                                                    appendLine("Receipt: ${receipt.receipt_number}")
                                                    appendLine("Consumer: ${receipt.consumer_name}")
                                                    appendLine("Account: ${receipt.account_number}")
                                                    appendLine("Amount: PHP ${receipt.amount}")
                                                    appendLine("Method: ${receipt.method.uppercase()}")
                                                    appendLine("Status: ${receipt.status.uppercase()}")
                                                    appendLine("Recorded by: ${receipt.recorded_by}")
                                                    receipt.allocations.forEach { appendLine("Bill ${it.period_code}: PHP ${it.amount_applied}") }
                                                }
                                                outstandingBills = api.outstandingBills("Bearer $token").items
                                            }
                                            selectedPaymentBill = null
                                            paymentAmount = ""
                                            paymentOperationsStatus = "Cash payment recorded. Digital receipt generated and bill balance updated."
                                        } catch (_: Exception) {
                                            paymentOperationsStatus = "Cash payment was not recorded. Check payment.record permission, amount, bill balance, and connection."
                                        } finally { submittingPayment = false }
                                    }
                                }
                            ) { Text(if (submittingPayment) "Recording…" else "Record cash payment") }
                            Divider()
                            Text("Record a reported GCash or Maya transfer for verification", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onlinePaymentMethod = "gcash" }) { Text(if (onlinePaymentMethod == "gcash") "✓ GCash" else "GCash") }
                                OutlinedButton(onClick = { onlinePaymentMethod = "maya" }) { Text(if (onlinePaymentMethod == "maya") "✓ Maya" else "Maya") }
                            }
                            OutlinedTextField(
                                value = onlineTransactionReference,
                                onValueChange = { onlineTransactionReference = it },
                                label = { Text("Transaction reference *") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                enabled = canSubmitElectronicPayment && !submittingPayment && onlineTransactionReference.trim().length >= 3 &&
                                    paymentAmount.toBigDecimalOrNull()?.let { it > java.math.BigDecimal.ZERO && it <= (bill.balance.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) } == true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    submittingPayment = true
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            if (SupabaseConfiguration.isConfigured()) {
                                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java)
                                                api.submitElectronicPayment(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    SubmitSupabaseElectronicPaymentRequest(
                                                        p_association_id = associationId,
                                                        p_consumer_id = bill.consumer_id,
                                                        p_bill_id = bill.bill_id,
                                                        p_amount = paymentAmount,
                                                        p_method = onlinePaymentMethod,
                                                        p_transaction_reference = onlineTransactionReference.trim(),
                                                        p_proof_storage_path = null,
                                                        p_client_transaction_id = UUID.randomUUID().toString()
                                                    ))
                                                pendingOnlinePayments = api.pendingElectronicPayments(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    associationFilter = "eq.$associationId").map { p ->
                                                    PendingOnlinePaymentRecord(p.payment_id,p.consumer_id,p.account_number,p.consumer_name,p.amount,
                                                        p.method,p.transaction_reference,p.proof_reference,p.has_proof_image,p.received_at,p.recorded_by_user_id)
                                                }
                                            } else {
                                                val api = ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                                api.addOnlinePaymentForVerification("Bearer $token", OnlinePaymentEntryRequest(
                                                    consumer_id = bill.consumer_id,
                                                    amount = paymentAmount,
                                                    method = onlinePaymentMethod,
                                                    transaction_reference = onlineTransactionReference.trim()
                                                ))
                                                pendingOnlinePayments = api.pendingOnlinePayments("Bearer $token")
                                            }
                                            onlineTransactionReference = ""
                                            paymentOperationsStatus = "Online payment submitted to the verification queue. Do not mark it paid until the transfer is checked."
                                        } catch (_: Exception) {
                                            paymentOperationsStatus = "Could not submit online payment. Check your submission access, transaction reference, and connection."
                                        } finally { submittingPayment = false }
                                    }
                                }
                            ) { Text(if (submittingPayment) "Submitting…" else "Submit online payment for verification") }
                        }
                    }
                }
                Divider()
                Text("Pending GCash / Maya verification", style = MaterialTheme.typography.titleMedium)
                if (pendingOnlinePayments.isEmpty()) {
                    Text("No pending online payments are available, or your account cannot view the verification queue.", style = MaterialTheme.typography.bodySmall)
                }
                pendingOnlinePayments.forEach { pending ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${pending.account_number} · ${pending.consumer_name}", style = MaterialTheme.typography.titleSmall)
                            Text("${pending.method.uppercase()} · ₱${pending.amount} · Ref: ${pending.transaction_reference.orEmpty()}")
                            Text("Submitted by staff ID: ${pending.recorded_by_user_id}", style = MaterialTheme.typography.bodySmall)
                            if (pending.has_proof_image) {
                                TextButton(
                                    enabled = loadingPaymentProofId.isBlank(),
                                    onClick = {
                                        loadingPaymentProofId = pending.payment_id
                                        scope.launch {
                                            try {
                                                val token = sessions.accessToken() ?: error("Session expired")
                                                val bytes = if (SupabaseConfiguration.isConfigured()) {
                                                    val proofPath = pending.proof_reference ?: error("No private proof path is available.")
                                                    ApiClient.create(SupabaseConfiguration.projectUrl)
                                                        .create(SupabaseStorageApi::class.java)
                                                        .downloadPrivateObject(SupabaseConfiguration.anonKey,"Bearer $token","payment-proofs",proofPath).bytes()
                                                } else {
                                                    ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                                        .getPaymentProof("Bearer $token", pending.payment_id).bytes()
                                                }
                                                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                    ?: error("The uploaded screenshot could not be displayed.")
                                                paymentProofImages = paymentProofImages + (pending.payment_id to bitmap.asImageBitmap())
                                                paymentOperationsStatus = "Payment screenshot loaded securely."
                                            } catch (_: Exception) {
                                                paymentOperationsStatus = "Unable to load payment screenshot. Check payment.verify permission and connection."
                                            } finally { loadingPaymentProofId = "" }
                                        }
                                    }
                                ) { Text(if (loadingPaymentProofId == pending.payment_id) "Loading screenshot…" else "View payment screenshot") }
                                paymentProofImages[pending.payment_id]?.let { proof ->
                                    Image(
                                        bitmap = proof,
                                        contentDescription = "Consumer payment screenshot",
                                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                                    )
                                }
                            } else {
                                Text("No screenshot attached. Verify using the transaction reference and transfer records.", style = MaterialTheme.typography.bodySmall)
                            }
                            val matchingBills = outstandingBills.filter { it.consumer_id == pending.consumer_id }
                            if (matchingBills.isEmpty()) {
                                Text("No outstanding bill is available for this consumer. Resolve the bill before confirming payment.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                matchingBills.forEach { bill ->
                                    TextButton(
                                        enabled = canVerifyElectronicPayment && verifyingPaymentId.isBlank(),
                                        onClick = {
                                            verifyingPaymentId = pending.payment_id
                                            scope.launch {
                                                try {
                                                    val token = sessions.accessToken() ?: error("Session expired")
                                                    if (SupabaseConfiguration.isConfigured()) {
                                                        val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                        val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java)
                                                        api.reviewElectronicPaymentForBill(SupabaseConfiguration.anonKey, "Bearer $token",
                                                            ReviewSupabaseElectronicPaymentForBillRequest(pending.payment_id,bill.bill_id,true,
                                                                "Transfer checked and confirmed by treasurer."))
                                                        val officialReceipt = api.getOfficialReceipt(SupabaseConfiguration.anonKey,"Bearer $token",
                                                            paymentFilter="eq.${pending.payment_id}").firstOrNull()?.receipt_number ?: "Not available"
                                                        paymentReceiptText = buildString {
                                                            appendLine("BARANGAY WATER SYSTEM")
                                                            appendLine("Official Receipt No.: $officialReceipt")
                                                            appendLine("DIGITAL PAYMENT RECEIPT")
                                                            appendLine("Payment ID: ${pending.payment_id}")
                                                            appendLine("Consumer: ${pending.consumer_name}")
                                                            appendLine("Account: ${pending.account_number}")
                                                            appendLine("Amount: PHP ${pending.amount}")
                                                            appendLine("Method: ${pending.method.uppercase()}")
                                                            appendLine("Status: VERIFIED")
                                                            appendLine("Transaction ref: ${pending.transaction_reference.orEmpty()}")
                                                            appendLine("Verified by: ${sessions.username().orEmpty()}")
                                                            appendLine("Bill ID: ${bill.bill_id}")
                                                        }
                                                        pendingOnlinePayments = api.pendingElectronicPayments(SupabaseConfiguration.anonKey, "Bearer $token",
                                                            associationFilter = "eq.$associationId").map { p ->
                                                            PendingOnlinePaymentRecord(p.payment_id,p.consumer_id,p.account_number,p.consumer_name,p.amount,
                                                                p.method,p.transaction_reference,p.proof_reference,p.has_proof_image,p.received_at,p.recorded_by_user_id)
                                                        }
                                                        outstandingBills = api.outstandingBills(SupabaseConfiguration.anonKey, "Bearer $token",
                                                            associationFilter = "eq.$associationId").map { x ->
                                                            OutstandingBillRecord(x.bill_id,x.consumer_id,x.account_number,x.consumer_name,x.billing_period_id,
                                                                x.total_amount,x.amount_paid,x.balance,x.due_at,x.status)
                                                        }
                                                    } else {
                                                        val api = ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                                        api.verifyOnlinePayment("Bearer $token", pending.payment_id, PaymentVerificationRequest(true, bill.bill_id, "Transfer checked and confirmed by treasurer."))
                                                        val receipt = api.getReceipt("Bearer $token", pending.payment_id)
                                                        paymentReceiptText = buildString {
                                                            appendLine(receipt.association_name)
                                                            appendLine("OFFICIAL PAYMENT RECEIPT")
                                                            appendLine("Receipt: ${receipt.receipt_number}")
                                                            appendLine("Consumer: ${receipt.consumer_name}")
                                                            appendLine("Account: ${receipt.account_number}")
                                                            appendLine("Amount: PHP ${receipt.amount}")
                                                            appendLine("Method: ${receipt.method.uppercase()}")
                                                            appendLine("Status: ${receipt.status.uppercase()}")
                                                            appendLine("Transaction ref: ${receipt.transaction_reference.orEmpty()}")
                                                            appendLine("Verified by: ${receipt.verified_by.orEmpty()}")
                                                            receipt.allocations.forEach { appendLine("Bill ${it.period_code}: PHP ${it.amount_applied}") }
                                                        }
                                                        pendingOnlinePayments = api.pendingOnlinePayments("Bearer $token")
                                                        outstandingBills = api.outstandingBills("Bearer $token").items
                                                    }
                                                    paymentOperationsStatus = "Online payment verified, allocated, and digital receipt generated."
                                                } catch (_: Exception) {
                                                    paymentOperationsStatus = "Verification failed. Check transfer evidence, remaining bill balance, and payment.verify permission."
                                                } finally { verifyingPaymentId = "" }
                                            }
                                        }
                                    ) { Text("Verify for bill · Balance ₱${bill.balance}") }
                                }
                            }
                            TextButton(
                                enabled = verifyingPaymentId.isBlank(),
                                onClick = {
                                    verifyingPaymentId = pending.payment_id
                                    scope.launch {
                                        try {
                                            val token = sessions.accessToken() ?: error("Session expired")
                                            if (SupabaseConfiguration.isConfigured()) {
                                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                                val api = ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabasePaymentOperationsApi::class.java)
                                                api.reviewElectronicPayment(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    ReviewSupabaseElectronicPaymentRequest(
                                                        p_payment_id = pending.payment_id,
                                                        p_approve = false,
                                                        p_note = "Transfer could not be verified."
                                                    ))
                                                pendingOnlinePayments = api.pendingElectronicPayments(SupabaseConfiguration.anonKey, "Bearer $token",
                                                    associationFilter = "eq.$associationId").map { p ->
                                                    PendingOnlinePaymentRecord(p.payment_id,p.consumer_id,p.account_number,p.consumer_name,p.amount,
                                                        p.method,p.transaction_reference,p.proof_reference,p.has_proof_image,p.received_at,p.recorded_by_user_id)
                                                }
                                            } else {
                                                val api = ApiClient.create(backendBaseUrl).create(PaymentApi::class.java)
                                                api.verifyOnlinePayment("Bearer $token", pending.payment_id, PaymentVerificationRequest(false, null, "Transfer could not be verified."))
                                                pendingOnlinePayments = api.pendingOnlinePayments("Bearer $token")
                                            }
                                            paymentOperationsStatus = "Online payment rejected. The record and reviewer remain in the audit history."
                                        } catch (_: Exception) {
                                            paymentOperationsStatus = "Could not reject payment. Check payment.verify permission and connection."
                                        } finally { verifyingPaymentId = "" }
                                    }
                                }
                            ) { Text("Reject / not verified", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                if (paymentOperationsStatus.isNotBlank()) Text(paymentOperationsStatus, style = MaterialTheme.typography.bodySmall)
                if (paymentReceiptText.isNotBlank()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Digital payment receipt", style = MaterialTheme.typography.titleMedium)
                            Text(paymentReceiptText, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= 31 &&
                                        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        pairedReceiptPrinters = BluetoothReceiptPrinter.pairedPrinters(context)
                                        bluetoothPrintStatus = if (pairedReceiptPrinters.isEmpty()) {
                                            "No paired Bluetooth printer found. Pair your printer in Android Bluetooth settings first."
                                        } else "Select a paired printer below."
                                    }
                                }
                            ) { Text("Find paired Bluetooth receipt printers") }
                            pairedReceiptPrinters.forEach { printer ->
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { selectedReceiptPrinter = printer.address }
                                ) {
                                    Text(if (selectedReceiptPrinter == printer.address) "✓ ${printer.name}" else printer.name)
                                }
                            }
                            if (selectedReceiptPrinter != null) {
                                Button(
                                    enabled = !printingReceipt,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        printingReceipt = true
                                        scope.launch {
                                            try {
                                                BluetoothReceiptPrinter.printReceipt(context, selectedReceiptPrinter!!, paymentReceiptText)
                                                bluetoothPrintStatus = "Receipt sent to the selected Bluetooth printer."
                                            } catch (error: Exception) {
                                                bluetoothPrintStatus = error.message ?: "Could not print. Check printer power, pairing, and paper."
                                            } finally { printingReceipt = false }
                                        }
                                    }
                                ) { Text(if (printingReceipt) "Printing…" else "Print receipt via Bluetooth") }
                            }
                            if (bluetoothPrintStatus.isNotBlank()) Text(bluetoothPrintStatus, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("Cash payments are recorded by the signed-in staff member. Meter readers must not record GCash or Maya transfers. Online payments remain pending until a Treasurer verifies them.", style = MaterialTheme.typography.bodySmall)
            }
        }
        }
        if (activeSection == "Meter Readings" && profile != null && profile?.must_change_password == false) {
        Divider()
        Divider()
        Text("Billing period", style = MaterialTheme.typography.titleMedium)
        Button(
            enabled = profile != null && profile?.must_change_password == false && !loadingPeriods && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
            onClick = {
                loadingPeriods = true
                billingPeriodStatus = "Loading billing periods…"
                scope.launch {
                    try {
                        val token = sessions.accessToken() ?: error("Session expired")
                        if (SupabaseConfiguration.isConfigured()) {
                            val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                            billingPeriods = ApiClient.create(SupabaseConfiguration.projectUrl)
                                .create(SupabaseReadingQueryApi::class.java)
                                .listBillingPeriods(SupabaseConfiguration.anonKey, "Bearer $token", associationFilter = "eq.$associationId")
                        } else {
                            val response = ApiClient.create(backendBaseUrl).create(BillingPeriodApi::class.java)
                                .listBillingPeriods("Bearer $token")
                            billingPeriods = response.items
                        }
                        billingPeriodStatus = "Loaded ${billingPeriods.size} periods for your association."
                    } catch (_: Exception) {
                        billingPeriodStatus = "Could not load periods. Confirm reading.view permission and backend connectivity."
                    } finally { loadingPeriods = false }
                }
            }
        ) { Text(if (loadingPeriods) "Loading periods…" else "Load billing periods") }
        if (billingPeriodStatus.isNotBlank()) Text(billingPeriodStatus, style = MaterialTheme.typography.bodySmall)
        if (billingPeriods.isNotEmpty()) {
            LazyColumn(Modifier.heightIn(max = 160.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(billingPeriods) { period ->
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            periodId = period.id
                            billingPeriodStatus = "Selected ${period.period_code} (${period.status})."
                        }
                    ) { Text("${period.period_code} · ${period.status}") }
                }
            }
        }
        if (periodId.isNotBlank()) {
            Button(
                enabled = profile != null && profile?.must_change_password == false && !loadingOutstanding && (SupabaseConfiguration.isConfigured() || backendBaseUrl.isNotBlank()),
                onClick = {
                    loadingOutstanding = true
                    outstandingStatus = "Loading outstanding readings…"
                    scope.launch {
                        try {
                            val token = sessions.accessToken() ?: error("Session expired")
                            outstandingConsumers = if (SupabaseConfiguration.isConfigured()) {
                                val associationId = sessions.associationId() ?: error("No active association is linked to this account.")
                                ApiClient.create(SupabaseConfiguration.projectUrl)
                                    .create(SupabaseReadingQueryApi::class.java)
                                    .listOutstanding(SupabaseConfiguration.anonKey, "Bearer $token",
                                        associationFilter = "eq.$associationId", periodFilter = "eq.$periodId")
                            } else {
                                ApiClient.create(backendBaseUrl).create(OutstandingReadingsApi::class.java)
                                    .listOutstanding("Bearer $token", periodId)
                            }
                            outstandingStatus = "Found ${outstandingConsumers.size} outstanding readings in this period."
                        } catch (_: Exception) {
                            outstandingStatus = "Could not load outstanding readings. Check period selection and reading.view permission."
                        } finally { loadingOutstanding = false }
                    }
                }
            ) { Text(if (loadingOutstanding) "Loading…" else "Load outstanding readings") }
            if (outstandingStatus.isNotBlank()) Text(outstandingStatus, style = MaterialTheme.typography.bodySmall)
            val locallyCompletedConsumerIds = readings
                .filter { it.billingPeriodId == periodId && it.syncStatus != "REJECTED" }
                .map { it.consumerId }
                .toSet()
            val outstandingForThisDevice = outstandingConsumers.filter { it.consumer_id !in locallyCompletedConsumerIds }
            Text("${outstandingForThisDevice.size} remaining on this device · ${locallyCompletedConsumerIds.size} saved locally", style = MaterialTheme.typography.bodySmall)
            if (outstandingForThisDevice.isEmpty()) {
                Text(
                    if (outstandingConsumers.isEmpty()) "No outstanding readings were returned by the server."
                    else "All server-listed consumers have already been saved on this device for this billing period.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(outstandingForThisDevice) { consumer ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text("${consumer.account_number} · ${consumer.first_name} ${consumer.last_name}")
                                Text(consumer.address, style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onClick = {
                                    account = consumer.account_number
                                    consumerId = consumer.consumer_id
                                    selectedConsumerName = "${consumer.first_name} ${consumer.last_name}".trim()
                                    consumerStatus = "Selected ${consumer.account_number} from outstanding readings."
                                }) { Text("Use for reading") }
                            }
                        }
                    }
                }
            }
        }
        Divider()
        OutlinedButton(onClick = { showLocalSample = !showLocalSample }, modifier = Modifier.fillMaxWidth()) {
            Text(if (showLocalSample) "Hide local sample tools" else "Show local sample tools")
        }
        if (showLocalSample) {
            OutlinedTextField(account, { account = it }, label = { Text("Test account number") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(consumerId, { consumerId = it }, label = { Text("Consumer ID") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(periodId, { periodId = it }, label = { Text("Billing period ID (or select above)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(previous, { previous = it }, label = { Text("Previous reading") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(current, { current = it }, label = { Text("Present reading") }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        val photoFile = File.createTempFile("bws_meter_", ".jpg", context.cacheDir)
                        val captureUri = FileProvider.getUriForFile(
                            context, "${context.packageName}.fileprovider", photoFile
                        )
                        meterPhotoCaptureUri = captureUri
                        meterPhotoCamera.launch(captureUri)
                    } catch (_: Exception) {
                        meterPhotoStatus = "Unable to open the camera. Check camera availability and try again."
                    }
                }, modifier = Modifier.weight(1f)) {
                    Text("Take photo")
                }
                OutlinedButton(onClick = { meterPhotoPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                    Text("Choose photo")
                }
            }
            Text(meterPhotoStatus, style = MaterialTheme.typography.bodySmall)
            val usagePreview = run {
                val previousValue = previous.toBigDecimalOrNull()
                val currentValue = current.toBigDecimalOrNull()
                if (previousValue != null && currentValue != null && previousValue >= java.math.BigDecimal.ZERO && currentValue >= previousValue) {
                    currentValue.subtract(previousValue).stripTrailingZeros().toPlainString()
                } else null
            }
            if (usagePreview != null) {
                Text("Calculated consumption: $usagePreview", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            } else if (previous.isNotBlank() || current.isNotBlank()) {
                Text("Enter valid readings; present reading must be at least the previous reading.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val prev = previous.toBigDecimalOrNull()
                    val curr = current.toBigDecimalOrNull()
                    if (account.isBlank() || consumerId.isBlank() || periodId.isBlank() || prev == null || curr == null || prev < java.math.BigDecimal.ZERO || curr < prev) {
                        message = "Enter all IDs and valid non-negative readings. Present reading must not be less than previous reading."
                    } else {
                        val row = ReadingEntity(
                            clientSubmissionId = UUID.randomUUID().toString(),
                            consumerId = consumerId.trim(), accountNumber = account.trim(), consumerName = selectedConsumerName,
                            billingPeriodId = periodId.trim(), previousReading = prev.toPlainString(), currentReading = curr.toPlainString(),
                            initialCurrentReading = curr.toPlainString(),
                            deviceCapturedAt = OffsetDateTime.now().toString(), deviceKey = sessions.deviceKey(),
                            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(80),
                            readerUsername = sessions.username().orEmpty(),
                            associationId = sessions.associationId().orEmpty(),
                            deviceId = sessions.deviceId(),
                            meterPhotoBase64 = meterPhotoBase64,
                            meterPhotoContentType = meterPhotoContentType
                        )
                        scope.launch {
                            try {
                                if (dao.hasReadingForPeriod(row.associationId, row.consumerId, row.billingPeriodId)) {
                                    message = "A local reading already exists for this consumer and billing period in this association. Review the saved record instead of creating a duplicate."
                                } else {
                                    dao.insert(row)
                                    if (profile != null && profile?.must_change_password == false) { onQueueSync(); message = "Saved locally and queued for server sync. Check the row status below for the confirmed result." } else { message = "Saved locally. Sign in and complete any required account setup before syncing." }
                                    account = ""; consumerId = ""; periodId = ""; previous = ""; current = ""
                                    meterPhotoBase64 = null; meterPhotoContentType = null; meterPhotoStatus = "Meter photo is optional."
                                }
                            } catch (e: Exception) {
                                message = "Could not save locally: ${e.message ?: "database error"}"
                            }
                        }
                    }
                }) { Text("Save locally") }
                OutlinedButton(onClick = {
                    onQueueSync()
                    message = if (profile != null) "Sync queued. A row changes to SYNCED only after a matching server confirmation." else "Sign in first; readings remain stored locally until an authenticated sync can run."
                }) { Text("Queue sync") }
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
    
        }
        Text("Saved local test readings (${readings.size})", style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(readings) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${item.accountNumber} · ${item.previousReading} → ${item.currentReading}")
                        if (item.consumerName.isNotBlank()) Text(item.consumerName, style = MaterialTheme.typography.bodyMedium)
                        Text("Recorded by: ${item.readerUsername.ifBlank { "Unknown staff account" }}", style = MaterialTheme.typography.bodySmall)
                        val savedUsage = run {
                            val prev = item.previousReading.toBigDecimalOrNull()
                            val curr = item.currentReading.toBigDecimalOrNull()
                            if (prev != null && curr != null && curr >= prev) curr.subtract(prev).stripTrailingZeros().toPlainString() else null
                        }
                        if (savedUsage != null) {
                            Text("Consumption: $savedUsage", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("Period: ${item.billingPeriodId} · ${item.syncStatus}", style = MaterialTheme.typography.bodySmall)
                        Text("Captured: ${item.deviceCapturedAt}", style = MaterialTheme.typography.bodySmall)
                        item.lastError?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        }
        }
    }
