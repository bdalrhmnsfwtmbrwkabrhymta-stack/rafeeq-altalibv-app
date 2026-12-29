package com.example.domain.server

import org.json.JSONArray
import org.json.JSONObject

/**
 * عميل قراية الدفعات من السيرفر — المرحلة ١ من storage/BATCH-API.md.
 *
 * كل المسارات هنا Bearer بس: التوكن المشترك (X-Token) بيرجع 401 على /batch.
 * 403 معناها "مش عضو في الدفعة" (أو الدفعة مش موجودة — نفس الرسالة في الحالتين).
 * code = 0 معناها مفيش اتصال بالسيرفر (اللابتوب مقفول) — الشاشة تعرض بانر مش خطأ.
 */
data class ServerBatchSummary(
    val id: String,
    val title: String,
    val educationalStage: String,
    val gradeYear: String,
    val creatorUid: String,
    val visibility: String,
    val approvalRequired: Boolean,
    val pinnedNotice: String,
    val subjectNames: List<String>,
    val imageUrl: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val rev: Int,
    val role: String,
    /** كود الدخول — بيرجع للمشرف/الصاحب بس (§19)؛ فاضي لغيره. */
    val code: String = "",
    /** ALL أو ADMIN_ONLY (§20). */
    val uploadPermission: String = "",
    /** رسايل مش منّي ولسه مقروتش — ده اللي بيغذي الـbadge من غير ما أفتح الدفعة. */
    val unread: Int = 0
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchSummary(
            id = json.optString("id"),
            title = json.optString("title"),
            educationalStage = json.optString("educationalStage"),
            gradeYear = json.optString("gradeYear"),
            creatorUid = json.optString("creatorUid"),
            visibility = json.optString("visibility"),
            approvalRequired = json.optBoolean("approvalRequired", false),
            pinnedNotice = json.optString("pinnedNotice"),
            subjectNames = json.optJSONArray("subjectNames").toStringList(),
            imageUrl = json.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
            createdAt = json.optLong("createdAt"),
            updatedAt = json.optLong("updatedAt"),
            rev = json.optInt("rev"),
            role = json.optString("role"),
            code = json.optString("code"),
            uploadPermission = json.optString("uploadPermission"),
            unread = json.optInt("unread", 0)
        )
    }
}

data class ServerBatchMe(
    val uid: String,
    val role: String,
    val canSend: Boolean,
    val canManage: Boolean,
    val canModerate: Boolean,
    val banned: Boolean
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchMe(
            uid = json.optString("uid"),
            role = json.optString("role"),
            canSend = json.optBoolean("canSend", false),
            canManage = json.optBoolean("canManage", false),
            canModerate = json.optBoolean("canModerate", false),
            banned = json.optBoolean("banned", false)
        )
    }
}

data class ServerBatchCounts(val members: Int, val pending: Int) {
    companion object {
        fun from(json: JSONObject?) = ServerBatchCounts(
            members = json?.optInt("members", 0) ?: 0,
            pending = json?.optInt("pending", 0) ?: 0
        )
    }
}

data class ServerBatchMember(
    val uid: String,
    val userId: String,
    val cohortId: String,
    val displayName: String,
    val gradeYear: String,
    val role: String,
    val joinedAt: Long,
    /** السيرفر بيرجّع العمود ده على كل صف (§20، server.py:6548). */
    val banned: Boolean = false
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchMember(
            uid = json.optString("uid"),
            userId = json.optString("userId"),
            cohortId = json.optString("cohortId"),
            displayName = json.optString("displayName"),
            gradeYear = json.optString("gradeYear"),
            role = json.optString("role"),
            joinedAt = json.optLong("joinedAt"),
            banned = json.optBoolean("banned")
        )
    }
}

data class ServerBatchDetail(
    val cohort: ServerBatchSummary,
    val me: ServerBatchMe,
    val counts: ServerBatchCounts
)

data class ServerBatchMembers(
    val cohort: ServerBatchSummary,
    val members: List<ServerBatchMember>
)

