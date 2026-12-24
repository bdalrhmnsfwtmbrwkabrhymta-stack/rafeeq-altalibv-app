package com.example.domain.computer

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
 * تقدم الطالب في قسم تعلم الحاسوب.
 *
 * الترتيب: الجهاز الأول، والسيرفر بعد كده. التقدم بيتكتب محليًا على طول، وبعدها
 * بيتحاول يتزامن مع Firestore لو الشبكة والحساب متاحين. قبل كده كان السيرفر هو
 * المصدر الوحيد، فطالب من غير نت أو من غير تسجيل دخول كان بيخلّص درس ويشوف
 * تقدّمه ضاع. القراءة بتدمج المحلي مع السيرفر وتاخد الأكبر، فاللي اتحفظ على
 * الجهاز مبيضيعش واللي اتحفظ على السيرفر بيرجع لو التطبيق اتثبّت من جديد.
 *
 * Path on the server: users/{uid}/computer/profile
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

    private val localPrefs by lazy {
        context.applicationContext.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
    }

    private val appContext = context.applicationContext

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

    // ---------------------------------------------------------------- local store

    private fun readLocal(): ComputerProfile? {
        val raw = localPrefs.getString(LOCAL_KEY, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val ids = obj.optJSONArray("completedLessonIds")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            ComputerProfile(
                levelCode = obj.optInt("levelCode", 0),
                placementPercentage = obj.optInt("placementPercentage", 0),
                totalCorrect = obj.optInt("totalCorrect", 0),
                totalQuestions = obj.optInt("totalQuestions", 0),
                testTimestamp = obj.optLong("testTimestamp", 0L),
                lessonsCompleted = obj.optInt("lessonsCompleted", 0),
                exercisesDone = obj.optInt("exercisesDone", 0),
                correctAnswers = obj.optInt("correctAnswers", 0),
                mistakes = obj.optInt("mistakes", 0),
                completedLessonIds = ids
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Could not parse local computer profile", t)
            null
        }
    }

    private fun toJson(profile: ComputerProfile): JSONObject = JSONObject().apply {
        put("levelCode", profile.levelCode)
        put("placementPercentage", profile.placementPercentage)
        put("totalCorrect", profile.totalCorrect)
        put("totalQuestions", profile.totalQuestions)
        put("testTimestamp", profile.testTimestamp)
        put("lessonsCompleted", profile.lessonsCompleted)
        put("exercisesDone", profile.exercisesDone)
        put("correctAnswers", profile.correctAnswers)
        put("mistakes", profile.mistakes)
        put("completedLessonIds", JSONArray(profile.completedLessonIds))
    }

    private fun writeLocal(profile: ComputerProfile) {
        localPrefs.edit().putString(LOCAL_KEY, toJson(profile).toString()).apply()
    }

    private fun merge(local: ComputerProfile?, remote: ComputerProfile?): ComputerProfile? {
        if (local == null) return remote
        if (remote == null) return local
        val ids = (local.completedLessonIds + remote.completedLessonIds).distinct()
        return ComputerProfile(
            levelCode = maxOf(local.levelCode, remote.levelCode),
            placementPercentage = maxOf(local.placementPercentage, remote.placementPercentage),
            totalCorrect = maxOf(local.totalCorrect, remote.totalCorrect),
            totalQuestions = maxOf(local.totalQuestions, remote.totalQuestions),
            testTimestamp = maxOf(local.testTimestamp, remote.testTimestamp),
            lessonsCompleted = maxOf(local.lessonsCompleted, remote.lessonsCompleted, ids.size),
            exercisesDone = maxOf(local.exercisesDone, remote.exercisesDone),
            correctAnswers = maxOf(local.correctAnswers, remote.correctAnswers),
            mistakes = maxOf(local.mistakes, remote.mistakes),
            completedLessonIds = ids
        )
    }

    // ---------------------------------------------------------------- public API

    /**
     * Saves the placement result. Returns true when it is stored on the device, which is
     * the source of truth; the server copy is best effort and its failure only costs sync.
     */
    suspend fun savePlacementResult(result: ComputerPlacementResult): Boolean = withContext(Dispatchers.IO) {
        val base = readLocal()
        val profile = (base ?: ComputerProfile(
            levelCode = 0,
            placementPercentage = 0,
            totalCorrect = 0,
            totalQuestions = 0,
            testTimestamp = 0L
        )).copy(
            levelCode = result.determinedLevel,
            placementPercentage = result.percentage,
            totalCorrect = result.totalCorrect,
            totalQuestions = result.totalQuestions,
            testTimestamp = result.timestamp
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
                            "levelCode" to result.determinedLevel,
                            "placementPercentage" to result.percentage,
                            "totalCorrect" to result.totalCorrect,
                            "totalQuestions" to result.totalQuestions,
                            "testTimestamp" to result.timestamp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    ).await()
                } catch (t: Throwable) {
                    Log.e(TAG, "Could not sync computer placement result", t)
                }
            }
        }
        true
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
        if (lessonId == null && lessons == 0 && exercises == 0 && correct == 0 && mistakes == 0) {
            return@withContext true
        }
        val base = readLocal() ?: ComputerProfile(
            levelCode = 0,
            placementPercentage = 0,
            totalCorrect = 0,
            totalQuestions = 0,
            testTimestamp = 0L
        )
        val ids = if (!lessonId.isNullOrBlank() && !base.completedLessonIds.contains(lessonId)) {
            base.completedLessonIds + lessonId
        } else {
            base.completedLessonIds
        }
        val updated = base.copy(
            lessonsCompleted = base.lessonsCompleted + lessons,
            exercisesDone = base.exercisesDone + exercises,
            correctAnswers = base.correctAnswers + correct,
            mistakes = base.mistakes + mistakes,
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
                val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
                if (lessons != 0) updates["lessonsCompleted"] = FieldValue.increment(lessons.toLong())
                if (exercises != 0) updates["exercisesDone"] = FieldValue.increment(exercises.toLong())
                if (correct != 0) updates["correctAnswers"] = FieldValue.increment(correct.toLong())
                if (mistakes != 0) updates["mistakes"] = FieldValue.increment(mistakes.toLong())
                if (!lessonId.isNullOrBlank()) updates["completedLessonIds"] = FieldValue.arrayUnion(lessonId)
                doc.set(updates, SetOptions.merge()).await()
            } catch (t: Throwable) {
                Log.e(TAG, "Could not sync computer progress", t)
            }
        }
        true
    }

    /**
     * Reads the stored profile, or null when the student has not started yet.
     * The device copy is merged with the server copy so neither one loses progress.
     */
    suspend fun loadProfile(): ComputerProfile? = withContext(Dispatchers.IO) {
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
                ComputerProfile(
                    levelCode = snapshot.getLong("levelCode")?.toInt() ?: 0,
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
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Could not read computer profile from server", t)
            null
        }
        val merged = merge(local, remote)
        if (merged != null && merged != local) writeLocal(merged)
        merged
    }

    // ---------------------------------------------------------------- server store

    /** تقدّم الحاسوب على سيرفر اللابتوب: PUT /progress/computer (الـuid من التوكن). */
    private suspend fun pushServer(profile: ComputerProfile) {
        val client = storageClientFor(appContext) ?: return
        try {
            client.putJson(PROGRESS_PATH, JSONObject().put("profile", toJson(profile)), bearerOnly = true)
        } catch (t: Throwable) {
            Log.e(TAG, "Could not sync computer progress to the server", t)
        }
    }

    private suspend fun pullServer(): ComputerProfile? = try {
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
            ComputerProfile(
                levelCode = obj.optInt("levelCode", 0),
                placementPercentage = obj.optInt("placementPercentage", 0),
                totalCorrect = obj.optInt("totalCorrect", 0),
                totalQuestions = obj.optInt("totalQuestions", 0),
                testTimestamp = obj.optLong("testTimestamp", 0L),
                lessonsCompleted = obj.optInt("lessonsCompleted", 0),
                exercisesDone = obj.optInt("exercisesDone", 0),
                correctAnswers = obj.optInt("correctAnswers", 0),
                mistakes = obj.optInt("mistakes", 0),
                completedLessonIds = ids
            )
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Could not read computer progress from the server", t)
        null
    }

    private companion object {
        const val TAG = "ComputerProgress"
        const val LOCAL_PREFS = "computer_progress_local"
        const val LOCAL_KEY = "profile_json"
        const val PROGRESS_PATH = "/progress/computer"
    }
}
