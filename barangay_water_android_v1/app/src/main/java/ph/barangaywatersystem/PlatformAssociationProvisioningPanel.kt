package ph.barangaywatersystem
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ph.barangaywatersystem.network.ApiClient
import ph.barangaywatersystem.network.SupabaseConfiguration
import retrofit2.http.*
data class PlatformBarangayChoice(val id: String, val name: String)
data class ProvisionAssociationRequest(val barangay_id: String,val name: String,val address: String?,val contact_number: String?,val admin_email: String,val temporary_password: String,val admin_first_name: String,val admin_middle_name: String?,val admin_last_name: String,val admin_username: String?)
data class ProvisionAssociationResponse(val association_id: String,val association_name: String,val barangay_id: String,val admin_user_id: String,val admin_email: String,val must_change_password: Boolean)
interface SupabaseAssociationProvisioningApi {
 @GET("rest/v1/barangays") suspend fun listActiveBarangays(@Header("apikey") key:String,@Header("Authorization") bearer:String,@Query("select") select:String="id,name",@Query("is_active") active:String="eq.true",@Query("order") order:String="name.asc"):List<PlatformBarangayChoice>
 @POST("functions/v1/provision-association") suspend fun provision(@Header("apikey") key:String,@Header("Authorization") bearer:String,@Body request:ProvisionAssociationRequest):ProvisionAssociationResponse
}
@Composable fun PlatformAssociationProvisioningPanel(accessToken:String) {
 val scope=rememberCoroutineScope()
 val api=remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseAssociationProvisioningApi::class.java) }
 var barangays by remember { mutableStateOf<List<PlatformBarangayChoice>>(emptyList()) }
 var barangayId by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var address by remember { mutableStateOf("") }; var contact by remember { mutableStateOf("") }
 var email by remember { mutableStateOf("") }; var username by remember { mutableStateOf("") }; var first by remember { mutableStateOf("") }; var middle by remember { mutableStateOf("") }; var last by remember { mutableStateOf("") }; var tempPassword by remember { mutableStateOf("") }
 var status by remember { mutableStateOf("Load active barangays to begin.") }; var busy by remember { mutableStateOf(false) }; var created by remember { mutableStateOf<ProvisionAssociationResponse?>(null) }
 val bearer="Bearer "+accessToken
 Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
 Text("Platform administration · New association",style=MaterialTheme.typography.titleLarge)
 Text("Creates the association and its first Association Admin. The admin must change the temporary password at first sign-in.")
 Button(enabled=!busy,onClick={scope.launch { busy=true; try { barangays=api.listActiveBarangays(SupabaseConfiguration.anonKey,bearer); status="Loaded active barangays: "+barangays.size } catch(_:Exception){status="Could not load barangays. Check platform-admin access and deployment."} finally{busy=false} }}) { Text("Load active barangays") }
 barangays.forEach { item -> Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { RadioButton(selected=barangayId==item.id,onClick={barangayId=item.id}); Text(item.name) } }
 OutlinedTextField(name,{name=it},label={Text("Association name")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(address,{address=it},label={Text("Address (optional)")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(contact,{contact=it},label={Text("Contact number (optional)")},modifier=Modifier.fillMaxWidth())
 Text("Initial Association Admin",style=MaterialTheme.typography.titleMedium)
 OutlinedTextField(first,{first=it},label={Text("First name")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(middle,{middle=it},label={Text("Middle name (optional)")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(last,{last=it},label={Text("Last name")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(email,{email=it},label={Text("Admin email / login")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(username,{username=it},label={Text("Username (optional)")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(tempPassword,{tempPassword=it},label={Text("Temporary password (12+ characters)")},modifier=Modifier.fillMaxWidth())
 Button(enabled=!busy&&barangayId.isNotBlank()&&name.trim().length>=2&&first.isNotBlank()&&last.isNotBlank()&&email.contains("@")&&tempPassword.length>=12,onClick={scope.launch { busy=true; created=null; status="Creating association and initial admin…"; try { created=api.provision(SupabaseConfiguration.anonKey,bearer,ProvisionAssociationRequest(barangayId,name.trim(),address.trim().ifBlank{null},contact.trim().ifBlank{null},email.trim(),tempPassword,first.trim(),middle.trim().ifBlank{null},last.trim(),username.trim().ifBlank{null})); tempPassword=""; status="Association created. Share credentials securely; password change is required." } catch(_:Exception){status="Provisioning failed. Check function deployment, permission catalog, and unused admin email."} finally{busy=false} }}) { Text(if(busy)"Working…" else "Create association and admin") }
 Text(status,style=MaterialTheme.typography.bodySmall)
 created?.let { Text("Created: "+it.association_name); Text("Association ID: "+it.association_id); Text("Admin login: "+it.admin_email); Text("Temporary password cleared from this form.") }
 } }
}