package com.example.domain.admin

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import com.hawas.study.dofaati.data.CloudErrorMessages

/**
 * Shared client-side moderation helper used by Dofaat & Afkar Mutallim repositories
 * to check active user bans and submit duplicate-proof reports matching `firestore.rules`.
 */
object ModerationHelper {

    /**
     * Checks `bans/{uid}` in the named Firestore database.
     * Rules permit a signed-in user to `get` their own ban document.
     */
    suspend fun isUserBanned(db: FirebaseFirestore, uid: String): Boolean {
        if (uid.isBlank()) return false
        return try {
            db.collection("bans").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Submits a duplicate-proof report to `reports/{chatId}_{messageId}_{reporterUid}`.
     * Prevents duplicate reporting both by pre-checking existence and via Firestore create-only rules.
     */
    suspend fun submitReport(
        db: FirebaseFirestore,
        chatId: String,
        chatName: String,
        messageCollection: String,
        messageId: String,
        messageText: String,
        reportedUid: String,
        reportedName: String,
        reporterUid: String,
        reporterName: String,
        reason: String
    ): Result<Unit> {
        val cleanReason = reason.trim()
        if (cleanReason !in MODERATION_REPORT_REASONS) {
            return Result.failure(IllegalArgumentException("يرجى اختيار سبب صحيح للإبلاغ."))
        }
        if (chatId.isBlank() || messageId.isBlank() || reportedUid.isBlank() || reporterUid.isBlank()) {
            return Result.failure(IllegalArgumentException("بيانات الرسالة غير مكتملة للإبلاغ."))
        }

        if (isUserBanned(db, reporterUid)) {
            return Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
        }

        val reportId = buildDeterministicReportId(chatId, messageId, reporterUid)
        val reportRef = db.collection("reports").document(reportId)

        return try {
            // Pre-check to show clean duplicate-report message without relying only on PERMISSION_DENIED
            val existing = runCatching { reportRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                return Result.failure(IllegalStateException(DUPLICATE_REPORT_MESSAGE))
            }

            val payload = mutableMapOf<String, Any?>(
                "messageId" to messageId,
                "chatId" to chatId,
                "chatName" to chatName.trim().take(100).takeIf { it.isNotBlank() },
                "messageCollection" to messageCollection,
                "messageText" to messageText.trim().take(1000).ifBlank { "(رسالة)" },
                "reportedUid" to reportedUid,
                "reportedName" to reportedName.trim().take(80).takeIf { it.isNotBlank() },
                "reporterUid" to reporterUid,
                "reporterName" to reporterName.trim().take(80).takeIf { it.isNotBlank() },
                "reason" to cleanReason,
                "status" to ReportStatus.OPEN.raw,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            @Suppress("UNCHECKED_CAST")
            reportRef.set(payload as Map<String, Any>).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                if (isUserBanned(db, reporterUid)) {
                    Result.failure(IllegalStateException(BANNED_SEND_MESSAGE))
                } else {
                    val alreadyReported = runCatching { reportRef.get().await().exists() }.getOrDefault(false)
                    if (alreadyReported) {
                        Result.failure(IllegalStateException(DUPLICATE_REPORT_MESSAGE))
                    } else {
                        Result.failure(IllegalStateException("تعذر إرسال البلاغ. تحقق من تسجيل الدخول."))
                    }
                }
            } else {
                Result.failure(IllegalStateException(CloudErrorMessages.forThrowableOr(e, "تعذر إرسال البلاغ حاليًا.")))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.forThrowableOr(e, "تعذر إرسال البلاغ حاليًا.")))
        }
    }
}