/**
 * صلاحياتي في الدفعة من `GET /batch/<id>/permissions` — الشاشة تخفي الزراير بدل ما تجرّب وتفشل.
 * 403 من المسار ده معناها مش عضو (أو الدفعة مش موجودة).
 */
data class ServerBatchPermissions(
    val role: String,
    val banned: Boolean,
    val canSend: Boolean,
    val canManage: Boolean,
    val canModerate: Boolean,
    val canPostFiles: Boolean,
    val uploadPermission: String,
    val reason: String
) {
    /** عضو فعّال: ليه دور ومش محظور. */
    val isMember: Boolean get() = role.isNotBlank() && !banned

    companion object {
        fun from(json: JSONObject) = ServerBatchPermissions(
            role = json.optString("role"),
            banned = json.optBoolean("banned", false),
            canSend = json.optBoolean("canSend", false),
            canManage = json.optBoolean("canManage", false),
            canModerate = json.optBoolean("canModerate", false),
            canPostFiles = json.optBoolean("canPostFiles", false),
            uploadPermission = json.optString("uploadPermission"),
            reason = json.optString("reason")
        )
    }
}

/** حظر على مستوى الحساب من `GET /bans/me`. */
data class ServerBanState(
    val banned: Boolean,
    val reason: String,
    val until: Long?
) {
    companion object {
        fun from(json: JSONObject) = ServerBanState(
            banned = json.optBoolean("banned", false),
            reason = json.optString("reason"),
            until = if (json.isNull("until")) null else json.optLong("until")
        )
    }
}

class ServerBatchClient(private val storage: ServerStorageClient) {

