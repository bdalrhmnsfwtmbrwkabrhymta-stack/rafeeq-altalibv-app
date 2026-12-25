package com.example.domain.moderation

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * الحظر: كل مستخدم بيكتب مستنداته تحت `blocks/{uid}/users/{blockedUid}`.
 * القواعد بتسمح لصاحب المستند بس بالقراءة والكتابة، فمحدش يعرف مين حظر مين.
 */
object BlocksRepository {

    private fun db() = FirebaseFirestore.getInstance()

    suspend fun block(blockerUid: String, blockedUid: String, blockedName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (blockerUid.isBlank() || blockedUid.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("مفيش مستخدم محدد"))
            }
            if (blockerUid == blockedUid) {
                return@withContext Result.failure(IllegalArgumentException("مش ممكن تحظر نفسك"))
            }
            runCatching {
                db().collection("blocks").document(blockerUid)
                    .collection("users").document(blockedUid)
                    .set(
                        mapOf(
                            "blockedUid" to blockedUid,
                            "blockedName" to blockedName,
                            "createdAt" to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    )
                    .await()
                Unit
            }
        }

    suspend fun unblock(blockerUid: String, blockedUid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                db().collection("blocks").document(blockerUid)
                    .collection("users").document(blockedUid)
                    .delete()
                    .await()
                Unit
            }
        }

    suspend fun blockedUids(blockerUid: String): Set<String> = withContext(Dispatchers.IO) {
        if (blockerUid.isBlank()) return@withContext emptySet()
        runCatching {
            db().collection("blocks").document(blockerUid).collection("users").get().await()
                .documents.map { it.id }.filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet())
    }
}
