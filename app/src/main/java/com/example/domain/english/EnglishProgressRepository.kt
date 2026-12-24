package com.example.domain.english

import android.content.Context
import android.util.Log
import com.example.domain.firebase.resolveFirestoreDatabase
import com.example.domain.server.storageClientFor
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.hawas.study.dofaati.data.BatchBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The learner's real English profile.
 *
 * Device first, server second. Every number is written to the phone immediately and
 * synced to Firestore when the account and the network allow it; reading merges both
 * copies and keeps the larger figure, so a lesson finished offline is never lost and a
 * reinstall can still pull the history back. Before this the server was the only store,
 * which meant a student with no connection could finish a lesson and watch the progress
 * disappear.
 *
 * Path on the server: users/{uid}/english/profile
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

    private val localPrefs by lazy {
        context.applicationContext.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
    }

    private val appContext = context.applicationContext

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

    // ---------------------------------------------------------------- local store

    private fun emptyProfile() = EnglishProfile(
        levelCode = 0,
        overallPercentage = 0,
        totalCorrect = 0,
        totalQuestions = 0,
        testTimestamp = 0L
    )

    private fun readLocal(): EnglishProfile? {
        val raw = localPrefs.getString(LOCAL_KEY, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val ids = obj.optJSONArray("completedLessonIds")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            EnglishProfile(
                levelCode = obj.optInt("levelCode", 0),
                overallPercentage = obj.optInt("overallPercentage", 0),
                totalCorrect = obj.optInt("totalCorrect", 0),
                totalQuestions = obj.optInt("totalQuestions", 0),
                testTimestamp = obj.optLong("testTimestamp", 0L),
                lessonsCompleted = obj.optInt("lessonsCompleted", 0),
                exercisesDone = obj.optInt("exercisesDone", 0),
                correctAnswers = obj.optInt("correctAnswers", 0),
                mistakesOpen = obj.optInt("mistakesOpen", 0),
                reviewDue = obj.optInt("reviewDue", 0),
                masteredItems = obj.optInt("masteredItems", 0),
                completedLessonIds = ids
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Could not parse local English profile", t)
            null
        }
    }

    private fun toJson(profile: EnglishProfile): JSONObject = JSONObject().apply {
        put("levelCode", profile.levelCode)
        put("overallPercentage", profile.overallPercentage)
        put("totalCorrect", profile.totalCorrect)
        put("totalQuestions", profile.totalQuestions)
        put("testTimestamp", profile.testTimestamp)
        put("lessonsCompleted", profile.lessonsCompleted)
        put("exercisesDone", profile.exercisesDone)
        put("correctAnswers", profile.correctAnswers)
        put("mistakesOpen", profile.mistakesOpen)
        put("reviewDue", profile.reviewDue)
        put("masteredItems", profile.masteredItems)
        put("completedLessonIds", JSONArray(profile.completedLessonIds))
    }

    private fun writeLocal(profile: EnglishProfile) {
        localPrefs.edit().putString(LOCAL_KEY, toJson(profile).toString()).apply()
    }

    private fun merge(local: EnglishProfile?, remote: EnglishProfile?): EnglishProfile? {
        if (local == null) return remote
        if (remote == null) return local
        val ids = (local.completedLessonIds + remote.completedLessonIds).distinct()
        return EnglishProfile(
            levelCode = maxOf(local.levelCode, remote.levelCode),
            overallPercentage = maxOf(local.overallPercentage, remote.overallPercentage),
            totalCorrect = maxOf(local.totalCorrect, remote.totalCorrect),
            totalQuestions = maxOf(local.totalQuestions, remote.totalQuestions),
            testTimestamp = maxOf(local.testTimestamp, remote.testTimestamp),
            lessonsCompleted = maxOf(local.lessonsCompleted, remote.lessonsCompleted, ids.size),
            exercisesDone = maxOf(local.exercisesDone, remote.exercisesDone),
            correctAnswers = maxOf(local.correctAnswers, remote.correctAnswers),
            mistakesOpen = maxOf(local.mistakesOpen, remote.mistakesOpen),
            reviewDue = maxOf(local.reviewDue, remote.reviewDue),
            masteredItems = maxOf(local.masteredItems, remote.masteredItems),
            completedLessonIds = ids
        )
    }

    // ---------------------------------------------------------------- public API

    /**
     * Writes the placement result. Returns true when it is stored on the device, which is
     * the source of truth; the server copy is best effort and its failure only costs sync.
     */
    suspend fun savePlacementResult(result: PlacementTestResult): Boolean = withContext(Dispatchers.IO) {
        val base = readLocal() ?: emptyProfile()
        val profile = base.copy(
            levelCode = result.determinedLevel.code,
            overallPercentage = result.overallPercentage,
            totalCorrect = result.totalCorrect,
            totalQuestions = result.totalQuestions,
            testTimestamp = result.testTimestamp
        )
        writeLocal(profile)

        if (BatchBackend.isServer) {
            pushServer(profile)
        } else {
            val doc = profileDoc()
            if (doc != null) {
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
                } catch (t: Throwable) {
                    Log.e(TAG, "Could not sync placement result", t)
                }
            }
        }
        true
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
        if (lessonId.isNullOrBlank() && lessons == 0 && exercises == 0 && correct == 0 &&
            mistakes == 0 && reviewDue == 0 && mastered == 0
        ) {
            return@withContext true
        }
        val base = readLocal() ?: emptyProfile()
        val ids = if (!lessonId.isNullOrBlank() && !base.completedLessonIds.contains(lessonId)) {
            base.completedLessonIds + lessonId
        } else {
            base.completedLessonIds
        }
        val updated = base.copy(
            lessonsCompleted = base.lessonsCompleted + lessons,
            exercisesDone = base.exercisesDone + exercises,
            correctAnswers = base.correctAnswers + correct,
            mistakesOpen = base.mistakesOpen + mistakes,
            reviewDue = base.reviewDue + reviewDue,
            masteredItems = base.masteredItems + mastered,
            completedLessonIds = ids
        )
        writeLocal(updated)

        if (BatchBackend.isServer) {
            pushServer(updated)
            return@withContext true
        }

        val doc = profileDoc()
        if (doc != null) {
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
            } catch (t: Throwable) {
                Log.e(TAG, "Could not sync English progress", t)
            }
        }
        true
    }

    /**
     * Reads the stored profile, or null when the student has not started yet.
     * The device copy is merged with the server copy so neither one loses progress.
     */
    suspend fun loadProfile(): EnglishProfile? = withContext(Dispatchers.IO) {
        val local = readLocal()
        if (BatchBackend.isServer) {
            val remote = pullServer()
            val merged = merge(local, remote)
            if (merged != null && merged != local) writeLocal(merged)
            // لو الدمج ضم حاجة من الجهاز، نرفعها للسيرفر مرة واحدة
            if (merged != null && merged != remote) pushServer(merged)
            return@withContext merged
        }
        val doc = profileDoc() ?: return@withContext local
        val remote = try {
            val snapshot = doc.get().await()
            if (!snapshot.exists()) {
                null
            } else {
                @Suppress("UNCHECKED_CAST")
                val completed = (snapshot.get("completedLessonIds") as? List<Any?>)
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                EnglishProfile(
                    levelCode = snapshot.getLong("levelCode")?.toInt() ?: 0,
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
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Could not read English profile from server", t)
            null
        }
        val merged = merge(local, remote)
        if (merged != null && merged != local) writeLocal(merged)
        merged
    }

    // ---------------------------------------------------------------- server store

    /** التقدّم على سيرفر اللابتوب: PUT /progress/english (الـuid من التوكن). */
    private suspend fun pushServer(profile: EnglishProfile) {
        val client = storageClientFor(appContext) ?: return
        try {
            client.putJson(PROGRESS_PATH, JSONObject().put("profile", toJson(profile)), bearerOnly = true)
        } catch (t: Throwable) {
            Log.e(TAG, "Could not sync English progress to the server", t)
        }
    }

    private suspend fun pullServer(): EnglishProfile? = try {
        val obj = storageClientFor(appContext)
            ?.getJson(PROGRESS_PATH, bearerOnly = true)
            ?.getOrNull()
            ?.optJSONObject("profile")
        if (obj == null) {
            null
        } else {
            val ids = obj.optJSONArray("completedLessonIds")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            EnglishProfile(
                levelCode = obj.optInt("levelCode", 0),
                overallPercentage = obj.optInt("overallPercentage", 0),
                totalCorrect = obj.optInt("totalCorrect", 0),
                totalQuestions = obj.optInt("totalQuestions", 0),
                testTimestamp = obj.optLong("testTimestamp", 0L),
                lessonsCompleted = obj.optInt("lessonsCompleted", 0),
                exercisesDone = obj.optInt("exercisesDone", 0),
                correctAnswers = obj.optInt("correctAnswers", 0),
                mistakesOpen = obj.optInt("mistakesOpen", 0),
                reviewDue = obj.optInt("reviewDue", 0),
                masteredItems = obj.optInt("masteredItems", 0),
                completedLessonIds = ids
            )
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Could not read English progress from the server", t)
        null
    }

    private companion object {
        const val TAG = "EnglishProgress"
        const val LOCAL_PREFS = "english_progress_local"
        const val LOCAL_KEY = "profile_json"
        const val PROGRESS_PATH = "/progress/english"
    }
}
