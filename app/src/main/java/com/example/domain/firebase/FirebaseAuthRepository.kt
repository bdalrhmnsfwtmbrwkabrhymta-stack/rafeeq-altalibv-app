package com.example.domain.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import android.util.Patterns
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val AUTH_TAG = "Auth"
private const val AUTH_PREFS_NAME = "mutaallim_auth_session_prefs"
private const val KEY_REMEMBER_ME = "remember_me"
private const val KEY_REMEMBERED_IDENTIFIER = "remembered_identifier"
private const val KEY_EPHEMERAL_SESSION_ONLY = "ephemeral_session_only"
private const val KEY_EXPLICIT_SIGN_OUT = "explicit_sign_out"
private const val KEY_USERNAME_ALIAS_PREFIX = "username_alias_"

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Result of a real Firebase Authentication Google Sign-In flow via Jetpack Credential Manager.
 */
data class GoogleSignInOutcome(
    val profile: FirebaseUserProfile,
    val isNewFirebaseUser: Boolean,
    val isEmailVerified: Boolean
)

/**
 * Result of a Firebase Auth Email/Password registration, including free Firebase verification email status.
 */
data class EmailRegistrationOutcome(
    val profile: FirebaseUserProfile,
    val verificationEmailSent: Boolean
)

/**
 * Validates and normalizes mobile phone numbers:
 * digits only with an optional leading '+', total 10 to 15 digits.
 */
fun validateAndNormalizePhoneNumber(rawInput: String): Result<String> {
    val normalized = buildString {
        for (ch in rawInput.trim()) {
            when (ch) {
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> append(ch)
            }
        }
    }
    if (normalized.isBlank()) {
        return Result.failure(IllegalArgumentException("يرجى إدخال رقم الموبايل."))
    }
    val phoneRegex = Regex("^\\+?[0-9]{10,15}$")
    if (!phoneRegex.matches(normalized)) {
        return Result.failure(
            IllegalArgumentException("صيغة رقم الموبايل غير صحيحة (أرقام فقط مع احتمال + في البداية، من 10 إلى 15 رقمًا).")
        )
    }
    return Result.success(normalized)
}

class FirebaseAuthRepository(private val context: Context) {

