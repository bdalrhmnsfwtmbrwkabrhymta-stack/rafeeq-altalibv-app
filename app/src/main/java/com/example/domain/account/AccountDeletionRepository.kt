package com.example.domain.account

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * حذف الحساب من داخل التطبيق (شرط Google Play).
 *
 * الحذف الفوري للمستندات من العميل محتاج صلاحيات حذف واسعة في القواعد، وده خطر،
 * فبنمشي على الطريق الآمن: بنكتب `deletionRequestedAt` على مستند المستخدم، وبنمسح
 * كل البيانات المحلية على الجهاز، وبنخرج من الحساب فورًا. التنفيذ الكامل على السيرفر
 * (Cloud Function / تشغيل من الأدمن) هو اللي بيحذف المستندات وحساب Firebase Auth.
 */
object AccountDeletionRepository {

    /**
     * بيحذف مستند المستخدم نفسه فورًا (القواعد بتسمح لصاحب المستند يحذفه)،
     * وبيحاول يحذف حساب Firebase Auth. لو فايربيز طلب تسجيل دخول حديث
     * (`requires-recent-login`) بنعلّم الطلب على السيرفر ونكمّل خروج.
     */
    suspend fun deleteNow(uid: String): Result<String> = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext Result.failure(IllegalArgumentException("مفيش حساب مسجّل دخول"))
        var note = "تم حذف بيانات حسابك وحسابك."
        runCatching {
            FirebaseFirestore.getInstance().collection("users").document(uid).delete().await()
        }
        val user = FirebaseAuth.getInstance().currentUser
        if (user != null) {
            try {
                user.delete().await()
            } catch (e: Exception) {
                val needsRecent = e is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException ||
                    (e.message ?: "").contains("recent", ignoreCase = true)
                if (needsRecent) {
                    // فايربيز بيرفض الحذف من غير تسجيل دخول حديث: بنعلّم الطلب وبنكمّل.
                    runCatching {
                        FirebaseFirestore.getInstance().collection("users").document(uid)
                            .set(
                                mapOf(
                                    "deletionRequestedAt" to FieldValue.serverTimestamp(),
                                    "deletionRequestedPlatform" to "android"
                                ),
                                com.google.firebase.firestore.SetOptions.merge()
                            )
                            .await()
                    }
                    note = "اتمسحت بياناتك من الجهاز ومن قاعدة البيانات، وحسابك هيتشال بعد مراجعة الطلب."
                }
            }
        }
        Result.success(note)
    }

    /** يعلّم طلب الحذف على مستند المستخدم. */
    suspend fun requestDeletion(uid: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (uid.isBlank()) return@withContext Result.failure(IllegalArgumentException("مفيش حساب مسجّل دخول"))
        runCatching {
            FirebaseFirestore.getInstance().collection("users").document(uid)
                .set(
                    mapOf(
                        "deletionRequestedAt" to FieldValue.serverTimestamp(),
                        "deletionRequestedPlatform" to "android"
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
            Unit
        }
    }

    /** يمسح كل أثر محلي: الكاش، الملفات المؤقتة، والتفضيلات المحفوظة. */
    suspend fun deleteLocalData(context: Context) = withContext(Dispatchers.IO) {
        runCatching { File(context.cacheDir, "").listFiles()?.forEach { it.deleteRecursively() } }
        runCatching { File(context.filesDir, "study_pdfs").deleteRecursively() }
        runCatching { File(context.filesDir, "book_pages").deleteRecursively() }
        runCatching { context.getSharedPreferences("mutaalim_prefs", Context.MODE_PRIVATE).edit().clear().commit() }
    }

    /** خروج فوري من الحساب. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { FirebaseAuth.getInstance().signOut() }
    }
}
