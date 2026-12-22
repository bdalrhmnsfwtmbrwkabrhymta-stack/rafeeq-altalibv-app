package com.hawas.study.dofaati.data

import android.content.Context
import com.example.domain.firebase.OperationType
import com.example.domain.firebase.handleFirestoreError
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** دفعة كما هي على السيرفر: بيانات تعريف بس، من غير أي محتوى. */
data class CloudBatch(
    val batchId: String,
    val title: String,
    val code: String,
    val educationalStage: String,
    val gradeYear: String,
    val creatorUid: String,
    val creatorName: String,
    val studentsCount: Int,
    /** مفتاح «الطلبات تتدقق قبل الدخول» — الافتراضي إنه مطلوب. */
    val approvalRequired: Boolean = true,
    /** أسماء المواد وقت الإنشاء، عشان العضو الجديد يشوفها على جهازه. */
    val subjectNames: List<String> = emptyList(),
    /** صورة الدفعة (base64 مضغوط) — اختيارية. */
    val imageBase64: String = ""
)

/** عضو في الدفعة على السيرفر: الاسم والدور (STUDENT أو SUPERVISOR). */
data class CloudMember(
    val uid: String,
    val displayName: String,
    val role: String
) {
    val isSupervisor: Boolean get() = role == "SUPERVISOR"
}

/** طلب انضمام بحالته على السيرفر: PENDING أو APPROVED أو REJECTED. */
data class CloudJoinRequest(
    val userId: String,
    val displayName: String,
    val status: String,
    val requestedAtMillis: Long,
    val note: String,
    val decidedBy: String
) {
    val isPending: Boolean get() = status == "PENDING"
    val isApproved: Boolean get() = status == "APPROVED"
    val isRejected: Boolean get() = status == "REJECTED"
}

/**
 * دفعاتي على Firebase: الدفعة نفسها (cohorts) + فهرس البحث (batch_index) +
 * كود الدفعة (cohort_codes) + الأعضاء والطلبات. القواعد هي اللي بتمنع:
 * الفهرس مقروء لأي مستخدم مسجل، والمحتوى للأعضاء المعتمدين بس، وحالة الطلب
 * على السيرفر مش استنتاج على الجهاز.
 */
class DofaatiBatchesCloudRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = {
        try {
            Firebase.auth
        } catch (_: Throwable) {
            null
        }
    }
) {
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
                if (com.google.firebase.FirebaseApp.getApps(appCtx).isNotEmpty()) Firebase.auth else null
            } catch (_: Throwable) {
                null
            }
        }
    )

    private val firestore: FirebaseFirestore?
        get() = dbProvider()

    private val auth: FirebaseAuth?
        get() = authProvider()

    val currentUid: String?
        get() = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }

    val isSignedIn: Boolean
        get() = currentUid != null

    fun requireUid(): String = currentUid
        ?: throw IllegalStateException("سجّل الدخول بحساب Google الأول، الدفعات المشتركة بتحتاج حساب.")

    /**
     * قبل أي كتابة: لو التوكن قديم أو الجلسة مش متجددة، بنجدده الأول.
     * كده لو السيرفر رفض بعد كده، الرفض حقيقي مش توكن بايت.
     */
    private suspend fun refreshTokenIfSignedIn() {
        val user = auth?.currentUser ?: return
        runCatching { user.getIdToken(true).await() }
    }

    private fun batches(): FirebaseFirestore = firestore
        ?: throw IllegalStateException("خدمة السحابة غير متاحة حاليًا.")

    private fun fs(): FirebaseFirestore? = firestore

    /** توليد كود ٨ أرقام زي اللي في الشاشة. */
    fun generateCode(): String {
        val first = (1000..9999).random()
        val second = (1000..9999).random()
        return "$first$second"
    }

    /**
     * إنشاء دفعة: مستند الدفعة، فهرس البحث، مستند الكود، وعضوية المشرف.
     */
    suspend fun createBatch(
        title: String,
        code: String,
        educationalStage: String,
        gradeYear: String,
        displayName: String,
        approvalRequired: Boolean = true,
        subjectNames: List<String> = emptyList(),
        imageBase64: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("اكتب اسم الدفعة الأول"))
        }
        val cleanCode = code.filter { it.isDigit() }.take(8)
        if (cleanCode.length != 8) {
            return@withContext Result.failure(IllegalArgumentException("كود الدفعة لازم ٨ أرقام"))
        }
        val cleanName = displayName.trim().take(80).ifBlank { "مشرف الدفعة" }
        val cleanStage = educationalStage.trim().take(40).ifBlank { "ثانوي" }
        val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
        var path = "cohorts"
        // قيم للتشخيص لو الكتابة فشلت (الحقول المبعوتة + creatorUid + visibility)
        var diagPayloadKeys: List<String> = emptyList()
        var diagCreatorUid: String = ""
        var diagVisibility: String = ""
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            val batchId = fs.collection("cohorts").document().id
            path = "cohorts/$batchId"

            val cohortPayload = mapOf(
                "cohortId" to batchId,
                "title" to cleanTitle,
                "educationalStage" to cleanStage,
                "gradeYear" to cleanGrade,
                "creatorUid" to uid,
                "pinnedNotice" to "",
                "visibility" to "PUBLIC_COHORT",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val extendedPayload = cohortPayload + mapOf(
                "approvalRequired" to approvalRequired,
                "subjectNames" to subjectNames.take(20)
            ) + (if (imageBase64.isNotBlank()) mapOf("imageBase64" to imageBase64) else emptyMap())
            diagPayloadKeys = extendedPayload.keys.sorted()
            diagCreatorUid = uid
            diagVisibility = "PUBLIC_COHORT"
            // سطر تشخيص واحد: أسماء الحقول اللي بتتبعت فعلًا + طول الصورة.
            android.util.Log.i(
                "DofaatiCloud",
                "cohort create payload keys=" + extendedPayload.keys.sorted() +
                    " imageBase64Len=" + imageBase64.length +
                    " visibility=" + extendedPayload["visibility"]
            )
            try {
                fs.collection("cohorts").document(batchId).set(extendedPayload).await()
                // ملاحظة مهمة: ممنوع نكتب عضوية المشرف هنا كمان. فيه كتابة واحدة بس
                // بعد الفهرسة والكود تحت. الكتابة التانية بتتحول لـUPDATE، وقاعدة
                // العضوية بتشترط incoming().joinedAt == existing().joinedAt — وأي
                // serverTimestamp جديد بيغيّرها فالسيرفر بيرفض بـPERMISSION_DENIED
                // (وده بالظبط اللي كان بيحصل على تليفون المستخدم).
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // القواعد القديمة ممكن ترفض حقول إضافية (زي الصورة). بننزل بالكتابة
                // خطوة خطوة: كل الحقول → كل الحقول من غير الصورة → الحقول الأساسية بس.
                // المهم إن الدفعة نفسها تتعمل من أي حساب مهما كانت نسخة القواعد.
                if (!CloudErrorMessages.isPermissionDenied(e.message)) throw e
                val withoutImage = cohortPayload + mapOf(
                    "approvalRequired" to approvalRequired,
                    "subjectNames" to subjectNames.take(20)
                )
                val stepped = runCatching {
                    fs.collection("cohorts").document(batchId).set(withoutImage).await()
                }
                if (stepped.isFailure) {
                    fs.collection("cohorts").document(batchId).set(cohortPayload).await()
                }
            }

            // الفهرس والكود مساعدين للبحث والدخول بالكود، مش شرط لوجود الدفعة.
            // لو قواعد السيرفر رفضتهم، الدفعة نفسها لازم تفضل ناجحة والمستخدم ما يتقفلش.
            runCatching {
                fs.collection("batch_index").document(batchId).set(
                    mapOf(
                        "cohortId" to batchId,
                        "title" to cleanTitle,
                        "educationalStage" to cleanStage,
                        "gradeYear" to cleanGrade,
                        "creatorUid" to uid,
                        "creatorName" to cleanName,
                        "studentsCount" to 1
                    )
                ).await()
            }

            runCatching {
                fs.collection("cohort_codes").document(cleanCode).set(
                    mapOf(
                        "cohortId" to batchId,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // عضوية المشرف: القواعد بتشترط userId==auth.uid وdisplayName وgradeYear
            // نص ١–٨٠ حرف (أي واحد فاضي = PERMISSION_DENIED). بنضمن القيم وبنحاول
            // بالترتيب: كامل → بدون role، ولو الاتنين فشلوا بنمسح الدفعة (rollback)
            // عشان ما نسيبهاش يتيمة من غير مشرف زي ما حصل قبل كده.
            val memberFull = mapOf(
                "userId" to uid,
                "cohortId" to batchId,
                "displayName" to cleanName.take(80).ifBlank { "مشرف الدفعة" },
                "gradeYear" to cleanGrade.take(80).ifBlank { "الصف الثالث الثانوي" },
                "role" to "SUPERVISOR",
                "joinedAt" to FieldValue.serverTimestamp()
            )
            val memberNoRole = memberFull - "role"
            val memberWrite = runCatching {
                fs.collection("cohorts").document(batchId).collection("members").document(uid)
                    .set(memberFull).await()
            }.recoverCatching {
                fs.collection("cohorts").document(batchId).collection("members").document(uid)
                    .set(memberNoRole).await()
            }
            if (memberWrite.isFailure) {
                val err = memberWrite.exceptionOrNull()
                android.util.Log.e(
                    "Dofaati",
                    "SUPERVISOR_MEMBERSHIP_FAILED batch=$batchId uid=$uid err=${err?.message} " +
                        "displayNameLen=${memberFull["displayName"].toString().length} " +
                        "gradeYearLen=${memberFull["gradeYear"].toString().length} " +
                        "userIdMatchesAuth=${memberFull["userId"] == uid} " +
                        "keys=${memberFull.keys.sorted()}"
                )
                // ممنوع نسيبة يتيم: بنمسح الدفعة اللي اتعملت للتو لو العضوية فشلت.
                runCatching {
                    fs.collection("cohorts").document(batchId).delete().await()
                }
                throw IllegalStateException(
                    "تعذّر تسجيلك مشرفًا على الدفعة، فاتلغى إنشاؤها. " +
                        CloudErrorMessages.fromRaw(err?.message, true) +
                        " · displayName=${memberFull["displayName"].toString().length} حرف" +
                        " · gradeYear=${memberFull["gradeYear"].toString().length} حرف"
                )
            }

            Result.success(batchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val raw = e.message ?: ""
            android.util.Log.e("DOFAATI_WRITE", "createBatch failed path=$path raw=$raw", e)
            // تشخيص: هوية الحساب + هل فيه منع على الحساب + طول الصورة + الحقول.
            runCatching {
                val who = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                val authUid = who?.uid.orEmpty()
                android.util.Log.e(
                    "DOFAATI_WRITE",
                    "createBatch diag authUid=$authUid creatorUid=$diagCreatorUid " +
                        "match=${authUid == diagCreatorUid} " +
                        "authApp=${com.google.firebase.FirebaseApp.getInstance().name} " +
                        "emailVerified=${who?.isEmailVerified} visibility=$diagVisibility " +
                        "imageBase64Len=${imageBase64.length} codeLen=${cleanCode.length} " +
                        "keys=$diagPayloadKeys"
                )
            }
            runCatching {
                val who = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                fs.collection("bans").document(who?.uid.orEmpty()).get().await().let { snap ->
                    android.util.Log.e("DOFAATI_WRITE", "createBatch diag bannedDocExists=${snap.exists()}")
                }
            }
            handleFirestoreError(e, OperationType.WRITE, path)
            val friendly = CloudErrorMessages.forWrite(e.message, isSignedIn)
            Result.failure(
                IllegalStateException(friendly + " · " + path + " · " + raw.take(140))
            )
        }
    }

    /** البحث بالاسم في فهرس البحث (بيانات تعريف بس). */
    fun searchByName(rawQuery: String): Flow<List<CloudBatch>> {
        val q = rawQuery.trim()
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        if (q.isEmpty()) return kotlinx.coroutines.flow.flowOf(emptyList())
        return db.collection("batch_index")
            .orderBy("title")
            .startAt(q)
            .endAt(q + "\uf8ff")
            .limit(20)
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toCloudBatch() } }
            .catch { emit(emptyList()) }
    }

    /** فتح دفعة بالكود: cohort_codes بيدي رقم الدفعة، وبعدين الفهرس. */
    suspend fun findBatchByCode(rawCode: String): Result<CloudBatch> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val code = rawCode.filter { it.isDigit() }.take(8)
        if (code.length != 8) {
            return@withContext Result.failure(IllegalArgumentException("الكود ٨ أرقام"))
        }
        try {
            requireUid()
            refreshTokenIfSignedIn()
            val codeSnap = fs.collection("cohort_codes").document(code).get().await()
            val batchId = codeSnap.getString("cohortId")
                ?: return@withContext Result.failure(NoSuchElementException("مفيش دفعة بالكود ده"))
            val indexSnap = fs.collection("batch_index").document(batchId).get().await()
            val batch = indexSnap.toCloudBatch()
                ?: return@withContext Result.failure(NoSuchElementException("مفيش دفعة بالكود ده"))
            // إعدادات الدفعة الحقيقية على مستند الدفعة، ومستند الدفعة للأعضاء بس دلوقتي
            // (القواعد بتمنع قراءته لغير الأعضاء). فالطالب اللي لسه بيطلب الانضمام
            // بيكمّل ببيانات الفهرس، والافتراضي «موافقة مطلوبة» عشان مايدخلش بالكود على طول.
            val cohortSnap = runCatching { fs.collection("cohorts").document(batchId).get().await() }.getOrNull()
            val approvalRequired = cohortSnap?.getBoolean("approvalRequired") ?: true
            val subjectNames = (cohortSnap?.get("subjectNames") as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            Result.success(
                batch.copy(
                    approvalRequired = approvalRequired,
                    subjectNames = subjectNames,
                    imageBase64 = cohortSnap?.getString("imageBase64").orEmpty()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "cohort_codes/$code")
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    /** جلب دفعة واحدة بالمعرّف من السيرفر (للدفعات اللي لسه مش على الجهاز). */
    suspend fun getBatchOnce(batchId: String): CloudBatch? = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext null
        if (batchId.isBlank()) return@withContext null
        try {
            fs.collection("cohorts").document(batchId).get().await().toCloudBatch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * استرجاع «دفعاتي» من السحابة: كل عضوية المستخدم على السيرفر (collection group
     * على members) + بيانات كل دفعة من فهرس البحث. بيتنادى بعد الدخول، عشان
     * تغيير الجهاز أو إعادة التثبيت ما يضيّعش الدفعات من الشاشة.
     */
    /** تحذير جزئي لآخر استرجاع (مثلاً العضويات مرفوضة) — الشاشة بتعرضه للمستخدم. */
    @Volatile
    var lastRestoreWarning: String? = null
        private set

    suspend fun restoreMyBatches(localIds: List<String> = emptyList()): Result<List<CloudBatch>> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.success(emptyList())
        try {
            val uid = requireUid()
            // ١) فهرس البحث الأول — نفس المستند اللي الإنشاء بيكتبه (creatorUid).
            //    ده مسار المشرف، ولازم يشتغل حتى لو كويري العضويات مرفوض من القواعد.
            val supervisedIds = runCatching {
                fs.collection("batch_index")
                    .whereEqualTo("creatorUid", uid)
                    .limit(100)
                    .get().await()
                    .documents
                    .map { it.id }
            }.getOrElse { emptyList() }

            // ٢) العضويات: كل قراءة على مسار مسموح للمستخدم العادي —
            //    cohorts/{id}/members/{uid} مستند واحد لكل دفعة معروفة.
            //    مفيش collection-group هنا (ده اللي كان بيرجع PERMISSION_DENIED
            //    وبيطلع تحذير أحمر للمستخدم).
            val localOnly = localIds.map { it.trim() }.filter { it.isNotBlank() }
            val knownIds = (supervisedIds + localOnly).distinct()
            val memberIds = knownIds.filter { id ->
                runCatching {
                    fs.collection("cohorts").document(id).collection("members")
                        .document(uid).get().await().exists()
                }.getOrDefault(false)
            }.toSet()
            // محاولة إضافية على مسار الـcollection-group — لو القواعد الحالية رفضتها،
            // مش بنكسر حاجة ومش بنطلّع أي تحذير للمستخدم.
            val extraIds = runCatching {
                fs.collectionGroup("members")
                    .whereEqualTo("userId", uid)
                    .get()
                    .await()
                    .documents
                    .mapNotNull { doc ->
                        doc.getString("cohortId")?.takeIf { it.isNotBlank() }
                            ?: doc.reference.parent.parent?.id
                    }
                    .distinct()
            }.getOrElse { emptyList() }
            lastRestoreWarning = null
            val allIds = (supervisedIds + extraIds + localOnly).distinct()
            android.util.Log.i(
                "Dofaati",
                "restoreMyBatches: supervisedIndex=${supervisedIds.size} extraMemberships=${extraIds.size} " +
                    "local=${localOnly.size} localMembers=${memberIds.size} total=${allIds.size}"
            )
            // إصلاح ذاتي قبل البناء: أي دفعة طلبي عليها مقبول وعضويتها ناقصة بتتكتب هنا.
            localOnly.filter { it !in memberIds }.forEach { id ->
                runCatching { healMembershipIfApproved(id, "", "") }
            }
            val restored = mutableListOf<CloudBatch>()
            allIds.forEach { batchId ->
                val indexSnap = runCatching {
                    fs.collection("batch_index").document(batchId).get().await()
                }.getOrNull()
                val base = indexSnap?.toCloudBatch() ?: runCatching {
                    fs.collection("cohorts").document(batchId).get().await().toCloudBatch()
                }.getOrNull()
                if (base != null) {
                    val cohortSnap = runCatching {
                        fs.collection("cohorts").document(batchId).get().await()
                    }.getOrNull()
                    restored += base.copy(
                        approvalRequired = cohortSnap?.getBoolean("approvalRequired") ?: base.approvalRequired,
                        subjectNames = (cohortSnap?.get("subjectNames") as? List<*>)
                            ?.mapNotNull { it as? String }
                            ?.filter { it.isNotBlank() }
                            ?: base.subjectNames,
                        imageBase64 = cohortSnap?.getString("imageBase64").orEmpty()
                    )
                }
            }
            android.util.Log.i(
                "Dofaati",
                "restoreMyBatches: batches=${restored.size}"
            )
            Result.success(restored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Dofaati", "restoreMyBatches failed: ${e.message}")
            Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
        }
    }

    /** حالة طلبي أنا في الدفعة دي (PENDING/APPROVED/REJECTED) أو null لو مبعتش. */
    fun observeMyRequest(batchId: String): Flow<CloudJoinRequest?> {
        val uid = currentUid ?: return kotlinx.coroutines.flow.flowOf(null)
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf(null)
        return db.collection("cohorts").document(batchId)
            .collection("requests").document(uid)
            .snapshots()
            .map { snap -> snap.toCloudRequest() }
            .catch { emit(null) }
    }

    /**
     * كل طلبات الدفعة — للمشرف بس، والقواعد هي اللي بتمنع غيره.
     * لازم فلتر صريح (status) عشان الاستعلام يبقى مقبول من القواعد؛ الاستعلام
     * الغير مفلتر بيرجع PERMISSION_DENIED والكود القديم كان بيبلع الخطأ ويوري «مفيش طلبات».
     */
    fun observeJoinRequests(batchId: String): Flow<List<CloudJoinRequest>> {
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        return db.collection("cohorts").document(batchId)
            .collection("requests")
            .whereIn("status", listOf("PENDING", "APPROVED", "REJECTED"))
            .snapshots()
            .map { snapshot -> snapshot.documents.mapNotNull { it.toCloudRequest() } }
    }

    /**
     * migration لمرة واحدة: بتشيل حقل code (كود دخول الدفعة) من مستندات فهرس البحث
     * القديمة. النسخ القديمة من التطبيق كانت بتكتبه، وأي حساب مسجل يقدر يقرأ
     * الفهرس للبحث بالاسم — يعني الكود كان بيتسرب. القواعد بتسمح بحذف الحقل ده بس.
     */
    suspend fun purgeIndexJoinCodes(): Result<Int> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.success(0)
        try {
            requireUid()
            val snap = fs.collection("batch_index").limit(300).get().await()
            var cleaned = 0
            snap.documents.forEach { doc ->
                if (doc.contains("code")) {
                    runCatching {
                        fs.collection("batch_index").document(doc.id)
                            .update("code", FieldValue.delete())
                            .await()
                        cleaned++
                    }
                }
            }
            android.util.Log.i("Dofaati", "purgeIndexJoinCodes: cleaned=$cleaned of ${snap.size()}")
            Result.success(cleaned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
        }
    }

    /**
     * حذف الدفعة من السيرفر بالكامل: الطلبات والأعضاء والفهرس والكود، وبعدين الدفعة.
     * من غير كده بتفضل subcollections يتيمة ملهاش صاحب.
     */
    suspend fun deleteBatchEverywhere(batchId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        try {
            requireUid()
            val batchRef = fs.collection("cohorts").document(batchId)
            val batchSnap = runCatching { batchRef.get().await() }.getOrNull()
            val joinCode = batchSnap?.data?.get("inviteCode") as? String
            // ١) الطلبات
            runCatching {
                batchRef.collection("requests").limit(300).get().await().documents.forEach { doc ->
                    runCatching { doc.reference.delete().await() }
                }
            }
            // ٢) الأعضاء
            runCatching {
                batchRef.collection("members").limit(300).get().await().documents.forEach { doc ->
                    runCatching { doc.reference.delete().await() }
                }
            }
            // ٣) فهرس البحث والكود
            runCatching { fs.collection("batch_index").document(batchId).delete().await() }
            if (!joinCode.isNullOrBlank()) {
                runCatching { fs.collection("cohort_codes").document(joinCode).delete().await() }
            }
            // ٤) الدفعة نفسها
            batchRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
        }
    }

    /** إرسال طلب انضمام بحالة PENDING. */
    suspend fun requestJoin(
        batchId: String,
        displayName: String,
        note: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val path = "cohorts/$batchId/requests"
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            val cleanName = displayName.trim().take(80).ifBlank { "طالب" }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to cleanName,
                "status" to "PENDING",
                "requestedAt" to FieldValue.serverTimestamp()
            )
            if (note.isNotBlank()) payload["note"] = note.trim().take(200)
            fs.collection("cohorts").document(batchId)
                .collection("requests").document(uid)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    /** قراءة واحدة لحالة طلبي (للشاشات اللي بتعرض نتيجة بحث). */
    suspend fun getMyRequestOnce(batchId: String): CloudJoinRequest? = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext null
        val uid = currentUid ?: return@withContext null
        try {
            fs.collection("cohorts").document(batchId)
                .collection("requests").document(uid)
                .get().await().toCloudRequest()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** هل أنا عضو في الدفعة دي؟ (قراءة واحدة) */
    suspend fun isMemberOnce(batchId: String): Boolean = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext false
        val uid = currentUid ?: return@withContext false
        try {
            fs.collection("cohorts").document(batchId)
                .collection("members").document(uid)
                .get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** المشرف بيقبل الطلب، وبعدها العضو نفسه بيكمّل عضويته. */
    suspend fun decideRequest(
        batchId: String,
        requesterUid: String,
        approve: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val path = "cohorts/$batchId/requests/$requesterUid"
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            fs.collection("cohorts").document(batchId)
                .collection("requests").document(requesterUid)
                .update(
                    mapOf(
                        "status" to if (approve) "APPROVED" else "REJECTED",
                        "decidedAt" to FieldValue.serverTimestamp(),
                        "decidedBy" to uid
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    /**
     * الطالب بيكمّل عضويته بعد الموافقة. القواعد بتسمح بيها بس لو الطلب APPROVED.
     */
    /**
     * إصلاح ذاتي: لو طلب انضمامي APPROVED ومستند العضوية مش موجود (حصل زمان لما
     * كانت الكتابة بترجع 403)، بكتبه أنا دلوقتي. القاعدة بتسمح لصاحب الطلب المقبول.
     */
    suspend fun healMembershipIfApproved(
        batchId: String,
        displayName: String,
        gradeYear: String
    ): Boolean = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext false
        val uid = currentUid ?: return@withContext false
        try {
            val memberRef = fs.collection("cohorts").document(batchId)
                .collection("members").document(uid)
            if (runCatching { memberRef.get().await().exists() }.getOrDefault(false)) {
                return@withContext false
            }
            val status = runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("requests").document(uid).get().await()
                    .getString("status")
            }.getOrNull()
            if (status != "APPROVED") return@withContext false
            val ok = ensureMembership(batchId, displayName, gradeYear).isSuccess
            android.util.Log.i("Dofaati", "healMembershipIfApproved $batchId ok=$ok")
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Dofaati", "healMembershipIfApproved failed: ${e.message}")
            false
        }
    }

    suspend fun ensureMembership(
        batchId: String,
        displayName: String,
        gradeYear: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val path = "cohorts/$batchId/members"
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            val memberRef = fs.collection("cohorts").document(batchId)
                .collection("members").document(uid)
            // لو العضوية موجودة بالفعل ما نكتبهاش تاني: القاعدة بترفض أي UPDATE
            // بيغيّر joinedAt (بتشترط incoming().joinedAt == existing().joinedAt).
            if (memberRef.get().await().exists()) {
                Result.success(Unit)
            } else {
                memberRef.set(
                    mapOf(
                        "userId" to uid,
                        "cohortId" to batchId,
                        "displayName" to displayName.trim().take(80).ifBlank { "طالب" },
                        "gradeYear" to gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" },
                        "role" to "STUDENT",
                        "joinedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    /** الدفعات اللي أنا عضو فيها: عضوية المستخدم نفسه في كل دفعة. */
    fun observeMyMembership(batchId: String): Flow<Boolean> {
        val uid = currentUid ?: return kotlinx.coroutines.flow.flowOf(false)
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf(false)
        return db.collection("cohorts").document(batchId)
            .collection("members").document(uid)
            .snapshots()
            .map { it.exists() }
            .catch { emit(false) }
    }

    /** كل أعضاء الدفعة (الاسم والدور) — للمشرف عشان يرقّي مشرفين تانيين. */
    fun observeMembers(batchId: String): Flow<List<CloudMember>> {
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        return db.collection("cohorts").document(batchId)
            .collection("members")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val uid = doc.getString("userId") ?: doc.id
                    CloudMember(
                        uid = uid,
                        displayName = doc.getString("displayName").orEmpty().ifBlank { "عضو" },
                        role = doc.getString("role") ?: "STUDENT"
                    )
                }
            }
            .catch { emit(emptyList()) }
    }

    /** ترقية عضو لمشرف أو رجوعه عضو — القواعد بتسمح بيها للمشرف بس، والدور لوحده. */
    suspend fun setMemberRole(batchId: String, memberUid: String, role: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val fs = firestore ?: return@withContext Result.failure(
                IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
            )
            if (role != "SUPERVISOR" && role != "STUDENT") {
                return@withContext Result.failure(IllegalArgumentException("دور غير معروف"))
            }
            val path = "cohorts/$batchId/members/$memberUid"
            try {
                requireUid()
                refreshTokenIfSignedIn()
                fs.collection("cohorts").document(batchId)
                    .collection("members").document(memberUid)
                    .update("role", role)
                    .await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
            }
        }

    private fun DocumentSnapshot.toCloudBatch(): CloudBatch? {
        if (!exists()) return null
        val id = getString("cohortId") ?: id
        return CloudBatch(
            batchId = id,
            title = getString("title").orEmpty(),
            code = getString("code").orEmpty(),
            educationalStage = getString("educationalStage").orEmpty(),
            gradeYear = getString("gradeYear").orEmpty(),
            creatorUid = getString("creatorUid").orEmpty(),
            creatorName = getString("creatorName").orEmpty(),
            studentsCount = (getLong("studentsCount") ?: 0L).toInt()
        )
    }

    /** صورة الدفعة: بتتكتب على مستند الدفعة (المشرف/المالك بس، والقواعد هي اللي بتمنع غيره). */
    suspend fun updateBatchImage(batchId: String, imageBase64: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val fs = firestore ?: return@withContext Result.failure(
                IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
            )
            val path = "cohorts/$batchId"
            try {
                requireUid()
                refreshTokenIfSignedIn()
                fs.collection("cohorts").document(batchId).update(
                    mapOf(
                        "imageBase64" to imageBase64,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
            }
        }

    /** صورة الدفعة لحظيًا: أول ما تتغير على السيرفر بتظهر على كل الأجهزة. */
    fun observeBatchImage(batchId: String): Flow<String> {
        val db = firestore ?: return kotlinx.coroutines.flow.flowOf("")
        if (batchId.isBlank()) return kotlinx.coroutines.flow.flowOf("")
        return db.collection("cohorts").document(batchId)
            .snapshots()
            .map { snap -> snap.getString("imageBase64").orEmpty() }
            .catch { emit("") }
    }

    private fun DocumentSnapshot.toCloudRequest(): CloudJoinRequest? {
        if (!exists()) return null
        val ts = getTimestamp("requestedAt")?.toDate()?.time ?: 0L
        return CloudJoinRequest(
            userId = getString("userId") ?: id,
            displayName = getString("displayName").orEmpty(),
            status = getString("status").orEmpty(),
            requestedAtMillis = ts,
            note = getString("note").orEmpty(),
            decidedBy = getString("decidedBy").orEmpty()
        )
    }
}
