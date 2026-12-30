package com.example.domain.call

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * عميل إشارات المكالمات الصوتية ١:١ مطابق لـ storage/API.md قسم ٤:
 *   POST /call/start   {room, to, sender, client_id}      → {ok, call_id, call}
 *   GET  /call/incoming?callee=<uid>&wait=20              → {ok, call|null}
 *   POST /call/signal  {call_id, sender, type, payload}   → {ok, call, signal_id, closed}
 *   GET  /call/poll?call_id=&sender=&since_id=&wait=20    → {ok, call, signals[], last_id}
 *   GET  /call/ice                                        → {ok, ice_servers[]}
 */
class CallSignalingClient(
    baseUrl: String,
    private val token: String = "",
    private val bearerProvider: (suspend () -> String?)? = null
) {
    private val root: String = baseUrl.trim().trimEnd('/')

    suspend fun startCall(
        room: String,
        toUid: String,
        senderUid: String,
        clientId: String
    ): Result<CallRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("room", room)
            put("to", toUid)
            put("sender", senderUid)
            put("client_id", clientId)
        }
        postJson("$root/call/start", body, readTimeoutMs = 20_000).mapCatching { json ->
            val callObj = json.optJSONObject("call")
            val callId = json.optString("call_id").ifBlank { callObj?.optString("call_id").orEmpty() }
            if (callId.isBlank()) throw CallSignalingException(0, "السيرفر لم يرجّع call_id")
            parseCallRecord(callObj, fallbackCallId = callId, fallbackRoom = room, fallbackCaller = senderUid, fallbackCallee = toUid)
        }
    }

    suspend fun sendSignal(
        callId: String,
        senderUid: String,
        type: String,
        payload: JSONObject? = null
    ): Result<CallSignalAck> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("call_id", callId)
            put("sender", senderUid)
            put("type", type)
            put("payload", payload ?: JSONObject())
        }
        postJson("$root/call/signal", body, readTimeoutMs = 20_000).mapCatching { json ->
            CallSignalAck(
                signalId = json.optLong("signal_id", 0L),
                closed = json.optBoolean("closed", false),
                call = json.optJSONObject("call")?.let { parseCallRecord(it, fallbackCallId = callId) }
            )
        }
    }

    suspend fun pollIncoming(
        calleeUid: String,
        waitSec: Int = 20
    ): Result<CallRecord?> = withContext(Dispatchers.IO) {
        val qCallee = URLEncoder.encode(calleeUid, "UTF-8")
        val clampedWait = waitSec.coerceIn(1, 25)
        getJson("$root/call/incoming?callee=$qCallee&wait=$clampedWait", readTimeoutMs = (clampedWait + 10) * 1000)
            .mapCatching { json ->
                val callObj = json.optJSONObject("call") ?: return@mapCatching null
                val callId = callObj.optString("call_id").ifBlank { callObj.optString("id") }
                if (callId.isBlank()) return@mapCatching null
                parseCallRecord(callObj, fallbackCallId = callId)
            }
    }

    suspend fun pollSignals(
        callId: String,
        senderUid: String,
        sinceId: Long,
        waitSec: Int = 20
    ): Result<CallPollResponse> = withContext(Dispatchers.IO) {
        val qCall = URLEncoder.encode(callId, "UTF-8")
        val qSender = URLEncoder.encode(senderUid, "UTF-8")
        val clampedWait = waitSec.coerceIn(1, 25)
        val url = "$root/call/poll?call_id=$qCall&sender=$qSender&since_id=$sinceId&wait=$clampedWait"
        getJson(url, readTimeoutMs = (clampedWait + 10) * 1000).mapCatching { json ->
            val call = json.optJSONObject("call")?.let { parseCallRecord(it, fallbackCallId = callId) }
            val signalsArr = json.optJSONArray("signals") ?: JSONArray()
            val signals = buildList {
                for (i in 0 until signalsArr.length()) {
                    val obj = signalsArr.optJSONObject(i) ?: continue
                    add(
                        CallSignal(
                            id = obj.optLong("id", obj.optLong("signal_id", 0L)),
                            sender = obj.optString("sender"),
                            type = obj.optString("type"),
                            payload = obj.optJSONObject("payload") ?: run {
                                val raw = obj.optString("payload")
                                runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
                            }
                        )
                    )
                }
            }
            val lastId = json.optLong("last_id", signals.maxOfOrNull { it.id } ?: sinceId)
            CallPollResponse(call = call, signals = signals, lastId = lastId)
        }
    }

    suspend fun fetchIceServers(): Result<List<IceServerSpec>> = withContext(Dispatchers.IO) {
        getJson("$root/call/ice", readTimeoutMs = 15_000).mapCatching { json ->
            val arr = json.optJSONArray("ice_servers") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val urls = mutableListOf<String>()
                    val urlsVal = obj.opt("urls")
                    when (urlsVal) {
                        is JSONArray -> {
                            for (j in 0 until urlsVal.length()) {
                                urlsVal.optString(j).takeIf { it.isNotBlank() }?.let { urls += it }
                            }
                        }
                        is String -> {
                            if (urlsVal.isNotBlank()) urls += urlsVal
                        }
                    }
                    if (urls.isNotEmpty()) {
                        add(
                            IceServerSpec(
                                urls = urls,
                                username = obj.optString("username").takeIf { it.isNotBlank() },
                                credential = obj.optString("credential").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun startRoomCall(
        room: String,
        senderUid: String,
        /** /call/room = مكالمة دفعة · /call/sr = مكالمة قاعة تحديات. */
        path: String = "/call/room"
    ): Result<RoomStartResponse> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("room", room)
            put("sender", senderUid)
        }
        postJson("$root$path/start", body, readTimeoutMs = 20_000).mapCatching { json ->
            RoomStartResponse(
                callId = json.optString("call_id"),
                members = parseRoomMembers(json.optJSONArray("members")),
                rung = parseStringList(json.optJSONArray("rung"))
            )
        }
    }

    suspend fun joinRoomCall(
        callId: String,
        senderUid: String,
        path: String = "/call/room"
    ): Result<RoomPoll> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("call_id", callId)
                put("sender", senderUid)
            }
            postJson("$root$path/join", body, readTimeoutMs = 20_000)
                .mapCatching { parseRoomPoll(it, callId) }
        }

    suspend fun sendRoomSignal(
        callId: String,
        senderUid: String,
        targetUid: String,
        type: String,
        payload: JSONObject? = null,
        path: String = "/call/room"
    ): Result<CallSignalAck> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("call_id", callId)
            put("sender", senderUid)
            put("target", targetUid)
            put("type", type)
            put("payload", payload ?: JSONObject())
        }
        postJson("$root$path/signal", body, readTimeoutMs = 20_000).mapCatching { json ->
            CallSignalAck(
                signalId = json.optLong("signal_id", 0L),
                closed = json.optBoolean("closed", false),
                call = null
            )
        }
    }

    suspend fun pollRoom(
        callId: String,
        senderUid: String,
        sinceId: Long = 0L,
        waitSec: Int = 20,
        path: String = "/call/room"
    ): Result<RoomPoll> = withContext(Dispatchers.IO) {
        getJson(
            "$root$path/poll?call_id=$callId&sender=$senderUid&since_id=$sinceId&wait=$waitSec",
            readTimeoutMs = (waitSec + 10) * 1000
        ).mapCatching { parseRoomPoll(it, callId) }
    }

    suspend fun leaveRoomCall(
        callId: String,
        senderUid: String,
        path: String = "/call/room"
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("call_id", callId)
                put("sender", senderUid)
            }
            postJson("$root$path/leave", body, readTimeoutMs = 15_000).mapCatching { Unit }
        }

    private fun parseRoomMembers(array: JSONArray?): List<RoomMember> {
        if (array == null) return emptyList()
        val out = mutableListOf<RoomMember>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val uid = item.optString("uid").ifBlank { item.optString("userId") }
            if (uid.isBlank()) continue
            out.add(
                RoomMember(
                    uid = uid,
                    name = item.optString("name").ifBlank { item.optString("displayName") },
                    state = item.optString("state", "RINGING")
                )
            )
        }
        return out
    }

    private fun parseStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { idx ->
            array.optString(idx).takeIf { it.isNotBlank() }
        }
    }

    private fun parseRoomPoll(json: JSONObject, fallbackCallId: String): RoomPoll {
        val callObj = json.optJSONObject("call")
        val callId = json.optString("call_id")
            .ifBlank { callObj?.optString("call_id").orEmpty() }
            .ifBlank { fallbackCallId }
        val state = json.optString("state").ifBlank { callObj?.optString("status").orEmpty() }
        val signals = mutableListOf<CallSignal>()
        val signalsArray = json.optJSONArray("signals")
        if (signalsArray != null) {
            for (i in 0 until signalsArray.length()) {
                val item = signalsArray.optJSONObject(i) ?: continue
                signals.add(
                    CallSignal(
                        id = item.optLong("id", 0L),
                        sender = item.optString("sender"),
                        type = item.optString("type"),
                        payload = item.optJSONObject("payload") ?: JSONObject()
                    )
                )
            }
        }
        val lastId = json.optLong("last_id", signals.maxOfOrNull { it.id } ?: 0L)
        return RoomPoll(
            callId = callId,
            state = state,
            members = parseRoomMembers(json.optJSONArray("members")),
            signals = signals,
            lastId = lastId
        )
    }

    private suspend fun getJson(targetUrl: String, readTimeoutMs: Int): Result<JSONObject> {
        if (root.isBlank()) {
            return Result.failure(CallSignalingException(0, "عنوان السيرفر مش مضبوط"))
        }
        val bearer = runCatching { bearerProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()
        if (bearer.isNullOrBlank() && token.isBlank()) {
            return Result.failure(CallSignalingException(401, "سجّل الدخول أولًا"))
        }
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            if (!bearer.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $bearer")
            if (token.isNotBlank()) setRequestProperty("X-Token", token)
        }
        return executeAndParse(connection)
    }

    private suspend fun postJson(targetUrl: String, body: JSONObject, readTimeoutMs: Int): Result<JSONObject> {
        if (root.isBlank()) {
            return Result.failure(CallSignalingException(0, "عنوان السيرفر مش مضبوط"))
        }
        val bearer = runCatching { bearerProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()
        if (bearer.isNullOrBlank() && token.isBlank()) {
            return Result.failure(CallSignalingException(401, "سجّل الدخول أولًا"))
        }
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearer.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $bearer")
            if (token.isNotBlank()) setRequestProperty("X-Token", token)
            setFixedLengthStreamingMode(bytes.size)
        }
        return try {
            connection.outputStream.use { it.write(bytes) }
            executeAndParse(connection)
        } catch (e: Exception) {
            connection.disconnect()
            Result.failure(CallSignalingException(0, e.message ?: "تعذّر الاتصال بسيرفر المكالمات"))
        }
    }

    private fun executeAndParse(connection: HttpURLConnection): Result<JSONObject> {
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = runCatching { stream?.bufferedReader()?.use { it.readText() }.orEmpty() }.getOrDefault("")
            if (code !in 200..299) {
                val msg = when (code) {
                    409 -> "الطرف التاني مشغول في مكالمة حالياً"
                    401 -> "انتهت جلسة الدخول — جرّب تاني"
                    403 -> "مش مسموح بالمكالمة دي"
                    404 -> "المكالمة غير موجودة أو انتهت"
                    else -> runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
                        .ifBlank { "خطأ من السيرفر ($code)" }
                }
                return Result.failure(CallSignalingException(code, msg, runCatching { JSONObject(raw) }.getOrNull()))
            }
            val json = runCatching { JSONObject(raw) }.getOrNull()
                ?: return Result.failure(CallSignalingException(code, "رد غير مفهوم من السيرفر"))
            Result.success(json)
        } catch (e: Exception) {
            Result.failure(CallSignalingException(0, e.message ?: "خطأ في الشبكة"))
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCallRecord(
        obj: JSONObject?,
        fallbackCallId: String = "",
        fallbackRoom: String = "",
        fallbackCaller: String = "",
        fallbackCallee: String = ""
    ): CallRecord {
        if (obj == null) {
            return CallRecord(
                callId = fallbackCallId,
                room = fallbackRoom,
                callerUid = fallbackCaller,
                calleeUid = fallbackCallee,
                callerName = "",
                status = "ringing"
            )
        }
        return CallRecord(
            callId = obj.optString("call_id").ifBlank { obj.optString("id").ifBlank { fallbackCallId } },
            room = obj.optString("room").ifBlank { fallbackRoom },
            callerUid = obj.optString("caller").ifBlank { obj.optString("from").ifBlank { fallbackCaller } },
            calleeUid = obj.optString("callee").ifBlank { obj.optString("to").ifBlank { fallbackCallee } },
            callerName = obj.optString("caller_name").ifBlank { obj.optString("sender_name") },
            status = obj.optString("status").ifBlank { "ringing" }
        )
    }
}

class CallSignalingException(
    val code: Int,
    message: String,
    /** جسم رد السيرفر لما يكون فيه معلومة محتاجينها (زي call_id في 409). */
    val body: JSONObject? = null
) : Exception(message)

data class CallRecord(
    val callId: String,
    val room: String,
    val callerUid: String,
    val calleeUid: String,
    val callerName: String = "",
    val status: String = "ringing"
)

data class CallSignal(
    val id: Long,
    val sender: String,
    val type: String,
    val payload: JSONObject
)

data class CallSignalAck(
    val signalId: Long,
    val closed: Boolean,
    val call: CallRecord?
)

data class CallPollResponse(
    val call: CallRecord?,
    val signals: List<CallSignal>,
    val lastId: Long
)

data class IceServerSpec(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

data class RoomMember(
    val uid: String,
    val name: String = "",
    val state: String = "RINGING"
)

data class RoomStartResponse(
    val callId: String,
    val members: List<RoomMember>,
    val rung: List<String>
)

data class RoomPoll(
    val callId: String,
    val state: String,
    val members: List<RoomMember>,
    val signals: List<CallSignal>,
    val lastId: Long
)
