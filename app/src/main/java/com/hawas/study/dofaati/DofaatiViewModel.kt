package com.hawas.study.dofaati

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserPreferencesRepository
import com.hawas.study.dofaati.data.CloudBatch
import com.hawas.study.dofaati.data.CloudErrorMessages
import com.hawas.study.dofaati.data.DofaatiDatabase
import com.hawas.study.dofaati.data.DofaatiLocalStore
import com.hawas.study.dofaati.engine.BulkQuestionGeneratorRepository
import com.hawas.study.dofaati.engine.LiveQuizScoringEngine
import com.hawas.study.dofaati.models.BulkGenerationProgress
import com.hawas.study.dofaati.models.DifficultyLevel
import com.hawas.study.dofaati.models.DofaatiAudioLesson
import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.DofaatiBatchMember
import com.hawas.study.dofaati.models.DofaatiChatMessage
import com.hawas.study.dofaati.models.DofaatiFlashcard
import com.hawas.study.dofaati.models.DofaatiJoinRequest
import com.hawas.study.dofaati.models.DofaatiMindMap
import com.hawas.study.dofaati.models.DofaatiMindMapBranch
import com.hawas.study.dofaati.models.DofaatiQuestionItem
import com.hawas.study.dofaati.models.DofaatiQuizAttempt
import com.hawas.study.dofaati.models.DofaatiRoute
import com.hawas.study.dofaati.models.DofaatiScheduleEvent
import com.hawas.study.dofaati.models.DofaatiStudyFile
import com.hawas.study.dofaati.models.DofaatiSubject
import com.hawas.study.dofaati.models.LiveChallengeSessionState
import com.hawas.study.dofaati.models.QuestionType
import com.hawas.study.dofaati.models.UploadPermissionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import com.example.domain.server.BatchGoneBus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

/** نتيجة محاولة الانضمام بكود، عشان الشاشة تعرف تقفل ولا تفضل فاتحة برسالة. */
enum class JoinByCodeResult {
    JOINED,
    REQUEST_SENT,
    ALREADY_IN_BATCH,
    CODE_NOT_FOUND,
    INVALID_CODE,
    NOT_SIGNED_IN,
    SERVER_ERROR
}

/** حالة الطالب بالنسبة لدفعة معيّنة: عضو، طلبه عند المشرف، أو مش عضو لسه. */
enum class BatchAccessState { MEMBER, PENDING, NOT_MEMBER }

class DofaatiViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val localStore = DofaatiLocalStore(appContext)
    private val prefsRepo = UserPreferencesRepository(appContext)
    val questionRepository = BulkQuestionGeneratorRepository(appContext)

    // Backstack Navigation inside Dofa'ati module
    private val _backStack = MutableStateFlow<List<DofaatiRoute>>(listOf(DofaatiRoute.HUB))
    val backStack: StateFlow<List<DofaatiRoute>> = _backStack.asStateFlow()

    val currentRoute: DofaatiRoute
        get() = _backStack.value.lastOrNull() ?: DofaatiRoute.HUB

    // Room-backed Reactive Streams (Starts 100% Empty — ZERO fake seed rows)
    // Eagerly مش WhileSubscribed: البحث بالكود بيقرا .value، ولو مفيش حد بيجمع
    // الفلو في اللحظة دي القيمة بتبقى فاضية، فالدفعة الموجودة تبان «غير مسجلة».
    // كل الدفعات الموجودة على الجهاز — للبحث والانضمام بالكود بس، مش للعرض.
    val allBatches: StateFlow<List<DofaatiBatch>> = localStore.observeBatches()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // دفعاتي المشتركة: نفس كوليكشن cohorts اللي الشات شغال عليه، والقواعد هي اللي بتحمي الوصول.
    val cloud: com.hawas.study.dofaati.data.DofaatiBatchesCloudRepository =
        com.hawas.study.dofaati.data.DofaatiBatchesCloudRepository(appContext)
    val cohortRepo: com.example.domain.firebase.DofaatiCohortFirestoreRepository =
        com.example.domain.firebase.DofaatiCohortFirestoreRepository(appContext)

    val cloudSignedIn: Boolean get() = cloud.isSignedIn

    /** عدد طلبات الانضمام المستنية على الدفعة اللي أنا مشرف عليها، من السيرفر. */
    private val _pendingCloudRequests = MutableStateFlow(0)
    val pendingCloudRequests: StateFlow<Int> = _pendingCloudRequests.asStateFlow()

    /** نفس الطلبات بس بالتفاصيل، عشان كارت الإشعار في «دفعاتي» يعرض الاسم والأزرار. */
    private val _pendingRequestList = MutableStateFlow<List<com.hawas.study.dofaati.data.CloudJoinRequest>>(emptyList())
    val pendingRequestList: StateFlow<List<com.hawas.study.dofaati.data.CloudJoinRequest>> = _pendingRequestList.asStateFlow()
    private var pendingWatchJob: Job? = null
    private var supervisedWatcherRootJob: Job? = null

    /**
     * طلب فتح تاب «الطلبات» جوّا شاشة الدفعة. كارت «طلبات الانضمام»
     * في صفحة الدفعة بيطلب الشاشة كلها، والشات بيقرا العلامة دي ويفتح
     * التاب على طول — بدل ما المشرف يدخل الشات ويدوّر على التاب بنفسه.
     */
    private val _openAdminPane = MutableStateFlow(false)
    val openAdminPane: StateFlow<Boolean> = _openAdminPane.asStateFlow()

    fun requestAdminPane() { _openAdminPane.value = true }

    fun consumeAdminPane() { _openAdminPane.value = false }

    /**
     * بيراقب طلبات الدفعة على السيرفر طول ما الشاشة مفتوحة، عشان المشرف
     * يشوف العدد فورًا أول ما يفتح التطبيق من غير ما يدور.
     */
    /** حالة طلبي أنا في الدفعة: PENDING / APPROVED / REJECTED، من السيرفر. */
    private val _myRequestStatus = MutableStateFlow<String?>(null)
    val myRequestStatus: StateFlow<String?> = _myRequestStatus.asStateFlow()
    private var myRequestJob: Job? = null
    // متابعة في الذاكرة فقط أثناء الجلسة الحالية (بدون حفظ أي دفعات معلّقة على الجهاز).
    private val myRequestJobs = mutableMapOf<String, Job>()

    init {
        runCatching { purgeLegacyPendingCohorts() }
        runCatching { purgeIndexJoinCodesOnce() }
        com.example.domain.firebase.FirebaseSessionManager.registerSignOutCleanup("DofaatiViewModel") {
            onUserSignedOut()
        }
    }

    private val notifiedDecisionKeys = mutableSetOf<String>()

    fun onUserSignedOut() {
        cancelAllCloudStreamJobs()
        notifiedDecisionKeys.clear()
        cloudWatchersStarted = false
        restoredForUid = null
        restoreInFlight = false
        _pendingCloudRequests.value = 0
        _pendingRequestList.value = emptyList()
        _myRequestStatus.value = null
        _cloudMembers.value = emptyList()
        _batchImage.value = ""
        _restoreError.value = null
        _activeBatchId.value = null
        _backStack.value = listOf(DofaatiRoute.HUB)
    }

    /**
     * مراقبة طلبات دفعات المشرف + استرجاع «دفعاتي» من السحابة.
     *
     * ممنوع نناديها من init: الخصائص اللي بعديها (batches / allBatches) بتتبني
     * بترتيب التعريف، فالكوروتين كان بيلحق يشتغل وهي لسه null → NPE وكراش.
     */
    private var cloudWatchersStarted = false

    fun startCloudWatchers() {
        val uid = cloud.currentUid
        val prefs = appContext.getSharedPreferences("dofaati_owner", Context.MODE_PRIVATE)
        val previousUid = prefs.getString("uid", null)
        if (uid != null && previousUid != null && previousUid != uid) {
            cloudWatchersStarted = true
            viewModelScope.launch(Dispatchers.IO) {
                cancelAllCloudStreamJobs()
                purgeLegacyPendingCohorts()
                withContext(Dispatchers.Main) {
                    _activeBatchId.value = null
                }
                android.util.Log.i(
                    "Dofaati",
                    "account changed on device ($previousUid -> $uid): switched to uid-scoped DB"
                )
                restoredForUid = null
                watchSupervisedBatchRequests()
                restoreBatchesFromCloudOnce()
            }
            prefs.edit().putString("uid", uid).apply()
            return
        }
        if (uid != null) prefs.edit().putString("uid", uid).apply()
        if (!cloudWatchersStarted) {
            cloudWatchersStarted = true
            watchSupervisedBatchRequests()
        }
        restoreBatchesFromCloudOnce()
    }

    private fun cancelAllCloudStreamJobs() {
        supervisedWatcherRootJob?.cancel()
        supervisedWatcherRootJob = null
        pendingWatchJob?.cancel()
        pendingWatchJob = null
        myRequestJob?.cancel()
        myRequestJob = null
        cloudMembersJob?.cancel()
        cloudMembersJob = null
        batchImageJob?.cancel()
        batchImageJob = null
        myRequestJobs.values.forEach { it.cancel() }
        myRequestJobs.clear()
        supervisedRequestJobs.values.forEach { it.cancel() }
        supervisedRequestJobs.clear()
        seededBatches.clear()
        seenRequestKeys.clear()
    }

    private var restoredForUid: String? = null
    private var restoreInFlight = false

    /** رسالة حقيقية للمستخدم لو استرجاع «دفعاتي» من السيرفر فشل — بدل ما نشاور صفر ونوهمه. */
    private val _restoreError = MutableStateFlow<String?>(null)
    val restoreError: StateFlow<String?> = _restoreError.asStateFlow()

    /** لم نعد نحفظ أي دفعات معلّقة محليًا — دفعاتي تعرض فقط ما المستخدم عضو فيه أو مالكه. */
    private val _pendingCohorts = MutableStateFlow<Map<String, String>>(emptyMap())
    val pendingCohorts: StateFlow<Map<String, String>> = _pendingCohorts.asStateFlow()

    private fun purgeLegacyPendingCohorts() {
        _pendingCohorts.value = emptyMap()
        runCatching {
            appContext.getSharedPreferences("dofaati_pending_cohorts", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }

    fun restoreBatchesFromCloudOnce() {
        val uid = cloud.currentUid ?: return
        if (restoredForUid == uid) return
        refreshMyBatchesFromCloud()
    }

    fun refreshMyBatchesFromCloud() {
        val uid = cloud.currentUid ?: return
        if (!cloud.isSignedIn || restoreInFlight) return
        restoreInFlight = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val localSnapshot = allBatches.value
                val localIds = localSnapshot.map { it.id }
                val leftIds = prefsRepo.leftCohortsFlow().first()
                cloud.restoreMyBatches(localIds, leftIds)
                    .onSuccess { cloudBatches ->
                        restoredForUid = uid
                        _restoreError.value = cloud.lastRestoreWarning
                        // عدّاد غير المقروء بييجي مع نفس الرد — مفيش نداء زيادة لكل دفعة.
                        com.hawas.study.dofaati.data.DofaatiUnread.setAll(
                            cloudBatches.associate { it.batchId to it.unread }
                        )
                        // العدّاد يفضل يتحدّث لوحده بعد كده (كل ٦٠ ثانية)
                        startUnreadWatcher()
                        val confirmedIds = cloudBatches.map { it.batchId }.toSet()

                        // حذف أي دفعة محلية غير مؤكدة العضوية أو الملكية على السيرفر.
                        localSnapshot.filter { it.id !in confirmedIds }.forEach { stale ->
                            runCatching {
                                localStore.deleteBatch(stale.id)
                                localStore.deleteBatchMember("mem_cloud_${stale.id}")
                                localStore.deleteBatchMember("mem_owner_${stale.id}")
                                localStore.deleteBatchMember("mem_admin_${stale.id}")
                                localStore.deleteJoinRequest("req_cloud_${stale.id}")
                            }
                        }

                        // مزامنة كل الدفعات المؤكدة (عضو أو مالك) مع ضمان وجود صف العضوية المحلي.
                        cloudBatches.forEach { batch ->
                            runCatching { mirrorCloudBatch(batch) }
                                .onFailure {
                                    android.util.Log.w("Dofaati", "restore save failed ${batch.batchId}: ${it.message}")
                                }
                        }
                        android.util.Log.i(
                            "Dofaati",
                            "restoreBatchesFromCloud: cloud=${cloudBatches.size} localBefore=${localIds.size}"
                        )
                    }
                    .onFailure {
                        _restoreError.value = "تعذّر تحميل دفعاتك من السيرفر — اسحب لتحديث أو جرّب تاني"
                        android.util.Log.w("Dofaati", "restoreBatchesFromCloud failed: ${it.message}")
                        if (restoredForUid == uid) restoredForUid = null
                    }
            } finally {
                restoreInFlight = false
            }
        }
    }

    /**
     * migration لمرة واحدة على الجهاز: بتشيل حقل code من مستندات فهرس البحث
     * القديمة (تسريب كود الدخول).
     */
    private fun purgeIndexJoinCodesOnce() {
        if (!cloud.isSignedIn) return
        val prefs = appContext.getSharedPreferences("dofaati_migrations", Context.MODE_PRIVATE)
        if (prefs.getBoolean("batch_index_code_purged_v1", false)) return
        viewModelScope.launch(Dispatchers.IO) {
            cloud.purgeIndexJoinCodes()
                .onSuccess { cleaned ->
                    prefs.edit().putBoolean("batch_index_code_purged_v1", true).apply()
                    android.util.Log.i("Dofaati", "batch_index code purge done: cleaned=$cleaned")
                }
                .onFailure { err ->
                    android.util.Log.w("Dofaati", "batch_index code purge failed: ${err.message}")
                }
        }
    }

    /**
     * إشعار طلب انضمام: يراقب فقط الدفعات المؤكد على السيرفر أن المستخدم مشرفها،
     * وبعد التأكد من وجود المستند والعضوية أولًا لتجنب PERMISSION_DENIED.
     */
    private val supervisedRequestJobs = mutableMapOf<String, Job>()
    private val seenRequestKeys = mutableSetOf<String>()
    private val seededBatches = mutableSetOf<String>()

    private fun watchSupervisedBatchRequests() {
        supervisedWatcherRootJob?.cancel()
        supervisedWatcherRootJob = viewModelScope.launch {
            batches.collect { list ->
                val ids = list.map { it.id }.toSet()
                supervisedRequestJobs.keys.toList().filter { it !in ids }.forEach { stale ->
                    supervisedRequestJobs.remove(stale)?.cancel()
                    seededBatches.remove(stale)
                }
                list.filter { it.id !in supervisedRequestJobs }.forEach { batch ->
                    if (!cloud.isSignedIn) return@forEach
                    supervisedRequestJobs[batch.id] = viewModelScope.launch(Dispatchers.IO) {
                        val role = cloud.getMyRoleOnce(batch.id)
                        if (role != "SUPERVISOR") return@launch
                        cloud.observeJoinRequests(batch.id)
                            .catch { error ->
                                android.util.Log.w("Dofaati", "join request watch failed: ${error.message}")
                                emit(emptyList())
                            }
                            .collect { requests ->
                                val pending = requests.filter { it.isPending }
                                val keys = pending.map { "${batch.id}|${it.userId}" }.toSet()
                                if (seededBatches.add(batch.id)) {
                                    seenRequestKeys.addAll(keys)
                                    return@collect
                                }
                                val fresh = pending.filter { "${batch.id}|${it.userId}" !in seenRequestKeys }
                                seenRequestKeys.addAll(keys)
                                fresh.forEach { request ->
                                    com.hawas.study.dofaati.JoinRequestNotifier.notifyNewRequest(
                                        context = appContext,
                                        batchTitle = batch.name,
                                        studentName = request.displayName.ifBlank { "طالب" },
                                        pendingCount = pending.size,
                                        requestId = "${batch.id}|${request.userId}",
                                        batchId = batch.id
                                    )
                                }
                            }
                    }
                }
            }
        }
    }

    private suspend fun notifyDecisionOnce(batchId: String, status: String) {
        if (!cloud.isSignedIn) return
        val key = "$batchId|${status.uppercase()}"
        if (!notifiedDecisionKeys.add(key)) return
        val title = allBatches.value.firstOrNull { it.id == batchId }?.name
            ?: runCatching { cloud.getBatchOnce(batchId)?.title }.getOrNull()
            ?: "الدفعة"
        com.hawas.study.dofaati.JoinRequestNotifier.notifyRequestDecision(
            context = appContext,
            batchId = batchId,
            batchTitle = title,
            status = status
        )
    }

    /** متابعة طلب انضمام في الجلسة الحالية فقط (في الذاكرة بدون حفظ معلّق على الجهاز). */
    fun watchRequestInSession(batchId: String) {
        if (batchId.isBlank() || !cloud.isSignedIn) return
        if (batchId in myRequestJobs) return
        myRequestJobs[batchId] = viewModelScope.launch {
            cloud.observeMyRequest(batchId)
                .catch { emit(null) }
                .collect { request ->
                    when (request?.status) {
                        "APPROVED" -> {
                            myRequestJobs.remove(batchId)?.cancel()
                            if (!isLeftCohort(batchId)) {
                                notifyDecisionOnce(batchId, "APPROVED")
                                completeMembershipIfApproved(batchId)
                            }
                        }
                        "REJECTED" -> {
                            myRequestJobs.remove(batchId)?.cancel()
                            notifyDecisionOnce(batchId, "REJECTED")
                            setBanner("المشرف رفض طلب انضمامك.")
                        }
                    }
                }
        }
    }

    fun watchMyRequestStatus(batchId: String?) {
        myRequestJob?.cancel()
        if (batchId.isNullOrBlank() || !cloud.isSignedIn) {
            _myRequestStatus.value = null
            return
        }
        myRequestJob = viewModelScope.launch {
            cloud.observeMyRequest(batchId)
                .catch { emit(null) }
                .collect { request ->
                    val status = request?.status
                    _myRequestStatus.value = status
                    when (status) {
                        "APPROVED" -> {
                            if (!isLeftCohort(batchId)) {
                                notifyDecisionOnce(batchId, "APPROVED")
                                completeMembershipIfApproved(batchId)
                            }
                        }
                        "REJECTED" -> {
                            notifyDecisionOnce(batchId, "REJECTED")
                        }
                    }
                }
        }
    }

    /**
     * بعد موافقة المشرف: يكمّل العضوية على السيرفر بـretry لو لم تكن كُتبت بعد،
     * ثم يسجّل الدفعة محليًا كعضو فعلي.
     */
    private fun completeMembershipIfApproved(batchId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isLeftCohort(batchId)) return@launch
            val name = _currentUserName.value.trim().ifBlank { "طالب" }
            val alreadyMember = runCatching { cloud.isMemberOnce(batchId) }.getOrDefault(false)
            if (!alreadyMember) {
                val healed = cloud.healMembershipIfApproved(
                    batchId = batchId,
                    displayName = name,
                    gradeYear = "الصف الثالث الثانوي",
                    maxAttempts = 3
                )
                if (!healed) return@launch
            }
            val localName = allBatches.value.firstOrNull { it.id == batchId }?.name
            val cloudBatch = cloud.getBatchOnce(batchId)
            // الموافقة بتحصل والطالب واقف على شاشته — لازم القايمة تتحدّث
            // فورًا من غير ما يعمل أي حاجة.
            refreshMyBatchesFromCloud()
            if (cloudBatch != null) {
                mirrorCloudBatch(cloudBatch)
            } else {
                localStore.saveJoinedBatch(
                    DofaatiBatch(
                        id = batchId,
                        name = localName ?: "دفعة",
                        code = "",
                        logoColorHex = 0xFF1E3A8A,
                        adminName = "مشرف الدفعة",
                        studentsCount = 1,
                        subjects = emptyList(),
                        uploadPermission = UploadPermissionMode.ADMIN_ONLY,
                        requireApproval = true,
                        pinnedNotice = ""
                    ),
                    DofaatiBatchMember(
                        id = "mem_cloud_$batchId",
                        batchId = batchId,
                        uid = cloud.currentUid.orEmpty(),
                        name = name,
                        roleLabel = "عضو",
                        isAdmin = false
                    )
                )
            }
            localStore.deleteJoinRequest("req_cloud_$batchId")
            withContext(Dispatchers.Main) {
                _activeBatchId.value = batchId
                setBanner("تمت الموافقة على طلبك — دخلت دفعة «${cloudBatch?.title ?: localName ?: "الدفعة"}».")
            }
        }
    }

    fun watchPendingRequests(batchId: String?) {
        pendingWatchJob?.cancel()
        if (batchId.isNullOrBlank() || !cloud.isSignedIn) {
            _pendingCloudRequests.value = 0
            _pendingRequestList.value = emptyList()
            return
        }
        pendingWatchJob = viewModelScope.launch(Dispatchers.IO) {
            // لا نستمع لطلبات الدفعة إلا بعد التأكد أن المستند موجود وأن المستخدم مشرف عليها.
            val role = cloud.getMyRoleOnce(batchId)
            if (role != "SUPERVISOR") {
                _pendingCloudRequests.value = 0
                _pendingRequestList.value = emptyList()
                return@launch
            }
            cloud.observeJoinRequests(batchId)
                .catch { error ->
                    android.util.Log.w("Dofaati", "observeJoinRequests failed: ${error.message}")
                    withContext(Dispatchers.Main) {
                        setBanner("مش قادر أجيب طلبات الانضمام دلوقتي. اسحب لتحديث أو جرّب تاني.")
                    }
                    emit(emptyList())
                }
                .collect { list ->
                    val pending = list.filter { it.isPending }
                    _pendingCloudRequests.value = pending.size
                    _pendingRequestList.value = pending
                }
        }
    }

    /** أعضاء الدفعة من السيرفر (اسم + دور) — بعد التحقق من وجود المستند والعضوية أولًا. */
    private val _cloudMembers = MutableStateFlow<List<com.hawas.study.dofaati.data.CloudMember>>(emptyList())
    val cloudMembers: StateFlow<List<com.hawas.study.dofaati.data.CloudMember>> = _cloudMembers.asStateFlow()
    private var cloudMembersJob: Job? = null

    fun watchCloudMembers(batchId: String?) {
        cloudMembersJob?.cancel()
        if (batchId.isNullOrBlank() || !cloud.isSignedIn) {
            _cloudMembers.value = emptyList()
            return
        }
        cloudMembersJob = viewModelScope.launch(Dispatchers.IO) {
            var role: String? = null
            for (attempt in 0..2) {
                role = cloud.getMyRoleOnce(batchId)
                if (role != null) break
                kotlinx.coroutines.delay(if (attempt == 0) 1_500L else 3_000L)
            }
            if (role == null) {
                // فشل القراءة مش معناه إن الدفعة فاضية — منمسحش القايمة اللي عندنا
                return@launch
            }
            cloud.observeMembers(batchId)
                .catch { /* فشل الاشتراك: منمسحش قايمة الأعضاء */ }
                .collect { members ->
                    _cloudMembers.value = members
                    if (members.isNotEmpty()) {
                        runCatching { localStore.updateBatchStudentsCount(batchId, members.size) }
                    }
                }
        }
    }

    // ---- members admin: data layer for DofaatiMembersAdminScreen (ban / unban) ----
    private val _membersAdmin =
        MutableStateFlow<List<com.hawas.study.dofaati.ui.screens.DofaatiMemberRow>>(emptyList())
    val membersAdmin: StateFlow<List<com.hawas.study.dofaati.ui.screens.DofaatiMemberRow>> =
        _membersAdmin.asStateFlow()

    fun loadMembersAdmin(batchId: String?) {
        if (batchId.isNullOrBlank()) {
            _membersAdmin.value = emptyList()
            return
        }
        viewModelScope.launch {
            refreshUploadPermission(batchId)
            _membersAdmin.value = runCatching { cloud.listCohortMembers(batchId) }
                .getOrDefault(emptyList())
                .map { member ->
                    com.hawas.study.dofaati.ui.screens.DofaatiMemberRow(
                        uid = member.uid,
                        name = member.displayName,
                        gradeYear = member.gradeYear.toString(),
                        isAdmin = member.isAdmin,
                        isBanned = member.isBanned
                    )
                }
        }
    }

    fun banMember(batchId: String?, uid: String, name: String) {
        if (batchId.isNullOrBlank() || uid.isBlank()) return
        viewModelScope.launch {
            runCatching { cloud.banMemberFromCohort(batchId, uid, name) }
            loadMembersAdmin(batchId)
        }
    }

    fun unbanMember(batchId: String?, uid: String) {
        if (batchId.isNullOrBlank() || uid.isBlank()) return
        viewModelScope.launch {
            runCatching { cloud.unbanMemberFromCohort(batchId, uid) }
            loadMembersAdmin(batchId)
        }
    }

    // ---- supervisor toggle: who may upload to this batch (in-session for now) ----
    private val _uploadAdminOnly = MutableStateFlow(false)
    val uploadAdminOnly: StateFlow<Boolean> = _uploadAdminOnly.asStateFlow()

    fun setUploadAdminOnly(batchId: String?, adminOnly: Boolean) {
        if (batchId.isNullOrBlank()) return
        viewModelScope.launch {
            runCatching {
                cloud.setCohortUploadPermission(
                    batchId,
                    if (adminOnly) {
                        com.hawas.study.dofaati.data.CohortUploadPermission.ADMIN_ONLY
                    } else {
                        com.hawas.study.dofaati.data.CohortUploadPermission.ALL
                    }
                )
            }.onSuccess { _uploadAdminOnly.value = adminOnly }
        }
    }

    private val _isBatchOwner = MutableStateFlow(false)
    val isBatchOwner: StateFlow<Boolean> = _isBatchOwner.asStateFlow()

    /** صاحب الدفعة بس اللي يشوف إدارة الأعضاء والطلبات، فبنقرأ creatorUid من وثيقة الدفعة نفسها. */
    fun refreshBatchOwnership(batchId: String?) {
        if (batchId.isNullOrBlank()) {
            _isBatchOwner.value = false
            return
        }
        viewModelScope.launch {
            val uid = cloud.currentUid
            val creator = runCatching { cloud.getBatchOnce(batchId)?.creatorUid }.getOrNull()
            val byUid = !uid.isNullOrBlank() && !creator.isNullOrBlank() && creator == uid
            // السيرفر أدق من مقارنة المعرّفات المحلية: me.role = CREATOR/SUPERVISOR
            // معناها صاحب الدفعة، حتى لو معرّف الحساب اتغيّر شكله.
            val role = runCatching { cloud.serverRoleIn(batchId) }.getOrNull()
            val byRole = role == "CREATOR" || role == "SUPERVISOR"
            // سطر واحد للتشخيص: أي QA بيقرا منه سبب «مالك/مش مالك» بدل التخمين.
            android.util.Log.i("DofaatiCloud", "ownerCheck byUid=$byUid byRole=$byRole role=$role creator=$creator uid=$uid")
            when {
                byUid || byRole -> _isBatchOwner.value = true
                // إجابة مؤكدة إنه مش المالك بس هي اللي بتصفّر العلم — إجابة
                // فاضية (شبكة/توكن) مايمسحش ملكية اتحققت قبل كده.
                !creator.isNullOrBlank() || !role.isNullOrBlank() -> _isBatchOwner.value = false
            }
        }
    }

    fun refreshUploadPermission(batchId: String?) {
        if (batchId.isNullOrBlank()) return
        viewModelScope.launch {
            runCatching { cloud.getCohortUploadPermission(batchId) }
                .onSuccess { mode ->
                    _uploadAdminOnly.value =
                        mode.getOrNull() == com.hawas.study.dofaati.data.CohortUploadPermission.ADMIN_ONLY
                }
        }
    }

    /** ترقية عضو لمشرف (أو رجوعه عضو). القواعد بتسمح للمشرف بس. */
    fun setMemberSupervisor(memberUid: String, makeSupervisor: Boolean) {
        val batchId = _activeBatchId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val result = cloud.setMemberRole(
                batchId,
                memberUid,
                if (makeSupervisor) "SUPERVISOR" else "STUDENT"
            )
            withContext(Dispatchers.Main) {
                setBanner(
                    if (result.isSuccess) {
                        if (makeSupervisor) "العضو بقى مشرف على الدفعة." else "العضو رجع عضو عادي."
                    } else {
                        "مش قادر أغيّر الصلاحية دلوقتي. جرّب تاني."
                    }
                )
            }
        }
    }

    /** صورة الدفعة الحالية، من السيرفر، بعد التحقق من وجود المستند والعضوية أولًا. */
    private val _batchImage = MutableStateFlow("")
    val batchImage: StateFlow<String> = _batchImage.asStateFlow()
    private var batchImageJob: Job? = null

    fun watchBatchImage(batchId: String?) {
        batchImageJob?.cancel()
        if (batchId.isNullOrBlank() || !cloud.isSignedIn) {
            _batchImage.value = ""
            return
        }
        batchImageJob = viewModelScope.launch(Dispatchers.IO) {
            if (cloud.getMyRoleOnce(batchId) == null) {
                _batchImage.value = ""
                return@launch
            }
            cloud.observeBatchImage(batchId).collect { _batchImage.value = it }
        }
    }

    /** تغيير صورة الدفعة: مضغوطة ومحفوظة على مستند الدفعة نفسه. */
    fun setBatchImage(batchId: String, imageBase64: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = cloud.updateBatchImage(batchId, imageBase64)
            setBanner(
                if (res.isSuccess) "تم تحديث صورة الدفعة." else "مش قادر أحفظ الصورة دلوقتي. جرّب تاني."
            )
        }
    }

    /** قرار المشرف على طلب انضمام: يحدّث الطلب ويكتب العضوية فورًا مع retry وتسجيل الفشل. */
    fun decideCloudRequest(requesterUid: String, approve: Boolean, requestBatchId: String? = null) {
        val matchingReq = _pendingRequestList.value.firstOrNull { req ->
            req.userId == requesterUid &&
                (requestBatchId.isNullOrBlank() || req.batchId.isBlank() || req.batchId == requestBatchId)
        }
        val batchId = requestBatchId?.takeIf { it.isNotBlank() }
            ?: matchingReq?.batchId?.takeIf { it.isNotBlank() }
            ?: _activeBatchId.value
            ?: return
        val requesterName = matchingReq?.displayName.orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            val res = cloud.decideRequest(
                batchId = batchId,
                requesterUid = requesterUid,
                approve = approve,
                requesterName = requesterName
            )
            withContext(Dispatchers.Main) {
                if (res.isSuccess) {
                    val remaining = _pendingRequestList.value.filterNot { req ->
                        req.userId == requesterUid && (req.batchId.isBlank() || req.batchId == batchId)
                    }
                    _pendingRequestList.value = remaining
                    _pendingCloudRequests.value = remaining.size
                }
                setBanner(
                    when {
                        !res.isSuccess -> "مش قادر أنفّذ القرار دلوقتي. جرّب تاني."
                        !approve -> "تم رفض الطلب."
                        res.getOrDefault(false) -> "تم قبول الطلب وإضافة العضو للدفعة."
                        else -> "تم قبول الطالب. هيدخل الدفعة أول ما يفتح التطبيق."
                    }
                )
            }
        }
    }

    val questionBankItems: StateFlow<List<DofaatiQuestionItem>> = localStore.observeQuestions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val flashcards: StateFlow<List<DofaatiFlashcard>> = localStore.observeFlashcards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val audioLessons: StateFlow<List<DofaatiAudioLesson>> = localStore.observeAudioLessons()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val studyFiles: StateFlow<List<DofaatiStudyFile>> = localStore.observeStudyFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chatMessages: StateFlow<List<DofaatiChatMessage>> = localStore.observeChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val joinRequests: StateFlow<List<DofaatiJoinRequest>> = localStore.observeJoinRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val batchMembers: StateFlow<List<DofaatiBatchMember>> = localStore.observeBatchMembers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mindMaps: StateFlow<List<DofaatiMindMap>> = localStore.observeMindMaps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduleEvents: StateFlow<List<DofaatiScheduleEvent>> = localStore.observeScheduleEvents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quizAttempts: StateFlow<List<DofaatiQuizAttempt>> = localStore.observeQuizAttempts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Selection State
    private val _activeBatchId = MutableStateFlow<String?>(null)
    val activeBatchId: StateFlow<String?> = _activeBatchId.asStateFlow()

    /** آخر نشاط لكل دفعة (ms) — من updatedAt اللي بيرجع مع /batch. مش متخزن في الداتابيز
     *  عن قصد: ترقية النسخة بتعمل destructive migration، والريكوردات المحلية تتبهدل. */
    private val _batchActivity = MutableStateFlow<Map<String, Long>>(emptyMap())
    val batchActivity: StateFlow<Map<String, Long>> = _batchActivity.asStateFlow()

    /** آخر رسالتين في شات الدفعة، لكارت الشات في صفحة الدفعة. */
    /**
     * عدد غير المقروء لكل دفعة — بييجي من `/batch` (استعلام واحد على السيرفر)،
     * ومش بيتخزن في Room عشان ما نعملش migration لحقل بيتحدّث كل ثانية.
     * الرقم بيتحفظ في [com.hawas.study.dofaati.data.DofaatiUnread] عشان شريط
     * التنقل في MainActivity يقراه من غير ViewModel مشترك.
     */
    val unreadByBatch: StateFlow<Map<String, Int>> = com.hawas.study.dofaati.data.DofaatiUnread.byBatch

    /** مجموع غير المقروء — ده رقم الـbadge على أيقونة «دفعات». */
    val unreadTotal: StateFlow<Int> = com.hawas.study.dofaati.data.DofaatiUnread.total

    /**
     * العدّاد لازم يتحرك لوحده والتطبيق مفتوح — مش بس لما قايمة الدفعات تتحمّل.
     * نداء خفيف لـ`GET /batch` كل ٦٠ ثانية (رد صغير، مفيش رسايل)، ومش أسرع
     * من كده عشان ما نضربش السيرفر.
     */
    private var unreadWatcher: Job? = null
    fun startUnreadWatcher() {
        if (unreadWatcher?.isActive == true) return
        unreadWatcher = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching {
                    val counts = cloud.unreadCounts()
                    if (counts != null) {
                        com.hawas.study.dofaati.data.DofaatiUnread.setAll(counts)
                        // نفس الرد بيقول إيه الدفعات اللي لسه موجودة ليّا على السيرفر.
                        // أي دفعة مش موجودة فيه (صاحبها مسحها، أو أنا اتشلت منها) لازم
                        // تختفي من عندي — قبل كده كانت بتفضل في القايمة للأبد.
                        dropBatchesMissingOnServer(counts.keys)
                    }
                }
                delay(60_000)
            }
        }
    }

    /**
     * يشيل من الجهاز أي دفعة السيرفر مابقاش بيرجّعها ليّا.
     *
     * السيرفر لما صاحب الدفعة يمسحها بيمسح الصفوف كلها و`GET /batch` مابيرجّعهاش
     * (اتأكد بالـAPI: count=0 بعد الحذف)، لكن القايمة عند الأعضاء كانت بتتبني من
     * النسخة المحلية مرة واحدة عند الدخول، فكانت بتفضل ظاهرة عند أي حد لحد restart.
     * الـwatcher ده بيشغّل كل ٦٠ ثانية، فبقى هو المكان اللي بيطبّق الحذف.
     *
     * مش بنلمس الدفعة المفتوحة دلوقتي: شاتها هيرد ٤٠٣ ورسالته للمستخدم واضحة،
     * ولما يخرج هتتشال في الدورة اللي بعدها.
     */
    private suspend fun dropBatchesMissingOnServer(aliveIds: Set<String>) {
        val local = allBatches.value
        if (local.isEmpty()) return
        val left = runCatching { prefsRepo.leftCohortsFlow().first() }.getOrDefault(emptySet())
        local.filter { it.id !in aliveIds && it.id !in left }
            .forEach { stale ->
                // لو دي الدفعة المفتوحة: نرجّع المستخدم للقايمة قبل ما نشيلها.
                if (_activeBatchId.value == stale.id) _activeBatchId.value = null
                runCatching {
                    localStore.deleteBatch(stale.id)
                    localStore.deleteBatchMember("mem_cloud_${stale.id}")
                    localStore.deleteBatchMember("mem_owner_${stale.id}")
                    localStore.deleteBatchMember("mem_admin_${stale.id}")
                    localStore.deleteJoinRequest("req_cloud_${stale.id}")
                }
                android.util.Log.i("Dofaati", "دفعة اتشالت من السيرفر — اتشالت من الجهاز: ${stale.id}")
            }
    }

    private val _batchChatPreview = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val batchChatPreview: StateFlow<List<Pair<String, String>>> = _batchChatPreview.asStateFlow()
    private var batchPreviewJob: Job? = null

    /** بيفتح صفحة الدفعة ويبدأ يراقب آخر رسالتين. */
    fun openBatchPage(batchId: String) {
        selectBatch(batchId)
        watchBatchChatPreview(batchId)
        navigateTo(DofaatiRoute.BATCH)
    }

    fun watchBatchChatPreview(batchId: String) {
        if (batchId.isBlank()) return
        batchPreviewJob?.cancel()
        _batchChatPreview.value = emptyList()
        batchPreviewJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                cohortRepo.observeCohortMessages(batchId).collect { msgs ->
                    _batchChatPreview.value = msgs.takeLast(2).map { m ->
                        val who = m.senderName.ifBlank { "عضو" }
                        val body = when {
                            m.deleted -> "الرسالة اتشالت"
                            m.text.isNotBlank() -> m.text
                            m.attachmentType == "AUDIO" -> "ريكورد " + "%d:%02d".format(m.audioDurationSec / 60, m.audioDurationSec % 60)
                            m.attachmentType == "IMAGE" -> "صورة"
                            !m.attachmentName.isNullOrBlank() -> m.attachmentName.orEmpty()
                            else -> "مرفق"
                        }
                        who to body
                    }
                }
            }.onFailure { android.util.Log.w("Dofaati", "batch preview failed: ${it.message}") }
        }
    }

    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    val selectedSubjectId: StateFlow<String?> = _selectedSubjectId.asStateFlow()

    private val _activeLessonId = MutableStateFlow<String?>(null)
    val activeLessonId: StateFlow<String?> = _activeLessonId.asStateFlow()

    val currentUserName: StateFlow<String>
        get() = _currentUserName
    private val _currentUserName = MutableStateFlow("الطالب")

    /**
     * بوابة الوصول على مستوى البيانات: الدفعات اللي المستخدم عضو فيها بس هي اللي
     * بتوصل لشاشات المحتوى. الطالب اللي طلبه لسه عند المشرف، أو اللي مش عضو،
     * ما بيشوفش مواد ولا ملفات ولا شات الدفعة حتى لو دخل عليها من البحث.
     */
    val batches: StateFlow<List<DofaatiBatch>> = combine(
        allBatches, batchMembers, com.example.domain.firebase.FirebaseSessionManager.activeUidFlow
    ) { all, members, activeUid ->
        val uid = activeUid?.takeIf { it.isNotBlank() } ?: cloud.currentUid.orEmpty()
        BatchAccessRules.accessibleBatches(all, members, uid)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Real Audio Recording & Playback State
    private val _playingAudioId = MutableStateFlow<String?>(null)
    val playingAudioId: StateFlow<String?> = _playingAudioId.asStateFlow()

    private val _audioProgressFraction = MutableStateFlow(0f)
    val audioProgressFraction: StateFlow<Float> = _audioProgressFraction.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var audioProgressJob: Job? = null

    private var mediaRecorder: MediaRecorder? = null
    private var recorderAmplitudeJob: Job? = null
    private var recordedFile: File? = null
    private var recordingStartMs: Long = 0L
    private val recordedWaveformSamples = mutableListOf<Float>()

    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()

    private val _isRecordingLesson = MutableStateFlow(false)
    val isRecordingLesson: StateFlow<Boolean> = _isRecordingLesson.asStateFlow()

    // Chat Reply State
    private val _replyingToMessage = MutableStateFlow<DofaatiChatMessage?>(null)
    val replyingToMessage: StateFlow<DofaatiChatMessage?> = _replyingToMessage.asStateFlow()

    // Bulk AI, Transcript & MindMap AI States
    private val _bulkProgress = MutableStateFlow<BulkGenerationProgress?>(null)
    val bulkProgress: StateFlow<BulkGenerationProgress?> = _bulkProgress.asStateFlow()

    private val _isGeneratingBulk = MutableStateFlow(false)
    val isGeneratingBulk: StateFlow<Boolean> = _isGeneratingBulk.asStateFlow()

    private val _isTranscribingAudio = MutableStateFlow(false)
    val isTranscribingAudio: StateFlow<Boolean> = _isTranscribingAudio.asStateFlow()

    private val _isConvertingTranscript = MutableStateFlow(false)
    val isConvertingTranscript: StateFlow<Boolean> = _isConvertingTranscript.asStateFlow()

    private val _isGeneratingMindMap = MutableStateFlow(false)
    val isGeneratingMindMap: StateFlow<Boolean> = _isGeneratingMindMap.asStateFlow()

    private val _adminParsedQuestions = MutableStateFlow<List<DofaatiQuestionItem>>(emptyList())
    val adminParsedQuestions: StateFlow<List<DofaatiQuestionItem>> = _adminParsedQuestions.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    // Live Challenge Quiz State
    private val _liveChallenge = MutableStateFlow(LiveChallengeSessionState())
    val liveChallenge: StateFlow<LiveChallengeSessionState> = _liveChallenge.asStateFlow()

    private var quizTimerJob: Job? = null
    private var quizAdvanceJob: Job? = null

    private val _scheduleRemindersEnabled = MutableStateFlow(true)
    val scheduleRemindersEnabled: StateFlow<Boolean> = _scheduleRemindersEnabled.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val settings = prefsRepo.userSettingsFlow.first()
                if (settings.userName.isNotBlank()) {
                    _currentUserName.value = settings.userName
                }
            }
        }
        // أي ٤٠٣ على دفعة: نسأل السيرفر عن قايمتي الحالية فورًا (نداء قراية واحد)
        // ونشيل أي دفعة مابقاش بيرجّعها. كده الدفعة الممسوحة تختفي في اللحظة اللي
        // حد يحاول يفتحها فيها، مش بعد دورة الـ٦٠ ثانية.
        BatchGoneBus.listen { _ ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    cloud.unreadCounts()?.let { dropBatchesMissingOnServer(it.keys) }
                }
            }
        }
    }

    // Navigation Controls
    fun navigateTo(route: DofaatiRoute) {
        _backStack.update { stack ->
            if (stack.lastOrNull() == route) stack else stack + route
        }
    }

    fun navigateBack(): Boolean {
        val current = _backStack.value
        return if (current.size > 1) {
            if (current.last() == DofaatiRoute.LIVE_CHALLENGE) {
                quizTimerJob?.cancel()
                quizAdvanceJob?.cancel()
            }
            _backStack.value = current.dropLast(1)
            true
        } else {
            false
        }
    }

    fun currentActiveBatch(): DofaatiBatch? =
        batches.value.firstOrNull { it.id == _activeBatchId.value } ?: batches.value.firstOrNull()

    fun selectBatch(batchId: String) {
        // حد الوصول: الدفعة اللي هو مش عضو فيها ما بتفتحش من أي مسار.
        if (batches.value.none { it.id == batchId }) {
            _statusBannerMessage.value = CloudErrorMessages.NOT_MEMBER
            return
        }
        _activeBatchId.value = batchId
    }

    private val _highlightedMessageId = MutableStateFlow<String?>(null)
    val highlightedMessageId: StateFlow<String?> = _highlightedMessageId.asStateFlow()

    fun clearHighlightedMessageId() {
        _highlightedMessageId.value = null
    }

    /**
     * فتح شات دفعة من إشعار FCM (يعمل في cold start أو أثناء تشغيل التطبيق).
     * ينتظر تحميل دفعات المستخدم حتى ٨ ثوانٍ قبل التحقق من العضوية.
     */
    fun openBatchChatFromPush(batchId: String, messageId: String?) {
        val cleanBatchId = batchId.trim()
        if (cleanBatchId.isEmpty()) return
        val cleanMessageId = messageId?.trim()?.takeIf { it.isNotBlank() }
        restoreBatchesFromCloudOnce()
        viewModelScope.launch {
            val found = kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                batches.first { list -> list.any { it.id == cleanBatchId } }
            }
            if (found != null) {
                _activeBatchId.value = cleanBatchId
                _highlightedMessageId.value = cleanMessageId
                navigateTo(DofaatiRoute.CHAT_AND_ADMIN)
            } else {
                _statusBannerMessage.value = CloudErrorMessages.NOT_MEMBER
            }
        }
    }

    fun selectSubject(subjectId: String) {
        _selectedSubjectId.value = subjectId
        navigateTo(DofaatiRoute.SUBJECT_DETAILS)
    }

    fun clearStatusBanner() {
        _statusBannerMessage.value = null
    }

    fun showMessage(msg: String) {
        _statusBannerMessage.value = msg
    }

    // Screen 2: Create New Batch (Persisted in Room ONLY after server creation when online)
    fun createBatch(
        batchName: String,
        logoColorHex: Long,
        subjectNames: List<String>,
        uploadPermission: UploadPermissionMode,
        requireApproval: Boolean,
        batchIdOverride: String? = null,
        codeOverride: String? = null,
        onCreated: (DofaatiBatch) -> Unit = {},
        onFailed: (String) -> Unit = {}
    ) {
        val cleanName = batchName.trim()
        if (cleanName.isEmpty()) {
            _statusBannerMessage.value = "اكتب اسم الدفعة أولًا"
            onFailed("اكتب اسم الدفعة أولًا")
            return
        }
        val cleanSubjects = subjectNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        val part1 = Random.nextInt(1000, 9999)
        val part2 = Random.nextInt(1000, 9999)
        val code = codeOverride?.takeIf { it.isNotBlank() } ?: "$part1 $part2"
        val batchId = batchIdOverride?.takeIf { it.isNotBlank() } ?: "batch_${System.currentTimeMillis()}"
        val subjects = cleanSubjects.mapIndexed { idx, sName ->
            DofaatiSubject(
                id = "sub_${System.currentTimeMillis()}_${idx}_${Random.nextInt(100, 999)}",
                batchId = batchId,
                name = sName
            )
        }
        val creatorName = _currentUserName.value.ifBlank { "المشرف" }
        val newBatch = DofaatiBatch(
            id = batchId,
            name = cleanName,
            code = code,
            logoColorHex = logoColorHex,
            adminName = creatorName,
            studentsCount = 1,
            subjects = subjects,
            uploadPermission = uploadPermission,
            requireApproval = requireApproval,
            pinnedNotice = ""
        )
        val adminMember = DofaatiBatchMember(
            id = "mem_admin_$batchId",
            batchId = batchId,
            uid = cloud.currentUid.orEmpty(),
            name = creatorName,
            roleLabel = "مشرف الدفعة",
            isAdmin = true
        )

        viewModelScope.launch(Dispatchers.IO) {
            // الحفظ المحلي ممكن يقع (قرص ممتلئ، خطأ في القاعدة). قبل كده كان
            // الـexception بيوقف الـcoroutine من غير أي رسالة: الدفعة اتعملت
            // على السيرفر والشاشة ساكتة تمامًا — لا نجاح ولا خطأ.
            val saved = runCatching { localStore.saveBatchWithInitialSetup(newBatch, adminMember) }
            withContext(Dispatchers.Main) {
                if (saved.isFailure) {
                    val err = "اتعملت الدفعة على السيرفر بس مش قادر أحفظها على الجهاز: " +
                        (saved.exceptionOrNull()?.message ?: "خطأ غير معروف")
                    android.util.Log.w("BatchCreate", "local save failed: ${saved.exceptionOrNull()?.message}")
                    _statusBannerMessage.value = err
                    onFailed(err)
                    return@withContext
                }
                _activeBatchId.value = newBatch.id
                _selectedSubjectId.value = subjects.firstOrNull()?.id
                onCreated(newBatch)
            }
        }
    }

    /**
     * إنشاء دفعة مشتركة: ينشئ المستند وعضوية المشرف على السيرفر أولًا، ثم يحفظها محليًا
     * ويبدأ الاستماع عليها. لو فشل الإنشاء لا نحفظ أي دفعة معلّقة.
     */
    fun createBatchCloud(
        batchName: String,
        logoColorHex: Long,
        subjectNames: List<String>,
        uploadPermission: UploadPermissionMode,
        requireApproval: Boolean,
        stage: String = "",
        gradeYear: String = "",
        imageBase64: String = "",
        onResult: (Boolean, String?, DofaatiBatch?) -> Unit = { _, _, _ -> }
    ) {
        val cleanName = batchName.trim()
        if (cleanName.isEmpty()) {
            _statusBannerMessage.value = "اكتب اسم الدفعة أولًا"
            onResult(false, "اكتب اسم الدفعة أولًا", null)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val code = cloud.generateCode()
            // أي استثناء هنا كان بيوقف الـcoroutine من غير رسالة للمستخدم.
            // بنحوّله لـResult فاشل عشان onResult يوصّله كتوست.
            val res = runCatching {
                cloud.createBatch(
                    title = cleanName,
                    code = code,
                    educationalStage = stage,
                    gradeYear = gradeYear,
                    displayName = _currentUserName.value,
                    approvalRequired = requireApproval,
                    subjectNames = subjectNames,
                    imageBase64 = imageBase64,
                    // السيرفر بيفهم "ALL"/"ADMIN_ONLY"؛ "ANY_MEMBER" كان بيترمي
                    // ويرجع ADMIN_ONLY فيفضل الرفع على المشرف بس.
                    uploadPermission = if (uploadPermission == UploadPermissionMode.ANY_MEMBER) "ALL" else "ADMIN_ONLY"
                )
            }.getOrElse { Result.failure(it) }
            val createdRef = res.getOrNull()
            android.util.Log.i(
                "BatchCreate",
                "createBatch ok=${createdRef != null} code=${createdRef?.code ?: ""} err=${res.exceptionOrNull()?.message ?: ""}"
            )
            withContext(Dispatchers.Main) {
                if (createdRef == null) {
                    val err = res.exceptionOrNull()?.message ?: "مش قادر أعمل الدفعة دلوقتي. جرّب تاني."
                    _statusBannerMessage.value = err
                    onResult(false, err, null)
                } else {
                    // الكود اللي بيتعرض للمستخدم لازم يكون كود السيرفر نفسه.
                    // قبل كده كنا بنعرض كود مولّد محليًا، والطالب يدوّر بيه
                    // على السيرفر فميلاقيش حاجة (رن 51951670992).
                    createBatch(
                        batchName = cleanName,
                        logoColorHex = logoColorHex,
                        subjectNames = subjectNames,
                        uploadPermission = uploadPermission,
                        requireApproval = requireApproval,
                        batchIdOverride = createdRef.batchId,
                        codeOverride = createdRef.code.ifBlank { code },
                        onCreated = { created -> onResult(true, null, created) },
                        onFailed = { err -> onResult(false, err, null) }
                    )
                }
            }
        }
    }

    fun deleteBatch(batchId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val remote = if (cloud.isSignedIn) cloud.deleteBatchEverywhere(batchId) else null
            localStore.deleteBatch(batchId)
            localStore.deleteBatchMember("mem_cloud_$batchId")
            localStore.deleteBatchMember("mem_owner_$batchId")
            localStore.deleteBatchMember("mem_admin_$batchId")
            withContext(Dispatchers.Main) {
                if (_activeBatchId.value == batchId) {
                    _activeBatchId.value = batches.value.firstOrNull { it.id != batchId }?.id
                }
                _statusBannerMessage.value = when {
                    remote == null -> "تم حذف الدفعة"
                    remote.isSuccess -> "تم حذف الدفعة من جهازك ومن السيرفر"
                    else -> "اتحذفت من جهازك، لكن حذفها من السيرفر فشل: " +
                        (remote.exceptionOrNull()?.message?.take(120) ?: "خطأ غير معروف")
                }
                if (currentRoute != DofaatiRoute.HUB) {
                    navigateBack()
                }
            }
        }
    }

    suspend fun isLeftCohort(batchId: String): Boolean =
        batchId.trim() in prefsRepo.leftCohortsFlow().first()

    suspend fun clearLeftCohort(batchId: String) {
        prefsRepo.clearLeftCohort(batchId)
    }

    fun leaveBatch(batchId: String) {
        myRequestJobs.remove(batchId)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.markLeftCohort(batchId)
            val remote = if (cloud.isSignedIn) cloud.leaveCohort(batchId) else null
            localStore.deleteBatchMember("mem_cloud_$batchId")
            localStore.deleteBatchMember("mem_owner_$batchId")
            localStore.deleteBatchMember("mem_admin_$batchId")
            localStore.deleteBatch(batchId)
            withContext(Dispatchers.Main) {
                if (_activeBatchId.value == batchId) {
                    _activeBatchId.value = batches.value.firstOrNull { it.id != batchId }?.id
                }
                _statusBannerMessage.value = when {
                    remote == null || remote.isSuccess -> "تمت مغادرة الدفعة"
                    else -> "اتمسحت من جهازك، لكن مغادرتها من السيرفر فشلت: " +
                        (remote.exceptionOrNull()?.message?.take(120) ?: "خطأ غير معروف")
                }
                if (currentRoute != DofaatiRoute.HUB) {
                    navigateBack()
                }
            }
        }
    }

    fun addSubjectToActiveBatch(subjectName: String) {
        val batch = currentActiveBatch() ?: return
        val clean = subjectName.trim()
        if (clean.isEmpty()) return
        if (batch.subjects.any { it.name.equals(clean, ignoreCase = true) }) {
            _statusBannerMessage.value = "هذه المادة مضافة بالفعل"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            localStore.addSubject(batch.id, clean)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تمت إضافة مادة «$clean»"
            }
        }
    }

    fun deleteSubject(subjectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteSubject(subjectId)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم حذف المادة"
            }
        }
    }

    fun updatePinnedNotice(notice: String) {
        val batch = currentActiveBatch() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            localStore.updateBatchPinnedNotice(batch.id, notice.trim())
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = if (notice.isBlank()) "تم إزالة التنبيه المثبت" else "تم تحديث التنبيه المثبت للدفعة"
            }
        }
    }

    private fun normalizeBatchCode(raw: String): String = raw.mapNotNull { ch ->
        when {
            ch in '0'..'9' -> ch
            Character.isDigit(ch) -> {
                val v = Character.getNumericValue(ch)
                if (v in 0..9) ('0' + v) else null
            }
            else -> null
        }
    }.joinToString("")

    fun previewBatchByCode(rawCode: String): Pair<String, String>? {
        val normalized = normalizeBatchCode(rawCode)
        val existing = batches.value.firstOrNull { it.code.replace(" ", "") == normalized } ?: return null
        return existing.name to existing.adminName
    }

    /** البحث المحلي في دفعات المستخدم نفسه فقط (التي هو عضو فيها أو مالكها). */
    fun searchBatches(rawQuery: String): List<DofaatiBatch> {
        val q = rawQuery.trim()
        if (q.isEmpty()) return emptyList()
        val digits = normalizeBatchCode(q)
        return batches.value.filter { batch ->
            batch.name.contains(q, ignoreCase = true) ||
                batch.adminName.contains(q, ignoreCase = true) ||
                (digits.isNotEmpty() && batch.code.replace(" ", "").contains(digits))
        }
    }

    fun batchAccessState(batchId: String): BatchAccessState {
        val myUid = com.example.domain.firebase.FirebaseSessionManager.currentUidOrAuthUid()
            ?: cloud.currentUid.orEmpty()
        if (BatchAccessRules.isMember(batchMembers.value, batchId, myUid)) {
            return BatchAccessState.MEMBER
        }
        return BatchAccessState.NOT_MEMBER
    }

    suspend fun joinBatchByCode(rawCode: String, note: String = ""): JoinByCodeResult {
        val normalized = normalizeBatchCode(rawCode)
        if (normalized.length != 8) {
            setBanner("الكود ٨ أرقام. اكتبه كامل أو امسحه بالكاميرا.")
            return JoinByCodeResult.INVALID_CODE
        }
        if (!cloud.isSignedIn) {
            setBanner("دخول الدفعة بالكود محتاج تسجيل دخول بحساب Google. سجّل دخولك الأول وبعدين جرّب الكود تاني.")
            return JoinByCodeResult.NOT_SIGNED_IN
        }
        val found = cloud.findBatchByCode(normalized)
        val batch = found.getOrNull()
        if (batch == null) {
            val err = found.exceptionOrNull()
            return when {
                err is NoSuchElementException -> {
                    setBanner("مفيش دفعة بالكود ده. راجع الـ 8 أرقام مع اللي باعتهالك.")
                    JoinByCodeResult.CODE_NOT_FOUND
                }
                !cloud.isSignedIn -> {
                    setBanner(CloudErrorMessages.NOT_SIGNED_IN)
                    JoinByCodeResult.NOT_SIGNED_IN
                }
                // ٤٠١/٤٠٣/٤٠٤ ليها معنى مختلف للمستخدم عن «مش قادر أوصل
                // للسيرفر» — قبل كده كلهم كانوا بيطلعوا نفس الرسالة العامة
                // فمستحيل تعرف إن المشكلة في الجلسة مش في الشبكة.
                (err as? com.example.domain.server.ServerStorageException)?.code == 401 -> {
                    setBanner(CloudErrorMessages.SESSION_EXPIRED)
                    JoinByCodeResult.NOT_SIGNED_IN
                }
                (err as? com.example.domain.server.ServerStorageException)?.code == 403 -> {
                    setBanner("مش مسموح بالانضمام للدفعة دي بحسابك.")
                    JoinByCodeResult.SERVER_ERROR
                }
                (err as? com.example.domain.server.ServerStorageException)?.code == 404 -> {
                    setBanner("مفيش دفعة بالكود ده. راجع الـ 8 أرقام مع اللي باعتهالك.")
                    JoinByCodeResult.CODE_NOT_FOUND
                }
                else -> {
                    setBanner(err?.message ?: CloudErrorMessages.OFFLINE)
                    JoinByCodeResult.SERVER_ERROR
                }
            }
        }
        return joinCloudBatch(batch, note)
    }

    /** طلب انضمام لدفعة ظاهرة في البحث بالاسم. */
    suspend fun joinBatchById(batchId: String, note: String = ""): JoinByCodeResult {
        val local = batches.value.firstOrNull { it.id == batchId }
            ?: return JoinByCodeResult.CODE_NOT_FOUND
        return joinBatchByCode(local.code, note)
    }

    private suspend fun joinCloudBatch(batch: CloudBatch, note: String): JoinByCodeResult {
        val studentName = _currentUserName.value.trim().ifBlank { "طالب" }
        val alreadyMember = runCatching { cloud.isMemberOnce(batch.batchId) }.getOrDefault(false)
        // سبب القرار بيتكتب هنا عشان الاختبار يعرف ليه الطالب دخل على طول
        // بدل ما يتبعت طلب موافقة، بدل التخمين من الشاشة.
        android.util.Log.i("DofaatiCloud",
            "joinDecision batch=${batch.batchId} approvalRequired=${batch.approvalRequired} already=$alreadyMember")
        if (alreadyMember) {
            mirrorCloudBatch(batch)
            withContext(Dispatchers.Main) {
                _activeBatchId.value = batch.batchId
            }
            // القايمة اللي على الشاشة مش بتتحدّث لوحدها بعد الانضمام: شاشة
            // «دفعات» بتعمل refresh مرة واحدة عند الدخول، والطالب بيقف عليها
            // وهو بيدخل الكود — فكان لازم يعمل خروج ودخول عشان يشوف دفعته.
            refreshMyBatchesFromCloud()
            setBanner("الكود ده بتاع دفعتك «${batch.title}» — انت عضو فيها بالفعل.")
            return JoinByCodeResult.ALREADY_IN_BATCH
        }
        when (runCatching { cloud.getMyRequestOnce(batch.batchId) }.getOrNull()?.status) {
            "APPROVED" -> {
                if (!isLeftCohort(batch.batchId)) {
                    val healed = cloud.healMembershipIfApproved(
                        batchId = batch.batchId,
                        displayName = studentName,
                        gradeYear = batch.gradeYear.ifBlank { "الصف الثالث الثانوي" },
                        maxAttempts = 3
                    )
                    if (!healed) {
                        setBanner("تمت الموافقة على طلبك، لكن تعذّر تفعيل العضوية الآن. جرّب تاني.")
                        return JoinByCodeResult.SERVER_ERROR
                    }
                    mirrorCloudBatch(batch)
                    withContext(Dispatchers.Main) {
                        _activeBatchId.value = batch.batchId
                    }
                    refreshMyBatchesFromCloud()
                    setBanner("تم انضمامك إلى «${batch.title}» بنجاح.")
                    return JoinByCodeResult.JOINED
                }
            }
            "PENDING" -> {
                // لا نحفظ الدفعة المعلّقة محليًا — دفعاتي تعرض فقط ما المستخدم عضو فيه أو مالكه.
                watchRequestInSession(batch.batchId)
                setBanner("طلبك في «${batch.title}» لسه مستني موافقة المشرف.")
                return JoinByCodeResult.REQUEST_SENT
            }
        }
        if (!batch.approvalRequired) {
            val joined = cloud.ensureMembershipWithRetry(
                batchId = batch.batchId,
                displayName = studentName,
                gradeYear = batch.gradeYear.ifBlank { "الصف الثالث الثانوي" },
                maxAttempts = 3
            )
            if (joined.isSuccess) {
                mirrorCloudBatch(batch)
                withContext(Dispatchers.Main) {
                    _activeBatchId.value = batch.batchId
                }
                refreshMyBatchesFromCloud()
                setBanner("تم انضمامك إلى «${batch.title}» بنجاح.")
                return JoinByCodeResult.JOINED
            }
        }
        // السيرفر هو اللي بيقرر: JOINED يعني مفتاح «الدخول بموافقتي» مقفول
        // فالطالب دخل على طول، وPENDING يعني مستني موافقة. قبل كده كنا بنقول
        // «استنى الموافقة» لكل الحالات، حتى لو الطالب دخل فعلًا.
        val joinResult = cloud.joinAndGetState(batch.batchId, studentName, note)
        if (joinResult.isFailure) {
            setBanner("مش قادر أبعت طلبك دلوقتي. جرّب تاني.")
            return JoinByCodeResult.SERVER_ERROR
        }
        if (joinResult.getOrNull() == "JOINED") {
            mirrorCloudBatch(batch)
            withContext(Dispatchers.Main) {
                _activeBatchId.value = batch.batchId
            }
            refreshMyBatchesFromCloud()
            setBanner("تم انضمامك إلى «${batch.title}» بنجاح.")
            return JoinByCodeResult.JOINED
        }
        // لا نحفظ الدفعة المعلّقة على الجهاز — نراقب الطلب في الذاكرة للجلسة الحالية فقط.
        watchRequestInSession(batch.batchId)
        setBanner("تم إرسال طلب انضمامك إلى «${batch.title}» بانتظار موافقة المشرف.")
        return JoinByCodeResult.REQUEST_SENT
    }

    suspend fun mirrorApprovedCloudBatch(batch: CloudBatch) {
        if (isLeftCohort(batch.batchId)) return
        mirrorCloudBatch(batch)
    }

    /**
     * حفظ نسخة محلية من دفعة مؤكدة العضوية أو الملكية فقط (لا يُستدعى أبدًا لدفعة معلّقة).
     */
    private suspend fun mirrorCloudBatch(batch: CloudBatch) {
        val myUid = cloud.currentUid
        val isOwner = !myUid.isNullOrBlank() && batch.creatorUid == myUid
        val existingLocal = allBatches.value.firstOrNull { it.id == batch.batchId }
        val userName = _currentUserName.value.trim().ifBlank { if (isOwner) "مشرف الدفعة" else "طالب" }
        val subjects = if (batch.subjectNames.isNotEmpty()) {
            batch.subjectNames.mapIndexed { idx, name ->
                DofaatiSubject(
                    id = "sub_${batch.batchId}_$idx",
                    batchId = batch.batchId,
                    name = name
                )
            }
        } else {
            existingLocal?.subjects ?: emptyList()
        }
        val resolvedCode = batch.code.ifBlank { existingLocal?.code.orEmpty() }
        val local = DofaatiBatch(
            id = batch.batchId,
            name = batch.title,
            code = resolvedCode,
            logoColorHex = existingLocal?.logoColorHex ?: 0xFF1E3A8A,
            adminName = batch.creatorName.ifBlank { existingLocal?.adminName ?: "مشرف الدفعة" },
            // السيرفر مش بيرجّع عدد الطلبة في قايمة /batch — سيب اللي عندنا بدل ما نخترع رقم.
            // كان `?: 1` فالدفعة اللي لسه مفيش فيها حد كانت بتقول «١ طالب»،
            // واللي هو المشرف نفسه.
            studentsCount = if (batch.studentsCount > 0) {
                batch.studentsCount
            } else {
                existingLocal?.studentsCount ?: 0
            },
            subjects = subjects,
            uploadPermission = existingLocal?.uploadPermission ?: UploadPermissionMode.ADMIN_ONLY,
            requireApproval = batch.approvalRequired,
            pinnedNotice = existingLocal?.pinnedNotice.orEmpty(),
            lastActivityAt = batch.updatedAt
        )
        if (batch.updatedAt > 0) {
            _batchActivity.value = _batchActivity.value + (batch.batchId to batch.updatedAt)
        }
        val member = DofaatiBatchMember(
            id = if (isOwner) "mem_owner_${batch.batchId}" else "mem_cloud_${batch.batchId}",
            batchId = batch.batchId,
            uid = cloud.currentUid.orEmpty(),
            name = userName,
            roleLabel = if (isOwner) "مشرف الدفعة" else "عضو",
            isAdmin = isOwner
        )
        localStore.saveJoinedBatch(local, member)
    }

    private fun setBanner(text: String) {
        _statusBannerMessage.value = text
    }

    // Screen 3: Real Chat & Admin Actions
    fun sendTextChatMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val batch = currentActiveBatch() ?: run {
            _statusBannerMessage.value = "أنشئ دفعة أولًا لإرسال الرسائل"
            return
        }
        val sender = _currentUserName.value.ifBlank { "أنت" }
        val replyMsg = _replyingToMessage.value
        val replyPreview = replyMsg?.text
        val replyToId = replyMsg?.id
        val now = SimpleDateFormat("h:mm a", Locale("ar")).format(Date())
        val msg = DofaatiChatMessage(
            id = "msg_${System.currentTimeMillis()}",
            batchId = batch.id,
            senderName = sender,
            senderInitial = sender.take(1).ifBlank { "أ" },
            isAdmin = sender == batch.adminName,
            isMe = true,
            isAudio = false,
            text = trimmed,
            timestamp = now,
            replyToPreview = replyPreview
        )
        viewModelScope.launch(Dispatchers.IO) {
            localStore.upsertChatMessage(msg)
            if (cloud.isSignedIn) {
                cohortRepo.sendMessage(
                    rawCohortId = batch.id,
                    senderName = sender,
                    text = trimmed,
                    replyToId = replyToId,
                    replyToPreview = replyPreview
                ).onFailure { err ->
                    android.util.Log.w("Dofaati", "cohortRepo.sendMessage failed: ${err.message}")
                }
            }
        }
        _replyingToMessage.value = null
    }

    fun toggleVoiceRecording(hasMicPermission: Boolean) {
        if (!hasMicPermission) {
            _statusBannerMessage.value = "يرجى السماح بصلاحية الميكروفون للتسجيل الصوتي"
            return
        }
        if (!_isRecordingVoice.value) {
            if (startRealRecorder(prefix = "chat_voice")) {
                _isRecordingVoice.value = true
            }
        } else {
            val result = stopRealRecorder()
            _isRecordingVoice.value = false
            if (result != null) {
                val (file, durationSec, peaks) = result
                val batch = currentActiveBatch() ?: return
                val sender = _currentUserName.value.ifBlank { "أنت" }
                val now = SimpleDateFormat("h:mm a", Locale("ar")).format(Date())
                val msg = DofaatiChatMessage(
                    id = "voice_${System.currentTimeMillis()}",
                    batchId = batch.id,
                    senderName = sender,
                    senderInitial = sender.take(1).ifBlank { "أ" },
                    isAdmin = sender == batch.adminName,
                    isMe = true,
                    isAudio = true,
                    text = "رسالة صوتية",
                    audioUri = file.absolutePath,
                    audioDurationSec = durationSec,
                    waveformPeaks = peaks,
                    timestamp = now,
                    replyToPreview = _replyingToMessage.value?.text
                )
                viewModelScope.launch(Dispatchers.IO) {
                    localStore.upsertChatMessage(msg)
                }
                _replyingToMessage.value = null
            }
        }
    }

    fun toggleLessonVoiceRecording(hasMicPermission: Boolean, subjectId: String, titleInput: String = "") {
        if (!hasMicPermission) {
            _statusBannerMessage.value = "يرجى السماح بصلاحية الميكروفون لتسجيل الدرس"
            return
        }
        if (!_isRecordingLesson.value) {
            if (startRealRecorder(prefix = "lesson_rec")) {
                _isRecordingLesson.value = true
            }
        } else {
            val result = stopRealRecorder()
            _isRecordingLesson.value = false
            if (result != null) {
                val (file, durationSec, peaks) = result
                val cleanTitle = titleInput.trim().ifBlank {
                    val timeLabel = SimpleDateFormat("h:mm a", Locale("ar")).format(Date())
                    "تسجيل صوتي ($timeLabel)"
                }
                val lesson = DofaatiAudioLesson(
                    id = "lesson_${System.currentTimeMillis()}",
                    subjectId = subjectId,
                    title = cleanTitle,
                    durationSec = durationSec,
                    waveformPeaks = peaks,
                    audioUri = file.absolutePath
                )
                viewModelScope.launch(Dispatchers.IO) {
                    localStore.upsertAudioLesson(lesson)
                    withContext(Dispatchers.Main) {
                        _activeLessonId.value = lesson.id
                        _statusBannerMessage.value = "تم حفظ التسجيل الصوتي بنجاح"
                    }
                }
            }
        }
    }

    fun importAudioLessonFromUri(uri: Uri, subjectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val imported = runCatching {
                val audioDir = File(appContext.filesDir, "dofaati_audio").apply { mkdirs() }
                var displayName = "تسجيل صوتي"
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                }
                val ext = displayName.substringAfterLast('.', "m4a").take(5)
                val destFile = File(audioDir, "imported_${System.currentTimeMillis()}.$ext")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("تعذر فتح الملف الصوتي")

                val retriever = MediaMetadataRetriever()
                val durationSec = try {
                    retriever.setDataSource(destFile.absolutePath)
                    val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    (ms / 1000L).toInt().coerceAtLeast(1)
                } finally {
                    retriever.release()
                }
                val peaks = computeWaveformFromFileBytes(destFile)
                DofaatiAudioLesson(
                    id = "lesson_${System.currentTimeMillis()}",
                    subjectId = subjectId,
                    title = displayName.substringBeforeLast(".").ifBlank { displayName },
                    durationSec = durationSec,
                    waveformPeaks = peaks,
                    audioUri = destFile.absolutePath
                )
            }
            imported.onSuccess { lesson ->
                localStore.upsertAudioLesson(lesson)
                withContext(Dispatchers.Main) {
                    _statusBannerMessage.value = "تمت إضافة التسجيل «${lesson.title}»"
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _statusBannerMessage.value = err.message ?: "تعذر استيراد الملف الصوتي"
                }
            }
        }
    }

    fun deleteAudioLesson(lessonId: String) {
        if (_playingAudioId.value == lessonId) stopAudioPlayback()
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteAudioLesson(lessonId)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم حذف التسجيل الصوتي"
            }
        }
    }

    fun importStudyPdfFromUri(uri: Uri, subjectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val info = questionRepository.inspectPdfOrText(uri)
                val docsDir = File(appContext.filesDir, "dofaati_docs").apply { mkdirs() }
                val destFile = File(docsDir, "doc_${System.currentTimeMillis()}.pdf")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                }
                DofaatiStudyFile(
                    id = "file_${System.currentTimeMillis()}",
                    subjectId = subjectId,
                    title = info.title,
                    pageCount = info.pageCount,
                    fileSizeLabel = info.fileSizeLabel,
                    fileUri = destFile.absolutePath,
                    extractedText = info.extractedText.take(12_000)
                )
            }
            result.onSuccess { studyFile ->
                localStore.upsertStudyFile(studyFile)
                withContext(Dispatchers.Main) {
                    _statusBannerMessage.value = "تم رفع «${studyFile.title}» (${studyFile.pageCount} صفحة)"
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    _statusBannerMessage.value = "تعذر قراءة ملف PDF المحدد"
                }
            }
        }
    }

    fun deleteStudyFile(fileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteStudyFile(fileId)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم حذف الملف"
            }
        }
    }

    private fun startRealRecorder(prefix: String): Boolean {
        return try {
            val audioDir = File(appContext.filesDir, "dofaati_audio").apply { mkdirs() }
            val outFile = File(audioDir, "${prefix}_${System.currentTimeMillis()}.m4a")
            recordedFile = outFile
            recordedWaveformSamples.clear()
            recordingStartMs = System.currentTimeMillis()

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            recorderAmplitudeJob?.cancel()
            recorderAmplitudeJob = viewModelScope.launch {
                while (isActive && mediaRecorder != null) {
                    val amp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    val normalized = (amp / 32767f).coerceIn(0.15f, 1.0f)
                    recordedWaveformSamples.add(normalized)
                    delay(140)
                }
            }
            true
        } catch (_: Throwable) {
            recorderAmplitudeJob?.cancel()
            mediaRecorder = null
            recordedFile = null
            _statusBannerMessage.value = "تعذر تشغيل الميكروفون على هذا الجهاز"
            false
        }
    }

    private fun stopRealRecorder(): Triple<File, Int, List<Float>>? {
        recorderAmplitudeJob?.cancel()
        recorderAmplitudeJob = null
        val file = recordedFile
        val elapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt().coerceAtLeast(1)
        val peaks = downsamplePeaks(recordedWaveformSamples)
        try {
            mediaRecorder?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Throwable) {
        }
        mediaRecorder = null
        recordedFile = null

        if (file == null || !file.exists() || file.length() == 0L) {
            _statusBannerMessage.value = "لم يتم التقاط صوت صالح"
            return null
        }
        return Triple(file, elapsedSec, peaks)
    }

    private fun downsamplePeaks(raw: List<Float>, targetBars: Int = 16): List<Float> {
        if (raw.isEmpty()) return List(targetBars) { 0.35f }
        if (raw.size <= targetBars) return raw
        val step = raw.size.toFloat() / targetBars.toFloat()
        return List(targetBars) { i ->
            val idx = (i * step).toInt().coerceIn(0, raw.lastIndex)
            raw[idx]
        }
    }

    private fun computeWaveformFromFileBytes(file: File, targetBars: Int = 16): List<Float> {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return List(targetBars) { 0.4f }
        if (bytes.isEmpty()) return List(targetBars) { 0.4f }
        val chunk = (bytes.size / targetBars).coerceAtLeast(1)
        return List(targetBars) { i ->
            val start = i * chunk
            val end = ((i + 1) * chunk).coerceAtMost(bytes.size)
            var sum = 0
            var count = 0
            var idx = start
            while (idx < end) {
                sum += kotlin.math.abs(bytes[idx].toInt())
                count++
                idx += maxOf(1, (end - start) / 32)
            }
            val avg = if (count > 0) sum / count.toFloat() / 128f else 0.35f
            avg.coerceIn(0.2f, 1.0f)
        }
    }

    fun toggleAudioPlayback(audioId: String, audioUri: String = "") {
        if (_playingAudioId.value == audioId) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()

        val resolvedUri = audioUri.ifBlank {
            audioLessons.value.firstOrNull { it.id == audioId }?.audioUri
                ?: chatMessages.value.firstOrNull { it.id == audioId }?.audioUri
                ?: ""
        }
        if (resolvedUri.isBlank() || (!resolvedUri.startsWith("content://") && !File(resolvedUri).exists())) {
            _statusBannerMessage.value = "لا يوجد ملف صوتي متاح للتشغيل"
            return
        }

        try {
            val player = MediaPlayer().apply {
                if (resolvedUri.startsWith("content://")) {
                    setDataSource(appContext, Uri.parse(resolvedUri))
                } else {
                    setDataSource(resolvedUri)
                }
                setOnCompletionListener {
                    stopAudioPlayback()
                }
                prepare()
                start()
            }
            mediaPlayer = player
            _playingAudioId.value = audioId
            _audioProgressFraction.value = 0f

            audioProgressJob = viewModelScope.launch {
                while (isActive && _playingAudioId.value == audioId) {
                    val p = mediaPlayer ?: break
                    val dur = p.duration.coerceAtLeast(1)
                    val pos = p.currentPosition.coerceAtLeast(0)
                    _audioProgressFraction.value = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    if (!p.isPlaying) break
                    delay(150)
                }
            }
        } catch (_: Throwable) {
            stopAudioPlayback()
            _statusBannerMessage.value = "تعذر تشغيل الملف الصوتي"
        }
    }

    private fun stopAudioPlayback() {
        audioProgressJob?.cancel()
        audioProgressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Throwable) {
        }
        mediaPlayer = null
        _playingAudioId.value = null
        _audioProgressFraction.value = 0f
    }

    fun setReplyMessage(message: DofaatiChatMessage?) {
        _replyingToMessage.value = message
    }

    fun toggleMessageReaction(messageId: String, emoji: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.toggleChatMessageReaction(messageId, emoji)
        }
    }

    fun approveJoinRequest(requestId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val req = localStore.getJoinRequestById(requestId) ?: return@launch
            val requestUid = requestId.removePrefix("req_cloud_").removePrefix("req_").trim()
            localStore.deleteJoinRequest(requestId)
            val newMember = DofaatiBatchMember(
                id = "mem_${System.currentTimeMillis()}",
                batchId = req.batchId,
                uid = requestUid,
                name = req.studentName,
                roleLabel = "عضو",
                isAdmin = false
            )
            localStore.upsertBatchMember(newMember)
            val batch = allBatches.value.firstOrNull { it.id == req.batchId }
            if (batch != null) {
                localStore.updateBatchStudentsCount(batch.id, batch.studentsCount + 1)
            }
            if (cloud.isSignedIn && req.batchId.isNotBlank() && requestUid.isNotBlank()) {
                cohortRepo.approveJoinRequest(
                    cohortId = req.batchId,
                    requestUid = requestUid,
                    requesterName = req.studentName
                ).onFailure { err ->
                    android.util.Log.w(
                        "Dofaati",
                        "cohortRepo.approveJoinRequest failed cohort=${req.batchId} uid=$requestUid: ${err.message}"
                    )
                }
            }
        }
    }

    fun rejectJoinRequest(requestId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteJoinRequest(requestId)
        }
    }

    fun toggleMuteMember(memberId: String) {
        val member = batchMembers.value.firstOrNull { it.id == memberId } ?: return
        if (member.isAdmin) return
        viewModelScope.launch(Dispatchers.IO) {
            localStore.setMemberMuted(memberId, !member.isMuted)
        }
    }

    fun removeMember(memberId: String) {
        val member = batchMembers.value.firstOrNull { it.id == memberId } ?: return
        if (member.isAdmin) return
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteBatchMember(memberId)
            val batch = allBatches.value.firstOrNull { it.id == member.batchId }
            if (batch != null) {
                localStore.updateBatchStudentsCount(batch.id, (batch.studentsCount - 1).coerceAtLeast(1))
            }
        }
    }

    // Screen 4 & 5: Audio Transcript, Summarization & Quiz Conversion
    fun openAudioTranscript(lessonId: String) {
        _activeLessonId.value = lessonId
        navigateTo(DofaatiRoute.AUDIO_TRANSCRIPT)
    }

    fun updateLessonTranscriptManual(
        lessonId: String,
        transcriptText: String,
        laws: List<String>,
        examPoints: List<String>
    ) {
        val existing = audioLessons.value.firstOrNull { it.id == lessonId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            localStore.upsertAudioLesson(
                existing.copy(
                    transcriptText = transcriptText.trim(),
                    extractedLaws = laws.filter { it.isNotBlank() },
                    importantExamPoints = examPoints.filter { it.isNotBlank() }
                )
            )
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم حفظ التفريغ والملاحظات"
            }
        }
    }

    fun transcribeLessonWithAi(lessonId: String, manualNotes: String) {
        if (_isTranscribingAudio.value) return
        val existing = audioLessons.value.firstOrNull { it.id == lessonId } ?: return
        val batch = currentActiveBatch()
        val subjectName = batch?.subjects?.firstOrNull { it.id == existing.subjectId }?.name ?: "عام"

        _isTranscribingAudio.value = true
        viewModelScope.launch {
            val res = questionRepository.transcribeAndSummarizeAudio(
                audioUri = existing.audioUri,
                existingNotes = manualNotes.ifBlank { existing.transcriptText },
                subjectName = subjectName
            )
            _isTranscribingAudio.value = false
            res.onSuccess { summary ->
                withContext(Dispatchers.IO) {
                    localStore.upsertAudioLesson(
                        existing.copy(
                            transcriptText = summary.transcriptText,
                            extractedLaws = summary.extractedLaws,
                            importantExamPoints = summary.importantExamPoints
                        )
                    )
                }
                _statusBannerMessage.value = "تم تفريغ الدرس واستخراج القوانين ونقاط الامتحان بنجاح"
            }.onFailure { err ->
                _statusBannerMessage.value = err.message ?: "تعذر التفريغ بالذكاء الاصطناعي"
            }
        }
    }

    fun convertCurrentTranscriptToQuestions(
        questionCount: Int = 20,
        onReady: (List<DofaatiQuestionItem>) -> Unit
    ) {
        if (_isConvertingTranscript.value) return
        val lesson = audioLessons.value.firstOrNull { it.id == _activeLessonId.value } ?: audioLessons.value.firstOrNull()
        if (lesson == null) {
            _statusBannerMessage.value = "لا يوجد تسجيل صوتي محدد للتحويل"
            return
        }
        val subjectName = currentActiveBatch()?.subjects?.firstOrNull { it.id == lesson.subjectId }?.name ?: "عام"
        _isConvertingTranscript.value = true
        viewModelScope.launch {
            val res = questionRepository.convertAudioTranscriptToQuestions(
                transcriptId = lesson.id,
                transcriptText = lesson.transcriptText,
                extractedLaws = lesson.extractedLaws,
                examPoints = lesson.importantExamPoints,
                subjectName = subjectName,
                requestedCount = questionCount
            )
            _isConvertingTranscript.value = false
            res.onSuccess { questions ->
                withContext(Dispatchers.IO) {
                    localStore.appendQuestions(questions)
                }
                _statusBannerMessage.value = "تم توليد ${questions.size} سؤالًا حقيقيًا وحفظها في البنك"
                onReady(questions)
            }.onFailure { err ->
                _statusBannerMessage.value = err.message ?: "تعذر تحويل التفريغ إلى أسئلة"
            }
        }
    }

    // Screen 6: Mind Maps & Flashcards
    fun createNewMindMap(centerTitle: String, branchTitles: List<String>) {
        val cleanCenter = centerTitle.trim()
        val cleanBranches = branchTitles.map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        if (cleanCenter.isEmpty() || cleanBranches.isEmpty()) {
            _statusBannerMessage.value = "أدخل العنوان المركزي وفرعًا واحدًا على الأقل"
            return
        }
        val colors = listOf(0xFF10B981L, 0xFFEA580CL, 0xFFF59E0BL, 0xFF8B5CF6L)
        val icons = listOf("BOLT", "RESISTOR", "OHM", "VOLT")
        val branches = cleanBranches.mapIndexed { idx, label ->
            DofaatiMindMapBranch(
                id = "mm_br_${System.currentTimeMillis()}_$idx",
                title = label,
                subtitle = "فرع ضمن $cleanCenter",
                formulaOrBadge = label.take(12),
                accentHex = colors[idx % colors.size],
                iconKey = icons[idx % icons.size]
            )
        }
        val created = DofaatiMindMap(
            id = "mm_${System.currentTimeMillis()}",
            centerTitle = cleanCenter,
            sourceFileTitle = currentActiveBatch()?.subjects?.firstOrNull { it.id == _selectedSubjectId.value }?.name ?: "خريطة يدوية",
            branches = branches
        )
        viewModelScope.launch(Dispatchers.IO) {
            localStore.upsertMindMap(created)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم إنشاء الخريطة الذهنية"
            }
        }
    }

    fun generateMindMapAndCardsWithAi(topicOrNotes: String, sourceTitle: String) {
        if (_isGeneratingMindMap.value) return
        _isGeneratingMindMap.value = true
        viewModelScope.launch {
            val mapRes = questionRepository.generateMindMapAi(topicOrNotes, sourceTitle)
            val cardsRes = questionRepository.generateFlashcardsAi(topicOrNotes, sourceTitle)
            _isGeneratingMindMap.value = false

            var successAny = false
            mapRes.onSuccess { map ->
                withContext(Dispatchers.IO) { localStore.upsertMindMap(map) }
                successAny = true
            }
            cardsRes.onSuccess { cards ->
                withContext(Dispatchers.IO) { localStore.insertFlashcards(cards) }
                successAny = true
            }

            _statusBannerMessage.value = if (successAny) {
                "تم توليد الخريطة الذهنية وبطاقات الاستذكار بنجاح"
            } else {
                mapRes.exceptionOrNull()?.message ?: cardsRes.exceptionOrNull()?.message ?: "تعذر التوليد الذكي"
            }
        }
    }

    fun deleteMindMap(mapId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteMindMap(mapId)
        }
    }

    fun saveFlashcard(card: DofaatiFlashcard) {
        if (card.frontTitle.isBlank()) {
            _statusBannerMessage.value = "اكتب السؤال أو المفهوم أولًا"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            localStore.upsertFlashcard(card)
        }
    }

    fun deleteFlashcard(cardId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteFlashcard(cardId)
        }
    }

    // Screen 7: Real AI Bulk Question Generator
    fun startBulkGeneration(
        totalCount: Int,
        difficulties: Set<DifficultyLevel>,
        types: Set<QuestionType>,
        sourceText: String,
        subjectNameOverride: String? = null
    ) {
        if (_isGeneratingBulk.value) return
        _isGeneratingBulk.value = true
        val subjectName = subjectNameOverride?.trim()?.ifBlank { null }
            ?: currentActiveBatch()?.subjects?.firstOrNull { it.id == _selectedSubjectId.value }?.name
            ?: "عام"

        viewModelScope.launch {
            questionRepository.generateBulkQuestionsInChunks(
                sourceText = sourceText,
                totalCount = totalCount,
                difficulties = difficulties,
                types = types,
                subjectName = subjectName
            ).collect { progress ->
                _bulkProgress.value = progress
                if (progress.isCompleted) {
                    if (progress.accumulatedQuestions.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            localStore.appendQuestions(progress.accumulatedQuestions)
                        }
                    }
                    _isGeneratingBulk.value = false
                    _statusBannerMessage.value = progress.errorMessage ?: progress.statusText
                }
            }
        }
    }

    // Screen 8: Real Question Bank Manual CRUD + PDF Import
    fun addManualQuestionToBank(item: DofaatiQuestionItem) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.appendQuestions(listOf(item))
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تمت إضافة السؤال إلى البنك"
            }
        }
    }

    fun deleteQuestionFromBank(questionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteQuestion(questionId)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تم حذف السؤال من البنك"
            }
        }
    }

    fun importQuestionsFromPdfUri(uri: Uri) {
        viewModelScope.launch {
            val subjectName = currentActiveBatch()?.subjects?.firstOrNull { it.id == _selectedSubjectId.value }?.name ?: "عام"
            val result = withContext(Dispatchers.IO) {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    questionRepository.importQuestionsFromPdfOrText(stream, subjectName)
                } ?: Result.failure(IllegalStateException("تعذر فتح الملف المحدد"))
            }
            result.onSuccess { imported ->
                withContext(Dispatchers.IO) { localStore.appendQuestions(imported) }
                _statusBannerMessage.value = "تم استيراد ${imported.size} سؤالًا حقيقيًا إلى البنك"
            }.onFailure { err ->
                _statusBannerMessage.value = err.message ?: "لم يتم استخراج أسئلة من الملف"
            }
        }
    }

    // Screen 9: Admin Bulk Paste Parser + Editable Preview + Publish
    fun parseAdminBulkPastePreview(rawText: String, allowAiFallback: Boolean = false) {
        viewModelScope.launch {
            val subjectName = currentActiveBatch()?.subjects?.firstOrNull { it.id == _selectedSubjectId.value }?.name ?: "عام"
            val parsed = questionRepository.parsePastedBulkQuestions(rawText, subjectName, allowAiFallback)
            _adminParsedQuestions.value = parsed
        }
    }

    fun updateAdminParsedQuestionCorrectOption(questionId: String, correctIdx: Int) {
        _adminParsedQuestions.update { list ->
            list.map { q ->
                if (q.id == questionId && correctIdx in q.options.indices) {
                    q.copy(
                        correctOptionIndex = correctIdx,
                        detailedExplanation = "الإجابة الصحيحة: ${q.options[correctIdx]}"
                    )
                } else q
            }
        }
    }

    fun removeAdminParsedQuestion(questionId: String) {
        _adminParsedQuestions.update { list -> list.filterNot { it.id == questionId } }
    }

    fun publishBulkExamToBatch(examTitle: String) {
        val questionsToPublish = _adminParsedQuestions.value
        if (questionsToPublish.isEmpty()) {
            _statusBannerMessage.value = "الصق أسئلة صالحة بخيارات وإجابات صحيحة أولًا قبل النشر"
            return
        }
        val cleanTitle = examTitle.trim().ifBlank { "تحدي الدفعة المباشر" }
        viewModelScope.launch(Dispatchers.IO) {
            localStore.appendQuestions(questionsToPublish)
            withContext(Dispatchers.Main) {
                launchQuizFromQuestions(title = cleanTitle, questions = questionsToPublish)
            }
        }
    }

    // Screen 10 & 11: Real Live Challenge + Fixed Advance Guard + Attempt Persistence
    fun launchQuizFromQuestions(title: String, questions: List<DofaatiQuestionItem>) {
        if (questions.isEmpty()) {
            _statusBannerMessage.value = "لا توجد أسئلة جاهزة لبدء التحدي بعد"
            return
        }
        quizTimerJob?.cancel()
        quizAdvanceJob?.cancel()
        _liveChallenge.value = LiveChallengeSessionState(
            quizTitle = title.ifBlank { "تحدي الدفعة" },
            onlineParticipantsCount = 1,
            answeredParticipantsCount = 0,
            currentQuestionIndex = 0,
            remainingSeconds = 15,
            questions = questions,
            selectedAnswers = emptyMap(),
            earnedPoints = 0,
            isFinished = false
        )
        navigateTo(DofaatiRoute.LIVE_CHALLENGE)
        startLiveQuizCountdown()
    }

    fun startQuizFromQuestionBank() {
        val bank = questionBankItems.value
        if (bank.isEmpty()) {
            _statusBannerMessage.value = "بنك الأسئلة فارغ — أضف أو استورد أسئلة أولًا"
            return
        }
        val quizSet = bank.filter { it.questionType != QuestionType.ESSAY && it.options.size >= 2 }.take(20)
        if (quizSet.isEmpty()) {
            _statusBannerMessage.value = "أضف أسئلة اختيار من متعدد أو صح وخطأ في البنك لبدء التحدي"
            return
        }
        launchQuizFromQuestions(title = "تحدي بنك الأسئلة (${quizSet.size} سؤال)", questions = quizSet)
    }

    private fun startLiveQuizCountdown() {
        quizTimerJob?.cancel()
        quizTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val st = _liveChallenge.value
                if (st.isFinished || st.questions.isEmpty()) break
                val currentQ = st.questions.getOrNull(st.currentQuestionIndex) ?: break
                // Pause ticking down if user already answered current question
                if (st.selectedAnswers.containsKey(currentQ.id)) continue

                if (st.remainingSeconds > 1) {
                    _liveChallenge.update { it.copy(remainingSeconds = it.remainingSeconds - 1) }
                } else {
                    advanceOrFinishQuiz(expectedQuestionIndex = st.currentQuestionIndex)
                }
            }
        }
    }

    fun submitLiveQuizAnswer(optionIndex: Int) {
        val state = _liveChallenge.value
        val idxSnapshot = state.currentQuestionIndex
        val currentQ = state.questions.getOrNull(idxSnapshot) ?: return
        if (state.selectedAnswers.containsKey(currentQ.id)) return

        val isCorrect = optionIndex == currentQ.correctOptionIndex
        val gained = LiveQuizScoringEngine.calculateQuestionScore(isCorrect, state.remainingSeconds)
        val updatedAnswers = state.selectedAnswers + (currentQ.id to optionIndex)

        _liveChallenge.update {
            it.copy(
                selectedAnswers = updatedAnswers,
                earnedPoints = it.earnedPoints + gained,
                answeredParticipantsCount = 1
            )
        }

        quizAdvanceJob?.cancel()
        quizAdvanceJob = viewModelScope.launch {
            delay(1350)
            advanceOrFinishQuiz(expectedQuestionIndex = idxSnapshot)
        }
    }

    fun advanceLiveQuizNow() {
        quizAdvanceJob?.cancel()
        advanceOrFinishQuiz(expectedQuestionIndex = _liveChallenge.value.currentQuestionIndex)
    }

    private fun advanceOrFinishQuiz(expectedQuestionIndex: Int) {
        val state = _liveChallenge.value
        if (state.isFinished || state.currentQuestionIndex != expectedQuestionIndex) return

        if (state.currentQuestionIndex + 1 < state.questions.size) {
            _liveChallenge.update {
                it.copy(
                    currentQuestionIndex = it.currentQuestionIndex + 1,
                    remainingSeconds = 15,
                    answeredParticipantsCount = 0
                )
            }
        } else {
            quizTimerJob?.cancel()
            quizAdvanceJob?.cancel()
            val total = state.questions.size.coerceAtLeast(1)
            val correctCount = state.questions.count { q ->
                state.selectedAnswers[q.id] == q.correctOptionIndex
            }
            val pct = ((correctCount * 100f) / total.toFloat()).roundToInt().coerceIn(0, 100)
            val attempt = DofaatiQuizAttempt(
                id = "attempt_${System.currentTimeMillis()}",
                quizTitle = state.quizTitle.ifBlank { "اختبار" },
                participantName = _currentUserName.value.ifBlank { "أنت" },
                correctCount = correctCount,
                totalQuestions = total,
                scorePercent = pct,
                earnedPoints = state.earnedPoints,
                timestampMillis = System.currentTimeMillis()
            )
            viewModelScope.launch(Dispatchers.IO) {
                localStore.insertQuizAttempt(attempt)
            }

            val allAttempts = (listOf(attempt) + quizAttempts.value)
            val (top3, avg) = LiveQuizScoringEngine.computeLeaderboardFromAttempts(allAttempts)

            _liveChallenge.update {
                it.copy(
                    isFinished = true,
                    leaderboardTopThree = top3,
                    batchAveragePercentage = avg,
                    totalBatchParticipants = allAttempts.size
                )
            }
            if (currentRoute == DofaatiRoute.LIVE_CHALLENGE) {
                navigateTo(DofaatiRoute.LEADERBOARD_RESULTS)
            }
        }
    }

    // Screen 12: Real Schedule CRUD & Image OCR/Vision Extraction
    fun toggleScheduleNotifications(enabled: Boolean) {
        _scheduleRemindersEnabled.value = enabled
        _statusBannerMessage.value = if (enabled) {
            "تم تفعيل إشعارات التذكير التلقائية للمواعيد"
        } else {
            "تم إيقاف إشعارات التذكير"
        }
    }

    fun addManualScheduleEvent(
        title: String,
        subjectName: String,
        dayAndTimeLabel: String,
        isExam: Boolean,
        hoursFromNow: Int
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            _statusBannerMessage.value = "اكتب عنوان الموعد أو الامتحان"
            return
        }
        val targetMs = System.currentTimeMillis() + (hoursFromNow.coerceAtLeast(1) * 3_600_000L)
        val event = DofaatiScheduleEvent(
            id = "ev_${System.currentTimeMillis()}",
            dayAndTime = dayAndTimeLabel.trim().ifBlank { "قريبًا" },
            subjectName = subjectName.trim().ifBlank { "عام" },
            title = cleanTitle,
            isExam = isExam,
            targetTimestampMillis = targetMs
        )
        viewModelScope.launch(Dispatchers.IO) {
            localStore.upsertScheduleEvent(event)
            withContext(Dispatchers.Main) {
                _statusBannerMessage.value = "تمت إضافة الموعد إلى الجدول"
            }
        }
    }

    fun deleteScheduleEvent(eventId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            localStore.deleteScheduleEvent(eventId)
        }
    }

    fun extractScheduleFromImageUri(uri: Uri) {
        viewModelScope.launch {
            val res = questionRepository.extractScheduleFromImage(uri)
            res.onSuccess { extracted ->
                withContext(Dispatchers.IO) { localStore.upsertScheduleEvent(extracted) }
                _statusBannerMessage.value = "تم استخراج الموعد «${extracted.title}» من الصورة وإضافته للجدول"
            }.onFailure { err ->
                _statusBannerMessage.value = err.message ?: "لم يتم العثور على جدول واضح في الصورة"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        com.example.domain.firebase.FirebaseSessionManager.unregisterSignOutCleanup("DofaatiViewModel")
        cancelAllCloudStreamJobs()
        stopAudioPlayback()
        recorderAmplitudeJob?.cancel()
        quizTimerJob?.cancel()
        quizAdvanceJob?.cancel()
        try {
            mediaRecorder?.release()
        } catch (_: Throwable) {
        }
    }
}
