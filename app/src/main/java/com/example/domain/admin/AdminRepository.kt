package com.example.domain.admin

import android.content.Context
import android.util.Log
import com.example.domain.firebase.OperationType
import com.example.domain.firebase.handleFirestoreError
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import com.hawas.study.dofaati.data.CloudErrorMessages

private const val ADMIN_REPO_TAG = "AdminRepository"

/**
 * Real-data-only Firestore repository for verified admins.
 * All operations require `admins/{request.auth.uid}` in `firestore.rules`.
 * Zero mock/placeholder numbers, zero hardcoded seed lists.
 */
class AdminRepository(private val context: Context) {

    private val appContext = context.applicationContext

    private val firestore: FirebaseFirestore?
        get() = try {
            resolveFirestoreDatabase(appContext)
        } catch (t: Throwable) {
            Log.e(ADMIN_REPO_TAG, "Firestore database unavailable", t)
            null
        }

    /**
     * Fetches real dashboard statistics directly from Firestore.
     * Returns 0 for every empty collection — never fabricates numbers.
     */
    suspend fun fetchDashboardStats(): Result<AdminDashboardStats> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        try {
            val usersSnap = db.collection("users").get().await()
            val groupsSnap = db.collection("groups").get().await()
            val chatsSnap = db.collection("chats").get().await()
            val publicChatSnap = db.collection("publicChat").get().await()
            val reportsSnap = db.collection("reports").get().await()

            val publicChatActiveCount = publicChatSnap.documents.count { it.getBoolean("isDeleted") != true }
            val chatsCount = groupsSnap.size() + chatsSnap.size() + if (publicChatActiveCount > 0) 1 else 0
            val openReportsCount = reportsSnap.documents.count { doc ->
                val raw = doc.getString("status")
                raw == null || raw.equals("open", ignoreCase = true)
            }

            Result.success(
                AdminDashboardStats(
                    usersCount = usersSnap.size(),
                    chatsCount = chatsCount,
                    openReportsCount = openReportsCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "admin_stats")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر تحميل الإحصائيات الحقيقية.")))
        }
    }

