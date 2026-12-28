package com.example.domain.admin

import android.content.Context
import android.util.Log
import android.util.Patterns
import com.example.domain.firebase.resolveFirestoreDatabase
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import com.hawas.study.dofaati.data.CloudErrorMessages

private const val ADMIN_AUTH_TAG = "AdminAuthManager"

/**
 * Dedicated, strictly isolated authentication manager for the Admin Portal.
 *
 * Security invariants:
 * 1. Authenticates ONLY via Firebase Auth email + password.
 * 2. Immediately verifies existence of `admins/{uid}` in the named Firestore database.
 * 3. NEVER trusts an email string as proof of admin privilege.
 * 4. NEVER creates an `admins/{uid}` document from client code.
 * 5. Immediately signs out and returns [ADMIN_DENIED_MESSAGE] if `admins/{uid}` is missing.
 */
class AdminAuthManager(private val context: Context) {

    private val appContext = context.applicationContext

    private fun getAuth(): FirebaseAuth? = try {
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
        Firebase.auth
    } catch (t: Throwable) {
        Log.e(ADMIN_AUTH_TAG, "FirebaseAuth unavailable", t)
        null
    }

    private fun getFirestore(): FirebaseFirestore? = try {
        resolveFirestoreDatabase(appContext)
    } catch (t: Throwable) {
        Log.e(ADMIN_AUTH_TAG, "Named Firestore database unavailable", t)
        null
    }

    /**
     * Checks whether the currently signed-in Firebase user is already a verified admin
     * (i.e. has an existing `admins/{uid}` document). Never signs out a normal user here;
     * simply returns null so the AdminSignInScreen stays locked.
     */
    suspend fun checkExistingVerifiedAdminSession(): AdminSession? = withContext(Dispatchers.IO) {
        val auth = getAuth() ?: return@withContext null
        val user = auth.currentUser ?: return@withContext null
        val db = getFirestore() ?: return@withContext null
        val uid = user.uid.takeIf { it.isNotBlank() } ?: return@withContext null

        return@withContext try {
            val doc = db.collection("admins").document(uid).get().await()
            if (doc.exists()) {
                AdminSession(
                    uid = uid,
                    email = user.email.orEmpty(),
                    role = doc.getString("role")?.takeIf { it.isNotBlank() } ?: "admin"
                )
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(ADMIN_AUTH_TAG, "Existing session admin verification returned false: ${e.message}")
            null
        }
    }

    /**
     * Performs Email + Password Firebase Auth sign-in followed by strict `admins/{uid}` check.
     * If `admins/{uid}` does not exist, signs out immediately and fails with [ADMIN_DENIED_MESSAGE].
     */
    suspend fun signInAdmin(email: String, password: String): Result<AdminSession> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return@withContext Result.failure(IllegalArgumentException("يرجى إدخال بريد إلكتروني صحيح."))
        }
        if (password.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("يرجى إدخال كلمة المرور (6 أحرف على الأقل)."))
        }

        val auth = getAuth()
            ?: return@withContext Result.failure(IllegalStateException("خدمة الخدمة السحابية Auth غير مهيأة حاليًا."))
        val db = getFirestore()
            ?: return@withContext Result.failure(IllegalStateException("خدمة السحابة غير مهيأة حاليًا."))

        try {
            val authResult = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = authResult.user
                ?: return@withContext Result.failure(IllegalStateException("تعذر التحقق من حساب الدخول."))

            val uid = user.uid
            val adminDoc = try {
                db.collection("admins").document(uid).get().await()
            } catch (firestoreErr: Exception) {
                if (firestoreErr is CancellationException) throw firestoreErr
                withContext(NonCancellable) {
                    runCatching { auth.signOut() }
                }
                val message = when ((firestoreErr as? FirebaseFirestoreException)?.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> ADMIN_DENIED_MESSAGE
                    FirebaseFirestoreException.Code.UNAVAILABLE ->
                        "تعذر الاتصال بقاعدة البيانات للتحقق من الصلاحية. تحقق من الإنترنت وحاول مجددًا."
                    else -> "تعذر التحقق من صلاحية الإدارة. " + CloudErrorMessages.forThrowable(firestoreErr)
                }
                return@withContext Result.failure(SecurityException(message))
            }

            if (!adminDoc.exists()) {
                withContext(NonCancellable) {
                    runCatching { auth.signOut() }
                }
                return@withContext Result.failure(SecurityException(ADMIN_DENIED_MESSAGE))
            }

            Result.success(
                AdminSession(
                    uid = uid,
                    email = user.email ?: cleanEmail,
                    role = adminDoc.getString("role")?.takeIf { it.isNotBlank() } ?: "admin"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidUserException) {
            Result.failure(IllegalArgumentException("لا يوجد حساب مسجل بهذا البريد الإلكتروني."))
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            Result.failure(IllegalArgumentException("البريد الإلكتروني أو كلمة المرور غير صحيحة."))
        } catch (e: FirebaseNetworkException) {
            Result.failure(IllegalStateException("تعذر الاتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى."))
        } catch (e: FirebaseAuthException) {
            val msg = when (e.errorCode) {
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "تسجيل الدخول بالبريد وكلمة المرور غير مفعّل في إعدادات تسجيل الدخول."
                "ERROR_TOO_MANY_REQUESTS" ->
                    "تم تجاوز عدد المحاولات المسموح بها مؤقتًا. انتظر قليلًا ثم حاول مجددًا."
                "ERROR_USER_DISABLED" ->
                    "تم تعطيل هذا الحساب."
                else -> "تعذر تسجيل الدخول. " + CloudErrorMessages.forThrowable(e)
            }
            Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CloudErrorMessages.forThrowable(e)))
        }
    }

    suspend fun signOutAdmin() {
        withContext(Dispatchers.IO + NonCancellable) {
            runCatching { getAuth()?.signOut() }
        }
    }
}
