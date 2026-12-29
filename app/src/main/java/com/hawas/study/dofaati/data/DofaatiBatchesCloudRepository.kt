package com.hawas.study.dofaati.data

import android.content.Context
import com.example.data.preferences.UserPreferencesRepository
import com.example.domain.firebase.OperationType
import com.example.domain.firebase.handleFirestoreError
import com.example.domain.firebase.resolveFirestoreDatabase
import com.example.domain.server.ServerBatchClient
import com.example.domain.server.ServerBatchMember
import com.example.domain.server.ServerBatchMyRequest
import com.example.domain.server.ServerBatchRequest
import com.example.domain.server.ServerBatchSummary
import com.example.domain.server.ServerStorageClient
import com.example.domain.server.BatchGoneBus
import com.example.domain.server.isBatchForbidden
import com.example.domain.server.isServerUnreachable
import com.example.domain.server.isSessionRejected
import com.example.domain.server.PollBackoff
import com.example.domain.server.ServerSessionStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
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
    val imageBase64: String = "",
    /** آخر تحديث على الدفعة (ms) من السيرفر — 0 لو مش معروف. */
    val updatedAt: Long = 0L,
    /** عدد الرسايل اللي لسه مقروتش في الدفعة (من /batch). */
    val unread: Int = 0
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
    val decidedBy: String,
    val batchId: String = ""
) {
    val isPending: Boolean get() = status == "PENDING"
    val isApproved: Boolean get() = status == "APPROVED"
    val isRejected: Boolean get() = status == "REJECTED"
}

