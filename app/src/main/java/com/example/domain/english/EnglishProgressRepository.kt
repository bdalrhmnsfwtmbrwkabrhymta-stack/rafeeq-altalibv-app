package com.example.domain.english

import android.content.Context
import android.util.Log
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * The learner's real English profile, stored server-side so it survives reinstalls
 * and follows the student between devices.
 *
 * Path: users/{uid}/english/profile
 */
data class EnglishProfile(
    val levelCode: Int,
    val overallPercentage: Int,
    val totalCorrect: Int,
    val totalQuestions: Int,
    val testTimestamp: Long
)

class EnglishProgressRepository(private val context: Context) {

    private fun firestore(): FirebaseFirestore? = try {
        resolveFirestoreDatabase(context)
    } catch (t: Throwable) {
        Log.e(TAG, "Firestore unavailable for English progress", t)
        null
    }

    private fun uid(): String? = try {
        FirebaseAuth.getInstance().currentUser?.uid
    } catch (t: Throwable) {
        null
    }

    private fun profileDoc(): com.google.firebase.firestore.DocumentReference? {
        val db = firestore() ?: return null
        val userId = uid() ?: return null
        return db.collection("users").document(userId).collection("english").document("profile")
    }

    /** Writes the placement result. Returns true only when the server accepted it. */
    suspend fun savePlacementResult(result: PlacementTestResult): Boolean = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext false
        try {
            doc.set(
                mapOf(
                    "levelCode" to result.determinedLevel.code,
                    "overallPercentage" to result.overallPercentage,
                    "totalCorrect" to result.totalCorrect,
                    "totalQuestions" to result.totalQuestions,
                    "testTimestamp" to result.testTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Could not save placement result", t)
            false
        }
    }

    /** Reads the stored profile, or null when the student has not taken the test yet. */
    suspend fun loadProfile(): EnglishProfile? = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext null
        try {
            val snapshot = doc.get().await()
            if (!snapshot.exists()) return@withContext null
            val levelCode = snapshot.getLong("levelCode")?.toInt() ?: return@withContext null
            EnglishProfile(
                levelCode = levelCode,
                overallPercentage = snapshot.getLong("overallPercentage")?.toInt() ?: 0,
                totalCorrect = snapshot.getLong("totalCorrect")?.toInt() ?: 0,
                totalQuestions = snapshot.getLong("totalQuestions")?.toInt() ?: 0,
                testTimestamp = snapshot.getLong("testTimestamp") ?: 0L
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Could not read English profile", t)
            null
        }
    }

    private companion object {
        const val TAG = "EnglishProgress"
    }
}