    private val authPrefs by lazy {
        context.applicationContext.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val auth: FirebaseAuth? by lazy {
        try {
            val appCtx = context.applicationContext
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx)
            }
            Firebase.auth
        } catch (e: Throwable) {
            Log.e(AUTH_TAG, "FirebaseAuth unavailable", e)
            null
        }
    }

    private val _currentUser = MutableStateFlow<FirebaseUserProfile?>(null)
    val currentUser: StateFlow<FirebaseUserProfile?> = _currentUser.asStateFlow()

    init {
        try {
            auth?.addAuthStateListener { firebaseAuth ->
                val user = firebaseAuth.currentUser
                _currentUser.value = user?.toDomainModel()
                if (user != null) {
                    FirebaseSessionManager.notifyUserSignedIn(context.applicationContext, user.uid)
                }
            }
            val initialUser = auth?.currentUser
            _currentUser.value = initialUser?.toDomainModel()
            if (initialUser != null) {
                FirebaseSessionManager.notifyUserSignedIn(context.applicationContext, initialUser.uid)
            }
        } catch (e: Throwable) {
            Log.w(AUTH_TAG, "AuthStateListener init skipped: ${e.message}")
            _currentUser.value = null
        }
    }

    fun isConfigured(): Boolean = auth != null

    fun currentUidOrNull(): String? = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }

    fun currentFirebaseUserOrNull(): FirebaseUser? = auth?.currentUser

    fun safeAuthStateFlow(): Flow<FirebaseUser?> {
        val fbAuth = auth ?: return kotlinx.coroutines.flow.flowOf(null)
        return fbAuth.authStateFlow()
    }

    // ---------------------------------------------------------
    // Remember Me & Local Username-to-Email Alias Support
    // ---------------------------------------------------------
    fun isRememberMeEnabled(): Boolean = authPrefs.getBoolean(KEY_REMEMBER_ME, true)

    fun wasExplicitlySignedOut(): Boolean = authPrefs.getBoolean(KEY_EXPLICIT_SIGN_OUT, false)

    fun getRememberedIdentifier(): String {
        if (wasExplicitlySignedOut()) return ""
        return authPrefs.getString(KEY_REMEMBERED_IDENTIFIER, "").orEmpty()
    }

    fun isEphemeralSessionOnly(): Boolean = authPrefs.getBoolean(KEY_EPHEMERAL_SESSION_ONLY, false)

    fun clearEphemeralSessionFlag() {
        authPrefs.edit().putBoolean(KEY_EPHEMERAL_SESSION_ONLY, false).apply()
    }

    private fun clearSessionPrefsOnSignOut() {
        authPrefs.edit()
            .putBoolean(KEY_EPHEMERAL_SESSION_ONLY, false)
            .putBoolean(KEY_EXPLICIT_SIGN_OUT, true)
            .remove(KEY_REMEMBERED_IDENTIFIER)
            .apply()
    }

    fun saveRememberMePreference(rememberMe: Boolean, identifier: String) {
        val editor = authPrefs.edit()
            .putBoolean(KEY_REMEMBER_ME, rememberMe)
            .putBoolean(KEY_EPHEMERAL_SESSION_ONLY, !rememberMe)
            .putBoolean(KEY_EXPLICIT_SIGN_OUT, false)
        if (rememberMe && identifier.isNotBlank()) {
            editor.putString(KEY_REMEMBERED_IDENTIFIER, identifier.trim())
        } else if (!rememberMe) {
            editor.remove(KEY_REMEMBERED_IDENTIFIER)
        }
        editor.apply()
    }

    fun registerLocalUsernameAlias(displayName: String?, email: String?) {
        val cleanEmail = email?.trim()?.lowercase().orEmpty()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) return
        val editor = authPrefs.edit()
        val emailPrefix = cleanEmail.substringBefore("@").trim()
        if (emailPrefix.isNotBlank()) {
            editor.putString(aliasKey(emailPrefix), cleanEmail)
        }
        val cleanName = displayName?.trim()?.lowercase().orEmpty()
        if (cleanName.isNotBlank()) {
            editor.putString(aliasKey(cleanName), cleanEmail)
            val compactName = cleanName.replace(Regex("\\s+"), "_")
            if (compactName.isNotBlank()) {
                editor.putString(aliasKey(compactName), cleanEmail)
            }
        }
        editor.apply()
    }

    fun resolveEmailForIdentifier(rawIdentifier: String): String? {
        val trimmed = rawIdentifier.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.contains("@")) return trimmed.lowercase()
        val lower = trimmed.lowercase()
        return authPrefs.getString(aliasKey(lower), null)
            ?: authPrefs.getString(aliasKey(lower.replace(Regex("\\s+"), "_")), null)
    }

    private fun aliasKey(key: String): String = "$KEY_USERNAME_ALIAS_PREFIX${key.trim().lowercase()}"

    fun resolveDefaultWebClientId(): String {
        return try {
            context.applicationContext.getString(R.string.default_web_client_id).trim()
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "default_web_client_id resource missing", e)
            ""
        }
    }

    // ---------------------------------------------------------
    // Email / Username + Password Authentication (Firebase Auth)
    // ---------------------------------------------------------
    suspend fun signInWithEmailOrUsername(
        identifier: String,
        password: String,
        rememberMe: Boolean
    ): Result<FirebaseUserProfile> = withContext(Dispatchers.IO) {
        val fbAuth = auth
            ?: return@withContext Result.failure(IllegalStateException("خدمة تسجيل الدخول غير مهيأة حاليًا."))
        val trimmedIdentifier = identifier.trim()
        if (trimmedIdentifier.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("يرجى إدخال اسم المستخدم أو البريد الإلكتروني."))
        }
        if (password.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("كلمة المرور يجب أن تكون 6 أحرف على الأقل."))
        }

        val resolvedEmail = resolveEmailForIdentifier(trimmedIdentifier)
        if (resolvedEmail.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "لم يتم العثور على اسم المستخدم على هذا الجهاز. يرجى الدخول بالبريد الإلكتروني أولًا ثم يمكنك الدخول باسم المستخدم لاحقًا."
                )
            )
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(resolvedEmail).matches()) {
            return@withContext Result.failure(IllegalArgumentException("صيغة البريد الإلكتروني غير صحيحة."))
        }

        try {
            val authResult = fbAuth.signInWithEmailAndPassword(resolvedEmail, password).await()
            val user = authResult.user
                ?: return@withContext Result.failure(IllegalStateException("تعذر إتمام تسجيل الدخول عبر الحساب."))
            saveRememberMePreference(rememberMe = rememberMe, identifier = trimmedIdentifier)
            registerLocalUsernameAlias(user.displayName, user.email ?: resolvedEmail)
            val profile = user.toDomainModel()
            _currentUser.value = profile
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Email/Password sign-in failed", e)
            Result.failure(IllegalStateException(translateFirebaseAuthError(e)))
        }
    }

    suspend fun registerWithEmailAndPassword(
        displayName: String,
        email: String,
        password: String,
        rememberMe: Boolean = true
    ): Result<EmailRegistrationOutcome> = withContext(Dispatchers.IO) {
        val fbAuth = auth
            ?: return@withContext Result.failure(IllegalStateException("خدمة تسجيل الدخول غير مهيأة حاليًا."))
        val cleanName = displayName.trim()
        val cleanEmail = email.trim().lowercase()

        if (cleanName.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("يرجى كتابة الاسم (حرفان على الأقل)."))
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return@withContext Result.failure(IllegalArgumentException("يرجى إدخال بريد إلكتروني صحيح."))
        }
        if (password.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("كلمة المرور يجب أن لا تقل عن 6 أحرف."))
        }

        try {
            val authResult = fbAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = authResult.user
                ?: return@withContext Result.failure(IllegalStateException("تعذر إنشاء الحساب في الخدمة السحابية Auth."))

            runCatching {
                val profileUpdate = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                user.updateProfile(profileUpdate).await()
            }

            // Free built-in Firebase Email Verification link (no paid OTP service)
            val verificationSent = runCatching {
                user.sendEmailVerification().await()
                true
            }.getOrElse { err ->
                Log.w(AUTH_TAG, "sendEmailVerification skipped/failed: ${err.message}")
                false
            }

            saveRememberMePreference(rememberMe = rememberMe, identifier = cleanEmail)
            registerLocalUsernameAlias(cleanName, cleanEmail)

            val profile = user.toDomainModel().copy(displayName = cleanName)
            _currentUser.value = profile
            Result.success(
                EmailRegistrationOutcome(
                    profile = profile,
                    verificationEmailSent = verificationSent
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Email/Password registration failed", e)
            Result.failure(IllegalStateException(translateFirebaseAuthError(e)))
        }
    }

    suspend fun sendPasswordResetEmail(identifierOrEmail: String): Result<String> = withContext(Dispatchers.IO) {
        val fbAuth = auth
            ?: return@withContext Result.failure(IllegalStateException("خدمة تسجيل الدخول غير مهيأة حاليًا."))
        val resolvedEmail = resolveEmailForIdentifier(identifierOrEmail.trim())
        if (resolvedEmail.isNullOrBlank() || !Patterns.EMAIL_ADDRESS.matcher(resolvedEmail).matches()) {
            return@withContext Result.failure(
                IllegalArgumentException("يرجى إدخال البريد الإلكتروني الصحيح لإرسال رابط إعادة تعيين كلمة المرور.")
            )
        }
        try {
            fbAuth.sendPasswordResetEmail(resolvedEmail).await()
            Result.success(resolvedEmail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Password reset email failed", e)
            Result.failure(IllegalStateException(translateFirebaseAuthError(e)))
        }
    }

    suspend fun sendVerificationEmail(): Result<Unit> = withContext(Dispatchers.IO) {
        val user = auth?.currentUser
            ?: return@withContext Result.failure(IllegalStateException("لا يوجد مستخدم مسجّل حاليًا."))
        try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Resend verification email failed", e)
            Result.failure(IllegalStateException(translateFirebaseAuthError(e)))
        }
    }

    // ---------------------------------------------------------
    // Google Sign-In via Jetpack Credential Manager
    // ---------------------------------------------------------
    suspend fun attemptAutoSignIn(activityContext: Context): Result<FirebaseUserProfile> {
        if (wasExplicitlySignedOut() || (!isRememberMeEnabled() && isEphemeralSessionOnly())) {
            return Result.failure(IllegalStateException("التذكر التلقائي غير مفعّل."))
        }
        auth?.currentUser?.let { existing ->
            val profile = existing.toDomainModel()
            _currentUser.value = profile
            return Result.success(profile)
        }
        val fbAuth = auth ?: return Result.failure(IllegalStateException("خدمة تسجيل الدخول غير مهيأة."))
        val clientId = resolveDefaultWebClientId()
        if (clientId.isBlank()) {
            // التفصيل الفني في اللوج بس — الطالب مش هيفهم «default_web_client_id».
            Log.e(AUTH_TAG, "Google sign-in blocked: default_web_client_id is missing from the build")
            return Result.failure(IllegalStateException("تسجيل الدخول بحساب Google مش متاح دلوقتي. جرّب تسجيل الدخول بالإيميل."))
        }
        return try {
            val targetContext = (activityContext as? Activity) ?: activityContext
            val credentialManager = CredentialManager.create(activityContext)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val cred = credentialManager.getCredential(targetContext, request).credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val authResult = withContext(Dispatchers.IO) {
                    fbAuth.signInWithCredential(
                        GoogleAuthProvider.getCredential(googleCred.idToken, null)
                    ).await()
                }
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("تعذر استرجاع بيانات مستخدم الخدمة السحابية."))
                registerLocalUsernameAlias(user.displayName, user.email)
                val profile = user.toDomainModel()
                _currentUser.value = profile
                Result.success(profile)
            } else {
                Result.failure(IllegalStateException("نوع بيانات الاعتماد غير مدعوم."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.d(AUTH_TAG, "No authorized Google account for silent auto sign-in yet.")
            Result.failure(e)
        } catch (e: Exception) {
            Log.d(AUTH_TAG, "Silent auto sign-in skipped: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun signInWithGoogleDetailed(
        activityContext: Context,
        serverClientIdOverride: String = ""
    ): Result<GoogleSignInOutcome> {
        val fbAuth = auth
            ?: return Result.failure(IllegalStateException("خدمة تسجيل الدخول غير مهيأة حاليًا."))
        val resolvedClientId = resolveDefaultWebClientId().ifBlank { serverClientIdOverride.trim() }
        if (resolvedClientId.isBlank()) {
            Log.e(AUTH_TAG, "Google sign-in blocked: no web client id resolved (default_web_client_id / override empty)")
            return Result.failure(
                IllegalStateException("تسجيل الدخول بحساب Google مش متاح دلوقتي. جرّب تسجيل الدخول بالإيميل.")
            )
        }

        val targetContext = (activityContext as? Activity) ?: activityContext
        val credentialManager = CredentialManager.create(activityContext)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = resolvedClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val response = credentialManager.getCredential(targetContext, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val authCredential = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = withContext(Dispatchers.IO) {
                    fbAuth.signInWithCredential(authCredential).await()
                }
                val firebaseUser = authResult.user
                    ?: return Result.failure(IllegalStateException("تعذر إتمام المصادقة عبر الحساب."))
                saveRememberMePreference(rememberMe = true, identifier = firebaseUser.email.orEmpty())
                registerLocalUsernameAlias(firebaseUser.displayName, firebaseUser.email)
                val profile = firebaseUser.toDomainModel()
                _currentUser.value = profile
                Result.success(
                    GoogleSignInOutcome(
                        profile = profile,
                        isNewFirebaseUser = authResult.additionalUserInfo?.isNewUser == true,
                        isEmailVerified = firebaseUser.isEmailVerified
                    )
                )
            } else {
                Result.failure(IllegalStateException("نوع بيانات الاعتماد المستلمة غير مدعوم."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Log.e(AUTH_TAG, "Google Sign-In CredentialManager error: ${e.message}", e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun signInWithGoogle(
        activityContext: Context,
        serverClientIdOverride: String = ""
    ): Result<FirebaseUserProfile> {
        return signInWithGoogleDetailed(activityContext, serverClientIdOverride).map { it.profile }
    }

    suspend fun reloadCurrentUser(): Result<FirebaseUserProfile> = withContext(Dispatchers.IO) {
        val user = auth?.currentUser
            ?: return@withContext Result.failure(IllegalStateException("لا يوجد حساب مسجّل حاليًا."))
        try {
            user.reload().await()
            val refreshed = auth?.currentUser?.toDomainModel()
                ?: return@withContext Result.failure(IllegalStateException("تعذر تحديث حالة الحساب."))
            _currentUser.value = refreshed
            Result.success(refreshed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Failed to reload FirebaseUser", e)
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return@withContext Result.success(Unit)
        val user = auth?.currentUser
            ?: return@withContext Result.failure(IllegalStateException("المستخدم غير مسجّل الدخول."))
        try {
            val request = UserProfileChangeRequest.Builder()
                .setDisplayName(trimmed)
                .build()
            user.updateProfile(request).await()
            registerLocalUsernameAlias(trimmed, user.email)
            _currentUser.value = user.toDomainModel()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AUTH_TAG, "Failed updating display name: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun signOutSuspend(activityContext: Context = context) {
        withContext(NonCancellable) {
            clearSessionPrefsOnSignOut()
            FirebaseSessionManager.notifyBeforeSignOut(context.applicationContext)
            runCatching {
                auth?.signOut()
            }.onFailure { e ->
                Log.w(AUTH_TAG, "Firebase signOut warning: ${e.message}")
            }
            _currentUser.value = null
            runCatching {
                withTimeout(3000) {
                    CredentialManager.create(activityContext)
                        .clearCredentialState(ClearCredentialStateRequest())
                }
            }.onFailure { e ->
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            }
        }
    }

    fun signOut() {
        runCatching {
            com.example.notifications.unregisterCurrentDevice(context.applicationContext)
        }
        clearSessionPrefsOnSignOut()
        FirebaseSessionManager.notifyBeforeSignOut(context.applicationContext)
        try {
            auth?.signOut()
        } catch (e: Throwable) {
            Log.w(AUTH_TAG, "Firebase signOut warning: ${e.message}")
        }
        _currentUser.value = null
    }

    private fun translateFirebaseAuthError(error: Exception): String {
        val errorCode = (error as? FirebaseAuthException)?.errorCode.orEmpty()
        val rawMsg = error.message.orEmpty()
        return when {
            error is FirebaseNetworkException -> "تعذر الاتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى."
            error is FirebaseAuthWeakPasswordException -> "كلمة المرور ضعيفة، يرجى اختيار كلمة مرور من 6 أحرف على الأقل."
            error is FirebaseAuthUserCollisionException -> "هذا البريد الإلكتروني مسجّل بالفعل. يمكنك تسجيل الدخول مباشرة."
            error is FirebaseAuthInvalidUserException -> "لا يوجد حساب مسجّل بهذا البريد الإلكتروني."
            error is FirebaseAuthInvalidCredentialsException -> "البريد الإلكتروني أو كلمة المرور غير صحيحة."
            errorCode == "ERROR_OPERATION_NOT_ALLOWED" ||
                rawMsg.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true) ||
                rawMsg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
                "طريقة الدخول بالبريد وكلمة المرور غير مفعّلة بعد في إعدادات الحساب. يرجى تفعيل (Email/Password) من Authentication -> Sign-in method، أو تسجيل الدخول بحساب Google الآن."
            errorCode == "ERROR_TOO_MANY_REQUESTS" -> "تمت محاولات كثيرة متتالية. يرجى الانتظار قليلًا ثم المحاولة مرة أخرى."
            else -> rawMsg.ifBlank { "حدث خطأ أثناء المصادقة عبر الخدمة السحابية. حاول مرة أخرى." }
        }
    }

    private fun FirebaseUser.toDomainModel(): FirebaseUserProfile {
        return FirebaseUserProfile(
            uid = uid,
            email = email,
            displayName = displayName?.takeIf { it.isNotBlank() } ?: "طالب متعلم",
            photoUrl = photoUrl?.toString(),
            isAnonymous = isAnonymous,
            emailVerified = isEmailVerified,
            lastLoginMillis = System.currentTimeMillis()
        )
    }
}
