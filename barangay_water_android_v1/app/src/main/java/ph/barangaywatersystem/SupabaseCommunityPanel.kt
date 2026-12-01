package ph.barangaywatersystem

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
import ph.barangaywatersystem.network.SupabaseCommunityApi
import ph.barangaywatersystem.network.SupabaseConfiguration
import ph.barangaywatersystem.network.AnnouncementDto
import ph.barangaywatersystem.network.AnnouncementCommentDto
import ph.barangaywatersystem.network.UserNotificationDto
import ph.barangaywatersystem.network.PublishAnnouncementRequest
import ph.barangaywatersystem.network.PublishTargetedAnnouncementRequest
import ph.barangaywatersystem.network.AnnouncementRecipientDto
import ph.barangaywatersystem.network.AnnouncementRecipientListRequest
import ph.barangaywatersystem.network.AnnouncementAcknowledgementDto
import ph.barangaywatersystem.network.AnnouncementAcknowledgementRequest
import ph.barangaywatersystem.network.PostAnnouncementCommentRequest
import ph.barangaywatersystem.network.ReplyAnnouncementCommentRequest
import ph.barangaywatersystem.network.RecordCommentViewRequest
import ph.barangaywatersystem.network.MarkNotificationReadRequest
import ph.barangaywatersystem.network.AcknowledgeAnnouncementRequest
import ph.barangaywatersystem.network.RequestCommentDeletionRequest
import ph.barangaywatersystem.network.ReviewCommentDeletionRequest
import ph.barangaywatersystem.network.CommentDeletionRequestDto

