package com.example.domain.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates clean account switching across Firebase Auth, active Firestore listeners,
 * and UID-scoped local Room databases so signing out and logging into another account
 * never leaves stale listeners open or leaks local DB rows across accounts.
 */
object FirebaseSessionManager {

    private const val TAG = "FirebaseSessionManager"

    private val _activeUid = MutableStateFlow<String?>(resolveAuthUidOrNull())
    val activeUidFlow: StateFlow<String?> = _activeUid.asStateFlow()

    private val _sessionEpoch = MutableStateFlow(0L)
    val sessionEpoch: StateFlow<Long> = _sessionEpoch.asStateFlow()
    private val epochCounter = AtomicLong(0L)

    private val activeListeners = CopyOnWriteArraySet<ListenerRegistration>()
    private val signOutCleanupHooks = ConcurrentHashMap<String, () -> Unit>()

    fun currentUidOrAuthUid(): String? {
        return _activeUid.value?.takeIf { it.isNotBlank() } ?: resolveAuthUidOrNull()
    }

    private fun resolveAuthUidOrNull(): String? {
        return try {
            FirebaseApp.getInstance()
            Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun sanitizeUidForFileName(uid: String?): String? {
        val clean = uid?.trim()?.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")?.take(64)
        return clean?.takeIf { it.isNotBlank() }
    }

    fun registerListener(registration: ListenerRegistration): ListenerRegistration {
        activeListeners.add(registration)
        return ListenerRegistration {
            activeListeners.remove(registration)
            runCatching { registration.remove() }
        }
    }

    fun registerSignOutCleanup(key: String, cleanup: () -> Unit) {
        signOutCleanupHooks[key] = cleanup
    }

    fun unregisterSignOutCleanup(key: String) {
        signOutCleanupHooks.remove(key)
    }

    /**
     * Must be called BEFORE FirebaseAuth.signOut() so every active Firestore listener is
     * detached cleanly before the auth token becomes null (preventing PERMISSION_DENIED
     * storms and Firestore gRPC exponential backoff delays on the next sign-in).
     */
    fun notifyBeforeSignOut(context: Context? = null) {
        Log.i(TAG, "Disposing active session listeners and switching local DB scope before sign-out")
        _sessionEpoch.value = epochCounter.incrementAndGet()

        val listenersSnapshot = activeListeners.toList()
        activeListeners.clear()
        listenersSnapshot.forEach { reg ->
            runCatching { reg.remove() }
                .onFailure { Log.w(TAG, "Listener removal warning: ${it.message}") }
        }

        signOutCleanupHooks.values.toList().forEach { hook ->
            runCatching { hook.invoke() }
                .onFailure { Log.w(TAG, "Sign-out cleanup hook warning: ${it.message}") }
        }

        _activeUid.value = null
        if (context != null) {
            runCatching {
                com.hawas.study.dofaati.data.DofaatiDatabase.onActiveUserChanged(context.applicationContext, null)
            }
            runCatching {
                com.example.data.database.AppDatabase.onActiveUserChanged(context.applicationContext, null)
            }
        }
    }

    fun notifyUserSignedIn(context: Context? = null, uid: String?) {
        val cleanUid = uid?.takeIf { it.isNotBlank() }
        if (_activeUid.value != cleanUid) {
            _sessionEpoch.value = epochCounter.incrementAndGet()
            _activeUid.value = cleanUid
            if (context != null) {
                runCatching {
                    com.hawas.study.dofaati.data.DofaatiDatabase.onActiveUserChanged(context.applicationContext, cleanUid)
                }
                runCatching {
                    com.example.data.database.AppDatabase.onActiveUserChanged(context.applicationContext, cleanUid)
                }
            }
        }
    }
}
