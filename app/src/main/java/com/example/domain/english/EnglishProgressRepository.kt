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
    val testTimestamp: Long,
    val lessonsCompleted: Int = 0,
    val exercisesDone: Int = 0,
    val correctAnswers: Int = 0,
    val mistakesOpen: Int = 0,
    val reviewDue: Int = 0,
    val masteredItems: Int = 0,
    val completedLessonIds: List<String> = emptyList()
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

    /**
     * Adds to the learner's running totals. Only real completions call this, so every
     * number the dashboard shows is a count of something the student actually did.
     */
    suspend fun addProgress(
        lessonId: String? = null,
        lessons: Int = 0,
        exercises: Int = 0,
        correct: Int = 0,
        mistakes: Int = 0,
        reviewDue: Int = 0,
        mastered: Int = 0
    ): Boolean = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext false
        if (lessonId.isNullOrBlank() && lessons == 0 && exercises == 0 && correct == 0 && mistakes == 0 && reviewDue == 0 && mastered == 0) {
            return@withContext true
        }
        try {
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (lessons != 0) updates["lessonsCompleted"] = FieldValue.increment(lessons.toLong())
            if (exercises != 0) updates["exercisesDone"] = FieldValue.increment(exercises.toLong())
            if (correct != 0) updates["correctAnswers"] = FieldValue.increment(correct.toLong())
            if (mistakes != 0) updates["mistakesOpen"] = FieldValue.increment(mistakes.toLong())
            if (reviewDue != 0) updates["reviewDue"] = FieldValue.increment(reviewDue.toLong())
            if (mastered != 0) updates["masteredItems"] = FieldValue.increment(mastered.toLong())
            if (!lessonId.isNullOrBlank()) updates["completedLessonIds"] = FieldValue.arrayUnion(lessonId)
            doc.set(updates, SetOptions.merge()).await()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Could not add English progress", t)
            false
        }
    }

    /** Reads the stored profile, or null when the student has not taken the test yet. */
    suspend fun loadProfile(): EnglishProfile? = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext null
        try {
            val snapshot = doc.get().await()
            if (!snapshot.exists()) return@withContext null
            // الطالب ممكن يخلص درس قبل ما يعمل اختبار المستوى، فالسجل بيتعمل من غير levelCode
            val levelCode = snapshot.getLong("levelCode")?.toInt() ?: 0
            @Suppress("UNCHECKED_CAST")
            val completed = (snapshot.get("completedLessonIds") as? List<Any?>)
                ?.mapNotNull { it as? String }
                ?: emptyList()
            EnglishProfile(
                levelCode = levelCode,
                overallPercentage = snapshot.getLong("overallPercentage")?.toInt() ?: 0,
                totalCorrect = snapshot.getLong("totalCorrect")?.toInt() ?: 0,
                totalQuestions = snapshot.getLong("totalQuestions")?.toInt() ?: 0,
                testTimestamp = snapshot.getLong("testTimestamp") ?: 0L,
                lessonsCompleted = snapshot.getLong("lessonsCompleted")?.toInt() ?: 0,
                exercisesDone = snapshot.getLong("exercisesDone")?.toInt() ?: 0,
                correctAnswers = snapshot.getLong("correctAnswers")?.toInt() ?: 0,
                mistakesOpen = snapshot.getLong("mistakesOpen")?.toInt() ?: 0,
                reviewDue = snapshot.getLong("reviewDue")?.toInt() ?: 0,
                masteredItems = snapshot.getLong("masteredItems")?.toInt() ?: 0,
                completedLessonIds = completed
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
