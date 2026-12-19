package com.example.domain.feedback

import android.content.Context
import android.util.Log
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import java.util.UUID

private const val TAG = "FeedbackRepo"

/** Firestore collection that receives everything students send from "مشكلة أو اقتراح". */
const val FEEDBACK_COLLECTION = "app_feedback"

class FeedbackRepository(private val context: Context) {

    /**
     * Writes the message to Firestore so it reaches the developer.
     * If the write fails (offline, no rules access), the message is kept on the device instead
     * so the screen never dead-ends, and the caller still gets a clear result.
     */
    suspend fun submit(
        kind: String,
        message: String,
        userName: String,
        userContact: String
    ): Result<Boolean> {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("empty message"))

        val auth = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val payload = mapOf(
            "kind" to kind,
            "message" to trimmed,
            "userName" to userName,
            "userContact" to userContact,
            "uid" to (auth?.uid ?: ""),
            "email" to (auth?.email ?: ""),
            "appVersion" to runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
            }.getOrDefault(""),
            "createdAt" to FieldValue.serverTimestamp()
        )

        return try {
            resolveFirestoreDatabase(context)
                .collection(FEEDBACK_COLLECTION)
                .document(UUID.randomUUID().toString())
                .set(payload)
                .await()
            Result.success(true)
        } catch (t: Throwable) {
            Log.w(TAG, "Feedback write failed; keeping it on the device", t)
            storeLocally(kind, trimmed).map { false }
        }
    }

    private fun storeLocally(kind: String, message: String): Result<Boolean> = runCatching {
        val prefs = context.applicationContext
            .getSharedPreferences("pending_feedback", Context.MODE_PRIVATE)
        val existing = prefs.getString("items", "").orEmpty()
        val entry = "${System.currentTimeMillis()}|$kind|${message.replace("\n", " ")}"
        prefs.edit()
            .putString("items", if (existing.isBlank()) entry else "$existing\n$entry")
            .apply()
        true
    }
}