    suspend fun listBatches(): Result<List<ServerBatchSummary>> =
        storage.getJson("/batch", bearerOnly = true).mapCatching { json ->
            val arr = json.optJSONArray("batches") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { ServerBatchSummary.from(it) }
            }
        }

    suspend fun getBatch(batchId: String): Result<ServerBatchDetail> =
        storage.getJson("/batch/$batchId", bearerOnly = true).mapCatching { json ->
            val cohort = json.optJSONObject("cohort")
                ?: throw ServerStorageException(200, "bad json: cohort")
            ServerBatchDetail(
                cohort = ServerBatchSummary.from(cohort),
                me = ServerBatchMe.from(json.optJSONObject("me") ?: JSONObject()),
                counts = ServerBatchCounts.from(json.optJSONObject("counts"))
            )
        }

    suspend fun getMembers(batchId: String): Result<ServerBatchMembers> =
        storage.getJson("/batch/$batchId/members", bearerOnly = true).mapCatching { json ->
            val cohort = json.optJSONObject("cohort")
                ?: throw ServerStorageException(200, "bad json: cohort")
            val arr = json.optJSONArray("members") ?: JSONArray()
            ServerBatchMembers(
                cohort = ServerBatchSummary.from(cohort),
                members = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { ServerBatchMember.from(it) }
                }
            )
        }

    /**
     * صلاحياتي في الدفعة (`GET /batch/<id>/permissions`، §20).
     * بترجّع role و banned و canSend/canManage/canModerate/uploadPermission في نداء واحد.
     */
    suspend fun getPermissions(batchId: String): Result<ServerBatchPermissions> =
        storage.getJson("/batch/$batchId/permissions", bearerOnly = true)
            .mapCatching { ServerBatchPermissions.from(it) }

    /** هل الحساب محظور على مستوى السيرفر كله (`GET /bans/me`). */
    suspend fun bansMe(): Result<ServerBanState> =
        storage.getJson("/bans/me", bearerOnly = true).mapCatching { ServerBanState.from(it) }

    /** تنزيل صورة الدفعة (المسار اللي في `imageUrl`) كبايتس — الصورة ملف على السيرفر مش base64. */
    suspend fun downloadImage(imageUrl: String): ByteArray = storage.download(imageUrl)

    // ---------- المرحلة ٢: العضوية والطلبات (storage/BATCH-API.md §11) ----------

    /**
     * بحث الدفعات (§19): بالعنوان أو بكود ٨ أرقام.
     * غير العضو بيشوف العنوان/الصف/المواد/الغلاف بس — مفيش كود ولا محتوى.
     */
    suspend fun search(query: String, limit: Int = 20): Result<List<ServerBatchSummary>> =
        storage.getJson(
            "/batch/search",
            query = mapOf("q" to query, "limit" to limit.toString()),
            bearerOnly = true
        ).mapCatching { json ->
            val arr = json.optJSONArray("batches") ?: json.optJSONArray("results") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { ServerBatchSummary.from(it) }
            }
        }

    /** الانضمام بكود (§19) — JOINED أو PENDING. */
    suspend fun joinByCode(code: String, clientOpId: String): Result<String> =
        storage.postJson(
            "/batch/join-by-code",
            JSONObject()
                .put("code", code)
                .put("client_op_id", clientOpId),
            bearerOnly = true
        ).mapCatching { json -> json.optString("joined_state", json.optString("state")) }

    /** حظر عضو داخل الدفعة (§20) — مشرف/صاحب بس. بيشيل العضوية ويلغي الطلب المعلّق. */
    suspend fun banMember(batchId: String, targetUid: String): Result<Unit> =
        storage.postJson(
            "/batch/$batchId/bans/$targetUid",
            JSONObject().put("client_op_id", java.util.UUID.randomUUID().toString()),
            bearerOnly = true
        ).toUnit()

    /** رفع الحظر عن عضو في الدفعة (§20). */
    suspend fun unbanMember(batchId: String, targetUid: String): Result<Unit> =
        storage.deleteJson("/batch/$batchId/bans/$targetUid", bearerOnly = true).toUnit()

    /** صلاحية إرسال الملفات (`ADMIN_ONLY` أو `ALL`) — حقل في الدفعة (§20 PATCH). */
    suspend fun setUploadPermission(batchId: String, mode: String): Result<Unit> =
        storage.patchJson(
            "/batch/$batchId",
            JSONObject().put("uploadPermission", mode),
            bearerOnly = true
        ).toUnit()

    /** صورة غلاف جديدة بعد الإنشاء (§20 PATCH) — base64 زي ما التطبيق بيجهّزها. */
    suspend fun updateCoverImage(batchId: String, imageBase64: String): Result<Unit> =
        storage.patchJson(
            "/batch/$batchId",
            JSONObject().put("imageBase64", imageBase64),
            bearerOnly = true
        ).toUnit()

    /** إنشاء دفعة على السيرفر (§2) — بيرجّع معرّف الدفعة. */
    suspend fun createBatch(
        title: String,
        educationalStage: String,
        gradeYear: String,
        approvalRequired: Boolean,
        uploadPermission: String = "ADMIN_ONLY",
        visibility: String = "PRIVATE",
        clientOpId: String
    ): Result<String> =
        storage.postJson(
            "/batch",
            JSONObject()
                .put("title", title)
                .put("educationalStage", educationalStage)
                .put("gradeYear", gradeYear)
                .put("visibility", visibility)
                .put("approvalRequired", approvalRequired)
                .put("uploadPermission", uploadPermission)
                .put("client_op_id", clientOpId),
            bearerOnly = true
        ).mapCatching { json ->
            val cohort = json.optJSONObject("cohort")
                ?: throw ServerStorageException(200, "bad json: cohort")
            cohort.optString("id").ifBlank { throw ServerStorageException(200, "bad json: cohort id") }
        }

    /** نتيجة الانضمام: JOINED (دخل فورًا) أو PENDING (مستني موافقة). */
    suspend fun join(
        batchId: String,
        displayName: String,
        note: String = "",
        clientOpId: String
    ): Result<String> =
        storage.postJson(
            "/batch/$batchId/join",
            JSONObject()
                .put("display_name", displayName)
                .put("note", note)
                .put("client_op_id", clientOpId),
            bearerOnly = true
        ).mapCatching { json -> json.optString("state") }

    /** الطلبات المعلّقة — مشرف أو صاحب الدفعة بس؛ غيره بياخد 403. */
    suspend fun listRequests(batchId: String): Result<List<ServerBatchRequest>> =
        storage.getJson("/batch/$batchId/requests", bearerOnly = true).mapCatching { json ->
            val arr = json.optJSONArray("requests") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { ServerBatchRequest.from(it) }
            }
        }

    /** قبول/رفض طلب — معاملة واحدة على السيرفر؛ 409 لو الطلب اتقرر قبل كده. */
    suspend fun decideRequest(
        batchId: String,
        requesterUid: String,
        approve: Boolean,
        clientOpId: String
    ): Result<Unit> =
        storage.postJson(
            "/batch/$batchId/requests/$requesterUid",
            JSONObject()
                .put("action", if (approve) "approve" else "reject")
                .put("client_op_id", clientOpId),
            bearerOnly = true
        ).toUnit()

    /** صاحب الطلب يلغي طلبه، أو المشرف يشيله. */
    suspend fun cancelRequest(batchId: String, requesterUid: String): Result<Unit> =
        storage.deleteJson("/batch/$batchId/requests/$requesterUid", bearerOnly = true).toUnit()

    /** انسحاب العضو نفسه أو إزالة مشرف له. */
    suspend fun removeMember(batchId: String, memberUid: String): Result<Unit> =
        storage.deleteJson("/batch/$batchId/members/$memberUid", bearerOnly = true).toUnit()

    /** ترقية/تنزيل دور عضو — المشرف بس. */
    suspend fun setMemberRole(batchId: String, memberUid: String, role: String): Result<Unit> =
        storage.patchJson(
            "/batch/$batchId/members/$memberUid",
            JSONObject().put("role", role),
            bearerOnly = true
        ).toUnit()

    /**
     * حالة طلبي أنا لغير الأعضاء (`GET /batch/<id>/request/me`، §17).
     * `waitSec` لحد ٢٥ → long-poll: الطلب المعلّق بيفضل مفتوح لحد ما يتغير.
     */
    suspend fun myRequest(batchId: String, waitSec: Int = 0): Result<ServerBatchMyRequest> =
        storage.getJson(
            "/batch/$batchId/request/me",
            query = if (waitSec > 0) mapOf("wait" to waitSec.toString()) else emptyMap(),
            longPollSec = waitSec,
            bearerOnly = true
        ).mapCatching { json ->
            val request = json.optJSONObject("request")
            val info = json.optJSONObject("cohortInfo")
            ServerBatchMyRequest(
                state = json.optString("state"),
                requestStatus = request?.optString("status").orEmpty(),
                requestedAt = request?.optLong("requestedAt") ?: 0L,
                cohortTitle = info?.optString("title")?.takeIf { it.isNotBlank() && it != "null" },
                approvalRequired = info?.optBoolean("approvalRequired", true) ?: true,
                imageUrl = info?.optString("imageUrl")?.takeIf { it.isNotBlank() && it != "null" },
                banned = json.optJSONObject("me")?.optBoolean("banned", false) ?: false
            )
        }

    /**
     * مسح الدفعة كلها من السيرفر (`DELETE /batch/<id>`، §18) — صاحب الدفعة بس.
     * بيمسح الأعضاء والطلبات والأحداث والشات والسجلات في معاملة واحدة، وبعدها ملفات `batches/<id>/`.
     * الحظر ووثايق Firestore مش بتتمس منهم — التطبيق بيمسح نسخته المحلية لوحده.
     */
    suspend fun deleteBatch(batchId: String, clientOpId: String): Result<Unit> =
        storage.deleteJson(
            "/batch/$batchId",
            JSONObject()
                .put("confirm", "delete")
                .put("client_op_id", clientOpId),
            bearerOnly = true
        ).toUnit()

    /**
     * long-poll واحد لكل شاشة دفعة: بيرجع أول ما يحصل أي تغيير (طلب، عضو، دور، rev).
     * "since" = آخر id وصل للشاشة، في الرام بس.
     */
    suspend fun pollEvents(
        batchId: String,
        sinceId: Long,
        waitSec: Int = 20
    ): Result<ServerBatchEvents> =
        storage.getJson(
            "/batch/$batchId/events/poll",
            query = mapOf("since" to sinceId.toString(), "wait" to waitSec.toString()),
            longPollSec = waitSec,
            bearerOnly = true
        ).mapCatching { json ->
            val arr = json.optJSONArray("events") ?: JSONArray()
            ServerBatchEvents(
                events = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { ServerBatchEvent.from(it) }
                },
                lastId = json.optLong("last_id", sinceId),
                rev = json.optInt("rev")
            )
        }
}