    /**
     * Lists all Dofaat groups, general chats, and Public Chat ('أفكار متعلم') with REAL message counts.
     */
    suspend fun fetchAllChats(): Result<List<AdminChatSummary>> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        try {
            val summaries = mutableListOf<AdminChatSummary>()

            // 1. Public Chat ('أفكار متعلم')
            val publicSnap = db.collection("publicChat").get().await()
            val activePublicDocs = publicSnap.documents.filter { it.getBoolean("isDeleted") != true }
            if (publicSnap.documents.isNotEmpty()) {
                val newestDoc = activePublicDocs.maxByOrNull {
                    it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                }
                summaries += AdminChatSummary(
                    id = "publicChat",
                    name = "أفكار متعلم (الشات العام)",
                    subtitle = "محادثة نصية عامة لجميع المستخدمين",
                    emoji = "💡",
                    kind = AdminChatKind.PUBLIC_CHAT,
                    memberCount = 0,
                    messageCount = activePublicDocs.size,
                    lastMessagePreview = newestDoc?.getString("text").orEmpty().take(90),
                    lastActivityMillis = newestDoc
                        ?.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.time ?: 0L
                )
            }

            // 2. Dofaat Groups ('groups/{groupId}')
            val groupsSnap = db.collection("groups").get().await()
            for (groupDoc in groupsSnap.documents) {
                val name = groupDoc.getString("name")?.takeIf { it.isNotBlank() } ?: continue
                val description = groupDoc.getString("description").orEmpty()
                val emoji = groupDoc.getString("emoji")?.takeIf { it.isNotBlank() } ?: "📚"
                val memberUids = (groupDoc.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                val inviteCode = groupDoc.getString("inviteCode").orEmpty()
                val lastPreview = groupDoc.getString("lastMessagePreview").orEmpty()
                val lastTs = groupDoc.getTimestamp("lastMessageAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: groupDoc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

                val msgsSnap = db.collection("groups")
                    .document(groupDoc.id)
                    .collection("messages")
                    .get()
                    .await()
                val activeCount = msgsSnap.documents.count { it.getBoolean("isDeleted") != true }

                summaries += AdminChatSummary(
                    id = groupDoc.id,
                    name = name,
                    subtitle = buildString {
                        append("دفعات • ${memberUids.size} عضو")
                        if (inviteCode.isNotBlank()) append(" • كود: $inviteCode")
                        if (description.isNotBlank()) append(" — $description")
                    },
                    emoji = emoji,
                    kind = AdminChatKind.DOFAAT_GROUP,
                    memberCount = memberUids.size,
                    messageCount = activeCount,
                    lastMessagePreview = lastPreview,
                    lastActivityMillis = lastTs?.toDate()?.time ?: 0L
                )
            }

            // 2b. Cohort rooms ('cohorts/{cohortId}') — the newer دفعات model
            val cohortsSnap = db.collection("cohorts").get().await()
            for (cohortDoc in cohortsSnap.documents) {
                val title = cohortDoc.getString("title")?.takeIf { it.isNotBlank() } ?: continue
                val gradeYear = cohortDoc.getString("gradeYear").orEmpty()
                val stage = cohortDoc.getString("educationalStage").orEmpty()
                val visibility = cohortDoc.getString("visibility").orEmpty()
                val pinnedNotice = cohortDoc.getString("pinnedNotice").orEmpty()
                val lastTs = cohortDoc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: cohortDoc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

                val membersSnap = db.collection("cohorts")
                    .document(cohortDoc.id)
                    .collection("members")
                    .get()
                    .await()
                val cohortMsgsSnap = db.collection("cohorts")
                    .document(cohortDoc.id)
                    .collection("messages")
                    .get()
                    .await()
                val activeCohortMsgs = cohortMsgsSnap.documents.filter { it.getBoolean("isDeleted") != true }
                val lastCohortMsg = activeCohortMsgs.maxByOrNull {
                    it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                }

                summaries += AdminChatSummary(
                    id = cohortDoc.id,
                    name = title,
                    subtitle = buildString {
                        append("غرفة دفعة")
                        if (gradeYear.isNotBlank()) append(" • $gradeYear")
                        if (stage.isNotBlank()) append(" • $stage")
                        append(" • ${membersSnap.size()} عضو")
                        if (visibility.isNotBlank()) {
                            append(" • ${if (visibility == "PUBLIC_COHORT") "عامة" else "خاصة"}")
                        }
                        if (pinnedNotice.isNotBlank()) append(" • إعلان مثبت")
                    },
                    emoji = "🎓",
                    kind = AdminChatKind.COHORT,
                    memberCount = membersSnap.size(),
                    messageCount = activeCohortMsgs.size,
                    lastMessagePreview = lastCohortMsg?.getString("text").orEmpty(),
                    lastActivityMillis = lastTs?.toDate()?.time ?: 0L
                )
            }

            // 3. General Chats ('chats/{chatId}') if any exist
            val generalChatsSnap = db.collection("chats").get().await()
            for (chatDoc in generalChatsSnap.documents) {
                val name = chatDoc.getString("name")?.takeIf { it.isNotBlank() } ?: chatDoc.id
                val memberUids = (chatDoc.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                val lastTs = chatDoc.getTimestamp("lastMessageAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: chatDoc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val msgsSnap = db.collection("chats")
                    .document(chatDoc.id)
                    .collection("messages")
                    .get()
                    .await()
                val activeCount = msgsSnap.documents.count { it.getBoolean("isDeleted") != true }

                summaries += AdminChatSummary(
                    id = chatDoc.id,
                    name = name,
                    subtitle = "محادثة • ${memberUids.size} عضو",
                    emoji = "💬",
                    kind = AdminChatKind.GENERAL_CHAT,
                    memberCount = memberUids.size,
                    messageCount = activeCount,
                    lastMessagePreview = chatDoc.getString("lastMessagePreview").orEmpty(),
                    lastActivityMillis = lastTs?.toDate()?.time ?: 0L
                )
            }

            Result.success(summaries.sortedByDescending { it.lastActivityMillis })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "groups")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر تحميل قائمة المحادثات.")))
        }
    }

    /**
     * ينشر المشرف رسالة نصية في الشات العام (أفكار متعلم) باسمه الإداري.
     * القواعد تسمح لأي مستخدم مسجل غير محظور بالنشر، والشروط مطابقة لما تتحقق منه القواعد.
     */
    suspend fun postPublicChatMessage(
        text: String,
        senderName: String = "المشرف"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val clean = text.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("لا يمكن إرسال رسالة فارغة."))
        }
        if (clean.length > 1000) {
            return@withContext Result.failure(IllegalArgumentException("الحد الأقصى 1000 حرف للرسالة."))
        }
        try {
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                ?: return@withContext Result.failure(IllegalStateException("يجب تسجيل الدخول أولًا."))
            val payload = hashMapOf<String, Any>(
                "senderUid" to uid,
                "senderName" to senderName.ifBlank { "المشرف" }.take(80),
                "text" to clean,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("publicChat").add(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "publicChat")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر إرسال الرسالة.")))
        }
    }

    /**
     * Real-time message inspector stream for any selected chat.
     */
    fun observeChatMessages(chatId: String, kind: AdminChatKind): Flow<List<AdminChatMessage>> {
        val db = firestore ?: return flowOf(emptyList())
        val query = when (kind) {
            AdminChatKind.PUBLIC_CHAT -> db.collection("publicChat")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(250)
            AdminChatKind.DOFAAT_GROUP -> db.collection("groups")
                .document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(250)
            AdminChatKind.GENERAL_CHAT -> db.collection("chats")
                .document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(250)
            AdminChatKind.COHORT -> db.collection("cohorts")
                .document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(250)
        }

        val path = when (kind) {
            AdminChatKind.PUBLIC_CHAT -> "publicChat"
            AdminChatKind.DOFAAT_GROUP -> "groups/$chatId/messages"
            AdminChatKind.GENERAL_CHAT -> "chats/$chatId/messages"
            AdminChatKind.COHORT -> "cohorts/$chatId/messages"
        }

        return query.snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc -> parseAdminMessage(doc, chatId, kind) }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, path)
                throw unwrapped
            }
    }

    /**
     * Soft-deletes any message (`isDeleted = true`, `deletedBy = adminUid`, `deletedAt = serverTimestamp`).
     * Immediately hides the message from all normal users' chat streams.
     */
    suspend fun softDeleteMessage(
        chatId: String,
        kind: AdminChatKind,
        messageId: String,
        adminUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val docRef = when (kind) {
            AdminChatKind.PUBLIC_CHAT -> db.collection("publicChat").document(messageId)
            AdminChatKind.DOFAAT_GROUP -> db.collection("groups").document(chatId).collection("messages").document(messageId)
            AdminChatKind.GENERAL_CHAT -> db.collection("chats").document(chatId).collection("messages").document(messageId)
            AdminChatKind.COHORT -> db.collection("cohorts").document(chatId).collection("messages").document(messageId)
        }
        val path = docRef.path
        try {
            docRef.update(
                mapOf(
                    "isDeleted" to true,
                    "deletedBy" to adminUid,
                    "deletedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر حذف الرسالة.")))
        }
    }

    /**
     * Real-time stream of all moderation reports ordered newest first.
     */
    fun observeReports(): Flow<List<AdminReportItem>> {
        val db = firestore ?: return flowOf(emptyList())
        return db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { parseReport(it) }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, "reports")
                throw unwrapped
            }
    }

    suspend fun dismissReport(reportId: String, adminUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        try {
            db.collection("reports").document(reportId).update(
                mapOf(
                    "status" to ReportStatus.DISMISSED.raw,
                    "reviewedBy" to adminUid,
                    "reviewedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر تحديث حالة البلاغ.")))
        }
    }

    suspend fun resolveReportByDeletingMessage(
        report: AdminReportItem,
        adminUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val kind = when (report.messageCollection) {
            "publicChat" -> AdminChatKind.PUBLIC_CHAT
            "chats" -> AdminChatKind.GENERAL_CHAT
            else -> AdminChatKind.DOFAAT_GROUP
        }
        val deleteRes = softDeleteMessage(
            chatId = report.chatId,
            kind = kind,
            messageId = report.messageId,
            adminUid = adminUid
        )
        // If message document was already hard-deleted by author, still allow resolving report
        if (deleteRes.isFailure) {
            val rawErr = deleteRes.exceptionOrNull()
            val isNotFound = (rawErr as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.NOT_FOUND ||
                rawErr?.message?.contains("NOT_FOUND", ignoreCase = true) == true
            if (!isNotFound) return@withContext deleteRes
        }
        try {
            db.collection("reports").document(report.id).update(
                mapOf(
                    "status" to ReportStatus.RESOLVED.raw,
                    "reviewedBy" to adminUid,
                    "reviewedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/${report.id}")
            Result.failure(IllegalStateException(translateAdminError(e, "تم حذف الرسالة لكن تعذر إغلاق البلاغ.")))
        }
    }

    suspend fun resolveReportByBanningSender(
        report: AdminReportItem,
        adminUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val banRes = banUser(
            targetUid = report.reportedUid,
            displayName = report.reportedName,
            reason = "بلاغ: ${report.reason}",
            adminUid = adminUid
        )
        if (banRes.isFailure) return@withContext banRes

        try {
            db.collection("reports").document(report.id).update(
                mapOf(
                    "status" to ReportStatus.RESOLVED.raw,
                    "reviewedBy" to adminUid,
                    "reviewedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/${report.id}")
            Result.failure(IllegalStateException(translateAdminError(e, "تم حظر المستخدم لكن تعذر تحديث البلاغ.")))
        }
    }

    /**
     * Real-time stream of banned users in `bans/{uid}`.
     */
    fun observeBannedUsers(): Flow<List<AdminBanEntry>> {
        val db = firestore ?: return flowOf(emptyList())
        return db.collection("bans")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { parseBanEntry(it) }
                    .sortedByDescending { it.bannedAtMillis }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, "bans")
                throw unwrapped
            }
    }

    /**
     * Fetches registered users joined with active ban status for moderation management.
     */
    suspend fun fetchRegisteredUsersWithBanState(): Result<List<AdminUserSummary>> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        try {
            val usersSnap = db.collection("users").get().await()
            val bansSnap = db.collection("bans").get().await()
            val bannedUids = bansSnap.documents.map { it.id }.toSet()

            val list = usersSnap.documents.map { doc ->
                AdminUserSummary(
                    uid = doc.id,
                    displayName = doc.getString("displayName")?.takeIf { it.isNotBlank() } ?: "مستخدم",
                    email = doc.getString("email").orEmpty(),
                    phoneNumber = doc.getString("phoneNumber").orEmpty(),
                    isBanned = doc.id in bannedUids
                )
            }.sortedBy { it.displayName }

            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر تحميل قائمة المستخدمين.")))
        }
    }

    suspend fun banUser(
        targetUid: String,
        displayName: String,
        reason: String,
        adminUid: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val cleanUid = targetUid.trim()
        if (cleanUid.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("معرّف المستخدم غير صالح."))
        }
        if (cleanUid == adminUid) {
            return@withContext Result.failure(IllegalArgumentException("لا يمكنك حظر حساب الأدمن الحالي."))
        }
        val payload = mutableMapOf<String, Any?>(
            "uid" to cleanUid,
            "displayName" to displayName.trim().take(80).takeIf { it.isNotBlank() },
            "reason" to reason.trim().take(240).takeIf { it.isNotBlank() },
            "bannedBy" to adminUid,
            "bannedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        try {
            @Suppress("UNCHECKED_CAST")
            db.collection("bans").document(cleanUid).set(payload as Map<String, Any>).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "bans/$cleanUid")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر حظر المستخدم.")))
        }
    }

    suspend fun unbanUser(targetUid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore
            ?: return@withContext Result.failure(IllegalStateException("قاعدة البيانات غير مهيأة حاليًا."))
        val cleanUid = targetUid.trim()
        if (cleanUid.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("معرّف المستخدم غير صالح."))
        }
        try {
            db.collection("bans").document(cleanUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "bans/$cleanUid")
            Result.failure(IllegalStateException(translateAdminError(e, "تعذر فك الحظر عن المستخدم.")))
        }
    }

    private fun parseAdminMessage(
        doc: DocumentSnapshot,
        chatId: String,
        kind: AdminChatKind
    ): AdminChatMessage? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        val senderUid = (data["senderUid"] as? String).orEmpty()
        val senderName = (data["senderName"] as? String)?.ifBlank { "مستخدم" } ?: "مستخدم"
        val type = (data["type"] as? String).orEmpty()
        val isVoice = type.equals("voice", ignoreCase = true)
        val text = (data["text"] as? String).orEmpty()
        val durationMs = (data["durationMs"] as? Number)?.toLong() ?: 0L
        val isDeleted = (data["isDeleted"] as? Boolean) == true
        val deletedBy = data["deletedBy"] as? String
        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        return AdminChatMessage(
            id = doc.id,
            chatId = chatId,
            chatKind = kind,
            senderUid = senderUid,
            senderName = senderName,
            text = if (isVoice && text.isBlank()) "🎤 رسالة صوتية (${(durationMs / 1000L).coerceAtLeast(1L)} ثانية)" else text,
            isVoice = isVoice,
            durationMs = durationMs,
            isDeleted = isDeleted,
            deletedBy = deletedBy,
            createdAtMillis = createdTs?.toDate()?.time ?: 0L
        )
    }

    private fun parseReport(doc: DocumentSnapshot): AdminReportItem? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        val messageId = (data["messageId"] as? String).orEmpty()
        val chatId = (data["chatId"] as? String)?.takeIf { it.isNotBlank() } ?: "publicChat"
        val chatName = (data["chatName"] as? String)?.takeIf { it.isNotBlank() }
            ?: if (chatId == "publicChat") "أفكار متعلم" else chatId
        val messageCollection = (data["messageCollection"] as? String)?.takeIf { it.isNotBlank() } ?: "publicChat"
        val messageText = (data["messageText"] as? String).orEmpty()
        val reportedUid = (data["reportedUid"] as? String).orEmpty()
        val reportedName = (data["reportedName"] as? String)?.takeIf { it.isNotBlank() } ?: reportedUid.take(12)
        val reporterUid = (data["reporterUid"] as? String).orEmpty()
        val reporterName = (data["reporterName"] as? String)?.takeIf { it.isNotBlank() } ?: reporterUid.take(12)
        val reason = (data["reason"] as? String).orEmpty()
        val status = ReportStatus.fromRaw(data["status"] as? String)
        val reviewedBy = data["reviewedBy"] as? String
        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        return AdminReportItem(
            id = doc.id,
            messageId = messageId,
            chatId = chatId,
            chatName = chatName,
            messageCollection = messageCollection,
            messageText = messageText,
            reportedUid = reportedUid,
            reportedName = reportedName,
            reporterUid = reporterUid,
            reporterName = reporterName,
            reason = reason,
            status = status,
            reviewedBy = reviewedBy,
            createdAtMillis = createdTs?.toDate()?.time ?: 0L
        )
    }

    private fun parseBanEntry(doc: DocumentSnapshot): AdminBanEntry? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        val bannedTs = doc.getTimestamp("bannedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        return AdminBanEntry(
            uid = (data["uid"] as? String)?.takeIf { it.isNotBlank() } ?: doc.id,
            displayName = (data["displayName"] as? String).orEmpty(),
            reason = (data["reason"] as? String).orEmpty(),
            bannedBy = (data["bannedBy"] as? String).orEmpty(),
            bannedAtMillis = bannedTs?.toDate()?.time ?: 0L
        )
    }

    private fun unwrapFirestoreException(throwable: Throwable): Throwable {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is FirebaseFirestoreException) return current
            current = current.cause
        }
        return throwable
    }

    private fun translateAdminError(err: Exception, fallback: String): String {
        val code = (err as? FirebaseFirestoreException)?.code
        Log.e(ADMIN_REPO_TAG, "Admin Firestore error ($code): ${err.message}", err)
        return when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> ADMIN_DENIED_MESSAGE
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "تعذر الاتصال بخادم الحساب السحابي. تحقق من اتصال الإنترنت وحاول مرة أخرى."
            else -> CloudErrorMessages.forThrowableOr(err, fallback)
        }
    }
}
