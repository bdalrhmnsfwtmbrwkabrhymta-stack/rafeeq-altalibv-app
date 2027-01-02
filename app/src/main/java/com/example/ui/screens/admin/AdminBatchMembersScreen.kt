package com.example.ui.screens.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.admin.AdminServerAuth
import com.example.domain.server.ServerBatchClient
import com.example.domain.server.ServerBatchMember
import com.example.domain.server.ServerBatchSummary
import com.example.domain.server.ServerStorageClient
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages
import com.example.data.prayer.arabicDigits

/**
 * تبويب «الدفعات» في لوحة الأدمن: الأدمن بيشوف كل الدفعات على السيرفر،
 * ويدير أعضاءها — حظر، فك حظر، شيل، وتحديد مشرف/عضو.
 *
 * كله على السيرفر بجلسة الأدمن (توكن `s1.` اللي اتحفظ بعد الدخول بالرقم
 * والرقم السري). مفيش أي كتابة على Firestore من هنا.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminBatchMembersTab(
    serverBaseUrl: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val adminAuth = remember { AdminServerAuth(context, serverBaseUrl) }
    val client = remember(serverBaseUrl) {
        ServerBatchClient(
            ServerStorageClient(
                baseUrl = serverBaseUrl,
                token = "",
                // جلسة الأدمن بتروح كـBearer، والسيرفر بيعرف الأدمن من admin_uids
                firebaseIdTokenProvider = { adminAuth.storedToken() }
            )
        )
    }

    var batches by remember { mutableStateOf<List<ServerBatchSummary>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf<List<ServerBatchMember>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isWorking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadMembers(batchId: String) {
        scope.launch {
            isLoading = true
            error = null
            client.getMembers(batchId)
                .onSuccess { members = it.members }
                .onFailure { error = com.hawas.study.dofaati.data.CloudErrorMessages.forThrowable(it) }
            isLoading = false
        }
    }

    LaunchedEffect(serverBaseUrl) {
        isLoading = true
        client.listBatches()
            .onSuccess { list ->
                batches = list
                list.firstOrNull()?.let { first ->
                    selectedId = first.id
                    loadMembers(first.id)
                } ?: run { isLoading = false }
            }
            .onFailure {
                error = com.hawas.study.dofaati.data.CloudErrorMessages.forThrowable(it)
                isLoading = false
            }
    }

    fun run(action: suspend () -> Result<Unit>) {
        val batchId = selectedId ?: return
        scope.launch {
            isWorking = true
            error = null
            action().onFailure { error = CloudErrorMessages.forThrowableOr(it, "تعذر تنفيذ العملية.") }
            client.getMembers(batchId).onSuccess { members = it.members }
            isWorking = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        error?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
            return@Column
        }

        if (batches.isEmpty()) {
            Text(
                text = "مفيش دفعات على السيرفر.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(20.dp)
            )
            return@Column
        }

        Text(
            text = "الدفعة",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp)
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag("admin_batches_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(batches, key = { it.id }) { batch ->
                val selected = batch.id == selectedId
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("admin_batch_${batch.id}")
                ) {
                    Text(
                        text = batch.title.ifBlank { batch.id },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .clickable {
                                selectedId = batch.id
                                loadMembers(batch.id)
                            }
                    )
                }
            }
        }

        Text(
            text = "الأعضاء (${arabicDigits(members.size)})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testTag("admin_members_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(members, key = { it.uid }) { member ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = member.displayName.ifBlank { member.uid.take(8) },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = buildString {
                                    append(member.role)
                                    if (member.banned) append(" · محظور")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val batchId = selectedId
                            if (batchId != null) {
                                OutlinedButton(
                                    enabled = !isWorking,
                                    onClick = {
                                        run {
                                            if (member.banned) client.unbanMember(batchId, member.uid)
                                            else client.banMember(batchId, member.uid)
                                        }
                                    },
                                    modifier = Modifier.testTag("btn_admin_ban_${member.uid}")
                                ) {
                                    Text(if (member.banned) "فك الحظر" else "حظر", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    enabled = !isWorking,
                                    onClick = {
                                        run {
                                            val next = if (member.role == "SUPERVISOR") "MEMBER" else "SUPERVISOR"
                                            client.setMemberRole(batchId, member.uid, next)
                                        }
                                    },
                                    modifier = Modifier.testTag("btn_admin_role_${member.uid}")
                                ) {
                                    Text(
                                        if (member.role == "SUPERVISOR") "خلّيه عضو" else "خلّيه مشرف",
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(
                                    enabled = !isWorking,
                                    onClick = { run { client.removeMember(batchId, member.uid) } },
                                    modifier = Modifier.testTag("btn_admin_remove_${member.uid}")
                                ) {
                                    Text("شيله", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
