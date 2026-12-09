package com.example.domain.publicchat

import android.content.Context
import android.util.Log
import com.example.domain.admin.BANNED_SEND_MESSAGE
import com.example.domain.admin.ModerationHelper
import com.example.domain.firebase.OperationType
import com.example.domain.firebase.handleFirestoreError
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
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
import java.util.UUID

private const val PUBLIC_CHAT_TAG = "PublicChatRepo"

class PublicChatFirestoreRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = {
        try {
            Firebase.auth
        } catch (_: Throwable) {
            null
        }
    }
) : PublicChatRepository {

    constructor(context: Context) : this(
        dbProvider = {
            try {
                resolveFirestoreDatabase(context.applicationContext)
            } catch (_: Throwable) {
                null
            }
        },
        authProvider = {
            try {
                val appCtx = context.applicationContext
                if (FirebaseApp.getApps(appCtx).isNotEmpty()) Firebase.auth else null
            } catch (_: Throwable) {
                null
            }
        }
    )

    private val firestore: FirebaseFirestore?
        get() = dbProvider()

    private val auth: FirebaseAuth?
        get() = authProvider()

    private fun currentUidOrNull(): String? = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun requireUid(): String {
        return currentUidOrNull()
            ?: throw IllegalStateException("يرجى تسجيل الدخول أولاً للمشاركة في «أفكار متعلم».")
    }

    /**
     * Real-time stream of the last 100 public chat messages in chronological order (oldest -> newest).
     */
    override fun observeLatestMessages(): Flow<List<PublicChatMessage>> {
        val fs = firestore ?: return flowOf(emptyList())
        if (currentUidOrNull().isNullOrBlank()) return flowOf(emptyList())

        return fs.collection(PUBLIC_CHAT_COLLECTION)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(PUBLIC_CHAT_LIMIT)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { parseMessage(it) }
            }
            .catch { cause ->
                val unwrapped = unwrapFirestoreException(cause)
                if (unwrapped is CancellationException) throw unwrapped
                handleFirestoreError(unwrapped, OperationType.LIST, PUBLIC_CHAT_COLLECTION)
                throw unwrapped
            }
    }

    /**
     * Sends a text-only public chat message (max 1000 chars, no media or voice).
     */
    override suspend fun sendMessage(
        senderName: String,
        senderPhotoUrl: String?,
        text: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("اكتب فكرتك أو رسالتك قبل الإرسال."))
        }
        if (cleanText.length > PUBLIC_CHAT_MAX_CHARS) {
            return@withContext Result.failure(
                IllegalArgumentException("الرسالة طويلة جداً (الحد الأقصى $PUBLIC_CHAT_MAX_CHARS حرف).")
            )
        }

        val msgId = "pub_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val path = "$PUBLIC_CHAT_COLLECTION/$msgId"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            val cleanSender = senderName.trim().take(80).ifBlank {
                auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { "طالب مُتعلِّم" }
                    ?: "طالب مُتعلِّم"
            }
            val cleanPhoto = senderPhotoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }

            val payload = mutableMapOf<String, Any?>(
                "senderUid" to uid,
                "senderName" to cleanSender,
                "senderPhotoUrl" to cleanPhoto,
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            @Suppress("UNCHECKED_CAST")
            fs.collection(PUBLIC_CHAT_COLLECTION)
                .document(msgId)
                .set(payload as Map<String, Any>)
                .await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            val uid = currentUidOrNull()
            if (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                uid != null &&
                ModerationHelper.isUserBanned(fs, uid)
            ) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر إرسال الرسالة حالياً.")))
        }
    }

    /**
     * Edits the text of an existing message (only allowed for the message author by Firestore rules).
     */
    override suspend fun editMessage(
        messageId: String,
        newText: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val cleanText = newText.trim()
        if (cleanText.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("لا يمكن حفظ رسالة فارغة."))
        }
        if (cleanText.length > PUBLIC_CHAT_MAX_CHARS) {
            return@withContext Result.failure(
                IllegalArgumentException("الرسالة طويلة جداً (الحد الأقصى $PUBLIC_CHAT_MAX_CHARS حرف).")
            )
        }

        val path = "$PUBLIC_CHAT_COLLECTION/$messageId"
        try {
            val uid = requireUid()
            if (ModerationHelper.isUserBanned(fs, uid)) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            fs.collection(PUBLIC_CHAT_COLLECTION)
                .document(messageId)
                .update(mapOf("text" to cleanText))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            val uid = currentUidOrNull()
            if (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                uid != null &&
                ModerationHelper.isUserBanned(fs, uid)
            ) {
                return@withContext Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
            }
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر تعديل الرسالة.")))
        }
    }

    /**
     * Deletes a message (only allowed for the message author by Firestore rules).
     */
    override suspend fun deleteMessage(messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val path = "$PUBLIC_CHAT_COLLECTION/$messageId"
        try {
            requireUid()
            fs.collection(PUBLIC_CHAT_COLLECTION)
                .document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(IllegalStateException(translateFirestoreMessage(e, "تعذر حذف الرسالة.")))
        }
    }

    /**
     * Submits a moderation report into reports/{reportId} for future admin review.
     */
    override suspend fun reportMessage(
        message: PublicChatMessage,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore
            ?: return@withContext Result.failure(IllegalStateException("خدمة Firestore غير مهيأة حالياً."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val reporterName = auth?.currentUser?.displayName?.trim()?.take(80).orEmpty()
        ModerationHelper.submitReport(
            db = fs,
            chatId = PUBLIC_CHAT_COLLECTION,
            chatName = "أفكار متعلم",
            messageCollection = PUBLIC_CHAT_COLLECTION,
            messageId = message.id,
            messageText = message.text,
            reportedUid = message.senderUid,
            reportedName = message.senderName,
            reporterUid = uid,
            reporterName = reporterName,
            reason = reason
        )
    }

    private fun parseMessage(doc: DocumentSnapshot): PublicChatMessage? {
        if (!doc.exists()) return null
        val data = doc.data ?: return null
        // Immediately hide messages soft-deleted by moderation
        if ((data["isDeleted"] as? Boolean) == true) return null
        val senderUid = (data["senderUid"] as? String).orEmpty()
        val senderName = (data["senderName"] as? String)?.ifBlank { "طالب مُتعلِّم" } ?: "طالب مُتعلِّم"
        val senderPhotoUrl = (data["senderPhotoUrl"] as? String)?.takeIf { it.isNotBlank() }
        val text = (data["text"] as? String).orEmpty()
        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        return PublicChatMessage(
            id = doc.id,
            senderUid = senderUid,
            senderName = senderName,
            senderPhotoUrl = senderPhotoUrl,
            text = text,
            createdAt = createdTs,
            createdAtMillis = createdTs?.toDate()?.time ?: System.currentTimeMillis()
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

    private fun translateFirestoreMessage(err: Exception, fallback: String): String {
        val code = (err as? FirebaseFirestoreException)?.code
        Log.e(PUBLIC_CHAT_TAG, "Firestore error ($code): ${err.message}", err)
        return when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "ليس لديك صلاحية تنفيذ هذا الإجراء. تأكد من تسجيل الدخول."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "تعذر الاتصال بخادم Firebase. تحقق من اتصال الإنترنت وحاول مرة أخرى."
            FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                "صيغة البيانات غير صالحة (تأكد أن النص لا يتجاوز 1000 حرف)."
            else -> err.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }
}
