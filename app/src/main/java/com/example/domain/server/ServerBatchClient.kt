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
    val role: String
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
            role = json.optString("role")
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
    val joinedAt: Long
) {
    companion object {
        fun from(json: JSONObject) = ServerBatchMember(
            uid = json.optString("uid"),
            userId = json.optString("userId"),
            cohortId = json.optString("cohortId"),
            displayName = json.optString("displayName"),
            gradeYear = json.optString("gradeYear"),
            role = json.optString("role"),
            joinedAt = json.optLong("joinedAt")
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
}

/** 403 = مش عضو، أو الدفعة مش موجودة. */
fun Throwable.isBatchForbidden(): Boolean =
    (this as? ServerStorageException)?.code == 403

/** code = 0 = مفيش اتصال بالسيرفر (اللابتوب مقفول أو النت قطع). */
fun Throwable.isServerUnreachable(): Boolean =
    (this as? ServerStorageException)?.code == 0

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> optString(i).takeIf { it.isNotBlank() } }
}