@Composable
fun SupabaseCommunityPanel(
    associationId: String,
    accessToken: String,
    accountType: String
) {
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.create(SupabaseConfiguration.projectUrl).create(SupabaseCommunityApi::class.java) }
    var announcements by remember { mutableStateOf<List<AnnouncementDto>>(emptyList()) }
    var comments by remember { mutableStateOf<List<AnnouncementCommentDto>>(emptyList()) }
    var notifications by remember { mutableStateOf<List<UserNotificationDto>>(emptyList()) }
    var deletionRequests by remember { mutableStateOf<List<CommentDeletionRequestDto>>(emptyList()) }
    var deletionReason by remember { mutableStateOf("Inappropriate, duplicate, or unrelated comment") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var recipientOptions by remember { mutableStateOf<List<AnnouncementRecipientDto>>(emptyList()) }
    var selectedRecipientIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var recipientGroupFilter by remember { mutableStateOf("") }
    var acknowledgementReports by remember { mutableStateOf<Map<String, List<AnnouncementAcknowledgementDto>>>(emptyMap()) }
    var acknowledgedAnnouncementIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var commentDraft by remember { mutableStateOf("") }
    var replyDraft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Load the association announcements and notifications.") }
    var busy by remember { mutableStateOf(false) }
    val consumer = accountType == "consumer"
    val anon = SupabaseConfiguration.anonKey
    val bearer = "Bearer $accessToken"

    fun loadCommunity() {
        scope.launch {
            busy = true
            try {
                announcements = api.getAnnouncements(anon, bearer, associationFilter = "eq.$associationId")
                comments = api.getAnnouncementComments(anon, bearer, associationFilter = "eq.$associationId")
                notifications = api.getNotifications(anon, bearer)
                if (consumer) {
                    acknowledgedAnnouncementIds = api.getMyAnnouncementStatuses(anon, bearer)
                        .map { it.announcement_id }.toSet()
                }
                if (!consumer) {
                    deletionRequests = try { api.getPendingCommentDeletions(anon,bearer,associationFilter="eq.$associationId") } catch (_:Exception) { emptyList() }
                }
                status = "Loaded ${announcements.size} announcements, ${comments.size} visible comments, and ${notifications.size} notifications."
            } catch (e: Exception) {
                status = "Could not load community updates. Check association membership and permissions."
            } finally { busy = false }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Announcements and notifications", style = MaterialTheme.typography.titleLarge)
        Button(enabled = !busy, onClick = { loadCommunity() }) {
            Text(if (busy) "Loading…" else "Refresh community updates")
        }
        Text(status, style = MaterialTheme.typography.bodySmall)

        if (!consumer) {
            Text("Publish announcement", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(title, { title = it }, label = { Text("Announcement title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text("Announcement message") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Button(enabled = !busy && title.isNotBlank() && body.isNotBlank(), onClick = {
                scope.launch {
                    busy = true
                    try {
                        api.publishAnnouncement(anon, bearer, PublishAnnouncementRequest(associationId, title.trim(), body.trim()))
                        title = ""; body = ""
                        status = "Announcement published."
                        loadCommunity()
                    } catch (_: Exception) {
                        status = "Publishing failed. Confirm announcement.manage permission."
                    } finally { busy = false }
                }
            }) { Text("Publish") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try {
                            recipientOptions = api.getAnnouncementRecipients(
                                anon, bearer, AnnouncementRecipientListRequest(associationId)
                            )
                            selectedRecipientIds = emptySet()
                            recipientGroupFilter = ""
                            status = "Loaded ${recipientOptions.size} active consumer account(s). Filter by sitio/purok or select individual consumers below."
                        } catch (_: Exception) {
                            status = "Could not load recipients. Confirm announcement.manage permission."
                        } finally { busy = false }
                    }
                }) { Text("Load consumer list") }
                Text("${selectedRecipientIds.size} selected", style = MaterialTheme.typography.bodySmall)
            }
            if (recipientOptions.isNotEmpty()) {
                val filteredRecipients = recipientOptions.filter {
                    recipientGroupFilter.isBlank() || it.sitio_purok.orEmpty().contains(recipientGroupFilter.trim(), ignoreCase = true)
                }
                OutlinedTextField(
                    recipientGroupFilter,
                    { recipientGroupFilter = it },
                    label = { Text("Filter by sitio / purok") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Text(
                    "Showing ${filteredRecipients.size} of ${recipientOptions.size} consumers" +
                        (filteredRecipients.mapNotNull { it.sitio_purok?.takeIf(String::isNotBlank) }.distinct().let {
                            if (it.isEmpty()) " · No sitio/purok labels recorded" else " · Groups: ${it.joinToString()}"
                        }),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && filteredRecipients.isNotEmpty(),
                        onClick = { selectedRecipientIds = selectedRecipientIds + filteredRecipients.map { it.user_id } }
                    ) { Text("Select filtered group") }
                    OutlinedButton(
                        enabled = !busy && filteredRecipients.any { it.user_id in selectedRecipientIds },
                        onClick = { selectedRecipientIds = selectedRecipientIds - filteredRecipients.map { it.user_id }.toSet() }
                    ) { Text("Clear filtered group") }
                }
                LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(filteredRecipients, key = { it.user_id }) { recipient ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Checkbox(
                                checked = selectedRecipientIds.contains(recipient.user_id),
                                onCheckedChange = { checked ->
                                    selectedRecipientIds = if (checked) selectedRecipientIds + recipient.user_id
                                    else selectedRecipientIds - recipient.user_id
                                },
                                enabled = !busy
                            )
                            Column(Modifier.padding(top = 8.dp)) {
                                Text(recipient.full_name, style = MaterialTheme.typography.bodyMedium)
                                Text("Account ${recipient.account_number} · Sitio/Purok: ${recipient.sitio_purok?.takeIf(String::isNotBlank) ?: "Not specified"}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            OutlinedButton(enabled = !busy && title.isNotBlank() && body.isNotBlank() && selectedRecipientIds.isNotEmpty(), onClick = {
                val selected = selectedRecipientIds.toList()
                scope.launch {
                    busy = true
                    try {
                        api.publishTargetedAnnouncement(
                            anon, bearer,
                            PublishTargetedAnnouncementRequest(associationId, title.trim(), body.trim(), selected)
                        )
                        title = ""; body = ""; selectedRecipientIds = emptySet(); recipientOptions = emptyList()
                        status = "Targeted announcement published to ${selected.size} selected consumer account(s)."
                        loadCommunity()
                    } catch (_: Exception) {
                        status = "Targeted publish failed. Refresh the consumer list and confirm announcement.manage permission."
                    } finally { busy = false }
                }
            }) { Text("Publish to selected consumers") }
        }

        if (announcements.isNotEmpty()) {
            Text("Association announcements", style = MaterialTheme.typography.titleMedium)
            LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(announcements, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall)
                            Text(item.body, style = MaterialTheme.typography.bodyMedium)
                            Text("Published: ${item.published_at ?: item.created_at}", style = MaterialTheme.typography.bodySmall)
                            if (!consumer) {
                                OutlinedButton(enabled = !busy, onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            val report = api.getAnnouncementAcknowledgements(
                                                anon, bearer, AnnouncementAcknowledgementRequest(item.id)
                                            )
                                            acknowledgementReports = acknowledgementReports + (item.id to report)
                                            val confirmed = report.count { it.acknowledged_at != null }
                                            status = "Acknowledgements: $confirmed of ${report.size} recipient(s)."
                                        } catch (_: Exception) {
                                            status = "Could not load acknowledgement report. Confirm announcement.manage permission."
                                        } finally { busy = false }
                                    }
                                }) { Text("View acknowledgements") }
                                acknowledgementReports[item.id]?.let { report ->
                                    Text("Acknowledged: ${report.count { it.acknowledged_at != null }} / ${report.size}", style = MaterialTheme.typography.bodySmall)
                                    report.forEach { recipient ->
                                        Text(
                                            "${recipient.consumer_name} · ${recipient.account_number} · " +
                                                (recipient.acknowledged_at?.let { "Acknowledged $it" } ?: "Not yet acknowledged"),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                            if (consumer) {
                                if (item.id in acknowledgedAnnouncementIds) {
                                    Text("✓ Acknowledged", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    OutlinedButton(enabled = !busy, onClick = {
                                        scope.launch {
                                            busy = true
                                            try {
                                                api.acknowledgeAnnouncement(anon, bearer, AcknowledgeAnnouncementRequest(item.id))
                                                acknowledgedAnnouncementIds = acknowledgedAnnouncementIds + item.id
                                                status = "Announcement acknowledged."
                                            } catch (_: Exception) {
                                                status = "Acknowledgement failed. Refresh announcements and try again."
                                            } finally { busy = false }
                                        }
                                    }) { Text("Acknowledge") }
                                }
                            }
                            if (consumer) {
                                OutlinedTextField(commentDraft, { commentDraft = it }, label = { Text("Your comment") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                                Button(enabled = commentDraft.isNotBlank() && !busy, onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            api.postComment(anon, bearer, PostAnnouncementCommentRequest(item.id, commentDraft.trim()))
                                            commentDraft = ""
                                            status = "Your comment was submitted."
                                            loadCommunity()
                                        } catch (_: Exception) {
                                            status = "Comment failed. Confirm this is an active announcement in your association."
                                        } finally { busy = false }
                                    }
                                }) { Text("Post comment") }
                            }
                        }
                    }
                }
            }
        }

        if (!consumer && comments.isNotEmpty()) {
            Text("Consumer comments", style = MaterialTheme.typography.titleMedium)
            LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(comments, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Consumer: ${item.consumer_id}", style = MaterialTheme.typography.bodySmall)
                            Text(item.comment_text)
                            Text("Received: ${item.created_at}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(enabled = !busy, onClick = {
                                    scope.launch {
                                        try {
                                            api.recordCommentView(anon, bearer, RecordCommentViewRequest(item.id))
                                            status = "Comment view recorded."
                                            loadCommunity()
                                        } catch (_: Exception) { status = "View action requires announcement.reply permission." }
                                    }
                                }) { Text("Mark viewed") }
                            }
                            OutlinedTextField(replyDraft, { replyDraft = it }, label = { Text("Staff reply") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                            Button(enabled = replyDraft.isNotBlank() && !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        api.replyToComment(anon, bearer, ReplyAnnouncementCommentRequest(item.id, replyDraft.trim()))
                                        replyDraft = ""
                                        status = "Reply sent to consumer."
                                        loadCommunity()
                                    } catch (_: Exception) { status = "Reply failed. Confirm announcement.reply permission." }
                                    finally { busy = false }
                                }
                            }) { Text("Send reply") }
                            OutlinedTextField(deletionReason,{deletionReason=it},label={Text("Deletion request reason")},modifier=Modifier.fillMaxWidth())
                            OutlinedButton(enabled=!busy && deletionReason.trim().length>=3,onClick={
                                scope.launch {
                                    busy=true
                                    try {
                                        api.requestCommentDeletion(anon,bearer,RequestCommentDeletionRequest(item.id,deletionReason.trim()))
                                        status="Deletion request submitted for Association Admin approval."
                                        loadCommunity()
                                    } catch (_:Exception) { status="Could not request deletion. Confirm announcement.comment.moderate permission." }
                                    finally { busy=false }
                                }
                            }) { Text("Request comment deletion") }
                        }
                    }
                }
            }
        }

        if (!consumer && deletionRequests.isNotEmpty()) {
            Text("Pending comment deletion approvals",style=MaterialTheme.typography.titleMedium)
            LazyColumn(modifier=Modifier.height(240.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                items(deletionRequests,key={it.request_id}) { request ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text("Requested by: ${request.requested_by_name}",style=MaterialTheme.typography.bodySmall)
                            Text(request.comment_text)
                            Text("Reason: ${request.reason}")
                            Text("Requested: ${request.requested_at}",style=MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                Button(enabled=!busy,onClick={
                                    scope.launch {
                                        busy=true
                                        try {
                                            api.reviewCommentDeletion(anon,bearer,ReviewCommentDeletionRequest(request.request_id,true,"Approved by Association Admin"))
                                            status="Comment deletion approved."
                                            loadCommunity()
                                        } catch (_:Exception) { status="Approval failed. Only an Association Admin with deletion-approval permission may approve." }
                                        finally { busy=false }
                                    }
                                }) { Text("Approve deletion") }
                                OutlinedButton(enabled=!busy,onClick={
                                    scope.launch {
                                        busy=true
                                        try {
                                            api.reviewCommentDeletion(anon,bearer,ReviewCommentDeletionRequest(request.request_id,false,"Rejected by Association Admin"))
                                            status="Comment deletion rejected; comment restored."
                                            loadCommunity()
                                        } catch (_:Exception) { status="Rejection failed. Confirm announcement.comment.delete.approve permission." }
                                        finally { busy=false }
                                    }
                                }) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }

        if (notifications.isNotEmpty()) {
            Text("Your notifications", style = MaterialTheme.typography.titleMedium)
            LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(notifications, key = { it.id }) { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall)
                            Text(item.body)
                            Text(item.created_at, style = MaterialTheme.typography.bodySmall)
                            if (item.read_at == null) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        try {
                                            api.markNotificationRead(anon, bearer, MarkNotificationReadRequest(item.id))
                                            notifications = notifications.map { n ->
                                                if (n.id == item.id) n.copy(read_at = "Read just now") else n
                                            }
                                        } catch (_: Exception) { status = "Could not mark notification as read." }
                                    }
                                }) { Text("Mark as read") }
                            } else Text("Read", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
