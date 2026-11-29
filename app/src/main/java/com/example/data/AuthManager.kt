package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "EduSangamAuth"

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object AuthManager {

    fun ensureFirebaseInitialized(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
        return runCatching {
            FirebaseApp.initializeApp(appContext) != null
        }.getOrDefault(false)
    }

    private fun resolveWebClientId(context: Context): String? {
        return runCatching {
            context.getString(R.string.default_web_client_id)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Silent auto sign-in on app startup using a single GetGoogleIdOption request.
     */
    fun attemptAutoSignIn(
        context: Context,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit,
        scope: CoroutineScope
    ) {
        if (!ensureFirebaseInitialized(context)) {
            onUnauthenticated()
            return
        }
        if (Firebase.auth.currentUser != null) {
            onAuthSuccess()
            return
        }
        val clientId = resolveWebClientId(context) ?: run {
            onUnauthenticated()
            return
        }
        val credentialManager = CredentialManager.create(context)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val activity = context.findActivity() ?: run {
                    onUnauthenticated()
                    return@launch
                }
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (_: Exception) {
                onUnauthenticated()
            }
        }
    }

    private fun getAppSigningSha1Prefix(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val signatures = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "unknown"
            val digest = java.security.MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { "%02X".format(it) }.take(11)
        }.getOrDefault("unknown")
    }

    /**
     * Interactive Google Sign-In using a single GetSignInWithGoogleOption request.
     */
    fun signInWithGoogle(
        context: Context,
        scope: CoroutineScope,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: (String?) -> Unit
    ) {
        if (!ensureFirebaseInitialized(context)) {
            onAuthError("Firebase config (google-services.json) is not bundled in this APK build. Use Guest mode to preview or add google-services.json to enable Google Sign-In.")
            return
        }
        val clientId = resolveWebClientId(context) ?: run {
            onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
            return
        }
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Unable to locate Activity context for Google Sign-In.")
            return
        }
        val credentialManager = CredentialManager.create(context)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    onAuthSuccess()
                } else {
                    onAuthError("Unexpected credential type received from Credential Manager.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
                val sha1Prefix = getAppSigningSha1Prefix(context)
                val rawMsg = e.message?.trim().orEmpty()
                val hint = if (sha1Prefix != "37:8B:A1:62") {
                    "APK signing key mismatch (SHA1: $sha1Prefix… != 37:8B:A1:62…). Make sure debug.keystore.base64 is in your GitHub repo and install the latest APK build."
                } else if (rawMsg.isNotBlank() && !rawMsg.contains("cancelled by the user", ignoreCase = true)) {
                    "Google Sign-In dismissed: $rawMsg"
                } else {
                    null
                }
                onAuthCancelled(hint)
            } catch (e: Exception) {
                Log.e(AUTH_TAG, "Google Sign-In failed", e)
                val sha1Prefix = getAppSigningSha1Prefix(context)
                val baseMsg = e.localizedMessage ?: "Sign-in failed. Please try again."
                val fullMsg = if (sha1Prefix != "37:8B:A1:62") {
                    "$baseMsg (APK SHA1: $sha1Prefix… does not match Firebase debug.keystore 37:8B:A1:62…)"
                } else {
                    baseMsg
                }
                onAuthError(fullMsg)
            }
        }
    }

    /**
     * Clears Credential Manager state and signs out of Firebase inside NonCancellable.
     */
    fun signOut(
        context: Context,
        scope: CoroutineScope,
        onSignOutComplete: () -> Unit = {}
    ) {
        val credentialManager = CredentialManager.create(context)
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    if (ensureFirebaseInitialized(context)) {
                        Firebase.auth.signOut()
                    }
                    onSignOutComplete()
                }
            }
        }
    }
}
