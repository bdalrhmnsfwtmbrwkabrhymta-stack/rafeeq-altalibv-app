package com.example.domain.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Server session (15 min TTL) built from a Firebase ID token.
 * Every request after that uses `Authorization: Bearer <session>` instead of the shared token.
 * Any failure returns null so the old shared-token path keeps working.
 */
object ServerSessionStore {
    private val lock = Mutex()

    @Volatile private var session: String? = null
    @Volatile private var expiresAt: Long = 0L
    @Volatile private var cohorts: List<String> = emptyList()

    val currentCohorts: List<String> get() = cohorts
    val active: Boolean
        get() = session != null && System.currentTimeMillis() < expiresAt - 60_000L

    suspend fun start(
        root: String,
        cohortsHint: List<String> = emptyList(),
        firebaseToken: suspend () -> String?
    ): String? = withContext(Dispatchers.IO) {
        if (root.isBlank()) return@withContext null
        val idToken = firebaseToken()?.takeIf { it.isNotBlank() } ?: return@withContext null
        val payload = JSONObject()
            .put("cohorts", JSONArray((cohortsHint + cohorts).distinct()))
            .toString()
        val connection = (URL(root.trimEnd('/') + "/auth/session").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $idToken")
        }
        try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code != 200) return@withContext null
            val json = JSONObject(text)
            val token = json.optString("session")
            if (token.isBlank()) return@withContext null
            val expiresIn = json.optInt("expires_in", 900)
            session = token
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L
            val verified = json.optJSONArray("cohorts")
            if (verified != null) {
                cohorts = (0 until verified.length())
                    .mapNotNull { verified.optString(it).takeIf { s -> s.isNotBlank() } }
            }
            token
        } catch (t: Throwable) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Valid session token, refreshed on its own. Null when there is no signed-in user. */
    suspend fun ensure(root: String, firebaseToken: suspend () -> String?): String? = lock.withLock {
        val current = session
        if (current != null && System.currentTimeMillis() < expiresAt - 60_000L) return@withLock current
        start(root, emptyList(), firebaseToken)
    }

    fun clear() {
        session = null
        expiresAt = 0L
        cohorts = emptyList()
    }
}