data class ServerBatchRequest(
    val uid: String,
    val displayName: String,
    val status: String,
    val note: String,
    val requestedAt: Long
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchRequest(
            uid = json.optString("uid").ifBlank { json.optString("userId") },
            displayName = json.optString("displayName"),
            status = json.optString("status", "PENDING"),
            note = json.optString("note"),
            requestedAt = json.optLong("requestedAt")
        )
    }
}

/** حالة طلبي أنا من `/batch/<id>/request/me`. */
data class ServerBatchMyRequest(
    val state: String,
    val requestStatus: String,
    val requestedAt: Long,
    val cohortTitle: String?,
    val approvalRequired: Boolean,
    val imageUrl: String?,
    /** `me.banned` من نفس النداء — مسار request/me مفتوح لغير الأعضاء، فبنجيب الحظر منه. */
    val banned: Boolean = false
)

/** حدث دفعة من /batch/<id>/events/poll. */
data class ServerBatchEvent(
    val id: Long,
    val kind: String,
    val actor: String,
    val rev: Int,
    val createdAt: Long
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchEvent(
            id = json.optLong("id"),
            kind = json.optString("kind"),
            actor = json.optString("actor"),
            rev = json.optInt("rev"),
            createdAt = json.optLong("createdAt")
        )
    }
}

