package com.example.domain.computer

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
 * تقدم الطالب في قسم تعلم الحاسوب، محفوظ على السيرفر عشان يفضل موجود بعد إعادة التثبيت.
 *
 * Path: users/{uid}/computer/profile
 * كل رقم هنا ناتج عن فعل حقيقي عمله الطالب: تحديد مستوى، أو درس خلّصه، أو تمرين حلّه.
 */
data class ComputerProfile(
    val levelCode: Int,
    val placementPercentage: Int,
    val totalCorrect: Int,
    val totalQuestions: Int,
    val testTimestamp: Long,
    val lessonsCompleted: Int = 0,
    val exercisesDone: Int = 0,
    val correctAnswers: Int = 0,
    val mistakes: Int = 0,
    val completedLessonIds: List<String> = emptyList()
)

class ComputerProgressRepository(private val context: Context) {

    private fun firestore(): FirebaseFirestore? = try {
        resolveFirestoreDatabase(context)
    } catch (t: Throwable) {
        Log.e(TAG, "Firestore unavailable for computer progress", t)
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
        return db.collection("users").document(userId).collection("computer").document("profile")
    }

    /** Saves the placement result. Returns true only when the server accepted it. */
    suspend fun savePlacementResult(result: ComputerPlacementResult): Boolean = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext false
        try {
            doc.set(
                mapOf(
                    "levelCode" to result.determinedLevel,
                    "placementPercentage" to result.percentage,
                    "totalCorrect" to result.totalCorrect,
                    "totalQuestions" to result.totalQuestions,
                    "testTimestamp" to result.timestamp,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Could not save computer placement result", t)
            false
        }
    }

    /**
     * Adds to the learner's running totals after a real lesson or exercise.
     * lessonId is stored in an array so the path can show what was finished.
     */
    suspend fun addProgress(
        lessonId: String? = null,
        lessons: Int = 0,
        exercises: Int = 0,
        correct: Int = 0,
        mistakes: Int = 0
    ): Boolean = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext false
        if (lessonId == null && lessons == 0 && exercises == 0 && correct == 0 && mistakes == 0) {
            return@withContext true
        }
        try {
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (lessons != 0) updates["lessonsCompleted"] = FieldValue.increment(lessons.toLong())
            if (exercises != 0) updates["exercisesDone"] = FieldValue.increment(exercises.toLong())
            if (correct != 0) updates["correctAnswers"] = FieldValue.increment(correct.toLong())
            if (mistakes != 0) updates["mistakes"] = FieldValue.increment(mistakes.toLong())
            if (!lessonId.isNullOrBlank()) updates["completedLessonIds"] = FieldValue.arrayUnion(lessonId)
            doc.set(updates, SetOptions.merge()).await()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Could not add computer progress", t)
            false
        }
    }

    /** Reads the stored profile, or null when the student has not taken the placement test yet. */
    suspend fun loadProfile(): ComputerProfile? = withContext(Dispatchers.IO) {
        val doc = profileDoc() ?: return@withContext null
        try {
            val snapshot = doc.get().await()
            if (!snapshot.exists()) return@withContext null
            // الطالب ممكن يخلص درس قبل ما يعمل اختبار المستوى، فالسجل بيتعمل من غير
            // levelCode. لو رجّعنا null هنا، تقدّمه المسجّل كان بيختفي من الشاشة.
            val levelCode = snapshot.getLong("levelCode")?.toInt() ?: 0
            @Suppress("UNCHECKED_CAST")
            val completed = (snapshot.get("completedLessonIds") as? List<Any?>)
                ?.mapNotNull { it as? String }
                ?: emptyList()
            ComputerProfile(
                levelCode = levelCode,
                placementPercentage = snapshot.getLong("placementPercentage")?.toInt() ?: 0,
                totalCorrect = snapshot.getLong("totalCorrect")?.toInt() ?: 0,
                totalQuestions = snapshot.getLong("totalQuestions")?.toInt() ?: 0,
                testTimestamp = snapshot.getLong("testTimestamp") ?: 0L,
                lessonsCompleted = snapshot.getLong("lessonsCompleted")?.toInt() ?: 0,
                exercisesDone = snapshot.getLong("exercisesDone")?.toInt() ?: 0,
                correctAnswers = snapshot.getLong("correctAnswers")?.toInt() ?: 0,
                mistakes = snapshot.getLong("mistakes")?.toInt() ?: 0,
                completedLessonIds = completed
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Could not read computer profile", t)
            null
        }
    }

    private companion object {
        const val TAG = "ComputerProgress"
    }
}