/** نتيجة إنشاء دفعة: معرّفها على السيرفر + الكود اللي المستخدم هيشاركه. */
data class CreatedBatch(val batchId: String, val code: String)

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
    },
    /**
     * عميل قراية الدفعات من سيرفر اللابتوب (storage/BATCH-API.md).
     * null = المفتاح على Firestore، يعني كل المسارات تحت بتشتغل زي ما هي بالحرف.
     */
    private val serverClientProvider: (suspend () -> ServerBatchClient?)? = null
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
        },
        serverClientProvider = { batchServerClientOrNull(context.applicationContext) }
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

    /** عميل الدفعات على السيرفر — null لو المفتاح على Firestore أو الإعدادات ناقصة. */
    @Volatile
    private var cachedServerClient: ServerBatchClient? = null

    private suspend fun serverClient(): ServerBatchClient? {
        cachedServerClient?.let { return it }
        val attempt = runCatching { serverClientProvider?.invoke() }
        attempt.exceptionOrNull()?.let {
            android.util.Log.w("BatchCreate", "serverClient failed: ${it.javaClass.simpleName}: ${it.message}")
        }
        val client = attempt.getOrNull()
        if (client != null) cachedServerClient = client
        return client
    }

    /** معرّف عملية فريد لكل كتابة — نفس الـid مرتين = نفس النتيجة (مفيش تكرار بعد قطعة نت). */
    private fun newClientOpId(): String = java.util.UUID.randomUUID().toString()

    private fun normalizeAsciiDigits(raw: String): String = buildString {
        for (ch in raw) {
            when {
                ch in '0'..'9' -> append(ch)
                Character.isDigit(ch) -> {
                    val d = Character.digit(ch, 10)
                    if (d in 0..9) append(('0'.code + d).toChar())
                }
            }
        }
    }

    /** توليد كود ٨ أرقام زي اللي في الشاشة. */
    fun generateCode(): String {
        val first = (1000..9999).random()
        val second = (1000..9999).random()
        return "$first$second"
    }

    /**
     * إنشاء دفعة: مستند الدفعة أولًا ثم عضوية المشرف مباشرة قبل أي استماع أو فهرسة،
     * ثم فهرس البحث ومستند الكود. لو فشل الإنشاء لا نحفظ أي دفعة معلّقة.
     */
    suspend fun createBatch(
        title: String,
        code: String,
        educationalStage: String,
        gradeYear: String,
        displayName: String,
        approvalRequired: Boolean = true,
        subjectNames: List<String> = emptyList(),
        imageBase64: String = "",
        // "ALL" أو "ADMIN_ONLY" — نفس القيمتين اللي السيرفر بيفهمهم (§20).
        // قبل كده الدالة مكانتش بتاخد الصلاحية أصلاً، فاختيار المشرف في شاشة
        // إنشاء الدفعة كان بيروح هدر والدفعة تفضل «المشرف بس».
        uploadPermission: String = "ADMIN_ONLY"
    ): Result<CreatedBatch> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("اكتب اسم الدفعة الأول"))
        }
        val cleanCode = normalizeAsciiDigits(code).take(8)
        if (cleanCode.length != 8) {
            return@withContext Result.failure(IllegalArgumentException("كود الدفعة لازم ٨ أرقام"))
        }
        val cleanName = displayName.trim().take(80).ifBlank { "مشرف الدفعة" }
        val cleanStage = educationalStage.trim().take(40).ifBlank { "ثانوي" }
        val cleanGrade = gradeYear.trim().take(80).ifBlank { "الصف الثالث الثانوي" }
        serverClient()?.let { server ->
            // السيرفر بيعمل كود الدعوة بنفسه (§2)، فالكود اللي المستخدم كتبه مش مستخدم هنا.
            // والدالة بترجّع **معرّف** الدفعة، مش الكود — فبنجيب تفاصيلها ونرجّع الكود
            // للمشرف، عشان الشاشة تعرض ٨ أرقام زي مسار فاير بيز بالظبط.
            return@withContext server.createBatch(
                title = cleanTitle,
                educationalStage = cleanStage,
                gradeYear = cleanGrade,
                approvalRequired = approvalRequired,
                uploadPermission = uploadPermission,
                clientOpId = newClientOpId()
            ).mapCatching { batchId ->
                // السيرفر بيعمل الكود بنفسه؛ لازم نعرض كوده هو مش كود محلي.
                // قبل كده الدالة كانت بترجّع الكود في مكان المعرّف، والواجهة
                // كانت بتعرض كود مولّد محليًا — فالطالب بيدوّر بكود مش موجود
                // على السيرفر (رن 51951670992: الشاشة=79815825 · السيرفر=60844774).
                val detail = server.getBatch(batchId).getOrNull()
                val serverCode = detail?.cohort?.code?.takeIf { it.isNotBlank() } ?: ""
                CreatedBatch(batchId, serverCode)
            }
        }
        var path = "cohorts"
        var diagPayloadKeys: List<String> = emptyList()
        var diagCreatorUid: String = ""
        var diagVisibility: String = ""
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            // دفعة واحدة بس لكل حساب: لو عنده دفعة بالفعل منعندش التانية
            val existingOwned = runCatching {
                fs.collection("cohorts")
                    .whereEqualTo("creatorUid", uid)
                    .limit(1)
                    .get()
                    .await()
            }.getOrNull()
            if (existingOwned != null && !existingOwned.isEmpty) {
                return@withContext Result.failure(
                    IllegalStateException("عندك دفعة بالفعل. الحساب الواحد بيعمل دفعة واحدة بس.")
                )
            }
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
            val withoutImage = cohortPayload + mapOf(
                "code" to cleanCode,
                "approvalRequired" to approvalRequired,
                "uploadPermission" to uploadPermission,
                "subjectNames" to subjectNames.take(20)
            )
            val extendedPayload = withoutImage +
                (if (imageBase64.isNotBlank()) mapOf("imageBase64" to imageBase64) else emptyMap())
            diagPayloadKeys = extendedPayload.keys.sorted()
            diagCreatorUid = uid
            diagVisibility = "PUBLIC_COHORT"
            android.util.Log.i(
                "DofaatiCloud",
                "cohort create payload keys=" + extendedPayload.keys.sorted() +
                    " imageBase64Len=" + imageBase64.length +
                    " visibility=" + extendedPayload["visibility"]
            )
            // ١) إنشاء مستند الدفعة نفسه أولًا وانتظار تأكيد السيرفر قبل أي قراءة أو استماع.
            try {
                fs.collection("cohorts").document(batchId).set(extendedPayload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!CloudErrorMessages.isPermissionDenied(e.message)) throw e
                val stepped = runCatching {
                    fs.collection("cohorts").document(batchId).set(withoutImage).await()
                }
                if (stepped.isFailure) {
                    fs.collection("cohorts").document(batchId).set(cohortPayload).await()
                }
            }

            // ٢) كتابة عضوية المشرف فورًا بعد إنشاء المستند (مع retry) عشان أي listener
            //    على الدفعة أو الأعضاء أو الطلبات يشتغل بعد وجود المستند والعضوية فعلًا.
            val memberFull = mapOf(
                "userId" to uid,
                "cohortId" to batchId,
                "displayName" to cleanName.take(80).ifBlank { "مشرف الدفعة" },
                "gradeYear" to cleanGrade.take(80).ifBlank { "الصف الثالث الثانوي" },
                "role" to "SUPERVISOR",
                "joinedAt" to FieldValue.serverTimestamp()
            )
            val memberNoRole = memberFull - "role"
            val memberRef = fs.collection("cohorts").document(batchId).collection("members").document(uid)
            var memberCreated = false
            var lastMemberErr: Throwable? = null
            for (attempt in 1..3) {
                val writeAttempt = runCatching {
                    memberRef.set(memberFull).await()
                }.recoverCatching {
                    memberRef.set(memberNoRole).await()
                }
                if (writeAttempt.isSuccess) {
                    memberCreated = true
                    break
                } else {
                    val err = writeAttempt.exceptionOrNull()
                    if (err is CancellationException) throw err
                    lastMemberErr = err
                    android.util.Log.w(
                        "Dofaati",
                        "SUPERVISOR_MEMBERSHIP_RETRY batch=$batchId uid=$uid attempt=$attempt/3 err=${err?.message}"
                    )
                    if (attempt < 3) delay(250L * attempt)
                }
            }
            if (!memberCreated) {
                android.util.Log.e(
                    "Dofaati",
                    "SUPERVISOR_MEMBERSHIP_FAILED batch=$batchId uid=$uid err=${lastMemberErr?.message} " +
                        "displayNameLen=${memberFull["displayName"].toString().length} " +
                        "gradeYearLen=${memberFull["gradeYear"].toString().length} " +
                        "userIdMatchesAuth=${memberFull["userId"] == uid} " +
                        "keys=${memberFull.keys.sorted()}"
                )
                runCatching {
                    fs.collection("cohorts").document(batchId).delete().await()
                }
                throw IllegalStateException(
                    "تعذّر تسجيلك مشرفًا على الدفعة، فاتلغى إنشاؤها. " +
                        CloudErrorMessages.fromRaw(lastMemberErr?.message, true)
                )
            }

            // ٣) فهرس البحث ومستند الكود للبحث والانضمام بالكود.
            //
            // **مهم:** الكتابة دي كانت جوه runCatching من غير أي معالجة. لو القواعد
            // رفضتها، الدفعة كانت بتتعمل في cohorts وتفضل **مختفية** من «دفعاتي»
            // للأبد — المستخدم يشوف «دفعاتك ٠» بعد ما عمل دفعة بنجاح. ده اللي كان
            // بيخلّي بنود الدفعات كلها تفشل في الاختبار.
            // دلوقتي: retry، ولو فشلت فعلًا بنلغي الدفعة ونرمي خطأ واضح بدل دفعة شبح.
            var indexCreated = false
            var lastIndexErr: Exception? = null
            for (attempt in 1..3) {
                val res = runCatching {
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
                if (res.isSuccess) {
                    indexCreated = true
                    break
                }
                lastIndexErr = res.exceptionOrNull() as? Exception
                android.util.Log.e(
                    "Dofaati",
                    "BATCH_INDEX_FAILED batch=$batchId attempt=$attempt err=${lastIndexErr?.message} " +
                        "titleLen=${cleanTitle.length} creatorNameLen=${cleanName.length}"
                )
                if (attempt < 3) delay(300L * attempt)
            }
            if (!indexCreated) {
                runCatching { fs.collection("cohorts").document(batchId).delete().await() }
                throw IllegalStateException(
                    "اتعملت الدفعة بس فهرس البحث مارضيش يتكتب، فاتلغت عشان ماتبقاش " +
                        "دفعة مش ظاهرة في «دفعاتي». " +
                        CloudErrorMessages.fromRaw(lastIndexErr?.message, true)
                )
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

            Result.success(CreatedBatch(batchId, cleanCode))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val raw = e.message ?: ""
            android.util.Log.e("DOFAATI_WRITE", "createBatch failed path=$path raw=$raw", e)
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

    /** البحث بالاسم أو الكود الصريح فقط — لا يوجد أي اكتشاف بدون كتابة بحث. */
    fun searchByName(rawQuery: String): Flow<List<CloudBatch>> {
        val q = rawQuery.trim()
        if (q.isEmpty()) return flowOf(emptyList())
        return flow {
            val server = serverClient()
            if (server != null) {
                val result = server.search(q)
                val failure = result.exceptionOrNull()
                if (failure != null) {
                    if (failure.isBatchForbidden()) throw failure
                    emit(emptyList())
                    return@flow
                }
                emit(result.getOrNull().orEmpty().map { it.toCloudBatch() })
                return@flow
            }
            emitAll(firestoreSearchByName(q))
        }
    }

    private fun firestoreSearchByName(q: String): Flow<List<CloudBatch>> {
        val db = firestore ?: return flowOf(emptyList())
        val codeDigits = normalizeAsciiDigits(q)
        return flow {
            if (codeDigits.length == 8 && codeDigits.length == q.replace(" ", "").length) {
                val byCode = findBatchByCode(codeDigits).getOrNull()
                if (byCode != null) {
                    emit(listOf(byCode))
                    return@flow
                }
            }
            emitAll(
                db.collection("batch_index")
                    .orderBy("title")
                    .startAt(q)
                    .endAt(q + "\uf8ff")
                    .limit(20)
                    .snapshots()
                    .map { snapshot -> snapshot.documents.mapNotNull { it.toCloudBatch() } }
                    .catch { emit(emptyList()) }
            )
        }
    }

    /** فتح دفعة بالكود: cohort_codes بيدي رقم الدفعة، وبعدين الفهرس. */
    suspend fun findBatchByCode(rawCode: String): Result<CloudBatch> = withContext(Dispatchers.IO) {
        val code = normalizeAsciiDigits(rawCode).take(8)
        if (code.length != 8) {
            return@withContext Result.failure(IllegalArgumentException("الكود ٨ أرقام"))
        }
        serverClient()?.let { server ->
            // البحث بالكود بيرجّع الدفعة من غير ما ينضم (§19) — نفس معنى «فتح بالكود» هنا.
            val found = server.search(code, limit = 1).getOrElse { err ->
                // السبب الحقيقي بيتخفي ورا رسالة عامة في الشاشة («مش قادر أوصل
                // للسيرفر»)، فأي فشل في البحث بالكود بيتكتب هنا عشان يتقرأ من
                // لوجكيت وقت الاختبار بدل التخمين.
                android.util.Log.w("DofaatiCloud", "batchSearchFailed code=$code err=${err.javaClass.simpleName}: ${err.message}")
                return@withContext Result.failure(err)
            }
            val batch = found.firstOrNull()
                ?: run {
                    // السيرفر رد 200 بس مفيش نتايج: يا الكود غلط يا الدفعة
                    // لسه مش ظاهرة. قبل كده كان بيرجع IllegalStateException
                    // والشاشة تقول «مش قادر أوصل للسيرفر» — رسالة مضللة.
                    android.util.Log.w("DofaatiCloud", "batchSearchEmpty code=$code results=0")
                    return@withContext Result.failure(
                        NoSuchElementException("مفيش دفعة بالكود ده")
                    )
                }
            return@withContext Result.success(batch.toCloudBatch())
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        try {
            requireUid()
            refreshTokenIfSignedIn()
            val codeSnap = fs.collection("cohort_codes").document(code).get().await()
            val batchId = codeSnap.getString("cohortId")
                ?: return@withContext Result.failure(NoSuchElementException("مفيش دفعة بالكود ده"))
            val indexSnap = fs.collection("batch_index").document(batchId).get().await()
            val batch = indexSnap.toCloudBatch()
                ?: return@withContext Result.failure(NoSuchElementException("مفيش دفعة بالكود ده"))
            val cohortSnap = runCatching { fs.collection("cohorts").document(batchId).get().await() }.getOrNull()
            val approvalRequired = cohortSnap?.getBoolean("approvalRequired") ?: true
            val subjectNames = (cohortSnap?.get("subjectNames") as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            Result.success(
                batch.copy(
                    code = cohortSnap?.getString("code")?.takeIf { it.isNotBlank() } ?: code,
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

    /** جلب دفعة واحدة بالمعرّف من السيرفر (للدفعات اللي المستخدم عضو فيها أو مالكها). */
    suspend fun getBatchOnce(batchId: String): CloudBatch? = withContext(Dispatchers.IO) {
        if (batchId.isBlank()) return@withContext null
        serverClient()?.let { server ->
            return@withContext server.getBatch(batchId).getOrNull()?.cohort?.toCloudBatch()
        }
        val fs = firestore ?: return@withContext null
        try {
            val cohortSnap = runCatching { fs.collection("cohorts").document(batchId).get().await() }.getOrNull()
            val indexSnap = runCatching { fs.collection("batch_index").document(batchId).get().await() }.getOrNull()
            val base = indexSnap?.toCloudBatch() ?: cohortSnap?.toCloudBatch() ?: return@withContext null
            base.copy(
                code = cohortSnap?.getString("code")?.takeIf { it.isNotBlank() } ?: base.code,
                approvalRequired = cohortSnap?.getBoolean("approvalRequired") ?: base.approvalRequired,
                subjectNames = (cohortSnap?.get("subjectNames") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.filter { it.isNotBlank() }
                    ?: base.subjectNames,
                imageBase64 = cohortSnap?.getString("imageBase64").orEmpty()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * دوري في الدفعة من السيرفر نفسه (`me.role`).
     *
     * مقارنة `creatorUid` بمعرّف المستخدم المحلي بتفشل لما الحساب متسجّل
     * بطريقة مختلفة، وساعتها صاحب الدفعة كان يشوف «مغادرة الدفعة» بدل
     * «حذف الدفعة». السيرفر عنده الإجابة الصح، فبنسأله.
     */
    suspend fun serverRoleIn(batchId: String): String? = withContext(Dispatchers.IO) {
        if (batchId.isBlank()) return@withContext null
        runCatching { serverClient()?.getBatch(batchId)?.getOrNull()?.me?.role }.getOrNull()
    }

    /** تحذير جزئي لآخر استرجاع — الشاشة بتعرضه للمستخدم عند الحاجة. */
    @Volatile
    var lastRestoreWarning: String? = null
        private set

    /**
     * استرجاع «دفعاتي» من السحابة: يعرض فقط الدفعات التي المستخدم مالكها أو عضو فعلي فيها.
     * يفحص:
     * ١) الدفعات التي يملكها (batch_index.creatorUid == uid)
     * ٢) عضوياته المؤكدة (collectionGroup("members").whereEqualTo("userId", uid))
     * ٣) طلباته المقبولة (collectionGroup("requests").whereEqualTo("userId", uid)) مع نداء
     *    healMembershipIfApproved لكل طلب APPROVED مع retry
     * ٤) المعرّفات المحلية المؤكدة فقط (عضو فعلي أو مالك أو طلب مقبول تم إصلاح عضويته).
     */
    /**
     * أرقام غير المقروء لكل دفعة من `GET /batch` — نداء خفيف للعدّاد بس،
     * من غير أي مزامنة أو كتابة محلية (عشان نقدر نناديه كل دقيقة).
     */
    suspend fun unreadCounts(): Map<String, Int>? {
        if (!BatchBackend.isServer) return null
        val server = serverClient() ?: return null
        return runCatching {
            server.listBatches().getOrNull()?.associate { it.id to it.unread }
        }.getOrNull()
    }

    suspend fun restoreMyBatches(
        localIds: List<String> = emptyList(),
        leftCohortIds: Set<String> = emptySet()
    ): Result<List<CloudBatch>> = withContext(Dispatchers.IO) {
        // وضع السيرفر: مفيش رجوع صامت لفاير بيز. لو السيرفر مش متظبط أو مش متاح،
        // لازم المستخدم يشوف ده بالنص — مش يشوف «دفعاتك ٠» ويفتكر إن دفعاته اتمسحت.
        if (BatchBackend.isServer) {
            val server = serverClient()
            if (server == null) {
                lastRestoreWarning =
                    "السيرفر مش متظبط على الجهاز ده، فالدفعات مش هتظهر. " +
                        "افتح الإعدادات وحط عنوان السيرفر، أو جرّب تاني لما يكون شغال."
                return@withContext Result.failure(
                    IllegalStateException(lastRestoreWarning)
                )
            }
            lastRestoreWarning = null
            val result = server.listBatches()
            result.exceptionOrNull()?.let { err ->
                lastRestoreWarning = if (err.isServerUnreachable()) {
                    "مفيش اتصال بالسيرفر دلوقتي، فالدفعات مش ظاهرة. " +
                        "دفعاتك محفوظة على السيرفر ومش متمسوحة — جرّب تاني بعد شوية."
                } else {
                    "السيرفر رد بخطأ: " + (err.message ?: "سبب غير معروف")
                }
            }
            return@withContext result.map { list ->
                list.filterNot { it.id in leftCohortIds }.map { it.toCloudBatch() }
            }
        }
        val fs = firestore ?: return@withContext Result.success(emptyList())
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()

            // ١) الدفعات التي المستخدم مالكها في الفهرس.
            val supervisedIds = runCatching {
                fs.collection("batch_index")
                    .whereEqualTo("creatorUid", uid)
                    .limit(100)
                    .get().await()
                    .documents
                    .map { it.id }
            }.getOrElse { emptyList() }.toSet()

            // تأمين عضوية المالك لو كانت ناقصة في دفعة قديمة.
            supervisedIds.forEach { ownedId ->
                runCatching { ensureOwnerMembershipIfMissing(fs, ownedId, uid) }
            }

            // ٢) العضويات المؤكدة على السيرفر عبر collectionGroup("members").
            val extraMemberIds = runCatching {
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
            }.getOrElse { emptyList() }.filterNot { it in leftCohortIds }.toSet()

            // ٣) طلبات المستخدم عبر collectionGroup("requests"): أي طلب APPROVED نكمّل عضويته بـretry.
            val myRequestDocs = runCatching {
                fs.collectionGroup("requests")
                    .whereEqualTo("userId", uid)
                    .get()
                    .await()
                    .documents
            }.onFailure { err ->
                android.util.Log.w("Dofaati", "restoreMyBatches collectionGroup(requests) failed: ${err.message}")
            }.getOrElse { emptyList() }

            val healedRequestIds = mutableSetOf<String>()
            for (reqDoc in myRequestDocs) {
                if (reqDoc.getString("status") != "APPROVED") continue
                val reqBatchId = reqDoc.getString("cohortId")?.takeIf { it.isNotBlank() }
                    ?: reqDoc.reference.parent.parent?.id
                    ?: continue
                if (reqBatchId in leftCohortIds) continue
                val reqDisplayName = reqDoc.getString("displayName").orEmpty()
                val healed = healMembershipIfApproved(
                    batchId = reqBatchId,
                    displayName = reqDisplayName,
                    gradeYear = "",
                    maxAttempts = 3
                )
                if (healed) {
                    healedRequestIds += reqBatchId
                }
            }

            // ٤) المعرّفات المحلية: لا نضمّن أي دفعة إلا إذا ثبت أن المستخدم مالكها أو عضو فيها أو طلبه APPROVED واتصلحت عضويته.
            val localOnly = localIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val confirmedLocalIds = mutableSetOf<String>()
            for (id in localOnly) {
                if (id in supervisedIds || id in extraMemberIds || id in healedRequestIds) {
                    confirmedLocalIds += id
                    continue
                }
                val hasMemberDoc = runCatching {
                    fs.collection("cohorts").document(id).collection("members")
                        .document(uid).get().await().exists()
                }.getOrDefault(false)
                if (hasMemberDoc) {
                    confirmedLocalIds += id
                    continue
                }
                val isCreator = runCatching {
                    fs.collection("batch_index").document(id).get().await().getString("creatorUid") == uid
                }.getOrDefault(false) || runCatching {
                    fs.collection("cohorts").document(id).get().await().getString("creatorUid") == uid
                }.getOrDefault(false)
                if (isCreator) {
                    runCatching { ensureOwnerMembershipIfMissing(fs, id, uid) }
                    confirmedLocalIds += id
                    continue
                }
                if (id !in leftCohortIds && healMembershipIfApproved(id, "", "", maxAttempts = 3)) {
                    confirmedLocalIds += id
                }
            }

            lastRestoreWarning = null
            val confirmedIds = (supervisedIds + extraMemberIds + healedRequestIds + confirmedLocalIds).distinct()
            android.util.Log.i(
                "Dofaati",
                "restoreMyBatches: supervisedIndex=${supervisedIds.size} extraMemberships=${extraMemberIds.size} " +
                    "requestsTotal=${myRequestDocs.size} healedApproved=${healedRequestIds.size} " +
                    "local=${localOnly.size} confirmedLocal=${confirmedLocalIds.size} total=${confirmedIds.size}"
            )

            val restored = mutableListOf<CloudBatch>()
            confirmedIds.forEach { batchId ->
                val indexSnap = runCatching {
                    fs.collection("batch_index").document(batchId).get().await()
                }.getOrNull()
                val cohortSnap = runCatching {
                    fs.collection("cohorts").document(batchId).get().await()
                }.getOrNull()
                val base = indexSnap?.toCloudBatch() ?: cohortSnap?.toCloudBatch()
                if (base != null) {
                    restored += base.copy(
                        code = cohortSnap?.getString("code")?.takeIf { it.isNotBlank() } ?: base.code,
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

    private suspend fun ensureOwnerMembershipIfMissing(
        fs: FirebaseFirestore,
        batchId: String,
        uid: String
    ): Boolean {
        val roomRef = fs.collection("cohorts").document(batchId)
        val roomSnap = runCatching { roomRef.get().await() }.getOrNull() ?: return false
        if (!roomSnap.exists() || roomSnap.getString("creatorUid") != uid) return false
        val memberRef = roomRef.collection("members").document(uid)
        if (runCatching { memberRef.get().await().exists() }.getOrDefault(false)) return true
        val ownerName = auth?.currentUser?.displayName?.trim()?.take(80)?.ifBlank { null } ?: "مشرف الدفعة"
        val grade = roomSnap.getString("gradeYear")?.trim()?.take(80)?.ifBlank { null } ?: "الصف الثالث الثانوي"
        memberRef.set(
            mapOf(
                "userId" to uid,
                "cohortId" to batchId,
                "displayName" to ownerName,
                "gradeYear" to grade,
                "role" to "SUPERVISOR",
                "joinedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        return true
    }

    /**
     * حالة طلبي أنا في الدفعة دي (PENDING/APPROVED/REJECTED) أو null لو مبعتش.
     *
     * على السيرفر: `GET /batch/<id>/request/me` (§17) — الأول بدون wait، وبعد كده
     * long-poll بـwait=20 وهو واقف على شاشة الانتظار، فبيعرف إنه اتقبل في نفس اللحظة.
     */
    fun observeMyRequest(batchId: String): Flow<CloudJoinRequest?> = flow {
        val server = serverClient()
        if (server == null) {
            emitAll(firestoreMyRequest(batchId))
            return@flow
        }
        emitAll(sharedMyRequest(server, batchId))
    }

    private val myRequestFeeds =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.flow.SharedFlow<CloudJoinRequest?>>()
    private val batchFeedScopes =
        java.util.concurrent.ConcurrentHashMap<String, CoroutineScope>()

    /** بولر واحد لكل دفعة مهما كان عدد اللي بيسمعوا (شاشة الانتظار + الـViewModel). */
    @Synchronized
    private fun sharedMyRequest(
        server: ServerBatchClient,
        batchId: String
    ): kotlinx.coroutines.flow.SharedFlow<CloudJoinRequest?> {
        myRequestFeeds[batchId]?.let { return it }
        val scope = batchFeedScopes.getOrPut(batchId) { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
        val feed = myRequestStream(server, batchId)
            .shareIn(scope, replay = 1, started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000))
        myRequestFeeds[batchId] = feed
        return feed
    }

    private fun myRequestStream(server: ServerBatchClient, batchId: String): Flow<CloudJoinRequest?> = flow {
        var lastEmitted: CloudJoinRequest? = null
        var firstCall = true
        val backoff = PollBackoff()
        while (true) {
            // دفعة مش متحققة في الجلسة: منضربهاش على السيرفر أصلاً.
            if (!ServerSessionStore.isVerified(batchId)) { delay(10_000); continue }
            val result = server.myRequest(batchId, if (firstCall) 0 else 20)
            firstCall = false
            val failure = result.exceptionOrNull()
            if (failure != null) {
                // 403 = الدفعة مش موجودة أو مش متاحة — الشاشة تقفل، مفيش إعادة محاولة.
                if (failure.isBatchForbidden()) { BatchGoneBus.emit(batchId); throw failure }
                // ٤٠١ = الجلسة مرفوضة. العميل جرّب يعيد بناءها مرة واحدة جواه؛ لو
                // لسه ٤٠١ يبقى نوقف الدفعة بدل ما نضرب السيرفر كل ٣ ثواني.
                if (failure.isSessionRejected()) { BatchGoneBus.emit(batchId); throw failure }
                delay(backoff.next())
                continue
            }
            backoff.reset()
            val mine = result.getOrNull() ?: continue
            // §17: APPROVED ومش عضو = ننادي /join تاني، وهيدخل فورًا.
            if (mine.state == "APPROVED") {
                server.join(batchId, displayName = "", clientOpId = newClientOpId())
                delay(1_000)
                continue
            }
            val mapped = mine.toCloudJoinRequest(batchId)
            if (mapped != lastEmitted) {
                lastEmitted = mapped
                emit(mapped)
            }
        }
    }

    private fun firestoreMyRequest(batchId: String): Flow<CloudJoinRequest?> {
        val uid = currentUid ?: return flowOf<CloudJoinRequest?>(null)
        val db = firestore ?: return flowOf<CloudJoinRequest?>(null)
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
    fun observeJoinRequests(batchId: String): Flow<List<CloudJoinRequest>> = flow {
        val server = serverClient()
        if (server == null) {
            emitAll(firestoreJoinRequests(batchId))
            return@flow
        }
        emitAll(sharedJoinRequests(server, batchId))
    }

    private val joinRequestFeeds =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.flow.SharedFlow<List<CloudJoinRequest>>>()

    /**
     * بولر واحد لكل دفعة.
     *
     * قبل كده: `DofaatiViewModel.watchSupervisedBatchRequests` بيفتح بولر لكل دفعة
     * أنا مشرف عليها (٥ دفعات = ٥ بولرات)، وشاشة الطلبات بتفتح بولر سادس لنفس
     * الدفعة. لوج السيرفر (٢٩ ديسمبر) بيوري كل طلب مكرر **مرتين في نفس المللي
     * ثانية**، و٥ دفعات × ٢ طلب كل ٣ ثواني = ٢١٥ طلب في الدقيقة → السيرفر يتخنق
     * ويرد ٥٠٢ → التطبيق يعيد → حلقة.
     */
    @Synchronized
    private fun sharedJoinRequests(
        server: ServerBatchClient,
        batchId: String
    ): kotlinx.coroutines.flow.SharedFlow<List<CloudJoinRequest>> {
        joinRequestFeeds[batchId]?.let { return it }
        val scope = batchFeedScopes.getOrPut(batchId) { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
        val feed = joinRequestsStream(server, batchId)
            .shareIn(scope, replay = 1, started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000))
        joinRequestFeeds[batchId] = feed
        return feed
    }

    private fun joinRequestsStream(
        server: ServerBatchClient,
        batchId: String
    ): Flow<List<CloudJoinRequest>> = flow {
        // long-poll واحد لكل دفعة (BATCH-API.md §12): نجيب الطلبات، ونستنى أي حدث في الدفعة.
        var since = 0L
        var lastSignature: List<String>? = null
        val backoff = PollBackoff()
        while (true) {
            if (!ServerSessionStore.isVerified(batchId)) { delay(10_000); continue }
            val result = server.listRequests(batchId)
            val failure = result.exceptionOrNull()
            if (failure != null) {
                // 403 مش مشكلة نت: يعني مش مشرف/عضو، والشاشة تقفل.
                if (failure.isBatchForbidden()) { BatchGoneBus.emit(batchId); throw failure }
                if (failure.isSessionRejected()) { BatchGoneBus.emit(batchId); throw failure }
                delay(backoff.next())
                continue
            }
            backoff.reset()
            val requests = result.getOrNull().orEmpty()
            val signature = requests.map { "${it.uid}:${it.status}" }
            if (signature != lastSignature) {
                lastSignature = signature
                emit(requests.map { it.toCloudJoinRequest(batchId) })
            }
            val events = server.pollEvents(batchId, since).getOrNull()
            if (events == null) {
                delay(3_000)
            } else {
                since = events.lastId
            }
        }
    }

    private fun firestoreJoinRequests(batchId: String): Flow<List<CloudJoinRequest>> {
        val db = firestore ?: return flowOf(emptyList<CloudJoinRequest>())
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
        if (serverClient() != null) {
            // فهرس البحث على السيرفر في الداتابيز المحلية، مفيش حقل code يتشال من Firestore.
            return@withContext Result.success(0)
        }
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
        serverClient()?.let { server ->
            return@withContext server.deleteBatch(batchId, newClientOpId())
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        try {
            requireUid()
            val batchRef = fs.collection("cohorts").document(batchId)
            val batchSnap = runCatching { batchRef.get().await() }.getOrNull()
            val joinCode = (batchSnap?.getString("code") ?: batchSnap?.getString("inviteCode"))
                ?.let { normalizeAsciiDigits(it) }
                ?.takeIf { it.length == 8 }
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
            // ٣) الرسائل
            runCatching {
                batchRef.collection("messages").limit(300).get().await().documents.forEach { doc ->
                    runCatching { doc.reference.delete().await() }
                }
            }
            // ٤) فهرس البحث والكود
            runCatching { fs.collection("batch_index").document(batchId).delete().await() }
            if (!joinCode.isNullOrBlank()) {
                runCatching { fs.collection("cohort_codes").document(joinCode).delete().await() }
            }
            // ٥) الدفعة نفسها
            batchRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
        }
    }

    /** مغادرة الدفعة: يمسح عضوية المستخدم الحالي من cohorts/{batchId}/members/{uid} ومستند طلبه cohorts/{batchId}/requests/{uid}. */
    suspend fun leaveCohort(batchId: String): Result<Unit> = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            val myUid = currentUid ?: return@withContext Result.failure(
                IllegalStateException("سجّل الدخول بحساب Google الأول.")
            )
            return@withContext server.removeMember(batchId, myUid)
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        try {
            val uid = requireUid()
            val batchRef = fs.collection("cohorts").document(batchId)
            val requestRemoved = runCatching {
                batchRef.collection("requests")
                    .document(uid)
                    .delete()
                    .await()
                true
            }.getOrDefault(false)
            if (!requestRemoved) {
                android.util.Log.w("Dofaati", "leaveCohort: request delete failed batch=$batchId")
                return@withContext Result.failure(
                    IllegalStateException("مش قادر ألغي طلب الانضمام القديم، فالعضوية هترجع. جرّب تاني.")
                )
            }
            batchRef.collection("members")
                .document(uid)
                .delete()
                .await()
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
        serverClient()?.let { server ->
            return@withContext server.join(
                batchId = batchId,
                displayName = displayName.trim().take(80).ifBlank { "طالب" },
                note = note.trim().take(200),
                clientOpId = newClientOpId()
            ).map { }
        }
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
            val bannedNow = runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("bans").document(uid).get().await().exists()
            }.getOrDefault(false)
            if (bannedNow) {
                return@withContext Result.failure(
                    IllegalStateException("أنت محظور من الدفعة دي، فمش هينفع تبعت طلب انضمام.")
                )
            }
            // set() على مستند موجود = update، وقواعد التحديث للمشرف بس —
            // فبنمسح الطلب القديم الأول عشان الكتابة تبقى create ويشتغل إعادة الانضمام بعد المغادرة.
            runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("requests").document(uid)
                    .delete()
                    .await()
            }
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

    /**
     * انضمام ويرجّع قرار السيرفر نفسه: JOINED (دخل فورًا) أو PENDING (مستني موافقة).
     *
     * `requestJoin` كانت بترمي الحالة وترجع Unit، فالشاشة كانت بتفترض «طلب» دايمًا
     * وتقول للطالب «استنى موافقة المشرف» حتى لو السيرفر دخّله فورًا لأن المفتاح مقفول.
     */
    suspend fun joinAndGetState(
        batchId: String,
        displayName: String,
        note: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            return@withContext server.join(
                batchId = batchId,
                displayName = displayName.trim().take(80).ifBlank { "طالب" },
                note = note.trim().take(200),
                clientOpId = newClientOpId()
            )
        }
        // Firestore: مفيش قرار فوري في المسار ده، فالطلب بيكتب PENDING زي الأول.
        requestJoin(batchId, displayName, note).map { "PENDING" }
    }

    /** قراءة واحدة لحالة طلبي (للشاشات اللي بتعرض نتيجة بحث). */
    suspend fun getMyRequestOnce(batchId: String): CloudJoinRequest? = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            val res = server.myRequest(batchId).getOrNull() ?: return@withContext null
            val status = when (res.state) {
                "MEMBER" -> "APPROVED"
                "PENDING" -> "PENDING"
                "REJECTED" -> "REJECTED"
                "BANNED" -> "BANNED"
                else -> ""
            }
            if (status.isEmpty()) return@withContext null
            return@withContext CloudJoinRequest(
                userId = currentUid.orEmpty(),
                displayName = "",
                status = status,
                requestedAtMillis = res.requestedAt,
                note = "",
                decidedBy = "",
                batchId = batchId
            )
        }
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
        if (batchId.isBlank()) return@withContext false
        serverClient()?.let { server ->
            val role = server.getBatch(batchId).getOrNull()?.me?.role.orEmpty()
            // طالب لسه ما انضمش بيرجع ALREADY_IN_BATCH في الانضمام بالكود —
            // لازم نعرف إيه اللي السيرفر رجّعه في me.role بالظبط.
            android.util.Log.i("DofaatiCloud", "isMemberOnce batch=$batchId role=$role")
            return@withContext role.isNotBlank()
        }
        val fs = firestore ?: return@withContext false
        val uid = currentUid ?: return@withContext false
        if (batchId.isBlank()) return@withContext false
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

    /**
     * يتحقق من دور المستخدم على السيرفر قبل بدء أي استماع:
     * يرجع "SUPERVISOR" أو "STUDENT" لو المستند والعضوية موجودان، أو null لو غير عضو.
     */
    suspend fun getMyRoleOnce(batchId: String): String? = withContext(Dispatchers.IO) {
        if (batchId.isBlank()) return@withContext null
        serverClient()?.let { server ->
            val role = server.getBatch(batchId).getOrNull()?.me?.role.orEmpty()
            return@withContext when (role) {
                "CREATOR", "SUPERVISOR" -> "SUPERVISOR"
                "STUDENT" -> "STUDENT"
                else -> null
            }
        }
        val fs = firestore ?: return@withContext null
        val uid = currentUid ?: return@withContext null
        if (batchId.isBlank()) return@withContext null
        try {
            val memberSnap = runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("members").document(uid)
                    .get().await()
            }.getOrNull()
            if (memberSnap != null && memberSnap.exists()) {
                val role = memberSnap.getString("role").orEmpty()
                if (role == "SUPERVISOR") return@withContext "SUPERVISOR"
                val isOwner = runCatching {
                    fs.collection("batch_index").document(batchId).get().await().getString("creatorUid") == uid
                }.getOrDefault(false) || runCatching {
                    fs.collection("cohorts").document(batchId).get().await().getString("creatorUid") == uid
                }.getOrDefault(false)
                return@withContext if (isOwner) "SUPERVISOR" else "STUDENT"
            }
            if (runCatching { ensureOwnerMembershipIfMissing(fs, batchId, uid) }.getOrDefault(false)) {
                return@withContext "SUPERVISOR"
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * المشرف يقبل أو يرفض الطلب، وعند القبول يكتب فورًا cohorts/{id}/members/{uid}
     * مع retry وتسجيل صريح لأي فشل.
     */
    suspend fun decideRequest(
        batchId: String,
        requesterUid: String,
        approve: Boolean,
        requesterName: String = "",
        gradeYear: String = ""
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            return@withContext server.decideRequest(
                batchId = batchId,
                requesterUid = requesterUid,
                approve = approve,
                clientOpId = newClientOpId()
            ).map { true }
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val path = "cohorts/$batchId/requests/$requesterUid"
        var memberWriteFailed = false
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            val reqRef = fs.collection("cohorts").document(batchId)
                .collection("requests").document(requesterUid)

            val existingReqSnap = if (approve && requesterName.isBlank()) {
                runCatching { reqRef.get().await() }.getOrNull()
            } else {
                null
            }

            reqRef.update(
                mapOf(
                    "status" to if (approve) "APPROVED" else "REJECTED",
                    "decidedAt" to FieldValue.serverTimestamp(),
                    "decidedBy" to uid
                )
            ).await()

            if (approve) {
                val resolvedName = requesterName.trim()
                    .ifBlank { existingReqSnap?.getString("displayName").orEmpty().trim() }
                    .ifBlank {
                        runCatching { reqRef.get().await().getString("displayName").orEmpty().trim() }.getOrDefault("")
                    }
                    .take(80)
                    .ifBlank { "طالب" }

                val resolvedGrade = gradeYear.trim()
                    .ifBlank {
                        runCatching {
                            fs.collection("batch_index").document(batchId).get().await()
                                .getString("gradeYear").orEmpty().trim()
                        }.getOrDefault("")
                    }
                    .ifBlank {
                        runCatching {
                            fs.collection("cohorts").document(batchId).get().await()
                                .getString("gradeYear").orEmpty().trim()
                        }.getOrDefault("")
                    }
                    .take(80)
                    .ifBlank { "الصف الثالث الثانوي" }

                val memberPath = "cohorts/$batchId/members/$requesterUid"
                val memberRef = fs.collection("cohorts").document(batchId)
                    .collection("members").document(requesterUid)
                val memberPayload = mapOf(
                    "userId" to requesterUid,
                    "cohortId" to batchId,
                    "displayName" to resolvedName,
                    "gradeYear" to resolvedGrade,
                    "role" to "STUDENT",
                    "joinedAt" to FieldValue.serverTimestamp()
                )
                var memberWritten = false
                var lastMemberErr: Throwable? = null
                for (attempt in 1..3) {
                    val attemptRes = runCatching {
                        val alreadyExists = runCatching { memberRef.get().await().exists() }.getOrDefault(false)
                        if (!alreadyExists) {
                            memberRef.set(memberPayload).await()
                        }
                    }
                    if (attemptRes.isSuccess) {
                        memberWritten = true
                        android.util.Log.i(
                            "Dofaati",
                            "APPROVE_MEMBER_WRITE_OK batch=$batchId uid=$requesterUid attempt=$attempt"
                        )
                        runCatching {
                            fs.collection("batch_index").document(batchId)
                                .update("studentsCount", FieldValue.increment(1)).await()
                        }
                        break
                    } else {
                        val err = attemptRes.exceptionOrNull()
                        if (err is CancellationException) throw err
                        lastMemberErr = err
                        android.util.Log.w(
                            "Dofaati",
                            "APPROVE_MEMBER_WRITE_RETRY batch=$batchId uid=$requesterUid attempt=$attempt/3 err=${err?.message}"
                        )
                        if (attempt < 3) delay(250L * attempt)
                    }
                }
                if (!memberWritten) {
                    memberWriteFailed = true
                    android.util.Log.e(
                        "Dofaati",
                        "APPROVE_MEMBER_WRITE_FAILED batch=$batchId uid=$requesterUid err=${lastMemberErr?.message}",
                        lastMemberErr
                    )
                    if (lastMemberErr is Exception) {
                        handleFirestoreError(lastMemberErr, OperationType.WRITE, memberPath)
                    }
                }
            }

            Result.success(!memberWriteFailed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    /**
     * إصلاح ذاتي بـretry: لو طلب انضمامي APPROVED ومستند العضوية ناقص، يكتبه فورًا مع إعادة المحاولة.
     * يرجع true لو العضوية أصبحت موجودة ومؤكدة على السيرفر.
     */
    /** Delete the caller own join request - allowed only while it is PENDING. */
    suspend fun deleteMyJoinRequest(batchId: String): Boolean = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            val myUid = currentUid ?: return@withContext false
            return@withContext server.cancelRequest(batchId, myUid).isSuccess
        }
        val fs = firestore ?: return@withContext false
        val uid = runCatching { requireUid() }.getOrNull() ?: return@withContext false
        runCatching {
            fs.collection("cohorts").document(batchId)
                .collection("requests").document(uid).delete().await()
            true
        }.getOrDefault(false)
    }

    /** حظر طالب من الدفعة (المشرف بس — القواعد بتسمح له يكتب في cohorts/{id}/bans/{uid}). */
    /** قايمة أعضاء الدفعة مع حالة الحظر — للمشرف. */
    suspend fun listCohortMembers(batchId: String): List<CloudCohortMember> =
        withContext(Dispatchers.IO) {
            serverClient()?.let { server ->
                val res = server.getMembers(batchId).getOrNull() ?: return@withContext emptyList()
                return@withContext res.members.map { it.toCloudCohortMember() }
            }
            val fs = firestore ?: return@withContext emptyList()
            val bannedIds = runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("bans").get().await().documents.map { it.id }.toSet()
            }.getOrDefault(emptySet())
            runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("members").get().await().documents.map { doc ->
                        val memberUid = doc.getString("uid")?.takeIf { it.isNotBlank() } ?: doc.id
                        CloudCohortMember(
                            uid = memberUid,
                            displayName = doc.getString("displayName").orEmpty()
                                .ifBlank { doc.getString("name").orEmpty() },
                            gradeYear = doc.getString("gradeYear").orEmpty(),
                            isAdmin = doc.getBoolean("isAdmin") ?: false,
                            isBanned = memberUid in bannedIds
                        )
                    }
            }.getOrDefault(emptyList())
        }

    suspend fun banMemberFromCohort(
        batchId: String,
        targetUid: String,
        displayName: String,
        reason: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            return@withContext server.banMember(batchId, targetUid)
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val adminUid = runCatching { requireUid() }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("مفيش تسجيل دخول"))
        try {
            val payload = mutableMapOf<String, Any>(
                "uid" to targetUid,
                "bannedBy" to adminUid,
                "bannedAt" to FieldValue.serverTimestamp()
            )
            if (displayName.isNotBlank()) payload["displayName"] = displayName.trim().take(80)
            if (reason.isNotBlank()) payload["reason"] = reason.trim().take(200)
            fs.collection("cohorts").document(batchId)
                .collection("bans").document(targetUid)
                .set(payload)
                .await()
            // القواعد مش بتمسح العضوية لوحدها — بنشيله من الدفعة وقت الحظر.
            runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("members").document(targetUid)
                    .delete()
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
        }
    }

    /** رفع الحظر عن طالب في الدفعة. */
    suspend fun unbanMemberFromCohort(batchId: String, targetUid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            serverClient()?.let { server ->
                return@withContext server.unbanMember(batchId, targetUid)
            }
            val fs = firestore ?: return@withContext Result.failure(
                IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
            )
            try {
                fs.collection("cohorts").document(batchId)
                    .collection("bans").document(targetUid)
                    .delete()
                    .await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException(CloudErrorMessages.fromRaw(e.message, true)))
            }
        }

    /** من يمكنه الإرسال في الدفعة: "ALL" أو "ADMIN_ONLY". يكتبه المشرف فقط. */
    suspend fun setCohortUploadPermission(batchId: String, mode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            serverClient()?.let { server ->
                // السيرفر بيستخدم ALL / ADMIN_ONLY، وهو المصدر للحقل ده (§20).
                return@withContext server.setUploadPermission(batchId, mode)
            }
            val fs = firestore ?: return@withContext Result.failure(
                IllegalStateException("خدمة السحابة غير متاحة حالياً.")
            )
            try {
                fs.collection("cohorts").document(batchId)
                    .update(CohortUploadPermission.FIELD, mode)
                    .await()
                Result.success(Unit)
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun getCohortUploadPermission(batchId: String): Result<String> =
        withContext(Dispatchers.IO) {
            serverClient()?.let { server ->
                // الحقل جاي مع ردّ الدفعة نفسها (§20) — منقراهوش من Firestore.
                val detail = server.getBatch(batchId).getOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("مش قادر أقرأ الدفعة من السيرفر"))
                val mode = detail.cohort.uploadPermission
                return@withContext Result.success(
                    if (mode.isBlank()) CohortUploadPermission.ADMIN_ONLY else mode
                )
            }
            val fs = firestore ?: return@withContext Result.failure(
                IllegalStateException("خدمة السحابة غير متاحة حالياً.")
            )
            try {
                val snap = fs.collection("cohorts").document(batchId).get().await()
                Result.success(snap.getString(CohortUploadPermission.FIELD) ?: CohortUploadPermission.ALL)
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    /** هل المستخدم محظور من الدفعة؟ */
    suspend fun isBannedFromCohort(batchId: String, uid: String): Boolean = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            // request/me مفتوح لغير الأعضاء وبيرجّع me.banned، فبنعرف الحظر من غير صلاحية عرض.
            val res = server.myRequest(batchId)
            if (res.isSuccess) return@withContext res.getOrNull()?.banned == true
        }
        val fs = firestore ?: return@withContext false
        runCatching {
            fs.collection("cohorts").document(batchId)
                .collection("bans").document(uid).get().await().exists()
        }.getOrDefault(false)
    }

    suspend fun healMembershipIfApproved(
        batchId: String,
        displayName: String,
        gradeYear: String,
        maxAttempts: Int = 3
    ): Boolean = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            // السيرفر بيضيف العضوية في نفس معاملة الموافقة، فمفيش مستند نصلّحه — بنتأكد بس.
            val state = server.myRequest(batchId).getOrNull()?.state.orEmpty()
            val ok = state == "MEMBER"
            android.util.Log.i("Dofaati", "healMembershipIfApproved(server) $batchId state=$state ok=$ok")
            return@withContext ok
        }
        val fs = firestore ?: return@withContext false
        val uid = currentUid ?: return@withContext false
        if (batchId.isBlank()) return@withContext false
        try {
            val memberRef = fs.collection("cohorts").document(batchId)
                .collection("members").document(uid)
            if (runCatching { memberRef.get().await().exists() }.getOrDefault(false)) {
                return@withContext true
            }
            val reqSnap = runCatching {
                fs.collection("cohorts").document(batchId)
                    .collection("requests").document(uid).get().await()
            }.getOrNull()
            val status = reqSnap?.getString("status")
            if (status != "APPROVED") return@withContext false

            val effectiveName = displayName.trim()
                .ifBlank { reqSnap.getString("displayName").orEmpty().trim() }
                .ifBlank { auth?.currentUser?.displayName.orEmpty().trim() }
                .ifBlank { "طالب" }
            val effectiveGrade = gradeYear.trim()
                .ifBlank {
                    runCatching {
                        fs.collection("batch_index").document(batchId).get().await()
                            .getString("gradeYear").orEmpty().trim()
                    }.getOrDefault("")
                }
                .ifBlank { "الصف الثالث الثانوي" }

            val res = ensureMembershipWithRetry(
                batchId = batchId,
                displayName = effectiveName,
                gradeYear = effectiveGrade,
                maxAttempts = maxAttempts.coerceAtLeast(1)
            )
            val ok = res.isSuccess
            android.util.Log.i("Dofaati", "healMembershipIfApproved $batchId ok=$ok")
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("Dofaati", "healMembershipIfApproved failed batch=$batchId: ${e.message}", e)
            false
        }
    }

    suspend fun ensureMembershipWithRetry(
        batchId: String,
        displayName: String,
        gradeYear: String,
        maxAttempts: Int = 3
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var lastResult: Result<Unit> = Result.failure(IllegalStateException("تعذّر تسجيل العضوية"))
        val attempts = maxAttempts.coerceAtLeast(1)
        for (attempt in 1..attempts) {
            val res = ensureMembership(batchId, displayName, gradeYear)
            if (res.isSuccess) {
                if (attempt > 1) {
                    android.util.Log.i("Dofaati", "ensureMembershipWithRetry succeeded batch=$batchId attempt=$attempt")
                }
                return@withContext res
            }
            lastResult = res
            android.util.Log.w(
                "Dofaati",
                "ensureMembershipWithRetry failed batch=$batchId attempt=$attempt/$attempts err=${res.exceptionOrNull()?.message}"
            )
            if (attempt < attempts) delay(300L * attempt)
        }
        android.util.Log.e(
            "Dofaati",
            "ensureMembershipWithRetry exhausted batch=$batchId err=${lastResult.exceptionOrNull()?.message}",
            lastResult.exceptionOrNull()
        )
        lastResult
    }

    suspend fun ensureMembership(
        batchId: String,
        displayName: String,
        gradeYear: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        serverClient()?.let { server ->
            // على السيرفر العضوية بتتكتب في معاملة الموافقة، مش من جهاز الطالب.
            val state = server.myRequest(batchId).getOrNull()?.state.orEmpty()
            if (state == "MEMBER") return@withContext Result.success(Unit)
            return@withContext Result.failure(
                IllegalStateException("العضوية على السيرفر بتتفتح بالموافقة، وحالة الطلب: ${state.ifBlank { "NONE" }}")
            )
        }
        val fs = firestore ?: return@withContext Result.failure(
            IllegalStateException("خدمة السحابة غير متاحة حاليًا.")
        )
        val path = "cohorts/$batchId/members/$currentUid"
        try {
            val uid = requireUid()
            refreshTokenIfSignedIn()
            val memberRef = fs.collection("cohorts").document(batchId)
                .collection("members").document(uid)
            // القاعدة على get لمستند غير موجود بترجع PERMISSION_DENIED لأن existing() بتبقى null،
            // فلازم runCatching عشان نكمّل للـset وننشئ مستند العضوية أول مرة.
            val alreadyExists = runCatching { memberRef.get().await().exists() }.getOrDefault(false)
            if (alreadyExists) {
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
            android.util.Log.e("Dofaati", "ensureMembership failed path=$path err=${e.message}", e)
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(IllegalStateException(CloudErrorMessages.forWrite(e.message, isSignedIn)))
        }
    }

    // ---------- بث تغييرات الدفعة على السيرفر (long-poll واحد لكل دفعة) ----------

    private val eventFeedScopes =
        java.util.concurrent.ConcurrentHashMap<String, CoroutineScope>()
    private val eventFeeds = java.util.concurrent.ConcurrentHashMap<String, SharedFlow<Long>>()

    /**
     * أحداث الدفعة (`GET /batch/<id>/events/poll`): أول قيمة 0 عشان اللي بيسمع يقرا أول قراءة،
     * وبعدها id الحدث مع كل تغيير. long-poll واحد لكل دفعة بيخدم كل الشاشات السامعة —
     * مش اتصال لكل شاشة، عشان منستهلكش كل سلوتس الانتظار على السيرفر.
     */
    @Synchronized
    private fun batchEventFeed(server: ServerBatchClient, batchId: String): SharedFlow<Long> {
        eventFeeds[batchId]?.let { return it }
        val scope = eventFeedScopes.getOrPut(batchId) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        val feed = flow {
            emit(0L)
            var since = 0L
            val backoff = PollBackoff()
            while (true) {
                if (!ServerSessionStore.isVerified(batchId)) { delay(10_000); continue }
                val polled = server.pollEvents(batchId, since)
                val events = polled.getOrNull()
                if (events == null) {
                    val failure = polled.exceptionOrNull()
                    // ٤٠٣/٤٠١: الدفعة خلصت — نقفل البث بدل ما نلف على الفاضي.
                    if (failure != null && (failure.isBatchForbidden() || failure.isSessionRejected())) {
                        BatchGoneBus.emit(batchId)
                        break
                    }
                    // مفيش اتصال: نستنى شوية ونجرب تاني بدل ما نلف في حلقة فاضية.
                    delay(backoff.next())
                    continue
                }
                backoff.reset()
                if (events.lastId > since) {
                    since = events.lastId
                    emit(since)
                }
            }
        }.shareIn(scope, replay = 1, started = SharingStarted.WhileSubscribed(5_000))
        eventFeeds[batchId] = feed
        return feed
    }

    /** الدفعات اللي أنا عضو فيها: عضوية المستخدم نفسه في كل دفعة. */
    fun observeMyMembership(batchId: String): Flow<Boolean> = flow {
        val server = serverClient()
        if (server == null) {
            emitAll(firestoreMyMembership(batchId))
            return@flow
        }
        batchEventFeed(server, batchId).collect {
            val res = server.getPermissions(batchId)
            val failure = res.exceptionOrNull()
            if (failure != null) {
                // 403 معناها مش عضو (أو محظور) — دي إجابة، مش مشكلة نت.
                if (failure.isBatchForbidden()) { BatchGoneBus.emit(batchId); emit(false) }
                return@collect
            }
            emit(res.getOrNull()?.isMember == true)
        }
    }

    private fun firestoreMyMembership(batchId: String): Flow<Boolean> {
        val uid = currentUid ?: return flowOf(false)
        val db = firestore ?: return flowOf(false)
        return db.collection("cohorts").document(batchId)
            .collection("members").document(uid)
            .snapshots()
            .map { it.exists() }
            .catch { emit(false) }
    }

    /** كل أعضاء الدفعة (الاسم والدور) — للمشرف عشان يرقّي مشرفين تانيين. */
    fun observeMembers(batchId: String): Flow<List<CloudMember>> = flow {
        val server = serverClient()
        if (server == null) {
            emitAll(firestoreMembers(batchId))
            return@flow
        }
        batchEventFeed(server, batchId).collect {
            val res = server.getMembers(batchId)
            val failure = res.exceptionOrNull()
            if (failure != null) {
                // 403: مش عضو/مش مشرف — الشاشة تقفل زي مسار الطلبات.
                if (failure.isBatchForbidden()) { BatchGoneBus.emit(batchId); throw failure }
                return@collect
            }
            emit(res.getOrNull()?.members.orEmpty().map { it.toCloudMember() })
        }
    }

    private fun ServerBatchMember.toCloudMember(): CloudMember = CloudMember(
        uid = userId.ifBlank { uid },
        displayName = displayName.ifBlank { "عضو" },
        role = role.ifBlank { "STUDENT" }
    )

    private fun firestoreMembers(batchId: String): Flow<List<CloudMember>> {
        val db = firestore ?: return flowOf(emptyList())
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
            serverClient()?.let { server ->
                return@withContext server.setMemberRole(batchId, memberUid, role)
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
        serverClient()?.let { server ->
            return@withContext server.updateCoverImage(batchId, imageBase64)
        }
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
    fun observeBatchImage(batchId: String): Flow<String> = flow {
        if (batchId.isBlank()) {
            emit("")
            return@flow
        }
        val server = serverClient()
        if (server == null) {
            emitAll(firestoreBatchImage(batchId))
            return@flow
        }
        // الصورة على السيرفر ملف (imageUrl)، والشاشة بتفك base64 — فبننزّلها ونرمّزها هنا.
        var lastUrl: String? = null
        var lastImage = ""
        batchEventFeed(server, batchId).collect {
            val url = server.getBatch(batchId).getOrNull()?.cohort?.imageUrl
            if (url == null) {
                lastUrl = null
                if (lastImage.isNotEmpty()) {
                    lastImage = ""
                    emit("")
                }
                return@collect
            }
            if (url == lastUrl) return@collect
            val bytes = runCatching { server.downloadImage(url) }.getOrNull() ?: return@collect
            lastUrl = url
            lastImage = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            emit(lastImage)
        }
    }

    private fun firestoreBatchImage(batchId: String): Flow<String> {
        val db = firestore ?: return flowOf("")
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
            decidedBy = getString("decidedBy").orEmpty(),
            batchId = getString("cohortId")?.takeIf { it.isNotBlank() }
                ?: reference.parent.parent?.id.orEmpty()
        )
    }
}

data class CloudCohortMember(
    val uid: String,
    val displayName: String = "",
    val gradeYear: String = "",
    val isAdmin: Boolean = false,
    val isBanned: Boolean = false
)

/** حقل صلاحية الإرسال في وثيقة الدفعة. القيم مطابقة تماماً لما تتحقق منه قواعد Firestore. */
object CohortUploadPermission {
    const val FIELD = "uploadPermission"
    const val ALL = "ALL"
    const val ADMIN_ONLY = "ADMIN_ONLY"
}

/**
 * ردّ السيرفر -> شكل الدفعة اللي الشاشات بتقراه.
 * الحقول اللي /batch مش بيرجّعها (كود الدخول، عدد الطلبة، صورة base64) بتفضل فاضية
 * عن قصد: الشاشة تسيب اللي عندها بدل ما تعرض رقم مخترع.
 */
private fun ServerBatchSummary.toCloudBatch(): CloudBatch = CloudBatch(
    batchId = id,
    title = title,
    code = "",
    educationalStage = educationalStage,
    gradeYear = gradeYear,
    creatorUid = creatorUid,
    creatorName = "",
    studentsCount = 0,
    approvalRequired = approvalRequired,
    subjectNames = subjectNames,
    imageBase64 = "",
    updatedAt = updatedAt,
    unread = unread
)

/** عضو من /batch/<id>/members -> الشكل اللي شاشة الأعضاء بتقراه. */private fun ServerBatchMember.toCloudCohortMember(): CloudCohortMember = CloudCohortMember(
    uid = this.uid,
    displayName = displayName,
    gradeYear = gradeYear,
    isAdmin = role == "SUPERVISOR" || role == "CREATOR",
    isBanned = this.banned
)

/** طلب انضمام من /batch/<id>/requests -> الشكل اللي شاشة الطلبات بتقراه. */
private fun ServerBatchRequest.toCloudJoinRequest(batchId: String): CloudJoinRequest = CloudJoinRequest(
    userId = uid,
    displayName = displayName,
    status = status,
    requestedAtMillis = requestedAt,
    note = note,
    decidedBy = "",
    batchId = batchId
)

/** حالة /request/me -> الشكل اللي شاشة الطلب بتقراه؛ NONE/MEMBER/BANNED = مفيش طلب. */
private fun ServerBatchMyRequest.toCloudJoinRequest(batchId: String): CloudJoinRequest? = when (state) {
    "PENDING" -> CloudJoinRequest(
        userId = "",
        displayName = "",
        status = "PENDING",
        requestedAtMillis = requestedAt,
        note = "",
        decidedBy = "",
        batchId = batchId
    )
    "REJECTED" -> CloudJoinRequest(
        userId = "",
        displayName = "",
        status = "REJECTED",
        requestedAtMillis = requestedAt,
        note = "",
        decidedBy = "",
        batchId = batchId
    )
    else -> null
}

/**
 * يبني عميل الدفعات على السيرفر من إعدادات الجهاز، أو null لو المفتاح على Firestore.
 *
 * بره الـconstructor عن قصد: أي inline lambda (زي runCatching) جوّه تفويض الـconstructor
 * بتحاول تلمس `this` قبل ما الكاين يتعمل، والكومبايلر بيرفضها.
 */
internal suspend fun batchServerClientOrNull(appContext: Context): ServerBatchClient? {
    if (!BatchBackend.isServer) {
        android.util.Log.i("BatchCreate", "backend=firestore (server client skipped)")
        return null
    }
    return runCatching {
        val settings = UserPreferencesRepository(appContext).userSettingsFlow.first()
        val baseUrl = com.example.domain.server.ServerEndpoint.resolve(appContext, settings.serverBaseUrl)
        if (baseUrl.isBlank()) {
            null
        } else {
            ServerBatchClient(
                ServerStorageClient(
                    baseUrl = baseUrl,
                    token = settings.serverToken,
                    firebaseIdTokenProvider = {
                        runCatching {
                            FirebaseAuth.getInstance().currentUser
                                ?.getIdToken(false)
                                ?.await()
                                ?.token
                        }.getOrNull()
                    },
                    // ٤٠١ = الجلسة مرفوضة (epoch قديم). من غير التوكن المتجدد
                    // بالإجبار ده، `freshBearer` كان بيرجع توكن عادي والسيرفر
                    // يرفضه هو كمان، فالتطبيق يعيد كل ٣ ثواني على ٥ دفعات.
                    firebaseIdTokenForceProvider = {
                        runCatching {
                            FirebaseAuth.getInstance().currentUser
                                ?.getIdToken(true)
                                ?.await()
                                ?.token
                        }.getOrNull()
                    }
                )
            )
        }
    }.getOrNull()
}

/**
 * حالة العضوية من السيرفر لما الدفعة مش موجودة في Firestore.
 *
 * نسخة المتجر بتبني الدفعات على السيرفر (BatchBackend.SERVER)، و`cohortJoinState`
 * بتقرا Firestore بس — فالطالب والمشرف كانوا بيشوفوا في الشات:
 * «الدفعة دي مش موجودة على السيرفر» وهي موجودة فعلًا. ده اللي كان بيوقف
 * الشات والرسائل والتفاعلات كلها.
 *
 * 404 = الدفعة مش موجودة · 403 = موجودة وانت مش عضو · غير كده = نسأل تاني بعدين (null).
 */
suspend fun serverCohortJoinState(appContext: Context, batchId: String): String? {
    if (batchId.isBlank()) return null
    val client = batchServerClientOrNull(appContext) ?: return null
    val res = client.getBatch(batchId)
    val err = res.exceptionOrNull()
    if (err != null) {
        val code = (err as? com.example.domain.server.ServerStorageException)?.code ?: 0
        return when (code) {
            404 -> "NO_ROOM"
            403 -> "NOT_MEMBER"
            else -> null
        }
    }
    val detail = res.getOrNull() ?: return null
    return when {
        detail.me.banned -> "REJECTED"
        detail.me.role.isNotBlank() && detail.me.canSend -> "MEMBER"
        detail.me.role.isNotBlank() -> "APPROVED"
        else -> "NOT_MEMBER"
    }
}