data class ServerBatchEvents(
    val events: List<ServerBatchEvent>,
    val lastId: Long,
    val rev: Int
)

/** نتيجة من غير محتوى — نجاح أو نفس الخطأ زي ما هو. */
private fun <T> Result<T>.toUnit(): Result<Unit> =
    if (isSuccess) {
        Result.success(Unit)
    } else {
        Result.failure(exceptionOrNull() ?: IllegalStateException("فشل الطلب"))
    }

/** 403 = مش عضو، أو الدفعة مش موجودة. */
fun Throwable.isBatchForbidden(): Boolean =
    (this as? ServerStorageException)?.code == 403

/**
 * دفعة رجّع عنها السيرفر ٤٠٣ — يعني يا إما مش عضو، يا إما الدفعة اتشالت خلاص.
 *
 * الـAPI مابيفرّقش بينهم في الكود (الاتنين ٤٠٣)، فمش بنقرر هنا: بنبلّغ، واللي
 * بيسمع بيسأل السيرفر «إيه الدفعات اللي ليّا دلوقتي؟» (نداء قراية واحد) ويشيل
 * اللي مش موجود. من غير كده الدفعة كانت بتفضل في «دفعاتي» لحد restart.
 */
object BatchGoneBus {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(String) -> Unit>()

    fun listen(listener: (String) -> Unit) {
        if (!listeners.contains(listener)) listeners += listener
    }

    fun forget(listener: (String) -> Unit) {
        listeners -= listener
    }

    fun emit(batchId: String) {
        if (batchId.isBlank()) return
        listeners.forEach { runCatching { it(batchId) } }
    }
}

/** code = 0 = مفيش اتصال بالسيرفر (اللابتوب مقفول أو النت قطع). */
fun Throwable.isServerUnreachable(): Boolean =
    (this as? ServerStorageException)?.code == 0

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> optString(i).takeIf { it.isNotBlank() } }
}
